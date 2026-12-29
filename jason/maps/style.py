"""Writes the two looks of the map, light and dark, into the app's assets. Run it after changing colours."""
import json
import pathlib

LOOKS = {
    "light": dict(
        land="#f4f2ed", green="#cbe8c4", water="#a7d1f4", building="#e7e3da", outline="#d6d1c5",
        road="#ffffff", casing="#d4cfc2", main="#ffe495", main_casing="#e6bd55", fast="#ffc083", fast_casing="#e59047",
        foot="#b9b2a2", rail="#a9a59b", text="#45434d", faint="#77737f", halo="#ffffff", place="#25232e",
        station="#1f3f8f", stop="#ffffff",
    ),
    "dark": dict(
        land="#1a1924", green="#1d3027", water="#1d3254", building="#272539", outline="#343149",
        road="#3b3852", casing="#14131c", main="#6e6445", main_casing="#14131c", fast="#8a5f45", fast_casing="#14131c",
        foot="#57536b", rail="#5d5a6b", text="#d3d0e6", faint="#a5a1bd", halo="#13121b", place="#ffffff",
        station="#9dbbff", stop="#1a1924",
    ),
}
# Kinds of place and the picture each gets (drawn by PoiIcons.kt).
POI = {
    "poi-food": ["restaurant", "fast_food"],
    "poi-cafe": ["cafe", "bakery"],
    "poi-shop": ["convenience", "supermarket", "mall", "department_store"],
    "poi-medical": ["hospital", "clinic", "dentist"],
    "poi-pharmacy": ["pharmacy"],
    "poi-bank": ["bank"],
    "poi-school": ["school", "university", "library"],
    "poi-sight": ["attraction", "museum", "cinema", "theatre"],
    "poi-hotel": ["hotel"],
}

FAST = ["motorway", "motorway_link", "trunk", "trunk_link"]
MAIN = ["primary", "primary_link", "secondary", "secondary_link"]
SIDE = ["tertiary", "tertiary_link"]
FOOT = ["footway", "path", "steps", "cycleway", "pedestrian", "track", "corridor"]


def among(classes):
    return ["match", ["get", "class"], classes, True, False]


def widths(at10, at14, at18):
    return ["interpolate", ["exponential", 1.6], ["zoom"], 10, at10, 14, at14, 18, at18]


ROUND = {"line-cap": "round", "line-join": "round"}
FONT = ["Noto Sans Regular"]


def layer(name, kind, source, layout=None, paint=None, **more):
    out = {"id": name, "type": kind, "source": "jason", "source-layer": source, **more}
    if layout:
        out["layout"] = layout
    if paint:
        out["paint"] = paint
    return out


def words(name, source, size, colour, look, **more):
    layout = {"text-field": ["get", "name"], "text-font": FONT, "text-size": size, **more.pop("layout", {})}
    paint = {"text-color": colour, "text-halo-color": look["halo"], "text-halo-width": 1.6}
    return layer(name, "symbol", source, layout, paint, **more)


def style(look):
    # Widest last, so that a big road is drawn over a small one. Every casing goes under every road.
    roads = [
        ("side", ["all", ["!", among(FAST + MAIN + SIDE + FOOT)]], "road", "casing", widths(0.2, 2.5, 16)),
        ("third", among(SIDE), "road", "casing", widths(0.7, 5, 24)),
        ("main", among(MAIN), "main", "main_casing", widths(1.2, 7, 32)),
        ("fast", among(FAST), "fast", "fast_casing", widths(1.8, 8, 34)),
    ]
    layers = [
        {"id": "land", "type": "background", "paint": {"background-color": look["land"]}},
        layer("green", "fill", "green", paint={"fill-color": look["green"]}),
        layer("water", "fill", "water", paint={"fill-color": look["water"]}),
        layer("building", "fill", "building", paint={"fill-color": look["building"], "fill-outline-color": look["outline"]}),
        layer("foot", "line", "road", ROUND, {"line-color": look["foot"], "line-width": widths(0.3, 0.8, 3), "line-dasharray": [1, 2]},
              filter=among(FOOT), minzoom=15),
    ]
    for name, keep, _, casing, width in roads:
        layers.append(layer(name + "-casing", "line", "road", ROUND, {"line-color": look[casing], "line-width": width, "line-gap-width": 0},
                            filter=keep))
    for name, keep, fill, _, width in roads:
        inner = width[:3] + [10, width[4] * 0.6, 14, width[6] - 1.6, 18, width[8] - 3]
        layers.append(layer(name, "line", "road", ROUND, {"line-color": look[fill], "line-width": inner}, filter=keep))
    layers.append(layer("rail", "line", "rail", ROUND, {"line-color": look["rail"], "line-width": widths(0.6, 1.5, 4)},
                        filter=["!=", ["get", "class"], "subway"]))
    layers += [
        words("road-name", "road", 12, look["text"], look, minzoom=13.5, layout={"symbol-placement": "line"}),
        words("building-name", "building", 11, look["faint"], look, minzoom=16),
    ]
    icon = ["match", ["get", "kind"]]
    for name, kinds in POI.items():
        icon += [kinds, name]
    icon.append("poi-office")
    layers += [
        # Flat footprints carry no height, so every building stands the same; shown only while guiding.
        layer("building-3d", "fill-extrusion", "building", {"visibility": "none"},
              {"fill-extrusion-color": look["building"], "fill-extrusion-height": 14, "fill-extrusion-opacity": 0.85}, minzoom=15),
        # Pictures that would overlap are left out until there is room, which is what keeps a busy street readable.
        layer("poi-dot", "symbol", "poi",
              {"icon-image": icon, "icon-padding": 3, "text-field": ["get", "name"], "text-font": FONT, "text-size": 11.5,
               "text-offset": [0, 1.0], "text-anchor": "top", "text-max-width": 8, "text-optional": True},
              {"text-color": look["text"], "text-halo-color": look["halo"], "text-halo-width": 1.6}, minzoom=15),
    ]
    # The subway, each line in its own colour, is what a Korean map is read by.
    layers += [
        {"id": "subway-line", "type": "line", "source": "subway", "layout": ROUND,
         "paint": {"line-color": ["get", "colour"], "line-width": widths(1.4, 3, 6), "line-opacity": 0.85}, "minzoom": 10},
        layer("station-dot", "circle", "station", paint={"circle-radius": ["interpolate", ["linear"], ["zoom"], 11, 2.5, 16, 7],
              "circle-color": look["stop"], "circle-stroke-width": 3, "circle-stroke-color": look["station"]}),
        words("station-name", "station", 13, look["station"], look, minzoom=12,
              layout={"text-offset": [0, 0.9], "text-anchor": "top"}),
        words("place-name", "place", 16, look["place"], look, minzoom=9, maxzoom=15),
    ]
    return {
        "version": 8,
        "glyphs": "asset://map/fonts/{fontstack}/{range}.pbf",
        "sources": {
            "jason": {"type": "vector", "url": "pmtiles://asset://map/korea.pmtiles"},
            "subway": {"type": "geojson", "data": "asset://map/subway.geojson"},
        },
        "layers": layers,
    }


if __name__ == "__main__":
    assets = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets"
    for name, look in LOOKS.items():
        (assets / f"map-{name}.json").write_text(json.dumps(style(look), indent=1) + "\n")
