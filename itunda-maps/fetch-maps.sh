#!/bin/sh
# Builds itunda Maps' own map of Rwanda from raw OpenStreetMap data: tiles to draw, places to search and
# roads to find the way on. Needs Docker, Python and the internet. The app downloads the result once
# (see .github/workflows/itunda-maps-data.yml).
set -eu
cd "$(dirname "$0")"
# south west north east
SOUTH=-2.85; WEST=28.85; NORTH=-1.04; EAST=30.91
OUT=$PWD/maps/out
WORK=$(mktemp -d)
mkdir -p "$OUT" "$WORK/data"
cp maps/schema.yml "$WORK/data/schema.yml"
# Two public mirrors of the same OpenStreetMap extract: one is sometimes unreachable for a while.
got=
for url in https://download.geofabrik.de/africa/rwanda-latest.osm.pbf https://download.openstreetmap.fr/extracts/africa/rwanda-latest.osm.pbf; do
    if curl -fsSL --retry 4 --retry-all-errors --retry-delay 20 --connect-timeout 30 -o "$WORK/data/rwanda.osm.pbf" "$url"; then got=1; break; fi
done
[ -n "$got" ]
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/rwanda.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/rwanda.pmtiles" "$OUT/rwanda-3.pmtiles"
pip install --quiet osmium pmtiles
python3 maps/terrain.py "$OUT/terrain-1.pmtiles" $SOUTH $WEST $NORTH $EAST
python3 maps/index.py "$WORK/data/rwanda.osm.pbf" "$OUT/places-3.db" $SOUTH $WEST $NORTH $EAST
pip install --quiet overturemaps pyshp pyproj
overturemaps download --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojson --type=place -o "$WORK/overture.geojson"
curl -fsSL --retry 5 --retry-all-errors -o "$WORK/villages.zip" https://datacatalogfiles.worldbank.org/ddh-published/0041453/1/DR0051759/rwa_villages.zip
unzip -q "$WORK/villages.zip" -d "$WORK/villages"
PYTHONDONTWRITEBYTECODE=1 python3 maps/extra.py "$OUT/places-3.db" "$(find "$WORK/villages" -name '*.shp' | head -1)" "$WORK/overture.geojson" "$OUT/more-1.geojson"
python3 maps/roads.py "$WORK/data/rwanda.osm.pbf" "$OUT/roads-2.bin" $SOUTH $WEST $NORTH $EAST
python3 maps/bus.py "$WORK/data/rwanda.osm.pbf" "$OUT/bus-2.json.gz"
curl -fsSL --retry 5 --retry-all-errors -o "$WORK/kigali-gtfs.zip" "https://gitlab.com/digitaltransport/data/africa/kigali/-/raw/main/GTFS%20Datasets/Kigali_GTFS.zip"
PYTHONDONTWRITEBYTECODE=1 python3 -I maps/gtfs.py "$OUT/bus-2.json.gz" "$WORK/kigali-gtfs.zip"
rm -rf "$WORK"
ls -l "$OUT"
