"""
itunda's estimated house numbers. NOT official addresses: the app says so wherever it shows one.

Along a named street the numbers follow the City of Kigali's rule (Instructions 01/2012, Official Gazette 31 of
2013): buildings in their order from the start of the street, odd on the left, even on the right. The rule does
not say which end is the start; here it is the end nearer the middle of Kigali. The rule covers only Kigali and
only buildings on a street: applying it to other towns, and numbering the rest within their village (in an order
that keeps neighbours' numbers close), are itunda's own conventions.

File "NUM1", big-endian: magic, rows, cols, south, west (millionths), names N, records R
rows*cols+1 ints: where each square's records start
R records of 6 bytes: north and east within the square (1/256 of it), number (u16), name (u16)
N names: kind (0 street, 1 village), south, west, north, east (millionths), length (u16), UTF-8

    python3 house_numbers.py RWANDA.osm.pbf BUILDINGS(.shp) VILLAGES.shp OUT.bin SOUTH WEST NORTH EAST
"""
import heapq
import math
import struct
import sys
from array import array
from collections import defaultdict

CENTRE = (-1.944, 30.062)
REACH = 40.0  # metres from a street within which a building is numbered along it
APART = 5_000.0  # stretches of one name this far from each other are different streets
SQUARE = 2_000  # millionths of a degree, about 220 m
BUCKET = 0.001


def metres(a, b):
    north = (b[0] - a[0]) * 111_320
    east = (b[1] - a[1]) * 111_320 * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(north, east)


def pieces(ways):
    """The ways of one name (lists of (lat, lon)) gathered into streets: groups that touch or nearly do."""
    groups = []
    for way in ways:
        near = [g for g in groups if any(metres(p, q) < APART for w in g for p in (w[0], w[-1]) for q in (way[0], way[-1]))]
        merged = [way]
        for g in near:
            merged += g
            groups.remove(g)
        groups.append(merged)
    return groups


def along(ways):
    """Segments (a, b, how far along the street a is), each pointing away from the start of the street."""
    links = defaultdict(list)
    for way in ways:
        for a, b in zip(way, way[1:]):
            if a != b:
                links[a].append(b)
                links[b].append(a)
    far, done, before = {}, set(), 0.0
    # A street may be in unconnected pieces: each starts at its end nearest the centre, and the count runs on.
    for start in sorted(links, key=lambda p: (len(links[p]) != 1, metres(CENTRE, p))):
        if start in far:
            continue
        far[start], queue, longest = before, [(before, start)], before
        while queue:
            d, p = heapq.heappop(queue)
            if p in done:
                continue
            done.add(p)
            longest = max(longest, d)
            for q in links[p]:
                e = d + metres(p, q)
                if e < far.get(q, math.inf):
                    far[q] = e
                    heapq.heappush(queue, (e, q))
        before = longest + 1
    segments = []
    for way in ways:
        for a, b in zip(way, way[1:]):
            if a != b:
                if far[b] < far[a]:
                    a, b = b, a
                segments.append((a, b, far[a]))
    return segments


def place(point, a, b):
    """(metres off the segment, metres along it, whether the point is on its left)."""
    scale = math.cos(math.radians(a[0])) * 111_320
    bx, by = (b[1] - a[1]) * scale, (b[0] - a[0]) * 111_320
    px, py = (point[1] - a[1]) * scale, (point[0] - a[0]) * 111_320
    t = max(0.0, min(1.0, (px * bx + py * by) / (bx * bx + by * by)))
    return math.hypot(px - t * bx, py - t * by), t * math.hypot(bx, by), bx * py - by * px > 0


def hilbert(x, y, side=1024):
    """Place of a cell on a curve that visits neighbours one after another."""
    d, s = 0, side // 2
    while s:
        rx, ry = int(bool(x & s)), int(bool(y & s))
        d += s * s * ((3 * rx) ^ ry)
        if not ry:
            if rx:
                x, y = s - 1 - x, s - 1 - y
            x, y = y, x
        s //= 2
    return d


def number(streets, buildings, village_at):
    """streets: {name: [way, ...]}; buildings: iterable of (lat, lon); village_at: point -> name or None.
    Returns ([(kind, name)], [(lat, lon, number, name index)])."""
    names, segments, grid = [], [], defaultdict(list)
    for name, ways in streets.items():
        for group in pieces(ways):
            for a, b, start in along(group):
                i = len(segments)
                segments.append((a, b, start, len(names)))
                pad = REACH / 110_000
                for row in range(math.floor((min(a[0], b[0]) - pad) / BUCKET), math.floor((max(a[0], b[0]) + pad) / BUCKET) + 1):
                    for col in range(math.floor((min(a[1], b[1]) - pad) / BUCKET), math.floor((max(a[1], b[1]) + pad) / BUCKET) + 1):
                        grid[row, col].append(i)
            names.append((0, name))
    sides, villages, ids = defaultdict(list), defaultdict(list), {}
    for lat, lon in buildings:
        best = None
        for i in grid.get((math.floor(lat / BUCKET), math.floor(lon / BUCKET)), ()):
            a, b, start, street = segments[i]
            off, on, left = place((lat, lon), a, b)
            if off <= REACH and (best is None or off < best[0]):
                best = (off, start + on, left, street)
        if best:
            sides[best[3], best[2]].append((best[1], lat, lon))
        else:
            village = village_at(lat, lon)
            if village:
                villages[village].append((lat, lon))
    records = []
    for (street, left), row in sides.items():
        for i, (_, lat, lon) in enumerate(sorted(row)[:32_000]):
            records.append((lat, lon, 2 * i + (1 if left else 2), street))
    for village in sorted(villages):
        here = villages[village]
        south, west = min(p[0] for p in here), min(p[1] for p in here)
        wide = max(max(p[0] - south for p in here), max(p[1] - west for p in here)) or 1
        here.sort(key=lambda p: (hilbert(int((p[1] - west) / wide * 1023), int((p[0] - south) / wide * 1023)), p))
        ids[village] = len(names)
        names.append((1, village))
        records += [(lat, lon, i + 1, ids[village]) for i, (lat, lon) in enumerate(here[:65_535])]
    return names, records


def pack(names, records, box):
    if len(names) > 65_535:
        raise ValueError("too many names for two bytes")
    south, west, north, east = (round(v * 1e6) for v in box)
    rows, cols = (north - south) // SQUARE + 1, (east - west) // SQUARE + 1
    keyed = []
    bounds = [None] * len(names)
    for lat, lon, no, name in records:
        y, x = round(lat * 1e6) - south, round(lon * 1e6) - west
        if not (0 <= y <= north - south and 0 <= x <= east - west):
            continue
        keyed.append(((y // SQUARE) * cols + x // SQUARE, (y % SQUARE) * 256 // SQUARE, (x % SQUARE) * 256 // SQUARE, no, name))
        b = bounds[name]
        bounds[name] = (y, x, y, x) if b is None else (min(b[0], y), min(b[1], x), max(b[2], y), max(b[3], x))
    keyed.sort()
    starts = array("i", bytes(4 * (rows * cols + 1)))
    for square, *_ in keyed:
        starts[square + 1] += 1
    for i in range(1, len(starts)):
        starts[i] += starts[i - 1]
    if sys.byteorder == "little":
        starts.byteswap()
    out = bytearray(b"NUM1" + struct.pack(">iiiiii", rows, cols, south, west, len(names), len(keyed)))
    out += starts.tobytes()
    for _, y, x, no, name in keyed:
        out += struct.pack(">BBHH", y, x, no, name)
    for (kind, text), b in zip(names, bounds):
        b = b or (0, 0, 0, 0)
        words = text.encode()
        out += struct.pack(">BiiiiH", kind, b[0] + south, b[1] + west, b[2] + south, b[3] + west, len(words)) + words
    return bytes(out)


def main(source, footprints, shapes, target, box):
    import osmium
    import shapefile
    from extra import Villages, read_villages

    streets = defaultdict(list)

    class Streets(osmium.SimpleHandler):
        def way(self, w):
            name = w.tags.get("name")
            if name and w.tags.get("highway") and w.tags.get("highway") not in ("bus_stop", "motorway"):
                points = [(n.location.lat, n.location.lon) for n in w.nodes if n.location.valid()]
                if len(points) > 1:
                    streets[name.strip()].append(points)

    Streets().apply_file(source, locations=True)
    areas = Villages(read_villages(shapes))

    def village_at(lat, lon):
        found = areas.at(lat, lon)
        return ", ".join(found) if found else None

    def buildings():
        with shapefile.Reader(footprints) as reader:
            for shape in reader.iterShapes():
                ring = shape.points[: shape.parts[1] if len(shape.parts) > 1 else None]
                west, south, east, north = shape.bbox
                # Smaller than a small room each way round: a shed or a latrine, not somewhere to send anyone.
                if (north - south) * (east - west) * 111_320 ** 2 >= 25:
                    yield sum(p[1] for p in ring) / len(ring), sum(p[0] for p in ring) / len(ring)

    names, records = number(streets, buildings(), village_at)
    data = pack(names, records, box)
    with open(target, "wb") as out:
        out.write(data)
    on_street = sum(1 for r in records if names[r[3]][0] == 0)
    print("NUMBERS:", len(records), "buildings,", on_street, "along streets;", len(names), "names;", len(data), "bytes")
    if len(records) < 500_000:
        sys.exit("far too few numbered buildings")


if __name__ == "__main__":
    main(*sys.argv[1:5], tuple(float(x) for x in sys.argv[5:9]))
