"""Builds itunda Maps' place search database from raw OpenStreetMap data."""
import sqlite3
import sys

import osmium

SOUTH, WEST, NORTH, EAST = (float(x) for x in sys.argv[3:7])
KINDS = ("railway", "place", "amenity", "shop", "tourism", "leisure", "office", "building", "aeroway", "historic", "highway")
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
        name = tags.get("name") or tags.get("name:en") or tags.get("name:rw")
        if not name or not (SOUTH <= location.lat <= NORTH and WEST <= location.lon <= EAST):
            return
        kind = next((tags.get(k) for k in KINDS if tags.get(k) and tags.get(k) not in SKIP and k != "highway"), None)
        if tags.get("highway") == "bus_stop" or kind == "bus_station":
            kind = "bus_stop"
        if not kind:
            return
        # A station or campus is mapped several times over; one is enough.
        key = (name, round(location.lat, 3), round(location.lon, 3))
        if key in self.seen:
            return
        self.seen.add(key)
        # Every other name it goes by, so that it is found in Kinyarwanda, English or French.
        others = [tags.get(k) for k in ("name:en", "name:rw", "name:fr", "alt_name", "brand", "operator")]
        english = " / ".join(dict.fromkeys(o for o in others if o and o != name))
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
if handler.count < 5000:
    sys.exit("far too few places: the data or the box is wrong")
