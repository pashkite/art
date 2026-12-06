#!/usr/bin/env python3
"""Turns Dots' 2026-12-06 candidate lists (two CSVs from the owner's Google Drive) plus our own re-check
into app data.

Inputs (not committed: the owner's Drive files):
  artium_강좌링크_20261206.csv, artium_이미지자료_20261206.csv  — collected by the "Dots" agent
  verified.json — written by our re-check (scratch tool verify_dots.py): every course page opened
                  (YouTube via oEmbed), every image licence read from the holder's own API or page.

Outputs:
  tools/content_validator/external_candidates_dots_20261206.json  — all 670 candidates with the
      re-check result and why each was accepted or excluded (the record the CSVs leave out).
  core/content/src/main/assets/courses/courses.json  — accepted course links (PRODUCT_SPEC §87).
Images are then bundled by bundle_images.py from the accepted image candidates (ids DOT-###).

Usage: python3 -I import_dots_20261206.py <courses.csv> <images.csv> <verified.json>
"""
import csv
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
CANDIDATES = os.path.join(os.path.dirname(__file__), "external_candidates_dots_20261206.json")
COURSES = os.path.join(ROOT, "core", "content", "src", "main", "assets", "courses", "courses.json")
TRACKS = {f"F0{i}" for i in range(1, 8)} | {f"H0{i}" for i in range(1, 6)} | {f"S0{i}" for i in range(1, 4)} | {f"A0{i}" for i in range(1, 6)}

LICENCE_URLS = {
    "CC0 1.0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "Public Domain Mark 1.0": "https://creativecommons.org/publicdomain/mark/1.0/",
}


def tracks_of(text):
    return [t for t in (x.strip().upper() for x in re.split(r"[;,/ ]+", text or "")) if t in TRACKS]


def normalise_licence(found, source):
    """Open licence label from what the holder states, or None (excluded)."""
    f = (found or "").strip()
    low = f.lower()
    if not f or "not public domain" in low:
        return None
    if "metmuseum" in source and "cc0" in low:
        return "CC0 1.0 (Met Open Access)"
    if "federal government" in low:
        return "Public Domain (US federal government work)"
    if "opengameart" in source:
        # A page may list several licences; the first Creative Commons one applies (CC0 preferred).
        parts = [p.strip() for p in f.split(";")]
        for want in ("CC0", "CC-BY 4.0", "CC-BY 3.0", "CC-BY-SA 4.0", "CC-BY-SA 3.0"):
            if want in parts:
                return {"CC0": "CC0 1.0"}.get(want, want.replace("CC-BY-SA", "CC BY-SA").replace("CC-BY", "CC BY"))
        return None
    if "cc0" in low:
        return "CC0 1.0"
    if "mark" in low and "public domain" in low or low == "pdm":
        return "Public Domain Mark 1.0"
    if low.startswith("public domain") or low.startswith("pd"):
        return "Public Domain"
    m = re.match(r"cc[ -]by[ -]sa[ -]?(\d\.\d)", low)
    if m:
        return f"CC BY-SA {m.group(1)}"
    m = re.match(r"cc[ -]by[ -]?(\d\.\d)", low)
    if m:
        return f"CC BY {m.group(1)}"
    return None


def licence_url(label, given=""):
    if given:
        return given if given.endswith("/") else given + "/"
    if label in LICENCE_URLS:
        return LICENCE_URLS[label]
    if label.startswith("CC0"):
        return LICENCE_URLS["CC0 1.0"]
    m = re.match(r"CC BY-SA (\d\.\d)", label)
    if m:
        return f"https://creativecommons.org/licenses/by-sa/{m.group(1)}/"
    m = re.match(r"CC BY (\d\.\d)", label)
    if m:
        return f"https://creativecommons.org/licenses/by/{m.group(1)}/"
    if label.startswith("Public Domain"):
        return LICENCE_URLS["Public Domain Mark 1.0"]
    return ""


def main():
    courses = list(csv.DictReader(open(sys.argv[1], encoding="utf-8-sig")))
    images = list(csv.DictReader(open(sys.argv[2], encoding="utf-8-sig")))
    ver = json.load(open(sys.argv[3], encoding="utf-8"))
    vc = {v["no"]: v for v in ver["courses"]}
    vi = {v["no"]: v for v in ver["images"]}
    checked = ver["checkedDate"]
    out_courses, record = [], {"collectedBy": "Dots (owner's research agent)", "collectedDate": "2026-12-06",
                               "recheckedDate": checked, "courses": [], "images": []}

    for r in courses:
        v = vc.get(r["번호"], {})
        tracks = tracks_of(r["관련과정(예: A01;H03)"])
        reason = None
        if not v.get("ok"):
            reason = f"원본이 열리지 않음 (HTTP {v.get('status')})"
        elif not tracks:
            reason = "과정 코드 없음"
        cid = f"CRS-{int(r['번호']):03d}"
        record["courses"].append({
            "id": cid, "title": r["제목"], "url": r["주소"], "csv": r, "recheck": v,
            "accepted": reason is None, "excludedReason": reason,
        })
        if reason:
            continue
        price = r["무료유료"] if r["무료유료"] in ("무료", "유료") else "미확인"
        login = r["로그인필요"] if r["로그인필요"] in ("예", "아니오") else "미확인"
        out_courses.append({
            "id": cid, "title": r["제목"].strip(), "url": r["주소"].strip(),
            "kind": r["종류(영상/재생목록/글/강좌사이트)"], "site": r["채널또는사이트"].strip(),
            "language": r["언어"], "price": price, "login": login, "trackIds": tracks,
            "summaryKo": r["내용요약(한 줄)"].strip(), "checkedDate": checked,
            "checkMethod": v.get("method", ""), "pageTitle": (v.get("title") or "")[:160],
            "collectedBy": "Dots 2026-12-06",
        })

    n = 0
    for r in images:
        v = vi.get(r["번호"], {})
        lic = normalise_licence(v.get("license", ""), r["원본페이지주소"]) if v.get("status") == 200 else None
        reason = None
        if v.get("status") != 200:
            reason = f"원본 확인 불가 (HTTP {v.get('status')})"
        elif lic is None:
            reason = f"공개 라이선스 확인 안 됨 (원본 표기: {v.get('license') or '없음'})"
        elif not v.get("renderUrl"):
            reason = "이미지 주소 없음"
        entry = {"no": r["번호"], "title": r["제목"], "sourceUrl": r["원본페이지주소"], "csv": r, "recheck": v,
                 "accepted": reason is None, "excludedReason": reason}
        if reason is None:
            n += 1
            entry.update({
                "id": f"DOT-{n:03d}", "license": lic, "licenseUrl": licence_url(lic, v.get("licenseUrl", "")),
                "author": (v.get("author") or r["작가"]).strip()[:200], "provider": r["제공처"],
                "renderUrl": v["renderUrl"], "trackIds": tracks_of(r["관련과정"]),
                "use": r["용도(단원/크로키/모작)"], "whyKo": r["왜도움되나(한 줄)"].strip(),
                "date": r["날짜"], "adultNudity": r["성인누드(예/아니오)"] == "예",
            })
        record["images"].append(entry)

    os.makedirs(os.path.dirname(COURSES), exist_ok=True)
    with open(COURSES, "w", encoding="utf-8") as f:
        json.dump(out_courses, f, ensure_ascii=False, indent=1)
        f.write("\n")
    with open(CANDIDATES, "w", encoding="utf-8") as f:
        json.dump(record, f, ensure_ascii=False, indent=1)
        f.write("\n")
    acc_i = sum(e["accepted"] for e in record["images"])
    print(f"courses {len(out_courses)}/{len(courses)} accepted; images {acc_i}/{len(images)} accepted")
    for kind in ("courses", "images"):
        reasons = {}
        for e in record[kind]:
            if not e["accepted"]:
                reasons[e["excludedReason"]] = reasons.get(e["excludedReason"], 0) + 1
        print(kind, "excluded:", reasons)


if __name__ == "__main__":
    main()
