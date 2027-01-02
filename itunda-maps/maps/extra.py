"""Adds two open datasets to the place search built from OpenStreetMap.

- Villages of Rwanda (World Bank data catalog 0041453, boundaries of 2012), CC BY 4.0: a name to search for
  each village, and "village, sector, district" for every place inside one.
- Overture Maps places (overturemaps.org): businesses with phones and websites, CDLA Permissive 2.0, with
  Foursquare's share under Apache 2.0.

Also writes the Overture places that OpenStreetMap does not have, for the map to draw.
"""
import json
import math
import sqlite3
import sys
from collections import Counter, defaultdict

from index import plain

SURE = 0.5  # Overture's own guess that a place exists
CELL = 0.01

# What Overture calls a thing, to what the app calls it; the first word found wins.
KINDS = (
    ("pharmacy", "pharmacy"), ("hospital", "hospital"), ("clinic", "clinic"), ("doctor", "clinic"), ("dentist", "clinic"),
    ("atm", "atm"), ("bank", "bank"), ("money_transfer", "money_transfer"), ("gas_station", "fuel"), ("fuel", "fuel"),
    ("coffee", "cafe"), ("cafe", "cafe"), ("restaurant", "restaurant"), ("fast_food", "restaurant"), ("eatery", "restaurant"), ("bar", "bar"), ("lounge", "bar"), ("resort", "hotel"),
    ("bed_and_breakfast", "guest_house"), ("historic", "attraction"), ("shopping", "shop"),
    ("hotel", "hotel"), ("lodg", "hotel"), ("guest", "guest_house"), ("university", "university"), ("college", "college"),
    ("school", "school"), ("learning", "school"), ("education", "school"), ("church", "place_of_worship"), ("mosque", "place_of_worship"), ("worship", "place_of_worship"),
    ("religio", "place_of_worship"), ("police", "police"), ("government", "government"), ("embassy", "diplomatic"),
    ("supermarket", "supermarket"), ("grocery", "supermarket"), ("market", "marketplace"), ("museum", "museum"),
    ("attraction", "attraction"), ("park", "park"), ("store", "shop"), ("shop", "shop"), ("retail", "shop"),
)


def kind_of(category):
    words = (category or "").lower()
    # Whole words, so that a barber is not a bar and a car park is not a park.
    parts = set(words.split("_"))
    for word, kind in KINDS:
        if word in parts or ("_" in word and word in words) or (word in ("lodg", "religio") and word in words):
            return kind
    return "business"


def inside(lat, lon, ring):
    hit = False
    for (x1, y1), (x2, y2) in zip(ring, ring[1:]):
        if (y1 > lat) != (y2 > lat) and lon < (x2 - x1) * (lat - y1) / (y2 - y1) + x1:
            hit = not hit
    return hit


class Villages:
    """Which village a point is in."""

    def __init__(self, areas):
        """areas: (name, sector, district, rings), rings as closed lists of (lon, lat)."""
        self.areas = areas
        self.grid = defaultdict(list)
        for i, (*_, rings) in enumerate(areas):
            xs = [x for ring in rings for x, _ in ring]
            ys = [y for ring in rings for _, y in ring]
            for gx in range(int(min(xs) / CELL), int(max(xs) / CELL) + 1):
                for gy in range(math.floor(min(ys) / CELL), math.floor(max(ys) / CELL) + 1):
                    self.grid[gx, gy].append(i)

    def at(self, lat, lon):
        for i in self.grid.get((int(lon / CELL), math.floor(lat / CELL)), ()):
            name, sector, district, rings = self.areas[i]
            # Even-odd over all rings, so that holes are holes.
            if sum(inside(lat, lon, ring) for ring in rings) % 2:
                return name, sector, district
        return None


def read_villages(path):
    import shapefile  # pyshp
    from pyproj import CRS, Transformer

    reader = shapefile.Reader(path)
    names = [f[0] for f in reader.fields[1:]]
    print("VILLAGE FIELDS:", names, reader.records()[0].as_dict())
    prj = CRS.from_wkt(open(path[:-4] + ".prj").read())
    turn = None if prj.is_geographic else Transformer.from_crs(prj, 4326, always_xy=True)

    def pick(record, *wanted):
        lower = {k.lower(): v for k, v in record.as_dict().items()}
        return next((str(lower[w]).strip() for w in wanted if lower.get(w)), "")

    areas = []
    for item in reader.iterShapeRecords():
        points = item.shape.points
        if turn:
            points = list(zip(*turn.transform([p[0] for p in points], [p[1] for p in points])))
        starts = list(item.shape.parts) + [len(points)]
        rings = [points[a:b] for a, b in zip(starts, starts[1:])]
        name = pick(item.record, "village", "villagenam", "village_na", "name", "adm5_en", "nom_villag")
        if name and rings:
            areas.append((name, pick(item.record, "sector", "sect_name", "adm3_en", "nom_sect"),
                          pick(item.record, "district", "dist_name", "adm2_en", "nom_dist"), rings))
    return areas


def merge(db, villages, overture, target):
    known = defaultdict(list)
    for rowid, key, lat, lon, phone, website in db.execute("SELECT rowid, key, lat, lon, phone, website FROM places"):
        known[key].append((rowid, lat, lon, phone, website))
    drawn, added, merged, categories = [], 0, 0, Counter()
    # Which rows are not OpenStreetMap's, so that directions can leave them out.
    db.execute("CREATE TABLE added (id INTEGER PRIMARY KEY)")
    for feature in overture:
        p = feature["properties"]
        name = ((p.get("names") or {}).get("primary") or "").strip()
        lon, lat = feature["geometry"]["coordinates"]
        status = str(p.get("operating_status") or "")
        if not plain(name) or (p.get("confidence") or 0) < SURE or "closed" in status:
            continue
        where = villages.at(lat, lon)
        if where is None:
            continue  # over the border
        category = p.get("basic_category") or (p.get("taxonomy") or {}).get("primary") or ""
        categories[category] += 1
        phone = (p.get("phones") or [""])[0] or ""
        website = (p.get("websites") or [""])[0] or ""
        twin = next((r for r in known[plain(name)] if abs(r[1] - lat) < 0.002 and abs(r[2] - lon) < 0.002), None)
        if twin:
            db.execute("UPDATE places SET phone = ?, website = ? WHERE rowid = ?", (twin[3] or phone, twin[4] or website, twin[0]))
            merged += 1
            continue
        kind = kind_of(category)
        street = ((p.get("addresses") or [{}])[0] or {}).get("freeform") or ""
        cursor = db.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                            (name, "", kind, round(lat, 5), round(lon, 5), plain(name), "", phone, "", website, street))
        db.execute("INSERT INTO added VALUES (?)", (cursor.lastrowid,))
        known[plain(name)].append((cursor.lastrowid, lat, lon, phone, website))
        added += 1
        drawn.append({"type": "Feature", "properties": {"name": name, "kind": kind},
                      "geometry": {"type": "Point", "coordinates": [round(lon, 5), round(lat, 5)]}})
    # Every place says where it is, the way an address is given here: village, sector, district.
    rows = db.execute("SELECT rowid, lat, lon, street, kind FROM places").fetchall()
    for rowid, lat, lon, street, kind in rows:
        where = villages.at(lat, lon)
        if where and kind not in ("province", "district", "sector", "cell"):
            text = ", ".join(x for x in (street, *where) if x)
            db.execute("UPDATE places SET street = ? WHERE rowid = ?", (text, rowid))
    for name, sector, district, rings in villages.areas:
        ring = max(rings, key=len)
        lon = sum(x for x, _ in ring) / len(ring)
        lat = sum(y for _, y in ring) / len(ring)
        db.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                   (name, "", "umudugudu", round(lat, 5), round(lon, 5), plain(name), "", "", "", "",
                    ", ".join(x for x in (sector, district) if x)))
        # And its name on the map.
        drawn.append({"type": "Feature", "properties": {"name": name, "kind": "umudugudu"},
                      "geometry": {"type": "Point", "coordinates": [round(lon, 5), round(lat, 5)]}})
    db.commit()
    with open(target, "w", encoding="utf-8") as out:
        json.dump({"type": "FeatureCollection", "features": drawn}, out, ensure_ascii=False, separators=(",", ":"))
    print("EXTRA:", len(villages.areas), "villages;", added, "Overture places added,", merged, "matched ones already there")
    print("CATEGORIES:", categories.most_common(60))
    return added


def main(places, shapes, overture, target):
    with open(overture, encoding="utf-8") as file:
        features = json.load(file)["features"]
    db = sqlite3.connect(places)
    villages = Villages(read_villages(shapes))
    if len(villages.areas) < 10000:
        sys.exit("far too few villages: the file or its fields are not what was expected")
    if merge(db, villages, features, target) < 1000:
        sys.exit("far too few places from Overture")
    db.close()


if __name__ == "__main__":
    main(*sys.argv[1:5])
