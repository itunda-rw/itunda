"""The subway and urban rail lines with their colours, from OpenStreetMap's route relations, as GeoJSON."""
import json
import re
import sys

import osmium

ROUTES = {"subway", "light_rail", "monorail"}
UNCOLOURED = "#888888"


class Lines(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.colours = {}  # way id -> colour

    def relation(self, r):
        if r.tags.get("type") != "route" or r.tags.get("route") not in ROUTES:
            return
        colour = r.tags.get("colour") or ""
        if not re.fullmatch(r"#[0-9a-fA-F]{6}", colour):
            colour = UNCOLOURED
        for member in r.members:
            if member.type == "w" and member.role in ("", "forward", "backward"):
                self.colours.setdefault(member.ref, colour)


class Shapes(osmium.SimpleHandler):
    def __init__(self, colours):
        super().__init__()
        self.colours = colours
        self.features = []

    def way(self, w):
        colour = self.colours.get(w.id)
        if not colour or not w.tags.get("railway"):
            return
        points = [[round(n.location.lon, 5), round(n.location.lat, 5)] for n in w.nodes if n.location.valid()]
        if len(points) > 1:
            self.features.append({"type": "Feature", "properties": {"colour": colour},
                                  "geometry": {"type": "LineString", "coordinates": points}})


lines = Lines()
lines.apply_file(sys.argv[1])
shapes = Shapes(lines.colours)
shapes.apply_file(sys.argv[1], locations=True)
with open(sys.argv[2], "w", encoding="utf-8") as out:
    json.dump({"type": "FeatureCollection", "features": shapes.features}, out, separators=(",", ":"))
print(len(shapes.features), "stretches of subway")
if len(shapes.features) < 500:
    sys.exit("far too little subway: the data is wrong")
