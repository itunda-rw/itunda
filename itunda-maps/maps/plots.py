"""
Kigali's registered plots from the National Land Authority's map server (geodata.rw; no licence is stated there),
used only to give all the buildings of one plot one house number. Only the shape is asked for: no owner and no
UPI, and no shape goes into anything the app downloads.

    python3 plots.py OUT.plots      (a file that is already there is kept)

The file: for each plot, the count of its corners (u16) and then latitude, longitude in millionths (i32).
"""
import math
import os
import struct
import sys
from collections import defaultdict

SERVICE = "https://geodata.rw/server/rest/services/LAISData/Kigali_Parcels/FeatureServer"
BUCKET = 0.001


def pack(ring):
    """ring: [[lon, lat], ...] as the server gives it."""
    ring = ring[:65_535]
    return struct.pack(">H", len(ring)) + b"".join(struct.pack(">ii", round(p[1] * 1e6), round(p[0] * 1e6)) for p in ring)


def span(ring):
    xs, ys = [p[0] for p in ring], [p[1] for p in ring]
    return (max(xs) - min(xs)) * (max(ys) - min(ys))


def inside(lat, lon, ring):
    """ring: [(lat, lon), ...]"""
    found = False
    for (a_lat, a_lon), (b_lat, b_lon) in zip(ring, ring[1:] + ring[:1]):
        if (a_lat > lat) != (b_lat > lat) and lon < a_lon + (lat - a_lat) / (b_lat - a_lat) * (b_lon - a_lon):
            found = not found
    return found


class Plots:
    def __init__(self, rings):
        self.rings = rings
        self.grid = defaultdict(list)
        for i, ring in enumerate(rings):
            lats, lons = [p[0] for p in ring], [p[1] for p in ring]
            for row in range(math.floor(min(lats) / BUCKET), math.floor(max(lats) / BUCKET) + 1):
                for col in range(math.floor(min(lons) / BUCKET), math.floor(max(lons) / BUCKET) + 1):
                    self.grid[row, col].append(i)

    def at(self, lat, lon):
        """Which plot a point is in, or None."""
        for i in self.grid.get((math.floor(lat / BUCKET), math.floor(lon / BUCKET)), ()):
            if inside(lat, lon, self.rings[i]):
                return i
        return None


def read(path):
    rings = []
    with open(path, "rb") as file:
        while head := file.read(2):
            count = struct.unpack(">H", head)[0]
            values = struct.unpack(f">{2 * count}i", file.read(8 * count))
            rings.append([(values[i] / 1e6, values[i + 1] / 1e6) for i in range(0, 2 * count, 2)])
    return Plots(rings)


def main(target):
    from nsdi import ask

    if os.path.exists(target):
        return
    layer = ask(SERVICE)["layers"][0]["id"]
    base = f"{SERVICE}/{layer}"
    key = next(f["name"] for f in ask(base)["fields"] if f["type"] == "esriFieldTypeOID")
    expected = ask(base + "/query", where="1=1", returnCountOnly="true")["count"]
    print("PLOTS: the server counts", expected)
    last, found = -1, 0
    with open(target + ".part", "wb") as out:
        while True:
            # Asked for by number from where the last answer ended: skipping ever further gets slow.
            page = ask(base + "/query", where=f"{key}>{last}", orderByFields=key, outFields=key, outSR=4326,
                       returnGeometry="true", geometryPrecision=6, maxAllowableOffset=0.000005, resultRecordCount=2000)
            batch = page.get("features", [])
            if not batch:
                break
            for feature in batch:
                rings = (feature.get("geometry") or {}).get("rings")
                if rings:
                    ring = max(rings, key=span)
                    if len(ring) > 3:
                        out.write(pack(ring))
                        found += 1
            newest = max(feature["attributes"][key] for feature in batch)
            if newest <= last:
                sys.exit("PLOTS: the server goes round in circles")
            last = newest
    print("PLOTS:", found)
    if found < 0.95 * expected or found < 50_000:
        sys.exit("PLOTS: far too little came back")
    os.replace(target + ".part", target)


if __name__ == "__main__":
    main(sys.argv[1])
