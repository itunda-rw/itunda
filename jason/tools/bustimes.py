#!/usr/bin/env python3
"""Packs Seoul's measured stop-to-stop bus times into Jason.

    python3 -I tools/bustimes.py <Seoul route stops.xlsx> <tpss_route_section_speedh_*.csv> app/src/main/assets/bustimes.bin

The CSV is one of the weekly files of https://data.seoul.go.kr/dataList/OA-21217/A/1/datasetView.do, and the
xlsx the same one tools/busroutes.py packed, since routes are found by their place in buses.bin.

The output is gzip bytes, big-endian: 3 x 24 bytes of how slow each hour of a weekday, Saturday and Sunday is
(100 = the daytime average), then per route "u16 place, u16 hops" and 3 x 24 bytes for every hop, each the
seconds divided by 4, 0 where nothing was measured.
"""
import csv
import datetime
import gzip
import statistics
import struct
import sys

import openpyxl

STEP = 4  # seconds in one unit
DAYTIME = range(6, 22)


def seoul_routes(path):
    """The node IDs of each Seoul route, in the order tools/busroutes.py packs them."""
    routes = {}
    for row in openpyxl.load_workbook(path, read_only=True).worksheets[0].iter_rows(min_row=2, values_only=True):
        route, number, order, node, _, _, x, y = row[:8]
        if route and x and y:
            routes.setdefault((str(route), str(number)), []).append((int(order), str(node)))
    packed = []
    for (route, _), calls in routes.items():
        nodes = []
        for _, node in sorted(calls):
            if not nodes or nodes[-1] != node:
                nodes.append(node)
        if len(nodes) > 1:
            packed.append((route, nodes))
    return packed


def measured(path):
    """(route, from, to) to, per kind of day, the seconds seen in each hour."""
    found = {}
    with open(path, encoding="cp949", newline="") as file:
        rows = csv.reader(file)
        next(rows)
        for row in rows:
            day = datetime.datetime.strptime(row[0], "%Y%m%d").weekday()
            kind = 0 if day < 5 else day - 4
            hop = found.setdefault((row[1], row[2], row[3]), [[[] for _ in range(24)] for _ in range(3)])
            for hour, value in enumerate(row[5:29]):
                seconds = float(value)
                if seconds > 0:
                    hop[kind][hour].append(seconds)
    return found


def day_bytes(seen, usual):
    """24 hours of one hop: the middle value, a neighbouring hour where there is none, and no wild ones."""
    hours = [min(statistics.median(v), usual * 4) if v else 0 for v in seen]
    out = []
    for hour in range(24):
        near = [hours[hour + d] for d in (0, -1, 1, -2, 2) if 0 <= hour + d < 24 and hours[hour + d]]
        out.append(min(255, max(1, round(near[0] / STEP))) if near else 0)
    return out


def main(routes_file, times_file, out):
    routes, times = seoul_routes(routes_file), measured(times_file)
    body, hops, matched = bytearray(), 0, 0
    sums = [[0.0] * 24 for _ in range(3)]
    base = [[0.0] * 24 for _ in range(3)]
    for place, (route, nodes) in enumerate(routes):
        block, any_known = bytearray(), False
        for pair in zip(nodes, nodes[1:]):
            seen = times.get((route, *pair))
            hops += 1
            if not seen:
                block += bytes(72)
                continue
            matched, any_known = matched + 1, True
            usual = statistics.median(s for day in seen for hour in day for s in hour)
            days = [day_bytes(day, usual) for day in seen]
            block += bytes(b for day in days for b in day)
            # How slow each hour is, against the same hop's own weekday daytime.
            daytime = [days[0][h] for h in DAYTIME if days[0][h]]
            if daytime:
                normal = sum(daytime) / len(daytime)
                for kind in range(3):
                    for hour in range(24):
                        if days[kind][hour]:
                            sums[kind][hour] += days[kind][hour]
                            base[kind][hour] += normal
        if any_known:
            body += struct.pack(">HH", place, len(nodes) - 1) + block
    slow = [round(100 * sums[k][h] / base[k][h]) if base[k][h] else 100 for k in range(3) for h in range(24)]
    with open(out, "wb") as file:
        file.write(gzip.compress(bytes(slow) + bytes(body), 9, mtime=0))
    print(f"{matched} of {hops} hops measured")
    for kind, name in enumerate(("weekday", "saturday", "sunday")):
        print(name, slow[kind * 24:kind * 24 + 24])


if __name__ == "__main__":
    main(*sys.argv[1:])
