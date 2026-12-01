"""Authored content for track F05 (빛과 명암).

The practice canvas records lines, so the objective targets here are the *boundaries* that light
defines and that can be computed exactly (light3d.py): terminators, shadow-side faces, cast-shadow
outlines, contact-shadow and reflected-light edges, highlight positions, penumbra edges, and value
steps expressed as hatching density. How dark the learner then fills each area is self-checked.
Exercise space 1080x1080, diagram space 800x640.
"""

import math

import light3d as L
import solid3d as s3
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, flat, hatch_in_box, line, poly, rect, segments_of
from solid3d import Camera

R = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731
LA = L.light_dir(200, 40)  # upper-left, slightly behind: front faces in shadow, shadows fall toward the viewer


def cam(cx=540, cy=600, scale=300, yaw=30, pitch=25):
    return Camera(yaw, pitch, scale, cx, cy)


def dcam(scale=190, cy=380):
    return Camera(30, 25, scale, 400, cy)


def _affine(groups, box):
    """One uniform scale (never enlarging) + translation that brings every polyline in `groups` inside `box`.
    Projections here are orthographic, so this keeps every terminator/shadow relation exact."""
    xs = [x for g in groups for x, _ in g]
    ys = [y for g in groups for _, y in g]
    if not xs:
        return lambda x, y: (x, y)
    x1, y1, x2, y2 = box
    if min(xs) >= x1 and max(xs) <= x2 and min(ys) >= y1 and max(ys) <= y2:
        return lambda x, y: (x, y)
    s = min(1.0, (x2 - x1) / max(max(xs) - min(xs), 1e-9), (y2 - y1) / max(max(ys) - min(ys), 1e-9))
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    bx, by = (x1 + x2) / 2, (y1 + y2) / 2
    return lambda x, y: (bx + (x - cx) * s, by + (y - cy) * s)


def _spec(target, reference, tol=24.0, key_points=None):
    target = [p for p in target if len(p) >= 2]
    reference = [p for p in reference if len(p) >= 2]
    f = _affine(target + reference, (60, 60, 1020, 1020))
    target = [[f(*q) for q in p] for p in target]
    reference = [[f(*q) for q in p] for p in reference]
    key_points = [f(*q) for q in key_points] if key_points else None
    spec = {"targetType": "LINE_SEGMENTS", "segments": segments_of([R(p) for p in target]), "tolerancePx": tol,
            "reference": [flat(p) for p in reference]}
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return spec


def _rubric(checklist):
    return {"targetType": "RUBRIC_COMPOSITION", "checklistKo": list(checklist)}


def P(polys, color=INK, width=3, dashed=False):
    return [poly(p, color, width, dashed) for p in polys if len(p) >= 2]


def edges(solids, c):
    return s3.scene_lines(list(solids), c)


def light_arrow(light, c, at=(0.0, 0.9, 0.0), length=1.1):
    a = c.project(tuple(at[i] + light[i] * (length + 0.6) for i in range(3)))
    b = c.project(tuple(at[i] + light[i] * 0.6 for i in range(3)))
    ang = math.atan2(b[1] - a[1], b[0] - a[0])
    head = [(b[0] + 22 * math.cos(ang + s), b[1] + 22 * math.sin(ang + s)) for s in (2.6, -2.6)]
    return [[a, b], [head[0], b, head[1]]]


def ground_loop(points_xz, c, blockers):
    pts = [(x, 0.0, z) for x, z in points_xz] + [(points_xz[0][0], 0.0, points_xz[0][1])]
    dense = L._densify3(pts)
    outlines = [(o, s3._in_poly(s3.outline(o, c))) for o in blockers]
    pts2, keep = [], []
    for p in dense:
        p2 = c.project(p)
        hidden = any(inside(*p2) and c.nearness(o.center()) > c.nearness(p) for o, inside in outlines)
        pts2.append(p2)
        keep.append(not hidden)
    return L._runs(pts2, keep)


def sphere(r, x=0.0, z=0.0):
    return s3.sphere(r).moved(x, r, z)


def box(w, h, d, x=0.0, z=0.0, rot=0.0):
    return s3.box(w, h, d).rotated_y(rot).moved(x, h / 2, z)


def cyl(r, h, x=0.0, z=0.0):
    return s3.cylinder(r, h).moved(x, h / 2, z)


def cone(r, h, x=0.0, z=0.0):
    return s3.cone(r, h).moved(x, h / 2, z)


LESSONS = {}

# F05-01 명도 5단계 ----------------------------------------------------------------------
_boxes01 = [(130 + i * 170, 430, 280 + i * 170, 650) for i in range(5)]
_spacing01 = [None, 46, 28, 16, 16]
_g01 = []
for i, (x1, y1, x2, y2) in enumerate(_boxes01):
    if _spacing01[i]:
        _g01 += [[(s["x1"], s["y1"]), (s["x2"], s["y2"])] for s in hatch_in_box(x1, y1, x2, y2, -45, _spacing01[i])]
    if i == 4:
        _g01 += [[(s["x1"], s["y1"]), (s["x2"], s["y2"])] for s in hatch_in_box(x1, y1, x2, y2, 45, 16)]
_boxes01i = [(440, 110 + i * 175, 640, 265 + i * 175) for i in range(5)]
_i01 = []
for i, (x1, y1, x2, y2) in enumerate(_boxes01i):
    sp = [14, 14, 24, 40, None][i]
    if sp:
        _i01 += [[(s["x1"], s["y1"]), (s["x2"], s["y2"])] for s in hatch_in_box(x1, y1, x2, y2, 90, sp)]
    if i == 0:
        _i01 += [[(s["x1"], s["y1"]), (s["x2"], s["y2"])] for s in hatch_in_box(x1, y1, x2, y2, 0, 14)]


def _rect_poly(b):
    x1, y1, x2, y2 = b
    return [(x1, y1), (x2, y1), (x2, y2), (x1, y2), (x1, y1)]


def _d01(spacings, cross=False):
    out = []
    for i, sp in enumerate(spacings):
        x1, y1 = 70 + i * 135, 240
        out.append(rect(x1, y1, x1 + 120, y1 + 160, GUIDE, 2))
        if sp:
            out += [line(s["x1"], s["y1"], s["x2"], s["y2"], INK, 2) for s in hatch_in_box(x1, y1, x1 + 120, y1 + 160, -45, sp)]
        if cross and i == 4:
            out += [line(s["x1"], s["y1"], s["x2"], s["y2"], INK, 2) for s in hatch_in_box(x1, y1, x1 + 120, y1 + 160, 45, sp)]
    return out


LESSONS["F05-01"] = {
    "summary": "가장 밝은 흰색부터 가장 어두운 검정까지를 다섯 단계로 나누고, 해칭 간격으로 각 단계를 구분해 표현합니다.",
    "skill": "명도를 5단계로 구분하고 해칭 간격·겹침으로 각 단계를 일관되게 표현하는 능력",
    "minutes": 15,
    "theory": (
        "### 명도 5단계 — 밝기의 사다리\n"
        "명암은 **밝기(명도)의 차이**입니다. 색이 없어도 밝기만으로 입체와 공간을 표현할 수 있습니다. 처음에는 밝기를 무한히 많이 보지 말고, "
        "**다섯 단계**로 단순화해 구분하는 연습을 합니다.\n\n"
        "**다섯 단계**\n"
        "1. 하이라이트(종이의 흰색)\n"
        "2. 밝은 면(빛을 받는 면)\n"
        "3. 중간 면(빛을 비스듬히 받는 면)\n"
        "4. 어두운 면(그림자 쪽 면)\n"
        "5. 가장 어두운 곳(접촉 그림자, 깊은 틈)\n\n"
        "**해칭으로 단계 만들기**: 펜이나 디지털 펜 한 가지 굵기로도 **선 간격**을 좁힐수록 어둡게 보입니다. 가장 어두운 단계는 다른 방향의 해칭을 겹쳐(크로스해칭) 만듭니다.\n\n"
        "**점검**: 이웃한 두 칸의 밝기 차이가 비슷한가(어느 두 칸만 비슷하거나 갑자기 튀지 않는가)? 실눈으로 봤을 때 다섯 칸이 모두 구분되는가?\n\n"
        "**평가 안내**: 자동 평가는 해칭선의 위치와 간격(편차·길이)을 봅니다. 실제로 몇 단계로 보이는지는 실눈 체크로 확인하세요."
    ),
    "why": "모든 명암 작업은 '이 면은 몇 단계인가'를 정하는 일입니다. 다섯 단계를 안정적으로 만들 수 있어야 구·상자·인물의 명암이 무너지지 않습니다.",
    "review": "연필이나 디지털 펜으로 5칸 명도표를 만들고, 실눈으로 봤을 때 다섯 칸이 모두 구분되는지 확인하세요. 구분이 안 되는 두 칸이 있다면 간격을 조정합니다.",
    "steps": [
        ("1단계: 같은 크기의 칸 다섯 개를 나란히 만들고, 왼쪽 끝은 흰색(빈 칸)으로 둡니다.", _d01([None] * 5)),
        ("2단계: 오른쪽으로 갈수록 해칭 간격을 일정한 비율로 좁힙니다.", _d01([None, 30, 20, 12, None])),
        ("3단계: 가장 어두운 칸은 다른 방향의 해칭을 겹쳐 완성합니다(크로스해칭).", _d01([None, 30, 20, 12, 12], cross=True)),
    ],
    "mistake": ("흔한 실수: 2·3단계 간격이 비슷하고 4·5단계가 갑자기 어두워져 단계가 고르게 나뉘지 않은 명도표",
                [rect(70 + i * 135, 240, 190 + i * 135, 400, GUIDE, 2) for i in range(5)]
                + [line(s["x1"], s["y1"], s["x2"], s["y2"], WRONG, 2) for i, sp in enumerate([None, 22, 20, 6, 5]) if sp
                   for s in hatch_in_box(70 + i * 135, 240, 190 + i * 135, 400, -45, sp)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 칸 다섯 개에 왼쪽(흰색)부터 오른쪽(가장 어두움)까지 명도 5단계를 해칭으로 만드세요: 1칸 비움 → 2칸 넓은 간격 → 3칸 중간 → 4칸 좁은 간격 → 5칸 좁은 간격 + 반대 방향 겹침. 자동 평가: 해칭선 위치·간격 편차와 길이 충족률(실제 명도 구분은 실눈으로 자가 확인).",
        "spec": _spec(_g01, [_rect_poly(b) for b in _boxes01], tol=12.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 세로로 쌓인 다섯 칸에 위가 가장 어둡고 아래가 흰색이 되도록 수직 해칭으로 명도 5단계를 만드세요(맨 위 칸은 수평 해칭을 겹침). 자동 평가: 해칭선 위치·간격 편차와 길이 충족률.",
        "spec": _spec(_i01, [_rect_poly(b) for b in _boxes01i], tol=12.0),
    },
    "demo": ["해칭 {n}"],
}

# F05-02 빛 방향 ------------------------------------------------------------------------
_c02 = cam(cy=640, scale=230)
_bx02 = [box(1.2, 1.0, 1.0, -1.5, 0.3), box(0.8, 1.6, 0.8, 0.2, -0.6), box(1.4, 0.6, 1.2, 1.5, 0.8)]
_L02i = L.light_dir(20, 35)
_d02 = dcam(150, 400)

LESSONS["F05-02"] = {
    "summary": "빛이 어느 방향에서 오는지 정하면 각 면이 빛을 향하는지 등지는지가 정해집니다. 같은 빛 아래 여러 상자의 그림자 면을 일관되게 찾습니다.",
    "skill": "빛의 방향에서 각 면의 밝음·어두움을 일관되게 판단하는 능력",
    "minutes": 15,
    "theory": (
        "### 빛 방향 — 면이 빛을 향하는가\n"
        "명암의 첫 질문은 '빛이 어디서 오는가'입니다. 빛 방향이 정해지면 각 면의 밝기는 **그 면이 빛을 얼마나 정면으로 향하는가**로 결정됩니다.\n\n"
        "- 빛을 정면으로 받는 면: 가장 밝음\n"
        "- 빛을 비스듬히 받는 면: 중간\n"
        "- 빛을 **등지는** 면: 그림자 쪽(어두움)\n\n"
        "**한 장면 한 빛**: 같은 장면의 모든 물체는 같은 빛을 받습니다. 왼쪽 상자의 오른쪽 면이 어둡다면, 다른 상자들의 오른쪽 면도 어두워야 합니다. "
        "물체마다 빛 방향이 다르면 장면이 콜라주처럼 보입니다.\n\n"
        "**순서**: ① 빛 방향 화살표를 그린다 → ② 각 면이 화살표 쪽을 향하는지 판단한다 → ③ 등진 면을 먼저 표시한다 → ④ 나머지를 밝은 면·중간 면으로 나눈다.\n\n"
        "**점검**: 모든 상자에서 같은 방향의 면이 같은 밝기 단계인가?"
    ),
    "why": "빛 방향의 일관성은 명암에서 가장 먼저 보이는 오류입니다. 인물·배경·소품이 같은 빛 아래 있어야 한 장면으로 읽힙니다.",
    "review": "방의 창문 쪽을 빛 방향으로 정하고, 책상 위 물건 세 개의 어두운 면을 찾아 표시해 보세요. 모두 같은 쪽인지 확인합니다.",
    "steps": [
        ("1단계: 빛 방향 화살표를 정합니다(왼쪽 위 뒤에서 오는 빛).", P(edges(_bx02, _d02), INK, 3) + P(light_arrow(LA, _d02, (-0.5, 1.4, 0)), ACCENT, 3)),
        ("2단계: 각 면이 빛을 향하는지 등지는지 판단합니다. 빛을 등진 면이 그림자 쪽입니다.",
         P(edges(_bx02, _d02), GUIDE, 2) + P(light_arrow(LA, _d02, (-0.5, 1.4, 0)), ACCENT, 3) + P([f for b in _bx02 for f in L.shadow_faces(b, LA, _d02)], GOOD, 3)),
        ("3단계: 같은 빛이므로 모든 상자에서 같은 방향의 면이 어둡습니다.",
         P(edges(_bx02, _d02), INK, 3) + P([f for b in _bx02 for f in L.shadow_faces(b, LA, _d02)], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 상자마다 다른 면을 어둡게 칠해 빛이 여러 방향에서 오는 것처럼 보이는 예",
                P(edges(_bx02, _d02), GUIDE, 2) + P(L.shadow_faces(_bx02[0], LA, _d02) + L.shadow_faces(_bx02[1], _L02i, _d02)
                                                    + L.shadow_faces(_bx02[2], L.light_dir(90, 30), _d02), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 화살표 방향(왼쪽 위 뒤)에서 빛이 옵니다. 상자 세 개에서 빛을 등진(그림자 쪽) 면의 윤곽을 모두 그리세요. 그린 뒤 그 면들을 어둡게 칠해도 됩니다. 자동 평가: 그림자 면 윤곽 편차와 길이 충족률.",
        "spec": _spec([f for b in _bx02 for f in L.shadow_faces(b, LA, _c02)], edges(_bx02, _c02) + light_arrow(LA, _c02, (-0.5, 1.4, 0))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 앞에서 올 때(회색 화살표) 같은 상자 세 개의 그림자 쪽 면 윤곽을 그리세요. 자동 평가: 그림자 면 윤곽 편차와 길이 충족률.",
        "spec": _spec([f for b in _bx02 for f in L.shadow_faces(b, _L02i, _c02)], edges(_bx02, _c02) + light_arrow(_L02i, _c02, (0.5, 1.4, 0))),
    },
    "demo": ["그림자 면 {n}"],
}


# helpers for single-object lessons ------------------------------------------------------
def _one(obj, term_fn, light, c, extra=()):
    target = term_fn(light, c) + L.cast_shadow(obj, light, c)
    ref = edges([obj], c) + light_arrow(light, c, (0, 1.4, 0))
    return target, ref


# F05-03 구의 명암 ----------------------------------------------------------------------
_c03 = cam(cy=640, scale=330)
_sp03 = sphere(0.85)
_term03 = lambda lt, c: L.sphere_terminator((0, 0.85, 0), 0.85, lt, c)  # noqa: E731
_L03i = L.light_dir(330, 30)
_d03 = dcam(210, 410)

LESSONS["F05-03"] = {
    "summary": "구의 명암은 빛과 직각인 명암 경계(터미네이터)를 기준으로 밝은 쪽과 어두운 쪽으로 나뉩니다. 경계선과 바닥 그림자 윤곽을 정확히 잡습니다.",
    "skill": "빛 방향에 맞는 구의 명암 경계와 투영 그림자를 정확히 잡는 능력",
    "minutes": 20,
    "theory": (
        "### 구의 명암 — 경계선이 먼저다\n"
        "구에 빛이 비치면 표면은 빛을 향한 쪽(밝음)과 등진 쪽(어두움)으로 나뉩니다. 그 경계를 **명암 경계(터미네이터)**라고 합니다. "
        "구의 명암 경계는 빛 방향과 **직각인 큰 원**이며, 비스듬히 보면 타원의 일부로 보입니다(F03-03의 중심 단면과 같은 원리).\n\n"
        "**구의 다섯 단계**: 하이라이트 → 밝은 면 → 중간 → (명암 경계) → 어두운 면(가장자리 쪽에 반사광) → 바닥의 투영 그림자와 접촉 그림자.\n\n"
        "**순서**\n"
        "1. 빛 방향을 정하고, 구 중심을 지나 빛과 직각인 단면을 상상합니다.\n"
        "2. 그 단면의 보이는 부분이 명암 경계입니다. 빛이 옆에서 올수록 경계가 구 가운데로, 뒤에서 올수록 우리 쪽으로 넓어집니다.\n"
        "3. 바닥에는 구의 그림자가 **빛 반대 방향으로 늘어난 타원**으로 떨어집니다. 빛이 낮을수록 길어집니다.\n\n"
        "**점검**: 명암 경계 양 끝이 구의 외곽에 닿는가? 바닥 그림자가 빛 반대쪽으로 늘어났는가? 그림자가 구에 붙어서 시작하는가(구는 바닥에 닿아 있음)?"
    ),
    "why": "구는 모든 둥근 형태(머리, 과일, 근육 덩어리)의 명암 기준입니다. 명암 경계를 정확히 잡으면 칠하기 전부터 입체가 섭니다.",
    "review": "공이나 귤을 스탠드 아래 두고, 명암 경계와 바닥 그림자 윤곽만 선으로 그려 보세요. 스탠드를 옮기면 경계가 어떻게 움직이는지 비교합니다.",
    "steps": [
        ("1단계: 빛 방향과 구의 외곽을 정합니다.", P(edges([_sp03], _d03), INK, 3) + P(light_arrow(LA, _d03, (0, 1.4, 0)), ACCENT, 3)),
        ("2단계: 빛과 직각인 단면이 명암 경계입니다. 보이는 부분을 그립니다.", P(edges([_sp03], _d03), GUIDE, 2) + P(_term03(LA, _d03), GOOD, 4)),
        ("3단계: 바닥에 빛 반대쪽으로 늘어난 그림자 윤곽을 그리고, 경계 너머를 어둡게 칠합니다.",
         P(edges([_sp03], _d03), INK, 3) + P(_term03(LA, _d03), INK, 3) + P(L.cast_shadow(_sp03, LA, _d03), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 명암 경계를 빛 방향과 상관없이 구 오른쪽 아래에 초승달처럼 그리고, 그림자를 빛 쪽으로 그린 예",
                P(edges([_sp03], _d03), GUIDE, 2) + P(_term03(L.light_dir(120, 60), _d03), WRONG, 3)
                + P(L.cast_shadow(_sp03, L.light_dir(20, 40), _d03), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 화살표 방향(왼쪽 위 뒤)의 빛을 받는 구에 명암 경계(보이는 부분)와 바닥의 투영 그림자 윤곽을 그리세요. 그린 뒤 어두운 쪽을 칠해도 됩니다. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_sp03, _term03, LA, _c03)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤 낮은 곳(30°)에서 빛이 올 때 같은 구의 명암 경계와 투영 그림자를 그리세요. 빛이 낮아 그림자가 길게 앞쪽으로 늘어납니다. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_sp03, _term03, _L03i, _c03)),
    },
    "demo": ["명암 경계", "투영 그림자"],
}

# F05-04 상자의 명암 --------------------------------------------------------------------
_c04 = cam(cy=640, scale=280)
_bx04 = box(1.4, 1.1, 1.2)
_L04i = L.light_dir(-20, 50)
_bx04i = box(0.8, 1.8, 0.8)
_d04 = dcam(180, 410)

LESSONS["F05-04"] = {
    "summary": "상자는 면마다 밝기가 한 단계로 정해집니다. 빛을 등진 면의 윤곽과, 상자 모서리에서 뻗는 투영 그림자를 정확히 그립니다.",
    "skill": "상자 면의 명도 단계와 모서리에서 출발하는 투영 그림자를 정확히 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 상자의 명암 — 면마다 한 단계\n"
        "평평한 면은 어느 곳이나 빛과 이루는 각이 같으므로, 상자의 각 면은 **하나의 명도**로 칠합니다(같은 면 안의 미세한 변화는 반사광 때문).\n\n"
        "**세 면, 세 단계**: 위에서 빛이 오면 보통 윗면이 가장 밝고, 빛을 비스듬히 받는 면이 중간, 빛을 등진 면이 어둡습니다.\n\n"
        "**투영 그림자 만들기**\n"
        "1. 빛을 등진 면과 밝은 면의 경계 모서리(명암 경계 모서리)를 찾습니다.\n"
        "2. 그 모서리의 위쪽 꼭짓점에서 빛 방향을 따라 바닥까지 선을 내려 그림자 꼭짓점을 찾습니다.\n"
        "3. 그림자 꼭짓점들을 이으면 그림자 윤곽입니다. 상자의 바닥 모서리에서 시작하고, 수직 모서리의 그림자는 빛의 수평 방향과 평행합니다.\n\n"
        "**점검**: 그림자가 상자 바닥 모서리에 붙어서 시작하는가? 그림자 윤곽의 선들이 상자 윗면 모서리와 평행한가(바닥과 평행한 모서리는 그림자도 평행)?"
    ),
    "why": "건물, 가구, 책, 상자 모양 소품의 명암은 면 단위로 정리됩니다. 면마다 단계를 정하면 그림이 깔끔하고 단단해 보입니다.",
    "review": "책 한 권을 스탠드 아래 두고 세 면의 명도 단계를 정한 뒤, 모서리에서 그림자 꼭짓점을 찾아 그림자 윤곽을 그려 보세요.",
    "steps": [
        ("1단계: 빛 방향을 보고 빛을 등진 면(그림자 쪽)을 찾습니다.", P(edges([_bx04], _d04), INK, 3) + P(light_arrow(LA, _d04, (0, 1.6, 0)), ACCENT, 3)
         + P(L.shadow_faces(_bx04, LA, _d04), GOOD, 3)),
        ("2단계: 명암 경계 모서리의 꼭짓점에서 빛 방향을 따라 바닥의 그림자 꼭짓점을 찾습니다.",
         P(edges([_bx04], _d04), GUIDE, 2) + P([[_d04.project(v), _d04.project((v[0] - LA[0] * v[1] / LA[1], 0, v[2] - LA[2] * v[1] / LA[1]))]
                                             for v in _bx04.verts if v[1] > 0.5], GUIDE, 1, True)),
        ("3단계: 그림자 꼭짓점을 이어 그림자 윤곽을 완성하고, 면마다 한 단계로 칠합니다.",
         P(edges([_bx04], _d04), INK, 3) + P(L.shadow_faces(_bx04, LA, _d04), INK, 3) + P(L.cast_shadow(_bx04, LA, _d04), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 그림자를 상자에서 떨어뜨려 그리고, 그림자 윤곽이 상자 모서리와 평행하지 않은 예",
                P(edges([_bx04], _d04), GUIDE, 2) + [poly([(520, 520), (720, 470), (760, 560), (560, 600), (520, 520)], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 화살표 방향의 빛을 받는 상자에 그림자 쪽 면의 윤곽과 바닥 투영 그림자의 윤곽을 그리세요. 그림자는 상자 바닥 모서리에서 시작합니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(L.shadow_faces(_bx04, LA, _c04) + L.cast_shadow(_bx04, LA, _c04), edges([_bx04], _c04) + light_arrow(LA, _c04, (0, 1.6, 0))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤 높은 곳에서 빛을 받는 세로로 긴 상자에 그림자 면 윤곽과 투영 그림자 윤곽을 그리세요. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(L.shadow_faces(_bx04i, _L04i, _c04) + L.cast_shadow(_bx04i, _L04i, _c04), edges([_bx04i], _c04) + light_arrow(_L04i, _c04, (0, 2.2, 0))),
    },
    "demo": ["윤곽 {n}"],
}

# F05-05 원기둥의 명암 ------------------------------------------------------------------
_c05 = cam(cy=680, scale=300)
_cy05 = cyl(0.55, 1.6)
_term05 = lambda lt, c: L.cylinder_terminator((0, 0.8, 0), 0.55, 1.6, lt, c)  # noqa: E731
_L05i = L.light_dir(-25, 35)
_d05 = dcam(190, 430)

LESSONS["F05-05"] = {
    "summary": "원기둥의 명암은 세로 방향의 띠로 변합니다. 빛과 직각인 세로 명암 경계선과, 원기둥 바닥에서 뻗는 띠 모양 그림자를 그립니다.",
    "skill": "원기둥의 세로 명암 경계와 띠 모양 투영 그림자를 정확히 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 원기둥의 명암 — 세로 띠\n"
        "원기둥 옆면은 위아래 방향으로는 평평하고 둘레 방향으로만 휘어 있습니다. 그래서 명암이 **세로 띠** 모양으로 변합니다.\n\n"
        "- 빛을 정면으로 받는 세로 띠: 가장 밝음(하이라이트 띠)\n"
        "- 빛과 직각인 세로선: **명암 경계**\n"
        "- 경계 너머: 어두운 면, 가장자리 쪽에 반사광 띠\n\n"
        "**명암 경계 찾기**: 위에서 내려다본 원(윗면)을 떠올리고, 빛의 수평 방향과 **직각인 지름**의 양 끝을 찾습니다. 그 점에서 내려오는 세로선이 명암 경계입니다. "
        "보이는 쪽의 경계선만 그립니다.\n\n"
        "**그림자**: 원기둥의 그림자는 바닥 원 두 개(바닥과 윗면의 그림자)를 이은 **띠**입니다. 띠의 폭은 원기둥 지름과 같고, 빛이 낮을수록 길어집니다.\n\n"
        "**점검**: 명암 경계가 정확히 수직인가? 그림자 띠의 폭이 원기둥 지름과 같은가? 윗면은 빛을 받아 밝은가?"
    ),
    "why": "팔다리, 목, 나무줄기, 병, 기둥 등 원통형 형태의 명암은 세로 띠의 원리로 표현합니다.",
    "review": "컵이나 캔에 스탠드를 비추고 명암 경계선 위치를 표시해 보세요. 스탠드를 돌리면 경계선이 둘레를 따라 움직이는 것을 확인합니다.",
    "steps": [
        ("1단계: 윗면 원에서 빛의 수평 방향과 직각인 지름의 끝을 찾습니다.", P(edges([_cy05], _d05), INK, 3) + P(light_arrow(LA, _d05, (0, 1.9, 0)), ACCENT, 3)),
        ("2단계: 그 점에서 내려오는 세로선이 명암 경계입니다.", P(edges([_cy05], _d05), GUIDE, 2) + P(_term05(LA, _d05), GOOD, 4)),
        ("3단계: 원기둥 바닥에서 빛 반대쪽으로 지름 폭의 띠 그림자를 그립니다.",
         P(edges([_cy05], _d05), INK, 3) + P(_term05(LA, _d05), INK, 3) + P(L.cast_shadow(_cy05, LA, _d05), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 명암 경계를 원기둥 가장자리에 바짝 붙여 그리고, 그림자 띠 폭이 지름보다 좁아진 예",
                P(edges([_cy05], _d05), GUIDE, 2) + [line(_d05.project((0.5, 0, 0.2))[0], _d05.project((0.5, 0, 0.2))[1], _d05.project((0.5, 1.6, 0.2))[0], _d05.project((0.5, 1.6, 0.2))[1], WRONG, 3)]
                + [poly([_d05.project((0.1, 0, 0.3)), _d05.project((0.9, 0, 1.6)), _d05.project((1.1, 0, 1.4)), _d05.project((0.3, 0, 0.1))], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 화살표 방향의 빛을 받는 원기둥에 세로 명암 경계선(보이는 쪽)과 바닥의 띠 모양 그림자 윤곽을 그리세요. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_cy05, _term05, LA, _c05)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤 낮은 곳에서 빛이 올 때 원기둥의 명암 경계와 그림자 띠를 그리세요. 경계선이 왼쪽 앞으로 옮겨 갑니다. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_cy05, _term05, _L05i, _c05)),
    },
    "demo": ["명암 경계", "그림자 띠"],
}

# F05-06 원뿔의 명암 --------------------------------------------------------------------
_c06 = cam(cy=700, scale=300)
_co06 = cone(0.75, 1.7)
_term06 = lambda lt, c: L.cone_terminator((0, 0, 0), 0.75, 1.7, lt, c)  # noqa: E731
_L06i = L.light_dir(-10, 30)
_d06 = dcam(190, 440)

LESSONS["F05-06"] = {
    "summary": "원뿔의 명암 경계는 꼭짓점에서 바닥으로 내려오는 직선입니다. 꼭짓점의 그림자에서 바닥 원으로 이어지는 쐐기 모양 그림자와 함께 그립니다.",
    "skill": "원뿔의 방사형 명암 경계와 쐐기 모양 투영 그림자를 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 원뿔의 명암 — 꼭짓점에서 퍼지는 경계\n"
        "원뿔 옆면의 모든 직선은 꼭짓점에서 바닥으로 퍼집니다. 그래서 명암도 **꼭짓점에서 부채처럼 퍼지는** 띠로 변하고, 명암 경계는 꼭짓점과 바닥 원의 한 점을 잇는 직선입니다.\n\n"
        "**명암 경계의 위치**: 원기둥과 달리, 원뿔의 경계는 빛의 높이에 따라 바뀝니다. 빛이 높을수록 경사면이 빛을 많이 받아 경계가 **뒤쪽으로** 물러나고(밝은 면이 넓어짐), "
        "빛이 낮을수록 경계가 앞으로 나와 원기둥과 비슷해집니다.\n\n"
        "**그림자**: 꼭짓점의 그림자 점을 바닥에서 찾고(빛 방향을 따라 내림), 그 점에서 바닥 원에 **접하는 두 선**을 그으면 쐐기 모양 그림자가 됩니다(F03-05의 접선 원리).\n\n"
        "**점검**: 명암 경계가 꼭짓점에서 정확히 출발하는가? 그림자의 두 변이 바닥 원에 접하는가? 그림자 꼭짓점이 빛 반대쪽에 있는가?"
    ),
    "why": "고깔모자, 뿔, 나무 실루엣, 손가락 끝, 코의 경사면처럼 끝이 모이는 형태의 명암은 원뿔의 방사형 원리를 따릅니다.",
    "review": "종이로 원뿔을 말아 스탠드 아래 두고, 스탠드를 높이고 낮추며 명암 경계가 움직이는 방향을 관찰해 보세요.",
    "steps": [
        ("1단계: 빛 방향과 원뿔을 정합니다. 명암 경계는 꼭짓점에서 내려오는 직선입니다.", P(edges([_co06], _d06), INK, 3) + P(light_arrow(LA, _d06, (0, 1.9, 0)), ACCENT, 3)),
        ("2단계: 빛과 직각이 되는 옆면 선을 찾아 명암 경계를 긋습니다.", P(edges([_co06], _d06), GUIDE, 2) + P(_term06(LA, _d06), GOOD, 4)),
        ("3단계: 꼭짓점의 그림자 점에서 바닥 원에 접하는 두 선으로 쐐기 그림자를 그립니다.",
         P(edges([_co06], _d06), INK, 3) + P(_term06(LA, _d06), INK, 3) + P(L.cast_shadow(_co06, LA, _d06), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 명암 경계를 원기둥처럼 수직으로 긋고, 그림자를 바닥 원에서 떨어진 삼각형으로 그린 예",
                P(edges([_co06], _d06), GUIDE, 2) + [line(430, 230, 430, 470, WRONG, 3), poly([(470, 480), (640, 560), (520, 520), (470, 480)], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 화살표 방향의 빛을 받는 원뿔에 명암 경계(꼭짓점에서 내려오는 직선, 보이는 쪽)와 쐐기 모양 투영 그림자의 윤곽을 그리세요. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_co06, _term06, LA, _c06)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤 낮은 곳에서 빛이 올 때 원뿔의 명암 경계와 그림자를 그리세요. 빛이 낮아 그림자가 길고 경계가 앞쪽으로 나옵니다. 자동 평가: 경계·그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(*_one(_co06, _term06, _L06i, _c06)),
    },
    "demo": ["명암 경계 {n}"],
}

# F05-07 투영 그림자 --------------------------------------------------------------------
_c07 = cam(cy=620, scale=210)
_L07 = L.light_dir(205, 40)
_obj07 = [box(0.9, 0.9, 0.9, -1.8, -0.8), cyl(0.4, 1.3, 0.0, -0.2), box(0.15, 2.0, 0.15, 1.6, -0.9)]
_L07i = L.light_dir(35, 34)
_obj07i = [sphere(0.5, -1.4, 0.6), cone(0.5, 1.3, 0.2, 0.9), box(1.0, 0.7, 0.8, 1.8, 0.4)]
_d07 = dcam(140, 400)


def _shadows(objs, lt, c):
    out = []
    for o in objs:
        out += L.cast_shadow(o, lt, c, blockers=[b for b in objs if b is not o])
    return out


LESSONS["F05-07"] = {
    "summary": "빛 방향이 같으면 모든 그림자는 같은 방향으로 늘어납니다. 꼭짓점·윤곽점을 빛 방향으로 바닥에 내려 여러 물체의 그림자를 일관되게 만듭니다.",
    "skill": "같은 빛 아래 여러 물체의 투영 그림자를 방향·길이가 일관되게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 투영 그림자 — 빛을 따라 바닥으로 내린다\n"
        "투영 그림자는 물체가 빛을 가려 바닥에 생기는 그림자입니다. 햇빛처럼 먼 광원에서 오는 빛은 서로 평행하므로, **같은 장면의 모든 그림자는 같은 방향**으로 늘어납니다.\n\n"
        "**그림자 꼭짓점 찾기**\n"
        "1. 물체의 꼭짓점(또는 윤곽의 끝점)에서 빛 방향을 따라 선을 내립니다.\n"
        "2. 그 꼭짓점 바로 아래 바닥 점에서, 빛의 **수평 방향**으로 선을 긋습니다.\n"
        "3. 두 선이 만나는 곳이 그 꼭짓점의 그림자입니다.\n"
        "4. 그림자 꼭짓점들을 물체의 바닥 윤곽과 이으면 그림자 모양이 됩니다.\n\n"
        "**길이와 높이**: 빛이 낮을수록 그림자가 길어지고, 같은 빛에서는 **높은 물체일수록 그림자가 깁니다**. 가는 기둥의 그림자는 가는 띠, 상자의 그림자는 다각형, 공의 그림자는 타원입니다.\n\n"
        "**점검**: 모든 그림자가 같은 방향으로 늘어났는가? 높이 대비 그림자 길이 비율이 물체마다 같은가?"
    ),
    "why": "그림자는 물체를 바닥에 붙이고 시간과 빛의 분위기를 정합니다. 그림자 방향이 제각각이면 장면 전체가 어색해집니다.",
    "review": "해 질 녘 사진에서 서로 다른 높이의 물체 그림자를 비교하고, 높이 대비 그림자 길이 비율이 같은지 확인해 보세요.",
    "steps": [
        ("1단계: 같은 빛 아래 물체 세 개를 놓습니다.", P(edges(_obj07, _d07), INK, 3) + P(light_arrow(_L07, _d07, (0, 1.6, -0.5)), ACCENT, 3)),
        ("2단계: 각 물체의 꼭대기에서 빛 방향으로 내려 바닥의 그림자 끝점을 찾습니다.",
         P(edges(_obj07, _d07), GUIDE, 2) + P([[_d07.project(v), _d07.project((v[0] - _L07[0] * v[1] / _L07[1], 0, v[2] - _L07[2] * v[1] / _L07[1]))]
                                              for o in _obj07 for v in o.verts if v[1] > 1.25 and o is not _obj07[1]], GUIDE, 1, True)),
        ("3단계: 그림자 윤곽을 완성합니다. 모든 그림자가 같은 방향이며 높은 기둥의 그림자가 가장 깁니다.",
         P(edges(_obj07, _d07), INK, 3) + P(_shadows(_obj07, _L07, _d07), GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 물체마다 그림자 방향과 길이 비율이 달라 빛이 여러 개인 것처럼 보이는 예",
                P(edges(_obj07, _d07), GUIDE, 2) + P(L.cast_shadow(_obj07[0], _L07, _d07) + L.cast_shadow(_obj07[1], L.light_dir(250, 60), _d07)
                                                    + L.cast_shadow(_obj07[2], L.light_dir(160, 50), _d07), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "낮은 빛(회색 화살표, 왼쪽 위 뒤)을 받는 상자·원기둥·가는 기둥의 투영 그림자 윤곽을 그리세요. 다른 물체에 가려 안 보이는 부분은 그리지 않습니다. 자동 평가: 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(_shadows(_obj07, _L07, _c07), edges(_obj07, _c07) + light_arrow(_L07, _c07, (0, 1.6, -0.5))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 조금 앞에서 비칠 때(그림자가 왼쪽 뒤로 늘어남) 공·원뿔·상자의 투영 그림자 윤곽을 그리세요. 다른 물체에 가려지는 그림자 부분은 그리지 않습니다. 자동 평가: 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(_shadows(_obj07i, _L07i, _c07), edges(_obj07i, _c07) + light_arrow(_L07i, _c07, (0, 1.6, 0.5))),
    },
    "demo": ["그림자 {n}"],
}

# F05-08 접촉 그림자 --------------------------------------------------------------------
_c08 = cam(cy=640, scale=290)
_sp08 = sphere(0.7, -0.9, 0.0)
_cy08 = cyl(0.45, 1.2, 0.9, -0.3)
_rho08 = 0.7 * math.sqrt(1 - 0.88 ** 2)
_g08 = L.ground_ring((-0.9, 0.0), _rho08, _c08, [_sp08, _cy08]) + L.ground_ring((0.9, -0.3), 0.45 * 1.14, _c08, [_sp08, _cy08])
_bx08i = box(1.2, 0.9, 1.0, -0.8, -0.2)
_sp08i = sphere(0.45, 1.0, 0.4)
_i08 = ground_loop([(-1.4 - 0.12, -0.7 - 0.12), (-0.2 + 0.12, -0.7 - 0.12), (-0.2 + 0.12, 0.3 + 0.12), (-1.4 - 0.12, 0.3 + 0.12)], _c08, [_bx08i, _sp08i]) \
    + L.ground_ring((1.0, 0.4), 0.45 * math.sqrt(1 - 0.88 ** 2), _c08, [_bx08i, _sp08i])
_d08 = dcam(190, 410)

LESSONS["F05-08"] = {
    "summary": "물체가 바닥에 닿는 곳은 빛이 거의 들어가지 못해 장면에서 가장 어둡습니다. 접촉 부위의 좁은 영역을 정확히 잡아 물체를 바닥에 붙입니다.",
    "skill": "물체와 바닥이 닿는 접촉 그림자의 범위를 정확히 잡아 물체를 바닥에 붙이는 능력",
    "minutes": 15,
    "theory": (
        "### 접촉 그림자 — 가장 어두운 곳\n"
        "물체가 바닥에 닿은 곳과 그 바로 주변은 빛이 들어갈 틈이 거의 없습니다. 이 좁은 영역이 **접촉 그림자**이고, 보통 장면에서 **가장 어두운(5단계) 곳**입니다. "
        "접촉 그림자가 없으면 물체가 바닥에서 떠 보입니다.\n\n"
        "**범위는 '틈의 폭'이 정한다**\n"
        "- **구**: 바닥과 한 점에서 닿지만, 그 주변은 틈이 매우 좁습니다. 틈이 반지름의 약 12% 이하인 곳까지가 접촉 그림자입니다(반지름의 절반 정도 너비의 작은 원).\n"
        "- **원기둥·상자**: 바닥면 전체가 닿아 있으므로 바닥 윤곽을 따라 **얇은 띠**가 생깁니다.\n\n"
        "**빛 방향과 무관**: 투영 그림자는 빛 방향을 따르지만, 접촉 그림자는 거의 모든 방향의 빛이 막히는 곳이라 **물체 바로 밑을 둘러쌉니다**.\n\n"
        "**점검**: 접촉 그림자가 물체 바로 밑에 붙어 있는가? 투영 그림자보다 더 어두운가? 너무 넓어 투영 그림자와 구분이 안 되지 않는가?"
    ),
    "why": "접촉 그림자는 물체의 무게감과 '놓여 있음'을 만드는 가장 작은 디테일입니다. 인물의 발밑, 컵 바닥, 가구 다리에 꼭 필요합니다.",
    "review": "책상 위 공과 컵을 보며 바닥에 닿는 곳의 가장 어두운 영역만 작게 그려 보세요. 투영 그림자와 어둡기 차이를 확인합니다.",
    "steps": [
        ("1단계: 물체가 바닥에 닿는 곳을 찾습니다(구는 한 점, 원기둥은 바닥 원 전체).", P(edges([_sp08, _cy08], _d08), INK, 3)),
        ("2단계: 틈이 좁은 영역의 경계를 정합니다. 구는 작은 원, 원기둥은 바닥 원 바로 바깥의 얇은 띠입니다.",
         P(edges([_sp08, _cy08], _d08), GUIDE, 2) + P(L.ground_ring((-0.9, 0.0), _rho08, _d08, [_sp08, _cy08])
                                                    + L.ground_ring((0.9, -0.3), 0.45 * 1.14, _d08, [_sp08, _cy08]), GOOD, 4)),
        ("3단계: 그 안을 장면에서 가장 어둡게 칠해 물체를 바닥에 붙입니다.",
         P(edges([_sp08, _cy08], _d08), INK, 3) + P(L.ground_ring((-0.9, 0.0), _rho08, _d08, [_sp08, _cy08])
                                                 + L.ground_ring((0.9, -0.3), 0.45 * 1.14, _d08, [_sp08, _cy08]), INK, 5)),
    ],
    "mistake": ("흔한 실수: 접촉 그림자 없이 넓은 투영 그림자만 그려 공이 바닥에서 살짝 떠 보이는 예",
                P(edges([_sp08], _d08), GUIDE, 2) + P(L.cast_shadow(_sp08.moved(0, 0.12, 0), LA, _d08), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 공과 원기둥의 접촉 그림자 경계를 그리세요: 공 밑의 작은 원(보이는 부분)과 원기둥 바닥 바로 바깥의 얇은 띠(보이는 부분). 그린 뒤 그 안을 가장 어둡게 칠합니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_g08, edges([_sp08, _cy08], _c08)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 상자와 작은 공의 접촉 그림자 경계를 그리세요. 상자는 바닥 사각형 바로 바깥의 얇은 띠, 공은 밑의 작은 원입니다. 물체에 가려진 부분은 그리지 않습니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_i08, edges([_bx08i, _sp08i], _c08)),
    },
    "demo": ["접촉 그림자 {n}"],
}

# F05-09 반사광 -------------------------------------------------------------------------
_c09 = cam(cy=620, scale=340)
_sp09 = sphere(0.85)
_ctr09 = (0, 0.85, 0)
_refl09 = L.sphere_band(_ctr09, 0.85, (0, -1, 0), 0.45, _c09, keep=lambda p, n: L.dot(n, LA) < 0)
_L09i = L.light_dir(330, 35)
_bounce09i = L.norm((-_L09i[0], 0.0, -_L09i[2]))
_refl09i = L.sphere_band(_ctr09, 0.85, _bounce09i, 0.5, _c09, keep=lambda p, n: L.dot(n, _L09i) < 0)
_d09 = dcam(220, 400)

LESSONS["F05-09"] = {
    "summary": "그림자 쪽 면도 바닥과 벽에서 튀어 온 빛(반사광)을 받아 가장자리가 조금 밝아집니다. 반사광이 닿는 영역의 경계를 잡고, 밝은 면보다 어둡게 유지합니다.",
    "skill": "반사광이 닿는 영역을 찾아 그림자 쪽 면 안에서 밝기 차이를 절제해 표현하는 능력",
    "minutes": 15,
    "theory": (
        "### 반사광 — 그림자 속의 약한 빛\n"
        "빛은 바닥과 벽에 부딪혀 다시 튀어 오릅니다. 그래서 그림자 쪽 면 중 **반사면(바닥, 흰 벽)을 향한 부분**은 약하게 밝아집니다. 이것이 반사광입니다.\n\n"
        "**어디에 생기는가**: 바닥에서 튀어 오는 빛은 아래에서 위로 옵니다. 따라서 구의 그림자 쪽 면 중 **아래쪽을 향한 영역**이 밝아집니다. 오른쪽에 흰 벽이 있으면 오른쪽을 향한 그림자 영역이 밝아집니다.\n\n"
        "**경계 잡기**: 반사면 방향을 향하는 정도가 일정 이상인 영역(구에서는 원 모양 띠)을 정하고, 그중 **그림자 쪽에 있는 부분**만 반사광 영역입니다.\n\n"
        "**절제가 핵심**: 반사광은 그림자 안의 빛입니다. 아무리 밝아도 **밝은 면의 어떤 부분보다 어두워야** 합니다(보통 3~4단계). 반사광을 너무 밝게 하면 형태가 투명해 보이고 빛 방향이 흐려집니다.\n\n"
        "**점검**: 반사광이 반사면 쪽에만 있는가? 반사광 영역이 밝은 면보다 확실히 어두운가?"
    ),
    "why": "반사광은 그림자 쪽 형태를 살려 둥근 입체감을 완성합니다. 인물의 턱밑·볼 아래, 금속과 유리 표현에서도 중요합니다.",
    "review": "흰 종이 위의 공과 어두운 천 위의 공을 비교해 반사광의 차이를 관찰하세요. 반사광이 밝은 면보다 어두운지 확인합니다.",
    "steps": [
        ("1단계: 명암 경계로 밝은 쪽과 그림자 쪽을 나눕니다.", P(edges([_sp09], _d09), INK, 3) + P(L.sphere_terminator(_ctr09, 0.85, LA, _d09), INK, 3)),
        ("2단계: 반사면(바닥)을 향하는 영역 중 그림자 쪽에 있는 부분의 경계를 그립니다.",
         P(edges([_sp09], _d09), GUIDE, 2) + P(L.sphere_terminator(_ctr09, 0.85, LA, _d09), GUIDE, 2)
         + P(L.sphere_band(_ctr09, 0.85, (0, -1, 0), 0.45, _d09, keep=lambda p, n: L.dot(n, LA) < 0), GOOD, 4)),
        ("3단계: 반사광 영역은 그림자 안에서 조금만 밝게(3~4단계) 칠해, 밝은 면보다 어둡게 유지합니다.",
         P(edges([_sp09], _d09), INK, 3) + P(L.sphere_terminator(_ctr09, 0.85, LA, _d09), INK, 3)
         + P(L.sphere_band(_ctr09, 0.85, (0, -1, 0), 0.45, _d09, keep=lambda p, n: L.dot(n, LA) < 0), GOOD, 3, True)),
    ],
    "mistake": ("흔한 실수: 반사광을 그림자 전체 가장자리에 밝은 테두리처럼 둘러 형태가 납작하고 빛 방향이 흐려진 예",
                P(edges([_sp09], _d09), GUIDE, 2) + [poly(L.sphere_band(_ctr09, 0.85, L.view_dir(_d09), 0.25, _d09)[0], WRONG, 3)]
                if L.sphere_band(_ctr09, 0.85, L.view_dir(_d09), 0.25, _d09) else P(edges([_sp09], _d09), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 구(왼쪽 위 뒤의 빛)의 그림자 쪽에 바닥에서 튀어 온 반사광 영역의 경계를 그리세요. 바닥을 향한 아래쪽 영역 중 그림자 쪽에 있는 부분입니다. 회색 선에는 명암 경계가 포함되어 있습니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_refl09, edges([_sp09], _c09) + L.sphere_terminator(_ctr09, 0.85, LA, _c09)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤에서 빛이 오고 왼쪽 앞에 흰 벽이 있을 때 구의 반사광 영역 경계를 그리세요. 반사광은 벽을 향한 그림자 쪽에 생깁니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_refl09i, edges([_sp09], _c09) + L.sphere_terminator(_ctr09, 0.85, _L09i, _c09)),
    },
    "demo": ["반사광 경계 {n}"],
}

# F05-10 명암 경계 ----------------------------------------------------------------------
import authored_f03 as _f3  # noqa: E402  (tube geometry shared with F03-12)

_c10 = Camera(20, 30, 300, 540, 560)
_L10 = L.light_dir(210, 45)
_term10 = L.tube_terminator(_f3._bean_rings, _f3._bean_nrm, _L10, _c10)
_c10i = Camera(25, 22, 300, 540, 540)
_L10i = L.light_dir(300, 40)
_term10i = L.tube_terminator(_f3._worm_rings, _f3._worm_nrm, _L10i, _c10i)
_d10 = Camera(20, 30, 210, 400, 330)

LESSONS["F05-10"] = {
    "summary": "휘어진 유기적 형태에서는 명암 경계가 형태를 따라 굽이칩니다. 단면마다 빛과 직각인 점을 이어 경계선을 찾고, 경계 바로 옆의 가장 어두운 띠를 의식합니다.",
    "skill": "휘어진 형태 위에서 명암 경계를 단면 단위로 찾아 이어 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 명암 경계 — 형태를 따라 굽이치는 선\n"
        "구·원기둥에서는 명암 경계가 깔끔한 곡선·직선이었습니다. 콩, 팔, 몸통처럼 **휘어진 형태**에서는 경계가 형태의 굴곡을 따라 굽이칩니다. "
        "이 선이 형태를 가장 많이 설명하므로, 명암에서 가장 신경 써야 할 선입니다.\n\n"
        "**찾는 법(단면 이용)**\n"
        "1. 형태를 감싸는 단면선(F03-12)을 몇 개 그립니다.\n"
        "2. 각 단면에서 **빛과 직각인 점**(단면 위에서 밝음과 어두움이 바뀌는 점)을 찾습니다.\n"
        "3. 그 점들을 이으면 명암 경계입니다. 형태가 빛 쪽으로 휘면 경계가 뒤로 물러나고, 빛 반대쪽으로 휘면 앞으로 나옵니다.\n\n"
        "**코어 섀도**: 경계 바로 뒤의 좁은 띠는 직접광도 반사광도 거의 받지 못해 **그림자 쪽에서 가장 어둡습니다**. 경계를 따라 이 띠를 진하게 두면 형태가 단단해집니다.\n\n"
        "**점검**: 경계선이 각 단면에서 밝음·어두움이 바뀌는 지점을 지나는가? 휘는 곳에서 경계가 자연스럽게 앞뒤로 움직이는가?"
    ),
    "why": "인체·동물·옷 주름의 명암은 대부분 굽이치는 명암 경계로 결정됩니다. 경계선이 정확하면 칠을 적게 해도 형태가 섭니다.",
    "review": "바나나나 휘어진 팔 사진에서 명암 경계만 선으로 따라 그려 보세요. 휘는 곳마다 경계가 어디로 움직이는지 확인합니다.",
    "steps": [
        ("1단계: 휘어진 형태에 단면선을 몇 개 그립니다.",
         P(s3.drawn_edges(_f3._bean_s, _d10), INK, 3) + P([r for k in (4, 8, 12, 16) for r in s3.contour(_f3._bean_rings[k], _f3._bean_nrm[k], _d10)], GUIDE, 2)),
        ("2단계: 각 단면에서 빛과 직각인 점(밝음·어두움이 바뀌는 점)을 찾아 잇습니다.",
         P(s3.drawn_edges(_f3._bean_s, _d10), GUIDE, 2) + P(L.tube_terminator(_f3._bean_rings, _f3._bean_nrm, _L10, _d10), GOOD, 4)),
        ("3단계: 경계 바로 뒤의 좁은 띠(코어 섀도)를 가장 어둡게 두고 나머지를 칠합니다.",
         P(s3.drawn_edges(_f3._bean_s, _d10), INK, 3) + P(L.tube_terminator(_f3._bean_rings, _f3._bean_nrm, _L10, _d10), INK, 5)),
    ],
    "mistake": ("흔한 실수: 형태의 굴곡을 무시하고 명암 경계를 외곽선과 평행한 직선 띠로 그어 덩어리가 납작해 보이는 예",
                P(s3.drawn_edges(_f3._bean_s, _d10), GUIDE, 2) + [poly([(190, 360), (330, 330), (480, 300), (590, 270)], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "왼쪽 위 뒤에서 빛을 받는 회색 콩 모양 덩어리에 명암 경계(보이는 부분)를 그리세요. 형태의 굴곡을 따라 굽이치는 선입니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_term10, s3.drawn_edges(_f3._bean_s, _c10) + light_arrow(_L10, _c10, (0, 0.6, 0))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤에서 빛을 받는 S자 애벌레 모양 덩어리의 명암 경계를 그리세요. 몸이 빛 쪽으로 휘는 곳과 반대로 휘는 곳에서 경계가 다르게 움직입니다. 자동 평가: 경계 편차와 길이 충족률.",
        "spec": _spec(_term10i, s3.drawn_edges(_f3._worm_s, _c10i) + light_arrow(_L10i, _c10i, (0, 0.6, 0))),
    },
    "demo": ["명암 경계 {n}"],
}

# F05-11 경질광과 연질광 ----------------------------------------------------------------
_c11 = cam(cy=620, scale=260)
_obj11 = [box(1.0, 1.0, 1.0, -0.9, -0.3), box(0.15, 1.8, 0.15, 1.0, -0.6)]
_L11a, _L11b = L.light_dir(190, 44), L.light_dir(212, 56)
_d11 = dcam(170, 400)

LESSONS["F05-11"] = {
    "summary": "작고 먼 광원(경질광)은 날카로운 그림자를, 크고 가까운 광원(연질광)은 흐릿한 경계(반그림자)를 만듭니다. 반그림자의 안쪽·바깥쪽 경계를 찾아 부드러움을 조절합니다.",
    "skill": "광원의 크기에 따른 그림자 경계의 선명도(반그림자 폭)를 조절하는 능력",
    "minutes": 20,
    "theory": (
        "### 경질광과 연질광 — 그림자 가장자리의 선명도\n"
        "같은 빛 방향이라도 **광원의 크기**에 따라 그림자 가장자리가 달라집니다.\n\n"
        "- **경질광**(맑은 날 햇빛, 작은 전구): 광원이 작아 그림자 경계가 **날카롭습니다**. 명암 경계도 선명합니다.\n"
        "- **연질광**(흐린 날, 큰 창, 조명 우산): 광원이 커서 물체 가장자리를 여러 방향에서 비춥니다. 그림자 가장자리에 **반그림자**(부분적으로 빛이 닿는 흐린 띠)가 생깁니다.\n\n"
        "**반그림자 찾기**: 큰 광원의 **양 끝**에서 각각 그림자를 만든다고 생각합니다. 두 그림자가 모두 덮는 곳은 진한 본그림자, 한쪽만 덮는 곳이 반그림자입니다. "
        "반그림자는 **물체에서 멀어질수록 넓어집니다**(물체 바로 밑에서는 선명).\n\n"
        "**점검**: 경질광 그림은 모든 그림자 경계가 날카로운가? 연질광 그림에서 그림자 끝으로 갈수록 경계가 흐려지는가?"
    ),
    "why": "빛의 성격은 장면의 분위기를 결정합니다. 강렬한 한낮과 부드러운 실내, 긴장감과 편안함이 그림자 경계에서 갈립니다.",
    "review": "작은 손전등과 큰 창문 빛으로 같은 컵의 그림자를 비교해 보세요. 반그림자가 물체에서 멀어질수록 넓어지는지 확인합니다.",
    "steps": [
        ("1단계: 경질광 — 한 방향의 빛으로 날카로운 그림자 윤곽을 만듭니다.", P(edges(_obj11, _d11), INK, 3) + P(_shadows(_obj11, _L11a, _d11), GOOD, 3)),
        ("2단계: 연질광 — 큰 광원의 다른 끝에서 오는 빛의 그림자를 하나 더 만듭니다.",
         P(edges(_obj11, _d11), INK, 3) + P(_shadows(_obj11, _L11a, _d11), GUIDE, 2) + P(_shadows(_obj11, _L11b, _d11), GOOD, 3)),
        ("3단계: 두 윤곽 사이가 반그림자입니다. 물체에서 멀어질수록 넓어지며, 그 사이를 흐리게 칠합니다.",
         P(edges(_obj11, _d11), INK, 3) + P(_shadows(_obj11, _L11a, _d11) + _shadows(_obj11, _L11b, _d11), GOOD, 3, True)),
    ],
    "mistake": ("흔한 실수: 연질광인데 그림자 가장자리를 같은 폭으로 흐리게 문질러, 물체 바로 밑까지 흐려진 예",
                P(edges(_obj11, _d11), GUIDE, 2) + P([[(x + 14, y + 6) for x, y in l] for l in _shadows(_obj11, _L11a, _d11)]
                                                    + [[(x - 14, y - 6) for x, y in l] for l in _shadows(_obj11, _L11a, _d11)], WRONG, 2)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "경질광: 작은 광원(회색 화살표) 아래 상자와 가는 기둥의 날카로운 투영 그림자 윤곽을 그리세요. 자동 평가: 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(_shadows(_obj11, _L11a, _c11), edges(_obj11, _c11) + light_arrow(_L11a, _c11, (0, 1.6, -0.4))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "연질광: 큰 광원의 두 끝(회색 화살표 두 개)에서 오는 빛으로 같은 물체의 그림자 윤곽을 각각 그리세요. 두 윤곽 사이가 반그림자이며, 물체에서 멀어질수록 넓어집니다. 자동 평가: 두 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(_shadows(_obj11, _L11a, _c11) + _shadows(_obj11, _L11b, _c11),
                      edges(_obj11, _c11) + light_arrow(_L11a, _c11, (0, 1.6, -0.4)) + light_arrow(_L11b, _c11, (0, 1.6, -0.4))),
    },
    "demo": ["그림자 {n}"],
}

# F05-12 복수 광원 ----------------------------------------------------------------------
_c12 = cam(cy=640, scale=290)
_cy12 = cyl(0.5, 1.4)
_K12, _F12 = L.light_dir(200, 40), L.light_dir(330, 25)
_obj12i = [sphere(0.55, -0.8, 0.2), box(0.9, 0.9, 0.9, 0.9, -0.4)]
_K12i, _F12i = L.light_dir(160, 45), L.light_dir(20, 25)
_d12 = dcam(190, 410)

LESSONS["F05-12"] = {
    "summary": "주광(키 라이트)과 보조광(필 라이트)이 함께 있으면 그림자가 두 방향으로 생기고, 진하기가 다릅니다. 광원마다 명암을 따로 계산해 겹칩니다.",
    "skill": "두 광원의 명암과 그림자를 각각 계산해 주광·보조광의 위계로 겹치는 능력",
    "minutes": 20,
    "theory": (
        "### 복수 광원 — 그림자가 둘\n"
        "실내조명과 창문, 해와 하늘빛처럼 빛이 둘 이상인 장면이 많습니다. 각 광원은 **자기만의 명암 경계와 그림자**를 만듭니다.\n\n"
        "**주광과 보조광**\n"
        "- **주광**(가장 강한 빛): 명암의 큰 구조를 정합니다. 진한 그림자를 만듭니다.\n"
        "- **보조광**(약한 빛): 주광의 그림자 속을 약하게 밝히고, **연한** 두 번째 그림자를 만듭니다.\n\n"
        "**순서**\n"
        "1. 주광만 있다고 생각하고 명암 경계와 그림자를 그립니다.\n"
        "2. 보조광만 있다고 생각하고 두 번째 그림자를 그립니다.\n"
        "3. 겹칩니다. 두 그림자가 **겹치는 곳이 가장 어둡고**, 한쪽 그림자만 있는 곳은 중간입니다. 주광 그림자가 보조광 그림자보다 진합니다.\n\n"
        "**점검**: 그림자가 정확히 두 방향으로 생겼는가? 주광 그림자가 더 진하고 선명한가? 두 그림자가 겹치는 곳이 가장 어두운가?"
    ),
    "why": "무대·실내·야경 장면이나 캐릭터의 림라이트 표현은 복수 광원으로 만듭니다. 광원마다 따로 생각하면 복잡한 조명도 정리됩니다.",
    "review": "스탠드와 휴대폰 손전등으로 컵을 비추고, 두 그림자의 방향과 진하기 차이를 관찰해 그려 보세요.",
    "steps": [
        ("1단계: 주광만 있다고 생각하고 그림자를 그립니다.", P(edges([_cy12], _d12), INK, 3) + P(light_arrow(_K12, _d12, (0, 1.6, 0)), ACCENT, 3)
         + P(L.cast_shadow(_cy12, _K12, _d12), GOOD, 4)),
        ("2단계: 보조광만 있다고 생각하고 두 번째(연한) 그림자를 그립니다.",
         P(edges([_cy12], _d12), INK, 3) + P(light_arrow(_F12, _d12, (0, 1.6, 0)), GUIDE, 2) + P(L.cast_shadow(_cy12, _F12, _d12), GOOD, 3, True)),
        ("3단계: 겹칩니다. 두 그림자가 겹치는 곳이 가장 어둡고, 주광 그림자가 더 진합니다.",
         P(edges([_cy12], _d12), INK, 3) + P(L.cast_shadow(_cy12, _K12, _d12), INK, 4) + P(L.cast_shadow(_cy12, _F12, _d12), INK, 2, True)),
    ],
    "mistake": ("흔한 실수: 보조광 그림자를 주광 그림자만큼 진하게 그려 어느 빛이 주광인지 알 수 없는 예",
                P(edges([_cy12], _d12), GUIDE, 2) + P(L.cast_shadow(_cy12, _K12, _d12) + L.cast_shadow(_cy12, _F12, _d12), WRONG, 4)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "주광(왼쪽 위 뒤)과 보조광(오른쪽 뒤 낮은 곳)을 받는 원기둥의 두 투영 그림자 윤곽을 그리세요. 그린 뒤 주광 그림자를 더 진하게 칠합니다. 자동 평가: 두 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(L.cast_shadow(_cy12, _K12, _c12) + L.cast_shadow(_cy12, _F12, _c12),
                      edges([_cy12], _c12) + light_arrow(_K12, _c12, (0, 1.6, 0)) + light_arrow(_F12, _c12, (0, 1.6, 0))),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 두 광원 아래 공과 상자의 그림자 윤곽을 광원마다 그리세요(물체당 두 개). 다른 물체에 가린 부분은 그리지 않습니다. 자동 평가: 그림자 윤곽 편차와 길이 충족률.",
        "spec": _spec(_shadows(_obj12i, _K12i, _c12) + _shadows(_obj12i, _F12i, _c12),
                      edges(_obj12i, _c12) + light_arrow(_K12i, _c12, (0, 1.6, 0)) + light_arrow(_F12i, _c12, (0, 1.6, 0))),
    },
    "demo": ["그림자 {n}"],
}

# F05-13 재질별 명암 --------------------------------------------------------------------
_c13 = cam(cy=600, scale=300)
_V13 = L.view_dir(_c13)
_H13 = L.norm(tuple(LA[i] + _V13[i] for i in range(3)))
_glossy = sphere(0.6, -0.85, 0.0)
_matte = sphere(0.6, 0.85, 0.0)
_g13 = L.sphere_band((-0.85, 0.6, 0.0), 0.6, _H13, math.cos(math.radians(8)), _c13) + \
    L.sphere_band((0.85, 0.6, 0.0), 0.6, _H13, math.cos(math.radians(28)), _c13)
_L13i = L.light_dir(330, 35)
_H13i = L.norm(tuple(_L13i[i] + _V13[i] for i in range(3)))
_metal = cyl(0.45, 1.5, -0.8, 0.0)
_hxz = L.norm((_H13i[0], 0.0, _H13i[2]))
_hl_line = [_c13.project((-0.8 + _hxz[0] * 0.45, y, 0.0 + _hxz[2] * 0.45)) for y in (0.08, 1.42)]
_glossy_i = sphere(0.5, 0.9, 0.2)
_i13 = [_hl_line] + L.sphere_band((0.9, 0.5, 0.2), 0.5, _H13i, math.cos(math.radians(8)), _c13)
_d13 = dcam(200, 400)

LESSONS["F05-13"] = {
    "summary": "같은 빛에서도 재질에 따라 하이라이트의 크기와 선명도, 명도 대비가 달라집니다. 하이라이트 위치를 빛과 시선의 중간 방향으로 찾고, 재질별 크기를 조절합니다.",
    "skill": "재질에 따라 하이라이트 위치·크기와 명도 대비를 다르게 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 재질별 명암 — 하이라이트가 재질을 말한다\n"
        "같은 공이라도 고무공, 당구공, 쇠구슬은 다르게 보입니다. 가장 큰 차이는 **하이라이트**(빛이 거울처럼 반사되는 밝은 점)입니다.\n\n"
        "**하이라이트 위치**: 하이라이트는 표면의 방향이 **빛 방향과 내 시선 방향의 정확히 중간**을 향하는 곳에 생깁니다. 그래서 하이라이트 위치는 빛뿐 아니라 **보는 위치**에 따라서도 움직입니다.\n\n"
        "**재질별 특징**\n"
        "- **무광(고무, 종이, 천)**: 하이라이트가 크고 흐릿하거나 거의 없음. 명암이 부드럽게 변함.\n"
        "- **유광(플라스틱, 도자기, 당구공)**: 하이라이트가 **작고 선명**함. 나머지 명암은 무광과 비슷.\n"
        "- **금속**: 하이라이트가 매우 밝고, 주변을 비춰 **명도 대비가 극단적**(아주 밝은 곳 옆에 아주 어두운 곳). 원기둥 금속은 하이라이트가 **세로 띠**.\n\n"
        "**점검**: 하이라이트가 빛과 시선의 중간 방향에 있는가? 유광은 작고 선명하게, 무광은 크고 흐리게 그렸는가?\n\n"
        "**평가 안내**: 자동 평가는 하이라이트의 위치와 크기 경계를 봅니다. 재질의 질감과 대비는 체크리스트로 점검하세요."
    ),
    "why": "재질 표현은 소품·무기·의상·배경의 사실감을 결정합니다. 하이라이트 하나로 플라스틱과 금속, 천과 가죽이 구분됩니다(S01 재질 표현의 기초).",
    "review": "고무공과 유리구슬(또는 숟가락)을 같은 스탠드 아래 두고, 하이라이트의 크기와 선명도 차이를 그려 보세요.",
    "steps": [
        ("1단계: 빛 방향과 내 시선 방향의 중간 방향을 정합니다. 표면이 그 방향을 향하는 곳이 하이라이트입니다.",
         P(edges([_glossy, _matte], _d13), INK, 3) + P(light_arrow(LA, _d13, (0, 1.4, 0)), ACCENT, 3)),
        ("2단계: 유광은 그 위치에 작고 선명한 하이라이트, 무광은 크고 흐린 밝은 영역을 둡니다.",
         P(edges([_glossy, _matte], _d13), GUIDE, 2) + P(L.sphere_band((-0.85, 0.6, 0.0), 0.6, _H13, math.cos(math.radians(8)), _d13)
                                                       + L.sphere_band((0.85, 0.6, 0.0), 0.6, _H13, math.cos(math.radians(28)), _d13), GOOD, 3)),
        ("3단계: 금속 원기둥은 하이라이트가 세로 띠이며, 바로 옆에 아주 어두운 반사를 둬 대비를 키웁니다.",
         P(edges([_metal], _d13), INK, 3) + P([[_d13.project((-0.8 + _hxz[0] * 0.45, y, _hxz[2] * 0.45)) for y in (0.08, 1.42)]], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 하이라이트를 습관적으로 공의 왼쪽 위 가장자리에 붙여 빛·시선 방향과 맞지 않고, 무광인데 선명한 점을 찍은 예",
                P(edges([_matte], _d13), GUIDE, 2) + [poly([(x, y) for x, y in [(_d13.project((0.55, 1.05, 0.2))[0] + 8 * math.cos(t / 6), _d13.project((0.55, 1.05, 0.2))[1] + 8 * math.sin(t / 6)) for t in range(40)]], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "같은 빛(왼쪽 위 뒤)을 받는 유광 공(왼쪽)과 무광 공(오른쪽)에 하이라이트 영역의 경계를 그리세요: 유광은 작고, 무광은 큽니다. 둘 다 빛과 시선의 중간 방향을 향한 곳에 있습니다. 자동 평가: 하이라이트 경계 편차와 길이 충족률.",
        "spec": _spec(_g13, edges([_glossy, _matte], _c13) + light_arrow(LA, _c13, (0, 1.4, 0)), tol=18.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 뒤에서 빛이 올 때 금속 원기둥의 세로 하이라이트 선과 유광 공의 작은 하이라이트 경계를 그리세요. 자동 평가: 하이라이트 위치 편차와 길이 충족률(금속의 강한 대비는 자가 확인).",
        "spec": _spec(_i13, edges([_metal, _glossy_i], _c13) + light_arrow(_L13i, _c13, (0, 1.6, 0)), tol=18.0),
    },
    "demo": ["하이라이트 {n}"],
}

# F05-14 명암 덩어리 단순화 --------------------------------------------------------------
_c14 = cam(cy=640, scale=260)
_bx14 = box(1.1, 0.9, 1.0, -0.8, -0.3)
_sp14 = sphere(0.55, 0.8, 0.4)


def _shadow_map(objs, lt, c, spheres=(), cyls=(), cones=()):
    out = []
    for o in objs:
        out += L.cast_shadow(o, lt, c, blockers=[b for b in objs if b is not o])
    for o in objs:
        if o not in [s for s, _ in spheres] and o not in [s for s, _ in cyls] and o not in [s for s, _ in cones]:
            out += L.shadow_faces(o, lt, c)
    for s, (ctr, r) in spheres:
        out += L.sphere_terminator(ctr, r, lt, c)
    for s, (ctr, r, h) in cyls:
        out += L.cylinder_terminator(ctr, r, h, lt, c)
    for s, (base, r, h) in cones:
        out += L.cone_terminator(base, r, h, lt, c)
    return out


_map14 = _shadow_map([_bx14, _sp14], LA, _c14, spheres=[(_sp14, ((0.8, 0.55, 0.4), 0.55))])
_d14 = dcam(170, 400)

LESSONS["F05-14"] = {
    "summary": "세부 명암을 그리기 전에, 장면을 '빛 받는 덩어리'와 '그림자 덩어리' 두 가지로만 나눈 지도를 만듭니다. 이 지도가 명암의 뼈대입니다.",
    "skill": "장면을 빛과 그림자 두 덩어리로 단순화해 명암 지도를 만드는 능력",
    "minutes": 20,
    "theory": (
        "### 명암 덩어리 단순화 — 두 가지 값으로 본다\n"
        "명암을 처음부터 다섯 단계로 그리면 쉽게 지저분해집니다. 먼저 장면 전체를 **빛 덩어리와 그림자 덩어리 두 가지**로만 나눕니다. "
        "그림자 덩어리 = 각 물체의 그림자 쪽 면(명암 경계 너머) + 바닥의 투영 그림자입니다.\n\n"
        "**순서**\n"
        "1. 실눈으로 장면을 봅니다. 세부가 사라지고 밝은 덩어리와 어두운 덩어리만 남습니다.\n"
        "2. 각 물체의 명암 경계와 그림자 쪽 면 윤곽을 그립니다.\n"
        "3. 투영 그림자 윤곽을 그립니다. 물체의 그림자 쪽 면과 투영 그림자가 **이어져 하나의 큰 덩어리**가 되는 곳을 찾습니다.\n"
        "4. 그림자 덩어리 전체를 같은 톤으로 칠합니다. 이 상태로도 장면이 읽혀야 합니다.\n"
        "5. 그 뒤에 덩어리 안에서 반사광, 하이라이트, 접촉 그림자를 더합니다.\n\n"
        "**점검**: 두 톤만으로 장면의 형태와 빛 방향이 읽히는가? 그림자 쪽 면과 투영 그림자가 이어지는 곳이 하나의 덩어리로 보이는가?"
    ),
    "why": "명암 지도(노탄)는 전문 일러스트레이터와 화가가 그림을 시작하는 방식입니다. 덩어리가 맞으면 세부는 빨리 끝납니다.",
    "review": "주변 장면을 사진으로 찍어 흑백 2톤으로 단순화해 그려 보세요. 두 톤만으로 무엇인지 읽히는지 다른 사람에게 물어봅니다.",
    "steps": [
        ("1단계: 실눈으로 보고 물체와 빛 방향을 확인합니다.", P(edges([_bx14, _sp14], _d14), INK, 3) + P(light_arrow(LA, _d14, (0, 1.5, 0)), ACCENT, 3)),
        ("2단계: 그림자 쪽 면 윤곽과 명암 경계, 투영 그림자 윤곽을 그립니다.",
         P(edges([_bx14, _sp14], _d14), GUIDE, 2) + P(_shadow_map([_bx14, _sp14], LA, _d14, spheres=[(_sp14, ((0.8, 0.55, 0.4), 0.55))]), GOOD, 3)),
        ("3단계: 그림자 덩어리 전체를 한 톤으로 칠합니다. 두 톤만으로 장면이 읽혀야 합니다.",
         P(edges([_bx14, _sp14], _d14), INK, 3) + P(_shadow_map([_bx14, _sp14], LA, _d14, spheres=[(_sp14, ((0.8, 0.55, 0.4), 0.55))]), INK, 4)),
    ],
    "mistake": ("흔한 실수: 덩어리 없이 처음부터 여러 톤을 조금씩 칠해, 빛 방향도 형태도 흐려진 예",
                P(edges([_bx14, _sp14], _d14), GUIDE, 2) + [line(300 + 20 * i, 300 + (i % 3) * 25, 330 + 20 * i, 280 + (i % 4) * 20, WRONG, 2) for i in range(14)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상자와 공(왼쪽 위 뒤의 빛)의 명암 지도를 만드세요: 상자의 그림자 쪽 면 윤곽, 공의 명암 경계, 두 물체의 투영 그림자 윤곽. 그린 뒤 그림자 덩어리 전체를 한 톤으로 칠합니다. 자동 평가: 덩어리 경계 편차와 길이 충족률.",
        "spec": _spec(_map14, edges([_bx14, _sp14], _c14) + light_arrow(LA, _c14, (0, 1.5, 0))),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 관찰: 방 안의 한 장면(책상 위, 선반 등)을 보고 빛 덩어리와 그림자 덩어리 두 톤만으로 단순화해 그리세요(약 15분). 체크리스트로 스스로 점검합니다.",
        "spec": _rubric([
            "흰색과 한 가지 그림자 톤, 두 톤만 사용했는가",
            "모든 물체의 그림자 쪽이 같은 빛 방향을 따르는가",
            "물체의 그림자 쪽 면과 바닥 그림자가 이어지는 곳을 하나의 덩어리로 묶었는가",
            "두 톤만으로 다른 사람이 장면을 알아볼 수 있는가",
        ]),
    },
    "demo": ["덩어리 경계 {n}"],
}

# F05-15 단색 정물화 --------------------------------------------------------------------
_c15 = cam(cy=660, scale=230)
_L15 = L.light_dir(330, 38)
_bx15 = box(1.1, 0.8, 0.9, -1.3, -0.5)
_cy15 = cyl(0.42, 1.3, 0.1, -0.7)
_co15 = cone(0.5, 1.2, 1.4, 0.3)
_map15 = _shadow_map([_bx15, _cy15, _co15], _L15, _c15, cyls=[(_cy15, ((0.1, 0.65, -0.7), 0.42, 1.3))], cones=[(_co15, ((1.4, 0.0, 0.3), 0.5, 1.2))])
_d15 = dcam(150, 420)

LESSONS["F05-15"] = {
    "summary": "명암 지도 → 5단계 명도 → 반사광·접촉 그림자·하이라이트 순서로, 기본 입체 정물을 한 가지 색(단색)으로 완성합니다.",
    "skill": "명암 지도에서 출발해 5단계 명도와 세부 명암으로 단색 정물을 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 단색 정물화 — 트랙 전체를 한 장에\n"
        "이 트랙의 내용을 한 장의 정물에 모읍니다. 색 없이 명도만으로 입체·공간·재질을 표현하는 것이 목표입니다.\n\n"
        "**순서**\n"
        "1. **명암 지도**(F05-14): 그림자 쪽 면, 명암 경계, 투영 그림자로 두 톤 지도를 만듭니다.\n"
        "2. **5단계 정리**(F05-01): 빛 덩어리를 밝은 면·중간으로, 그림자 덩어리를 어두운 면·가장 어두운 곳으로 나눕니다.\n"
        "3. **형태별 명암**: 상자는 면마다 한 단계(F05-04), 원기둥은 세로 띠(F05-05), 원뿔은 부채꼴(F05-06).\n"
        "4. **세부**: 코어 섀도(F05-10), 반사광(F05-09, 밝은 면보다 어둡게), 접촉 그림자(F05-08, 가장 어둡게), 하이라이트(F05-13, 가장 밝게).\n"
        "5. **점검**: 실눈으로 봐서 덩어리가 유지되는지, 빛 방향이 하나인지 확인합니다.\n\n"
        "**평가 안내**: 가이드 실습의 명암 지도는 경계 편차로 자동 평가합니다. 실물 단색 정물(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "트랙 전체의 명암 지식을 쓰는 첫 완성작입니다. 색채(F06)에서도 이 명도 구조가 그대로 바탕이 됩니다.",
    "review": "오늘 그린 정물을 흑백 사진처럼 실눈으로 보고, 명암 지도 단계의 두 덩어리가 그대로 유지되는지 확인하세요.",
    "steps": [
        ("1단계: 빛 방향을 정하고 세 입체를 배치합니다.", P(edges([_bx15, _cy15, _co15], _d15), INK, 3) + P(light_arrow(_L15, _d15, (0, 1.6, 0)), ACCENT, 3)),
        ("2단계: 명암 지도(그림자 쪽 면, 명암 경계, 투영 그림자)를 만듭니다.",
         P(edges([_bx15, _cy15, _co15], _d15), GUIDE, 2)
         + P(_shadow_map([_bx15, _cy15, _co15], _L15, _d15, cyls=[(_cy15, ((0.1, 0.65, -0.7), 0.42, 1.3))], cones=[(_co15, ((1.4, 0.0, 0.3), 0.5, 1.2))]), GOOD, 3)),
        ("3단계: 5단계로 정리하고 반사광·접촉 그림자·하이라이트를 더해 완성합니다.",
         P(edges([_bx15, _cy15, _co15], _d15), INK, 3)
         + P(_shadow_map([_bx15, _cy15, _co15], _L15, _d15, cyls=[(_cy15, ((0.1, 0.65, -0.7), 0.42, 1.3))], cones=[(_co15, ((1.4, 0.0, 0.3), 0.5, 1.2))]), INK, 4)),
    ],
    "mistake": ("흔한 실수: 물체마다 다른 빛 방향으로 칠하고 바닥 그림자를 빠뜨려 물체가 떠 있는 정물",
                P(edges([_bx15, _cy15, _co15], _d15), GUIDE, 2) + P(L.shadow_faces(_bx15, LA, _d15) + L.cylinder_terminator((0.1, 0.65, -0.7), 0.42, 1.3, L.light_dir(20, 40), _d15), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽 뒤에서 빛을 받는 상자·원기둥·원뿔 정물의 명암 지도를 만드세요: 상자의 그림자 쪽 면, 원기둥·원뿔의 명암 경계, 세 물체의 투영 그림자(가려진 부분 제외). 그린 뒤 5단계로 칠해 완성합니다. 자동 평가: 명암 지도 경계 편차와 길이 충족률.",
        "spec": _spec(_map15, edges([_bx15, _cy15, _co15], _c15) + light_arrow(_L15, _c15, (0, 1.6, 0))),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 단색 정물: 집에 있는 물건 3개(상자형·원통형·둥근 것)를 한 방향의 스탠드 빛 아래 놓고 연필 한 자루(또는 디지털 펜 한 색)로 명암을 완성하세요(약 40분). 체크리스트로 스스로 점검합니다.",
        "spec": _rubric([
            "명암 지도(두 톤)부터 시작해, 완성 후에도 실눈으로 덩어리가 유지되는가",
            "모든 물체가 하나의 빛 방향을 따르는가",
            "명도가 5단계로 구분되고, 반사광이 밝은 면보다 어두운가",
            "접촉 그림자가 장면에서 가장 어둡고, 하이라이트가 가장 밝은가",
            "재질(종이·유리·천 등)에 따라 하이라이트 크기와 대비를 다르게 했는가",
        ]),
    },
    "demo": ["명암 지도 {n}"],
}


# Diagram framing: long shadows can leave the 800x640 diagram space. Every primitive of a lesson's steps and
# mistake gets one shared transform, so the three steps stay aligned with each other.
def _prim_pts(pr):
    if pr["shape"] == "POLYLINE":
        c = pr["points"]
        return list(zip(c[0::2], c[1::2]))
    if pr["shape"] == "DOT":
        return [(pr["x1"], pr["y1"])]
    return [(pr["x1"], pr["y1"]), (pr["x2"], pr["y2"])]


def _apply(pr, f):
    q = dict(pr)
    if pr["shape"] == "POLYLINE":
        pts = [f(x, y) for x, y in _prim_pts(pr)]
        q["points"] = [round(c, 1) for pt in pts for c in pt]
        q["x1"], q["y1"] = round(min(x for x, _ in pts), 1), round(min(y for _, y in pts), 1)
        q["x2"], q["y2"] = round(max(x for x, _ in pts), 1), round(max(y for _, y in pts), 1)
    elif pr["shape"] == "DOT":
        q["x1"], q["y1"] = (round(c, 1) for c in f(pr["x1"], pr["y1"]))
    else:
        (q["x1"], q["y1"]), (q["x2"], q["y2"]) = ((round(c, 1) for c in f(x, y)) for x, y in _prim_pts(pr))
    return q


for _lesson in LESSONS.values():
    _all = [pr for _, prims in _lesson["steps"] for pr in prims] + list(_lesson["mistake"][1])
    _f = _affine([_prim_pts(pr) for pr in _all], (24, 24, 776, 616))
    _lesson["steps"] = [(cap, [_apply(pr, _f) for pr in prims]) for cap, prims in _lesson["steps"]]
    _lesson["mistake"] = (_lesson["mistake"][0], [_apply(pr, _f) for pr in _lesson["mistake"][1]])
