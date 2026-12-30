#!/usr/bin/env python3
"""Packs the official Seoul and Gyeonggi bus routes into Jason's bus file.

    python3 -I tools/busroutes.py <Seoul route stops.xlsx> <Gyeonggi route names.csv> \
        <Gyeonggi route stops.csv> <national bus stops.csv> app/src/main/assets/buses.bin

The output is gzip text: the number of stops, one "name|lat|lon" per stop (degrees x 100000),
then one "number|stop stop ..." per route, in the order the bus calls.
"""
import csv
import gzip
import io
import sys

import openpyxl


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

    def route(self, number, calls):
        order = [c for i, c in enumerate(calls) if i == 0 or c != calls[i - 1]]
        if len(order) > 1:
            self.routes.append(f"{number.replace('|', ' ').strip()}|{' '.join(map(str, order))}")


def main(seoul_file, names_file, calls_file, stops_file, out):
    pack = Pack()
    sheet = openpyxl.load_workbook(seoul_file, read_only=True).worksheets[0]
    routes, places = {}, {}
    for row in sheet.iter_rows(min_row=2, values_only=True):
        route, number, order, node, _, name, x, y = row[:8]
        if not route or not x or not y:
            continue
        places[str(node)] = (name, y, x)
        routes.setdefault((str(route), str(number)), []).append((int(order), str(node)))
    for (_, number), calls in routes.items():
        pack.route(number, [pack.stop(node, *places[node]) for _, node in sorted(calls)])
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
            at[order] = (r["등록일자"], r["정류장아이디"])
    skipped = 0
    for route, at in calls.items():
        if route not in numbers:
            continue
        found = []
        for order in sorted(at):
            node = at[order][1]
            if "GGB" + node in national:
                found.append(pack.stop(node, *national["GGB" + node]))
            elif node in places:
                found.append(pack.stop(node, *places[node]))
        if len(found) < 0.8 * len(at):
            skipped += 1
            continue
        pack.route(numbers[route], found)

    text = "\n".join([str(len(pack.stops)), *pack.stops, *pack.routes]) + "\n"
    with open(out, "wb") as file:
        file.write(gzip.compress(text.encode(), 9, mtime=0))
    print(len(pack.stops), "stops;", seoul, "Seoul routes;", len(pack.routes) - seoul, "Gyeonggi routes;",
          skipped, "left out for missing stops")


if __name__ == "__main__":
    main(*sys.argv[1:])
