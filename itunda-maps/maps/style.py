"""Writes the two looks of the map, light and dark, into the app's assets. Run it after changing colours."""
import json
import pathlib

LOOKS = {
    "light": dict(
        land="#f4f2ed", green="#cbe8c4", water="#a7d1f4", building="#dcd5c6", outline="#bfb6a3",
        road="#ffffff", casing="#d4cfc2", main="#ffe495", main_casing="#e6bd55", fast="#ffc083", fast_casing="#e59047",
        foot="#b9b2a2", rail="#a9a59b", text="#45434d", faint="#77737f", halo="#ffffff", place="#25232e",
        bus="#625fe6", forest="#cde5c1", shrub="#dbeac6", grass="#e8eed3", crop="#efeed8", marsh="#d2e7da", dirt="#e6d3b3", school="#efe9d8", hospital="#f6e0e0", work="#eae7ef", airport="#e4e4ee", border="#9a8fc4", lake="#3d7bb8", shade="#6b6250", light="#ffffff",
    ),
    "dark": dict(
        land="#1a1924", green="#1d3027", water="#1d3254", building="#302d46", outline="#47436a",
        road="#3b3852", casing="#14131c", main="#6e6445", main_casing="#14131c", fast="#8a5f45", fast_casing="#14131c",
        foot="#57536b", rail="#5d5a6b", text="#d3d0e6", faint="#a5a1bd", halo="#13121b", place="#ffffff",
        bus="#8f89ff", forest="#1c3026", shrub="#1d2c24", grass="#1e2723", crop="#212421", marsh="#1a2b2f", dirt="#6a5a46", school="#26242c", hospital="#2f2130", work="#232130", airport="#2a2a3a", border="#6f67a6", lake="#7fa8dc", shade="#000000", light="#4a4670",
    ),
}
# Kinds of place and the picture each gets (drawn by PoiIcons.kt).
POI = {
    "poi-food": ["restaurant", "fast_food", "bar", "pub", "food_court"],
    "poi-cafe": ["cafe", "bakery"],
    "poi-shop": ["convenience", "supermarket", "mall", "department_store"],
    "poi-medical": ["hospital", "clinic", "dentist", "doctors", "veterinary", "health_post"],
    "poi-pharmacy": ["pharmacy"],
    "poi-bank": ["bank", "atm", "bureau_de_change", "money_transfer", "mobile_money_agent"],
    "poi-school": ["school", "university", "library", "college", "kindergarten"],
    "poi-sight": ["attraction", "museum", "cinema", "theatre"],
    "poi-hotel": ["hotel", "guest_house", "motel", "hostel"],
    "poi-fuel": ["fuel"],
    "poi-market": ["marketplace"],
    "poi-moto": ["motorcycle_taxi"],
}

UNPAVED = ["unpaved", "dirt", "ground", "earth", "gravel", "fine_gravel", "compacted", "mud", "sand", "grass"]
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
    out = {"id": name, "type": kind, "source": "itunda", "source-layer": source, **more}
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
        # What the countryside is covered with, as a satellite saw it; mapped parks and water lie on top.
        {"id": "cover", "type": "fill", "source": "cover", "source-layer": "cover",
         "paint": {"fill-antialias": False, "fill-color": ["match", ["get", "kind"], "forest", look["forest"], "mangrove", look["forest"],
                                                          "shrub", look["shrub"], "grass", look["grass"], "crop", look["crop"],
                                                          "wetland", look["marsh"], look["land"]]}},
        layer("green", "fill", "green", paint={"fill-color": look["green"]}),
        layer("area", "fill", "area", paint={"fill-color": ["case", ["has", "aeroway"], look["airport"],
              ["match", ["get", "class"], ["school", "university", "college"], look["school"], "hospital", look["hospital"], look["work"]]]}),
        # The hills, lit from the north-west: Rwanda is read by its ridges and valleys.
        {"id": "hills", "type": "hillshade", "source": "terrain",
         "paint": {"hillshade-shadow-color": look["shade"], "hillshade-highlight-color": look["light"],
                   "hillshade-accent-color": look["shade"], "hillshade-exaggeration": 0.35}},
        layer("water", "fill", "water", paint={"fill-color": look["water"]}),
        layer("river", "line", "river", ROUND, {"line-color": look["water"], "line-width": widths(0.8, 2.2, 8)}),
        layer("runway", "line", "runway", paint={"line-color": look["casing"], "line-width": widths(1.5, 6, 30)}),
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
    # Dirt roads look like dirt: which way is paved matters on a moto.
    layers.append(layer("dirt", "line", "road", ROUND, {"line-color": look["dirt"], "line-width": widths(0.2, 1.6, 9)},
                        filter=["match", ["get", "surface"], UNPAVED, True, False], minzoom=13))
    layers += [
        layer("boundary", "line", "boundary", paint={"line-color": look["border"], "line-width": 1.2, "line-dasharray": [3, 2]},
              filter=["match", ["get", "level"], ["2", "4", "6"], True, False]),
        # Which way a one-way street runs.
        layer("oneway", "symbol", "road", {"symbol-placement": "line", "symbol-spacing": 90, "text-field": ">", "text-font": FONT,
                                           "text-size": 15, "text-keep-upright": False}, {"text-color": look["faint"]},
              filter=["==", ["get", "oneway"], "yes"], minzoom=16),
        words("road-name", "road", 11, look["faint"], look, minzoom=14.5, layout={"symbol-placement": "line"}),
        words("building-name", "building", 11, look["faint"], look, minzoom=17.5),
    ]
    icon = ["match", ["get", "kind"]]
    for name, kinds in POI.items():
        icon += [kinds, name]
    icon.append("poi-office")
    layers += [
        # Pictures that would overlap are left out until there is room, which is what keeps a busy street readable.
        layer("poi-dot", "symbol", "poi",
              {"icon-image": icon, "icon-padding": 4, "text-field": ["step", ["zoom"], "", 15.5, ["get", "name"]], "text-font": FONT, "text-size": 11.5,
               "text-offset": [0, 1.0], "text-anchor": "top", "text-max-width": 8, "text-optional": True},
              {"text-color": look["text"], "text-halo-color": look["halo"], "text-halo-width": 1.6}, minzoom=15),
    ]
    layers += [
        layer("bus-dot", "circle", "bus", paint={"circle-radius": ["interpolate", ["linear"], ["zoom"], 13, 3, 17, 6.5],
              "circle-color": "#ffffff", "circle-stroke-width": 3, "circle-stroke-color": look["bus"]}),
        words("bus-name", "bus", 11.5, look["bus"], look, minzoom=16, layout={"text-offset": [0, 0.9], "text-anchor": "top"}),
        words("house-number", "house", 10, look["faint"], look, minzoom=17.5, layout={"text-field": ["get", "number"]}),
        layer("major-dot", "symbol", "major",
              {"icon-image": icon, "icon-padding": 8, "text-field": ["get", "name"], "text-font": FONT, "text-size": 11.5,
               "text-offset": [0, 1.0], "text-anchor": "top", "text-max-width": 8, "text-optional": True},
              {"text-color": look["text"], "text-halo-color": look["halo"], "text-halo-width": 1.6}, minzoom=12.5, maxzoom=15),
        # Places OpenStreetMap does not have, from Overture; offices and the like only close up, to keep streets calm.
        *[{"id": name, "type": "symbol", "source": "more", "minzoom": zoom, "filter": keep,
           "layout": {"icon-image": icon, "icon-padding": 4, "text-field": ["step", ["zoom"], "", zoom + 1, ["get", "name"]], "text-font": FONT,
                      "text-size": 11.5, "text-offset": [0, 1.0], "text-anchor": "top", "text-max-width": 8, "text-optional": True},
           "paint": {"text-color": look["text"], "text-halo-color": look["halo"], "text-halo-width": 1.6}}
          for name, zoom, keep in (("more-dot", 15, ["!", ["in", ["get", "kind"], ["literal", ["business", "umudugudu"]]]]),
                                   ("more-minor", 17, ["==", ["get", "kind"], "business"]))],
        {"id": "village-name", "type": "symbol", "source": "more", "minzoom": 14.5, "maxzoom": 17.5, "filter": ["==", ["get", "kind"], "umudugudu"],
         "layout": {"text-field": ["get", "name"], "text-font": FONT, "text-size": 12, "text-padding": 12},
         "paint": {"text-color": look["faint"], "text-halo-color": look["halo"], "text-halo-width": 1.6}},
        words("water-name", "water_name", 13, look["lake"], look, minzoom=9),
        words("peak-name", "peak", 11.5, look["faint"], look, minzoom=11),
        words("place-name", "place", 16, look["place"], look, minzoom=9, maxzoom=16.5),
    ]
    return {
        "version": 8,
        "glyphs": "asset://map/fonts/{fontstack}/{range}.pbf",
        "sources": {
            "itunda": {"type": "vector", "url": "pmtiles://asset://map/rwanda.pmtiles"},
            "cover": {"type": "vector", "url": "pmtiles://asset://map/cover.pmtiles"},
            "more": {"type": "geojson", "data": "asset://map/more.geojson"},
            "terrain": {"type": "raster-dem", "url": "pmtiles://asset://map/terrain.pmtiles", "encoding": "terrarium", "tileSize": 256},
        },
        "layers": layers,
    }


if __name__ == "__main__":
    assets = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets"
    for name, look in LOOKS.items():
        (assets / f"map-{name}.json").write_text(json.dumps(style(look), indent=1) + "\n")
