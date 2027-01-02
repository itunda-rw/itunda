"""Adds Kigali bus numbers that OpenStreetMap does not have, from a survey of 2019.

The feed is Digital Transport for Africa's (gitlab.com/digitaltransport/data/africa/kigali). It states no
licence; it is used with credit, on the project owner's decision, and can be taken out by dropping the call
in fetch-maps.sh. Only numbers, stop names, positions and stop order are taken. A route added from it
carries "2019" as a fourth value, so the app can say how old it is.
"""
import csv
import gzip
import io
import json
import math
import sys
import zipfile
from collections import defaultdict


def table(feed, name):
    path = next(n for n in feed.namelist() if n.split("/")[-1] == name)
    with feed.open(path) as file:
        return [{k.strip(): (v or "").strip() for k, v in row.items() if k} for row in csv.DictReader(io.TextIOWrapper(file, "utf-8-sig"))]


def number(text):
    return text.upper().replace(" ", "").lstrip("0")


def apart(a, b):
    return math.hypot((a[1] - b[1]) * 111_320, (a[2] - b[2]) * 111_250)


def merge(bus, feed):
    have = {number(r[0]) for r in bus["routes"]}
    names = {r["route_id"]: r.get("route_short_name") or r.get("route_long_name", "") for r in table(feed, "routes.txt")}
    stops = {s["stop_id"]: [s.get("stop_name", ""), round(float(s["stop_lat"]), 6), round(float(s["stop_lon"]), 6)] for s in table(feed, "stops.txt")}
    calls = defaultdict(list)
    for row in table(feed, "stop_times.txt"):
        calls[row["trip_id"]].append((int(row["stop_sequence"]), row["stop_id"]))
    longest = {}  # (route, direction) -> stop ids of its longest trip
    for trip in table(feed, "trips.txt"):
        order = [stop for _, stop in sorted(calls.get(trip["trip_id"], []))]
        key = (trip["route_id"], trip.get("direction_id", ""))
        if len(order) > len(longest.get(key, ())):
            longest[key] = order

    where = {}

    def index(stop):
        if stop not in where:
            found = stops[stop]
            same = next((i for i, s in enumerate(bus["stops"]) if apart(s, found) < 30), None)
            if same is None:
                same = len(bus["stops"])
                bus["stops"].append(found)
            where[stop] = same
        return where[stop]

    added = set()
    for (route, _), order in sorted(longest.items()):
        name = names.get(route, "")
        if not name or number(name) in have:
            continue
        listed = [index(s) for s in order if s in stops and stops[s][0]]
        if len(listed) >= 5:
            bus["routes"].append([name, "", listed, "2019"])
            added.add(name)
    print("GTFS:", len(names), "routes and", len(stops), "stops in the feed; numbers on the map already:", len(have),
          "; added", len(added), "numbers:", " ".join(sorted(added)))
    return bus


def main(target, source):
    with gzip.open(target, "rt", encoding="utf-8") as file:
        bus = json.load(file)
    with zipfile.ZipFile(source) as feed:
        merge(bus, feed)
    with gzip.open(target, "wt", encoding="utf-8") as file:
        json.dump(bus, file, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    main(*sys.argv[1:3])
