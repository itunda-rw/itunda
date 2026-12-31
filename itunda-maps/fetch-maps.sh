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
curl -fsSL --retry 5 --retry-all-errors -o "$WORK/villages.zip" https://datacatalogfiles.worldbank.org/ddh-published/0041453/1/DR0051759/rwa_villages.zip
unzip -q "$WORK/villages.zip" -d "$WORK/villages"
SHAPES=$(find "$WORK/villages" -name '*.shp' | head -1)
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojsonseq --type=building -o "$WORK/buildings.geojsonl"
PYTHONDONTWRITEBYTECODE=1 python3 maps/buildings.py "$WORK/buildings.geojsonl" "$SHAPES" "$WORK/data/buildings"
rm "$WORK/buildings.geojsonl"
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/schema.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=14 --output=/data/rwanda.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/rwanda.pmtiles" "$OUT/rwanda-4.pmtiles"
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojsonseq --type=land_cover -o "$WORK/cover.geojsonl"
PYTHONDONTWRITEBYTECODE=1 python3 maps/cover.py "$WORK/cover.geojsonl" "$WORK/data/cover"
cp maps/cover.yml "$WORK/data/cover.yml"
docker run --rm --user "$(id -u):$(id -g)" -v "$WORK/data:/data" ghcr.io/onthegomap/planetiler:0.12.0 \
    generate-custom --schema=/data/cover.yml \
    --bounds="$WEST,$SOUTH,$EAST,$NORTH" --maxzoom=11 --output=/data/cover.pmtiles --tmpdir=/data/tmp
cp "$WORK/data/cover.pmtiles" "$OUT/cover-1.pmtiles"
python3 maps/terrain.py "$OUT/terrain-1.pmtiles" $SOUTH $WEST $NORTH $EAST
python3 maps/index.py "$WORK/data/rwanda.osm.pbf" "$OUT/places-6.db" $SOUTH $WEST $NORTH $EAST
overture --bbox=$WEST,$SOUTH,$EAST,$NORTH -f geojson --type=place -o "$WORK/overture.geojson"
PYTHONDONTWRITEBYTECODE=1 python3 maps/extra.py "$OUT/places-6.db" "$SHAPES" "$WORK/overture.geojson" "$OUT/more-4.geojson"
# The government's own points. Its site may not answer a build machine: the map is still made without them.
gov=
for set in health:Health_facilities education:Education_facilities culture:Cultural_sites station:Bus_stations \
    religion:Religious_facilities sport:Sports_facilities industry:Industrial_parks; do
    if curl -fsSL --retry 3 --retry-all-errors --connect-timeout 30 --max-filesize 50000000 -o "$WORK/${set#*:}.zip" \
        "https://geoportal.mininfra.gov.rw/fileadmin/user_upload/${set#*:}.zip"; then
        gov="$gov ${set%:*}=$WORK/${set#*:}.zip"
    else
        echo "GOV: could not download ${set#*:}"
    fi
done
# shellcheck disable=SC2086
[ -z "$gov" ] || PYTHONDONTWRITEBYTECODE=1 python3 maps/gov.py "$OUT/places-6.db" "$OUT/more-4.geojson" $gov
python3 maps/roads.py "$WORK/data/rwanda.osm.pbf" "$OUT/roads-2.bin" $SOUTH $WEST $NORTH $EAST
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
# The government's villages of 2024 are newer than the World Bank's of 2012, which stand in if they will not do.
newer=
if curl -fsSL --retry 3 --retry-all-errors --connect-timeout 30 --max-filesize 400000000 -o "$WORK/gov-village.zip" \
    "https://geoportal.mininfra.gov.rw/fileadmin/user_upload/Village_level_boundary.zip" &&
    unzip -q -o "$WORK/gov-village.zip" -d "$WORK/gov-village"; then
    newer=$(find "$WORK/gov-village" -name '*.shp' | head -1)
fi
[ -n "$newer" ] && PYTHONDONTWRITEBYTECODE=1 python3 maps/areas.py "$OUT/areas-2.db" "$newer" "$SECTORS" "$DISTRICTS" || {
    echo "AREAS: the government villages were not used"
    PYTHONDONTWRITEBYTECODE=1 python3 maps/areas.py "$OUT/areas-2.db" "$SHAPES" "$SECTORS" "$DISTRICTS"
}
PYTHONDONTWRITEBYTECODE=1 python3 maps/satellite.py "$OUT/satellite-1.pmtiles" $SOUTH $WEST $NORTH $EAST
rm -rf "$WORK"
ls -l "$OUT"
