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
"""

import json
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


def fail(msg: str) -> None:
    print(f"[CONTENT VALIDATION FAILED] {msg}", file=sys.stderr)
    sys.exit(1)


def main() -> None:
    for fname in ("lessons.json", "exercises.json", "skills.json", "demos.json", "diagrams.json", "assets_manifest.json"):
        if not (ASSET_DIR / fname).exists():
            fail(f"Missing required asset file: {ASSET_DIR / fname}")

    lessons = json.loads((ASSET_DIR / "lessons.json").read_text(encoding="utf-8"))
    exercises = json.loads((ASSET_DIR / "exercises.json").read_text(encoding="utf-8"))
    skills = json.loads((ASSET_DIR / "skills.json").read_text(encoding="utf-8"))
    demos = json.loads((ASSET_DIR / "demos.json").read_text(encoding="utf-8"))
    diagrams = json.loads((ASSET_DIR / "diagrams.json").read_text(encoding="utf-8"))
    manifest = json.loads((ASSET_DIR / "assets_manifest.json").read_text(encoding="utf-8"))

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

    print(
        f"[CONTENT VALIDATION PASSED] 300 lessons, 600 distinct exercises, {len(skills)} skills, "
        f"{len(demos)} demos, {len(diagrams)} diagrams, {len(manifest)} SHA-256 manifest entries, acyclic DAG."
    )


if __name__ == "__main__":
    main()
