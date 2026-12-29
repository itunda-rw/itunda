"""What bus data can the build actually get: OpenStreetMap's routes, and the government's files."""
import collections
import re
import sys
import urllib.request

import osmium


def look(url):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"}), timeout=30) as reply:
            body = reply.read(400_000)
            print(url, "->", reply.status, reply.headers.get("Content-Type"), len(body))
            text = body.decode("utf-8", "replace")
            for found in sorted(set(re.findall(r"(?:fileDownload[^\"'<> )]*|fn_fileDataDown\([^)]*\)|downloadData\w*\([^)]*\)|\"contentUrl\"\s*:\s*\"[^\"]*\"|infId=\w+|fn_egov_downFile\([^)]*\))", text)))[:15]:
                print("    ", found[:200])
    except Exception as error:  # noqa: BLE001 - the point is to learn what fails
        print(url, "-> failed:", error)


class Buses(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.routes = []
        self.stops = 0

    def node(self, n):
        if n.tags.get("highway") == "bus_stop":
            self.stops += 1

    def relation(self, r):
        if r.tags.get("type") == "route" and r.tags.get("route") == "bus":
            members = sum(1 for m in r.members if m.type == "n")
            self.routes.append((r.tags.get("ref", ""), r.tags.get("network", ""), members))


for url in [
    "https://www.data.go.kr/data/15067528/fileData.do",
    "https://www.data.go.kr/data/15124068/fileData.do",
    "https://www.data.go.kr/data/15124064/fileData.do",
    "https://data.gg.go.kr/portal/mainPage.do",
    "https://data.seoul.go.kr/dataList/OA-21233/S/1/datasetView.do",
]:
    look(url)

found = Buses()
found.apply_file(sys.argv[1])
print("OSM bus stops:", found.stops)
print("OSM bus routes:", len(found.routes), "with stops listed:", sum(1 for r in found.routes if r[2] >= 5))
print("networks:", collections.Counter(r[1] for r in found.routes).most_common(15))
