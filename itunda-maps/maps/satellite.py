"""Packs a satellite picture of Rwanda from ESA WorldCover's Sentinel-2 composite of 2021 (CC BY 4.0):
the median of a year, so that clouds drop out. 10 m a pixel at the source, about 19 m in the tiles.

The whole country is first drawn into one picture on the finest tile grid, then cut up, and halved for each
zoom further out.
"""
import io
import math
import re
import sys
import urllib.request

import numpy
import rasterio
from PIL import Image
from pmtiles.tile import Compression, TileType, zxy_to_tileid
from pmtiles.writer import Writer
from rasterio.enums import Resampling
from rasterio.transform import from_origin
from rasterio.warp import reproject

from terrain import column, row

BUCKET = "https://esa-worldcover-s2.s3.eu-central-1.amazonaws.com/"
FINEST, COARSEST = 13, 8
WORLD = 40075016.685578488  # the width of the web mercator world, metres
BRIGHT = 2200  # reflectance x 10000 that shows as white


def sources(south, west, north, east):
    found = []
    for lat in range(math.floor(south), math.ceil(north)):
        band = f"{'S' if lat < 0 else 'N'}{abs(lat):02d}"
        with urllib.request.urlopen(f"{BUCKET}?list-type=2&prefix=rgbnir/2021/{band}/", timeout=120) as reply:
            keys = re.findall(r"<Key>([^<]+\.tif)</Key>", reply.read().decode())
        for key in keys:
            at = re.search(r"_[NS]\d\dE(\d{3})_", key)
            if at and math.floor(west) <= int(at[1]) < math.ceil(east):
                found.append(BUCKET + key)
    return found


def main(target, south, west, north, east):
    left, right = column(west, FINEST), column(east, FINEST)
    top, bottom = row(north, FINEST), row(south, FINEST)
    tile = WORLD / 2 ** FINEST
    grid = from_origin(left * tile - WORLD / 2, WORLD / 2 - top * tile, tile / 256, tile / 256)
    picture = numpy.zeros((3, (bottom - top + 1) * 256, (right - left + 1) * 256), numpy.uint8)
    urls = sources(south, west, north, east)
    print("SATELLITE SOURCES:", len(urls), [u.rsplit("/", 1)[1] for u in urls])
    for url in urls:
        with rasterio.open("/vsicurl/" + url) as image:
            height, width = image.height // 2, image.width // 2
            print("BANDS:", image.descriptions, image.nodata, image.dtypes[0])
            # Red, green and blue are the first three bands; read at half detail, which the file holds ready.
            data = image.read([1, 2, 3], out_shape=(3, height, width), resampling=Resampling.average)
            placed = image.transform * image.transform.scale(image.width / width, image.height / height)
            print("MEDIANS:", [int(numpy.median(b)) for b in data])
            shown = (numpy.clip(data.astype(numpy.float32) / BRIGHT, 0, 1) ** (1 / 1.35) * 254 + 1).astype(numpy.uint8)
            shown[data == 0] = 0
            for i in range(3):
                reproject(shown[i], picture[i], src_transform=placed, src_crs=image.crs, src_nodata=0,
                          dst_transform=grid, dst_crs="EPSG:3857", dst_nodata=0, init_dest_nodata=False,
                          resampling=Resampling.bilinear)
    if (picture[0] > 0).mean() < 0.5:
        sys.exit("most of the picture is empty: the sources are not what was expected")

    whole = Image.fromarray(numpy.moveaxis(picture, 0, 2))
    tiles = []
    for z in range(FINEST, COARSEST - 1, -1):
        step = 2 ** (FINEST - z)
        smaller = whole if step == 1 else None
        for x in range(left // step, right // step + 1):
            for y in range(top // step, bottom // step + 1):
                # This tile's square within the finest picture; what falls outside stays black.
                box = ((x * step - left) * 256, (y * step - top) * 256, ((x + 1) * step - left) * 256, ((y + 1) * step - top) * 256)
                square = smaller.crop(box) if smaller else whole.crop(box).resize((256, 256), Image.BOX)
                out = io.BytesIO()
                square.save(out, "WEBP", quality=60)
                tiles.append((zxy_to_tileid(z, x, y), out.getvalue()))
    with open(target, "wb") as out:
        writer = Writer(out)
        for number, data in sorted(tiles):
            writer.write_tile(number, data)
        writer.finalize(
            {"tile_type": TileType.WEBP, "tile_compression": Compression.NONE,
             "min_zoom": COARSEST, "max_zoom": FINEST,
             "min_lon_e7": int(west * 1e7), "min_lat_e7": int(south * 1e7),
             "max_lon_e7": int(east * 1e7), "max_lat_e7": int(north * 1e7),
             "center_zoom": 9, "center_lon_e7": int((west + east) / 2 * 1e7), "center_lat_e7": int((south + north) / 2 * 1e7)},
            {"attribution": "© ESA WorldCover 2021 (CC BY 4.0), contains modified Copernicus Sentinel data"},
        )
    print("SATELLITE:", len(tiles), "tiles")


if __name__ == "__main__":
    main(sys.argv[1], *(float(x) for x in sys.argv[2:6]))
