"""Builds Jason's place search database from raw OpenStreetMap data."""
import sqlite3
import sys

import osmium

SOUTH, WEST, NORTH, EAST = (float(x) for x in sys.argv[3:7])
KINDS = ("railway", "place", "amenity", "shop", "tourism", "leisure", "office", "building", "aeroway", "historic")
SKIP = {"bench", "waste_basket", "parking_space", "bicycle_parking", "toilets", "vending_machine"}


def plain(text):
    """The same folding the app applies to what is typed."""
    return "".join(c for c in text.lower() if c.isalnum())


class Places(osmium.SimpleHandler):
    def __init__(self, db):
        super().__init__()
        self.db = db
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
        english = tags.get("name:en") or ""
        row = (name, english, kind, round(location.lat, 5), round(location.lon, 5), plain(name), plain(english))
        self.db.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?)", row)
        self.count += 1

    def node(self, n):
        self.add(n.tags, n.location)

    def way(self, w):
        points = [n.location for n in w.nodes if n.location.valid()]
        if points:
            self.add(w.tags, points[len(points) // 2])


db = sqlite3.connect(sys.argv[2])
db.execute("DROP TABLE IF EXISTS places")
db.execute("CREATE TABLE places (name TEXT, english TEXT, kind TEXT, lat REAL, lon REAL, key TEXT, english_key TEXT)")
handler = Places(db)
handler.apply_file(sys.argv[1], locations=True)
db.execute("CREATE INDEX around ON places (kind, lat)")
db.commit()
db.close()
print(handler.count, "places")
if handler.count < 100000:
    sys.exit("far too few places: the data or the box is wrong")
