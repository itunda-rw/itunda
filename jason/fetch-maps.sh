#!/bin/sh
# Builds Jason's own map of South Korea from raw OpenStreetMap data: tiles to draw, places to search and
# roads to find the way on. Needs Docker, Python and the internet. The app downloads the result once
# (see .github/workflows/jason-map.yml); it is far too large for git or the APK.
set -eu
cd "$(dirname "$0")"
# south west north east
SOUTH=33.00; WEST=124.50; NORTH=38.65; EAST=131.00
OUT=$PWD/maps/out
WORK=$(mktemp -d)
mkdir -p "$OUT" "$WORK/data"
cp maps/schema.yml "$WORK/data/schema.yml"
curl -fsSL --retry 20 --retry-all-errors --retry-delay 30 --connect-timeout 30 -o "$WORK/data/korea.osm.pbf" https://download.geofabrik.de/asia/south-korea-latest.osm.pbf
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/korea.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/korea.pmtiles" "$OUT/korea-2.pmtiles"
pip install --quiet osmium
python3 maps/subway.py "$WORK/data/korea.osm.pbf" "$OUT/subway.geojson"
python3 maps/transit.py "$WORK/data/korea.osm.pbf" "$OUT/transit-2.json"
python3 maps/index.py "$WORK/data/korea.osm.pbf" "$OUT/places.db" $SOUTH $WEST $NORTH $EAST
python3 maps/roads.py "$WORK/data/korea.osm.pbf" "$OUT/roads.bin" $SOUTH $WEST $NORTH $EAST
rm -rf "$WORK"
ls -l "$OUT"
