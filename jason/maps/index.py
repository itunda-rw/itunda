"""Builds Jason's place search list from raw OpenStreetMap data: name, english name, kind, lat, lon."""
import sys

import osmium

SOUTH, WEST, NORTH, EAST = (float(x) for x in sys.argv[2:6])
KINDS = ("railway", "place", "amenity", "shop", "tourism", "leisure", "office", "building", "aeroway", "historic")
SKIP = {"bench", "waste_basket", "parking_space", "bicycle_parking", "toilets", "vending_machine"}


class Places(osmium.SimpleHandler):
    def __init__(self, out):
        super().__init__()
        self.out = out
        self.seen = set()
        self.count = 0

    def add(self, tags, location):
        name = tags.get("name:ko") or tags.get("name")
        if not name or not (SOUTH <= location.lat <= NORTH and WEST <= location.lon <= EAST):
            return
        kind = next((tags.get(k) for k in KINDS if tags.get(k) and tags.get(k) not in SKIP), None)
        if not kind:
            return
        if tags.get("railway") in ("station", "halt"):
            kind = "station"
        elif tags.get("railway"):
            return
        # A station or campus is mapped several times over; one is enough.
        key = (name, round(location.lat, 3), round(location.lon, 3))
        if key in self.seen:
            return
        self.seen.add(key)
        fields = [name, tags.get("name:en") or "", kind, f"{location.lat:.5f}", f"{location.lon:.5f}"]
        self.out.write("\t".join(f.replace("\t", " ").replace("\n", " ") for f in fields) + "\n")
        self.count += 1

    def node(self, n):
        self.add(n.tags, n.location)

    def way(self, w):
        points = [n.location for n in w.nodes if n.location.valid()]
        if points:
            self.add(w.tags, points[len(points) // 2])


with open(sys.argv[1] + ".places.tsv", "w", encoding="utf-8") as out:
    handler = Places(out)
    handler.apply_file(sys.argv[1], locations=True)
    print(handler.count, "places")
    if handler.count < 5000:
        sys.exit("far too few places: the data or the box is wrong")
