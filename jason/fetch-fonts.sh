#!/bin/sh
# Letters and symbols for the map's labels. Korean is drawn with the phone's own font, but every other
# range has to be there: one missing file stops the whole map tile that asked for it from being drawn.
set -eu
cd "$(dirname "$0")"
OUT="app/src/main/assets/map/fonts/Noto Sans Regular"
FROM="https://raw.githubusercontent.com/protomaps/basemaps-assets/main/fonts/Noto%20Sans%20Regular"
mkdir -p "$OUT"
start=0
while [ $start -lt 65536 ]; do
    range="$start-$((start + 255))"
    file="$OUT/$range.pbf"
    if [ ! -f "$file" ]; then
        code=$(curl -sSL --retry 5 --retry-all-errors --retry-delay 5 -o "$file.part" -w '%{http_code}' "$FROM/$range.pbf")
        case "$code" in
            200) mv "$file.part" "$file" ;;
            404) rm -f "$file.part"; : > "$file" ;; # nothing in this range: an empty set of letters
            *) echo "font $range: HTTP $code"; exit 1 ;;
        esac
    fi
    start=$((start + 256))
done
test -s "$OUT/0-255.pbf"
du -sh "$OUT"
