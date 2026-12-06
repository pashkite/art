#!/usr/bin/env python3
"""Bundles the owner's own study material (ADR-0005, private repository only).

Input: a folder of image files the owner chose, plus list.json in that folder:
  [{"file": "a.png", "title": "...", "author": "...", "sourceUrl": "...", "lessonIds": ["H03-06"],
    "uses": ["lesson", "copy"], "whyKo": "...", "note": "how it was obtained"}]
Each image is shrunk like the open-licence images (<= 960 px, JPEG), hashed, and recorded in
references/images.json with personalUseOnly=true and id PER-###.
Usage: python3 -I bundle_personal.py FOLDER
"""
import hashlib, io, json, os, sys
from datetime import date
from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ASSETS = os.path.join(ROOT, "core", "content", "src", "main", "assets")
MANIFEST = os.path.join(ASSETS, "references", "images.json")
LONG, Q = 960, 82


def main():
    folder = sys.argv[1]
    items = json.load(open(os.path.join(folder, "list.json"), encoding="utf-8"))
    manifest = json.load(open(MANIFEST, encoding="utf-8"))
    by_src = {(m.get("sourceUrl"), m.get("title")): m for m in manifest if m.get("personalUseOnly")}
    n = max([int(m["id"][4:]) for m in manifest if m["id"].startswith("PER-")] + [0])
    for it in items:
        for key in ("file", "title", "author", "sourceUrl"):
            if not str(it.get(key, "")).strip():
                sys.exit(f"{it.get('file')}: {key} is required (the source must be recorded)")
        old = by_src.get((it["sourceUrl"], it["title"]))
        iid = old["id"] if old else f"PER-{(n := n + 1):03d}"
        im = Image.open(os.path.join(folder, it["file"]))
        im.load()
        if im.mode in ("RGBA", "LA", "P"):
            im = im.convert("RGBA"); bg = Image.new("RGB", im.size, "white"); bg.paste(im, mask=im.split()[3]); im = bg
        else:
            im = im.convert("RGB")
        orig = im.size
        im.thumbnail((LONG, LONG), Image.LANCZOS)
        buf = io.BytesIO(); im.save(buf, "JPEG", quality=Q, optimize=True, progressive=True); jpg = buf.getvalue()
        rel = f"references/img/{iid}.jpg"
        open(os.path.join(ASSETS, rel), "wb").write(jpg)
        rec = {
            "id": iid, "file": rel, "sha256": hashlib.sha256(jpg).hexdigest(), "width": im.size[0], "height": im.size[1],
            "title": it["title"], "author": it["author"], "date": it.get("date", ""), "provider": it.get("provider", "소유자 제공 자료"),
            "sourceUrl": it["sourceUrl"], "license": "개인 학습용(허락 없음, 배포 금지)", "licenseUrl": "",
            "attribution": f"{it['title']} / {it['author']} / {it['sourceUrl']}",
            "modificationNote": f"원본 {orig[0]}×{orig[1]}px를 긴 변 {LONG}px 이하로 축소, JPEG 저장" + (f" · {it['note']}" if it.get("note") else ""),
            "adultNudity": bool(it.get("adultNudity")), "lessonIds": it.get("lessonIds", []),
            "uses": it.get("uses", ["library", "copy"]), "whyKo": it.get("whyKo", ""), "bundledDate": date.today().isoformat(),
            "personalUseOnly": True,
        }
        manifest = [m for m in manifest if m["id"] != iid] + [rec]
        print("OK", iid, it["file"])
    json.dump(sorted(manifest, key=lambda e: e["id"]), open(MANIFEST, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    open(MANIFEST, "a", encoding="utf-8").write("\n")


if __name__ == "__main__":
    main()
