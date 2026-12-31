"""What the countryside is covered with (forest, fields, marsh), from Overture's land cover: ESA WorldCover,
CC BY 4.0. Writes a shapefile for Planetiler.

Overture holds the same ground several times over, once for each range of zooms. Only the most detailed set
is kept; Planetiler does its own thinning for the zooms further out.
"""
import json
import sys
from collections import Counter

import shapefile  # pyshp

from buildings import WGS84

DRAWN = {"forest", "shrub", "grass", "crop", "wetland", "mangrove"}


def level(properties):
    """The zooms this piece is meant for, as (from, to)."""
    meant = properties.get("cartography") or {}
    return meant.get("min_zoom") or 0, meant.get("max_zoom") or 0


def read(path):
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            line = line.strip().lstrip("\x1e")
            if line:
                yield json.loads(line)


def main(source, target):
    levels = Counter(level(f.get("properties") or {}) for f in read(source))
    finest = max(levels, key=lambda pair: (pair[1], pair[0]))
    print("COVER LEVELS:", sorted(levels.items()), "keeping", finest)
    kinds = Counter()
    with shapefile.Writer(target, shapeType=shapefile.POLYGON) as out:
        out.field("kind", "C", size=12)
        for feature in read(source):
            properties = feature.get("properties") or {}
            kind = properties.get("subtype") or ""
            if kind not in DRAWN or level(properties) != finest:
                continue
            shape = feature["geometry"]
            parts = [shape["coordinates"]] if shape["type"] == "Polygon" else shape["coordinates"]
            # Shapefiles wind rings the other way from GeoJSON.
            out.poly([ring[::-1] for part in parts for ring in part])
            out.record(kind)
            kinds[kind] += 1
    with open(target + ".prj", "w") as prj:
        prj.write(WGS84)
    print("COVER:", kinds.most_common())
    if sum(kinds.values()) < 1000:
        sys.exit("far too little land cover: the download is not what was expected")


if __name__ == "__main__":
    main(*sys.argv[1:3])
