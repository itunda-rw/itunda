"""Packs elevation tiles for hill shading, from the open Terrain Tiles dataset (registry.opendata.aws/terrain-tiles).

SRTM and GMTED2010 data courtesy of the U.S. Geological Survey.
"""
import math
import sys
import time
import urllib.request

from pmtiles.tile import Compression, TileType, zxy_to_tileid
from pmtiles.writer import Writer

FROM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{}/{}/{}.png"
ZOOMS = range(6, 12)  # sharper than this is drawn by stretching, which hills stand well


def column(lon, z):
    return int((lon + 180) / 360 * 2 ** z)


def row(lat, z):
    return int((1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * 2 ** z)


def fetch(url):
    for wait in (1, 5, 20, None):
        try:
            with urllib.request.urlopen(url, timeout=60) as reply:
                return reply.read()
        except OSError:
            if wait is None:
                raise
            time.sleep(wait)


def main(target, south, west, north, east):
    wanted = sorted(
        (zxy_to_tileid(z, x, y), z, x, y)
        for z in ZOOMS
        for x in range(column(west, z), column(east, z) + 1)
        for y in range(row(north, z), row(south, z) + 1)
    )
    with open(target, "wb") as out:
        writer = Writer(out)
        for tile, z, x, y in wanted:
            writer.write_tile(tile, fetch(FROM.format(z, x, y)))
        writer.finalize(
            {"tile_type": TileType.PNG, "tile_compression": Compression.NONE,
             "min_zoom": ZOOMS.start, "max_zoom": ZOOMS.stop - 1,
             "min_lon_e7": int(west * 1e7), "min_lat_e7": int(south * 1e7),
             "max_lon_e7": int(east * 1e7), "max_lat_e7": int(north * 1e7),
             "center_zoom": 9, "center_lon_e7": int((west + east) / 2 * 1e7), "center_lat_e7": int((south + north) / 2 * 1e7)},
            {"attribution": "Terrain: SRTM, GMTED2010 courtesy of the U.S. Geological Survey"},
        )
    print("TERRAIN:", len(wanted), "tiles")


if __name__ == "__main__":
    main(sys.argv[1], *(float(x) for x in sys.argv[2:6]))
