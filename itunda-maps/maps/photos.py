"""Photos of places in Rwanda, for the place cards: the picture Wikidata gives a place, from Wikimedia Commons.

Only pictures that may be reused commercially are kept (public domain, CC0, CC BY, CC BY-SA), each with its
author, licence and page, which the app shows beside it. People are left out.
"""
import html
import io
import json
import re
import sqlite3
import sys
import time
import urllib.parse
import urllib.request

from PIL import Image, ImageOps

AGENT = "itunda-maps-data/1.0 (https://github.com/itunda-rw/itunda)"
# Everything in Rwanda (Q1037) with a position and a picture, humans (Q5) excepted.
QUERY = """SELECT ?item ?name ?about ?at ?image WHERE {
  ?item wdt:P17 wd:Q1037; wdt:P625 ?at; wdt:P18 ?image.
  FILTER NOT EXISTS { ?item wdt:P31 wd:Q5 }
  ?item rdfs:label ?name. FILTER(LANG(?name) = "en")
  OPTIONAL { ?item schema:description ?about. FILTER(LANG(?about) = "en") }
}"""
FREE = re.compile(r"^(cc0|cc[ -]by([ -]sa)?[ -]?\d|public domain|pd\b)", re.I)


def get(url):
    for wait in (5, 30, 90, None):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENT}), timeout=60) as reply:
                return reply.read()
        except OSError as error:
            if wait is None:
                raise
            print("retrying:", error)
            time.sleep(wait)


def words(markup):
    return " ".join(html.unescape(re.sub(r"<[^>]+>", " ", markup or "")).split())[:80]


def credit(meta):
    """(author, licence) when the picture may be used here, else None."""
    value = lambda key: words((meta.get(key) or {}).get("value"))
    licence, author = value("LicenseShortName"), value("Artist")
    if not FREE.match(licence) or "-nc" in licence.lower() or "-nd" in licence.lower():
        return None
    if not author and licence.lower().startswith("cc by"):
        return None  # a licence that asks for a name we do not have
    return author, licence


def small(picture):
    """Card-sized and lightly packed: the whole country's photos should not outweigh its map."""
    image = ImageOps.exif_transpose(Image.open(io.BytesIO(picture))).convert("RGB")
    image.thumbnail((480, 480))
    out = io.BytesIO()
    image.save(out, "JPEG", quality=68, optimize=True)
    return out.getvalue()


def main(target):
    rows = json.loads(get("https://query.wikidata.org/sparql?format=json&query=" + urllib.parse.quote(QUERY)))["results"]["bindings"]
    db = sqlite3.connect(target)
    db.execute("DROP TABLE IF EXISTS photos")
    db.execute("CREATE TABLE photos (name TEXT, about TEXT, lat REAL, lon REAL, author TEXT, licence TEXT, page TEXT, image BLOB)")
    seen, kept, refused = set(), 0, 0
    for row in rows:
        item = row["item"]["value"]
        point = re.match(r"Point\(([-\d.]+) ([-\d.]+)\)", row["at"]["value"])
        if item in seen or not point:
            continue
        seen.add(item)
        file = urllib.parse.unquote(row["image"]["value"].rsplit("/", 1)[1])
        if not file.lower().endswith((".jpg", ".jpeg", ".png")):
            continue  # maps and flags come as drawings
        asked = urllib.parse.urlencode({"action": "query", "format": "json", "titles": "File:" + file, "prop": "imageinfo",
                                        "iiprop": "url|extmetadata", "iiurlwidth": 500})
        page = next(iter(json.loads(get("https://commons.wikimedia.org/w/api.php?" + asked))["query"]["pages"].values()))
        info = (page.get("imageinfo") or [None])[0]
        who = info and credit(info.get("extmetadata") or {})
        if not who:
            refused += 1
            continue
        picture = small(get(info["thumburl"]))
        db.execute("INSERT INTO photos VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                   (row["name"]["value"], (row.get("about") or {}).get("value", ""), float(point[2]), float(point[1]),
                    *who, info["descriptionurl"], picture))
        kept += 1
        time.sleep(1)  # Wikimedia asks to be fetched from gently
    db.commit()
    db.close()
    print("PHOTOS:", len(seen), "places with a picture;", kept, "kept,", refused, "refused for their licence")
    if kept == 0:
        sys.exit("no photos at all: the query or the answer is not what was expected")


if __name__ == "__main__":
    main(sys.argv[1])
