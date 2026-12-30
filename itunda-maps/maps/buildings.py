"""Rwanda's buildings for the tiles, from Overture Maps: OpenStreetMap's, filled in where nobody has drawn them
with the footprints Google and Microsoft traced from satellite pictures. ODbL.

Reads Overture's download one line at a time and writes a shapefile for Planetiler, leaving out what is
outside Rwanda (the download is a rectangle, with parts of four neighbours in it).
"""
import json
import sys
from collections import Counter

import shapefile  # pyshp

from extra import Villages, read_villages

STEP = 0.004  # degrees; whether a building is in Rwanda is asked once per square of this size
WGS84 = ('GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],'
         'PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]]')


def convert(lines, villages, target):
    inside, sources, kept = {}, Counter(), 0
    with shapefile.Writer(target, shapeType=shapefile.POLYGON) as out:
        out.field("name", "C", size=80)
        for line in lines:
            line = line.strip().lstrip("\x1e")
            if not line:
                continue
            feature = json.loads(line)
            shape = feature["geometry"]
            parts = [shape["coordinates"]] if shape["type"] == "Polygon" else shape["coordinates"]
            lon, lat = parts[0][0][0]
            cell = (int(lon // STEP), int(lat // STEP))
            if cell not in inside:
                inside[cell] = villages.at((cell[1] + 0.5) * STEP, (cell[0] + 0.5) * STEP) is not None
            if not inside[cell]:
                continue
            properties = feature.get("properties") or {}
            # Shapefiles wind rings the other way from GeoJSON.
            out.poly([ring[::-1] for part in parts for ring in part])
            # The attribute file holds bytes, not letters: cut the name so that no letter is split.
            name = ((properties.get("names") or {}).get("primary") or "").encode()[:80].decode(errors="ignore")
            out.record(name)
            sources[((properties.get("sources") or [{}])[0] or {}).get("dataset", "")] += 1
            kept += 1
    with open(target + ".prj", "w") as prj:
        prj.write(WGS84)
    print("BUILDINGS:", kept, sources.most_common())
    return kept


def main(source, shapes, target):
    villages = Villages(read_villages(shapes))
    with open(source, encoding="utf-8") as lines:
        if convert(lines, villages, target) < 500_000:
            sys.exit("far too few buildings: the download is not what was expected")


if __name__ == "__main__":
    main(*sys.argv[1:4])
