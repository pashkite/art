#!/usr/bin/env python3
"""Finds one Met Open Access (CC0) picture per lesson for the tracks that had none, from
lesson_reference_queries.QUERIES, and writes candidates for review.

Output: a JSON list in the references.json format (REF-<lesson>-1). Nothing is added to the app
until the candidates are reviewed (contact sheet) and merged with --merge.
Usage: python3 -I find_lesson_references.py OUT.json        # search
       python3 -I find_lesson_references.py --merge REVIEWED.json   # append to references.json
"""
import json, os, re, sys, time, urllib.parse, urllib.request
from datetime import date

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from lesson_reference_queries import QUERIES  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
REFS = os.path.join(ROOT, "core", "content", "src", "main", "assets", "curriculum", "references.json")
API = "https://collectionapi.metmuseum.org/public/collection"
UA = "ArtiumContentTools/1.0 (+https://github.com/pashkite/art)"
NUDE = re.compile(r"\b(nude|naked|bather|bathers|venus|adam and eve|academy figure|académie)\b", re.I)
KINDS = {"Drawings", "Prints", "Photographs", "Paintings", "Books", "Albums", "Woodblock prints", "Sculpture"}


def get(url):
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=40) as r:
                return json.loads(r.read())
        except Exception:
            time.sleep(2 * (attempt + 1))
    return None


def search(q):
    d = get(f"{API}/v1.1/search?" + urllib.parse.urlencode({"hasImages": "true", "isPublicDomain": "true", "q": q, "limit": 25}))
    return (d or {}).get("objectIDs") or []


def main():
    if sys.argv[1] == "--merge":
        reviewed = json.load(open(sys.argv[2], encoding="utf-8"))
        refs = json.load(open(REFS, encoding="utf-8"))
        have = {r["id"] for r in refs}
        add = [r for r in reviewed if r["id"] not in have]
        json.dump(refs + add, open(REFS, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        print("merged", len(add))
        return
    out_path = sys.argv[1]
    used = {r["sourceUrl"] for r in json.load(open(REFS, encoding="utf-8"))}
    out, missing = [], []
    for lesson, (q, why) in QUERIES.items():
        found = None
        for oid in search(q):
            o = get(f"{API}/v1/objects/{oid}")
            time.sleep(0.15)
            if not o or not o.get("isPublicDomain") or not o.get("primaryImageSmall"):
                continue
            url = o.get("objectURL") or f"https://www.metmuseum.org/art/collection/search/{oid}"
            if url in used:
                continue
            if o.get("classification") and o["classification"] not in KINDS and o.get("objectName") not in KINDS:
                continue
            found = o
            used.add(url)
            break
        if not found:
            missing.append(lesson)
            print("MISS", lesson, q, flush=True)
            continue
        o = found
        out.append({
            "id": f"REF-{lesson}-1", "lessonIds": [lesson], "whyKo": why, "verifiedDate": date.today().isoformat(),
            "provider": "The Metropolitan Museum of Art (Open Access)", "title": o.get("title", ""),
            "author": o.get("artistDisplayName", ""), "date": o.get("objectDate", ""), "medium": o.get("medium", ""),
            "license": "CC0 1.0 (Public Domain)", "licenseUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
            "sourceUrl": o.get("objectURL") or f"https://www.metmuseum.org/art/collection/search/{o['objectID']}",
            "imageUrl": o["primaryImageSmall"],
            "adultNudity": bool(NUDE.search(o.get("title", "") + " " + (o.get("tags") and " ".join(t.get("term", "") for t in o["tags"]) or ""))),
        })
        print("OK  ", lesson, "|", o.get("title", "")[:60], "|", o.get("artistDisplayName", "")[:30], flush=True)
        json.dump(out, open(out_path, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("found", len(out), "missing", missing)


if __name__ == "__main__":
    main()
