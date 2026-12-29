"""Packs two public timetable files into the app's assets.

    python3 -I tools/timetable.py <Seoul Metro CSV> <KRIC national xlsx> app/src/main/assets/timetable.bin

Seoul: data.go.kr/data/15098251 (lines 1-9, no usage restrictions).
National: data.kric.go.kr "전체_도시철도운행정보" (the Korail lines).
The result is gzip text: a line of station names, then one line per train:
line, days (1 weekday, 2 Saturday, 4 Sunday and holidays), express, stations, minutes.
"""
import collections
import csv
import gzip
import re
import sys

import openpyxl

# Korail's sections carry the numbered lines' trains beyond Seoul Metro's own track.
KORAIL = {
    "경부선": "1", "경인선": "1", "일산선": "3", "안산과천선": "4", "수인분당선": "수인분당",
    "경의중앙선": "경의중앙", "경춘선": "경춘", "경강선": "경강", "서해선": "서해", "동해선": "동해",
}
SEOUL_DAYS = {"DAY": 1, "SAT": 2, "END": 4}
KORAIL_DAYS = {"평일": 1, "휴일": 6, "토요일": 2, "토요일+공휴일": 6}


# The national file cuts long names short.
FULL = {
    "경광주": "경기광주", "도예촌": "신둔도예촌", "세종릉": "세종대왕릉", "신이매": "이매", "신판교": "판교",
    "디엠시": "디지털미디어시티", "항공대": "한국항공대", "홍대입": "홍대입구", "효창공": "효창공원앞",
    "평내호": "평내호평", "거제해": "거제해맞이", "부교대": "교대", "신해운": "신해운대", "오시리": "오시리아",
    "부천종": "부천종합운동장", "시흥능": "시흥능곡", "시흥대": "시흥대야", "시흥청": "시흥시청", "신김포": "김포공항",
    "신소사": "소사", "신신천": "신천", "신신현": "신현", "신초지": "초지",
    "강남구": "강남구청", "남동인": "남동인더스파크", "대모산": "대모산입구", "로데오": "압구정로데오",
    "매탄권": "매탄권선", "소래포": "소래포구", "수원시": "수원시청", "신길온": "신길온천", "신수원": "수원",
    "신인천": "인천", "인천논": "인천논현", "가산디": "가산디지털단지", "금천구": "금천구청", "경마공": "경마공원",
    "과천청": "정부과천청사", "성신여": "성신여대입구", "숙대입": "숙대입구", "가락시": "가락시장",
    "경찰병": "경찰병원", "고속터": "고속터미널", "남부터": "남부터미널", "동대입": "동대입구", "동두중": "동두천중앙",
    "지청": "지행", "종로": "종로3가", "을지": "을지로3가", "동대": "동대문", "동운": "동대문역사문화공원",
}


def plain(name):
    """The same as Timetable.plain in the app, plus the national file's own short forms."""
    name = re.sub(r"\(.*?\)", "", name).replace(" ", "")
    name = re.sub(r"^[1-9](?=\D)", "", name)
    name = name[:-1] if len(name) > 2 and name.endswith("역") else name
    return FULL.get(name, name)


def minutes(clock):
    if not clock or str(clock) == "00:00:00":
        return None
    h, m, _ = str(clock).split(":")
    return int(h) * 60 + int(m)


def forward(stops):
    """Times never run backwards within a train: after midnight they carry on past 24:00."""
    out, day, last = [], 0, -1
    for station, t in stops:
        t += day
        if t < last - 600:
            day += 1440
            t += 1440
        out.append((station, t))
        last = t
    return out


def seoul(path):
    trains = collections.defaultdict(list)
    with open(path, encoding="cp949") as f:
        for r in csv.DictReader(f):
            t = minutes(r["열차출발시간"]) or minutes(r["열차도착시간"])
            if t is None:
                continue
            key = (r["호선"], SEOUL_DAYS[r["주중주말"]], int(r["급행여부"] == "1"), r["열차코드"], r["방향"])
            trains[key].append((plain(r["역사명"]), t))
    for (line, days, express, *_), stops in trains.items():
        # Sorted by the clock; a train that runs past midnight is already written as 24:00 and on.
        yield line, days, express, sorted(stops, key=lambda s: s[1])


def korail(path):
    trains = collections.defaultdict(list)
    for sheet in openpyxl.load_workbook(path, read_only=True).worksheets:
        rows = sheet.iter_rows(values_only=True)
        next(rows)
        for r in rows:
            if r[2] not in KORAIL:
                continue
            t = minutes(r[9]) or minutes(r[8])
            if t is None:
                continue
            key = (r[2], r[0], KORAIL_DAYS[r[6]], int(r[5] != "일반"), r[3], r[4])
            trains[key].append((plain(r[7]), t))
    for (name, _, days, express, *_), stops in trains.items():
        # The file lists each train in running order.
        yield KORAIL[name], days, express, forward(stops)


def main(seoul_csv, national_xlsx, out):
    names, index, lines = [], {}, set()
    for line, days, express, stops in [*seoul(seoul_csv), *korail(national_xlsx)]:
        if len(stops) < 2:
            continue
        for station, _ in stops:
            if station not in index:
                index[station] = len(names)
                names.append(station)
        times = [t for _, t in stops]
        deltas = [times[0]] + [b - a for a, b in zip(times, times[1:])]
        lines.add("\t".join([line, str(days), str(express),
                             ",".join(str(index[s]) for s, _ in stops), ",".join(map(str, deltas))]))
    with gzip.GzipFile(out, "wb", mtime=0) as f:
        f.write(("\t".join(names) + "\n" + "\n".join(sorted(lines)) + "\n").encode())
    print(len(names), "stations,", len(lines), "trains")


if __name__ == "__main__":
    main(*sys.argv[1:])
