#!/usr/bin/env python3
"""Packs the official Seoul and Gyeonggi bus routes into Jason's bus file.

    python3 -I tools/busroutes.py <Seoul route stops.xlsx> <Gyeonggi route names.csv> \
        <Gyeonggi route stops.csv> <national bus stops.csv> <Seoul route basics.xlsx> \
        <Seongnam routes.csv> app/src/main/assets/buses.bin

The output is gzip text: the number of stops, one "name|lat|lon" per stop (degrees x 100000),
then one "number|stop stop ..." per route, in the order the bus calls. Where the hours are known the line goes on
"|turn|up|down": the position of the stop the bus turns back at (0 if unknown), then each direction's
"weekday;saturday;holiday", each "every,rush hour every,first,last" in minutes, empty when it does not run.
"""
import csv
import gzip
import io
import re
import sys

import openpyxl


SEONGNAM = "204"  # how the route IDs Seongnam registers begin


def table(path):
    with open(path, "rb") as file:
        raw = file.read()
    for encoding in ("utf-8-sig", "cp949"):
        try:
            return csv.DictReader(io.StringIO(raw.decode(encoding)))
        except UnicodeDecodeError:
            pass
    sys.exit(f"cannot read {path}")


class Pack:
    def __init__(self):
        self.stops, self.index, self.routes = [], {}, []

    def stop(self, key, name, lat, lon):
        if key not in self.index:
            self.index[key] = len(self.stops)
            self.stops.append(f"{name.replace('|', ' ').strip()}|{round(float(lat) * 1e5)}|{round(float(lon) * 1e5)}")
        return self.index[key]

    def route(self, number, calls, hours=None, turn=None):
        order, back = [], 0
        for i, call in enumerate(calls):
            if i == turn:
                back = len(order)
            if not order or call != order[-1]:
                order.append(call)
        if len(order) > 1:
            line = f"{number.replace('|', ' ').strip()}|{' '.join(map(str, order))}"
            if hours:
                line += f"|{back}|{hours[0]}|{hours[1]}"
            self.routes.append(line)

    def name(self, stop):
        return self.stops[stop].split("|")[0]


def minutes(clock):
    hour, minute = str(clock).split(":")[:2]
    return int(hour) * 60 + int(minute)


def span(every, peak, first, last):
    """One day's service; empty when the file says there is none."""
    if not first or not last or (first == last and minutes(first) == 0):
        return ""
    return f"{int(every or 0)},{int(peak or 0)},{minutes(first)},{minutes(last)}"


def seoul_hours(path):
    days = {}
    for sheet in openpyxl.load_workbook(path, read_only=True).worksheets[:3]:
        for row in sheet.iter_rows(min_row=2, values_only=True):
            days.setdefault(str(row[1]), []).append(span(row[6], 0, row[11], row[12]))
    return {number: ";".join(found) for number, found in days.items() if len(found) == 3}


def plain(name):
    return re.sub(r"\(.*?\)|[^0-9A-Za-z가-힣]", "", name)


def seongnam_hours(row, way):
    weekday = span(row["평일배차간격(분)"], row["출퇴근배차간격(분)"], row[f"주중{way}첫차시간"], row[f"주중{way}막차시간"])
    weekend = span(row["주말배차간격(분)"], 0, row[f"주말{way}첫차시간"], row[f"주말{way}막차시간"])
    return f"{weekday};{weekend};{weekend}"


def seongnam_match(rows, pack, found, local):
    """
    The city's row for a route of this number, and which way round it is. Both its ends must be stops on the
    route, or one of them for a route Seongnam itself registers: names have changed since the route file.
    """
    names = [plain(pack.name(s)) for s in found]

    def at(end):
        end = plain(end)
        return next((i for i, n in enumerate(names) if len(end) > 1 and n and (end in n or n in end)), None)

    best = None
    for row in rows:
        start, finish = at(row["기점정류장명"]), at(row["종점정류장명"])
        score = (start is not None) + (finish is not None)
        if score == 2 or (score == 1 and local):
            if not best or score > best[0]:
                best = score, row, start, finish
    if not best:
        return None
    _, row, start, finish = best
    up, down = seongnam_hours(row, "상행"), seongnam_hours(row, "하행")
    near = len(found) // 10
    backwards = finish is not None and finish <= near and (start is None or start > near)
    return (down, up) if backwards else (up, down)


def main(seoul_file, names_file, calls_file, stops_file, seoul_basics, seongnam_file, out):
    pack = Pack()
    known = seoul_hours(seoul_basics)
    city = {}
    for row in table(seongnam_file):
        city.setdefault(row["노선명"], []).append(row)
    timed = [0, 0]
    sheet = openpyxl.load_workbook(seoul_file, read_only=True).worksheets[0]
    routes, places = {}, {}
    for row in sheet.iter_rows(min_row=2, values_only=True):
        route, number, order, node, _, name, x, y = row[:8]
        if not route or not x or not y:
            continue
        places[str(node)] = (name, y, x)
        routes.setdefault((str(route), str(number)), []).append((int(order), str(node)))
    for (_, number), calls in routes.items():
        hours = known.get(number)
        timed[0] += bool(hours)
        pack.route(number, [pack.stop(node, *places[node]) for _, node in sorted(calls)], hours and (hours, hours))
    seoul = len(pack.routes)

    national = {r["정류장번호"]: (r["정류장명"], r["위도"], r["경도"]) for r in table(stops_file)}
    numbers = {r["노선ID"]: r["노선명"] for r in table(names_file) if r.get("노선명")}
    calls = {}
    for r in table(calls_file):
        if not r["정류장아이디"] or not r["정류장순서"]:
            continue
        # The file repeats rows; where two differ, the one registered last stands.
        at = calls.setdefault(r["노선아이디"], {})
        order = int(r["정류장순서"])
        if order not in at or r["등록일자"] >= at[order][0]:
            at[order] = (r["등록일자"], r["정류장아이디"], r["진행구분코드"])
    skipped = 0
    for route, at in calls.items():
        if route not in numbers:
            continue
        found, turn = [], None
        for order in sorted(at):
            node = at[order][1]
            if turn is None and found and at[order][2] == "B":
                turn = len(found)
            if "GGB" + node in national:
                found.append(pack.stop(node, *national["GGB" + node]))
            elif node in places:
                found.append(pack.stop(node, *places[node]))
        if len(found) < 0.8 * len(at):
            skipped += 1
            continue
        hours = seongnam_match(city.get(numbers[route], []), pack, found, route.startswith(SEONGNAM))
        timed[1] += bool(hours)
        pack.route(numbers[route], found, hours, turn)

    text = "\n".join([str(len(pack.stops)), *pack.stops, *pack.routes]) + "\n"
    with open(out, "wb") as file:
        file.write(gzip.compress(text.encode(), 9, mtime=0))
    print(len(pack.stops), "stops;", seoul, "Seoul routes;", len(pack.routes) - seoul, "Gyeonggi routes;",
          skipped, "left out for missing stops;", timed[0], "Seoul and", timed[1], "Gyeonggi routes with hours")


if __name__ == "__main__":
    main(*sys.argv[1:])
