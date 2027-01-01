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
# Overture's catalogue turns away a client that asks too often: wait and ask again.
overture() {
    for wait in 60 180 300; do
        if overturemaps download "$@"; then return 0; fi
        sleep "$wait"
    done
    overturemaps download "$@"
}
# Two public mirrors of the same OpenStreetMap extract: one is sometimes unreachable for a while.
got=
for url in https://download.geofabrik.de/africa/rwanda-latest.osm.pbf https://download.openstreetmap.fr/extracts/africa/rwanda-latest.osm.pbf; do
    if curl -fsSL --retry 4 --retry-all-errors --retry-delay 20 --connect-timeout 30 -o "$WORK/data/rwanda.osm.pbf" "$url"; then got=1; break; fi
done
[ -n "$got" ]
pip install --quiet osmium pmtiles overturemaps pyshp pyproj pillow numpy rasterio
# Villages of the 2022 census and other layers from the national server; kept like the Ministry's files below.
KEPT=${GOV_CACHE:-$HOME/.cache/itunda-gov}
mkdir -p "$KEPT"
PYTHONDONTWRITEBYTECODE=1 python3 maps/nsdi.py "$KEPT"
SHAPES=$KEPT/villages2022.shp
# Kigali's surveyed street names go into the roads that lack one, before anything is made from them.
PYTHONDONTWRITEBYTECODE=1 python3 maps/survey.py "$KEPT" "$WORK/data/rwanda.osm.pbf"
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojsonseq --type=building -o "$WORK/buildings.geojsonl"
PYTHONDONTWRITEBYTECODE=1 python3 maps/buildings.py "$WORK/buildings.geojsonl" "$SHAPES" "$WORK/data/buildings"
rm "$WORK/buildings.geojsonl"
# itunda's estimated house numbers, from the same buildings and the streets.
# Kigali's plots, so that the buildings of one plot share a number. Kept like the government's other files.
PYTHONDONTWRITEBYTECODE=1 python3 maps/plots.py "$KEPT/kigali.plots"
# The numbers already given out are read back so that they stay. Only "there is none yet" may start afresh.
earlier() {
    curl -sSL --retry 5 --retry-all-errors -o "$2" -w '%{http_code}' \
        "https://github.com/itunda-rw/itunda/releases/download/itunda-maps-data/$1"
}
last=$WORK/last-numbers.bin
code=$(earlier numbers-4.bin "$last")
if [ "$code" = 404 ]; then
    last=$WORK/before-plots.bin
    code=$(earlier numbers-3.bin "$last")
fi
[ "$code" = 200 ] || { echo "NUMBERS: cannot read the numbers given before ($code)"; exit 1; }
PYTHONDONTWRITEBYTECODE=1 python3 maps/house_numbers.py "$WORK/data/rwanda.osm.pbf" "$WORK/data/buildings" "$SHAPES" "$OUT/numbers-4.bin" $SOUTH $WEST $NORTH $EAST "$last" "$KEPT/kigali.plots"
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/rwanda.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/rwanda.pmtiles" "$OUT/rwanda-5.pmtiles"
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojsonseq --type=land_cover -o "$WORK/cover.geojsonl"
PYTHONDONTWRITEBYTECODE=1 python3 maps/cover.py "$WORK/cover.geojsonl" "$WORK/data/cover"
cp maps/cover.yml "$WORK/data/cover.yml"
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/cover.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=11 --output=/data/cover.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/cover.pmtiles" "$OUT/cover-1.pmtiles"
python3 maps/terrain.py "$OUT/terrain-1.pmtiles" $SOUTH $WEST $NORTH $EAST
python3 maps/index.py "$WORK/data/rwanda.osm.pbf" "$OUT/places-8.db" $SOUTH $WEST $NORTH $EAST
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojson --type=place -o "$WORK/overture.geojson"
PYTHONDONTWRITEBYTECODE=1 python3 maps/extra.py "$OUT/places-8.db" "$SHAPES" "$WORK/overture.geojson" "$OUT/more-5.geojson"
# The government's own points. Its site does not always answer a build machine, so what has once been fetched is
# kept, and a build without them stops here: publishing it would take places away from people who have them.
gov=
for set in health:Health_facilities education:Education_facilities culture:Cultural_sites station:Bus_stations \
    religion:Religious_facilities sport:Sports_facilities industry:Industrial_parks; do
    file="$KEPT/${set#*:}.zip"
    if [ ! -s "$file" ]; then
        curl -fsSL --retry 6 --retry-all-errors --connect-timeout 60 --max-filesize 50000000 -o "$file.part" \
            "https://geoportal.mininfra.gov.rw/fileadmin/user_upload/${set#*:}.zip" && mv "$file.part" "$file" ||
            { echo "GOV: could not download ${set#*:}"; exit 1; }
    fi
    gov="$gov ${set%:*}=$file"
done
# shellcheck disable=SC2086
for layer in tourism trade office memorial airport; do gov="$gov $layer=$KEPT/$layer.geojson"; done
gov="$gov building=$KEPT/survey-buildings.geojson"
PYTHONDONTWRITEBYTECODE=1 python3 maps/gov.py "$OUT/places-8.db" "$OUT/more-5.geojson" $gov
# Cameras, kept like the government's files so that their site being away does not stop a build.
if [ ! -s "$KEPT/cameras.geojson" ]; then
    curl -fsSL --retry 5 --retry-all-errors --max-filesize 5000000 -o "$KEPT/cameras.part" https://mapatlas.eu/data/camera-index/RW.geojson
    mv "$KEPT/cameras.part" "$KEPT/cameras.geojson"
fi
PYTHONDONTWRITEBYTECODE=1 python3 -I maps/cameras.py "$KEPT/cameras.geojson" "$OUT/cameras-1.json"
python3 maps/roads.py "$WORK/data/rwanda.osm.pbf" "$OUT/roads-4.bin" $SOUTH $WEST $NORTH $EAST
python3 maps/bus.py "$WORK/data/rwanda.osm.pbf" "$OUT/bus-2.json.gz"
curl -fsSL --retry 5 --retry-all-errors -o "$WORK/kigali-gtfs.zip" "https://gitlab.com/digitaltransport/data/africa/kigali/-/raw/main/GTFS%20Datasets/Kigali_GTFS.zip"
PYTHONDONTWRITEBYTECODE=1 python3 -I maps/gtfs.py "$OUT/bus-2.json.gz" "$WORK/kigali-gtfs.zip"
PYTHONDONTWRITEBYTECODE=1 curl -fsSL --retry 5 --retry-all-errors -o "$OUT/photos-1.db" https://github.com/itunda-rw/itunda/releases/download/itunda-maps-data/photos-1.db \
    || python3 maps/photos.py "$OUT/photos-1.db"
for level in sector:DR0051758 district:DR0051757; do
    name=${level%:*}
    curl -fsSL --retry 5 --retry-all-errors -o "$WORK/$name.zip" "https://datacatalogfiles.worldbank.org/ddh-published/0041453/1/${level#*:}/rwa_$name.zip"
    unzip -q "$WORK/$name.zip" -d "$WORK/$name"
done
SECTORS=$(find "$WORK/sector" -name '*.shp' | head -1)
DISTRICTS=$(find "$WORK/district" -name '*.shp' | head -1)
# Not the Ministry geoportal's village file: it is GADM's, which may not be used commercially, and has no cells.
PYTHONDONTWRITEBYTECODE=1 python3 maps/areas.py "$OUT/areas-3.db" "$SHAPES" "$SECTORS" "$DISTRICTS"
PYTHONDONTWRITEBYTECODE=1 python3 maps/satellite.py "$OUT/satellite-1.pmtiles" $SOUTH $WEST $NORTH $EAST
rm -rf "$WORK"
ls -l "$OUT"
