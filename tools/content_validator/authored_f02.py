"""Authored content for track F02 (관찰과 형태).

Observation needs something to observe, so most exercises carry a `reference` model (grey lines
always shown on the practice canvas) and an objective target derived from it: the big enclosing
shape, a 1:1 or scaled copy, the negative spaces, a mirrored half, the visible contours of
overlapping shapes, a primitive breakdown. Real-object exercises are self-checked with an
exercise-specific checklist (`checklistKo`). Exercise space 1080x1080, diagram space 800x640.
"""

import math

from curriculum_geometry import (
    ACCENT, GOOD, GUIDE, INK, WRONG,
    arrow, convex_hull, cubic, dot, ellipse_pts, fit_into, flat, in_circle, in_rect, line,
    mirror_x, oval, poly, quad, rect, rect_pts, reflect, regular_polygon, segments_of, simplify,
    simplify_closed, transform, visible_runs,
)

R = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731


def _closed(p):
    return list(p) + [p[0]]


def _spec_segments(target_polys, reference_polys, tol=30.0, key_points=None, **extra):
    spec = {
        "targetType": "LINE_SEGMENTS",
        "segments": segments_of([R(p) for p in target_polys]),
        "tolerancePx": tol,
        "reference": [flat(p) for p in reference_polys],
    }
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    spec.update(extra)
    return spec


def _rubric(checklist, reference_polys=()):
    spec = {"targetType": "RUBRIC_COMPOSITION", "checklistKo": list(checklist)}
    if reference_polys:
        spec["reference"] = [flat(p) for p in reference_polys]
    return spec


def _to_diagram(polys, box):
    """Fits 1080-space polylines into a diagram box (x1, y1, x2, y2) in 800x640 space."""
    return fit_into(polys, box)


# ======================================================================================
# Reference models (1080 space)
# ======================================================================================

def _teapot(ox, oy, s=1.0):
    body = ellipse_pts(0, 0, 150, 110, 0, 40)
    spout = cubic((130, -10), (200, -30), (230, -110), (270, -140), 14)
    spout2 = cubic((140, 40), (220, 20), (250, -90), (282, -128), 14)
    handle = ellipse_pts(-150, -5, 70, 75, 0, 22, 100, 160)
    lid = quad((-70, -100), (0, -150), (70, -100), 12)
    knob = ellipse_pts(0, -150, 18, 14, 0, 14)
    base = [(-90, 100), (-100, 125), (100, 125), (90, 100)]
    return [transform(p, ox, oy, s) for p in (body, spout, spout2, handle, lid, knob, base)]


def _cat(ox, oy, s=1.0):
    head = ellipse_pts(0, -150, 70, 62, 0, 32)
    ear_l = [(-60, -185), (-55, -250), (-15, -205)]
    ear_r = [(60, -185), (55, -250), (15, -205)]
    body = cubic((-50, -95), (-160, 0), (-150, 160), (-80, 170), 18) + cubic((-80, 170), (0, 185), (80, 185), (110, 170), 12)[1:] \
        + cubic((110, 170), (150, 100), (130, -20), (50, -95), 18)[1:]
    tail = cubic((110, 160), (230, 150), (240, 40), (190, -20), 18)
    return [transform(p, ox, oy, s) for p in (head, ear_l, ear_r, body, tail)]


_CHAIR_SIDE = [(40, 0), (70, 0), (70, 200), (240, 200), (240, 230), (232, 230), (232, 380), (208, 380), (208, 230),
               (72, 230), (72, 380), (48, 380), (48, 230), (40, 230)]
_BOTTLE = [(60, 0), (100, 0), (100, 70), (140, 120), (140, 330), (20, 330), (20, 120), (60, 70)]
_GLASS = [(180, 180), (290, 180), (275, 330), (195, 330)]


def _lamp():
    shade = [(-90, 0), (90, 0), (140, 120), (-140, 120)]
    stem = [(0, 120), (0, 330)]
    base = ellipse_pts(0, 345, 90, 22, 0, 24)
    return [shade, stem, base]


_LAMP_KEYS = [(-90, 0), (90, 0), (140, 120), (-140, 120), (0, 120), (0, 330), (-90, 345), (90, 345)]


def _trophy():
    cup = cubic((-120, 0), (-120, 140), (-40, 190), (0, 190), 12) + cubic((0, 190), (40, 190), (120, 140), (120, 0), 12)[1:]
    rim = [(-120, 0), (120, 0)]
    stem = [(-15, 190), (-15, 270), (15, 270), (15, 190)]
    foot = [(-80, 300), (80, 300), (60, 270), (-60, 270), (-80, 300)]
    handle_l = ellipse_pts(-120, 70, 50, 55, 0, 14, 90, 180)
    handle_r = ellipse_pts(120, 70, 50, 55, 0, 14, -90, 180)
    return [cup, rim, stem, foot, handle_l, handle_r]


def _house():
    walls = [(0, 120), (300, 120), (300, 360), (0, 360), (0, 120)]
    roof = [(-30, 120), (150, 0), (330, 120)]
    door = [(120, 360), (120, 250), (180, 250), (180, 360)]
    win_l = [(30, 170), (90, 170), (90, 220), (30, 220), (30, 170)]
    win_r = [(210, 170), (270, 170), (270, 220), (210, 220), (210, 170)]
    return [walls, roof, door, win_l, win_r]


_ROOF_STAIRS = [(0, 260), (120, 140), (240, 260), (240, 200), (300, 200), (300, 140), (360, 140), (360, 80), (420, 80)]
_FOLD = [(0, 200), (70, 40), (130, 240), (230, 60), (260, 260), (380, 120)]

_VASE_HALF = cubic((540, 180), (470, 180), (470, 230), (490, 260), 10) + cubic((490, 260), (330, 380), (360, 620), (440, 760), 18)[1:] \
    + [(440, 760), (440, 800), (540, 800)]
_BELL_HALF = cubic((0, 0), (-40, 0), (-60, 30), (-62, 80), 10) + cubic((-62, 80), (-66, 200), (-90, 260), (-150, 300), 14)[1:] \
    + [(-150, 300), (-150, 330), (0, 330)]


def _fish():
    body = cubic((0, 120), (60, 20), (220, 20), (300, 120), 16) + cubic((300, 120), (220, 220), (60, 220), (0, 120), 16)[1:]
    tail = [(300, 120), (380, 60), (360, 120), (380, 180), (300, 120)]
    eye = ellipse_pts(70, 105, 10, 10, 0, 10)
    fin = [(150, 50), (190, 0), (210, 45)]
    return [body, tail, eye, fin]


def _bird():
    body = ellipse_pts(200, 220, 140, 90, -10, 32)
    head = ellipse_pts(330, 110, 55, 50, 0, 24)
    beak = [(380, 100), (440, 115), (382, 128)]
    tail = [(70, 230), (0, 180), (20, 260), (70, 250)]
    wing = cubic((130, 200), (200, 150), (290, 170), (300, 220), 12)
    legs = [(180, 305), (170, 380)], [(230, 305), (240, 380)]
    return [body, head, beak, tail, wing, *legs]


def _leaf():
    pts = []
    for i in range(41):
        t = i / 40
        y = -260 + 520 * t
        w = 150 * math.sin(math.pi * t) * (1 + 0.07 * math.sin(t * math.pi * 10))
        pts.append((w, y))
    right = pts
    left = [(-x, y) for x, y in reversed(pts)]
    outline = right + left[1:]
    midrib = [(0, -260), (0, 300)]
    veins = [[(0, -120), (90, -170)], [(0, 0), (110, -50)], [(0, 120), (90, 70)],
             [(0, -60), (-95, -110)], [(0, 60), (-105, 10)]]
    return [outline, midrib] + veins


def _sneaker():
    outline = [(0, 160), (10, 90), (60, 60), (140, 40), (180, 0), (240, 10), (260, 60), (330, 90), (440, 120), (470, 160), (460, 200), (10, 200), (0, 160)]
    sole = [(5, 175), (465, 175)]
    laces = [[(170, 30), (200, 70)], [(190, 20), (225, 60)], [(210, 15), (245, 55)]]
    return [outline, sole] + laces


def _bear():
    head = ellipse_pts(0, -150, 80, 72, 0, 32)
    ears = [ellipse_pts(-62, -210, 28, 28, 0, 16), ellipse_pts(62, -210, 28, 28, 0, 16)]
    body = ellipse_pts(0, 30, 110, 130, 0, 36)
    arms = [ellipse_pts(-115, -10, 34, 70, 25, 18), ellipse_pts(115, -10, 34, 70, -25, 18)]
    legs = [ellipse_pts(-70, 160, 45, 40, 0, 18), ellipse_pts(70, 160, 45, 40, 0, 18)]
    return [head] + ears + [body] + arms + legs


def _bear_contour():
    """A detailed single contour (with fur bumps) around the bear's union, used as the model."""
    occl = []
    parts = _bear()
    out = []
    for i, p in enumerate(parts):
        others = [parts[j] for j in range(len(parts)) if j != i]
        def inside(x, y, others=others):
            for q in others:
                xs = [a for a, _ in q]; ys = [b for _, b in q]
                cx, cy = sum(xs) / len(xs), sum(ys) / len(ys)
                rx, ry = (max(xs) - min(xs)) / 2, (max(ys) - min(ys)) / 2
                if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 < 0.97:
                    return True
            return False
        out += visible_runs(p[:-1], [inside])
    return out


def _bicycle():
    wheels = [ellipse_pts(0, 0, 110, 110, 0, 40), ellipse_pts(330, 0, 110, 110, 0, 40)]
    spokes = [[(0, 0), (110 * math.cos(a), 110 * math.sin(a))] for a in (0.3, 1.4, 2.5, 3.6, 4.7, 5.8)] + \
             [[(330, 0), (330 + 110 * math.cos(a), 110 * math.sin(a))] for a in (0.6, 1.7, 2.8, 3.9, 5.0, 6.1)]
    frame = [(0, 0), (130, -130), (290, -130), (330, 0), (160, 0), (0, 0)]
    seat_post = [(130, -130), (115, -175)]
    seat = [(85, -180), (150, -175)]
    fork = [(290, -130), (300, -185), (340, -195)]
    pedal = ellipse_pts(160, 0, 20, 20, 0, 12)
    return wheels + spokes + [frame, seat_post, seat, fork, pedal]


def _boot():
    return [[(0, 0), (90, 0), (95, 200), (200, 230), (230, 280), (230, 320), (0, 320), (0, 0)], [(0, 280), (230, 280)]]


def _key():
    ring = ellipse_pts(0, 0, 70, 70, 0, 32)
    hole = ellipse_pts(0, 0, 28, 28, 0, 18)
    shaft = [(70, -12), (330, -12), (330, 12), (300, 12), (300, 50), (270, 50), (270, 12), (240, 12), (240, 40), (215, 40), (215, 12), (70, 12)]
    return [ring, hole, shaft]


def _still_life():
    bottle = [(60, 0), (100, 0), (100, 70), (140, 120), (140, 330), (20, 330), (20, 120), (60, 70), (60, 0)]
    apple = ellipse_pts(220, 285, 50, 45, 0, 28)
    stem = [(220, 240), (230, 210)]
    box = [(290, 200), (420, 200), (420, 330), (290, 330), (290, 200)]
    box_top = [(290, 200), (330, 170), (450, 170), (420, 200)]
    box_side = [(420, 330), (450, 300), (450, 170)]
    table = [(-20, 330), (480, 330)]
    return [bottle, apple, stem, box, box_top, box_side, table]


# ======================================================================================
LESSONS = {}

# F02-01 큰 형태 찾기 ---------------------------------------------------------------------
_tp = _teapot(540, 560)
_tp_hull = simplify_closed(convex_hull([p for poly in _tp for p in poly]), 14)
_cat_m = _cat(540, 600)
_cat_hull = simplify_closed(convex_hull([p for poly in _cat_m for p in poly]), 14)
_d_tp = _to_diagram(_tp, (230, 140, 570, 500))
_d_tp_hull = simplify_closed(convex_hull([p for poly in _d_tp for p in poly]), 8)

LESSONS["F02-01"] = {
    "summary": "세부를 보기 전에 대상 전체를 감싸는 가장 큰 단순 형태를 먼저 찾아 크기와 위치를 정합니다.",
    "skill": "대상을 감싸는 큰 외접 형태를 찾아 화면 안의 크기와 위치를 먼저 정하는 능력",
    "minutes": 10,
    "theory": (
        "### 큰 형태 찾기 — 세부는 마지막이다\n"
        "관찰 드로잉에서 가장 흔한 실패는 눈에 띄는 세부(주전자 꼭지, 고양이 눈)부터 그리다 전체 크기와 위치가 틀어지는 것입니다. "
        "세부를 아무리 잘 그려도 큰 형태가 틀리면 다시 그려야 합니다.\n\n"
        "**방법**\n"
        "1. 눈을 반쯤 감고(실눈) 대상을 봅니다. 세부가 흐려지고 덩어리만 남습니다.\n"
        "2. 대상의 가장 바깥쪽 점들(맨 위, 맨 아래, 맨 왼쪽, 맨 오른쪽 등)을 찾습니다.\n"
        "3. 그 점들을 직선으로 이어 대상을 감싸는 **큰 다각형**을 그립니다. 고무줄로 대상을 감쌌다고 상상하면 됩니다.\n"
        "4. 이 큰 형태가 화면 안에 알맞은 크기로 들어갔는지 확인한 뒤에야 안쪽을 그립니다.\n\n"
        "**점검**: 큰 형태의 폭과 높이 비율이 대상과 같은가? 화면 가장자리에 너무 붙지 않았는가?"
    ),
    "why": "모든 관찰 드로잉은 큰 형태 → 중간 형태 → 세부 순서입니다. 큰 형태를 먼저 맞추면 이후 수정이 작아지고 화면 배치가 안정됩니다.",
    "review": "주변 물건 하나를 골라 실눈으로 보고, 감싸는 큰 다각형만 30초 안에 그려 보세요. 폭과 높이 비율을 실제와 비교합니다.",
    "steps": [
        ("1단계: 실눈으로 보면 세부가 사라지고 큰 덩어리만 남습니다.", [poly(p, GUIDE, 2) for p in _d_tp]),
        ("2단계: 가장 바깥쪽 점(위·아래·좌·우 끝)을 찾아 표시합니다.",
         [poly(p, GUIDE, 2) for p in _d_tp] + [dot(x, y) for x, y in _d_tp_hull]),
        ("3단계: 바깥 점들을 직선으로 이어 대상을 감싸는 큰 형태를 그립니다. 고무줄로 감싼 모양입니다.",
         [poly(p, GUIDE, 2) for p in _d_tp] + [poly(_closed(_d_tp_hull), GOOD, 4)]),
    ],
    "mistake": ("흔한 실수: 꼭지(세부)부터 크게 그리다 몸통이 화면 밖으로 밀려난 그림",
                [poly(p, WRONG, 3) for p in _to_diagram(_tp, (300, 60, 1100, 760))] + [rect(20, 20, 780, 620, GUIDE, 2)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 모델(주전자) 위에, 모델 전체를 감싸는 큰 다각형을 그리세요. 표시된 점은 가장 바깥쪽 지점입니다. 세부는 그리지 않습니다. 자동 평가: 큰 형태(외접 다각형)와의 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(_tp_hull)], _tp, tol=30.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "점 표시 없이, 회색 모델(앉은 고양이)을 감싸는 큰 다각형을 그리세요. 꼬리와 귀 끝까지 포함합니다. 자동 평가: 외접 다각형과의 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(_cat_hull)], _cat_m, tol=32.0),
    },
    "demo": ["모델을 감싸는 큰 다각형 한 바퀴"],
}

# F02-02 실루엣 관찰 ---------------------------------------------------------------------
_chair_ref = transform(_CHAIR_SIDE, 120, 330)
_chair_tgt = transform(_CHAIR_SIDE, 640, 330)
_bottle_ref = [transform(_BOTTLE, 80, 380), transform(_GLASS, 80, 380)]
_bottle_tgt = [transform(_BOTTLE, 580, 380), transform(_GLASS, 580, 380)]
_d_chair = _to_diagram([_closed(_CHAIR_SIDE)], (120, 140, 360, 520))[0]

LESSONS["F02-02"] = {
    "summary": "대상을 까맣게 칠한 그림자처럼 보고, 안쪽 정보 없이 바깥 윤곽(실루엣)만 정확히 옮깁니다.",
    "skill": "내부 디테일을 무시하고 대상의 실루엣 윤곽만 정확히 관찰해 옮기는 능력",
    "minutes": 12,
    "theory": (
        "### 실루엣 관찰 — 그림자로 본다\n"
        "실루엣은 대상을 검게 칠했을 때 남는 바깥 모양입니다. 안쪽의 무늬·명암·질감을 지우고 보면, 우리가 '안다고 생각하는' 모양이 아니라 "
        "**실제로 보이는** 모양이 드러납니다. 의자는 '네 다리가 있는 물건'이라는 지식 때문에 실제로는 가려진 다리까지 그리기 쉽습니다.\n\n"
        "**방법**\n"
        "1. 대상 안쪽을 검게 칠했다고 상상합니다.\n"
        "2. 윤곽선의 방향이 바뀌는 꺾임점을 순서대로 찾습니다.\n"
        "3. 한 꺾임점에서 다음 꺾임점까지의 **방향과 길이**를 모델과 비교하며 옮깁니다.\n\n"
        "**점검**: 다 그린 뒤 내 그림을 검게 칠했다고 상상했을 때, 모델의 실루엣과 같은 물건으로 읽히는가? "
        "좋은 캐릭터·소품 디자인은 실루엣만으로도 무엇인지 알아볼 수 있습니다."
    ),
    "why": "실루엣은 형태를 가장 빨리, 가장 정직하게 보는 방법입니다. 캐릭터·소품 디자인에서 '실루엣으로 읽히는가'는 핵심 평가 기준이기도 합니다.",
    "review": "방 안의 의자나 컵을 보고 실루엣만 1분 안에 그려 보세요. 그린 뒤 안쪽을 칠해 실제 물건과 같은 인상인지 비교합니다.",
    "steps": [
        ("1단계: 대상 안쪽을 검게 칠했다고 상상합니다. 무늬와 명암은 사라지고 바깥 모양만 남습니다.",
         [poly(_closed(_d_chair), INK, 6)]),
        ("2단계: 윤곽의 방향이 바뀌는 꺾임점을 순서대로 찾습니다.",
         [poly(_closed(_d_chair), GUIDE, 2)] + [dot(x, y) for x, y in _d_chair]),
        ("3단계: 꺾임점 사이의 방향과 길이를 모델과 비교하며 옆에 옮겨 그립니다.",
         [poly(_closed(_d_chair), GUIDE, 2), poly(_closed([(x + 300, y) for x, y in _d_chair]), GOOD, 4)]),
    ],
    "mistake": ("흔한 실수: '의자는 다리가 네 개'라는 지식 때문에 옆모습에서 보이지 않는 다리까지 그린 그림",
                [poly(_closed([(x + 300, y) for x, y in _d_chair]), WRONG, 3),
                 line(410, 440, 410, 520, WRONG, 3), line(560, 440, 560, 520, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [(640 + 40, 330), (640 + 40, 330 + 380)],
        "instructions": "왼쪽 회색 의자(옆모습)의 실루엣을 오른쪽에 같은 크기로 옮겨 그리세요. 표시된 두 점은 시작 기준(등받이 꼭대기와 다리 바닥)입니다. 자동 평가: 실루엣 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(_chair_tgt)], [_closed(_chair_ref)], tol=28.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 회색 병과 유리잔의 실루엣을 오른쪽에 같은 크기로 옮겨 그리세요. 두 물건 사이 간격도 맞춥니다. 자동 평가: 실루엣 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(p) for p in _bottle_tgt], [_closed(p) for p in _bottle_ref], tol=28.0),
    },
    "demo": ["의자 실루엣을 꺾임점 순서대로"],
}

# F02-03 음의 공간 -----------------------------------------------------------------------
_ox, _oy = 290, 260
_chair_front = [
    [(_ox + 100, _oy), (_ox + 100, _oy + 500)], [(_ox + 130, _oy), (_ox + 130, _oy + 500)],
    [(_ox + 370, _oy), (_ox + 370, _oy + 500)], [(_ox + 400, _oy), (_ox + 400, _oy + 500)],
    rect_pts(_ox + 100, _oy, _ox + 400, _oy + 30, 2), rect_pts(_ox + 100, _oy + 120, _ox + 400, _oy + 140, 2),
    rect_pts(_ox + 100, _oy + 260, _ox + 400, _oy + 290, 2), [(_ox + 40, _oy + 500), (_ox + 460, _oy + 500)],
]
_chair_front = [p if p[0] != p[-1] or len(p) < 3 else p for p in _chair_front]
_neg_chair = [_closed([(_ox + 130, _oy + 30), (_ox + 370, _oy + 30), (_ox + 370, _oy + 120), (_ox + 130, _oy + 120)]),
              _closed([(_ox + 130, _oy + 140), (_ox + 370, _oy + 140), (_ox + 370, _oy + 260), (_ox + 130, _oy + 260)]),
              _closed([(_ox + 130, _oy + 290), (_ox + 370, _oy + 290), (_ox + 370, _oy + 500), (_ox + 130, _oy + 500)])]
_tx, _ty = 260, 330
_table = [rect_pts(_tx, _ty, _tx + 560, _ty + 30, 3), rect_pts(_tx + 40, _ty + 30, _tx + 70, _ty + 360, 2),
          rect_pts(_tx + 490, _ty + 30, _tx + 520, _ty + 360, 2), rect_pts(_tx + 70, _ty + 230, _tx + 490, _ty + 250, 3),
          [(_tx - 40, _ty + 360), (_tx + 600, _ty + 360)]]
_mug_body = rect_pts(_tx + 120, _ty - 160, _tx + 230, _ty, 3)
_mug_handle_out = ellipse_pts(_tx + 230, _ty - 85, 55, 55, 0, 16, -90, 180)
_mug_hole = ellipse_pts(_tx + 230, _ty - 85, 28, 32, 0, 12, -90, 180) + [(_tx + 230, _ty - 117)]
_table_ref = [_closed(p) if len(p) > 4 else p for p in _table] + [_closed(_mug_body), _mug_handle_out]
_neg_table = [_closed([(_tx + 70, _ty + 30), (_tx + 490, _ty + 30), (_tx + 490, _ty + 230), (_tx + 70, _ty + 230)]),
              _closed([(_tx + 70, _ty + 250), (_tx + 490, _ty + 250), (_tx + 490, _ty + 360), (_tx + 70, _ty + 360)]),
              _mug_hole]

LESSONS["F02-03"] = {
    "summary": "물체 자체가 아니라 물체 사이·안쪽의 빈 공간(음의 공간)의 모양을 그려 비례를 바로잡습니다.",
    "skill": "물체 사이와 안쪽의 빈 공간을 독립된 형태로 보고 정확히 그리는 능력",
    "minutes": 12,
    "theory": (
        "### 음의 공간 — 빈 곳도 모양이다\n"
        "의자 다리 사이, 컵 손잡이 안쪽, 팔과 몸통 사이처럼 물체가 **없는** 곳에도 모양이 있습니다. 이를 음의 공간이라 합니다. "
        "물체는 '알고 있는 모양'으로 그리기 쉽지만, 빈 공간은 이름이 없어 선입견 없이 **보이는 그대로** 그리게 됩니다.\n\n"
        "**방법**\n"
        "1. 물체 대신 물체와 물체 사이에 갇힌 빈 영역을 찾습니다.\n"
        "2. 그 영역을 하나의 독립된 도형(사각형, 사다리꼴, D자 등)으로 보고 폭과 높이 비율을 잽니다.\n"
        "3. 빈 공간들을 먼저 그리면, 그 사이에 남은 것이 자연스럽게 물체가 됩니다.\n\n"
        "**점검**: 빈 공간의 폭·높이 비율이 모델과 같은가? 빈 공간끼리의 크기 차이(큰 칸과 작은 칸)가 보이는가? "
        "물체를 그린 뒤 음의 공간으로 검산하는 습관도 좋습니다."
    ),
    "why": "음의 공간은 비례 오류를 찾는 가장 강력한 검산 도구입니다. 인물의 팔과 허리 사이, 배경의 건물 사이 하늘 모양을 맞추면 전체 비례가 따라옵니다.",
    "review": "책상 아래 의자 다리 사이의 빈 공간만 3개 그려 보세요. 의자 자체는 그리지 않습니다.",
    "steps": [
        ("1단계: 물체(의자) 대신 물체 사이에 갇힌 빈 영역을 찾습니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_chair_front, (220, 80, 580, 580))]),
        ("2단계: 빈 영역 하나하나를 독립된 도형으로 보고 폭과 높이 비율을 잽니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_chair_front, (220, 80, 580, 580))]
         + [poly(p, GOOD, 4) for p in _to_diagram(_chair_front + _neg_chair, (220, 80, 580, 580))[-3:]]),
        ("3단계: 컵 손잡이 안쪽 같은 작은 빈 공간도 D자 모양으로 따로 봅니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram([_closed(_mug_body), _mug_handle_out, _mug_hole], (250, 160, 550, 480))[:2]]
         + [poly(_to_diagram([_closed(_mug_body), _mug_handle_out, _mug_hole], (250, 160, 550, 480))[2], GOOD, 4)]),
    ],
    "mistake": ("흔한 실수: 물체만 보고 그려 빈 공간의 비율이 틀어진 예(아래 칸이 너무 납작해 다리가 짧아짐)",
                [rect(260, 100, 540, 130, WRONG, 3), rect(260, 260, 540, 290, WRONG, 3), line(260, 100, 260, 380, WRONG, 3),
                 line(540, 100, 540, 380, WRONG, 3), rect(290, 290, 510, 380, WRONG, 3, True)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [(_ox + 130, _oy + 30), (_ox + 370, _oy + 500)],
        "instructions": "회색 의자(정면) 위에 의자가 아닌 빈 공간 세 칸(등받이 위 칸, 등받이 아래 칸, 다리 사이)의 윤곽만 그리세요. 자동 평가: 빈 공간 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_neg_chair, _chair_front, tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 탁자와 컵에서 빈 공간 세 곳(탁자 상판과 가로대 사이, 가로대와 바닥 사이, 컵 손잡이 안쪽)의 윤곽을 그리세요. 자동 평가: 빈 공간 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_neg_table, _table_ref, tol=26.0),
    },
    "demo": ["위 칸", "가운데 칸", "다리 사이"],
}

# F02-04 기준점 잡기 ---------------------------------------------------------------------
_lamp_ref = [transform(p, 280, 330) for p in _lamp()]
_lamp_key_tgt = transform(_LAMP_KEYS, 780, 330)
_lamp_tgt_path = [_lamp_key_tgt[0], _lamp_key_tgt[1], _lamp_key_tgt[2], _lamp_key_tgt[3], _lamp_key_tgt[0]], \
    [_lamp_key_tgt[4], _lamp_key_tgt[5]], [_lamp_key_tgt[6], _lamp_key_tgt[5], _lamp_key_tgt[7]]
_troph_ref = [transform(p, 290, 300) for p in _trophy()]
_troph_keys = [(-120, 0), (120, 0), (0, 190), (-80, 300), (80, 300)]
_troph_tgt_paths = [transform([_troph_keys[0], _troph_keys[2], _troph_keys[1], _troph_keys[0]], 780, 340, 0.8, 0, 0),
                    transform([_troph_keys[2], (0, 270)], 780, 340, 0.8, 0, 0),
                    transform([_troph_keys[3], _troph_keys[4]], 780, 340, 0.8, 0, 0)]

LESSONS["F02-04"] = {
    "summary": "형태를 그리기 전에 꼭짓점·끝점 같은 기준점을 먼저 찍고, 기준점끼리의 관계로 위치를 맞춥니다.",
    "skill": "대상의 핵심 기준점을 골라 서로의 위치 관계로 옮겨 찍는 능력",
    "minutes": 12,
    "theory": (
        "### 기준점 잡기 — 선보다 점이 먼저\n"
        "선으로 바로 형태를 그리면 오차가 선을 따라 계속 쌓입니다. 먼저 형태의 **기준점**(꼭짓점, 끝점, 가장 튀어나온 곳)을 점으로 찍고 "
        "점들의 위치가 맞는지 확인한 뒤 선으로 이으면, 오차가 점 하나에 갇혀 쉽게 고칠 수 있습니다.\n\n"
        "**순서**\n"
        "1. **닻 점 두 개**를 먼저 정합니다(보통 맨 위와 맨 아래). 이 두 점이 그림 전체의 크기를 정합니다.\n"
        "2. 다른 기준점은 닻 점을 기준으로 '얼마나 아래, 얼마나 옆'인지 비교해 찍습니다.\n"
        "3. 같은 높이에 있는 점들(수평으로 정렬된 점)과 같은 세로선 위에 있는 점들을 찾으면 위치 확인이 쉬워집니다.\n"
        "4. 점이 다 맞은 뒤에 선으로 잇습니다.\n\n"
        "**점검**: 모든 점이 닻 점 사이의 올바른 비율 위치에 있는가?"
    ),
    "why": "기준점은 관찰 드로잉의 뼈대입니다. 인체(머리·어깨·골반·무릎), 얼굴(눈·코·입), 건물(모서리)도 같은 방식으로 잡습니다.",
    "review": "책상 위 물건 하나에서 기준점 6개를 골라 점만 찍고, 점끼리의 높이 관계가 실제와 맞는지 확인해 보세요.",
    "steps": [
        ("1단계: 닻 점 두 개(맨 위와 맨 아래)를 먼저 정합니다. 그림의 전체 크기가 여기서 정해집니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram([transform(q, 0, 0) for q in _lamp()], (300, 100, 500, 560))]
         + [dot(x, y, GOOD, 8) for x, y in _to_diagram([_LAMP_KEYS], (300, 100, 500, 560))[0][::7]]),
        ("2단계: 나머지 기준점을 닻 점과의 높이·폭 관계로 찍습니다. 같은 높이의 점끼리 수평선으로 확인합니다.",
         [dot(x, y) for x, y in _to_diagram([_LAMP_KEYS], (300, 100, 500, 560))[0]]
         + [line(220, _to_diagram([_LAMP_KEYS], (300, 100, 500, 560))[0][2][1], 580, _to_diagram([_LAMP_KEYS], (300, 100, 500, 560))[0][2][1], GUIDE, 2, True)]),
        ("3단계: 점이 맞은 것을 확인한 뒤 선으로 잇습니다.",
         [poly(p, GOOD, 3) for p in _to_diagram(list(_lamp_tgt_path), (300, 100, 500, 560))]),
    ],
    "mistake": ("흔한 실수: 점 없이 선부터 그려 아래로 갈수록 오차가 쌓여 받침이 한쪽으로 쏠린 예",
                [poly([(320, 100), (480, 100), (540, 220), (260, 220), (320, 100)], WRONG, 3),
                 line(400, 220, 440, 520, WRONG, 3), poly(ellipse_pts(480, 540, 90, 22, 0, 24), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_lamp_key_tgt[0], _lamp_key_tgt[7]],
        "instructions": "왼쪽 회색 램프의 기준점 8개를 오른쪽에 같은 크기로 옮기고 선으로 이으세요(갓 사다리꼴, 기둥, 받침 양끝). 표시된 두 점이 닻 점입니다. 자동 평가: 기준점을 이은 선의 편차와 길이 충족률.",
        "spec": _spec_segments(list(_lamp_tgt_path), _lamp_ref, tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 회색 트로피의 기준점(컵 입구 양끝, 컵 바닥 중앙, 받침 양끝)을 오른쪽에 0.8배 크기로 옮기고, 입구-바닥 삼각형·기둥·받침선으로 이으세요. 자동 평가: 기준선 편차와 길이 충족률.",
        "spec": _spec_segments(_troph_tgt_paths, _troph_ref, tol=28.0),
    },
    "demo": ["갓 사다리꼴", "기둥", "받침 양끝"],
}

# F02-05 상대 길이 재기 ------------------------------------------------------------------
_bt = [(60, 0), (100, 0), (100, 70), (140, 120), (140, 330), (20, 330), (20, 120), (60, 70)]
_bt_ref = transform(_bt, 120, 360)
_bt_tgt = transform(_bt, 580, 240, 1.6, 0, 0)
_house_ref = [transform(p, 90, 380) for p in _house()]
_house_tgt = [transform(p, 640, 470, 0.7, 0, 0) for p in _house()]

LESSONS["F02-05"] = {
    "summary": "한 부분의 길이를 '단위'로 정하고 다른 길이를 그 단위의 몇 배인지로 재어 크기를 바꿔도 비례를 유지합니다.",
    "skill": "기준 단위로 상대 길이를 재어 확대·축소해도 비례를 유지하는 능력",
    "minutes": 15,
    "theory": (
        "### 상대 길이 재기 — 단위로 잰다\n"
        "그림은 실제 크기와 다르게 그리는 경우가 대부분이라 '몇 cm'가 아니라 **비율**이 중요합니다. 한 부분을 단위로 정하고 "
        "나머지를 '단위의 몇 배'로 재면 크기를 바꿔도 비례가 유지됩니다.\n\n"
        "**연필 측정법(실물 관찰)**\n"
        "1. 팔을 쭉 펴고(팔꿈치를 고정해 매번 같은 거리) 연필을 세웁니다.\n"
        "2. 연필 끝을 단위 부분(예: 병 너비)의 한쪽에, 엄지를 다른 쪽에 맞춥니다.\n"
        "3. 그 길이로 다른 부분(병 높이)이 몇 번 들어가는지 셉니다.\n\n"
        "**화면에서**: 모델의 너비를 1로 두면 병 높이는 약 2.75입니다. 그림을 1.6배로 키우면 모든 길이가 1.6배가 되지만, "
        "'높이 = 너비 × 2.75' 관계는 그대로입니다.\n\n"
        "**점검**: 단위로 쓴 부분과 가장 긴 부분의 비율이 모델과 같은가? 짧은 부분(병목)을 실제보다 크게 그리는 경향이 있으니 특히 확인하세요."
    ),
    "why": "인체는 '머리 몇 개 높이', 얼굴은 '눈 몇 개 간격'처럼 단위 비율로 그립니다. 상대 길이 재기는 모든 비례 작업의 기본 도구입니다.",
    "review": "주변의 병이나 컵을 연필 측정법으로 재서 너비 대비 높이 비율을 숫자로 적고, 그 비율대로 크게 한 번 작게 한 번 그려 보세요.",
    "steps": [
        ("1단계: 한 부분(병 몸통 너비)을 단위 1로 정합니다.",
         [poly(_closed(p), GUIDE, 2) for p in _to_diagram([_bt], (300, 80, 500, 580))]
         + [line(*_to_diagram([[(20, 345), (140, 345)]], (300, 80, 500, 580))[0][0], *_to_diagram([[(20, 345), (140, 345)]], (300, 80, 500, 580))[0][1], ACCENT, 4)]),
        ("2단계: 단위가 다른 길이(높이)에 몇 번 들어가는지 셉니다. 병 높이는 너비의 약 2.75배입니다.",
         [poly(_closed(p), GUIDE, 2) for p in _to_diagram([_bt], (300, 80, 500, 580))]
         + [line(560, 80 + i * 500 / 2.75, 560, 80 + (i + 1) * 500 / 2.75 - 6, ACCENT, 4) for i in range(2)]
         + [line(560, 80 + 2 * 500 / 2.75, 560, 580, ACCENT, 4)]),
        ("3단계: 크기를 바꿔 그려도 '높이 = 너비 × 2.75' 관계를 지킵니다.",
         [poly(_closed(p), GUIDE, 2) for p in _to_diagram([_bt], (120, 300, 220, 580))]
         + [poly(_closed(p), GOOD, 4) for p in _to_diagram([_bt], (380, 60, 640, 600))]),
    ],
    "mistake": ("흔한 실수: 확대하면서 병목만 원래 크기로 그려(부분마다 다른 배율) 비례가 무너진 병",
                [poly(_closed([(60, 0), (100, 0), (100, 70), (190, 140), (190, 520), (-30, 520), (-30, 140), (60, 70)]), WRONG, 3)
                 if False else poly(_closed(transform([(60, 0), (100, 0), (100, 70), (190, 140), (190, 520), (-30, 520), (-30, 140), (60, 70)], 340, 60)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [(_bt_tgt[4][0], _bt_tgt[4][1]), (_bt_tgt[5][0], _bt_tgt[4][1])],
        "instructions": "왼쪽 회색 병을 오른쪽에 1.6배 크기로 그리세요. 표시된 두 점(바닥 양끝)이 새 너비입니다. 너비를 단위로 높이와 병목 위치를 재서 맞춥니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(_bt_tgt)], [_closed(_bt_ref)], tol=30.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 회색 집 정면을 오른쪽에 0.7배 크기로 그리세요(벽, 지붕, 문, 창 2개). 벽 너비를 단위로 문과 창의 위치·크기를 잽니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_house_tgt, _house_ref, tol=26.0),
    },
    "demo": ["1.6배 병 윤곽"],
}

# F02-06 각도 비교 -----------------------------------------------------------------------
_rs_ref = transform(_ROOF_STAIRS, 70, 160)
_rs_tgt = transform(_ROOF_STAIRS, 560, 560)
_fold_ref = transform(_FOLD, 80, 120)
_fold_tgt = transform(_FOLD, 560, 640)

LESSONS["F02-06"] = {
    "summary": "기울어진 선의 각도를 수평·수직 기준선과 비교해 읽고, 같은 각도로 옮겨 그립니다.",
    "skill": "수평·수직 기준과 비교해 선의 기울기를 읽고 같은 각도로 재현하는 능력",
    "minutes": 12,
    "theory": (
        "### 각도 비교 — 수평·수직과 견준다\n"
        "사람의 눈은 각도를 숫자로 잘 읽지 못하지만, **기준선과의 차이**는 잘 봅니다. 그래서 기울어진 선은 항상 수평선이나 수직선과 견주어 읽습니다.\n\n"
        "**방법**\n"
        "1. 연필(또는 펜)을 수평으로 들고 모델의 기울어진 선 끝에 댑니다.\n"
        "2. 연필과 선 사이에 생기는 '쐐기' 모양의 각을 봅니다. 시계 바늘로 읽어도 좋습니다(F01-03).\n"
        "3. 연필을 그 각도 그대로 유지한 채 종이로 옮겨 같은 쐐기를 만듭니다.\n"
        "4. 지붕·계단처럼 여러 각이 이어질 때는 **각도가 바뀌는 점**을 먼저 찍고, 각 구간을 하나씩 비교합니다.\n\n"
        "**흔한 경향**: 사람은 가파른 각을 실제보다 완만하게, 완만한 각을 실제보다 수평에 가깝게 그리는 경향이 있습니다(각도 평균화). "
        "가장 가파른 선과 가장 완만한 선을 먼저 비교하세요."
    ),
    "why": "지붕의 경사, 팔다리의 기울기, 원근선의 수렴 각은 모두 각도 비교로 잡습니다. 각도가 맞아야 형태의 긴장감과 원근이 살아납니다.",
    "review": "주변의 기울어진 것(열린 노트북 화면, 계단 난간)을 연필 기준으로 각도만 읽어 짧은 선 3개로 옮겨 보세요.",
    "steps": [
        ("1단계: 연필을 수평으로 대고 기울어진 선과 만드는 쐐기 모양의 각을 봅니다.",
         [line(150, 400, 450, 400, GUIDE, 2, True), line(150, 400, 400, 200, GOOD, 4), poly(ellipse_pts(150, 400, 90, 90, 0, 10, -39, 39), ACCENT, 3)]),
        ("2단계: 각도가 바뀌는 점을 먼저 찍고, 구간마다 수평·수직과 비교합니다.",
         [poly(_to_diagram([_ROOF_STAIRS], (120, 120, 680, 520))[0], GUIDE, 2)]
         + [dot(x, y) for x, y in _to_diagram([_ROOF_STAIRS], (120, 120, 680, 520))[0]]),
        ("3단계: 같은 쐐기를 유지한 채 옆으로 옮겨 그립니다.",
         [poly(_to_diagram([_ROOF_STAIRS], (80, 140, 380, 360))[0], GUIDE, 2), poly(_to_diagram([_ROOF_STAIRS], (420, 300, 720, 520))[0], GOOD, 4)]),
    ],
    "mistake": ("흔한 실수: 가파른 지붕을 완만하게 그려 각도가 평균화된 예(회색 모델 대비)",
                [poly(_to_diagram([_ROOF_STAIRS], (80, 140, 380, 360))[0], GUIDE, 2),
                 poly(_to_diagram([[(0, 260), (120, 200), (240, 260), (240, 220), (300, 220), (300, 180), (360, 180), (360, 140), (420, 140)]], (420, 340, 720, 500))[0], WRONG, 4)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_rs_tgt[0]],
        "instructions": "왼쪽 위 회색 지붕+계단 선을 오른쪽 아래에 같은 크기로 옮겨 그리세요. 표시된 점이 시작점입니다. 각 구간의 기울기를 수평·수직과 비교하며 긋습니다. 자동 평가: 경로 편차와 길이 충족률.",
        "spec": _spec_segments([_rs_tgt], [_rs_ref], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 위 회색 접힌 종이 선(각도가 모두 다른 5구간)을 오른쪽 아래에 같은 크기로 옮겨 그리세요. 가장 가파른 구간과 가장 완만한 구간을 먼저 비교하세요. 자동 평가: 경로 편차와 길이 충족률.",
        "spec": _spec_segments([_fold_tgt], [_fold_ref], tol=28.0),
    },
    "demo": ["시작점에서 구간마다 각도를 비교하며"],
}

# F02-07 중심축과 대칭 -------------------------------------------------------------------
_vase_ref = [_VASE_HALF, [(540, 140), (540, 840)]]
_vase_tgt = mirror_x(_VASE_HALF, 540)
_bell_axis_a, _bell_axis_b = (560, 220), (560 + 330 * math.sin(math.radians(15)), 220 + 330 * math.cos(math.radians(15)))
_bell_local = [(x, y) for x, y in _BELL_HALF]
_rot = math.radians(-15)
_bell_ref_half = [(560 + x * math.cos(_rot) - y * math.sin(_rot), 220 + x * math.sin(_rot) + y * math.cos(_rot)) for x, y in _bell_local]
_bell_axis = [_bell_axis_a, (560 + 420 * math.sin(math.radians(15)), 220 + 420 * math.cos(math.radians(15)))]
_bell_tgt = reflect(_bell_ref_half, _bell_axis[0], _bell_axis[1])

LESSONS["F02-07"] = {
    "summary": "중심축을 먼저 긋고 축에서 같은 거리의 점을 대칭으로 옮겨, 좌우가 맞는 대칭 형태를 만듭니다.",
    "skill": "중심축(기울어진 축 포함)을 기준으로 반쪽 형태를 대칭으로 옮기는 능력",
    "minutes": 15,
    "theory": (
        "### 중심축과 대칭 — 축에서 같은 거리\n"
        "꽃병, 컵, 종, 정면 얼굴처럼 좌우 대칭인 물체는 **중심축**을 먼저 그으면 훨씬 쉬워집니다. 대칭이란 축의 한쪽 점과 반대쪽 점이 "
        "축에서 **같은 거리, 같은 높이**에 있다는 뜻입니다.\n\n"
        "**방법**\n"
        "1. 중심축을 먼저 긋습니다. 물체가 기울어 있으면 축도 기울입니다.\n"
        "2. 반쪽 윤곽에서 폭이 가장 넓은 곳·좁은 곳·꺾이는 곳을 고릅니다.\n"
        "3. 각 점에서 축에 **수직으로** 선을 그어 반대편 같은 거리에 짝 점을 찍습니다(축이 기울면 수직선도 함께 기웁니다).\n"
        "4. 짝 점들을 이어 반대쪽 윤곽을 완성합니다.\n\n"
        "**점검**: 좌우의 가장 넓은 폭이 같은 높이에 있는가? 기울어진 축일 때 짝 점을 수평으로 옮기는 실수를 하지 않았는가?"
    ),
    "why": "그릇·병·건물 정면·얼굴처럼 대칭 구조가 흔합니다. 축 기준 대칭은 F03 입체의 단면과 H03 얼굴 비례로 그대로 이어집니다.",
    "review": "컵 하나를 중심축부터 그리고, 폭이 가장 넓은 곳·좁은 곳 3군데에서 좌우 거리가 같은지 확인해 보세요.",
    "steps": [
        ("1단계: 중심축을 먼저 긋고 반쪽 윤곽의 주요 점(가장 넓은 곳, 좁은 곳, 꺾이는 곳)을 고릅니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_vase_ref, (200, 60, 600, 600))[:1]]
         + [line(400, 40, 400, 620, ACCENT, 2, True)]),
        ("2단계: 각 점에서 축에 수직으로, 반대편 같은 거리에 짝 점을 찍습니다.",
         [poly(_to_diagram(_vase_ref, (200, 60, 600, 600))[0], GUIDE, 2), line(400, 40, 400, 620, ACCENT, 2, True)]
         + [line(x, y, 800 - x, y, GUIDE, 1, True) for x, y in _to_diagram(_vase_ref, (200, 60, 600, 600))[0][::8]]
         + [dot(800 - x, y) for x, y in _to_diagram(_vase_ref, (200, 60, 600, 600))[0][::8]]),
        ("3단계: 짝 점을 이어 반대쪽을 완성합니다. 축이 기울면 짝 점도 기운 수직 방향으로 옮깁니다.",
         [poly(_to_diagram(_vase_ref, (200, 60, 600, 600))[0], GUIDE, 2), line(400, 40, 400, 620, ACCENT, 2, True),
          poly([(800 - x, y) for x, y in _to_diagram(_vase_ref, (200, 60, 600, 600))[0]], GOOD, 4)]),
    ],
    "mistake": ("흔한 실수: 기울어진 축인데 짝 점을 수평으로 옮겨 반쪽이 비틀린 종",
                [line(380, 60, 470, 580, ACCENT, 2, True), poly(_to_diagram([_bell_ref_half], (150, 60, 470, 580))[0], GUIDE, 2),
                 poly([(2 * 425 - x, y) for x, y in _to_diagram([_bell_ref_half], (150, 60, 470, 580))[0]], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_vase_tgt[0], _vase_tgt[-1]],
        "instructions": "회색 꽃병의 왼쪽 반쪽을 중심축(세로선)에 대해 대칭으로 옮겨 오른쪽 반쪽을 그리세요. 폭이 넓은 곳·좁은 곳에서 축까지의 거리를 맞춥니다. 자동 평가: 대칭 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments([_vase_tgt], _vase_ref, tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 15° 기울어진 축을 가진 회색 종의 반쪽을 축에 대해 대칭으로 옮겨 나머지 반쪽을 그리세요. 짝 점은 축에 수직인 방향(함께 기운 방향)으로 옮깁니다. 자동 평가: 대칭 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments([_bell_tgt], [_bell_ref_half, _bell_axis], tol=28.0),
    },
    "demo": ["대칭 반쪽: 위에서 아래로"],
}

# F02-08 겹침과 가려짐 -------------------------------------------------------------------
_circles = [(400, 520, 170), (600, 470, 150), (700, 640, 160)]  # front -> back
_circle_pts = [ellipse_pts(cx, cy, r, r, 0, 90)[:-1] for cx, cy, r in _circles]
_vis_circles = []
for i, pts in enumerate(_circle_pts):
    occ = [in_circle(*_circles[j]) for j in range(i)]
    _vis_circles += visible_runs(pts, occ)
_rects = [(560, 480, 860, 760), (360, 360, 640, 620), (220, 220, 520, 480)]  # front -> back
_rect_pts = [rect_pts(*r, 30) for r in _rects]
_vis_rects = []
for i, pts in enumerate(_rect_pts):
    occ = [in_rect(*_rects[j]) for j in range(i)]
    _vis_rects += visible_runs(pts, occ)
_d_circ = [(300, 330, 120), (440, 290, 105), (510, 410, 115)]

LESSONS["F02-08"] = {
    "summary": "앞의 물체가 뒤의 물체를 가리는 겹침을 보고, 실제로 보이는 윤곽만 그려 앞뒤 관계를 만듭니다.",
    "skill": "겹친 물체의 앞뒤 순서를 읽고 보이는 윤곽만 정확히 그리는 능력",
    "minutes": 12,
    "theory": (
        "### 겹침과 가려짐 — 보이는 선만 그린다\n"
        "두 물체가 겹치면 앞의 물체는 윤곽이 **끊기지 않고**, 뒤의 물체는 앞 물체와 만나는 곳에서 윤곽이 **끊깁니다**. "
        "이 끊김 하나만으로도 보는 사람은 앞뒤를 즉시 이해합니다. 겹침은 원근보다도 강한 깊이 단서입니다.\n\n"
        "**방법**\n"
        "1. 가장 앞의 물체를 먼저 완전한 윤곽으로 그립니다.\n"
        "2. 그다음 물체는 앞 물체 안으로 들어가는 부분을 그리지 않습니다. 선이 앞 물체의 윤곽에 **닿는 곳에서 정확히 멈춥니다**.\n"
        "3. 뒤로 갈수록 같은 규칙을 반복합니다.\n\n"
        "**T자 교차**: 뒤 물체의 선이 앞 물체의 윤곽에 닿아 멈추면 T자 모양 교차가 생깁니다. T자가 정확해야 앞뒤가 또렷합니다. "
        "선이 조금 넘치면 앞뒤가 모호해지고, 모자라면 틈이 생겨 떠 보입니다."
    ),
    "why": "인물의 팔이 몸통을 가리는 곳, 정물의 과일 더미, 배경의 건물 겹침 등 깊이 표현의 기본입니다. 선화(라인아트) 정리에서도 가장 자주 쓰는 규칙입니다.",
    "review": "컵 세 개를 겹쳐 놓고(또는 상상하고) 앞에서부터 순서대로, 보이는 윤곽만 그려 보세요. T자 교차가 정확한지 확인합니다.",
    "steps": [
        ("1단계: 가장 앞의 원을 끊기지 않은 완전한 윤곽으로 그립니다.",
         [oval(cx - r, cy - r, cx + r, cy + r, GUIDE, 2, True) for cx, cy, r in _d_circ[1:]]
         + [oval(_d_circ[0][0] - _d_circ[0][2], _d_circ[0][1] - _d_circ[0][2], _d_circ[0][0] + _d_circ[0][2], _d_circ[0][1] + _d_circ[0][2], GOOD, 4)]),
        ("2단계: 두 번째 원은 앞 원의 윤곽에 닿는 곳에서 멈춥니다(T자 교차).",
         [oval(_d_circ[0][0] - _d_circ[0][2], _d_circ[0][1] - _d_circ[0][2], _d_circ[0][0] + _d_circ[0][2], _d_circ[0][1] + _d_circ[0][2], INK, 3)]
         + [poly(r, GOOD, 4) for r in visible_runs(ellipse_pts(*_d_circ[1][:2], _d_circ[1][2], _d_circ[1][2], 0, 72)[:-1], [in_circle(*_d_circ[0])])]),
        ("3단계: 가장 뒤의 원은 앞의 두 원 모두에 가려진 부분을 빼고 그립니다.",
         [oval(_d_circ[0][0] - _d_circ[0][2], _d_circ[0][1] - _d_circ[0][2], _d_circ[0][0] + _d_circ[0][2], _d_circ[0][1] + _d_circ[0][2], INK, 3)]
         + [poly(r, INK, 3) for r in visible_runs(ellipse_pts(*_d_circ[1][:2], _d_circ[1][2], _d_circ[1][2], 0, 72)[:-1], [in_circle(*_d_circ[0])])]
         + [poly(r, GOOD, 4) for r in visible_runs(ellipse_pts(*_d_circ[2][:2], _d_circ[2][2], _d_circ[2][2], 0, 72)[:-1], [in_circle(*_d_circ[0]), in_circle(*_d_circ[1])])]),
    ],
    "mistake": ("흔한 실수: 가려진 선까지 모두 그려 앞뒤를 알 수 없는 원 세 개(투명하게 겹친 것처럼 보임)",
                [oval(cx - r, cy - r, cx + r, cy + r, WRONG, 3) for cx, cy, r in _d_circ]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색으로 겹쳐 있는 원 세 개 중 왼쪽 원이 가장 앞, 오른쪽 아래 원이 가장 뒤입니다. 앞에서부터 순서대로, 실제로 보이는 윤곽만 그리세요(가려진 선은 그리지 않음). 자동 평가: 보이는 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_vis_circles, [_closed(p) for p in _circle_pts], tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색으로 겹친 사각형 세 개를 그리세요. 오른쪽 아래가 가장 앞, 왼쪽 위가 가장 뒤입니다. 보이는 윤곽만 그리고 T자 교차에서 정확히 멈춥니다. 자동 평가: 보이는 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_vis_rects, [_closed(p) for p in _rect_pts], tol=24.0),
    },
    "demo": ["보이는 윤곽 {n}"],
}

# F02-09 격자 모작 -----------------------------------------------------------------------
def _grid(x0, y0, cell, n):
    lines = []
    for i in range(n + 1):
        lines.append([(x0 + i * cell, y0), (x0 + i * cell, y0 + n * cell)])
        lines.append([(x0, y0 + i * cell), (x0 + n * cell, y0 + i * cell)])
    return lines


_fish_ref = [transform(p, 70, 370) for p in fit_into(_fish(), (0, 0, 380, 300))]
_fish_tgt = [transform(p, 560, 370) for p in fit_into(_fish(), (0, 0, 380, 300))]
_grid_l = _grid(60, 330, 130, 3)
_grid_r = _grid(550, 330, 130, 3)
_bird_ref = [transform(p, 50, 200) for p in fit_into(_bird(), (10, 10, 390, 390))]
_bird_tgt = [[(500 + x * 1.2, 380 + y * 1.2) for x, y in p] for p in fit_into(_bird(), (10, 10, 390, 390))]
_grid_bl = _grid(50, 200, 100, 4)
_grid_br = _grid(500, 380, 120, 4)

LESSONS["F02-09"] = {
    "summary": "모델과 종이에 같은 격자를 긋고, 칸 단위로 선이 칸의 어디를 지나는지 옮겨 복잡한 형태를 정확히 모작합니다.",
    "skill": "격자 칸을 기준으로 선의 위치를 옮겨 복잡한 형태를 정확히 모작하는 능력",
    "minutes": 20,
    "theory": (
        "### 격자 모작 — 큰 문제를 작은 칸으로 쪼갠다\n"
        "복잡한 형태를 한 번에 옮기기 어려울 때, 모델과 종이에 같은 개수의 격자를 그으면 문제가 '이 칸 안에서 선이 어디를 지나는가'로 작아집니다. "
        "르네상스 화가들도 벽화 확대에 쓴 오래된 방법입니다.\n\n"
        "**방법**\n"
        "1. 모델과 종이에 **같은 개수**의 격자를 긋습니다. 칸 크기는 달라도 됩니다(확대·축소).\n"
        "2. 선이 격자선과 만나는 점을 찾습니다. '이 칸의 위쪽 변을 왼쪽에서 1/3 지점에서 지난다'처럼 읽습니다.\n"
        "3. 종이의 같은 칸, 같은 비율 위치에 점을 찍습니다.\n"
        "4. 칸 안의 곡선 모양을 보며 점들을 잇습니다.\n\n"
        "**주의**: 격자는 관찰을 돕는 비계(임시 발판)입니다. 칸 하나하나만 보다 전체 흐름이 끊기기 쉬우니, 마지막에 격자를 무시하고 전체 윤곽의 흐름을 한 번 다듬으세요."
    ),
    "why": "격자 모작은 비례 감각을 훈련하는 가장 확실한 방법이고, 큰 그림으로 확대하거나 참고 자료를 옮길 때 실제로 쓰입니다.",
    "review": "엽서나 사진 위에 3×3 격자를 상상하고, 종이에 같은 격자를 그려 한 칸씩 옮겨 보세요. 마지막에 전체 흐름을 다듬습니다.",
    "steps": [
        ("1단계: 모델과 종이에 같은 개수의 격자를 긋습니다(칸 크기는 달라도 됨).",
         [poly(p, GUIDE, 1) for p in _to_diagram(_grid_l + _fish_ref, (40, 140, 380, 480))[:8]]
         + [poly(p, INK, 3) for p in _to_diagram(_grid_l + _fish_ref, (40, 140, 380, 480))[8:]]
         + [poly(p, GUIDE, 1) for p in _to_diagram(_grid_r, (420, 140, 760, 480))]),
        ("2단계: 선이 격자선과 만나는 점을 찾아, 종이의 같은 칸 같은 비율 위치에 찍습니다.",
         [poly(p, GUIDE, 1) for p in _to_diagram(_grid_r, (420, 140, 760, 480))]
         + [dot(x, y) for x, y in _to_diagram([_fish_tgt[0]], (420 + 340 * 0.04, 140 + 340 * 0.1, 760 - 340 * 0.04, 480 - 340 * 0.1))[0][::6]]),
        ("3단계: 칸 안의 곡선 모양을 보며 점을 잇고, 마지막에 전체 흐름을 다듬습니다.",
         [poly(p, GUIDE, 1) for p in _to_diagram(_grid_r, (420, 140, 760, 480))]
         + [poly(p, GOOD, 3) for p in _to_diagram(_fish_tgt, (430, 170, 750, 450))]),
    ],
    "mistake": ("흔한 실수: 칸마다 따로 그려 칸 경계에서 선이 어긋나고 꺾인 모작",
                [poly(p, GUIDE, 1) for p in _to_diagram(_grid_r, (220, 140, 560, 480))]
                 + [poly([(260, 330), (330, 240), (333, 252), (370, 220), (480, 230), (476, 244), (530, 320)], WRONG, 3),
                    poly([(260, 330), (340, 410), (336, 398), (480, 420), (484, 410), (530, 320)], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [(_fish_tgt[0][0][0], _fish_tgt[0][0][1])],
        "instructions": "왼쪽 3×3 격자 속 회색 물고기를 오른쪽 같은 크기 격자에 옮겨 그리세요(몸통, 꼬리, 눈, 지느러미). 선이 격자선과 만나는 위치를 칸 단위로 비교합니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_fish_tgt, _fish_ref + _grid_l + _grid_r, tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 4×4 격자(작은 칸) 속 회색 새를 오른쪽 4×4 격자(큰 칸, 1.2배)에 옮겨 그리세요. 칸 크기가 달라도 '칸 안의 비율 위치'는 같습니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_bird_tgt, _bird_ref + _grid_bl + _grid_br, tol=26.0),
    },
    "demo": ["몸통", "꼬리", "눈", "지느러미"],
}

# F02-10 외곽선 관찰 ---------------------------------------------------------------------
_leaf_ref = [transform(p, 260, 540) for p in _leaf()]
_leaf_tgt = [transform(p, 780, 540) for p in _leaf()]
_snk_ref = [transform(p, 40, 180) for p in _sneaker()]
_snk_tgt = [transform(p, 560, 640, 1.0) for p in _sneaker()]

LESSONS["F02-10"] = {
    "summary": "외곽선의 작은 굴곡과 안쪽 구조선(잎맥, 밑창 선)을 관찰해, 형태의 특징이 살아 있는 윤곽을 옮깁니다.",
    "skill": "외곽선의 굴곡과 안쪽 구조선을 관찰해 형태의 특징을 살려 옮기는 능력",
    "minutes": 15,
    "theory": (
        "### 외곽선 관찰 — 윤곽을 천천히 따라간다\n"
        "실루엣(F02-02)이 큰 모양이었다면, 외곽선 관찰은 그 윤곽을 **천천히 따라가며** 작은 굴곡과 리듬을 읽는 연습입니다. "
        "잎 가장자리의 물결, 운동화 앞코의 둥근 정도처럼 작은 굴곡이 그 물체다움을 만듭니다.\n\n"
        "**방법(윤곽 따라 보기)**\n"
        "1. 시선을 윤곽선 위 한 점에 두고, 개미가 기어가듯 천천히 윤곽을 따라갑니다. 손도 같은 속도로 움직입니다.\n"
        "2. 윤곽이 들어가는 곳과 나오는 곳, 곡선이 직선으로 바뀌는 곳을 놓치지 않습니다.\n"
        "3. 외곽을 다 그린 뒤 안쪽 **구조선**(잎맥, 밑창 경계선)을 그립니다. 구조선은 형태가 어떻게 생겼는지 설명하는 선입니다.\n"
        "4. 구조선이 외곽과 만나는 위치를 모델과 비교합니다.\n\n"
        "**점검**: 굴곡의 개수와 위치가 모델과 같은가? 모든 굴곡을 같은 크기로 그려 '패턴'처럼 만들지 않았는가?"
    ),
    "why": "관찰한 굴곡을 살린 외곽선이 사실감과 개성을 만듭니다. 인체 근육 윤곽, 옷 주름 가장자리, 식물·동물 묘사의 기초입니다.",
    "review": "나뭇잎 하나를 보고 윤곽을 천천히 따라가며 그린 뒤 잎맥을 넣어 보세요. 가장자리 굴곡의 개수를 세어 실제와 비교합니다.",
    "steps": [
        ("1단계: 시선을 윤곽 위 한 점에 두고 천천히 따라가며, 들어가고 나오는 굴곡을 놓치지 않습니다.",
         [poly(_to_diagram(_leaf(), (250, 60, 550, 600))[0], GOOD, 3), arrow(560, 200, 545, 260, ACCENT)]),
        ("2단계: 외곽을 다 그린 뒤 안쪽 구조선(가운데 잎맥)을 긋습니다.",
         [poly(p, INK, 3) for p in _to_diagram(_leaf(), (250, 60, 550, 600))[:1]] + [poly(_to_diagram(_leaf(), (250, 60, 550, 600))[1], GOOD, 4)]),
        ("3단계: 곁가지 잎맥이 외곽·가운데 잎맥과 만나는 위치를 모델과 비교하며 넣습니다.",
         [poly(p, INK, 3) for p in _to_diagram(_leaf(), (250, 60, 550, 600))[:2]] + [poly(p, GOOD, 3) for p in _to_diagram(_leaf(), (250, 60, 550, 600))[2:]]),
    ],
    "mistake": ("흔한 실수: 굴곡을 모두 같은 크기로 그려 톱니 패턴이 된 잎, 잎맥이 외곽까지 닿지 않아 떠 있는 예",
                [poly([(math.copysign(1, (i % 2) - 0.5) * 6 + 150 * math.sin(math.pi * i / 30) + 400, 60 + i * 18) for i in range(31)], WRONG, 3),
                 poly([(400 - 150 * math.sin(math.pi * i / 30) + math.copysign(1, (i % 2) - 0.5) * 6, 60 + i * 18) for i in range(31)], WRONG, 3),
                 line(400, 60, 400, 600, WRONG, 3), line(400, 250, 460, 220, WRONG, 2), line(400, 380, 340, 350, WRONG, 2)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_leaf_tgt[1][0], _leaf_tgt[1][1]],
        "instructions": "왼쪽 회색 잎을 오른쪽에 같은 크기로 그리세요: 외곽(가장자리 굴곡 포함) → 가운데 잎맥 → 곁가지 잎맥 5개. 표시된 두 점은 잎자루와 잎끝입니다. 자동 평가: 외곽·잎맥 편차와 길이 충족률.",
        "spec": _spec_segments(_leaf_tgt, _leaf_ref, tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위쪽 회색 운동화(옆모습)를 아래쪽에 같은 크기로 그리세요: 외곽선 → 밑창 경계선 → 끈 3줄. 앞코의 둥근 정도와 발목 높이를 특히 비교합니다. 자동 평가: 외곽·구조선 편차와 길이 충족률.",
        "spec": _spec_segments(_snk_tgt, _snk_ref, tol=26.0),
    },
    "demo": ["외곽선 → 가운데 잎맥", "곁가지 잎맥 1", "곁가지 잎맥 2", "곁가지 잎맥 3", "곁가지 잎맥 4", "곁가지 잎맥 5"],
}

# F02-11 단순 도형 분해 ------------------------------------------------------------------
_bear_ref = [transform(p, 540, 560) for p in _bear_contour()]
_bear_tgt = [transform(p, 540, 560) for p in _bear()]
_bird_full = [transform(p, 300, 300) for p in _bird()]
_bird_prims = [transform(p, 300, 300) for p in (
    ellipse_pts(200, 220, 140, 90, -10, 32), ellipse_pts(330, 110, 55, 50, 0, 24),
    [(380, 100), (440, 115), (382, 128), (380, 100)], [(70, 230), (0, 180), (20, 260), (70, 230)])]

LESSONS["F02-11"] = {
    "summary": "복잡해 보이는 대상을 원·타원·사각형·삼각형 같은 단순 도형의 조합으로 분해해 구조를 잡습니다.",
    "skill": "대상을 단순 도형의 조합으로 분해해 크기와 위치 관계를 잡는 능력",
    "minutes": 15,
    "theory": (
        "### 단순 도형 분해 — 모든 것은 도형의 조합\n"
        "곰 인형은 '머리 원 + 귀 원 둘 + 몸통 타원 + 팔다리 타원 넷'으로 볼 수 있습니다. 대상을 단순 도형으로 분해하면 "
        "털, 무늬 같은 세부에 흔들리지 않고 각 부분의 **크기·위치·방향**을 먼저 맞출 수 있습니다.\n\n"
        "**방법**\n"
        "1. 가장 큰 덩어리(몸통)를 먼저 하나의 도형으로 봅니다.\n"
        "2. 그다음 큰 덩어리(머리)를 도형으로 보고, 몸통과의 크기 비(예: 머리 폭 = 몸통 폭의 3/4)와 위치를 맞춥니다.\n"
        "3. 작은 부분(귀, 팔다리)은 큰 도형에 '붙어 있는' 도형으로 봅니다. 기울기(타원의 방향)도 관찰합니다.\n"
        "4. 도형끼리 겹치는 정도를 확인합니다. 머리와 몸통이 얼마나 겹치는지가 목의 길이를 정합니다.\n\n"
        "F01에서 익힌 원·타원·다각형이 여기서 관찰 도구가 됩니다."
    ),
    "why": "캐릭터·동물·소품의 밑그림은 단순 도형 분해에서 시작합니다. 도형 단계에서 비례가 맞으면 세부는 그 위에 얹기만 하면 됩니다.",
    "review": "주변의 인형이나 물건 하나를 원·타원·사각형만으로 5개 이하의 도형으로 분해해 그려 보세요.",
    "steps": [
        ("1단계: 털과 굴곡이 있는 복잡한 외곽을 보고, 가장 큰 덩어리(몸통)를 타원 하나로 봅니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_bear_contour(), (250, 60, 550, 600))]
         + [poly(_to_diagram(_bear(), (250, 60, 550, 600))[3], GOOD, 4)]),
        ("2단계: 머리를 원으로 보고 몸통과의 크기 비와 겹치는 정도를 맞춥니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_bear_contour(), (250, 60, 550, 600))]
         + [poly(_to_diagram(_bear(), (250, 60, 550, 600))[i], GOOD, 4) for i in (0, 3)]),
        ("3단계: 귀·팔·다리를 큰 도형에 붙은 작은 원·타원으로 보고, 타원의 기울기까지 관찰합니다.",
         [poly(p, GOOD, 3) for p in _to_diagram(_bear(), (250, 60, 550, 600))]),
    ],
    "mistake": ("흔한 실수: 도형 크기 비를 보지 않아 머리가 몸통만큼 커지고, 팔 타원의 기울기를 무시한 분해",
                [oval(300, 60, 500, 260, WRONG, 3), oval(300, 230, 500, 470, WRONG, 3), oval(240, 260, 300, 380, WRONG, 3), oval(500, 260, 560, 380, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 곰 인형 외곽 위에, 곰을 이루는 단순 도형 8개(머리 원, 귀 원 2, 몸통 타원, 팔 타원 2, 다리 타원 2)를 그리세요. 표시된 점은 각 도형의 위치 힌트입니다. 자동 평가: 도형 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_bear_tgt, _bear_ref, tol=26.0,
                               key_points=[(sum(x for x, _ in p) / len(p), sum(y for _, y in p) / len(p)) for p in _bear_tgt]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 새 위에 새를 이루는 단순 도형 4개(몸통 타원, 머리 원, 부리 삼각형, 꼬리 삼각형)를 그리세요. 몸통 타원의 기울기를 관찰합니다. 자동 평가: 도형 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_bird_prims, _bird_full, tol=26.0),
    },
    "demo": ["머리 원", "왼쪽 귀", "오른쪽 귀", "몸통 타원", "왼팔", "오른팔", "왼다리", "오른다리"],
}

# F02-12 복잡한 사물 단순화 ---------------------------------------------------------------
_bike_ref = [transform(p, 360, 640) for p in _bicycle()]
_bike_tgt = [transform(p, 360, 640) for p in (ellipse_pts(0, 0, 110, 110, 0, 40), ellipse_pts(330, 0, 110, 110, 0, 40),
                                              [(0, 0), (130, -130), (290, -130), (330, 0), (160, 0), (0, 0)])]

LESSONS["F02-12"] = {
    "summary": "부품이 많은 사물에서 형태를 결정하는 핵심 구조만 남기고, 나머지는 나중으로 미뤄 단순화합니다.",
    "skill": "복잡한 사물에서 형태를 결정하는 핵심 구조를 골라 단순화하는 능력",
    "minutes": 20,
    "theory": (
        "### 복잡한 사물 단순화 — 무엇을 빼도 그 물건인가\n"
        "자전거에는 바퀴살, 체인, 브레이크, 페달이 있지만 '두 바퀴와 삼각형 몸체'만 있어도 자전거로 읽힙니다. "
        "단순화란 **그것을 빼면 더 이상 그 물건이 아닌 구조**만 남기는 판단입니다.\n\n"
        "**순서**\n"
        "1. 사물을 보고 '이것이 없으면 이 물건이 아니다'인 부분을 3~5개 고릅니다(자전거: 바퀴 둘, 몸체 삼각형).\n"
        "2. 그 부분들의 크기·위치 관계를 단순 도형으로 정확히 잡습니다.\n"
        "3. 나머지(바퀴살, 안장, 페달)는 구조가 맞은 뒤에 얹습니다. 처음부터 그리지 않습니다.\n\n"
        "**판단 기준**: 단순화한 그림만 보고도 다른 사람이 물건을 맞힐 수 있는가? 핵심 구조의 비례(두 바퀴 사이 거리 대 바퀴 지름)가 맞는가?"
    ),
    "why": "배경 소품, 탈것, 기계 같은 복잡한 대상을 빠르게 그리려면 핵심 구조를 고르는 눈이 필요합니다. 콘셉트 아트와 웹툰 배경 작업의 기본입니다.",
    "review": "주방 기구나 가전 하나를 골라 핵심 구조 3~5개만으로 1분 안에 그리고, 다른 사람이 무엇인지 맞힐 수 있는지 물어보세요.",
    "steps": [
        ("1단계: 부품이 많은 사물(자전거)을 보고 '빼면 자전거가 아닌' 부분을 고릅니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_bicycle(), (100, 160, 700, 480))]),
        ("2단계: 핵심 구조(바퀴 두 개와 몸체 삼각형)만 단순 도형으로 정확히 잡습니다.",
         [poly(p, GUIDE, 1) for p in _to_diagram(_bicycle(), (100, 160, 700, 480))]
         + [poly(p, GOOD, 4) for p in _to_diagram(_bicycle(), (100, 160, 700, 480))[:2]]
         + [poly(_to_diagram(_bicycle(), (100, 160, 700, 480))[14], GOOD, 4)]),
        ("3단계: 구조가 맞은 뒤에 안장·핸들·페달 같은 부속을 얹습니다.",
         [poly(p, INK, 3) for p in _to_diagram(_bicycle(), (100, 160, 700, 480))[:2]]
         + [poly(p, INK, 3) for p in _to_diagram(_bicycle(), (100, 160, 700, 480))[14:]]),
    ],
    "mistake": ("흔한 실수: 바퀴살부터 그리다 두 바퀴 크기와 간격이 달라진 자전거",
                [oval(100, 260, 300, 460, WRONG, 3), oval(470, 300, 630, 460, WRONG, 3)]
                + [line(200, 360, 200 + 100 * math.cos(a), 360 + 100 * math.sin(a), WRONG, 1) for a in (0.3, 1.2, 2.1, 3.0, 3.9, 4.8, 5.7)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [(360, 640), (690, 640)],
        "instructions": "회색 자전거 위에 핵심 구조만 그리세요: 바퀴 원 2개와 몸체 삼각형(뒷바퀴 축-안장 아래-핸들 아래-앞바퀴 축-페달). 바퀴살·안장·페달은 그리지 않습니다. 표시된 점은 두 바퀴의 중심입니다. 자동 평가: 핵심 구조 편차와 길이 충족률.",
        "spec": _spec_segments(_bike_tgt, _bike_ref, tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 관찰: 주변의 복잡한 사물(전기 주전자, 선풍기, 의자, 신발 등) 하나를 직접 보며 핵심 구조 3~5개만으로 그리세요. 부속은 마지막에 2개까지만 얹습니다. 자가 점검 항목으로 확인합니다.",
        "spec": _rubric([
            "핵심 구조를 3~5개로 골랐고, 그 외 부속은 2개 이하로 제한했는가",
            "핵심 구조끼리의 크기 비(예: 손잡이 대 몸체)가 실물과 비슷한가",
            "다른 사람이 단순화한 그림만 보고 물건을 맞힐 수 있는가",
            "세부부터 그리지 않고 큰 구조 → 부속 순서를 지켰는가",
        ]),
    },
    "demo": ["뒷바퀴", "앞바퀴", "몸체 삼각형"],
}

# F02-13 좌우 반전 점검 ------------------------------------------------------------------
_boot_ref = [transform(p, 120, 360) for p in _boot()]
_boot_tgt = [mirror_x(transform(p, 120, 360), 540) for p in _boot()]

LESSONS["F02-13"] = {
    "summary": "그림을 좌우로 뒤집어 보면 익숙해진 눈이 놓친 기울어짐과 비례 오류가 드러납니다. 반전으로 점검하고 고칩니다.",
    "skill": "좌우 반전으로 익숙해진 눈을 깨워 비례·기울기 오류를 찾아 고치는 능력",
    "minutes": 15,
    "theory": (
        "### 좌우 반전 점검 — 낯선 눈으로 다시 본다\n"
        "오래 그린 그림은 눈이 익숙해져 오류가 보이지 않습니다. 그림을 **좌우로 뒤집으면** 뇌가 처음 보는 그림처럼 받아들여, "
        "한쪽으로 기운 얼굴, 짝짝이 눈, 쏠린 구도가 갑자기 드러납니다.\n\n"
        "**방법**\n"
        "1. 그리는 중간중간(큰 형태를 잡은 뒤, 세부를 넣기 전) 좌우 반전으로 봅니다.\n"
        "2. 반전된 그림에서 '이상하다'고 느끼는 곳을 바로 표시합니다. 처음 2~3초의 인상이 가장 정확합니다.\n"
        "3. 원래 방향으로 돌아와 표시한 곳을 고칩니다.\n\n"
        "**도구**: 이 앱의 실습 캔버스 아래 '좌우 반전 보기'를 켜면 그림이 뒤집혀 보입니다(보기 전용, 반전 중에는 그릴 수 없음). "
        "종이 그림은 거울에 비추거나 종이를 뒤집어 빛에 비춰 봅니다.\n\n"
        "**반전 감각 훈련**: 형태를 좌우 반대로 그리는 연습 자체도 형태를 '외운 모양'이 아니라 '보이는 관계'로 이해하게 합니다."
    ),
    "why": "전문 작가들도 작업 중 수시로 캔버스를 반전합니다. 반전 점검 습관 하나로 얼굴·인체·구도의 치우침 대부분을 잡을 수 있습니다.",
    "review": "최근에 그린 그림 하나를 좌우 반전해서 2초 안에 이상해 보이는 곳 두 군데를 찾아 적어 보세요.",
    "steps": [
        ("1단계: 큰 형태를 잡은 뒤, 세부를 넣기 전에 좌우 반전으로 봅니다.",
         [poly(p, INK, 3) for p in _to_diagram(_boot(), (180, 120, 380, 520))]
         + [arrow(420, 320, 560, 320, ACCENT)]
         + [poly(mirror_x(p, 400), GUIDE, 3) for p in _to_diagram(_boot(), (180, 120, 380, 520))]),
        ("2단계: 반전된 그림에서 처음 2~3초에 이상하다고 느낀 곳을 표시합니다.",
         [poly(mirror_x(p, 400), INK, 3) for p in _to_diagram(_boot(), (180, 120, 380, 520))] + [oval(400, 300, 560, 440, WRONG, 3, True)]),
        ("3단계: 원래 방향으로 돌아와 표시한 곳을 고칩니다.",
         [poly(p, GOOD, 3) for p in _to_diagram(_boot(), (180, 120, 380, 520))]),
    ],
    "mistake": ("흔한 실수: 반전 없이 계속 그려, 기울어진 얼굴 축과 짝짝이 눈을 끝까지 알아채지 못한 예",
                [oval(260, 100, 540, 520, WRONG, 3), line(410, 100, 380, 520, WRONG, 2, True),
                 oval(310, 250, 380, 290, WRONG, 3), oval(430, 230, 500, 280, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_boot_tgt[0][0], _boot_tgt[0][5]],
        "instructions": "왼쪽 회색 장화를 좌우로 뒤집은 모양으로 오른쪽에 그리세요(앞코가 왼쪽을 향하도록). 화면 가운데를 거울이라고 생각합니다. 그린 뒤 '좌우 반전 보기'로 모델과 비교해 보세요. 자동 평가: 반전 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_boot_tgt, _boot_ref, tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 관찰: 정면에서 본 대칭 사물(컵, 의자, 가방)이나 자기 얼굴(거울)을 그리세요. 큰 형태를 잡은 뒤 '좌우 반전 보기'로 한 번, 다 그린 뒤 한 번 점검하고 고칩니다. 자가 점검 항목으로 확인합니다.",
        "spec": _rubric([
            "큰 형태 단계와 완성 단계에서 각각 좌우 반전으로 점검했는가",
            "반전했을 때 중심축이 한쪽으로 기울어 보이지 않는가",
            "반전했을 때 좌우 짝(눈, 손잡이, 다리)의 크기·높이가 맞는가",
            "반전 점검에서 찾은 문제를 원래 방향에서 실제로 고쳤는가",
        ]),
    },
    "demo": ["반전 장화 외곽", "밑창 경계선"],
}

# F02-14 기억으로 재구성 -----------------------------------------------------------------
_key_ref = [transform(p, 300, 540) for p in _key()]
_house2 = [transform(p, 380, 380, 1.1, 0, 0) for p in _house()]

LESSONS["F02-14"] = {
    "summary": "모델을 충분히 관찰해 구조로 기억하고, 모델이 사라진 뒤 기억만으로 같은 위치·크기에 재구성합니다.",
    "skill": "관찰한 형태를 구조로 기억해 모델 없이 위치·비례를 재구성하는 능력",
    "minutes": 15,
    "theory": (
        "### 기억으로 재구성 — 보는 것과 아는 것을 잇는다\n"
        "관찰 드로잉의 최종 목표는 '보고 베끼기'가 아니라 **이해해서 기억하기**입니다. 형태를 구조로 이해하면 모델 없이도 다시 그릴 수 있고, "
        "이것이 상상화와 캐릭터 디자인의 바탕이 됩니다.\n\n"
        "**관찰 단계(30초)**\n"
        "1. 큰 형태(F02-01)와 단순 도형 분해(F02-11)로 구조를 말로 정리합니다. 예: '원 하나에 긴 막대, 막대 끝에 이빨 둘'.\n"
        "2. 핵심 비율 두세 개를 외웁니다. 예: '막대 길이 = 고리 지름의 약 2배', '이빨은 막대 끝 1/3 구간'.\n"
        "3. 위치 기준을 외웁니다. 예: '고리 중심은 화면 왼쪽 1/3, 세로 가운데'.\n\n"
        "**재구성 단계**: 모델이 사라지면 큰 구조 → 비율 → 세부 순서로 그립니다. 기억나지 않는 세부는 지어내지 말고 비워 둡니다.\n\n"
        "**복기**: 다 그린 뒤 모델과 비교해, 무엇을 정확히 기억했고 무엇을 틀렸는지 적습니다. 틀린 부분이 다음 관찰의 목표가 됩니다."
    ),
    "why": "기억 드로잉은 관찰을 '이해'로 바꾸는 훈련입니다. 크로키, 캐릭터 일관성 유지, 참고 자료 없이 그리는 능력이 여기서 자랍니다.",
    "review": "오늘 본 물건 하나를 30초 관찰 후 보지 않고 그리고, 다시 보며 틀린 비율 하나를 적어 두세요. 내일 같은 물건으로 반복합니다.",
    "steps": [
        ("1단계: 30초 동안 구조를 말로 정리합니다(고리 원 + 막대 + 이빨 둘).",
         [poly(p, GUIDE, 2) for p in _to_diagram(_key(), (120, 220, 680, 420))]),
        ("2단계: 핵심 비율을 외웁니다. 막대 길이는 고리 지름의 약 2배, 이빨은 막대 끝 1/3 구간에 있습니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_key(), (120, 220, 680, 420))]
         + [line(120, 450, 280, 450, ACCENT, 4), line(280, 450, 680, 450, GOOD, 4)]),
        ("3단계: 모델 없이 큰 구조 → 비율 → 세부 순서로 재구성하고, 모델과 비교해 복기합니다.",
         [poly(p, GOOD, 3) for p in _to_diagram(_key(), (140, 240, 660, 400))]),
    ],
    "mistake": ("흔한 실수: 관찰 없이 '열쇠 기호'를 그려 막대가 짧고 이빨 위치가 틀린 그림(기억이 아니라 상징)",
                [oval(140, 260, 300, 420, WRONG, 3), rect(300, 320, 480, 360, WRONG, 3), rect(440, 360, 470, 400, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "NONE",
        "instructions": "회색 열쇠를 30초 동안 관찰하세요(구조와 비율을 말로 정리). 준비되면 그리기 시작하세요 — 첫 획을 긋는 순간 모델이 사라집니다. 모델이 있던 같은 위치·같은 크기로 기억해서 그립니다. 자동 평가: 모델 윤곽과의 편차와 길이 충족률.",
        "spec": _spec_segments([_closed(p) if p[0] != p[-1] else p for p in _key_ref], _key_ref, tol=34.0, hideReferenceWhileDrawing=True),
    },
    "I": {
        "policy": "OBJECTIVE", "guide": "NONE",
        "instructions": "회색 집 정면(벽, 지붕, 문, 창 2개)을 30초 관찰한 뒤 그리기 시작하세요. 첫 획에서 모델이 사라집니다. 문과 창의 위치 비율을 특히 기억하세요. 자동 평가: 모델 윤곽과의 편차와 길이 충족률.",
        "spec": _spec_segments(_house2, _house2, tol=34.0, hideReferenceWhileDrawing=True),
    },
    "demo": ["고리", "고리 구멍", "막대와 이빨"],
}

# F02-15 관찰 드로잉 종합 ---------------------------------------------------------------
_sl_ref = [transform(p, 40, 300, 0.95, 0, 0) for p in _still_life()]
_sl_tgt = [transform(p, 560, 560, 0.95, 0, 0) for p in _still_life()]

LESSONS["F02-15"] = {
    "summary": "큰 형태 → 기준점 → 상대 길이·각도 → 음의 공간 검산 → 겹침 → 반전 점검의 순서로 정물 한 장을 완성합니다.",
    "skill": "관찰 도구를 순서대로 사용해 여러 물체의 정물을 비례에 맞게 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 관찰 드로잉 종합 — 도구를 순서대로 쓴다\n"
        "이 트랙의 도구를 한 장의 정물에 모두 씁니다. 각각은 이미 익혔으니, 이번 단원의 핵심은 **순서**와 **검산**입니다.\n\n"
        "**순서**\n"
        "1. **큰 형태**: 물체 무리 전체를 감싸는 큰 형태로 화면 배치를 정합니다(F02-01).\n"
        "2. **기준점**: 각 물체의 맨 위·맨 아래·좌우 끝을 점으로 찍습니다(F02-04).\n"
        "3. **상대 길이·각도**: 한 물체를 단위로 다른 물체의 크기와 기울기를 잽니다(F02-05, 06).\n"
        "4. **음의 공간 검산**: 물체 사이 빈 공간의 모양으로 간격을 확인합니다(F02-03).\n"
        "5. **겹침**: 앞 물체부터 보이는 윤곽만 정리합니다(F02-08).\n"
        "6. **반전 점검**: 좌우 반전으로 치우침을 찾고 고칩니다(F02-13).\n\n"
        "**평가 안내**: 가이드 실습(모델 옮기기)은 윤곽 편차로 자동 평가합니다. 실물 정물(독립 실습)은 체크리스트로 스스로 점검합니다."
    ),
    "why": "트랙 전체의 관찰 도구를 한 번에 쓰는 첫 정물입니다. 이후 명암(F05)과 정물·재질(S01) 작업은 이 밑그림 위에서 진행됩니다.",
    "review": "오늘 그린 정물을 좌우 반전해 보고, 순서 중 건너뛴 단계가 있었는지 확인하세요. 다음에는 그 단계를 의식적으로 넣어 다시 그립니다.",
    "steps": [
        ("1단계: 물체 무리 전체를 감싸는 큰 형태와 테이블 선으로 화면 배치를 정합니다.",
         [poly(_closed(simplify_closed(convex_hull([p for q in _to_diagram(_still_life(), (120, 80, 680, 560)) for p in q]), 10)), GOOD, 3)]
         + [poly(_to_diagram(_still_life(), (120, 80, 680, 560))[6], GUIDE, 2)]),
        ("2단계: 물체마다 기준점을 찍고 병 높이를 단위로 사과·상자의 크기와 간격을 잽니다.",
         [poly(p, GUIDE, 2) for p in _to_diagram(_still_life(), (120, 80, 680, 560))]
         + [dot(x, y) for x, y in (_to_diagram(_still_life(), (120, 80, 680, 560))[0][0],
                                    _to_diagram(_still_life(), (120, 80, 680, 560))[0][5],
                                    _to_diagram(_still_life(), (120, 80, 680, 560))[3][0],
                                    _to_diagram(_still_life(), (120, 80, 680, 560))[3][2])]),
        ("3단계: 앞 물체부터 보이는 윤곽을 정리하고, 반전 점검 후 완성합니다.",
         [poly(p, INK, 3) for p in _to_diagram(_still_life(), (120, 80, 680, 560))]),
    ],
    "mistake": ("흔한 실수: 병부터 자세히 그리다 사과와 상자가 들어갈 자리가 없어 작게 구겨 넣은 정물",
                [poly(_closed([(100, 40), (180, 40), (180, 160), (260, 240), (260, 600), (20, 600), (20, 240), (100, 160)]), WRONG, 3),
                 oval(280, 540, 330, 590, WRONG, 3), rect(350, 530, 420, 600, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "keyPoints": [_sl_tgt[6][0], _sl_tgt[6][1]],
        "instructions": "왼쪽 위 회색 정물(병, 사과, 상자, 테이블 선)을 오른쪽 아래에 같은 크기로 옮겨 그리세요. 큰 형태 → 기준점 → 상대 길이 → 음의 공간 검산 → 보이는 윤곽 순서로 진행합니다. 표시된 점은 테이블 선 양끝입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec_segments(_sl_tgt, _sl_ref, tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 정물: 집에 있는 물건 3개(높이가 다른 것 포함)를 겹치게 놓고 직접 보며 그리세요. 이 트랙의 순서를 지키고, 체크리스트로 스스로 점검합니다(약 30분).",
        "spec": _rubric([
            "큰 형태로 화면 배치를 먼저 정해 세 물체가 모두 여유 있게 들어갔는가",
            "한 물체를 단위로 다른 물체의 높이·폭 비율을 쟀는가",
            "물체 사이 빈 공간(음의 공간)의 모양으로 간격을 검산했는가",
            "겹친 곳에서 뒤 물체의 선이 앞 물체 윤곽에서 정확히 멈췄는가",
            "좌우 반전으로 점검하고 찾은 문제를 고쳤는가",
        ]),
    },
    "demo": ["병", "사과", "사과 꼭지", "상자 정면 → 윗면", "상자 옆면", "테이블 선"],
}
