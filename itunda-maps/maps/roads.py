"""Builds the road graph itunda Maps finds his way on, from raw OpenStreetMap data.

Format "JRD3", big-endian and laid out so the app can read it straight from the file without loading it:
header: magic, junctions N, stretches E, names K, banned turns B, shape points P
N junctions: lat, lon (millionths of a degree)
Stretch flags: 1 walk, 2 drive forward, 4 drive backward, 8 unpaved, 16 roundabout
N flags: 1 on the main walking network, 2 on the main driving network
E stretches: from, to (int), metres (float), name (int, -1 for none), first shape point (int),
    driving km/h (byte, 0 for no cars), flags (byte: 1 walk, 2 drive forward, 4 drive backward)
N+1 ints: where each junction's stretches start in the next list
2E ints: stretches by junction
P shape points: lat, lon
B banned turns: stretch driven in on, stretch it may not leave by
K+1 ints: where each name starts in the text that follows, then the names in UTF-8
"""
import math
import struct
import sys

# Typical speeds in Rwanda by road class, under the limits: hills, bends and junctions.
DRIVE = {
    "motorway": 60, "motorway_link": 30, "trunk": 50, "trunk_link": 30, "primary": 40, "primary_link": 25,
    "secondary": 32, "secondary_link": 22, "tertiary": 28, "tertiary_link": 20, "unclassified": 22,
    "residential": 18, "living_street": 10, "service": 10, "track": 10,
}
UNPAVED = {"unpaved", "dirt", "ground", "earth", "gravel", "fine_gravel", "compacted", "mud", "sand", "grass"}
FOOT_ONLY = {"footway", "path", "pedestrian", "steps", "cycleway"}
NO_FOOT = {"motorway", "motorway_link", "trunk", "trunk_link"}
CLOSED = {"no", "private"}
LONGEST = 150  # metres; long roads are cut so a start or end is never far from a junction


def speed(kind, surface):
    """Much of the country's network is dirt, which is slower whatever the road is called."""
    return round(DRIVE[kind] * (0.65 if surface in UNPAVED else 1))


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
    rough = 8 if tags.get("surface") in UNPAVED or kind == "track" else 0
    if tags.get("junction") == "roundabout":
        rough |= 16
    if drive:
        one = tags.get("oneway")
        implied = kind == "motorway" or tags.get("junction") == "roundabout"
        if one == "-1":
            flags |= 4
        elif one in ("yes", "1", "true") or (implied and one != "no"):
            flags |= 2
        else:
            flags |= 6
    return (speed(kind, tags.get("surface")) if drive else 0, flags | rough) if flags else None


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
    around = [[] for _ in nodes]
    for i, (a, b, _, kmh, flags, *_) in enumerate(edges):
        around[a].append(i)
        around[b].append(i)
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
    points = sum(len(edge[5]) for edge in edges)
    out = bytearray(b"JRD3" + struct.pack(">iiiii", len(nodes), len(edges), len(names), len(bans), points))
    for lat, lon in nodes:
        out += struct.pack(">ii", lat, lon)
    out += bytes((i in on_foot) | (i in by_car) << 1 for i in range(len(nodes)))
    start = 0
    for a, b, length, kmh, flags, shape, _, name in edges:
        out += struct.pack(">iifiibb", a, b, length, names.get(name, -1), start, kmh, flags)
        start += len(shape)
    start = 0
    for stretches in around:
        out += struct.pack(">i", start)
        start += len(stretches)
    out += struct.pack(">i", start)
    for stretches in around:
        out += struct.pack(f">{len(stretches)}i", *stretches)
    for edge in edges:
        for lat, lon in edge[5]:
            out += struct.pack(">ii", lat, lon)
    for a, _, b in bans:
        out += struct.pack(">ii", a, b)
    texts = [name.encode("utf-8")[:200] for name in names]
    start = 0
    for text in texts:
        out += struct.pack(">i", start)
        start += len(text)
    out += struct.pack(">i", start)
    out += b"".join(texts)
    return out


def main(path, target, south, west, north, east):
    import osmium

    ways, rules = [], []

    class Roads(osmium.SimpleHandler):
        def way(self, w):
            use = modes(w.tags)
            if not use:
                return
            name = w.tags.get("name") or ""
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
