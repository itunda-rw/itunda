"""Bus stops and routes from OpenStreetMap, as one small zipped file for the phone.

{"stops": [[name, lat, lon]], "routes": [[number, colour, [stop index, ...]]]}
A route lists one direction, in order. Stops with no name are left out.
"""
import gzip
import json
import sys

import osmium


class Routes(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.routes = []

    def relation(self, r):
        tags = r.tags
        if tags.get("type") != "route" or tags.get("route") != "bus" or not tags.get("ref"):
            return
        platforms = [m.ref for m in r.members if m.type == "n" and m.role.startswith("platform")]
        stops = [m.ref for m in r.members if m.type == "n" and m.role.startswith("stop")]
        # Where both are mapped, the platform is the pole people wait at.
        order = platforms if len(platforms) >= max(5, len(stops) // 2) else stops
        if len(order) >= 5:
            self.routes.append((tags.get("ref"), tags.get("colour", ""), order))


class Stops(osmium.SimpleHandler):
    def __init__(self, wanted):
        super().__init__()
        self.wanted = wanted
        self.found = {}

    def node(self, n):
        if n.id not in self.wanted and n.tags.get("highway") != "bus_stop":
            return
        name = n.tags.get("name:ko") or n.tags.get("name")
        if name:
            self.found[n.id] = [name, round(n.location.lat, 6), round(n.location.lon, 6)]


def main(source, target):
    routes = Routes()
    routes.apply_file(source)
    stops = Stops({node for _, _, order in routes.routes for node in order})
    stops.apply_file(source)
    index = {node: i for i, node in enumerate(stops.found)}
    out = []
    for number, colour, order in routes.routes:
        listed = [index[node] for node in order if node in index]
        if len(listed) >= 5:
            out.append([number, colour, listed])
    with gzip.open(target, "wt", encoding="utf-8") as file:
        json.dump({"stops": list(stops.found.values()), "routes": out}, file, ensure_ascii=False, separators=(",", ":"))
    values = list(stops.found.values())
    seongnam = sorted({n for n, _, order in out for i in order
                       if 37.33 < values[i][1] < 37.48 and 127.03 < values[i][2] < 127.19})
    print(len(stops.found), "stops,", len(out), "routes;", len(seongnam), "numbers around Seongnam:", " ".join(seongnam[:60]))


if __name__ == "__main__":
    main(*sys.argv[1:3])
