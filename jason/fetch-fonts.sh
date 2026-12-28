#!/bin/sh
# Letters and numbers for the map's labels. Korean is drawn with the phone's own font.
set -eu
cd "$(dirname "$0")"
OUT="app/src/main/assets/map/fonts/Noto Sans Regular"
mkdir -p "$OUT"
for range in 0-255 256-511 8192-8447; do
    test -f "$OUT/$range.pbf" || curl -fsSL --retry 3 -o "$OUT/$range.pbf" \
        "https://raw.githubusercontent.com/protomaps/basemaps-assets/main/fonts/Noto%20Sans%20Regular/$range.pbf"
done
