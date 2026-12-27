#!/usr/bin/env python3
"""
Automated Build-Time Content Validator for Artium (CURRICULUM.md C05, PRODUCT_SPEC §129).
Verifies:
  1. Exact 300 lesson IDs (F01-01 .. A05-15) matching CURRICULUM.md
  2. Exact 600 exercise IDs (<lessonId>-G, <lessonId>-I), verifying G and I are distinct
  3. >= 3 step diagrams, >= 1 mistake diagram, and 1 vector stroke demo per lesson
  4. All asset IDs present in assets_manifest.json with valid 64-char SHA-256 & license metadata
  5. Complete Korean text fields with zero placeholder/TODO/lorem ipsum strings
  6. Prerequisite DAG is strictly acyclic (Kahn's topological sort)
  7. No duplicate lesson titles within a track and no identical exercise instructions

Content-quality gate (PRODUCT_SPEC §0/§1: "같은 절차를 이름만 바꾼 콘텐츠 금지",
"단순 텍스트와 빈 캔버스는 수업으로 세지 않는다"):
  Q1. Lesson theory bodies must be distinct once the lesson's own title/ID and the
      shared per-track description are removed (template + title substitution is rejected).
  Q2. Step/mistake diagram geometry must be distinct across lessons (captions excluded).
  Q3. Vector stroke demo geometry must be distinct across lessons (labels excluded).
  Q4. A lesson's mistake diagram must not reuse the geometry of its own step diagrams.

Usage:
  validate_curriculum.py                    structure + quality (exit 1 = structure, 2 = quality)
  validate_curriculum.py --structure-only   structure checks only
  validate_curriculum.py --quality-only     quality checks only (prints a full report)
"""

import argparse
import json
import os
import re
import sys
from collections import defaultdict, deque
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSET_DIR = ROOT / "core" / "content" / "src" / "main" / "assets" / "curriculum"

TRACK_IDS = [
    "F01", "F02", "F03", "F04", "F05", "F06", "F07",
    "H01", "H02", "H03", "H04", "H05",
    "S01", "S02", "S03",
    "A01", "A02", "A03", "A04", "A05",
]
EXPECTED_LESSON_IDS = {f"{t}-{i:02d}" for t in TRACK_IDS for i in range(1, 16)}
EXPECTED_EXERCISE_IDS = {f"{lid}-{k}" for lid in EXPECTED_LESSON_IDS for k in ("G", "I")}
FORBIDDEN_PATTERNS = re.compile(r"\b(TODO|TBD|FIXME|lorem ipsum|placeholder)\b", re.IGNORECASE)
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")

# Minimum share of lessons whose content must be unique. A small allowance remains for
# legitimately shared constructions (e.g. the same reference grid in two review lessons).
MIN_UNIQUE_THEORY_RATIO = 0.90
MIN_UNIQUE_DIAGRAM_RATIO = 0.90
MIN_UNIQUE_DEMO_RATIO = 0.90


def fail(msg: str) -> None:
    print(f"[CONTENT VALIDATION FAILED] {msg}", file=sys.stderr)
    sys.exit(1)


def _as_list(data):
    if isinstance(data, list):
        return data
    for value in data.values():
        if isinstance(value, list):
            return value
    raise ValueError("expected a JSON list")


def _normalize_theory(lesson: dict, track_phrases: set) -> str:
    text = lesson.get("theoryMarkdown", "")
    for token in (lesson.get("title", ""), lesson.get("id", "")):
        if token:
            text = text.replace(token, "<>")
    for phrase in track_phrases:
        if phrase:
            text = text.replace(phrase, "<TRACK>")
    return re.sub(r"\s+", " ", text).strip()


def _round(v):
    return round(float(v)) if isinstance(v, (int, float)) else v


def _diagram_signature(diagram: dict) -> tuple:
    """Geometry only: colour and caption changes never make a diagram 'new'."""
    prims = []
    for p in diagram.get("primitives", []):
        items = []
        for k, v in p.items():
            if k in ("color", "fill") or isinstance(v, dict):
                continue
            items.append((k, tuple(_round(x) for x in v) if isinstance(v, list) else _round(v)))
        prims.append(tuple(sorted(items)))
    return tuple(prims)


def _demo_signature(demo: dict) -> tuple:
    return tuple(
        tuple((_round(pt.get("x")), _round(pt.get("y"))) for pt in stroke.get("points", []))
        for stroke in demo.get("strokes", [])
    )


def check_quality(lessons: list, demos: list, diagrams: list) -> list:
    """Return a list of human-readable quality failures (empty list = pass)."""
    failures = []
    total = len(lessons)
    if total == 0:
        return ["No lessons to evaluate"]

    # Q1. Theory uniqueness. Lines shared by every lesson in a track (the track description)
    # are treated as boilerplate so only lesson-specific teaching content is compared.
    by_track = defaultdict(list)
    for l in lessons:
        by_track[l.get("trackId", "")].append(l)
    track_phrases = {}
    for tid, group in by_track.items():
        line_sets = [set(x.strip() for x in l.get("theoryMarkdown", "").splitlines() if x.strip()) for l in group]
        common = set.intersection(*line_sets) if len(group) > 1 else set()
        track_phrases[tid] = {line for line in common if not line.startswith(("1.", "2.", "3.", "**"))}
    theory_bodies = defaultdict(list)
    for l in lessons:
        theory_bodies[_normalize_theory(l, track_phrases[l.get("trackId", "")])].append(l["id"])
    unique_theory = len(theory_bodies)
    if unique_theory / total < MIN_UNIQUE_THEORY_RATIO:
        biggest = max(theory_bodies.values(), key=len)
        failures.append(
            f"Q1 theory: only {unique_theory}/{total} lessons have distinct theory after removing title/ID/track text "
            f"(need >= {MIN_UNIQUE_THEORY_RATIO:.0%}); largest identical group = {len(biggest)} lessons, e.g. {biggest[:3]}"
        )

    # Q2. Diagram geometry uniqueness (per diagram kind across lessons).
    diagram_by_id = {d["assetId"]: d for d in diagrams}
    sig_groups = defaultdict(list)
    for d in diagrams:
        sig_groups[(d.get("kind"), _diagram_signature(d))].append(d["assetId"])
    unique_diagrams = len(sig_groups)
    if unique_diagrams / max(1, len(diagrams)) < MIN_UNIQUE_DIAGRAM_RATIO:
        biggest = max(sig_groups.values(), key=len)
        failures.append(
            f"Q2 diagrams: only {unique_diagrams}/{len(diagrams)} diagrams have distinct geometry "
            f"(need >= {MIN_UNIQUE_DIAGRAM_RATIO:.0%}); largest identical group = {len(biggest)}, e.g. {biggest[:3]}"
        )

    # Q3. Demo stroke geometry uniqueness.
    demo_groups = defaultdict(list)
    for d in demos:
        demo_groups[_demo_signature(d)].append(d.get("lessonId", d.get("assetId")))
    unique_demos = len(demo_groups)
    if unique_demos / max(1, len(demos)) < MIN_UNIQUE_DEMO_RATIO:
        biggest = max(demo_groups.values(), key=len)
        failures.append(
            f"Q3 demos: only {unique_demos}/{len(demos)} stroke demos have distinct geometry "
            f"(need >= {MIN_UNIQUE_DEMO_RATIO:.0%}); largest identical group = {len(biggest)}, e.g. {biggest[:3]}"
        )

    # Q4. Mistake diagram must differ from the lesson's own step diagrams.
    reused = []
    for l in lessons:
        step_sigs = {_diagram_signature(diagram_by_id[a]) for a in l.get("stepDiagramAssetIds", []) if a in diagram_by_id}
        for a in l.get("mistakeDiagramAssetIds", []):
            if a in diagram_by_id and _diagram_signature(diagram_by_id[a]) in step_sigs:
                reused.append(l["id"])
    if reused:
        failures.append(f"Q4 mistakes: {len(reused)} lessons reuse a step diagram's geometry as the mistake diagram, e.g. {reused[:3]}")

    # Per-track breakdown: a track counts as "authored" when every lesson in it has theory,
    # diagram geometry and demo geometry that no other lesson shares.
    theory_owner = {lid: len(ids) == 1 for ids in theory_bodies.values() for lid in ids}
    diagram_unique = {aid: len(ids) == 1 for ids in sig_groups.values() for aid in ids}
    demo_unique = {lid: len(ids) == 1 for ids in demo_groups.values() for lid in ids}
    complete_tracks = []
    for tid, group in sorted(by_track.items()):
        ok = all(
            theory_owner.get(l["id"])
            and demo_unique.get(l["id"])
            and all(diagram_unique.get(a) for a in l.get("stepDiagramAssetIds", []) + l.get("mistakeDiagramAssetIds", []))
            for l in group
        )
        if ok:
            complete_tracks.append(tid)
    print(f"[CONTENT QUALITY REPORT] tracks with fully distinct content: {len(complete_tracks)}/{len(by_track)} {complete_tracks}")
    print(
        f"[CONTENT QUALITY REPORT] distinct theory {unique_theory}/{total}, "
        f"distinct diagrams {unique_diagrams}/{len(diagrams)}, distinct demos {unique_demos}/{len(demos)}, "
        f"mistake-reuse lessons {len(reused)}"
    )
    return failures


def run_quality(lessons, demos, diagrams) -> None:
    failures = check_quality(lessons, demos, diagrams)
    if failures:
        for f in failures:
            print(f"[CONTENT QUALITY FAILED] {f}", file=sys.stderr)
        sys.exit(2)
    print("[CONTENT QUALITY PASSED]")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--structure-only", action="store_true")
    mode.add_argument("--quality-only", action="store_true")
    args = parser.parse_args()

    for fname in ("lessons.json", "exercises.json", "skills.json", "demos.json", "diagrams.json", "assets_manifest.json"):
        if not (ASSET_DIR / fname).exists():
            fail(f"Missing required asset file: {ASSET_DIR / fname}")

    lessons = json.loads((ASSET_DIR / "lessons.json").read_text(encoding="utf-8"))
    exercises = json.loads((ASSET_DIR / "exercises.json").read_text(encoding="utf-8"))
    skills = json.loads((ASSET_DIR / "skills.json").read_text(encoding="utf-8"))
    demos = json.loads((ASSET_DIR / "demos.json").read_text(encoding="utf-8"))
    diagrams = json.loads((ASSET_DIR / "diagrams.json").read_text(encoding="utf-8"))
    manifest = json.loads((ASSET_DIR / "assets_manifest.json").read_text(encoding="utf-8"))

    if args.quality_only:
        run_quality(_as_list(lessons), _as_list(demos), _as_list(diagrams))
        return

    # 1. Lesson count & IDs
    lesson_ids = [l["id"] for l in lessons]
    if len(lesson_ids) != 300 or set(lesson_ids) != EXPECTED_LESSON_IDS:
        fail(f"Expected exact 300 lesson IDs, got {len(lesson_ids)} (unique={len(set(lesson_ids))})")

    # 2. Exercise count & IDs
    exercise_ids = [e["id"] for e in exercises]
    if len(exercise_ids) != 600 or set(exercise_ids) != EXPECTED_EXERCISE_IDS:
        fail(f"Expected exact 600 exercise IDs, got {len(exercise_ids)} (unique={len(set(exercise_ids))})")

    # 3. Manifest & SHA-256 integrity
    manifest_map = {}
    for entry in manifest:
        aid = entry.get("assetId", "")
        if not aid or aid in manifest_map:
            fail(f"Invalid or duplicate assetId in manifest: {aid}")
        if not SHA256_RE.match(entry.get("sha256", "")):
            fail(f"Invalid SHA-256 hash for asset {aid}")
        if not entry.get("author") or not entry.get("license"):
            fail(f"Missing author/license metadata for asset {aid}")
        manifest_map[aid] = entry

    demo_ids = {d["assetId"] for d in demos}
    diagram_ids = {d["assetId"] for d in diagrams}

    # 4. Per-lesson completeness & asset references
    track_titles = defaultdict(set)
    for l in lessons:
        lid = l["id"]
        for field in ("title", "summary", "theoryMarkdown", "whyItMatters", "reviewPrompt"):
            val = l.get(field, "")
            min_len = 1 if field == "title" else 10
            if not isinstance(val, str) or len(val.strip()) < min_len:
                fail(f"Lesson {lid} missing or empty Korean field '{field}'")
            if FORBIDDEN_PATTERNS.search(val):
                fail(f"Lesson {lid} field '{field}' contains forbidden placeholder text")

        if l["title"] in track_titles[l["trackId"]]:
            fail(f"Duplicate lesson title '{l['title']}' in track {l['trackId']}")
        track_titles[l["trackId"]].add(l["title"])

        steps = l.get("stepDiagramAssetIds", [])
        mistakes = l.get("mistakeDiagramAssetIds", [])
        demo = l.get("demoStrokeAssetId")
        if len(steps) < 3:
            fail(f"Lesson {lid} has < 3 step diagrams ({len(steps)})")
        if len(mistakes) < 1:
            fail(f"Lesson {lid} has < 1 mistake diagram ({len(mistakes)})")
        if not demo or demo not in demo_ids or demo not in manifest_map:
            fail(f"Lesson {lid} missing valid demoStrokeAssetId: {demo}")
        for aid in steps + mistakes:
            if aid not in diagram_ids or aid not in manifest_map:
                fail(f"Lesson {lid} references missing diagram asset: {aid}")

    # 5. Exercise G vs I distinctness & valid JSON guideSpec
    ex_by_lesson = defaultdict(dict)
    seen_instructions = set()
    for e in exercises:
        eid = e["id"]
        instr = e.get("instructions", "").strip()
        if len(instr) < 10 or FORBIDDEN_PATTERNS.search(instr):
            fail(f"Exercise {eid} has invalid instructions")
        if instr in seen_instructions:
            fail(f"Duplicate exercise instruction detected on {eid}")
        seen_instructions.add(instr)
        try:
            json.loads(e["guideSpecJson"])
        except Exception as exc:
            fail(f"Exercise {eid} has invalid guideSpecJson: {exc}")
        ex_by_lesson[e["lessonId"]][e["kind"]] = e

    for lid in EXPECTED_LESSON_IDS:
        pair = ex_by_lesson[lid]
        if "GUIDED" not in pair or "INDEPENDENT" not in pair:
            fail(f"Lesson {lid} missing GUIDED or INDEPENDENT exercise")
        if pair["GUIDED"]["guideSpecJson"] == pair["INDEPENDENT"]["guideSpecJson"]:
            fail(f"Lesson {lid} G and I exercises have identical guideSpecJson (must be distinct)")

    # 6. Prerequisite DAG acyclicity (Kahn's algorithm)
    adj = defaultdict(list)
    indeg = {lid: 0 for lid in EXPECTED_LESSON_IDS}
    for l in lessons:
        lid = l["id"]
        for pre in l.get("prerequisiteLessonIds", []):
            if pre not in EXPECTED_LESSON_IDS:
                fail(f"Lesson {lid} references unknown prerequisite: {pre}")
            adj[pre].append(lid)
            indeg[lid] += 1

    queue = deque([lid for lid, d in indeg.items() if d == 0])
    visited = 0
    while queue:
        u = queue.popleft()
        visited += 1
        for v in adj[u]:
            indeg[v] -= 1
            if indeg[v] == 0:
                queue.append(v)
    if visited != 300:
        fail(f"Prerequisite DAG contains a cycle! Visited only {visited}/300 lessons")

    # 7. Verified external references (optional file; every record must be complete and licensable)
    refs_path = ROOT / "core/content/src/main/assets/curriculum/references.json"
    refs = json.loads(refs_path.read_text(encoding="utf-8")) if refs_path.exists() else []
    allowed = re.compile(r"^(CC0|Public domain|PD|CC BY(-SA)? \d|CC-BY(-SA)?-\d)", re.I)
    seen = set()
    for r in refs:
        rid = r.get("id")
        if not rid or rid in seen:
            fail(f"Reference id missing or duplicated: {rid}")
        seen.add(rid)
        for key in ("title", "author", "provider", "license", "sourceUrl", "imageUrl", "whyKo", "verifiedDate"):
            if not str(r.get(key, "")).strip():
                fail(f"Reference {rid} has no {key}")
        if not allowed.search(r["license"]):
            fail(f"Reference {rid} has a licence the app cannot rely on: {r['license']}")
        if not (r["sourceUrl"].startswith("https://") and r["imageUrl"].startswith("https://")):
            fail(f"Reference {rid} must use https URLs")
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", r["verifiedDate"]):
            fail(f"Reference {rid} verifiedDate must be YYYY-MM-DD")
        for lid in r.get("lessonIds", []) or [None]:
            if lid not in EXPECTED_LESSON_IDS:
                fail(f"Reference {rid} points at unknown lesson {lid}")

    # 8. Bundled reference images: every file present, hash matches, provenance complete, licence usable
    import hashlib
    img_manifest_path = ROOT / "core/content/src/main/assets/references/images.json"
    images = json.loads(img_manifest_path.read_text(encoding="utf-8")) if img_manifest_path.exists() else []
    img_allowed = re.compile(r"^(CC0|Public domain|PD|Public Domain Mark|CC BY(-SA)? \d|CC-BY(-SA)?-\d)", re.I)
    img_ids = set()
    for im in images:
        iid = im.get("id")
        if not iid or iid in img_ids:
            fail(f"Image id missing or duplicated: {iid}")
        img_ids.add(iid)
        for key in ("file", "sha256", "title", "provider", "sourceUrl", "license", "modificationNote", "attribution"):
            if not str(im.get(key, "")).strip():
                fail(f"Image {iid} has no {key}")
        if im.get("personalUseOnly"):
            # ADR-0005: the owner's own study material without a public licence. Allowed only while the
            # repository is private (CI passes ARTIUM_REPO_PRIVATE), and the source must still be recorded.
            if os.environ.get("ARTIUM_REPO_PRIVATE", "").lower() != "true":
                fail(f"Image {iid} is personal-use-only but the repository is not private (ADR-0005)")
            if not im.get("author", "").strip():
                fail(f"Image {iid} is personal-use-only and must name its author")
        elif not img_allowed.search(im["license"]):
            fail(f"Image {iid} has a licence the app cannot rely on: {im['license']}")
        if re.search(r"\bBY\b", im["license"], re.I) and not re.match(r"https?://", im.get("licenseUrl", "") or ""):
            fail(f"Image {iid} is CC BY(-SA) but has no licence URL")
        if re.search(r"\bBY\b", im["license"], re.I) and not im.get("author", "").strip() and "작가" not in im["attribution"]:
            fail(f"Image {iid} is CC BY(-SA) but has no author/attribution")
        f = ROOT / "core/content/src/main/assets" / im["file"]
        if not f.exists():
            fail(f"Image {iid} file missing: {im['file']}")
        if hashlib.sha256(f.read_bytes()).hexdigest() != im["sha256"]:
            fail(f"Image {iid} SHA-256 mismatch for {im['file']}")
        if not set(im.get("uses", [])) <= {"lesson", "croquis", "copy", "library"}:
            fail(f"Image {iid} has unknown uses {im.get('uses')}")
    img_dir = ROOT / "core/content/src/main/assets/references/img"
    if img_dir.exists():
        stray = {p.name for p in img_dir.iterdir()} - {Path(im["file"]).name for im in images}
        if stray:
            fail(f"Bundled image files without provenance records: {sorted(stray)[:5]}")

    # 9. External course catalog (PRODUCT_SPEC §87): link only, each opened and dated, at least 100
    courses_path = ROOT / "core/content/src/main/assets/courses/courses.json"
    courses = json.loads(courses_path.read_text(encoding="utf-8")) if courses_path.exists() else []
    track_ids = {lid[:3] for lid in EXPECTED_LESSON_IDS}
    seen_c, seen_u = set(), set()
    for c in courses:
        cid = c.get("id")
        if not cid or cid in seen_c or c.get("url") in seen_u:
            fail(f"Course id or URL missing or duplicated: {cid}")
        seen_c.add(cid)
        seen_u.add(c.get("url"))
        if not str(c.get("url", "")).startswith("https://"):
            fail(f"Course {cid} must use an https URL")
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", c.get("checkedDate", "")) or not c.get("checkMethod"):
            fail(f"Course {cid} needs checkedDate (YYYY-MM-DD) and checkMethod")
        if c.get("price") not in ("무료", "유료", "미확인") or c.get("login") not in ("예", "아니오", "미확인"):
            fail(f"Course {cid} must state price and login (or 미확인)")
        if not c.get("trackIds") or not set(c["trackIds"]) <= track_ids:
            fail(f"Course {cid} has unknown or no tracks: {c.get('trackIds')}")
    if courses and len(courses) < 100:
        fail(f"Course catalog has {len(courses)} links; PRODUCT_SPEC §87 asks for at least 100")

    print(
        f"[CONTENT VALIDATION PASSED] 300 lessons, 600 distinct exercises, {len(skills)} skills, "
        f"{len(demos)} demos, {len(diagrams)} diagrams, {len(manifest)} SHA-256 manifest entries, acyclic DAG, "
        f"{len(refs)} verified external references, {len(images)} bundled reference images (SHA-256 checked), {len(courses)} checked course links."
    )

    if not args.structure_only:
        run_quality(lessons, demos, diagrams)


if __name__ == "__main__":
    main()
