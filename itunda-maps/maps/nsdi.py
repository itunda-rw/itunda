"""
Downloads layers from Rwanda's national spatial data server (geodata.rw, run by the National Land Authority),
whose data hub offers them free of charge without stating a licence.

    python3 nsdi.py DIR

Leaves one .geojson per layer in DIR, and the villages of the 2022 census (NISR) also as DIR/villages2022.shp.
A file that is already there is kept: the server is not asked twice.
"""
import json
import os
import sys
import time
import urllib.parse
import urllib.request

ROOT = "https://geodata.rw/server/rest/services/"
VILLAGES = "village_boundary"
LAYERS = {
    "villages2022": VILLAGES,
    "tourism": "basemap/Tourism_POI",
    "trade": "basemap/Trade_centre",
    "office": "basemap/District_office",
    "memorial": "basemap/Genocide_memorial_site",
    "airport": "basemap/Airport",
}


def ask(url, **query):
    url += "?" + urllib.parse.urlencode(dict(query, f=query.get("f", "json")))
    for attempt in range(5):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "itunda-maps build"}), timeout=120) as reply:
                answer = json.load(reply)
            if "error" in answer:
                raise ValueError(answer["error"])
            return answer
        except Exception as problem:  # a slow or busy server: wait and ask again
            if attempt == 4:
                raise SystemExit(f"NSDI: {url}: {problem}")
            time.sleep(15 * (attempt + 1))


def features(service, polygons):
    base = ROOT + service + "/FeatureServer"
    layer = ask(base)["layers"][0]["id"]
    found = []
    while True:
        query = {"where": "1=1", "outFields": "*", "outSR": 4326, "f": "geojson",
                 "resultOffset": len(found), "resultRecordCount": 1000}
        if polygons:
            query["maxAllowableOffset"] = 0.00002  # about two metres
        page = ask(f"{base}/{layer}/query", **query)
        batch = page.get("features", [])
        found += batch
        if not batch or (len(batch) < 1000 and not page.get("exceededTransferLimit")
                         and not (page.get("properties") or {}).get("exceededTransferLimit")):
            return found


def write_shapes(path, found):
    """The villages as a shapefile, which is what the other steps of the build read."""
    import shapefile  # pyshp

    # What an earlier build left is removed: newer pyshp adds to a file that is there instead of replacing it.
    for end in (".shp", ".shx", ".dbf"):
        if os.path.exists(path + end):
            os.remove(path + end)
    with shapefile.Writer(path, shapeType=shapefile.POLYGON, encoding="utf-8") as out:
        for column in ("Name", "Cell", "Sector", "District"):
            out.field(column, "C", 80)
        for feature in found:
            shape = feature.get("geometry")
            if not shape:
                continue
            polygons = [shape["coordinates"]] if shape["type"] == "Polygon" else shape["coordinates"]
            out.poly([ring for polygon in polygons for ring in polygon])
            fields = {k.lower(): str(v or "").strip() for k, v in feature["properties"].items()}
            out.record(*(fields.get(k, "") for k in ("village", "cell", "sector", "district")))
    with open(path + ".prj", "w") as prj:
        prj.write('GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137.0,298.257223563]],'
                  'PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]]')


def main(folder):
    for name, service in LAYERS.items():
        target = os.path.join(folder, name + ".geojson")
        if not os.path.exists(target):
            found = features(service, service == VILLAGES)
            print("NSDI:", name, len(found), found[0]["properties"] if found else {})
            with open(target + ".part", "w", encoding="utf-8") as out:
                json.dump({"type": "FeatureCollection", "features": found}, out)
            os.replace(target + ".part", target)
        if service == VILLAGES:
            with open(target, encoding="utf-8") as file:
                write_shapes(os.path.join(folder, name), json.load(file)["features"])


if __name__ == "__main__":
    main(sys.argv[1])
