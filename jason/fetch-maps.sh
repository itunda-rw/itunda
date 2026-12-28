#!/bin/sh
# Builds Jason's own map of the Seoul area from raw OpenStreetMap data: tiles to draw and a list of
# places to search. Needs Docker, Python and the internet. Too large to keep in git.
set -eu
cd "$(dirname "$0")"
# south west north east
SOUTH=37.40; WEST=126.70; NORTH=37.72; EAST=127.20
OUT=app/src/main/assets/map
WORK=$(mktemp -d)
mkdir -p "$OUT/fonts/Noto Sans Regular" "$WORK/data"
cp maps/schema.yml "$WORK/data/schema.yml"
curl -fsSL --retry 6 --retry-all-errors --retry-delay 20 -o "$WORK/data/korea.osm.pbf" https://download.geofabrik.de/asia/south-korea-latest.osm.pbf
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/seoul.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/seoul.pmtiles" "$OUT/seoul.pmtiles"
pip install --quiet osmium
python3 maps/index.py "$WORK/data/korea.osm.pbf" $SOUTH $WEST $NORTH $EAST
mv "$WORK/data/korea.osm.pbf.places.tsv" "$OUT/places.tsv"
# The roads, for walking and driving directions.
python3 maps/roads.py "$WORK/data/korea.osm.pbf" "$OUT/roads.bin" $SOUTH $WEST $NORTH $EAST
# Letters and numbers for the labels. Korean is drawn with the phone's own font.
for range in 0-255 256-511 8192-8447; do
    curl -fsSL --retry 3 -o "$OUT/fonts/Noto Sans Regular/$range.pbf" \
        "https://raw.githubusercontent.com/protomaps/basemaps-assets/main/fonts/Noto%20Sans%20Regular/$range.pbf"
done
rm -rf "$WORK"
ls -l "$OUT"
