"""
Who lives where: the outline of every village, sector and district, so that the app can say which one a point is
in and draw it. From the World Bank data catalog 0041453 (boundaries of 2012), CC BY 4.0.

    python3 areas.py OUT.db VILLAGES.shp SECTORS.shp DISTRICTS.shp

A shape is stored as big-endian int32s: the number of rings, then each ring as its length and lat, lon pairs in
millionths of a degree.
"""
import os
import sqlite3
import struct
import sys


# About four metres for a village and twelve for the larger areas: finer than a finger.
FINE, COARSE = 0.00004, 0.00012


def plain(text):
    """The same folding the app applies to what is typed (as in index.py, which needs more than is here)."""
    return "".join(c for c in text.lower() if c.isalnum())


def thin(points, tolerance):
    """Douglas and Peucker: drops the corners that the line hardly turns at."""
    if len(points) < 5:
        return points
    # A ring ends where it starts, so it is cut at the corner farthest from there first.
    x0, y0 = points[0]
    far = max(range(len(points)), key=lambda i: (points[i][0] - x0) ** 2 + (points[i][1] - y0) ** 2)
    keep = {0, far, len(points) - 1}
    todo = [(0, far), (far, len(points) - 1)]
    while todo:
        a, b = todo.pop()
        (ax, ay), (bx, by) = points[a], points[b]
        dx, dy = bx - ax, by - ay
        length = (dx * dx + dy * dy) ** 0.5
        worst, at = tolerance, None
        for i in range(a + 1, b):
            px, py = points[i]
            off = abs(dx * (py - ay) - dy * (px - ax)) / length if length else ((px - ax) ** 2 + (py - ay) ** 2) ** 0.5
            if off > worst:
                worst, at = off, i
        if at is not None:
            keep.add(at)
            todo += [(a, at), (at, b)]
    return [points[i] for i in sorted(keep)]


def pack(rings):
    out = [struct.pack(">i", len(rings))]
    for ring in rings:
        out.append(struct.pack(">i", len(ring)))
        out += [struct.pack(">ii", round(lat * 1e6), round(lon * 1e6)) for lon, lat in ring]
    return b"".join(out)


def read(path):
    """Yields (fields in lower case, rings of (lon, lat) in degrees)."""
    import shapefile  # pyshp
    from pyproj import CRS, Transformer

    reader = shapefile.Reader(path)
    prj = CRS.from_wkt(open(path[:-4] + ".prj").read())
    turn = None if prj.is_geographic else Transformer.from_crs(prj, 4326, always_xy=True)
    print("AREA FIELDS:", path.rsplit("/", 1)[-1], reader.records()[0].as_dict())
    for item in reader.iterShapeRecords():
        points = item.shape.points
        if turn:
            points = list(zip(*turn.transform([p[0] for p in points], [p[1] for p in points])))
        starts = list(item.shape.parts) + [len(points)]
        rings = [points[a:b] for a, b in zip(starts, starts[1:])]
        yield {k.lower(): str(v).strip() for k, v in item.record.as_dict().items()}, rings


def build(target, villages, sectors, districts):
    if os.path.exists(target):
        os.remove(target)
    db = sqlite3.connect(target)
    db.execute("CREATE TABLE area (level TEXT, name TEXT, key TEXT, cell TEXT, sector TEXT, district TEXT,"
               " south REAL, west REAL, north REAL, east REAL, shape BLOB)")
    counts = {}
    for level, path, tolerance in (("village", villages, FINE), ("sector", sectors, COARSE), ("district", districts, COARSE)):
        for fields, rings in read(path):
            # The two publishers head their columns differently.
            name = fields.get("name") or fields.get("village") if level == "village" else fields.get(level) or fields.get("name")
            if level == "village":
                fields = dict(fields, cell=fields.get("cell") or fields.get("cellule", ""))
                # A village nobody can place is no address.
                if not (fields.get("cell") and fields.get("sector") and fields.get("district")):
                    continue
                if name and name.isupper():
                    fields = {k: v.title() for k, v in fields.items()}
                    name = name.title()
            rings = [r for r in (thin(r, tolerance) for r in rings) if len(r) > 3]
            if not name or not rings:
                continue
            xs = [x for ring in rings for x, _ in ring]
            ys = [y for ring in rings for _, y in ring]
            db.execute("INSERT INTO area VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                       (level, name, plain(name), fields.get("cell", ""), fields.get("sector", ""),
                        fields.get("district", ""), min(ys), min(xs), max(ys), max(xs), pack(rings)))
            counts[level] = counts.get(level, 0) + 1
    db.execute("CREATE INDEX area_south ON area (level, south)")
    db.execute("CREATE INDEX area_key ON area (level, key)")
    db.commit()
    db.close()
    print("AREAS:", counts)
    if counts.get("village", 0) < 10000 or counts.get("sector", 0) < 400 or counts.get("district", 0) != 30:
        sys.exit("areas are missing: a file or its fields are not what was expected")


if __name__ == "__main__":
    build(*sys.argv[1:5])
