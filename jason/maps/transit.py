"""Subway and metro lines as ordered stations, from OpenStreetMap's route relations, for finding the way by train."""
import json
import re
import sys

import osmium

ROUTES = {"subway", "light_rail", "monorail"}
# Metro lines that are mapped as trains.
METRO = re.compile(r"경의|중앙선|수인|분당|경춘|경강|서해|공항철도|동해선|대경선|수도권 전철|광역전철|GTX")
FAST = re.compile(r"급행|직통|특급|express", re.IGNORECASE)


class Relations(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.lines = []

    def relation(self, r):
        tags = r.tags
        route = tags.get("route")
        if tags.get("type") != "route":
            return
        name = tags.get("name:ko") or tags.get("name") or ""
        if route == "train":
            if not METRO.search(name + " " + (tags.get("network") or "")):
                return
        elif route not in ROUTES:
            return
        # A fast service skips stations; the stopping one serves them all.
        if FAST.search(name):
            return
        stops = [m.ref for m in r.members if m.type == "n" and m.role.startswith("stop")]
        if len(stops) < 2:
            stops = [m.ref for m in r.members if m.type == "n" and m.role.startswith("platform")]
        colour = tags.get("colour") or ""
        if not re.fullmatch(r"#[0-9a-fA-F]{6}", colour):
            colour = "#888888"
        short = re.split(r"\s*[:(（]", name)[0].strip()
        ref = tags.get("ref") or ""
        if re.fullmatch(r"\d", ref) and "호선" not in short:
            short = f"{short} {ref}호선".strip()
        self.lines.append({"name": short or ref, "full": name, "route": route, "colour": colour, "ids": stops})


class Stations(osmium.SimpleHandler):
    def __init__(self, wanted):
        super().__init__()
        self.wanted = wanted
        self.found = {}
        self.exits = []

    def node(self, n):
        ref = n.tags.get("ref") or ""
        if n.tags.get("railway") == "subway_entrance" and ref:
            self.exits.append([ref, round(n.location.lat, 5), round(n.location.lon, 5)])
        if n.id not in self.wanted:
            return
        name = n.tags.get("name:ko") or n.tags.get("name") or ""
        name = re.sub(r"\s*\(.*?\)\s*$", "", name).strip()
        if len(name) > 2 and name.endswith("역"):
            name = name[:-1]
        if name:
            self.found[n.id] = [name, round(n.location.lat, 5), round(n.location.lon, 5)]


relations = Relations()
relations.apply_file(sys.argv[1])
stations = Stations({i for line in relations.lines for i in line["ids"]})
stations.apply_file(sys.argv[1])
out = []
for line in relations.lines:
    stops = [stations.found[i] for i in line.pop("ids") if i in stations.found]
    print(f"{line['route']:9} {len(stops):3} {line['full']}")
    if len(stops) >= 2:
        out.append({"name": line["name"], "colour": line["colour"], "stops": stops})
with open(sys.argv[2], "w", encoding="utf-8") as f:
    json.dump({"lines": out, "exits": stations.exits}, f, ensure_ascii=False, separators=(",", ":"))
print(len(out), "lines", len(stations.exits), "exits")
if len(out) < 20:
    sys.exit("far too few lines: the data is wrong")
