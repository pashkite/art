#!/usr/bin/env python3
"""Unit tests for the curriculum content-quality gate (check_quality)."""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from validate_curriculum import check_quality  # noqa: E402


def lesson(lid, title, body, track="F01"):
    return {
        "id": lid,
        "trackId": track,
        "title": title,
        "theoryMarkdown": f"### {lid} {title}\n트랙 공통 설명 문장입니다.\n{body}",
        "stepDiagramAssetIds": [f"{lid}-step1"],
        "mistakeDiagramAssetIds": [f"{lid}-mistake1"],
    }


def diagram(aid, lid, kind, x):
    return {"assetId": aid, "lessonId": lid, "kind": kind,
            "primitives": [{"shape": "LINE", "x1": x, "y1": 0, "x2": x + 10, "y2": 5, "color": "#000"}]}


def demo(lid, offset):
    return {"assetId": f"{lid}-demo", "lessonId": lid,
            "strokes": [{"labelKo": "1단계", "points": [{"x": offset, "y": 1}, {"x": offset + 3, "y": 7}]}]}


def build(n, distinct):
    lessons, diagrams, demos = [], [], []
    for i in range(n):
        lid = f"F01-{i + 1:02d}"
        body = f"고유한 설명 {i}번: 축을 {i * 7}도로 기울여 관찰합니다." if distinct else "1. 기준축을 잡습니다.\n2. 비례를 연결합니다."
        lessons.append(lesson(lid, f"제목{i}", body))
        x = i * 20 if distinct else 0
        diagrams.append(diagram(f"{lid}-step1", lid, "STEP_1", x))
        diagrams.append(diagram(f"{lid}-mistake1", lid, "MISTAKE_1", x + 500))
        demos.append(demo(lid, i if distinct else 0))
    return lessons, demos, diagrams


class CheckQualityTest(unittest.TestCase):
    def test_distinct_content_passes(self):
        self.assertEqual(check_quality(*build(10, distinct=True)), [])

    def test_title_substituted_template_fails_all_gates(self):
        failures = check_quality(*build(10, distinct=False))
        joined = "\n".join(failures)
        self.assertIn("Q1 theory", joined)
        self.assertIn("Q2 diagrams", joined)
        self.assertIn("Q3 demos", joined)

    def test_title_substitution_alone_is_not_distinct(self):
        lessons, demos, diagrams = build(10, distinct=True)
        for l in lessons:  # same body, only the title differs
            l["theoryMarkdown"] = f"### {l['id']} {l['title']}\n'{l['title']}'의 구조를 3단계로 관찰합니다."
        failures = check_quality(lessons, demos, diagrams)
        self.assertTrue(any(f.startswith("Q1") for f in failures), failures)

    def test_color_and_caption_changes_do_not_count_as_new_diagram(self):
        lessons, demos, diagrams = build(10, distinct=True)
        for d in diagrams:
            if d["kind"] == "STEP_1":
                d["primitives"] = [{"shape": "RECT", "x1": 1, "y1": 2, "x2": 3, "y2": 4, "color": d["assetId"]}]
                d["captionKo"] = d["assetId"]
        failures = check_quality(lessons, demos, diagrams)
        self.assertTrue(any(f.startswith("Q2") for f in failures), failures)

    def test_mistake_reusing_step_geometry_fails(self):
        lessons, demos, diagrams = build(10, distinct=True)
        by_id = {d["assetId"]: d for d in diagrams}
        by_id["F01-03-mistake1"]["primitives"] = by_id["F01-03-step1"]["primitives"]
        failures = check_quality(lessons, demos, diagrams)
        self.assertTrue(any(f.startswith("Q4") and "F01-03" in f for f in failures), failures)

    def test_polyline_points_count_as_geometry(self):
        lessons, demos, diagrams = build(10, distinct=True)
        for i, d in enumerate(diagrams):
            d["primitives"] = [{"shape": "POLYLINE", "x1": 0, "y1": 0, "x2": 1, "y2": 1,
                                "points": [0, 0, i * 3, i * 5, 100, 100], "color": "#000"}]
        self.assertEqual(check_quality(lessons, demos, diagrams), [])


if __name__ == "__main__":
    unittest.main()
