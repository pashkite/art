"""Collects verified external reference works for lessons from official open-access APIs.

Sources (official APIs only, AGENTS.md "외부 자료는 원본 링크 또는 명시적으로 허용된 공식 API"):
  * The Metropolitan Museum of Art Collection API (v1.1 search + object): only objects flagged
    `isPublicDomain` (Met Open Access, CC0).
  * Wikimedia Commons MediaWiki Action API: only files whose extmetadata licence is public domain,
    CC0, CC BY or CC BY-SA, with the author and licence URL recorded.

Every kept record is checked: its record (licence, author, page URL) must come back from the official
API and its image URL must answer HTTP 200. The public web pages rate-limit automated requests, so page
URLs are the ones those API records give. Records whose tags,
categories or titles mention nudity are skipped (PRODUCT_SPEC §65: clothed references by default).
Nothing is bundled into the app: the lesson shows title/author/licence and opens the original page.

Usage (needs network access to the two APIs):
    python3 fetch_references.py            # writes core/content/src/main/assets/curriculum/references.json
"""

import datetime
import html
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "core/content/src/main/assets/curriculum/references.json"
UA = "ArtiumContentTools/1.0 (+https://github.com/pashkite/art)"
MET_SEARCH = "https://collectionapi.metmuseum.org/public/collection/v1.1/search"
MET_OBJECT = "https://collectionapi.metmuseum.org/public/collection/v1/objects/"
COMMONS_API = "https://commons.wikimedia.org/w/api.php"
NUDE = re.compile(r"\b(nude|nudes|nudity|naked|erotic|bather|bathers|venus|bathsheba|susanna|leda|danae|odalisque)\b", re.I)
ALLOWED_COMMONS = re.compile(r"^(public domain|pd\b|pd-|cc0|cc by(-sa)? \d|cc-by(-sa)?-\d)", re.I)

# lesson -> [(source, query, why_ko)]. Queries pick works that show the lesson's concept.
QUERIES = {
    "F01-01": [("met", "pen and ink line drawing landscape", "펜 한 획으로 점과 점을 잇는 선 연습의 예")],
    "F01-02": [("met", "architectural elevation drawing", "수평·수직선으로 짜인 건축 입면도")],
    "F01-03": [("met", "Van Gogh reed pen drawing", "방향을 바꾸는 짧은 사선 획(반 고흐의 갈대 펜)")],
    "F01-04": [("met", "engraving landscape horizon", "길고 고른 판화 선")],
    "F01-05": [("met", "Rembrandt etching landscape", "짧은 선을 이어 형태를 만드는 에칭")],
    "F01-06": [("met", "ornament design drawing scroll", "부드러운 C곡선 장식 도안")],
    "F01-07": [("met", "calligraphy ornament flourish", "S곡선 장식 필치")],
    "F01-08": [("commons", "compass construction circle geometry diagram", "원 작도 도해")],
    "F01-09": [("commons", "ellipse axes diagram major minor", "타원의 장축·단축 도해")],
    "F01-10": [("met", "geometric design drawing", "사각형·삼각형으로 구성된 디자인 드로잉")],
    "F01-11": [("met", "silhouette portrait cut paper", "하나의 외곽선으로 읽히는 실루엣")],
    "F01-12": [("met", "brush and ink drawing calligraphic line", "굵기가 변하는 붓 선")],
    "F01-13": [("met", "Hokusai sketch brush", "필압 강약이 드러나는 붓 스케치")],
    "F01-14": [("met", "Dürer engraving hatching", "평행 해칭으로 만든 명암(뒤러 판화)")],
    "F01-15": [("met", "pattern design drawing", "기초 도형을 조합한 문양 도안")],
    "F02-01": [("met", "landscape sketch study", "큰 형태부터 잡은 풍경 스케치")],
    "F02-02": [("met", "silhouette", "형태를 실루엣으로 관찰한 예")],
    "F02-03": [("met", "chair drawing", "의자 다리 사이의 음의 공간")],
    "F02-04": [("met", "still life drawing study", "기준점을 잡아 그린 정물 드로잉")],
    "F02-05": [("met", "architectural drawing measured", "상대 길이를 재서 그린 실측 드로잉")],
    "F02-06": [("met", "roof architecture drawing", "기울기 각도를 비교할 수 있는 지붕선")],
    "F02-07": [("met", "vase drawing symmetry", "중심축 대칭의 병·꽃병 드로잉")],
    "F02-08": [("met", "still life overlapping objects", "물체의 겹침과 가려짐")],
    "F02-09": [("met", "squared drawing transfer grid", "격자로 옮겨 그린 드로잉")],
    "F02-10": [("met", "contour drawing", "외곽선 관찰 드로잉")],
    "F02-11": [("met", "Cézanne watercolor", "단순한 덩어리로 본 형태(세잔)")],
    "F02-12": [("met", "sketchbook studies of objects", "복잡한 사물을 단순화한 습작")],
    "F02-13": [("met", "portrait drawing study head", "좌우 반전으로 점검해 볼 초상 습작")],
    "F02-14": [("met", "Daumier drawing", "기억으로 그린 인물 스케치(도미에)")],
    "F02-15": [("met", "still life drawing", "관찰 드로잉 종합 예시")],
    "F03-01": [("commons", "cube perspective drawing wireframe", "정육면체 입체 도해")],
    "F03-02": [("met", "architectural section drawing", "직육면체 건물의 단면도")],
    "F03-03": [("met", "armillary sphere", "구와 그 단면 원이 보이는 혼천의")],
    "F03-04": [("met", "column capital drawing", "원기둥 기둥 드로잉")],
    "F03-05": [("met", "pyramid cone drawing geometry", "원뿔·각뿔 입체")],
    "F03-06": [("met", "Piranesi architecture etching", "각기둥이 쌓인 건축 구조(피라네시)")],
    "F03-07": [("met", "studies of a head from different angles", "같은 대상을 여러 각도로 돌려 본 습작")],
    "F03-08": [("met", "furniture design drawing", "입체를 결합한 가구 디자인")],
    "F03-09": [("met", "Piranesi Carceri", "공간 속 겹침이 깊은 장면(피라네시)")],
    "F03-10": [("commons", "transparent cube hidden lines drawing", "숨은 선까지 그린 투명 상자 도해")],
    "F03-11": [("met", "architectural drawing arch doorway", "절단·구멍(아치)이 있는 건축 입체")],
    "F03-12": [("met", "drapery study", "유기적 입체(주름) 습작")],
    "F03-13": [("commons", "topographic map contour lines", "등고선으로 표현한 지형")],
    "F03-14": [("met", "mechanical drawing", "사물을 입체로 분해한 기계 도면")],
    "F03-15": [("met", "architectural fantasy drawing", "입체를 조합한 건축 상상도")],
    "F04-01": [("met", "seascape horizon", "눈높이에 놓인 수평선")],
    "F04-02": [("met", "one point perspective interior", "1점 투시 실내")],
    "F04-03": [("met", "perspective room interior drawing", "1점 투시 방")],
    "F04-04": [("met", "street perspective drawing", "2점 투시 건물")],
    "F04-05": [("met", "architectural perspective view", "2점 투시 건축 투시도")],
    "F04-06": [("met", "tower view from below", "올려다본 3점 투시")],
    "F04-07": [("met", "perspective treatise", "원근법 교본 도판")],
    "F04-08": [("met", "colonnade perspective", "반복 간격이 줄어드는 열주")],
    "F04-09": [("met", "round tower architecture drawing", "원근 속 원기둥 탑")],
    "F04-10": [("met", "staircase drawing architecture", "기울어진 평면과 계단")],
    "F04-11": [("met", "staircase interior perspective", "계단의 투시")],
    "F04-12": [("met", "bridge ramp drawing", "경사로·다리의 기울기")],
    "F04-13": [("met", "reflection in water landscape", "수면 반사")],
    "F04-14": [("met", "Mantegna foreshortening", "강한 단축 표현")],
    "F04-15": [("met", "Canaletto view", "원근이 정확한 도시 풍경(카날레토)")],
    "F05-01": [("met", "grisaille", "회색조 명도 단계(그리자유)")],
    "F05-02": [("met", "chiaroscuro woodcut", "빛 방향이 분명한 명암 판화(키아로스쿠로)")],
    "F05-03": [("met", "sphere study light shadow drawing", "구의 명암 습작")],
    "F05-04": [("met", "still life box", "상자 면의 명도 단계")],
    "F05-05": [("met", "column drawing wash shading", "원기둥 명암(담채)")],
    "F05-06": [("commons", "shaded cone illustration", "원뿔 명암 도해")],
    "F05-07": [("met", "long shadows landscape evening", "긴 투영 그림자")],
    "F05-08": [("met", "still life fruit table shadow", "물체 밑의 접촉 그림자")],
    "F05-09": [("met", "Chardin still life", "반사광이 보이는 정물(샤르댕)")],
    "F05-10": [("met", "Rembrandt drawing wash", "명암 경계가 분명한 담채 드로잉(렘브란트)")],
    "F05-11": [("met", "candlelight painting", "경질광(촛불)의 날카로운 그림자")],
    "F05-12": [("met", "lamplight interior", "여러 광원이 있는 실내")],
    "F05-13": [("met", "silver vessel still life", "재질별 하이라이트(금속 그릇)")],
    "F05-14": [("met", "Seurat conté crayon", "명암 덩어리로 단순화한 드로잉(쇠라)")],
    "F05-15": [("met", "still life charcoal drawing", "단색 정물")],
    "F06-01": [("commons", "color wheel", "색상환")],
    "F06-02": [("commons", "Munsell color system", "색상·명도·채도의 먼셀 색 체계")],
    "F06-03": [("met", "Monet sunset", "따뜻한 빛과 차가운 그늘(모네)")],
    "F06-04": [("met", "Monet water lilies", "유사색 배색(모네)")],
    "F06-05": [("met", "Van Gogh painting", "보색 대비(반 고흐)")],
    "F06-06": [("met", "Matisse", "생기 있는 삼각색 배색")],
    "F06-07": [("met", "Whistler nocturne", "제한된 팔레트(휘슬러의 녹턴)")],
    "F06-08": [("met", "Monet Rouen Cathedral", "같은 대상의 시간대별 광원색(모네)")],
    "F06-09": [("met", "Sargent portrait oil", "피부색 변화(사전트 초상)")],
    "F06-10": [("met", "oil sketch underpainting", "채색 레이어가 보이는 유화 스케치")],
    "F06-11": [("met", "sunset sky painting", "하늘의 그라데이션")],
    "F06-12": [("met", "Sorolla", "환경광이 비치는 야외 인물(소로야)")],
    "F06-13": [("met", "Hudson River School landscape", "대기 원근(허드슨강 화파)")],
    "F06-14": [("met", "Vermeer", "초점에 모인 색·명도 대비(페르메이르)")],
    "F06-15": [("met", "watercolor still life flowers", "컬러 정물 종합")],
    "F07-01": [("met", "Caravaggio", "명암 대비로 만든 초점")],
    "F07-02": [("met", "Hiroshige print landscape", "삼분할 배치의 풍경 판화(히로시게)")],
    "F07-03": [("met", "symmetrical altarpiece", "대칭 구도의 제단화")],
    "F07-04": [("met", "Friedrich landscape figure", "거대한 풍경과 작은 인물")],
    "F07-05": [("met", "Hokusai waves", "반복되는 형태의 리듬(호쿠사이)")],
    "F07-06": [("met", "road landscape painting", "시선을 이끄는 길")],
    "F07-07": [("met", "Japanese ink painting landscape", "여백을 살린 수묵화")],
    "F07-08": [("met", "landscape with foreground trees", "전경·중경·후경이 나뉜 풍경")],
    "F07-09": [("met", "woodcut black and white", "흑백 덩어리 구도의 목판화")],
    "F07-10": [("met", "Hiroshige color woodblock", "주조색과 강조색이 분명한 판화")],
    "F07-11": [("met", "compositional sketch studies", "구도 썸네일 습작")],
    "F07-12": [("met", "view from above city", "높은 시점(하이앵글)의 도시")],
    "F07-13": [("met", "view through window painting", "창틀로 프레이밍한 장면")],
    "F07-14": [("met", "Bruegel", "복잡한 장면의 무리 정리(브뤼헐)")],
    "F07-15": [("met", "Degas", "대담한 구도 변형(드가)")],
    "H01-01": [("met", "dancer drawing Degas", "동세선이 살아 있는 무용수 드로잉")],
    "H01-02": [("met", "Cambiaso figure drawing", "덩어리로 단순화한 인물(캄비아소)")],
    "H01-03": [("met", "Greek statue contrapposto", "골반이 기운 콘트라포스토 조각")],
    "H01-04": [("met", "figure bending drawing", "숙인 자세의 척추 흐름")],
    "H01-05": [("met", "standing figure drapery study", "어깨와 골반이 반대로 기운 착의 입상")],
    "H01-06": [("commons", "human body proportions diagram heads", "등신 비례 도해")],
    "H01-07": [("met", "standing man drawing", "지지발에 체중을 실은 입상")],
    "H01-08": [("met", "standing figure study clothed", "서 있는 인물 습작")],
    "H01-09": [("met", "seated woman drawing", "앉은 인물 드로잉")],
    "H01-10": [("commons", "Muybridge walking", "걷는 동작의 연속 사진(머이브리지)")],
    "H01-11": [("commons", "Muybridge running", "달리는 동작의 연속 사진(머이브리지)")],
    "H01-12": [("met", "figure twisting study", "몸통을 비튼 인물")],
    "H01-13": [("met", "foreshortened figure", "단축된 인물")],
    "H01-14": [("met", "two figures wrestling", "힘을 주고받는 두 인물")],
    "H01-15": [("met", "figure sketches pages", "인물 크로키 모음")],
}


def get(url, timeout=25, tries=5, read_all=True):
    """GET with polite pacing: on 429/503 waits for Retry-After (or 2, 4, 8... s) before retrying."""
    delay = 2.0
    for attempt in range(tries):
        req = urllib.request.Request(url, headers={"User-Agent": UA})
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.status, (r.read() if read_all else r.read(256))
        except urllib.error.HTTPError as e:
            if e.code in (429, 503) and attempt < tries - 1:
                retry = e.headers.get("Retry-After")
                time.sleep(min(60.0, float(retry)) if retry and retry.isdigit() else delay)
                delay *= 2
                continue
            raise
    raise RuntimeError("unreachable")


def ok(url):
    """True when the URL answers 200 (a failure of any kind means 'not verified')."""
    try:
        return get(url, read_all=False)[0] == 200
    except Exception:  # noqa: BLE001
        return False


def strip_html(s):
    return html.unescape(re.sub(r"<[^>]+>", "", s or "")).strip()


def met_candidates(query, used, want=1):
    q = urllib.parse.urlencode({"q": query, "isPublicDomain": "true", "hasImages": "true", "limit": 25})
    _, body = get(f"{MET_SEARCH}?{q}")
    out = []
    for oid in json.loads(body).get("objectIDs") or []:
        if len(out) >= want:
            break
        key = f"met:{oid}"
        if key in used:
            continue
        try:
            _, ob = get(f"{MET_OBJECT}{oid}")
        except Exception:  # noqa: BLE001
            continue
        o = json.loads(ob)
        text = " ".join([o.get("title", ""), o.get("objectName", "")] + [t.get("term", "") for t in (o.get("tags") or [])])
        if not o.get("isPublicDomain") or not o.get("primaryImageSmall") or NUDE.search(text):
            continue
        rec = {
            "provider": "The Metropolitan Museum of Art (Open Access)",
            "title": o.get("title") or "Untitled",
            "author": o.get("artistDisplayName") or "Unknown",
            "date": o.get("objectDate") or "",
            "medium": o.get("medium") or "",
            "license": "CC0 1.0 (Public Domain)",
            "licenseUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
            "sourceUrl": o.get("objectURL"),
            "imageUrl": o.get("primaryImageSmall"),
            "key": key,
        }
        # The object record came from the official API (HTTP 200) with isPublicDomain; the image must load.
        # The public web page rate-limits automated checks, so its URL is taken from that record.
        if rec["sourceUrl"] and rec["sourceUrl"].startswith("https://") and ok(rec["imageUrl"]):
            out.append(rec)
        time.sleep(0.3)
    return out


_last_commons = [0.0]


def _commons(params):
    """Commons API call, at least 3 s after the previous one (anonymous heavy queries are throttled)."""
    wait = 3.0 - (time.time() - _last_commons[0])
    if wait > 0:
        time.sleep(wait)
    _last_commons[0] = time.time()
    _, body = get(f"{COMMONS_API}?{urllib.parse.urlencode(params)}")
    return json.loads(body)


def commons_candidates(query, used, want=1):
    # Light two-step query: titles from full-text search, then one imageinfo/extmetadata request.
    found = _commons({"action": "query", "format": "json", "list": "search", "srnamespace": 6, "srlimit": 8, "srsearch": query})
    titles = [h["title"] for h in found.get("query", {}).get("search", []) if f"commons:{h['title']}" not in used]
    if not titles:
        return []
    info = _commons({"action": "query", "format": "json", "titles": "|".join(titles), "prop": "imageinfo", "iiprop": "url|extmetadata|mime"})
    pages = {p["title"]: p for p in info.get("query", {}).get("pages", {}).values()}
    out = []
    for title in titles:
        p = pages.get(title)
        if len(out) >= want or not p or not p.get("imageinfo"):
            continue
        ii = p["imageinfo"][0]
        m = ii.get("extmetadata", {})
        lic = strip_html(m.get("LicenseShortName", {}).get("value", ""))
        cats = strip_html(m.get("Categories", {}).get("value", ""))
        if not ALLOWED_COMMONS.search(lic) or NUDE.search(title + " " + cats) or not ii.get("mime", "").startswith("image/"):
            continue
        author = strip_html(m.get("Artist", {}).get("value", "")) or "Unknown"
        rec = {
            "provider": "Wikimedia Commons",
            "title": strip_html(m.get("ObjectName", {}).get("value", "")) or title.removeprefix("File:"),
            "author": author[:160],
            "date": strip_html(m.get("DateTimeOriginal", {}).get("value", ""))[:40],
            "medium": "",
            "license": lic,
            "licenseUrl": m.get("LicenseUrl", {}).get("value", "") or ("https://creativecommons.org/publicdomain/mark/1.0/" if "public domain" in lic.lower() or lic.upper().startswith("PD") else ""),
            "sourceUrl": ii["descriptionurl"],
            "imageUrl": ii["url"].split("?")[0],  # original on upload.wikimedia.org, tracking query removed
            "key": f"commons:{title}",
        }
        # The file record (licence, author, page URL) came from the official API; the image must load.
        if rec["sourceUrl"].startswith("https://") and ok(rec["imageUrl"]):
            out.append(rec)
    return out


LIB_KT = ROOT / "feature/library/src/main/java/com/pashkite/artium/feature/library/VerifiedReferenceData.kt"


def _kt(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$").replace("\n", " ") + '"'


def write_library_kotlin(refs):
    """Generates the library's curated catalogue from the verified references (no hand-made links)."""
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from generate_curriculum import TRACK_META
    rows = []
    for r in refs:
        track = r["lessonIds"][0].split("-")[0]
        rows.append("        VerifiedReference(" + ", ".join([
            _kt(r["id"]), _kt(r["lessonIds"][0]), _kt(TRACK_META[track][0]), _kt(r["title"]), _kt(r["author"]), _kt(r["date"]),
            _kt(r["provider"]), _kt(r["license"]), _kt(r["licenseUrl"]), _kt(r["sourceUrl"]), _kt(r["imageUrl"]),
            _kt(r["whyKo"]), _kt(r["verifiedDate"])]) + "),")
    LIB_KT.write_text(
        "// GENERATED by tools/content_validator/fetch_references.py from core/content/.../references.json. Do not edit.\n"
        "package com.pashkite.artium.feature.library\n\n"
        "/** One external work verified through an official open-access API (licence and URL checked on [verifiedDate]). */\n"
        "data class VerifiedReference(\n"
        "    val id: String,\n    val lessonId: String,\n    val trackName: String,\n    val title: String,\n    val author: String,\n"
        "    val date: String,\n    val provider: String,\n    val license: String,\n    val licenseUrl: String,\n    val sourceUrl: String,\n"
        "    val imageUrl: String,\n    val whyKo: String,\n    val verifiedDate: String,\n)\n\n"
        "object VerifiedReferenceData {\n    val ALL: List<VerifiedReference> = listOf(\n" + "\n".join(rows) + "\n    )\n}\n",
        encoding="utf-8")


def main():
    today = datetime.date.today().isoformat()
    used, refs, missing = set(), [], []
    for lid, queries in QUERIES.items():
        got = []
        for source, query, why in queries:
            try:
                cands = (met_candidates if source == "met" else commons_candidates)(query, used)
            except Exception as e:  # noqa: BLE001
                print(f"{lid}: {source} '{query}' failed: {e}", file=sys.stderr)
                cands = []
            for c in cands:
                used.add(c["key"])
                c.pop("key")
                got.append({"id": f"REF-{lid}-{len(got) + 1}", "lessonIds": [lid], "whyKo": why, "verifiedDate": today, **c})
        if not got:
            missing.append(lid)
        refs += got
        print(f"{lid}: {len(got)}", file=sys.stderr, flush=True)
        OUT.write_text(json.dumps(refs, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")  # progress survives interruption
    OUT.write_text(json.dumps(refs, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    write_library_kotlin(refs)
    print(f"wrote {len(refs)} references; lessons without a verified reference: {missing}")


if __name__ == "__main__":
    if "--library-only" in sys.argv:  # regenerate the Kotlin catalogue from an existing references.json
        write_library_kotlin(json.loads(OUT.read_text(encoding="utf-8")))
    else:
        main()
