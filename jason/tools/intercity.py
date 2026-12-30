#!/usr/bin/env python3
"""Packs Korail's two timetable workbooks into Jason's intercity rail file.

    python3 -I tools/intercity.py <KTX.xlsx> <regular trains.xlsx> app/src/main/assets/intercity.bin

The output is gzip text. Line 1: the station names, tab separated. Then one train per line:
kind, number, day mask, stops; a stop is station:arrive:depart in minutes after midnight.
Day mask: bits 0-6 are Monday to Sunday.
"""
import datetime
import gzip
import re
import sys
from collections import Counter

import openpyxl

DAYS = "월화수목금토일"
EVERY = 127
NOTES = Counter()


def squeeze(value):
    return re.sub(r"\s", "", str(value)) if value is not None else ""


def station(value):
    name = re.sub(r"\(.*?\)", "", squeeze(value))
    return {"여수EXPO": "여수엑스포"}.get(name, name)


def minutes(value):
    """Minutes after midnight; None where the train does not stop (blank or 00:00:00)."""
    if isinstance(value, datetime.datetime):
        value = value.time()
    if isinstance(value, datetime.time):
        total = value.hour * 60 + value.minute
    else:
        found = re.fullmatch(r"(\d{1,2}):(\d\d)(:\d\d)?", squeeze(value))
        if not found:
            return None
        total = int(found[1]) * 60 + int(found[2])
    return total or None


def span(first, last):
    a, b = DAYS.index(first), DAYS.index(last)
    return sum(1 << (i % 7) for i in range(a, a + (b - a) % 7 + 1))


def days(value):
    """The days a remark names. A remark about something else leaves the train daily."""
    text = squeeze(value)
    if not text or text in ("매일", "00:00:00"):
        return EVERY
    ranged = re.fullmatch(rf"([{DAYS}])[~\-]([{DAYS}])(요일)?(만)?(운행)?", text)
    if ranged:
        return span(ranged[1], ranged[2])
    listed = re.fullmatch(rf"([{DAYS}](?:[,·/]?[{DAYS}])*)(요일)?(만)?(운행)?", text)
    if listed:
        return sum(1 << DAYS.index(c) for c in set(listed[1]) if c in DAYS)
    NOTES[str(value)] += 1
    return EVERY


def add(trains, kind, number, mask, stops):
    """A train appears on every sheet whose line it runs on; its stops are joined."""
    entry = trains.setdefault((number, mask), {"kind": kind, "stops": {}})
    for name, arrive, depart in stops:
        old = entry["stops"].get(name)
        entry["stops"][name] = (min(arrive, old[0]), max(depart, old[1])) if old else (arrive, depart)


def ktx(path, trains):
    """One train per row, one station per column; the two directions sit side by side."""
    for sheet in openpyxl.load_workbook(path, data_only=True):
        rows = list(sheet.iter_rows(values_only=True))
        for head, row in enumerate(rows):
            for start, cell in enumerate(row):
                if squeeze(cell) != "열차번호":
                    continue
                columns, note = [], None
                for c in range(start + 2, len(row)):
                    title = squeeze(row[c])
                    if title.startswith("비고"):
                        note = c
                        break
                    if title:
                        columns.append((c, station(row[c])))
                for line in rows[head + 1:]:
                    number = squeeze(line[start])
                    if not number.isdigit():
                        continue
                    stops = [(name, m, m) for c, name in columns if (m := minutes(line[c])) is not None]
                    kind = squeeze(line[start + 1]).replace("KTX_", "KTX-").replace("KTX산", "KTX-산") or "KTX"
                    add(trains, kind, number, days(line[note]) if note is not None else EVERY, stops)


def regular(path, trains):
    """One train per column, one station per row, in blocks that each have their own heading."""
    for sheet in openpyxl.load_workbook(path, data_only=True):
        rows = list(sheet.iter_rows(values_only=True))
        for head, row in enumerate(rows):
            labels = [c for c, cell in enumerate(row) if squeeze(cell) == "열차번호"]
            for n, label in enumerate(labels):
                edge = labels[n + 1] if n + 1 < len(labels) else len(row)
                columns = [c for c in range(label + 1, edge) if squeeze(row[c]).isdigit()]
                body, note = [], None
                for line in rows[head + 1:]:
                    title = squeeze(line[label])
                    if title == "비고":
                        note = line
                        break
                    if title in ("열차번호", "시발역", "종착역"):
                        break
                    body.append(line)
                for c in columns:
                    stops, last, name = [], 0, ""
                    for line in body:
                        name = station(line[label]) or name
                        m = minutes(line[c])
                        if m is None or not name:
                            continue
                        while m < last - 720:
                            m += 1440
                        last = m
                        stops.append((name, m, m))
                    kind = squeeze(rows[head - 1][c]) or "열차"
                    add(trains, kind, squeeze(row[c]), days(note[c]) if note else EVERY, stops)


def main(fast, slow, out):
    trains = {}
    ktx(fast, trains)
    regular(slow, trains)
    # A sheet without a remark lists a few stops of a train that another sheet limits to some days.
    for number, mask in list(trains):
        if mask != EVERY:
            continue
        other = next((m for n, m in trains if n == number and m != EVERY), None)
        if other is not None:
            part = trains.pop((number, mask))
            add(trains, part["kind"], number, other, [(n, a, d) for n, (a, d) in part["stops"].items()])
    names, lines = {}, []
    for (number, mask), train in sorted(trains.items()):
        stops = [(name, a, d) for name, (a, d) in train["stops"].items()]
        if stops and max(s[1] for s in stops) - min(s[1] for s in stops) > 720:
            stops = [(n, a + 1440 if a < 720 else a, d + 1440 if d < 720 else d) for n, a, d in stops]
        stops.sort(key=lambda s: (s[1], s[2]))
        if len(stops) < 2:
            continue
        packed = " ".join(f"{names.setdefault(n, len(names))}:{a}:{d}" for n, a, d in stops)
        lines.append(f"{train['kind']}|{number}|{mask}|{packed}")
    text = "\t".join(names) + "\n" + "\n".join(lines) + "\n"
    with open(out, "wb") as file:
        file.write(gzip.compress(text.encode(), 9, mtime=0))
    print(len(names), "stations", len(lines), "trains", Counter(l.split("|")[0] for l in lines))
    print("station names:", " ".join(sorted(names)))
    print("remarks left as daily:", dict(NOTES))


if __name__ == "__main__":
    main(*sys.argv[1:])
