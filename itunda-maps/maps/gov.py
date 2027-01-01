"""
Adds what the Rwanda Ministry of Infrastructure's geoportal publishes (geoportal.mininfra.gov.rw, "Download GIS
data"; no licence is stated) and the map does not have yet: health facilities, schools, cultural sites, bus
terminals, places of worship, sports facilities and industrial parks.

    python3 -I gov.py PLACES.db MORE.geojson health=Health.zip education=Edu.zip culture=Cul.zip station=Bus.zip

The archives are read in memory: nothing is unpacked onto the disk under a name of their choosing.
"""
import io
import json
import math
import sqlite3
import sys
import zipfile
from collections import Counter

import shapefile  # pyshp
from pyproj import CRS, Transformer

BOX = (-2.85, 28.85, -1.04, 30.91)
# Kinds that would be the same thing on the ground.
ALIKE = {
    "health": {"hospital", "clinic", "doctors", "dentist", "pharmacy"},
    "education": {"school", "university", "college", "kindergarten"},
    "culture": {"attraction", "museum", "memorial", "monument", "artwork"},
    "station": {"bus_stop"},
    "religion": {"place_of_worship"},
    "sport": {"stadium", "sports_centre", "pitch"},
    "industry": {"industrial"},
    "tourism": {"attraction", "museum", "monument", "viewpoint", "hotel", "guest_house", "park"},
    "trade": {"marketplace", "trading_centre"},
    "office": {"government", "townhall"},
    "memorial": {"memorial", "monument", "museum", "attraction"},
    "airport": {"aerodrome"},
    "building": set(),  # only its name can tell whether it is already there
}


def plain(text):
    return "".join(c for c in text.lower() if c.isalnum())


def points_of(coordinates):
    """Every [lon, lat] in GeoJSON coordinates, however deeply nested; nothing for an empty or missing shape."""
    if not coordinates:
        return
    if isinstance(coordinates[0], (int, float)):
        yield coordinates
        return
    for part in coordinates:
        yield from points_of(part)


def records(path):
    """Yields (fields with lower-case names, lat, lon) for each thing in a GeoJSON file or an archive of shapefiles."""
    if path.endswith(".geojson"):
        with open(path, encoding="utf-8") as file:
            found = json.load(file)["features"]
        print("GOV FIELDS:", path.rsplit("/", 1)[-1], len(found), found[0]["properties"] if found else {})
        for feature in found:
            corners = list(points_of((feature.get("geometry") or {}).get("coordinates")))
            if not corners:
                continue  # listed, but nowhere
            xs, ys = [c[0] for c in corners], [c[1] for c in corners]
            fields = {k.lower(): str(v).strip() for k, v in feature["properties"].items() if v is not None}
            yield fields, (min(ys) + max(ys)) / 2, (min(xs) + max(xs)) / 2
        return
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        for name in (n for n in names if n.lower().endswith(".shp")):
            stem = name[:-4]
            part = {e: next((n for n in names if n.lower() == (stem + "." + e).lower()), None) for e in ("shp", "shx", "dbf", "prj")}
            if not part["dbf"]:
                continue
            files = {e: io.BytesIO(archive.read(n)) for e, n in part.items() if n and e != "prj"}
            reader = shapefile.Reader(encodingErrors="replace", **files)
            turn = None
            if part["prj"]:
                prj = CRS.from_wkt(archive.read(part["prj"]).decode("utf-8", "replace"))
                if not prj.is_geographic:
                    turn = Transformer.from_crs(prj, 4326, always_xy=True)
            print("GOV FIELDS:", name, len(reader), reader.record(0).as_dict() if len(reader) else {})
            for item in reader.iterShapeRecords():
                if not item.shape.points:
                    continue
                # A point is itself; an outline is marked at the middle of its box.
                xs, ys = [p[0] for p in item.shape.points], [p[1] for p in item.shape.points]
                x, y = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
                if turn:
                    x, y = turn.transform(x, y)
                yield {k.lower(): str(v).strip() for k, v in item.record.as_dict().items() if v is not None}, y, x


def name_of(fields):
    for key in ("name", "tradename", "facility_n", "facility", "fac_name", "school_nam", "schoolname", "school", "site_name", "sitename"):
        if fields.get(key):
            return fields[key]
    return next((v for k, v in fields.items() if v and ("name" in k or k.startswith("nom")) and not any(
        area in k for area in ("prov", "dist", "sect", "cell", "vill"))), "")


# Initials that stay in capitals when a name written all in capitals is put right.
INITIALS = {"GS", "EP", "ES", "TSS", "TVET", "ETO", "IPRC", "ADEPR", "EPR", "EAR", "APE", "HC", "DH", "CHUK", "CHUB", "II", "III"}


def tidy(text):
    """"E.P GITWE" becomes "E.P Gitwe", not "E.P gitwe" or "Gs Kabuga"."""
    if not text.isupper():
        return text
    return " ".join(w if w in INITIALS or "." in w else w.title() for w in text.split())


def titled(group, name, fields):
    """A health facility is listed by its place alone ("NYAMATA"), so its sort is said after it."""
    sort = fields.get("type") or fields.get("layer") or ""
    if group == "trade":
        word = "Market" if sort.lower() == "with market" else "Trading Centre"
        return tidy(name) if word.split()[0].lower() in name.lower() else tidy(name) + " " + word
    if group != "health" or not sort or any(
            word in plain(name) for word in ("hospital", "health", "clinic", "post", "pharmac", "centre", "center", "dispensary", "polyclinic")):
        return tidy(name)
    return tidy(name) + " " + tidy(sort)


def kind_of(group, name, fields):
    words = plain(name + " " + " ".join(v for k, v in fields.items() if "type" in k or "categ" in k or "level" in k))
    if group == "health":
        return "pharmacy" if "pharmac" in words else "hospital" if "hospital" in words else "clinic"
    if group == "education":
        return "university" if "universit" in words or "college" in words or "polytechnic" in words else "school"
    return {"culture": "attraction", "religion": "place_of_worship", "sport": "sports_centre",
            "industry": "industrial", "station": "bus_stop", "tourism": "attraction",
            "trade": "marketplace", "office": "government", "memorial": "memorial", "airport": "aerodrome", "building": "building"}[group]


def near(a, b, c, d):
    return math.hypot(a - c, (b - d) * math.cos(math.radians(a))) * 111_320


def main(places, more, sources):
    db = sqlite3.connect(places)
    with open(more, encoding="utf-8") as file:
        drawn = json.load(file)
    there = [(plain(n), k, lat, lon) for n, k, lat, lon in db.execute("SELECT name, kind, lat, lon FROM places")]
    grid = {}
    for row in there:
        grid.setdefault((int(row[2] * 100), int(row[3] * 100)), []).append(row)
    counts = Counter()
    for group, path in sources:
        for fields, lat, lon in records(path):
            name = " ".join(name_of(fields).split())
            if not name or not (BOX[0] <= lat <= BOX[2] and BOX[1] <= lon <= BOX[3]):
                counts[group + " unnamed or outside"] += 1
                continue
            # The file itself has lost its accented capital: "?glise".
            name = name.replace("?glise", "\u00c9glise")
            if "?" in name:
                counts[group + " garbled"] += 1
                continue
            name = titled(group, name, fields)
            gx, gy, key = int(lat * 100), int(lon * 100), plain(name)
            twin = any(
                (kind in ALIKE[group] and near(lat, lon, a, b) < 150) or (other == key and near(lat, lon, a, b) < 600)
                for dx in (-1, 0, 1) for dy in (-1, 0, 1) for other, kind, a, b in grid.get((gx + dx, gy + dy), ()))
            if twin:
                counts[group + " already there"] += 1
                continue
            kind = kind_of(group, name, fields)
            if group == "trade" and fields.get("type", "").lower() != "with market":
                kind = "trading_centre"
            street = ", ".join(x for x in (fields.get("village"), fields.get("sector"), fields.get("district")) if x)
            cursor = db.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                                (name, "", kind, round(lat, 5), round(lon, 5), key, "", "", "", "", street))
            db.execute("INSERT INTO added VALUES (?)", (cursor.lastrowid,))
            grid.setdefault((gx, gy), []).append((key, kind, lat, lon))
            # Thousands of building names are for search; as dots they would bury the map.
            if group != "building":
                drawn["features"].append({"type": "Feature", "properties": {"name": name, "kind": kind},
                                      "geometry": {"type": "Point", "coordinates": [round(lon, 5), round(lat, 5)]}})
            counts[group + " added"] += 1
    db.commit()
    db.close()
    with open(more, "w", encoding="utf-8") as out:
        json.dump(drawn, out, ensure_ascii=False, separators=(",", ":"))
    print("GOV:", dict(counts))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], [a.split("=", 1) for a in sys.argv[3:]])
