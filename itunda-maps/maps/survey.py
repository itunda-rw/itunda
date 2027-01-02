"""
Kigali's street and building names from the large-scale topographic map that the National Land Authority serves
on geodata.rw (no licence is stated there; credit: National Land Authority).

    python3 survey.py DIR RWANDA.osm.pbf

Fetches survey-roads.geojson and survey-buildings.geojson into DIR (kept if already there) and gives each unnamed
OpenStreetMap road that runs along a surveyed street that street's name, rewriting the .pbf, so that the map,
search, routes and house numbers all learn it. A name OpenStreetMap already has is never changed.
"""
import json
import math
import os
import re
import sys
from collections import Counter, defaultdict

SERVICE = "https://geodata.rw/server/rest/services/"
ROADS = SERVICE + "TopographicMap_Transportation_1k/MapServer/34"
BUILDINGS = SERVICE + "TopographicMap_Buildings_1k/MapServer/58"
CLOSE = 12.0  # metres
ALONG = math.cos(math.radians(30))
BUCKET = 0.0005
NOT_STREETS = {"footway", "path", "steps", "cycleway", "pedestrian", "bridleway", "motorway", "bus_stop", "platform", "proposed"}
KINDS = {"st": "Street", "str": "Street", "street": "Street", "rd": "Road", "road": "Road", "ave": "Avenue", "av": "Avenue",
         "avenue": "Avenue", "blvd": "Boulevard", "boulevard": "Boulevard"}
CODE = re.compile(r"(kg|kk|kn)\s*(\d+[a-z]?)\s*([a-z]*)\.?$", re.IGNORECASE)


def tidy(name):
    """ "kk 199 st" is "KK 199 Street"; anything that is not a street code with its number is left alone (None)."""
    found = CODE.match(" ".join(str(name).split()))
    if not found or (found[3] and found[3].lower() not in KINDS):
        return None
    return f"{found[1].upper()} {found[2].upper()} {KINDS.get(found[3].lower(), 'Street')}"


def flat(point):
    """(lat, lon) in metres, near enough across a city."""
    return point[1] * 111_250, point[0] * 111_320


def grid_of(lines):
    """lines: (name, [(lat, lon), ...])."""
    grid = defaultdict(list)
    for name, points in lines:
        for a, b in zip(points, points[1:]):
            pad = CLOSE / 110_000
            for row in range(math.floor((min(a[0], b[0]) - pad) / BUCKET), math.floor((max(a[0], b[0]) + pad) / BUCKET) + 1):
                for col in range(math.floor((min(a[1], b[1]) - pad) / BUCKET), math.floor((max(a[1], b[1]) + pad) / BUCKET) + 1):
                    grid[row, col].append((name, flat(a), flat(b)))
    return grid


def samples(points):
    """Points every few metres along a way, each with the way's direction there."""
    for a, b in zip(points, points[1:]):
        (ax, ay), (bx, by) = flat(a), flat(b)
        length = math.hypot(bx - ax, by - ay)
        if not length:
            continue
        pieces = max(1, round(length / 10))
        for i in range(pieces):
            t = (i + 0.5) / pieces
            yield (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t), ((bx - ax) / length, (by - ay) / length)


def name_for(points, grid):
    """The surveyed street this way runs along for most of its length, or None."""
    votes, total = Counter(), 0
    for point, (ux, uy) in samples(points):
        total += 1
        px, py = flat(point)
        best = None
        for name, (ax, ay), (bx, by) in grid.get((math.floor(point[0] / BUCKET), math.floor(point[1] / BUCKET)), ()):
            dx, dy = bx - ax, by - ay
            length = math.hypot(dx, dy)
            # A street that only crosses this one is not it.
            if not length or abs(dx * ux + dy * uy) / length < ALONG:
                continue
            t = max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / (length * length)))
            off = math.hypot(px - ax - t * dx, py - ay - t * dy)
            if off <= CLOSE and (best is None or off < best[0]):
                best = (off, name)
        if best:
            votes[best[1]] += 1
    if not votes:
        return None
    name, count = votes.most_common(1)[0]
    return name if count >= 0.7 * total else None


def fetch(layer, column, target):
    from nsdi import ask

    if os.path.exists(target):
        return
    found = []
    while True:
        page = ask(layer + "/query", where=f"{column} IS NOT NULL", outFields=column, outSR=4326, f="geojson",
                   orderByFields="objectid", resultOffset=len(found), resultRecordCount=1000)
        batch = page.get("features", [])
        found += batch
        more = page.get("exceededTransferLimit") or (page.get("properties") or {}).get("exceededTransferLimit")
        if not batch or (len(batch) < 1000 and not more):
            break
    print("SURVEY:", column, len(found))
    if len(found) < 5000:
        sys.exit("SURVEY: far too little came back")
    with open(target + ".part", "w", encoding="utf-8") as out:
        json.dump({"type": "FeatureCollection", "features": found}, out)
    os.replace(target + ".part", target)


def streets(path):
    with open(path, encoding="utf-8") as file:
        features = json.load(file)["features"]
    for feature in features:
        name = tidy(feature["properties"].get("roadname") or "")
        shape = feature.get("geometry")
        if name and shape:
            lines = [shape["coordinates"]] if shape["type"] == "LineString" else shape["coordinates"]
            for line in lines:
                yield name, [(p[1], p[0]) for p in line]


def main(folder, pbf):
    import osmium

    roads = os.path.join(folder, "survey-roads.geojson")
    fetch(ROADS, "roadname", roads)
    fetch(BUILDINGS, "buildingname", os.path.join(folder, "survey-buildings.geojson"))
    grid = grid_of(streets(roads))
    names = {}

    class Find(osmium.SimpleHandler):
        def way(self, w):
            kind = w.tags.get("highway")
            if not kind or kind in NOT_STREETS or w.tags.get("name"):
                return
            points = [(n.location.lat, n.location.lon) for n in w.nodes if n.location.valid()]
            name = len(points) > 1 and name_for(points, grid)
            if name:
                names[w.id] = name

    Find().apply_file(pbf, locations=True)
    print("SURVEY:", len(names), "unnamed roads given a name,", len(set(names.values())), "different names")
    if not names:
        sys.exit("SURVEY: no road matched")
    target = pbf.replace(".osm.pbf", ".named.osm.pbf")

    class Write(osmium.SimpleHandler):
        def __init__(self, writer):
            super().__init__()
            self.writer = writer

        def node(self, n):
            self.writer.add_node(n)

        def way(self, w):
            if w.id in names:
                w = w.replace(tags=dict({t.k: t.v for t in w.tags}, name=names[w.id]))
            self.writer.add_way(w)

        def relation(self, r):
            self.writer.add_relation(r)

    writer = osmium.SimpleWriter(target)
    Write(writer).apply_file(pbf)
    writer.close()
    os.replace(target, pbf)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
