"""Builds itunda Maps' place search database from raw OpenStreetMap data."""
import sqlite3
import sys

import osmium

KINDS = ("place", "amenity", "shop", "healthcare", "tourism", "leisure", "office", "craft", "building", "aeroway", "historic")
SKIP = {"bench", "waste_basket", "parking_space", "bicycle_parking", "toilets", "vending_machine", "fixme"}
# Worth finding nearby even when nobody has given them a name.
NAMELESS = {"fuel", "atm", "bus_stop", "motorcycle_taxi", "pharmacy", "marketplace", "police", "hospital", "bank"}
# Rwanda's administrative levels.
AREAS = {"4": "province", "6": "district", "8": "sector", "9": "cell"}


def plain(text):
    """The same folding the app applies to what is typed."""
    return "".join(c for c in text.lower() if c.isalnum())


class Places(osmium.SimpleHandler):
    def __init__(self, db, box):
        super().__init__()
        self.db = db
        self.box = box
        self.seen = set()
        self.count = 0

    def insert(self, name, tags, lat, lon, kind, grain=3):
        south, west, north, east = self.box
        if not (south <= lat <= north and west <= lon <= east):
            return
        # A campus or a long street is mapped several times over; one is enough.
        key = (name, kind, round(lat, grain), round(lon, grain))
        if key in self.seen:
            return
        self.seen.add(key)
        # Every other name it goes by, so that it is found in Kinyarwanda, English or French.
        others = [tags.get(k) for k in ("name:en", "name:rw", "name:fr", "alt_name", "brand", "operator")]
        english = " / ".join(dict.fromkeys(o for o in others if o and o != name))
        street = " ".join(p for p in (tags.get("addr:housenumber"), tags.get("addr:street")) if p)
        row = (name, english, kind, round(lat, 5), round(lon, 5), plain(name), plain(english),
               tags.get("phone") or tags.get("contact:phone") or "", tags.get("opening_hours") or "",
               tags.get("website") or tags.get("contact:website") or "", street)
        self.db.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", row)
        self.count += 1

    def add(self, tags, location):
        name = tags.get("name") or tags.get("name:en") or tags.get("name:rw") or ""
        kind = next((tags.get(k) for k in KINDS if tags.get(k) and tags.get(k) not in SKIP), None)
        if tags.get("highway") == "bus_stop" or kind == "bus_station":
            kind = "bus_stop"
        if kind and (name or kind in NAMELESS):
            self.insert(name, tags, location.lat, location.lon, kind, 3 if name else 4)

    def node(self, n):
        self.add(n.tags, n.location)

    def way(self, w):
        points = [n.location for n in w.nodes if n.location.valid()]
        if not points:
            return
        middle = points[len(points) // 2]
        name = w.tags.get("name")
        if w.tags.get("highway") and w.tags.get("highway") != "bus_stop":
            if name:
                self.insert(name, w.tags, middle.lat, middle.lon, "street", 2)
            return
        # A building or a compound is found at its middle, not at one of its corners.
        lat = sum(p.lat for p in points) / len(points)
        lon = sum(p.lon for p in points) / len(points)
        self.add(w.tags, osmium.osm.Location(lon, lat))

    def relation(self, r):
        level = AREAS.get(r.tags.get("admin_level", ""))
        name = r.tags.get("name")
        if r.tags.get("boundary") == "administrative" and level and name:
            self.areas.append((name, level, dict(r.tags), [m.ref for m in r.members if m.type == "w"]))


class Ways(osmium.SimpleHandler):
    """The middle of each boundary way, to place the area's name."""

    def __init__(self, wanted):
        super().__init__()
        self.wanted = wanted
        self.points = {}

    def way(self, w):
        if w.id in self.wanted:
            self.points[w.id] = [(n.location.lat, n.location.lon) for n in w.nodes if n.location.valid()]


def build(source, target, box):
    db = sqlite3.connect(target)
    db.execute("DROP TABLE IF EXISTS places")
    db.execute("CREATE TABLE places (name TEXT, english TEXT, kind TEXT, lat REAL, lon REAL, key TEXT, english_key TEXT,"
               " phone TEXT, hours TEXT, website TEXT, street TEXT)")
    handler = Places(db, box)
    handler.areas = []
    handler.apply_file(source, locations=True)
    ways = Ways({ref for *_, refs in handler.areas for ref in refs})
    ways.apply_file(source, locations=True)
    for name, level, tags, refs in handler.areas:
        points = [p for ref in refs for p in ways.points.get(ref, [])]
        if points:
            lat = sum(p[0] for p in points) / len(points)
            lon = sum(p[1] for p in points) / len(points)
            handler.insert(name, tags, lat, lon, level)
    db.execute("CREATE INDEX around ON places (kind, lat)")
    db.commit()
    kinds = dict(db.execute("SELECT kind, count(*) FROM places WHERE kind IN ('street','district','sector','cell','motorcycle_taxi','atm') GROUP BY kind"))
    db.close()
    print(handler.count, "places;", kinds)
    return handler.count


if __name__ == "__main__":
    if build(sys.argv[1], sys.argv[2], tuple(float(x) for x in sys.argv[3:7])) < 5000:
        sys.exit("far too few places: the data or the box is wrong")
