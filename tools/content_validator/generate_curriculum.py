#!/usr/bin/env python3
"""
Deterministic generator for Artium's 300-lesson / 600-exercise offline curriculum bundle.
Reads the authoritative CURRICULUM.md in the repository root and outputs:
  - core/content/src/main/assets/curriculum/lessons.json
  - core/content/src/main/assets/curriculum/exercises.json
  - core/content/src/main/assets/curriculum/skills.json
  - core/content/src/main/assets/curriculum/demos.json
  - core/content/src/main/assets/curriculum/diagrams.json
  - core/content/src/main/assets/curriculum/assets_manifest.json
"""

import hashlib
import importlib
import json
import math
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import color_eval  # noqa: E402
import curriculum_geometry as geo  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
CURRICULUM_MD = ROOT / "CURRICULUM.md"
OUT_DIR = ROOT / "core" / "content" / "src" / "main" / "assets" / "curriculum"

TRACK_META = {
    "F01": ("선과 도형", "기초 드로잉", "손목·팔꿈치·어깨의 움직임을 제어하여 의도한 직선, 곡선, 기본 도형과 필압을 안정적으로 구현합니다.", "OBJECTIVE"),
    "F02": ("관찰과 형태", "기초 관찰", "사물의 큰 실루엣, 음의 공간, 상대 비례와 각도를 객관적으로 비교해 형태 정확도를 높입니다.", "RUBRIC_ONLY"),
    "F03": ("입체와 공간", "기초 입체", "2차원 평면 위에 축, 단면, 등고선과 겹침을 활용해 3차원 부피감과 공간 구조를 설계합니다.", "RUBRIC_ONLY"),
    "F04": ("원근법", "기초 원근", "눈높이(수평선)와 1·2·3점 소실점 원리를 적용해 일관된 공간과 단축을 구성합니다.", "OBJECTIVE"),
    "F05": ("빛과 명암", "기초 명암", "광원 방향에 따른 명도 5단계, 명암 경계, 투영·접촉 그림자와 반사광을 논리적으로 표현합니다.", "RUBRIC_ONLY"),
    "F06": ("색채와 디지털 채색", "기초 색채", "색상·명도·채도 관계와 광원색·환경광을 이해하고 레이어 기반 디지털 채색을 체계화합니다.", "RUBRIC_ONLY"),
    "F07": ("구도와 시각 연출", "기초 구도", "초점, 삼분할, 시선 유도선, 명암 대비와 카메라 프레이밍으로 화면의 가독성과 설득력을 높입니다.", "RUBRIC_ONLY"),
    "H01": ("인체 기초와 동세", "인체 기초", "동세선, 흉곽·골반 덩어리, 지지발과 무게중심을 파악해 자연스러운 인체 균형을 포착합니다.", "RUBRIC_ONLY"),
    "H02": ("인체 해부학", "인체 해부학", "주요 골격 랜드마크와 근육의 기시·정지 및 수축·신전 변화를 입체적으로 이해합니다.", "RUBRIC_ONLY"),
    "H03": ("얼굴과 표정", "인체 얼굴", "두개골 축과 얼굴 비례, 이목구비 입체 구조 및 감정별 근육 변화를 다각도로 표현합니다.", "RUBRIC_ONLY"),
    "H04": ("손과 발", "인체 손발", "손바닥·발바닥 덩어리와 관절 가동 범위, 단축을 반영해 설득력 있는 손발 제스처를 그립니다.", "RUBRIC_ONLY"),
    "H05": ("머리카락과 의상", "인체 의상", "두상 흐름에 따른 머리카락 덩어리와 장력·중력·압축에 의한 의상 주름 원리를 적용합니다.", "RUBRIC_ONLY"),
    "S01": ("사물·재질·정물", "주제 정물", "금속·유리·나무·천 등 재질별 반사와 질감 특성을 입체 명암 위에 구현합니다.", "RUBRIC_ONLY"),
    "S02": ("동물과 생물", "주제 생물", "종별 골격·실루엣·동세 차이를 분석하여 생동감 있는 동물과 상상 생물을 설계합니다.", "RUBRIC_ONLY"),
    "S03": ("환경과 배경", "주제 배경", "전·중·후경 분리, 원근, 자연물과 실내외 조명을 결합해 분위기 있는 공간을 완성합니다.", "RUBRIC_ONLY"),
    "A01": ("일본풍 캐릭터 일러스트", "응용 캐릭터", "실루엣·데포르메 비례·선화·셀/소프트 채색과 림라이트를 통합해 완성도 높은 캐릭터를 제작합니다.", "RUBRIC_ONLY"),
    "A02": ("웹툰과 만화", "응용 웹툰", "컷 분할, 말풍선 읽기 순서, 시선 흐름, 세로 스크롤 리듬으로 서사를 명확하게 연출합니다.", "RUBRIC_ONLY"),
    "A03": ("실사 인물화", "응용 인물화", "실사 참조를 큰 명암 덩어리와 피부 색조, 정밀한 관찰 비례로 분해해 사실적으로 묘사합니다.", "RUBRIC_ONLY"),
    "A04": ("게임 일러스트·콘셉트 아트", "응용 콘셉트", "기능·역할·실루엣 제약을 바탕으로 캐릭터·장비·환경 콘셉트와 키 아트를 설계합니다.", "RUBRIC_ONLY"),
    "A05": ("애니메이션과 독립 창작", "응용 애니메이션", "타이밍·스쿼시 앤 스트레치·걷기 사이클과 기획부터 최종 점검까지의 독립 제작 절차를 완수합니다.", "RUBRIC_ONLY"),
}

GUIDED_DESIGN = {
    "F01": ("제시된 기준 경로와 시작·끝점 가이드를 따라", "목표 궤적의 편차와 선의 안정성을 확인"),
    "F02": ("기준점과 큰 형태 보조선이 표시된 참조를 분석하며", "비례와 각도 관계를 단계적으로 확인"),
    "F03": ("중심축과 단면 타원 보조선이 표시된 입체 가이드를 따라", "3차원 부피와 숨은 면 구조를 확인"),
    "F04": ("지정된 눈높이(수평선)와 소실점 가이드를 활용해", "모든 투시선이 소실점으로 정확히 수렴하도록 구성"),
    "F05": ("지정된 주광원 방향과 명도 5단계 가이드를 기준으로", "밝은 면·중간 면·어두운 면과 그림자 경계를 구분"),
    "F06": ("지정된 기준 팔레트와 광원색 가이드를 적용해", "명도 가독성과 색온도 대비를 단계별로 확인"),
    "F07": ("초점과 시선 유도선 보조선이 표시된 썸네일 틀 안에서", "주제 강조와 여백 균형을 배치"),
    "H01": ("동세선, 흉곽·골반 덩어리, 지지발 표시가 있는 가이드를 따라", "인체의 흐름과 무게중심 균형을 파악"),
    "H02": ("골격 랜드마크와 근육 부착 지점이 표시된 도해를 바탕으로", "관절 연결과 근육 덩어리 위치를 정확히 배치"),
    "H03": ("머리 십자 축과 주요 이목구비 기준선을 따라", "얼굴의 입체면과 대칭 비례를 구성"),
    "H04": ("손바닥·발바닥 기본 덩어리와 관절 마디 가이드를 따라", "관절 꺾임과 단축 비율을 확인"),
    "H05": ("두상 헤어라인 및 천의 장력 화살표 가이드를 따라", "머리카락 큰 덩어리와 주름 발생 원인을 묘사"),
    "S01": ("기본 입체 가이드와 광원 표시를 기준으로", "해당 사물의 형태와 재질 특유의 하이라이트를 표현"),
    "S02": ("골격 단순화 선과 실루엣 가이드를 바탕으로", "동물의 중심축과 종별 비례 특징을 파악"),
    "S03": ("소실점과 전·중·후경 구획 가이드를 따라", "공간의 깊이감과 조명 계층을 구성"),
    "A01": ("단계별 시범 가이드와 데포르메 기준선을 따라", "캐릭터 요소의 실루엣과 선화 강약을 구성"),
    "A02": ("예시 컷 분할선과 시선 흐름 가이드를 따라", "말풍선 읽기 순서와 컷 연출 원리를 적용"),
    "A03": ("실사 참조의 큰 명암 덩어리와 비례 기준선을 따라", "형태 구조와 명암 경계를 정확히 분해"),
    "A04": ("주어진 디자인 제약과 실루엣 가이드를 바탕으로", "역할이 드러나는 콘셉트 형태를 도출"),
    "A05": ("키프레임 아크와 타이밍 눈금 가이드를 따라", "동작 원리와 프레임 간 연속성을 확인"),
}

INDEPENDENT_DESIGN = {
    "F01": ("가이드를 최소화한 상태에서 방향·길이·간격을 바꾼 새 목표를 독립적으로 수행합니다.", "경로 편차·범위·필압 안정성"),
    "F02": ("보조선 없는 새 사물/참조 조건에서 스스로 기준점과 상대 비례를 추출해 완성합니다.", "기준점 일치·비례 정확도·자가 비교"),
    "F03": ("시점(앙각/부감)을 바꾸거나 새로운 입체 결합 조건으로 보조선 없이 구성합니다.", "축 일관성·단면 정확도·공간 설득력"),
    "F04": ("소실점 위치와 눈높이를 오른쪽/상단 등 새 조건으로 이동해 독립 장면을 작성합니다.", "소실점 수렴 오차·구조 일관성"),
    "F05": ("광원 각도를 역광·측광으로 변경하거나 재질을 바꿔 명암 체계를 독립 적용합니다.", "광원 일관성·명도 5단계 분리"),
    "F06": ("새로운 시간대(노을/야간) 광원과 제한 팔레트를 직접 선택해 채색을 응용합니다.", "명도 가독성·색 조화·환경광 반영"),
    "F07": ("같은 주제를 로우앵글/비대칭 등 다른 구도와 카메라 프레이밍으로 재구성합니다.", "초점 명확성·시선 유도·가독성"),
    "H01": ("가이드 없이 다른 자세의 인체를 시간 제한 내 독립 스케치하고 무게중심을 표시합니다.", "동세 흐름·지지 균형·비례 점검"),
    "H02": ("다른 각도(측면/후면/3/4)에서 해당 골격과 근육 덩어리를 단순화해 독립 묘사합니다.", "부착 위치·관절 연결·입체 덩어리"),
    "H03": ("시점·표정·연령대 조건을 변경하여 가이드 없이 새로운 얼굴을 독립 응용합니다.", "두상 입체·이목구비 위치·표정 설득력"),
    "H04": ("다른 각도와 새로운 제스처(쥐기·가리키기·체중 지지)로 손발을 독립 드로잉합니다.", "관절 가동 범위·단축·실루엣"),
    "H05": ("바람이나 동작이 추가된 새 헤어/의상 조건에서 장력과 주름 흐름을 독립 구현합니다.", "주름 원인·광원·구조 일관성"),
    "S01": ("다른 형태와 광원 조건에서 해당 재질의 반사·투과·질감 특성을 독립 응용합니다.", "형태 정확도·재질별 고유 특성"),
    "S02": ("새로운 자세나 시점(달리기/도약/부감)의 같은 생물을 가이드 없이 구조화합니다.", "골격 구조·동세·종별 특징"),
    "S03": ("시간대·날씨·카메라 높이를 바꾼 새 환경 장면을 전·중·후경으로 독립 구성합니다.", "공간 깊이·대기 원근·조명 분위기"),
    "A01": ("다른 헤어·표정·포즈 조합으로 나만의 캐릭터 일러스트 요소를 독립 창작합니다.", "스타일 일관성·선화·채색 완성도"),
    "A02": ("새로운 두 인물의 대사와 상황으로 컷·말풍선·꼬리 배치를 독립 연출합니다.", "읽기 순서·시간 흐름·컷 가독성"),
    "A03": ("새로운 조명 방향의 인물 조건에서 큰 명암과 피부 색조를 독립 모작·응용합니다.", "관찰 비례·명암 경계·색조 정확도"),
    "A04": ("별도의 세계관 역할과 기능 제약을 설정해 독립 콘셉트 시안을 제작합니다.", "실루엣 판독성·기능성·설계 일관성"),
    "A05": ("새로운 동작이나 자유 주제 미니 작품에 해당 애니메이션/제작 절차를 독립 적용합니다.", "타이밍·연속성·최종 완성도"),
}


def parse_curriculum_md():
    text = CURRICULUM_MD.read_text(encoding="utf-8")
    tracks = []
    current_track = None
    for line in text.splitlines():
        m_track = re.match(r"^##\s+(F0[1-7]|H0[1-5]|S0[1-3]|A0[1-5])\s+(.+)$", line.strip())
        if m_track:
            current_track = {
                "trackId": m_track.group(1),
                "trackName": m_track.group(2).strip(),
                "prereqTracks": [],
                "lessons": [],
            }
            tracks.append(current_track)
            continue
        if current_track is not None:
            m_pre = re.match(r"^추천 선행:\s*(.+)$", line.strip())
            if m_pre:
                raw = m_pre.group(1).strip()
                if raw != "없음":
                    current_track["prereqTracks"] = [t.strip() for t in raw.split(",") if t.strip()]
                continue
            m_lesson = re.match(r"^\|\s*((?:F0[1-7]|H0[1-5]|S0[1-3]|A0[1-5])-(?:0[1-9]|1[0-5]))\s*\|\s*([^|]+)\|$", line.strip())
            if m_lesson:
                current_track["lessons"].append((m_lesson.group(1).strip(), m_lesson.group(2).strip()))
    return tracks


def difficulty_for_order(order: int) -> str:
    if order <= 5:
        return "BEGINNER"
    if order <= 10:
        return "PRACTICE"
    return "APPLIED"


def build_guide_spec(track_id: str, lesson_id: str, order: int, kind: str) -> dict:
    """Builds structured geometric/guide specifications distinct between G and I."""
    offset = (order * 17) % 120
    if track_id == "F01":
        if order in (1, 2, 3, 4, 5):
            if kind == "G":
                return {
                    "targetType": "LINE_SEGMENTS",
                    "segments": [
                        {"x1": 160, "y1": 240 + offset, "x2": 840, "y2": 240 + offset},
                        {"x1": 160, "y1": 480, "x2": 840, "y2": 480},
                        {"x1": 160, "y1": 720 - offset, "x2": 840, "y2": 720 - offset},
                    ],
                    "tolerancePx": 26.0,
                }
            return {
                "targetType": "LINE_SEGMENTS",
                "segments": [
                    {"x1": 180, "y1": 220, "x2": 480, "y2": 320 + offset},
                    {"x1": 200, "y1": 520, "x2": 820, "y2": 440},
                    {"x1": 140, "y1": 820, "x2": 920, "y2": 680},
                ],
                "tolerancePx": 32.0,
            }
        if order in (6, 7):
            return {
                "targetType": "CURVE_PATH",
                "curveKind": "C_CURVE" if order == 6 else "S_CURVE",
                "controlPoints": (
                    [{"x": 200, "y": 760}, {"x": 380, "y": 240}, {"x": 780, "y": 300}]
                    if kind == "G"
                    else [{"x": 820, "y": 780}, {"x": 580, "y": 220}, {"x": 220, "y": 360}]
                ),
                "tolerancePx": 34.0,
            }
        if order in (8, 9):
            return {
                "targetType": "CIRCLE" if order == 8 else "ELLIPSE",
                "cx": 540 if kind == "G" else 480 + (order * 9),
                "cy": 540 if kind == "G" else 500 + (order * 7),
                "rx": 240 if kind == "G" else 280,
                "ry": 240 if order == 8 else (150 if kind == "G" else 190),
                "tolerancePx": 30.0,
            }
        if order == 13:
            return {
                "targetType": "PRESSURE_RAMP",
                "start": {"x": 160, "y": 540},
                "end": {"x": 920, "y": 540},
                "expectedProfile": "LIGHT_TO_HEAVY_TO_LIGHT" if kind == "G" else "HEAVY_TO_LIGHT",
                "tolerancePx": 35.0,
            }
        return {
            "targetType": "LINE_SEGMENTS",
            "segments": [
                {"x1": 220, "y1": 260, "x2": 860, "y2": 260},
                {"x1": 860, "y1": 260, "x2": 860, "y2": 780},
                {"x1": 860, "y1": 780, "x2": 220, "y2": 780},
                {"x1": 220, "y1": 780, "x2": 220, "y2": 260},
            ] if kind == "G" else [
                {"x1": 260, "y1": 760, "x2": 540, "y2": 220},
                {"x1": 540, "y1": 220, "x2": 820, "y2": 760},
                {"x1": 820, "y1": 760, "x2": 260, "y2": 760},
            ],
            "tolerancePx": 32.0,
        }
    if track_id == "F04":
        vp_x = 540 if kind == "G" else 820
        vp_y = 420 if kind == "G" else 310
        return {
            "targetType": "VANISHING_POINT",
            "horizonY": vp_y,
            "vanishingPoints": [{"x": vp_x, "y": vp_y}] if order <= 3 else [
                {"x": 160 if kind == "G" else 220, "y": vp_y},
                {"x": 920 if kind == "G" else 860, "y": vp_y},
            ],
            "toleranceDeg": 8.0,
        }
    return {
        "targetType": "RUBRIC_COMPOSITION",
        "lessonId": lesson_id,
        "variant": "GUIDED_PRINCIPLE" if kind == "G" else "INDEPENDENT_TRANSFER",
        "anchorGrid": "THIRDS" if kind == "G" else "FREE_OBSERVATION",
        "angleShiftDeg": 0 if kind == "G" else 35,
    }


def build_demo_strokes(track_id: str, lesson_id: str, order: int) -> dict:
    """Generates a deterministic playable vector stroke demonstration per lesson (B04)."""
    strokes = []
    phase = (order % 5) * 0.15
    if track_id == "F01":
        if order in (8, 9):
            rx, ry = 220.0, (220.0 if order == 8 else 130.0)
            pts = [
                {"x": round(540 + rx * math.cos(2 * math.pi * i / 32), 1),
                 "y": round(540 + ry * math.sin(2 * math.pi * i / 32), 1),
                 "t": i * 35}
                for i in range(33)
            ]
            strokes.append({"labelKo": "1단계: 중심축 기준 한 번에 회전", "points": pts})
        else:
            pts = [{"x": round(180 + i * 36.0, 1), "y": round(520 + math.sin(i * 0.35 + phase) * 80.0, 1), "t": i * 30} for i in range(21)]
            strokes.append({"labelKo": "1단계: 시작점과 끝점을 보고 일정 속도로 긋기", "points": pts})
    elif track_id == "F04":
        vp = (540.0, 380.0)
        for idx, corner in enumerate([(220.0, 760.0), (860.0, 760.0), (220.0, 220.0)]):
            pts = [
                {"x": round(corner[0] + (vp[0] - corner[0]) * (i / 10.0), 1),
                 "y": round(corner[1] + (vp[1] - corner[1]) * (i / 10.0), 1),
                 "t": idx * 400 + i * 35}
                for i in range(11)
            ]
            strokes.append({"labelKo": f"{idx + 1}단계: 소실점 수렴 보조선", "points": pts})
    else:
        # 3-stroke structural demo (gesture/axis -> mass contour -> detail accent)
        s1 = [{"x": round(500 + math.sin(i * 0.3 + phase) * 60, 1), "y": round(180 + i * 68, 1), "t": i * 30} for i in range(11)]
        s2 = [{"x": round(340 + 180 * math.cos(2 * math.pi * i / 16) + 180, 1), "y": round(460 + 210 * math.sin(2 * math.pi * i / 16), 1), "t": 400 + i * 30} for i in range(17)]
        s3 = [{"x": round(300 + i * 44, 1), "y": round(360 + (i % 3) * 28, 1), "t": 950 + i * 25} for i in range(11)]
        strokes.append({"labelKo": "1단계: 중심축과 동세선 파악", "points": s1})
        strokes.append({"labelKo": "2단계: 큰 외곽 덩어리 배치", "points": s2})
        strokes.append({"labelKo": "3단계: 핵심 구조 및 강조선 정리", "points": s3})

    return {
        "assetId": f"{lesson_id}-demo",
        "lessonId": lesson_id,
        "canvasSize": 1080,
        "strokes": strokes,
    }


def build_diagrams_for_lesson(lesson_id: str, track_id: str, title: str, order: int) -> list:
    """Produces 3 step diagram descriptors + 1 mistake diagram descriptor per lesson."""
    return [
        {
            "assetId": f"{lesson_id}-step1",
            "lessonId": lesson_id,
            "kind": "STEP_1",
            "captionKo": f"[{title}] 1단계: 전체 기준축과 시작점·큰 영역을 가볍게 잡습니다.",
            "primitives": [
                {"shape": "LINE", "x1": 120, "y1": 360, "x2": 680, "y2": 360, "color": "#4F46E5"},
                {"shape": "RECT", "x1": 180, "y1": 160, "x2": 620, "y2": 520, "color": "#94A3B8"},
            ],
        },
        {
            "assetId": f"{lesson_id}-step2",
            "lessonId": lesson_id,
            "kind": "STEP_2",
            "captionKo": f"[{title}] 2단계: 비례 분할과 입체 단면(또는 핵심 덩어리)을 구조화합니다.",
            "primitives": [
                {"shape": "RECT", "x1": 180, "y1": 160, "x2": 620, "y2": 520, "color": "#4F46E5"},
                {"shape": "OVAL", "x1": 240, "y1": 210, "x2": 560, "y2": 470, "color": "#0EA5E9"},
            ],
        },
        {
            "assetId": f"{lesson_id}-step3",
            "lessonId": lesson_id,
            "kind": "STEP_3",
            "captionKo": f"[{title}] 3단계: 명암·선 강약과 최종 실루엣을 정리해 완성도를 점검합니다.",
            "primitives": [
                {"shape": "OVAL", "x1": 240, "y1": 210, "x2": 560, "y2": 470, "color": "#1E293B"},
                {"shape": "LINE", "x1": 240, "y1": 340, "x2": 560, "y2": 340, "color": "#10B981"},
            ],
        },
        {
            "assetId": f"{lesson_id}-mistake1",
            "lessonId": lesson_id,
            "kind": "MISTAKE",
            "captionKo": f"[{title}] 흔한 실수: 큰 구조 확인 없이 세부 묘사부터 시작하거나 기준축이 무너진 예",
            "primitives": [
                {"shape": "LINE", "x1": 150, "y1": 180, "x2": 640, "y2": 510, "color": "#EF4444"},
                {"shape": "LINE", "x1": 640, "y1": 180, "x2": 150, "y2": 510, "color": "#EF4444"},
            ],
        },
    ]


# ---------------------------------------------------------------------------
# Authored content (replaces the generic template per track, see docs/KNOWN_ISSUES G01)
# ---------------------------------------------------------------------------
AUTHORED_TRACKS = ("F01", "F02", "F03", "F04", "F05", "F06", "F07", "H01", "H03", "H05", "A01", "A02", "A03", "A04", "A05", "H02", "H04", "S01", "S02", "S03")


def load_authored() -> dict:
    authored = {}
    for tid in AUTHORED_TRACKS:
        module = importlib.import_module(f"authored_{tid.lower()}")
        authored.update(module.LESSONS)
    return authored


def _segment_groups(segments):
    """Groups consecutive LINE_SEGMENTS that share endpoints into polylines."""
    groups = []
    for s in segments:
        a, b = (s["x1"], s["y1"]), (s["x2"], s["y2"])
        if groups and groups[-1][-1] == a:
            groups[-1].append(b)
        else:
            groups.append([a, b])
    return groups


def demo_from_spec(lesson_id: str, spec: dict, labels: list) -> dict:
    """Traces the guided-exercise target so the demo shows exactly what the learner practises."""
    t = spec["targetType"]
    paths = []
    if t == "LINE_SEGMENTS":
        for group in _segment_groups(spec["segments"]):
            pts = [group[0]]
            for a, b in zip(group, group[1:]):
                pts += geo.lerp_pts(a, b, 8)[1:]
            paths.append(pts)
    elif t == "CURVE_PATH":
        for c in spec["curves"]:
            ctrl = [(p["x"], p["y"]) for p in c]
            paths.append(geo.quad(*ctrl, n=24) if len(ctrl) == 3 else geo.cubic(*ctrl, n=28))
    elif t in ("CIRCLE", "ELLIPSE"):
        paths.append(geo.ellipse_pts(spec["cx"], spec["cy"], spec["rx"], spec["ry"], spec.get("rotationDeg", 0), 52, -90, 375))
    elif t == "PRESSURE_RAMP":
        paths.append(geo.lerp_pts((spec["start"]["x"], spec["start"]["y"]), (spec["end"]["x"], spec["end"]["y"]), 20))
    elif t == "COLOR_REGIONS":
        # Paints each region with its example colour, the way a learner fills it with the practice marker.
        brush = spec.get("brushPx", 40)
        colour_paths, region_labels = [], []
        for r in spec["regions"]:
            poly = list(zip(r["polygon"][0::2], r["polygon"][1::2]))
            fills = color_eval.zigzag_fill(poly, brush, contains=color_eval.region_contains(r))
            colour_paths += [(path, r["example"], brush) for path in fills]
            region_labels += [f"{r['labelKo']} 칠하기"] * len(fills)
        paths = [p for p, _, _ in colour_paths]
        labels = region_labels  # one label per stroke, named after the region it paints
    else:
        raise ValueError(f"{lesson_id}: no demo tracer for {t}")

    if len(labels) == 1 and "{n}" in labels[0]:
        labels = [labels[0].replace("{n}", str(i + 1)) for i in range(len(paths))]
    if len(labels) != len(paths):
        raise ValueError(f"{lesson_id}: {len(paths)} demo strokes but {len(labels)} labels")
    strokes, t0 = [], 0
    for i, (label, pts) in enumerate(zip(labels, paths)):
        stroke = {"labelKo": label, "points": geo.demo_points(pts, t0)}
        if t == "COLOR_REGIONS":
            stroke["color"], stroke["widthPx"] = colour_paths[i][1], colour_paths[i][2]
        strokes.append(stroke)
        t0 += len(pts) * 28 + 300
    return {"assetId": f"{lesson_id}-demo", "lessonId": lesson_id, "canvasSize": 1080, "strokes": strokes}


def authored_exercise(a: dict, kind: str, default_policy: str):
    """Returns (spec, policy, guide level) for an authored G/I exercise."""
    ex = a[kind]
    spec = dict(ex["spec"])
    if "keyPoints" in ex:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in ex["keyPoints"]]
    policy = ex.get("policy", default_policy)
    guide = ex.get("guide", "FULL" if kind == "G" else "NONE")
    if policy == "RUBRIC_ONLY" and not spec.get("checklistKo"):
        raise ValueError("rubric exercise needs an exercise-specific checklistKo")
    if spec.get("targetType") == "COLOR_REGIONS":
        check_color_spec(spec)
    return spec, policy, guide


def check_color_spec(spec: dict):
    """A colour exercise must be satisfiable: painting every region with its example answer scores >= 95,
    and with free colour off, every example must be in the palette the learner can pick from."""
    brush = spec.get("brushPx", 40)
    strokes = []
    free = spec.get("freeColor", not spec.get("palette"))
    for r in spec["regions"]:
        # With free colour every region needs its own colour rule: relations alone let e.g. a grey stand
        # in for the "dark blue sky" an instruction asks for.
        if free and not any(k in r for k in ("hue", "saturation", "lightness", "matchColor")):
            raise ValueError(f"colour region {r['id']} has no colour rule of its own in a free-colour exercise")
        if "example" not in r:
            raise ValueError(f"colour region {r['id']} needs an example answer colour")
        poly = list(zip(r["polygon"][0::2], r["polygon"][1::2]))
        strokes += [{"points": path, "size": brush, "hex": r["example"]}
                    for path in color_eval.zigzag_fill(poly, brush, contains=color_eval.region_contains(r))]
        if not spec.get("freeColor", not spec.get("palette")) and r["example"].upper() not in [c.upper() for c in spec["palette"]]:
            raise ValueError(f"colour region {r['id']}: example {r['example']} is not in the palette")
    # Regions must not overlap: a sample inside two regions would be scored for both, so painting one
    # region correctly could spoil the other (e.g. a mountain range painted over the one behind it).
    polys = {r["id"]: list(zip(r["polygon"][0::2], r["polygon"][1::2])) for r in spec["regions"]}
    tests = {r["id"]: color_eval.region_contains(r) for r in spec["regions"]}
    for rid, pa in polys.items():
        xs, ys = [p[0] for p in pa], [p[1] for p in pa]
        inside = shared = 0
        for x in range(int(min(xs)), int(max(xs)), 12):
            for y in range(int(min(ys)), int(max(ys)), 12):
                if tests[rid](x, y):
                    inside += 1
                    shared += any(t(x, y) for other, t in tests.items() if other != rid)
        if inside and shared / inside > 0.01:
            raise ValueError(f"colour region {rid} overlaps another region ({shared / inside:.0%})")
    score, details = color_eval.evaluate(spec, strokes)
    if score < 95:
        raise ValueError(f"colour exercise answer scores only {score}: {details}")


def authored_diagrams(lesson_id: str, a: dict) -> list:
    out = []
    for i, (caption, prims) in enumerate(a["steps"], start=1):
        out.append({"assetId": f"{lesson_id}-step{i}", "lessonId": lesson_id, "kind": f"STEP_{i}",
                    "captionKo": caption, "primitives": prims})
    caption, prims = a["mistake"]
    out.append({"assetId": f"{lesson_id}-mistake1", "lessonId": lesson_id, "kind": "MISTAKE",
                "captionKo": caption, "primitives": prims})
    return out


def sha256_json(obj) -> str:
    raw = json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(raw).hexdigest()


def main():
    tracks = parse_curriculum_md()
    authored = load_authored()
    assert len(tracks) == 20, f"Expected 20 tracks, got {len(tracks)}"

    lessons = []
    exercises = []
    skills = []
    demos = []
    diagrams = []
    assets_manifest = []

    for track in tracks:
        tid = track["trackId"]
        tname, tcat, tdesc, eval_policy = TRACK_META[tid]
        assert len(track["lessons"]) == 15, f"Track {tid} expected 15 lessons, got {len(track['lessons'])}"

        # Track core skill
        track_skill_id = f"SKILL-{tid}"
        skills.append({
            "id": track_skill_id,
            "name": f"{tname} 핵심 역량",
            "category": tcat,
            "description": tdesc,
        })

        g_prefix, g_goal = GUIDED_DESIGN[tid]
        i_desc, i_criteria = INDEPENDENT_DESIGN[tid]

        for order_idx, (lesson_id, title) in enumerate(track["lessons"], start=1):
            a = authored.get(lesson_id)
            lesson_skill_id = f"SKILL-{lesson_id}"
            skills.append({
                "id": lesson_skill_id,
                "name": title,
                "category": tname,
                "description": a["skill"] if a else f"[{tname}] {title} 단원의 핵심 원리를 이해하고 실제 드로잉에 적용하는 역량입니다.",
            })

            prereq_lessons = []
            if order_idx > 1:
                prereq_lessons.append(f"{tid}-{order_idx - 1:02d}")
            else:
                for pt in track["prereqTracks"]:
                    prereq_lessons.append(f"{pt}-15")

            diff = difficulty_for_order(order_idx)
            est_min = 45 if order_idx == 15 else (10 if order_idx <= 5 else (15 if order_idx <= 10 else 20))

            step_ids = [f"{lesson_id}-step1", f"{lesson_id}-step2", f"{lesson_id}-step3"]
            mistake_ids = [f"{lesson_id}-mistake1"]
            demo_id = f"{lesson_id}-demo"

            theory_md = (
                f"### {lesson_id} {title} — 핵심 원리\n"
                f"{tdesc}\n\n"
                f"**학습 목표**: '{title}'의 구조를 3단계로 분해해 관찰하고, 가이드 실습({lesson_id}-G)에서 원리를 확인한 뒤 "
                f"독립 실습({lesson_id}-I)에서 새로운 조건으로 응용합니다.\n\n"
                f"**단계별 포인트**\n"
                f"1. 전체 기준축과 큰 실루엣/영역을 먼저 설정합니다.\n"
                f"2. '{title}'에 해당하는 핵심 비례·입체·명암 관계를 정확히 연결합니다.\n"
                f"3. 흔한 실수(세부 집착, 기준축 이탈)를 점검하며 최종 선과 면을 정리합니다."
            )

            if a:
                theory_md = a["theory"]
                est_min = a["minutes"]
            lessons.append({
                "id": lesson_id,
                "trackId": tid,
                "orderIndex": order_idx,
                "title": title,
                "summary": a["summary"] if a else f"{tname} 트랙 {order_idx}단원: {title}의 핵심 원리를 익히고 가이드·독립 응용 실습을 수행합니다.",
                "difficulty": diff,
                "estimatedMinutes": est_min,
                "skillIds": [track_skill_id, lesson_skill_id],
                "prerequisiteLessonIds": prereq_lessons,
                "theoryMarkdown": theory_md,
                "whyItMatters": a["why"] if a else f"'{title}'은(는) {tname} 영역에서 형태 설득력과 화면 완성도를 결정짓는 필수 기초로, 이후 상위 응용 작품 제작의 토대가 됩니다.",
                "reviewPrompt": a["review"] if a else f"오늘 연습한 '{title}'에서 가장 흔들렸던 기준선이나 비례 지점은 어디였나요? 복습 시 가이드 없이 3분 안에 핵심 구조만 다시 잡아보세요.",
                "stepDiagramAssetIds": step_ids,
                "mistakeDiagramAssetIds": mistake_ids,
                "demoStrokeAssetId": demo_id,
                "tags": [tid, tname, tcat, diff],
            })

            # Guided exercise (G)
            g_id = f"{lesson_id}-G"
            if a:
                g_spec, g_policy, g_guide = authored_exercise(a, "G", eval_policy)
            else:
                g_spec, g_policy, g_guide = build_guide_spec(tid, lesson_id, order_idx, "G"), eval_policy, "FULL"
            exercises.append({
                "id": g_id,
                "lessonId": lesson_id,
                "kind": "GUIDED",
                "title": f"{title} — 가이드 원리 실습",
                "instructions": a["G"]["instructions"] if a else f"[{title}] {g_prefix} 핵심 구조를 완성하며 {g_goal}하세요. (추천 가이드: 전체 보조선)",
                "defaultGuideLevel": g_guide,
                "guideSpecJson": json.dumps(g_spec, ensure_ascii=False),
                "referenceAssetIds": step_ids + mistake_ids,
                "demoStrokeAssetId": demo_id,
                "evaluationPolicy": g_policy,
                "targetSkillIds": [lesson_skill_id],
            })

            # Independent application exercise (I) — distinct conditions from G!
            i_id = f"{lesson_id}-I"
            if a:
                i_spec, i_policy, i_guide = authored_exercise(a, "I", eval_policy)
            else:
                i_spec, i_policy, i_guide = build_guide_spec(tid, lesson_id, order_idx, "I"), eval_policy, "NONE"
            exercises.append({
                "id": i_id,
                "lessonId": lesson_id,
                "kind": "INDEPENDENT",
                "title": f"{title} — 조건 변형 독립 응용",
                "instructions": a["I"]["instructions"] if a else f"[{title} 독립 응용] {i_desc} 점검 기준: {i_criteria}.",
                "defaultGuideLevel": i_guide,
                "guideSpecJson": json.dumps(i_spec, ensure_ascii=False),
                "referenceAssetIds": mistake_ids,
                "demoStrokeAssetId": demo_id,
                "evaluationPolicy": i_policy,
                "targetSkillIds": [lesson_skill_id, track_skill_id],
            })

            # Visual assets (demo + 3 step diagrams + 1 mistake diagram)
            demo_obj = demo_from_spec(lesson_id, g_spec, a["demo"]) if a else build_demo_strokes(tid, lesson_id, order_idx)
            demos.append(demo_obj)
            assets_manifest.append({
                "assetId": demo_id,
                "type": "VECTOR_STROKE_DEMO",
                "path": "curriculum/demos.json",
                "sha256": sha256_json(demo_obj),
                "author": "Artium Project (Original)",
                "sourceUrl": "https://github.com/pashkite/art",
                "license": "Artium Original (MIT)",
                "modificationNote": "Original parametric vector stroke demonstration created for Artium v1.0.0",
            })

            lesson_diagrams = authored_diagrams(lesson_id, a) if a else build_diagrams_for_lesson(lesson_id, tid, title, order_idx)
            for diag in lesson_diagrams:
                diagrams.append(diag)
                assets_manifest.append({
                    "assetId": diag["assetId"],
                    "type": "VECTOR_DIAGRAM",
                    "path": "curriculum/diagrams.json",
                    "sha256": sha256_json(diag),
                    "author": "Artium Project (Original)",
                    "sourceUrl": "https://github.com/pashkite/art",
                    "license": "Artium Original (MIT)",
                    "modificationNote": "Original parametric vector step/mistake diagram created for Artium v1.0.0",
                })

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    (OUT_DIR / "lessons.json").write_text(json.dumps(lessons, ensure_ascii=False, indent=2), encoding="utf-8")
    (OUT_DIR / "exercises.json").write_text(json.dumps(exercises, ensure_ascii=False, indent=2), encoding="utf-8")
    (OUT_DIR / "skills.json").write_text(json.dumps(skills, ensure_ascii=False, indent=2), encoding="utf-8")
    (OUT_DIR / "demos.json").write_text(json.dumps(demos, ensure_ascii=False, indent=2), encoding="utf-8")
    (OUT_DIR / "diagrams.json").write_text(json.dumps(diagrams, ensure_ascii=False, indent=2), encoding="utf-8")
    (OUT_DIR / "assets_manifest.json").write_text(json.dumps(assets_manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"Generated {len(lessons)} lessons, {len(exercises)} exercises, {len(skills)} skills, {len(demos)} demos, {len(diagrams)} diagrams, {len(assets_manifest)} manifest entries.")


if __name__ == "__main__":
    main()
