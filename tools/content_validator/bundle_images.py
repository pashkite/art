#!/usr/bin/env python3
"""Downloads verified reference images, shrinks them and bundles them into the app with provenance.

Sources (both already licence-checked against the original institutions):
  * core/content/src/main/assets/curriculum/references.json  (lesson references, Met / Commons)
  * tools/content_validator/external_candidates_grok_20261202.json  (verified images only)
  * tools/content_validator/external_candidates_owner_sheet_20261203.json  (owner's study sheet; open licences only,
    each licence re-read from the Commons / Wellcome API on 2026-12-03; ids SUB-### / ANA-###)
  * tools/content_validator/external_candidates_dots_20261206.json  (accepted images only, ids DOT-###; licence
    re-read from each holder's API or page on 2026-12-06 by import_dots_20261206.py's re-check)

Output (offline, no network needed in the app):
  * core/content/src/main/assets/references/img/<id>.jpg  — long side <= 1024 px, JPEG q82
  * core/content/src/main/assets/references/images.json   — per image: id, file, sha256, size, title,
    author, provider, sourceUrl, license, licenseUrl, attribution, modification note, adultNudity, uses.

Every file is written from a fresh temporary download and hashed after re-encoding; the validator
re-hashes the bundled files. Run with `python3 -I` (downloads are untrusted input).
Usage: python3 -I bundle_images.py [--only ID,ID] [--limit N]
"""

import hashlib
import io
import json
import os
import re
import sys
import tempfile
import time
import urllib.parse
import urllib.request
from datetime import date

from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ASSETS = os.path.join(ROOT, "core", "content", "src", "main", "assets")
REFS = os.path.join(ASSETS, "curriculum", "references.json")
GROK = os.path.join(os.path.dirname(__file__), "external_candidates_grok_20261202.json")
OWNER_SHEET = os.path.join(os.path.dirname(__file__), "external_candidates_owner_sheet_20261203.json")
DOTS = os.path.join(os.path.dirname(__file__), "external_candidates_dots_20261206.json")
OUT_DIR = os.path.join(ASSETS, "references", "img")
MANIFEST = os.path.join(ASSETS, "references", "images.json")
UA = "ArtiumContentTools/1.0 (+https://github.com/pashkite/art)"
LONG_SIDE = 960
QUALITY = 78

LICENSE_URLS = {
    "cc0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "pdm": "https://creativecommons.org/publicdomain/mark/1.0/",
    "cc-by": "https://creativecommons.org/licenses/by/4.0/",
    "cc by-sa 4.0": "https://creativecommons.org/licenses/by-sa/4.0/",
}

# Whole-figure images that work as timed croquis poses (hands, faces, single joints do not).
CROQUIS_WORDS = re.compile(r"\b(nude|figure|standing|seated|reclining|gesture|écorché|ecorche|muscleman|skeleton|man|woman|dancer|statue|mannequin|wrestling|pose|bather)\b", re.I)
NOT_CROQUIS_WORDS = re.compile(r"\b(hand|hands|knee|forearm|face|faces|head|torso of|proportions of)\b", re.I)


def get(url, limit=40_000_000):
    last = ""
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read(limit)
        except urllib.error.HTTPError as e:
            last = f"HTTP {e.code}"
            if e.code in (429, 503):
                time.sleep(min(60, 10 * (attempt + 1)))
                continue
            break
        except Exception as e:  # network hiccup
            last = str(e)
            time.sleep(3)
    raise RuntimeError(last)


def commons_render_url(file_page_url):
    """Commons originals can be huge or SVG; ask the API for a 1024 px rendering on upload.wikimedia.org."""
    title = urllib.parse.unquote(file_page_url.split("/wiki/")[-1])
    api = "https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(
        {"action": "query", "format": "json", "titles": title, "prop": "imageinfo", "iiprop": "url", "iiurlwidth": LONG_SIDE})
    data = json.loads(get(api))
    time.sleep(2)
    page = next(iter(data["query"]["pages"].values()))
    info = (page.get("imageinfo") or [{}])[0]
    url = info.get("thumburl") or info.get("url") or ""
    # The API may hand out thumb.wikimedia.org; the same rendering is served from upload.wikimedia.org.
    return re.sub(r"^https://thumb\.wikimedia\.org/", "https://upload.wikimedia.org/", url.split("?")[0])


def render_url(item):
    src, img = item["sourceUrl"], item.get("imageUrl") or ""
    if item.get("renderUrl"):  # rendering URL recorded with the licence check (Commons API rate-limits bursts)
        return item["renderUrl"]
    if "commons.wikimedia.org" in src:
        try:
            return commons_render_url(src)
        except RuntimeError:
            m = re.match(r"^https://upload\.wikimedia\.org/wikipedia/commons/(\w/\w\w)/([^?]+)", img)
            if m:  # standard 960 px thumbnail step (unscaled originals are rate-limited harder)
                return f"https://upload.wikimedia.org/wikipedia/commons/thumb/{m.group(1)}/{m.group(2)}/{LONG_SIDE}px-{m.group(2)}"
            raise
    if "iiif.wellcomecollection.org" in img:
        base = img[: -len("info.json")] if img.endswith("info.json") else img.split("/full/")[0] + "/"
        return base.rstrip("/") + f"/full/{LONG_SIDE},/0/default.jpg"
    if "images.metmuseum.org" in img and "/web-large/" in img:
        return img.replace("/web-large/", "/original/")  # ~600 px previews are too small for study
    return img


def shrink(raw_bytes, work_dir, crop=None):
    path = os.path.join(work_dir, "download")
    with open(path, "wb") as f:
        f.write(raw_bytes)
    im = Image.open(path)
    im.load()
    if im.mode in ("RGBA", "LA", "P"):
        im = im.convert("RGBA")
        bg = Image.new("RGB", im.size, (255, 255, 255))
        bg.paste(im, mask=im.split()[3])
        im = bg
    else:
        im = im.convert("RGB")
    original = im.size
    if crop:  # [left, top, right, bottom] as fractions — used for very tall sheets
        w, h = im.size
        im = im.crop((int(crop[0] * w), int(crop[1] * h), int(crop[2] * w), int(crop[3] * h)))
    im.thumbnail((LONG_SIDE, LONG_SIDE), Image.LANCZOS)
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=QUALITY, optimize=True, progressive=True)
    return buf.getvalue(), original, im.size


def licence_url(lic, given=""):
    if given:
        return given
    key = (lic or "").lower()
    for k, v in LICENSE_URLS.items():
        if key.startswith(k):
            return v
    if "public domain" in key or key.startswith("pd"):
        return LICENSE_URLS["pdm"]
    return ""


def items():
    out = []
    for r in json.load(open(REFS, encoding="utf-8")):
        out.append({
            "id": r["id"], "title": r["title"], "author": r.get("author", ""), "date": r.get("date", ""),
            "provider": r["provider"], "sourceUrl": r["sourceUrl"], "imageUrl": r.get("imageUrl", ""),
            "license": r["license"], "licenseUrl": r.get("licenseUrl", ""), "adultNudity": bool(r.get("adultNudity")),
            "lessonIds": r["lessonIds"], "attribution": "", "whyKo": r.get("whyKo", ""),
        })
    grok = json.load(open(GROK, encoding="utf-8"))
    n = 0
    for g in grok:
        if not g.get("verified") or not g.get("imageUrl"):
            continue
        n += 1
        provider = ("The Metropolitan Museum of Art (Open Access)" if "metmuseum" in g["sourceUrl"] else
                    "Cleveland Museum of Art (Open Access)" if "clevelandart" in g["sourceUrl"] else
                    "Wellcome Collection" if "wellcome" in g["sourceUrl"] else "Wikimedia Commons")
        lic = {"pdm": "Public Domain Mark 1.0", "cc-by": "CC BY 4.0", "CC0": "CC0 1.0"}.get(g["license"], g["license"])
        out.append({
            "id": f"EXT-{n:03d}", "title": g["title"], "author": g["author"], "date": "", "provider": provider,
            "sourceUrl": g["sourceUrl"], "imageUrl": g["imageUrl"], "license": lic, "licenseUrl": "",
            "adultNudity": bool(g.get("adultNudity")), "lessonIds": [], "attribution": g.get("attribution", ""),
            "whyKo": g.get("topic", ""),
        })
    for o in json.load(open(OWNER_SHEET, encoding="utf-8")):
        out.append({
            "id": o["id"], "title": o["title"], "author": o["author"], "date": "", "provider": o["provider"],
            "sourceUrl": o["sourceUrl"], "imageUrl": o.get("imageUrl", ""), "license": o["license"],
            "licenseUrl": o["licenseUrl"], "adultNudity": bool(o.get("adultNudity")), "lessonIds": o["lessonIds"],
            "attribution": "", "whyKo": o["whyKo"], "crop": o.get("crop"), "renderUrl": o.get("renderUrl", ""),
        })
    if os.path.exists(DOTS):
        for d in json.load(open(DOTS, encoding="utf-8"))["images"]:
            if not d["accepted"]:
                continue
            out.append({
                "id": d["id"], "title": d["title"], "author": d["author"], "date": d["date"], "provider": d["provider"],
                "sourceUrl": d["sourceUrl"], "imageUrl": "", "license": d["license"], "licenseUrl": d["licenseUrl"],
                "adultNudity": d["adultNudity"], "lessonIds": [], "trackIds": d["trackIds"], "attribution": "",
                "whyKo": d["whyKo"], "renderUrl": d["renderUrl"], "dotsUse": d["use"],
            })
    return out


# Verified but not useful as a picture (visual review 2026-12-02): text-only plate pages.
EXCLUDED_IDS = {"EXT-025", "EXT-026"}
# Dots' images checked by eye on contact sheets (2026-12-06): people too small to study at 960 px
# (stadium and street long shots) and sprite strips too small to read.
EXCLUDED_IDS |= {f"DOT-{n:03d}" for n in (51, 52, 53, 54, 55, 56, 57, 58, 112, 113, 129, 130, 131, 132, 166, 167, 179, 205)}
# Whole figure too small for a timed croquis pose, still fine to look at and copy.
DOT_NOT_CROQUIS = {"DOT-024", "DOT-032", "DOT-114", "DOT-138", "DOT-143"}


def uses_for(it):
    if it.get("dotsUse"):  # Dots' use column, checked by eye on contact sheets (2026-12-06)
        croquis = it["dotsUse"] == "크로키" and it["id"] not in DOT_NOT_CROQUIS
        return ["library", "copy"] + (["croquis"] if croquis else [])
    uses = ["library", "copy"]
    if it["lessonIds"]:
        uses.append("lesson")
    text = f"{it['title']} {it['whyKo']}".replace("_", " ")
    track = it["lessonIds"][0][:3] if it["lessonIds"] else ""
    if (track == "H01" or not it["lessonIds"]) and CROQUIS_WORDS.search(text) and not NOT_CROQUIS_WORDS.search(it["title"].replace("_", " ")):
        uses.append("croquis")
    return uses


def main():
    only = set()
    limit = None
    if "--only" in sys.argv:
        only = set(sys.argv[sys.argv.index("--only") + 1].split(","))
    if "--limit" in sys.argv:
        limit = int(sys.argv[sys.argv.index("--limit") + 1])
    os.makedirs(OUT_DIR, exist_ok=True)
    existing = {e["id"]: e for e in json.load(open(MANIFEST, encoding="utf-8"))} if os.path.exists(MANIFEST) else {}
    manifest = dict(existing)
    if "--reclassify" in sys.argv:
        # Re-apply exclusions and use tags to the existing bundle without downloading again.
        for iid in list(manifest):
            if iid in EXCLUDED_IDS:
                path = os.path.join(ASSETS, manifest.pop(iid)["file"])
                if os.path.exists(path):
                    os.remove(path)
            elif iid.startswith("DOT-"):  # uses came from Dots' use column; only the croquis review applies
                if iid in DOT_NOT_CROQUIS:
                    manifest[iid]["uses"] = [u for u in manifest[iid]["uses"] if u != "croquis"]
            else:
                manifest[iid]["uses"] = uses_for(manifest[iid])
        with open(MANIFEST, "w", encoding="utf-8") as f:
            json.dump(sorted(manifest.values(), key=lambda e: e["id"]), f, ensure_ascii=False, indent=1)
            f.write("\n")
        print("reclassified", len(manifest))
        return
    todo = [it for it in items() if (not only or it["id"] in only) and it["id"] not in EXCLUDED_IDS]
    if limit:
        todo = todo[:limit]
    failures = []
    for it in todo:
        if it["id"] in existing and not only and os.path.exists(os.path.join(ASSETS, existing[it["id"]]["file"])):
            continue
        try:
            url = render_url(it)
            if not url:
                raise RuntimeError("no image url")
            with tempfile.TemporaryDirectory(prefix="artium_img_") as work:
                jpg, orig, size = shrink(get(url), work, it.get("crop"))
            rel = f"references/img/{it['id']}.jpg"
            with open(os.path.join(ASSETS, rel), "wb") as f:
                f.write(jpg)
            lic = it["license"]
            manifest[it["id"]] = {
                "id": it["id"], "file": rel, "sha256": hashlib.sha256(jpg).hexdigest(), "width": size[0], "height": size[1],
                "title": it["title"], "author": it["author"], "date": it["date"], "provider": it["provider"],
                "sourceUrl": it["sourceUrl"], "license": lic, "licenseUrl": licence_url(lic, it["licenseUrl"]),
                "attribution": it["attribution"] or f"{it['title']} / {it['author'] or '작가 미상'} / {it['provider']} / {lic}",
                "modificationNote": ("윗부분만 잘라냄, " if it.get("crop") else "") + f"원본 {orig[0]}×{orig[1]}px를 긴 변 {LONG_SIDE}px 이하로 축소, JPEG(품질 {QUALITY}) 저장, 투명 영역은 흰 배경으로",
                "adultNudity": it["adultNudity"], "lessonIds": it["lessonIds"], "trackIds": it.get("trackIds", []),
                "uses": uses_for(it),
                "whyKo": it["whyKo"], "bundledDate": date.today().isoformat(),
            }
            print("OK ", it["id"], size, len(jpg) // 1024, "KB", flush=True)
            time.sleep(1)
        except Exception as e:
            failures.append((it["id"], str(e)))
            print("ERR", it["id"], e, flush=True)
        with open(MANIFEST, "w", encoding="utf-8") as f:  # progress survives interruption
            json.dump(sorted(manifest.values(), key=lambda e: e["id"]), f, ensure_ascii=False, indent=1)
            f.write("\n")
    print(f"bundled {len(manifest)} images; failures {len(failures)}: {failures}")


if __name__ == "__main__":
    main()
