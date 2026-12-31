"""Speed and red-light cameras as drivers have reported them, from MapAtlas' European Camera Index (CC BY 4.0,
"MapAtlas / MapMetrics driver reports", https://mapatlas.eu/camera-index), packed for the phone.

[[lat, lon, limit km/h (0 when nobody recorded it), class]]
"""
import json
import sys


def pack(features):
    out = []
    for feature in features:
        about = feature.get("properties") or {}
        if about.get("reportedInactive"):
            continue
        lon, lat = feature["geometry"]["coordinates"][:2]
        out.append([round(lat, 6), round(lon, 6), int(about.get("limitKph") or 0), about.get("class") or ""])
    return out


if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8") as source:
        found = pack(json.load(source)["features"])
    print("CAMERAS:", len(found), "with a limit:", sum(1 for c in found if c[2]))
    if len(found) < 50:
        sys.exit("far too few cameras: the file is not what was expected")
    with open(sys.argv[2], "w", encoding="utf-8") as target:
        json.dump(found, target, separators=(",", ":"))
