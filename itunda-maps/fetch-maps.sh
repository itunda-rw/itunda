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
curl -fsSL --retry 20 --retry-all-errors --retry-delay 30 --connect-timeout 30 -o "$WORK/data/rwanda.osm.pbf" https://download.geofabrik.de/africa/rwanda-latest.osm.pbf
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/rwanda.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/rwanda.pmtiles" "$OUT/rwanda-3.pmtiles"
pip install --quiet osmium pmtiles
python3 maps/terrain.py "$OUT/terrain-1.pmtiles" $SOUTH $WEST $NORTH $EAST
python3 maps/index.py "$WORK/data/rwanda.osm.pbf" "$OUT/places-2.db" $SOUTH $WEST $NORTH $EAST
python3 maps/roads.py "$WORK/data/rwanda.osm.pbf" "$OUT/roads-2.bin" $SOUTH $WEST $NORTH $EAST
python3 maps/bus.py "$WORK/data/rwanda.osm.pbf" "$OUT/bus-1.json.gz"
rm -rf "$WORK"
ls -l "$OUT"
