"""Builds the road graph Jason finds his way on, from raw OpenStreetMap data.

Format, big-endian: "JRD2", node count, edge count, name count, banned turn count; the street names, each a
short length and UTF-8; per node lat, lon (millionths of a degree) and flags
(1 on the main walking network, 2 on the main driving network); per edge from, to (int), metres (float),
driving km/h (byte, 0 for no cars), flags (1 walk, 2 drive forward, 4 drive backward), street name (int,
-1 for none), shape point count (short) and the points between the two ends; per banned turn the edge
driven in on, the junction and the edge it may not leave by.
"""
import math
import struct
import sys

# Typical Seoul city speeds by road class, well under the limits: lights and queues are most of a trip.
DRIVE = {
    "motorway": 60, "motorway_link": 30, "trunk": 45, "trunk_link": 30, "primary": 25, "primary_link": 20,
    "secondary": 22, "secondary_link": 18, "tertiary": 20, "tertiary_link": 16, "unclassified": 15,
    "residential": 15, "living_street": 10, "service": 10,
}
FOOT_ONLY = {"footway", "path", "pedestrian", "steps", "track", "cycleway"}
NO_FOOT = {"motorway", "motorway_link", "trunk", "trunk_link"}
CLOSED = {"no", "private"}
LONGEST = 150  # metres; long roads are cut so a start or end is never far from a junction


def modes(tags):
    """(kmh, flags) for a way, or None when nobody can use it."""
    kind = tags.get("highway")
    if kind not in DRIVE and kind not in FOOT_ONLY:
        return None
    if tags.get("area") == "yes":
        return None
    shut = tags.get("access") in CLOSED
    foot, car = tags.get("foot"), tags.get("motor_vehicle") or tags.get("motorcar") or tags.get("vehicle")
    walk = kind not in NO_FOOT and foot not in CLOSED and (not shut or foot in ("yes", "designated"))
    drive = kind in DRIVE and car not in CLOSED and (not shut or car == "yes")
    flags = 1 if walk else 0
    if drive:
        one = tags.get("oneway")
        implied = kind == "motorway" or tags.get("junction") == "roundabout"
        if one == "-1":
            flags |= 4
        elif one in ("yes", "1", "true") or (implied and one != "no"):
            flags |= 2
        else:
            flags |= 6
    return (DRIVE[kind] if drive else 0, flags) if flags else None


def metres(a, b):
    """Distance between two (lat, lon) in millionths of a degree."""
    lat = math.radians((a[0] + b[0]) / 2e6)
    return math.hypot((b[0] - a[0]) * 0.11132, (b[1] - a[1]) * 0.11132 * math.cos(lat))


def build(ways):
    """ways: (kmh, flags, [(node id, (lat, lon)), ...], way id, name). Returns nodes, edges and each node's id."""
    uses = {}
    for _, _, points, *_ in ways:
        for i, (ref, _) in enumerate(points):
            uses[ref] = uses.get(ref, 0) + (2 if i in (0, len(points) - 1) else 1)
    nodes, ids, edges = [], {}, []

    def node(ref, at):
        if ref not in ids:
            ids[ref] = len(nodes)
            nodes.append(at)
        return ids[ref]

    for kmh, flags, points, way, name in ways:
        start, shape, length = 0, [], 0.0
        for i in range(1, len(points)):
            ref, at = points[i]
            length += metres(points[i - 1][1], at)
            if uses[ref] > 1 or length >= LONGEST or i == len(points) - 1:
                edges.append((node(*points[start]), node(ref, at), length, kmh, flags, shape, way, name))
                start, shape, length = i, [], 0.0
            else:
                shape.append(at)
    return nodes, edges, ids


def banned(rules, edges, ids):
    """rules: (only, from way, via node id, to way). Returns (edge in, junction, edge out) not to be driven."""
    at = {}
    for i, edge in enumerate(edges):
        for end in (edge[0], edge[1]):
            at.setdefault(end, []).append(i)
    bans = set()
    for only, from_way, via, to_way in rules:
        node = ids.get(via)
        if node is None:
            continue
        around = at.get(node, [])
        for a in [i for i in around if edges[i][6] == from_way]:
            to = {i for i in around if edges[i][6] == to_way and i != a}
            if not to:
                continue
            for b in around:
                if b != a and ((b not in to) if only else (b in to)):
                    bans.add((a, node, b))
    return sorted(bans)


def largest_strong(count, arcs):
    """The biggest set of nodes that can all reach each other (Tarjan, without recursion)."""
    index, low, on, stack, best, n = [0] * count, [0] * count, [False] * count, [], [], 0
    for root in range(count):
        if index[root] or not arcs[root]:
            continue
        n += 1
        index[root] = low[root] = n
        stack.append(root)
        on[root] = True
        work = [(root, iter(arcs[root]))]
        while work:
            v, rest = work[-1]
            for w in rest:
                if not index[w]:
                    n += 1
                    index[w] = low[w] = n
                    stack.append(w)
                    on[w] = True
                    work.append((w, iter(arcs[w])))
                    break
                if on[w]:
                    low[v] = min(low[v], index[w])
            else:
                work.pop()
                if work:
                    u = work[-1][0]
                    low[u] = min(low[u], low[v])
                if low[v] == index[v]:
                    group = []
                    while True:
                        w = stack.pop()
                        on[w] = False
                        group.append(w)
                        if w == v:
                            break
                    if len(group) > len(best):
                        best = group
    return set(best)


def pack(nodes, edges, bans=()):
    walk = [[] for _ in nodes]
    drive = [[] for _ in nodes]
    quick = set()  # ends of expressways: never a place to start or stop
    for a, b, _, kmh, flags, *_ in edges:
        if flags & 1:
            walk[a].append(b)
            walk[b].append(a)
        if flags & 2:
            drive[a].append(b)
        if flags & 4:
            drive[b].append(a)
        if kmh >= 45:
            quick.update((a, b))
    on_foot, by_car = largest_strong(len(nodes), walk), largest_strong(len(nodes), drive) - quick
    names = {}
    for edge in edges:
        if edge[7]:
            names.setdefault(edge[7], len(names))
    out = bytearray(b"JRD2" + struct.pack(">iiii", len(nodes), len(edges), len(names), len(bans)))
    for name in names:
        text = name.encode("utf-8")[:200]
        out += struct.pack(">H", len(text)) + text
    for i, (lat, lon) in enumerate(nodes):
        out += struct.pack(">iib", lat, lon, (i in on_foot) | (i in by_car) << 1)
    for a, b, length, kmh, flags, shape, _, name in edges:
        out += struct.pack(">iifbbih", a, b, length, kmh, flags, names.get(name, -1), len(shape))
        for lat, lon in shape:
            out += struct.pack(">ii", lat, lon)
    for ban in bans:
        out += struct.pack(">iii", *ban)
    return bytes(out)


def main(path, target, south, west, north, east):
    import osmium

    ways, rules = [], []

    class Roads(osmium.SimpleHandler):
        def way(self, w):
            use = modes(w.tags)
            if not use:
                return
            name = w.tags.get("name:ko") or w.tags.get("name") or ""
            run = []
            for n in w.nodes:
                at = n.location
                if at.valid() and south <= at.lat <= north and west <= at.lon <= east:
                    run.append((n.ref, (round(at.lat * 1e6), round(at.lon * 1e6))))
                    continue
                if len(run) > 1:
                    ways.append((*use, run, w.id, name))
                run = []
            if len(run) > 1:
                ways.append((*use, run, w.id, name))

        def relation(self, r):
            kind = r.tags.get("restriction") or r.tags.get("restriction:motorcar") or ""
            if r.tags.get("type") != "restriction" or not kind.startswith(("no_", "only_")):
                return
            if "motorcar" in (r.tags.get("except") or ""):
                return
            ends = {m.role: (m.type, m.ref) for m in r.members}
            src, via, dst = ends.get("from"), ends.get("via"), ends.get("to")
            # Turns that go through a whole road rather than a junction are left out.
            if src and via and dst and (src[0], via[0], dst[0]) == ("w", "n", "w"):
                rules.append((kind.startswith("only_"), src[1], via[1], dst[1]))

    Roads().apply_file(path, locations=True)
    nodes, edges, ids = build(ways)
    bans = banned(rules, edges, ids)
    print(len(ways), "roads,", len(nodes), "junctions,", len(edges), "stretches,", len(bans), "banned turns")
    if len(edges) < 50000:
        sys.exit("far too few roads: the data or the box is wrong")
    with open(target, "wb") as out:
        out.write(pack(nodes, edges, bans))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], *(float(x) for x in sys.argv[3:7]))
