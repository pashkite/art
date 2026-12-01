"""Authored content for track F04 (원근법).

Every target is computed with a real pinhole camera (solid3d.PerspectiveCamera): horizon at eye
level, vanishing points from edge directions, visible edges with perspective back-face tests,
occlusion between solids, reflections as mirrored solids. References show the horizon, vanishing
point marks and the given starting edges. Exercise space 1080x1080; diagrams reuse the exercise
geometry scaled into 800x640.
"""

import math

import solid3d as s3
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, dot, flat, line, poly, segments_of
from solid3d import PerspectiveCamera as PCam

K = 0.58  # exercise -> diagram scale
R = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731


def D(p):
    return (400 + (p[0] - 540) * K, 320 + (p[1] - 540) * K)


def DP(polys, color=INK, width=3, dashed=False):
    return [poly([D(q) for q in p], color, width, dashed) for p in polys if len(p) >= 2]


def _spec(target, reference, tol=26.0, key_points=None, **extra):
    spec = {"targetType": "LINE_SEGMENTS", "segments": segments_of([R(p) for p in target]), "tolerancePx": tol,
            "reference": [flat(p) for p in reference]}
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    spec.update(extra)
    return spec


def _rubric(checklist):
    return {"targetType": "RUBRIC_COMPOSITION", "checklistKo": list(checklist)}


def clip(a, b, x0=0.0, y0=0.0, x1=1080.0, y1=1080.0):
    """Liang-Barsky clip of segment a-b to the canvas; None if outside."""
    dx, dy = b[0] - a[0], b[1] - a[1]
    t0, t1 = 0.0, 1.0
    for p, q in ((-dx, a[0] - x0), (dx, x1 - a[0]), (-dy, a[1] - y0), (dy, y1 - a[1])):
        if abs(p) < 1e-12:
            if q < 0:
                return None
            continue
        r = q / p
        if p < 0:
            t0 = max(t0, r)
        else:
            t1 = min(t1, r)
    if t0 > t1:
        return None
    return [(a[0] + dx * t0, a[1] + dy * t0), (a[0] + dx * t1, a[1] + dy * t1)]


def horizon(cam, x0=0, x1=1080):
    y = cam.horizon_y()
    return [(x0, y), (x1, y)]


def vp_mark(p, r=14):
    return [[(p[0] - r, p[1]), (p[0] + r, p[1])], [(p[0], p[1] - r), (p[0], p[1] + r)]]


def vps(cam, dirs):
    return [cam.vanishing_point(d) for d in dirs]


def seg3(cam, a, b, n=1):
    pts = [tuple(a[i] + (b[i] - a[i]) * k / n for i in range(3)) for k in range(n + 1)]
    return [cam.project(p) for p in pts]


def visible_vertices(solid, cam):
    facing = [cam.facing_at(solid.normal(f), s3._face_centroid(solid, f)) for f in solid.faces]
    return [cam.project(v) for i, v in enumerate(solid.verts) if any(facing[k] for k, f in enumerate(solid.faces) if i in f)]


def _cross(p, r=14):
    return [[(p[0] - r, p[1]), (p[0] + r, p[1])], [(p[0], p[1] - r), (p[0], p[1] + r)]]


def lines(solid, cam):
    return s3.drawn_edges(solid, cam)


def ground_box(w, h, d, x=0.0, z=0.0, rot=0.0, y=0.0):
    return s3.box(w, h, d).rotated_y(rot).moved(x, y + h / 2, z)


def mirrored_y(solid):
    out = s3.Solid([(v[0], -v[1], v[2]) for v in solid.verts], [f[::-1] for f in solid.faces], solid.smooth_all, solid.smooth_edges)
    return out


def oriented(solid):
    c = solid.center()
    for k, f in enumerate(solid.faces):
        mid = s3._face_centroid(solid, f)
        if sum(solid.normal(f)[a] * (mid[a] - c[a]) for a in range(3)) < 0:
            solid.faces[k] = f[::-1]
    return solid


def house_solid(w, h, d, roof):
    prof = [(-w / 2, 0.0), (w / 2, 0.0), (w / 2, h), (0.0, h + roof), (-w / 2, h)]
    return oriented(s3.prism(prof, d).rotated_x(-90))


def stairs_solid(steps, rise, run, width):
    prof = [(0.0, 0.0)]
    for i in range(steps):
        prof += [(i * run, (i + 1) * rise), ((i + 1) * run, (i + 1) * rise)]
    prof += [(steps * run, 0.0)]
    return s3.prism([(x, y) for x, y in prof], width).rotated_x(-90)


def cyl_between(a, b, r, n=48):
    """Cylinder from point a to point b (mesh along Y, then rotated onto a->b)."""
    d = [b[i] - a[i] for i in range(3)]
    length = math.sqrt(sum(c * c for c in d))
    c = s3.cylinder(r, length, n)
    tilt = math.degrees(math.acos(max(-1.0, min(1.0, d[1] / length))))
    heading = math.degrees(math.atan2(d[0], d[2]))
    c = c.rotated_x(tilt).rotated_y(heading)
    mid = [(a[i] + b[i]) / 2 for i in range(3)]
    return c.moved(*mid)


def wire(solids, cam):
    out = []
    for s in solids:
        out += s3.drawn_edges(s, cam) + s3.drawn_edges(s, cam, hidden=True)
    return out


LESSONS = {}

# F04-01 눈높이와 수평선 -----------------------------------------------------------------
_c01 = PCam(eye=(0, 1.6, -6), focal=700, cx=540, cy=470)
_rails_ref = [seg3(_c01, (x, 0, -4.2), (x, 0, 3)) for x in (-0.75, 0.75)] + [seg3(_c01, (-1.1, 0, z), (1.1, 0, z)) for z in (-3.5, -2, -0.5, 1, 2.5)]
_rails_tgt = [seg3(_c01, (x, 0, 3), (x, 0, 4000), 1) for x in (-0.75, 0.75)] + [horizon(_c01, 80, 1000)]
_c01i = PCam(eye=(0, 1.6, -6), focal=700, cx=520, cy=360)
_boxes01i = [ground_box(1.2, 1.0, 1.2, -2.0, 1.0), ground_box(1.0, 1.0, 1.0, 1.6, 0.0, y=2.6)]
_b01i_edge = [seg3(_c01i, (-1.4, 1.0, 0.4), (-1.4, 1.0, 400)), seg3(_c01i, (2.1, 2.6, -0.5), (2.1, 2.6, 400))]

LESSONS["F04-01"] = {
    "summary": "눈높이가 곧 수평선입니다. 멀어지는 평행선을 연장해 한 점(소실점)에 모으고, 그 점을 지나는 수평선으로 눈높이를 찾습니다.",
    "skill": "멀어지는 평행선을 연장해 소실점과 수평선(눈높이)을 찾는 능력",
    "minutes": 15,
    "theory": (
        "### 눈높이와 수평선 — 모든 원근의 출발점\n"
        "F03에서는 평행한 모서리를 평행하게 그렸습니다(평행 투영). 실제 눈으로 보면 **멀어지는 평행선은 한 점으로 모입니다**. "
        "이 점을 **소실점**이라 하고, 땅과 평행한 선들의 소실점은 모두 **수평선** 위에 있습니다.\n\n"
        "**수평선 = 내 눈높이**\n"
        "- 수평선은 하늘과 땅의 경계가 아니라 **보는 사람의 눈 높이**입니다. 앉으면 내려가고, 계단을 오르면 올라갑니다.\n"
        "- 수평선보다 아래에 있는 물체는 윗면이 보이고, 위에 있는 물체는 아랫면이 보입니다. 수평선을 지나는 물체는 윗면도 아랫면도 보이지 않습니다.\n\n"
        "**찾는 법**: 사진이나 장면에서 땅과 평행하게 멀어지는 선(철길, 도로 가장자리, 상자 모서리) 두 개를 연장합니다. 만나는 점이 소실점이고, 그 점을 지나는 수평선이 눈높이입니다.\n\n"
        "**점검**: 연장한 선들이 정말 한 점에서 만나는가? 수평선이 화면과 평행(수평)한가?"
    ),
    "why": "원근 그림은 수평선을 정하는 데서 시작합니다. 수평선이 없거나 흔들리면 물체마다 다른 눈높이로 그려져 장면이 어색해집니다.",
    "review": "창밖이나 복도 사진에서 멀어지는 선 두 개를 연장해 소실점을 찾고 수평선을 그어 보세요. 그 높이가 촬영한 사람의 눈높이입니다.",
    "steps": [
        ("1단계: 땅과 평행하게 멀어지는 선(철길)을 찾습니다.", DP(_rails_ref, INK, 3)),
        ("2단계: 두 선을 연장하면 한 점(소실점)에서 만납니다.", DP(_rails_ref, GUIDE, 2) + DP(_rails_tgt[:2], GOOD, 3)
         + [dot(*D(_c01.vanishing_point((0, 0, 1))), ACCENT, 7)]),
        ("3단계: 소실점을 지나는 수평선이 눈높이입니다. 그 아래 물체는 윗면, 위 물체는 아랫면이 보입니다.",
         DP(_rails_ref + _rails_tgt[:2], GUIDE, 2) + DP([_rails_tgt[2]], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 수평선을 하늘과 땅의 경계로 생각해 화면 위쪽에 긋고, 철길이 그 선과 다른 곳에서 만나는 예",
                DP(_rails_ref + _rails_tgt[:2], GUIDE, 2) + DP([[(80, 250), (1000, 250)]], WRONG, 4)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 철길의 두 레일을 멀리까지 연장해 만나는 점(소실점)을 찾고, 그 점을 지나는 수평선(눈높이)을 화면 가로로 그으세요. 표시된 점이 소실점입니다. 자동 평가: 연장선·수평선 편차와 길이 충족률.",
        "spec": _spec(_rails_tgt, _rails_ref, key_points=[_c01.vanishing_point((0, 0, 1))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 상자 두 개(하나는 윗면이, 하나는 아랫면이 보임)의 멀어지는 모서리를 하나씩 연장해 소실점을 찾고 수평선을 그으세요. 자동 평가: 연장선·수평선 편차와 길이 충족률.",
        "spec": _spec(_b01i_edge + [horizon(_c01i, 60, 1020)], [l for b in _boxes01i for l in lines(b, _c01i)], tol=28.0),
    },
    "demo": ["왼쪽 레일 연장", "오른쪽 레일 연장", "수평선"],
}

# F04-02 1점 투시 상자 -------------------------------------------------------------------
def _onept_scene(cx, cy, specs):
    cam = PCam(eye=(0, 1.6, -6), focal=650, cx=cx, cy=cy)
    boxes = [s3.box(w, h, d).moved(x, y + h / 2, z) for x, y, z, w, h, d in specs]
    fronts = []
    for x, y, z, w, h, d in specs:
        zf = z - d / 2
        fr = [(x - w / 2, y, zf), (x + w / 2, y, zf), (x + w / 2, y + h, zf), (x - w / 2, y + h, zf)]
        fronts.append([cam.project(p) for p in fr + fr[:1]])
    return cam, boxes, fronts


_c02, _bx02, _fr02 = _onept_scene(540, 460, [(-2.2, 0, 1.0, 1.4, 1.0, 1.4), (0.3, 1.2, 1.0, 1.2, 0.8, 1.2), (2.4, 2.4, 1.0, 1.2, 0.9, 1.2)])
_c02i, _bx02i, _fr02i = _onept_scene(820, 520, [(-3.0, 0, 2.0, 1.6, 1.2, 2.0), (-0.6, 0.5, 0.5, 1.0, 1.0, 1.0), (-2.0, 2.3, 0.0, 1.0, 0.8, 1.4)])
_d02 = (_c02, _bx02)

LESSONS["F04-02"] = {
    "summary": "정면이 화면과 평행한 상자는 깊이 방향 모서리만 하나의 소실점으로 모입니다. 정면 사각형에서 소실점으로 선을 보내 상자를 만듭니다.",
    "skill": "정면 사각형과 하나의 소실점으로 1점 투시 상자를 세우는 능력",
    "minutes": 15,
    "theory": (
        "### 1점 투시 상자 — 정면은 그대로, 깊이는 한 점으로\n"
        "상자의 정면이 화면과 **평행**하면, 정면의 가로선은 수평 그대로, 세로선은 수직 그대로입니다. "
        "깊이 방향(우리에게서 멀어지는) 모서리만 수평선 위 **한 소실점**으로 모입니다.\n\n"
        "**순서**\n"
        "1. 수평선과 소실점(VP)을 정합니다.\n"
        "2. 상자의 정면 사각형을 그립니다.\n"
        "3. 정면의 네 꼭짓점에서 VP로 가는 보조선을 긋습니다.\n"
        "4. 깊이를 정해 뒷면의 가로·세로선을 긋습니다. 뒷면도 정면과 평행한 사각형(더 작음)입니다.\n"
        "5. 보이는 면만 남깁니다. **수평선 아래 상자는 윗면**, 위 상자는 아랫면, 수평선을 지나는 상자는 옆면만 보입니다. VP의 왼쪽에 있으면 오른쪽 옆면이 보입니다.\n\n"
        "**점검**: 깊이 모서리를 연장하면 모두 VP에 닿는가? 뒷면의 가로선이 수평, 세로선이 수직인가?"
    ),
    "why": "복도, 도로, 정면에서 본 건물과 방 등 1점 투시는 가장 많이 쓰이는 원근입니다. 웹툰 배경의 기본 구도이기도 합니다.",
    "review": "수평선 위·아래·걸친 위치에 상자 세 개를 1점 투시로 그리고, 각각 어느 면이 보이는지 확인하세요.",
    "steps": [
        ("1단계: 수평선과 소실점, 상자의 정면 사각형을 정합니다.",
         DP([horizon(_c02, 60, 1020)], GUIDE, 2) + DP(_fr02, INK, 3) + [dot(*D(_c02.vanishing_point((0, 0, 1))), ACCENT, 7)]),
        ("2단계: 정면 꼭짓점에서 소실점으로 보조선을 보냅니다.",
         DP([horizon(_c02, 60, 1020)], GUIDE, 2) + DP(_fr02, INK, 3)
         + DP([[p, _c02.vanishing_point((0, 0, 1))] for f in _fr02 for p in f[:4]], GUIDE, 1, True)),
        ("3단계: 깊이를 정해 뒷면을 긋고 보이는 면만 남깁니다(수평선 아래는 윗면, 위는 아랫면).",
         DP([horizon(_c02, 60, 1020)], GUIDE, 2) + DP([l for b in _bx02 for l in lines(b, _c02)], GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 깊이 모서리를 평행하게 그어(평행 투영) 소실점이 없고, 수평선 아래 상자인데 아랫면을 그린 예",
                DP([horizon(_c02, 60, 1020)], GUIDE, 2) + DP(_fr02[:1], INK, 3)
                + DP([[p, (p[0] + 90, p[1] + 60)] for p in _fr02[0][:4]], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 수평선과 소실점(+ 표시), 상자 세 개의 정면 사각형이 주어졌습니다. 각 상자의 깊이 모서리를 소실점 쪽으로 보내 상자를 완성하고 보이는 모서리만 그리세요(아래 상자는 윗면, 위 상자는 아랫면이 보임). 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec([l for b in _bx02 for l in lines(b, _c02)], [horizon(_c02, 60, 1020)] + vp_mark(_c02.vanishing_point((0, 0, 1))) + _fr02,
                      key_points=[_c02.vanishing_point((0, 0, 1))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 소실점이 오른쪽으로 옮겨진 장면에서 정면 사각형 세 개를 상자로 완성하세요. 모든 상자가 소실점 왼쪽에 있어 오른쪽 옆면이 보입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec([l for b in _bx02i for l in lines(b, _c02i)], [horizon(_c02i, 40, 1060)] + vp_mark(_c02i.vanishing_point((0, 0, 1))) + _fr02i, tol=28.0),
    },
    "demo": ["상자 모서리 {n}"],
}

# F04-03 1점 투시 방 ---------------------------------------------------------------------
def _room(cam, back_z=6.0, w=4.0, h=3.0):
    x0, x1, y0, y1 = -w / 2, w / 2, 0.0, h
    back = [(x0, y0, back_z), (x1, y0, back_z), (x1, y1, back_z), (x0, y1, back_z)]
    back2 = [cam.project(p) for p in back + back[:1]]
    corners = []
    for p in back:
        a = cam.project(p)
        b = cam.project((p[0], p[1], -5.4))
        c = clip(a, b)
        if c:
            corners.append(c)
    return back2, corners


def _rect_on_wall(cam, pts3):
    return [cam.project(p) for p in pts3 + pts3[:1]]


_c03 = PCam(eye=(0, 1.6, -5.5), focal=520, cx=540, cy=560)
_back03, _corn03 = _room(_c03)
_door03 = _rect_on_wall(_c03, [(-2, 0, 1.4), (-2, 2.2, 1.4), (-2, 2.2, 2.8), (-2, 0, 2.8)])[:-1]
_c03i = PCam(eye=(-0.9, 2.1, -5.5), focal=520, cx=540, cy=540)
_back03i, _corn03i = _room(_c03i, 7.0, 4.4, 3.2)
_win03i = _rect_on_wall(_c03i, [(2.2, 0.9, 1.0), (2.2, 2.3, 1.0), (2.2, 2.3, 3.6), (2.2, 0.9, 3.6)])

LESSONS["F04-03"] = {
    "summary": "방 안쪽을 1점 투시로 그립니다. 뒷벽 사각형의 네 모서리에서 소실점 반대 방향으로 벽·바닥·천장의 경계선을 뻗고, 문과 창도 같은 소실점을 따릅니다.",
    "skill": "뒷벽과 하나의 소실점으로 실내 공간과 벽면의 문·창을 1점 투시로 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 1점 투시 방 — 상자 안에 들어간다\n"
        "방은 우리가 **안에 들어가 있는 상자**입니다. 1점 투시 상자를 안쪽에서 본다고 생각하면 됩니다.\n\n"
        "**순서**\n"
        "1. 수평선(눈높이)과 소실점(VP)을 정합니다. VP는 뒷벽 안에 있습니다.\n"
        "2. 뒷벽 사각형을 그립니다(가로는 수평, 세로는 수직).\n"
        "3. VP에서 뒷벽의 네 모서리를 지나 화면 밖까지 선을 연장합니다. 이 선이 벽과 바닥, 벽과 천장의 경계입니다.\n"
        "4. 옆벽의 문·창은 세로선은 수직, 위아래 선은 VP로 모입니다. 문틀의 앞뒤 세로선은 가까울수록 높고 길어 보입니다.\n\n"
        "**눈높이와 방**: VP가 뒷벽 아래쪽에 있으면 앉아서 본 방(천장이 넓게), 위쪽이면 높은 곳에서 본 방(바닥이 넓게)입니다. VP를 옆으로 옮기면 한쪽 벽이 넓게 보입니다.\n\n"
        "**점검**: 문 윗선과 아랫선을 연장하면 VP에 닿는가? 문틀 세로선이 정확히 수직인가?"
    ),
    "why": "웹툰과 일러스트의 실내 배경(교실, 방, 복도)은 대부분 1점 투시 방입니다. 인물 크기를 맞추는 기준 공간이 됩니다.",
    "review": "자기 방의 한쪽 벽을 정면으로 보고 1점 투시로 그려 보세요. 문이나 가구의 위아래 선이 소실점으로 모이는지 확인합니다.",
    "steps": [
        ("1단계: 수평선과 소실점, 뒷벽 사각형을 정합니다.", DP([_back03], INK, 3) + [dot(*D(_c03.vanishing_point((0, 0, 1))), ACCENT, 7)]
         + DP([horizon(_c03, 60, 1020)], GUIDE, 1, True)),
        ("2단계: 소실점에서 뒷벽 모서리를 지나 화면 끝까지 선을 연장합니다(벽·바닥·천장 경계).", DP([_back03], INK, 3) + DP(_corn03, GOOD, 3)),
        ("3단계: 옆벽의 문은 세로선은 수직, 위아래 선은 소실점으로 모입니다.", DP([_back03] + _corn03, INK, 3) + DP([_door03], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 문 윗선을 바닥과 평행하게 그어(소실점과 무관하게) 문이 벽에서 떠 보이는 예",
                DP([_back03] + _corn03, GUIDE, 2) + DP([[_door03[0], _door03[1], (_door03[1][0] + 180, _door03[1][1]), (_door03[0][0] + 180, _door03[0][1])]], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 뒷벽과 소실점이 주어졌습니다. 뒷벽의 네 모서리에서 벽·바닥·천장 경계선을 화면 끝까지 그리고, 왼쪽 벽에 문(세로선 2, 윗선 1)을 그리세요. 자동 평가: 경계선·문 편차와 길이 충족률.",
        "spec": _spec(_corn03 + [_door03], [_back03, horizon(_c03, 60, 1020)] + vp_mark(_c03.vanishing_point((0, 0, 1))),
                      key_points=[_c03.vanishing_point((0, 0, 1))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 눈높이가 높고 왼쪽에 치우친 시점의 방을 그리세요. 회색 뒷벽만 주어집니다. 경계선 4개와 오른쪽 벽의 창문(사각형)을 그립니다. 자동 평가: 경계선·창 편차와 길이 충족률.",
        "spec": _spec(_corn03i + [_win03i], [_back03i], tol=28.0),
    },
    "demo": ["경계선 {n}"],
}

# F04-04 2점 투시 상자 -------------------------------------------------------------------
_c04 = PCam(eye=(0, 2.3, -4.2), focal=420, cx=540, cy=430)
_b04 = s3.box(2.0, 1.6, 2.0).rotated_y(40).moved(0, 0.8, 0)
_vp04 = [_c04.vanishing_point((math.cos(math.radians(40)), 0, -math.sin(math.radians(40)))),
         _c04.vanishing_point((math.sin(math.radians(40)), 0, math.cos(math.radians(40))))]
_near04 = max(range(8), key=lambda i: _c04.nearness(_b04.verts[i]))
_edge04 = [_c04.project(_b04.verts[_near04]), _c04.project((_b04.verts[_near04][0], 1.6 - _b04.verts[_near04][1], _b04.verts[_near04][2]))]
_c04i = PCam(eye=(0, 1.5, -3.6), focal=420, cx=520, cy=640)
_b04i = s3.box(2.6, 0.6, 1.4).rotated_y(28).moved(0.2, 2.9, 0.5)
_vp04i = [_c04i.vanishing_point((math.cos(math.radians(28)), 0, -math.sin(math.radians(28)))),
          _c04i.vanishing_point((math.sin(math.radians(28)), 0, math.cos(math.radians(28))))]

LESSONS["F04-04"] = {
    "summary": "모서리가 우리를 향한 상자는 가로 모서리가 수평선 위 두 소실점으로 각각 모입니다. 가장 가까운 세로 모서리에서 시작해 상자를 세웁니다.",
    "skill": "가장 가까운 세로 모서리와 두 소실점으로 2점 투시 상자를 세우는 능력",
    "minutes": 20,
    "theory": (
        "### 2점 투시 상자 — 모서리가 우리를 향할 때\n"
        "상자를 돌려 **모서리가 우리를 향하면**, 정면이 사라지고 두 옆면이 보입니다. 이때 두 방향의 가로 모서리는 각각 수평선 위의 **두 소실점**(VP1, VP2)으로 모이고, 세로 모서리만 수직으로 남습니다.\n\n"
        "**순서**\n"
        "1. 수평선과 두 VP를 정합니다. 두 VP는 **충분히 멀리** 떨어뜨립니다(가까우면 상자가 심하게 찌그러짐).\n"
        "2. 가장 가까운 세로 모서리를 긋습니다. 이 모서리가 상자에서 가장 길어 보입니다.\n"
        "3. 그 모서리의 위·아래 끝에서 VP1, VP2로 선을 보냅니다.\n"
        "4. 양쪽 폭을 정해 세로 모서리 두 개를 더 긋고, 그 위 끝에서 반대쪽 VP로 선을 보내 윗면을 닫습니다.\n\n"
        "**눈높이**: 수평선 아래 상자는 윗면, 위 상자는 아랫면이 보입니다. 상자를 크게 돌리면 한쪽 VP가 가까워지고 그쪽 면이 좁아집니다.\n\n"
        "**점검**: 모든 세로 모서리가 수직인가? 가로 모서리를 연장하면 정확히 두 VP 중 하나에 닿는가?"
    ),
    "why": "건물 모퉁이, 가구, 자동차, 소품을 비스듬히 본 장면은 대부분 2점 투시입니다. 역동적인 배경 구도의 기본입니다.",
    "review": "두 소실점 사이 거리를 넓게·좁게 바꿔 같은 상자를 두 번 그리고, 어느 쪽이 자연스러운지 비교해 보세요.",
    "steps": [
        ("1단계: 수평선과 두 소실점, 가장 가까운 세로 모서리를 정합니다.",
         DP([horizon(_c04, 0, 1080)], GUIDE, 2) + DP([_edge04], INK, 4) + [dot(*D(p), ACCENT, 7) for p in _vp04]),
        ("2단계: 세로 모서리 위·아래 끝에서 두 소실점으로 선을 보냅니다.",
         DP([horizon(_c04, 0, 1080)], GUIDE, 2) + DP([_edge04], INK, 4)
         + DP([[e, v] for e in _edge04 for v in _vp04], GUIDE, 1, True)),
        ("3단계: 양쪽 폭을 정해 세로 모서리를 더하고 윗면을 닫아 보이는 모서리만 남깁니다.",
         DP([horizon(_c04, 0, 1080)], GUIDE, 2) + DP(lines(_b04, _c04), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 두 소실점을 너무 가깝게 잡아 상자가 심하게 찌그러진 예(가까운 모서리 각이 90°보다 좁아짐)",
                DP([horizon(_c04, 0, 1080)], GUIDE, 2)
                + DP(lines(_b04, PCam(eye=(0, 2.3, -2.0), focal=240, cx=540, cy=430)), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 수평선, 두 소실점(+), 가장 가까운 세로 모서리가 주어졌습니다. 2점 투시 상자를 완성하고 보이는 모서리만 그리세요. 표시된 점은 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_b04, _c04), [horizon(_c04, 0, 1080), _edge04] + [m for v in _vp04 for m in vp_mark(v)],
                      key_points=visible_vertices(_b04, _c04)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 수평선보다 위에 떠 있는 납작한 상자(선반)를 2점 투시로 그리세요. 아랫면이 보입니다. 회색 수평선과 두 소실점만 주어집니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_b04i, _c04i), [horizon(_c04i, 0, 1080)] + [m for v in _vp04i for m in vp_mark(v)], tol=28.0),
    },
    "demo": ["모서리 {n}"],
}

# F04-05 2점 투시 건물 -------------------------------------------------------------------
_c05 = PCam(eye=(0, 1.6, -4.5), focal=430, cx=540, cy=720)
_h05 = house_solid(4.0, 3.0, 5.0, 1.8).rotated_y(35).moved(0, 0, 3)
_ang = math.radians(35)
_vp05 = [_c05.vanishing_point((math.cos(_ang), 0, -math.sin(_ang))), _c05.vanishing_point((math.sin(_ang), 0, math.cos(_ang)))]
_near05 = max(range(len(_h05.verts)), key=lambda i: _c05.nearness(_h05.verts[i]) - abs(_h05.verts[i][1]) * 0.01)
_nv05 = _h05.verts[_near05]
_edge05 = [_c05.project((_nv05[0], 0.0, _nv05[2])), _c05.project((_nv05[0], 3.0, _nv05[2]))]
_c05i = PCam(eye=(0, 1.6, -5.5), focal=430, cx=540, cy=760)
_scene05i = [s3.box(3.0, 6.0, 3.0).rotated_y(30).moved(-2.4, 3.0, 4.0), house_solid(3.4, 2.6, 4.0, 1.4).rotated_y(30).moved(1.8, 0, 1.5)]

LESSONS["F04-05"] = {
    "summary": "건물은 큰 2점 투시 상자에 지붕을 얹은 것입니다. 낮은 눈높이에서 건물을 올려다볼 때 가로선이 두 소실점으로 모이는 각도가 커지는 것을 그립니다.",
    "skill": "낮은 눈높이에서 지붕 있는 건물을 2점 투시로 세우는 능력",
    "minutes": 20,
    "theory": (
        "### 2점 투시 건물 — 큰 상자와 지붕\n"
        "건물은 F04-04의 상자를 크게 키운 것입니다. 사람 눈높이(약 1.6m)는 건물보다 훨씬 낮아서, **수평선이 건물 아래쪽**을 지납니다.\n\n"
        "**특징**\n"
        "- 수평선보다 높은 가로선은 VP로 **내려가며** 모이고, 낮은 가로선은 **올라가며** 모입니다. 수평선과 같은 높이의 선은 수평입니다.\n"
        "- 그래서 지붕선은 가파르게 기울고, 땅에 닿는 선은 거의 수평에 가깝습니다.\n"
        "- 박공지붕의 용마루는 건물 긴 쪽 모서리와 평행하므로 같은 VP로 모입니다. 박공 꼭짓점은 앞 벽의 **원근상 가운데** 위에 있습니다(대각선 교차로 찾음, F04-07).\n\n"
        "**순서**: 가까운 모서리 → 두 VP로 바닥·처마선 → 양쪽 끝 세로선 → 박공 가운데 → 용마루를 VP로.\n\n"
        "**점검**: 수평선 높이의 가로선이 정말 수평인가? 용마루가 긴 벽의 처마선과 같은 VP로 가는가?"
    ),
    "why": "도시 배경, 판타지 건물, 웹툰 거리 장면의 기본입니다. 낮은 눈높이는 건물을 웅장하게 보이게 하는 연출이기도 합니다.",
    "review": "건물 사진에서 처마선과 바닥선을 연장해 두 소실점과 수평선을 찾고, 그 높이가 사람 눈높이인지 확인해 보세요.",
    "steps": [
        ("1단계: 낮은 수평선, 두 소실점, 가장 가까운 모서리를 정합니다.",
         DP([horizon(_c05, 0, 1080), _edge05], GUIDE, 2) + [dot(*D(p), ACCENT, 7) for p in _vp05]),
        ("2단계: 바닥선과 처마선을 두 소실점으로 보내 벽 두 면을 세웁니다. 수평선보다 높은 선일수록 가파르게 모입니다.",
         DP([horizon(_c05, 0, 1080)], GUIDE, 2) + DP(lines(house_solid(4.0, 3.0, 5.0, 0.001).rotated_y(35).moved(0, 0, 3), _c05), GOOD, 3)),
        ("3단계: 박공 가운데에서 지붕을 올리고 용마루를 같은 소실점으로 보냅니다.", DP([horizon(_c05, 0, 1080)], GUIDE, 2) + DP(lines(_h05, _c05), INK, 4)),
    ],
    "mistake": ("흔한 실수: 처마선을 바닥선과 같은 각도로 그어(눈높이 무시) 건물이 납작한 평행사변형처럼 보이는 예",
                DP([horizon(_c05, 0, 1080), _edge05], GUIDE, 2)
                + DP([[_edge05[1], (_edge05[1][0] + 300, _edge05[1][1] - 40)], [_edge05[0], (_edge05[0][0] + 300, _edge05[0][1] - 40)]], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 수평선(낮은 눈높이), 두 소실점, 건물의 가장 가까운 벽 모서리가 주어졌습니다. 박공지붕이 있는 건물을 2점 투시로 완성하세요. 보이는 모서리만 그립니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_h05, _c05), [horizon(_c05, 0, 1080), _edge05] + [m for v in _vp05 for m in vp_mark(v)],
                      key_points=visible_vertices(_h05, _c05)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 높은 건물(뒤)과 박공지붕 집(앞) 두 채를 같은 두 소실점으로 그리세요. 앞 집이 뒤 건물을 가리는 부분은 그리지 않습니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_scene05i, _c05i), [horizon(_c05i, 0, 1080)], tol=28.0),
    },
    "demo": ["모서리 {n}"],
}

# F04-06 3점 투시 ------------------------------------------------------------------------
_c06 = PCam(eye=(0, 1.6, -4.5), pitch=28, focal=380, cx=540, cy=690)
_tower = s3.box(1.6, 7.0, 1.6).rotated_y(40).moved(0, 3.5, 2.0)
_a6 = math.radians(40)
_vp06 = [_c06.vanishing_point(d) for d in ((math.cos(_a6), 0, -math.sin(_a6)), (math.sin(_a6), 0, math.cos(_a6)), (0, 1, 0))]
_c06i = PCam(eye=(0, 4.4, -1.0), pitch=-40, focal=380, cx=540, cy=420)
_b06i = s3.box(2.4, 1.6, 2.4).rotated_y(30).moved(0, 0.8, 2.0)
_a6i = math.radians(30)
_vp06i = [_c06i.vanishing_point(d) for d in ((math.cos(_a6i), 0, -math.sin(_a6i)), (math.sin(_a6i), 0, math.cos(_a6i)), (0, -1, 0))]


def _on_canvas(p, m=60):
    return p is not None and -m <= p[0] <= 1080 + m and -m <= p[1] <= 1080 + m


LESSONS["F04-06"] = {
    "summary": "올려다보거나 내려다볼 때는 세로 모서리도 세 번째 소실점으로 모입니다. 높은 탑을 올려다본 모습과 상자를 내려다본 모습을 3점 투시로 그립니다.",
    "skill": "세로 방향 소실점까지 포함한 3점 투시로 올려다본·내려다본 입체를 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 3점 투시 — 세로선도 모인다\n"
        "고개를 들어 높은 건물을 올려다보면 세로선도 하늘의 한 점으로 모입니다. 내려다보면 땅속의 한 점으로 모입니다. 이 **세 번째 소실점(VP3)** 이 추가된 것이 3점 투시입니다.\n\n"
        "**왜 생기는가**: 1·2점 투시는 시선이 수평일 때입니다. 시선을 위아래로 기울이면 화면이 더 이상 세로선과 평행하지 않으므로 세로선도 원근을 받습니다.\n\n"
        "**순서(올려다봄)**\n"
        "1. 수평선과 VP1, VP2를 정합니다. 올려다볼수록 수평선이 **화면 아래로** 내려갑니다.\n"
        "2. VP3를 수평선 위쪽 멀리, 대략 두 VP 사이의 수직 위에 정합니다.\n"
        "3. 가장 가까운 세로 모서리를 VP3를 향해 긋습니다(수직이 아님!).\n"
        "4. 가로 모서리는 VP1, VP2로, 나머지 세로 모서리도 VP3로 보내 상자를 닫습니다.\n\n"
        "**점검**: 모든 세로 모서리를 연장하면 한 점(VP3)에서 만나는가? 위로 갈수록 탑이 좁아지는가(올려다봄) 혹은 아래로 갈수록 좁아지는가(내려다봄)?"
    ),
    "why": "고층 건물, 거대한 캐릭터나 괴수, 높은 곳에서 내려다본 도시처럼 극적인 장면은 3점 투시로 웅장함과 높이감을 만듭니다.",
    "review": "같은 상자를 올려다본 3점 투시와 내려다본 3점 투시로 한 번씩 그리고, 세 소실점의 위치 관계를 비교해 보세요.",
    "steps": [
        ("1단계: 올려다볼수록 수평선이 화면 아래로 내려갑니다. VP1·VP2를 수평선 위에, VP3를 위쪽 멀리 정합니다.",
         DP([horizon(_c06, 0, 1080)], GUIDE, 2) + [dot(*D(p), ACCENT, 7) for p in _vp06 if _on_canvas(p, 300)]),
        ("2단계: 가장 가까운 세로 모서리를 수직이 아니라 VP3를 향해 긋습니다.",
         DP([horizon(_c06, 0, 1080)], GUIDE, 2)
         + DP([[_c06.project(v), _vp06[2]] for v in _tower.verts if v[1] < 0.01][:2], GUIDE, 1, True)),
        ("3단계: 가로 모서리는 VP1·VP2로, 세로 모서리는 VP3로 보내 탑을 완성합니다.", DP([horizon(_c06, 0, 1080)], GUIDE, 2) + DP(lines(_tower, _c06), INK, 4)),
    ],
    "mistake": ("흔한 실수: 올려다보는 구도인데 세로선을 수직으로 그어(2점 투시) 탑이 위로 갈수록 넓어 보이는 착시가 생긴 예",
                DP(lines(s3.box(1.6, 7.0, 1.6).rotated_y(40).moved(0, 3.5, 2.0), PCam(eye=(0, 1.6, -9), focal=300, cx=540, cy=780)), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "높은 탑을 올려다본 3점 투시로 그리세요. 회색 수평선(화면 아래쪽)과 세 소실점 표시가 주어집니다. 세로 모서리는 위쪽 소실점으로 모입니다. 표시된 점은 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_tower, _c06), [horizon(_c06, 0, 1080)] + [m for v in _vp06 if _on_canvas(v) for m in vp_mark(v)],
                      key_points=visible_vertices(_tower, _c06)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 높은 곳에서 내려다본 상자를 3점 투시로 그리세요. 수평선은 화면 위쪽에 있고, 세로 모서리는 아래쪽 소실점으로 모입니다(윗면이 넓게 보임). 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_b06i, _c06i), [horizon(_c06i, 0, 1080)] + [m for v in _vp06i if _on_canvas(v) for m in vp_mark(v)], tol=28.0),
    },
    "demo": ["모서리 {n}"],
}

# F04-07 상자 내부 분할 ------------------------------------------------------------------
_b07 = _b04
_face07 = None
for _f in _b07.faces:
    if abs(_b07.normal(_f)[1]) < 0.5 and _c04.facing_at(_b07.normal(_f), s3._face_centroid(_b07, _f)):
        _face07 = [_b07.verts[i] for i in _f]
        break
_fA, _fB, _fC, _fD = _face07


def _lerp3(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def _face_lines(cam, face, cols, rows, diagonals=True):
    """cols: vertical dividers (parallel to the face's vertical edges); rows: horizontal dividers."""
    a, b, c, d = face  # quad corners in order
    if abs(a[1] - b[1]) > abs(a[1] - d[1]):  # a-b is a vertical edge: walk the horizontal edges instead
        a, b, c, d = a, d, c, b
    out = []
    if diagonals:
        out += [[cam.project(a), cam.project(c)], [cam.project(b), cam.project(d)]]
    for t in cols:
        out.append([cam.project(_lerp3(a, b, t)), cam.project(_lerp3(d, c, t))])
    for t in rows:
        out.append([cam.project(_lerp3(a, d, t)), cam.project(_lerp3(b, c, t))])
    return out


_faces07 = [[_b07.verts[i] for i in f] for f in _b07.faces
            if abs(_b07.normal(f)[1]) < 0.5 and _c04.facing_at(_b07.normal(f), s3._face_centroid(_b07, f))]
_g07 = _face_lines(_c04, _faces07[0], [0.5], [0.5])
_i07 = _face_lines(_c04, _faces07[1], [0.25, 0.5, 0.75], [0.5], diagonals=False)

LESSONS["F04-07"] = {
    "summary": "원근 속 면은 자로 반을 잴 수 없습니다. 대각선 교차점으로 원근상의 정확한 가운데를 찾고, 반복해서 4등분·8등분합니다.",
    "skill": "대각선 교차로 원근 속 면을 정확히 2등분·4등분하는 능력",
    "minutes": 15,
    "theory": (
        "### 상자 내부 분할 — 대각선이 가운데를 안다\n"
        "원근 속 벽은 가까운 쪽이 크고 먼 쪽이 작게 보이므로, **화면에서 반을 재면 틀립니다**. 원근상의 진짜 가운데는 화면상 가운데보다 **먼 쪽에 치우쳐** 있습니다.\n\n"
        "**대각선 분할법**\n"
        "1. 나눌 면의 두 대각선을 긋습니다.\n"
        "2. 대각선이 만나는 점이 원근상의 정확한 **가운데**입니다.\n"
        "3. 그 점을 지나는 세로선(수직)을 그으면 면이 좌우 반으로 나뉩니다.\n"
        "4. 같은 점을 지나 VP로 가는 가로선을 그으면 위아래 반으로 나뉩니다.\n"
        "5. 나뉜 반쪽 면에 다시 대각선을 그어 반복하면 4등분, 8등분이 됩니다.\n\n"
        "**쓰임**: 박공지붕 꼭짓점(벽의 가운데 위), 창문을 같은 간격으로 배치, 바닥 타일 나누기에 모두 이 방법을 씁니다.\n\n"
        "**점검**: 가운데 세로선이 화면상 가운데보다 먼 쪽에 있는가? 가로 분할선을 연장하면 VP에 닿는가?"
    ),
    "why": "건물 창문 배치, 박공 위치, 타일·격자 바닥, 웹툰 배경의 반복 구조를 원근에 맞게 나누는 핵심 기술입니다.",
    "review": "2점 투시 벽 하나를 대각선으로 반복 분할해 8등분하고, 등분선이 먼 쪽으로 갈수록 촘촘해지는지 확인해 보세요.",
    "steps": [
        ("1단계: 나눌 면(왼쪽 벽)에 두 대각선을 긋습니다.", DP(lines(_b07, _c04), GUIDE, 2) + DP(_g07[:2], GOOD, 3)),
        ("2단계: 대각선 교차점이 원근상의 가운데입니다. 그 점을 지나는 세로선으로 좌우를 나눕니다.",
         DP(lines(_b07, _c04), GUIDE, 2) + DP(_g07[:2], GUIDE, 2) + DP(_g07[2:3], GOOD, 4)),
        ("3단계: 같은 점을 지나 소실점으로 가는 가로선으로 위아래를 나눕니다.", DP(lines(_b07, _c04), INK, 3) + DP(_g07, GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 화면에서 자로 반을 재 가운데 선이 가까운 쪽으로 치우친 예",
                DP(lines(_b07, _c04), GUIDE, 2)
                   + DP([[tuple((a + b) / 2 for a, b in zip(_c04.project(_faces07[0][0]), _c04.project(_faces07[0][1]))),
                          tuple((a + b) / 2 for a, b in zip(_c04.project(_faces07[0][3]), _c04.project(_faces07[0][2])))]], WRONG, 4)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 2점 투시 상자의 왼쪽 벽을 대각선으로 4등분하세요: 대각선 2개 → 교차점을 지나는 세로선 → 교차점을 지나 소실점으로 가는 가로선. 표시된 점이 교차점(원근상 가운데)입니다. 자동 평가: 분할선 편차와 길이 충족률.",
        "spec": _spec(_g07, lines(_b07, _c04), key_points=[_c04.project(_lerp3(_lerp3(_faces07[0][0], _faces07[0][2], 0.5), _lerp3(_faces07[0][1], _faces07[0][3], 0.5), 0.5))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 상자의 오른쪽 벽을 세로로 4등분(세로선 3개)하고 가로로 반(가로선 1개)을 나누세요. 대각선은 보조선으로 쓰되 제출 전 지워도 됩니다(평가는 분할선만). 자동 평가: 분할선 편차와 길이 충족률.",
        "spec": _spec(_i07, lines(_b07, _c04), tol=24.0),
    },
    "demo": ["분할선 {n}"],
}

# F04-08 반복 간격과 거리 ----------------------------------------------------------------
_c08 = PCam(eye=(0, 1.6, -4), focal=600, cx=600, cy=430)
_posts = [((-2.2, 0, z), (-2.2, 1.3, z)) for z in (0, 2.5, 5, 7.5, 10, 12.5, 15, 17.5)]
_road = [clip(_c08.project((x, 0, -3.0)), _c08.project((x, 0, 400))) for x in (-1.5, 1.5)]
_c08i = PCam(eye=(-1.0, 1.6, -5.5), focal=430, cx=540, cy=560)
_wall = s3.box(9.0, 4.0, 0.3).rotated_y(35).moved(0, 2.0, 2.0)
_ang8 = math.radians(35)
_ax8 = (math.cos(_ang8), 0, -math.sin(_ang8))
_start8 = (-4.5 * _ax8[0], 0, 2.0 - 4.5 * _ax8[2])
_zn = (math.sin(_ang8), 0, math.cos(_ang8))


def _win(k):
    u0, u1 = 0.6 + k * 1.7, 1.6 + k * 1.7
    pts = []
    for u, y in ((u0, 1.2), (u1, 1.2), (u1, 2.8), (u0, 2.8)):
        pts.append((_start8[0] + _ax8[0] * u - _zn[0] * 0.16, y, _start8[2] + _ax8[2] * u - _zn[2] * 0.16))
    return [_c08i.project(p) for p in pts + pts[:1]]


LESSONS["F04-08"] = {
    "summary": "같은 간격으로 늘어선 기둥·창문은 멀어질수록 간격이 좁아집니다. 첫 두 개와 대각선 연장으로 다음 간격을 정확히 찾습니다.",
    "skill": "원근 속 같은 간격의 반복(기둥, 창, 타일)을 대각선 연장으로 정확히 이어 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 반복 간격과 거리 — 간격은 줄어든다\n"
        "전봇대, 울타리, 창문처럼 **실제로 같은 간격**인 것도 원근에서는 멀어질수록 간격이 좁아집니다. 얼마나 좁아지는지는 눈대중으로 맞추기 어렵지만, **대각선 연장법**을 쓰면 정확합니다.\n\n"
        "**대각선 연장법**\n"
        "1. 첫 번째와 두 번째 기둥을 긋습니다. 두 기둥의 꼭대기와 바닥은 각각 VP로 가는 선 위에 있습니다.\n"
        "2. 두 기둥 사이의 **중간 높이 선**(VP로 가는 선)을 긋습니다(F04-07의 대각선 교차로 찾음).\n"
        "3. 첫 기둥 꼭대기에서 두 번째 기둥의 중간점을 지나는 대각선을 바닥선까지 연장합니다.\n"
        "4. 대각선이 바닥선과 만나는 점에 세 번째 기둥을 세웁니다. 이를 반복합니다.\n\n"
        "**점검**: 기둥 간격이 먼 쪽으로 갈수록 일정한 비율로 좁아지는가? 모든 기둥의 꼭대기가 VP로 가는 한 선 위에 있는가?"
    ),
    "why": "가로등, 울타리, 기차 객실, 건물 창문, 바닥 타일처럼 반복 요소는 배경을 정돈되고 깊어 보이게 합니다. 간격이 틀리면 거리감이 무너집니다.",
    "review": "1점 투시 도로 옆에 가로등 6개를 대각선 연장법으로 세우고, 간격이 줄어드는 비율이 일정한지 확인하세요.",
    "steps": [
        ("1단계: 첫 두 기둥과, 꼭대기·바닥을 소실점으로 보내는 선을 긋습니다.",
         DP([horizon(_c08, 0, 1080)] + _road, GUIDE, 2) + DP([seg3(_c08, *p) for p in _posts[:2]], INK, 4)
         + DP([seg3(_c08, (-2.2, 1.3, 0), (-2.2, 1.3, 400)), seg3(_c08, (-2.2, 0, 0), (-2.2, 0, 400))], GUIDE, 1, True)),
        ("2단계: 첫 기둥 꼭대기에서 두 번째 기둥의 중간점을 지나는 대각선을 바닥선까지 연장합니다.",
         DP([seg3(_c08, *p) for p in _posts[:2]], INK, 4) + DP([seg3(_c08, (-2.2, 1.3, 0), (-2.2, 0, 5.0))], GOOD, 3)
         + [dot(*D(_c08.project((-2.2, 0.65, 2.5))), ACCENT, 6)]),
        ("3단계: 대각선이 바닥선과 만난 곳에 세 번째 기둥을 세우고 반복합니다. 간격은 일정한 비율로 좁아집니다.",
         DP([horizon(_c08, 0, 1080)] + _road, GUIDE, 2) + DP([seg3(_c08, *p) for p in _posts], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 기둥 간격을 화면에서 똑같이 띄워(원근 무시) 기둥이 끝없이 이어지는 듯 거리감이 없는 예",
                DP([horizon(_c08, 0, 1080)] + _road, GUIDE, 2)
                + DP([[(260 + 90 * k, 520 + 8 * k), (260 + 90 * k, 420 + 12 * k)] for k in range(7)], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 도로와 첫 두 전봇대가 주어졌습니다. 같은 실제 간격으로 이어지는 전봇대 6개를 더 세우세요(세로선). 대각선 연장법을 쓰고, 표시된 점은 각 전봇대의 바닥 위치입니다. 자동 평가: 기둥 편차와 길이 충족률.",
        "spec": _spec([seg3(_c08, *p) for p in _posts[2:]], [horizon(_c08, 0, 1080)] + _road + [seg3(_c08, *p) for p in _posts[:2]],
                      key_points=[_c08.project(p[0]) for p in _posts[2:]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 2점 투시 담장에 같은 크기·같은 간격의 창문을 첫 창문 오른쪽으로 4개 더 그리세요. 회색 선은 담장과 첫 창문입니다. 창문 위아래 선은 오른쪽 소실점으로 모입니다. 자동 평가: 창문 편차와 길이 충족률.",
        "spec": _spec([_win(k) for k in range(1, 5)], lines(_wall, _c08i) + [_win(0), horizon(_c08i, 0, 1080)], tol=26.0),
    },
    "demo": ["전봇대 {n}"],
}

# F04-09 원기둥의 투시 -------------------------------------------------------------------
_c09 = PCam(eye=(0, 2.2, -4.5), focal=950, cx=540, cy=330)
_cyl09 = s3.cylinder(0.6, 1.6).moved(0, 0.8, 0.5)
_c09i = PCam(eye=(0, 1.6, -3.6), focal=600, cx=540, cy=380)
_cans = [s3.cylinder(0.35, 0.9).moved(x, 0.45, z) for x, z in ((-1.4, 0.0), (0.2, 1.6), (1.4, 4.0))]

LESSONS["F04-09"] = {
    "summary": "원근 속 원기둥은 눈높이에서 멀수록 단면 타원이 둥글어집니다. 투시 상자 안에 원을 넣는 방법으로 위·아래 타원을 정확히 그립니다.",
    "skill": "눈높이에 따라 달라지는 원근 속 원기둥의 타원을 정확히 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 원기둥의 투시 — 눈높이가 타원을 정한다\n"
        "F03-04의 평행 투영에서는 위·아래 타원이 똑같았습니다. 원근에서는 다릅니다. **눈높이(수평선)에서 멀수록 타원이 둥글어지고**, 수평선에 가까울수록 납작해집니다. "
        "눈높이에 걸친 단면은 거의 직선으로 보입니다.\n\n"
        "**투시 상자 방법**\n"
        "1. 원기둥을 감싸는 정사각기둥(투시 상자)을 원근으로 그립니다.\n"
        "2. 위·아래 정사각형 면에 대각선과 가운데 선을 긋습니다(F04-07).\n"
        "3. 가운데 선이 정사각형 변과 만나는 네 점에 타원이 **접하도록** 그립니다.\n"
        "4. 두 타원의 좌우 끝을 잇는 접선을 긋습니다.\n\n"
        "**주의**: 원근 속 원의 중심은 타원의 중심보다 **약간 먼 쪽**에 있습니다(대각선 교차점). 타원 자체는 대칭 모양으로 그리되, 상자 가운데 선에 접하게 맞춥니다.\n\n"
        "**점검**: 수평선에서 먼 쪽 타원이 더 둥근가? 바닥 타원은 앞쪽 절반만 보이는가(눈높이가 원기둥보다 높을 때)?"
    ),
    "why": "컵, 병, 기둥, 탑, 바퀴처럼 원근 속 원형 물체는 어디에나 있습니다. 타원 두께가 틀리면 물체가 기울어 보입니다.",
    "review": "수평선 위·아래·걸친 높이에 컵 세 개를 그리고, 각 컵의 위 타원 두께가 눈높이와의 거리에 따라 달라지는지 확인하세요.",
    "steps": [
        ("1단계: 원기둥을 감싸는 투시 상자를 그립니다.", DP(lines(s3.box(1.2, 1.6, 1.2).moved(0, 0.8, 0.5), _c09), GUIDE, 2)),
        ("2단계: 위·아래 면의 가운데 선이 변과 만나는 네 점에 타원이 접하도록 그립니다.",
         DP(lines(s3.box(1.2, 1.6, 1.2).moved(0, 0.8, 0.5), _c09), GUIDE, 2)
         + DP([s3.full_curve(s3.circle3d((0, y, 0.5), 0.6, "y")[0], _c09) for y in (1.6, 0.0)], GOOD, 3)),
        ("3단계: 접선을 긋고 보이는 부분만 남깁니다. 눈높이에서 먼 아래 타원이 더 둥급니다.", DP(lines(_cyl09, _c09), INK, 4)),
    ],
    "mistake": ("흔한 실수: 위·아래 타원을 같은 두께로 그려(평행 투영처럼) 원근감이 없는 원기둥",
                DP([s3.full_curve(s3.circle3d((0, 1.6, 0.5), 0.6, "y")[0], _c09)], WRONG, 3)
                + DP([[(x + 0, y + 230) for x, y in s3.full_curve(s3.circle3d((0, 1.6, 0.5), 0.6, "y")[0], _c09)]], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 투시 상자 안에 원기둥을 그리세요: 윗면 타원 → 양쪽 접선 → 아랫면 타원의 보이는 앞쪽. 눈높이가 원기둥보다 높아 아래 타원이 더 둥급니다. 표시된 점은 타원이 상자 면에 접하는 점입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(lines(_cyl09, _c09), lines(s3.box(1.2, 1.6, 1.2).moved(0, 0.8, 0.5), _c09) + [horizon(_c09, 0, 1080)],
                      key_points=[_c09.project(p) for p in ((-0.6, 1.6, 0.5), (0.6, 1.6, 0.5), (0, 1.6, -0.1), (0, 1.6, 1.1))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 거리가 다른 깡통 세 개를 그리세요. 멀수록 작아지고, 눈높이에서 멀수록(가까이 있을수록 더 내려다보여) 윗면 타원이 둥급니다. 앞 깡통이 가리는 선은 그리지 않습니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_cans, _c09i), [horizon(_c09i, 0, 1080)], tol=26.0),
    },
    "demo": ["원기둥 윤곽"],
}

# F04-10 기울어진 평면 -------------------------------------------------------------------
_c10 = _c04
_box10 = s3.box(2.0, 1.2, 2.0).rotated_y(40).moved(0, 0.6, 0)
_hinge_a = (-0.7, 0.9, 0.7)
_lid_local = s3.box(2.0, 0.08, 2.0)
_lid = _lid_local.moved(0, 0, -1.0).rotated_x(55).moved(0, 1.24, 1.0).rotated_y(40)
_c10i = PCam(eye=(0, 3.0, -3.6), focal=500, cx=540, cy=300)
_slab = s3.box(3.0, 0.1, 1.8).rotated_z(25).rotated_y(30).moved(0, 1.0, 0.6)

LESSONS["F04-10"] = {
    "summary": "열린 뚜껑, 경사판처럼 기울어진 평면의 가장자리는 수평선 위가 아니라 그 위아래 수직선 위의 소실점으로 모입니다.",
    "skill": "기울어진 평면의 경사 소실점을 찾아 열린 뚜껑과 경사판을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 기울어진 평면 — 소실점이 수평선을 벗어난다\n"
        "바닥과 평행한 선의 소실점은 수평선 위에 있습니다. 그런데 **기울어진** 선(열린 뚜껑의 옆 가장자리, 경사판, 지붕 경사)은 수평선 위가 아닌 곳으로 모입니다.\n\n"
        "**경사 소실점 찾기**\n"
        "1. 기울어진 면이 어느 바닥 방향을 따라 기울었는지 찾습니다(뚜껑은 상자 옆 방향).\n"
        "2. 그 바닥 방향의 소실점(VP)을 지나는 **수직선**을 긋습니다.\n"
        "3. 위로 올라가는 경사면의 선은 이 수직선 위쪽의 한 점, 내려가는 경사면은 아래쪽의 한 점으로 모입니다. 많이 기울수록 수평선에서 멀어집니다.\n"
        "4. 기울어진 면의 다른 쪽 가장자리(경첩과 평행한 선)는 원래 VP로 그대로 갑니다.\n\n"
        "**점검**: 뚜껑의 옆 가장자리 두 개를 연장하면 VP 수직선 위의 한 점에서 만나는가? 경첩과 평행한 앞 가장자리는 원래 VP로 가는가?"
    ),
    "why": "열린 상자·노트북·책, 지붕, 경사로, 기울어진 간판처럼 비스듬한 면은 장면에 변화를 줍니다. 경사 소실점을 알면 어떤 기울기든 정확히 그립니다.",
    "review": "상자 뚜껑을 30°, 60°, 90°로 연 모습을 그리고, 각각 경사 소실점이 VP 수직선 위에서 어떻게 움직이는지 확인하세요.",
    "steps": [
        ("1단계: 상자를 2점 투시로 그리고, 경첩 방향과 수직인 바닥 방향의 소실점을 지나는 수직선을 긋습니다.",
         DP(lines(_box10, _c10), INK, 3) + DP([horizon(_c10, 0, 1080)], GUIDE, 2)),
        ("2단계: 뚜껑의 옆 가장자리를 그 수직선 위의 경사 소실점으로 보냅니다.",
         DP(lines(_box10, _c10), GUIDE, 2) + DP(lines(_lid, _c10)[:1], GOOD, 3)),
        ("3단계: 경첩과 평행한 앞 가장자리는 원래 소실점으로 보내 뚜껑을 완성합니다.", DP(s3.scene_lines([_box10, _lid], _c10), INK, 3)),
    ],
    "mistake": ("흔한 실수: 뚜껑 옆 가장자리를 바닥 모서리와 같은 소실점으로 보내 뚜껑이 휘어 보이는 예",
                DP(lines(_box10, _c10), GUIDE, 2) + DP(lines(s3.box(2.0, 0.08, 2.0).moved(-1.3, 1.9, 0).rotated_y(40), _c10), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상자에 뒤쪽 경첩으로 55° 열린 얇은 뚜껑을 그리세요. 뚜껑의 옆 가장자리는 경사 소실점으로, 경첩과 평행한 가장자리는 원래 소실점으로 갑니다. 보이는 선만 그립니다. 자동 평가: 뚜껑 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines_of([_lid], [_box10, _lid], _c10), lines(_box10, _c10) + [horizon(_c10, 0, 1080)], tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 한쪽이 25° 들린 얇은 경사판(널빤지)을 2점 투시로 그리세요. 들린 방향의 가장자리는 경사 소실점(수평선 위쪽)으로 모입니다. 회색 수평선만 주어집니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(lines(_slab, _c10i), [horizon(_c10i, 0, 1080)], tol=26.0),
    },
    "demo": ["뚜껑 윤곽 {n}"],
}

# F04-11 계단 ---------------------------------------------------------------------------
_c11 = PCam(eye=(0, 2.6, -3.4), focal=460, cx=560, cy=360)
_st11 = stairs_solid(4, 0.3, 0.45, 1.6).rotated_y(35).moved(-0.6, 0, 0.3)
_near11 = max(range(len(_st11.verts)), key=lambda i: _c11.nearness(_st11.verts[i]) - _st11.verts[i][1])
_c11i = PCam(eye=(0, 1.7, -2.0), focal=520, cx=540, cy=330)
_st11i = stairs_solid(6, 0.25, 0.5, 2.0).rotated_y(-90).moved(1.0, 0, 0.5)

LESSONS["F04-11"] = {
    "summary": "계단은 같은 크기의 상자를 한 칸씩 올려 쌓은 것입니다. 디딤판 앞 모서리를 잇는 경사선과 소실점으로 계단을 정확히 그립니다.",
    "skill": "경사 보조선과 소실점으로 단 높이·깊이가 일정한 계단을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 계단 — 경사선 위에 쌓인 상자\n"
        "계단은 디딤판(밟는 면)과 챌판(세로 면)이 번갈아 반복됩니다. 모든 단의 높이와 깊이가 같으므로, **디딤판 앞 모서리들을 이으면 한 직선(경사선)**이 됩니다.\n\n"
        "**순서**\n"
        "1. 계단 전체를 감싸는 상자(옆에서 보면 직각삼각형 쐐기)를 원근으로 그립니다.\n"
        "2. 옆면에 계단의 경사선(아래 앞 모서리 → 위 뒤 모서리)을 긋습니다. 이 선은 기울어진 선이므로 경사 소실점(F04-10)으로 갑니다.\n"
        "3. 옆면의 세로 높이를 단 수만큼 나누고(원근 분할 F04-08), 경사선과 만나는 점에서 계단의 옆 윤곽(ㄱ자 반복)을 그립니다.\n"
        "4. 옆 윤곽의 각 꼭짓점에서 계단 폭 방향의 VP로 선을 보내 디딤판과 챌판을 완성합니다.\n\n"
        "**점검**: 디딤판 앞 모서리들이 한 경사선 위에 있는가? 디딤판 가장자리가 모두 같은 VP로 가는가? 멀리 있는 단이 점점 얇아지는가?"
    ),
    "why": "계단은 실내외 배경, 학교·지하철 장면, 판타지 성의 필수 요소입니다. 단이 일정하지 않으면 바로 어색해 보입니다.",
    "review": "옆에서 본 계단과 정면에서 올라가는 계단을 하나씩 그리고, 디딤판 앞 모서리가 한 경사선 위에 있는지 확인하세요.",
    "steps": [
        ("1단계: 계단을 감싸는 쐐기 모양 상자와 경사선을 정합니다.", DP(lines(_st11, _c11), GUIDE, 2)),
        ("2단계: 옆면에 단 높이·깊이가 같은 ㄱ자 윤곽을 경사선을 따라 그립니다.", DP(lines(_st11, _c11)[:1], GOOD, 4) + DP(lines(_st11, _c11)[1:], GUIDE, 2)),
        ("3단계: 윤곽의 꼭짓점에서 계단 폭 방향 소실점으로 선을 보내 디딤판과 챌판을 완성합니다.", DP(lines(_st11, _c11), INK, 3)),
    ],
    "mistake": ("흔한 실수: 단마다 높이·깊이가 달라 디딤판 앞 모서리가 한 경사선 위에 있지 않은 계단",
                DP([[(250, 520), (250, 470), (330, 450), (330, 390), (430, 380), (430, 300), (480, 290), (480, 250), (600, 230)]], WRONG, 4)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 수평선과 계단의 가장 가까운 바닥 꼭짓점이 주어졌습니다. 4단 계단을 2점 투시로 그리고 보이는 모서리만 남기세요. 표시된 점은 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_st11, _c11), [horizon(_c11, 0, 1080)], key_points=visible_vertices(_st11, _c11)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 정면에서 멀리 올라가는 6단 계단을 그리세요. 디딤판 앞 모서리는 수평이고, 옆 가장자리는 중앙 소실점으로 모이며, 멀리 있는 단일수록 얇아집니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_st11i, _c11i), [horizon(_c11i, 0, 1080)], tol=26.0),
    },
    "demo": ["모서리 {n}"],
}

# F04-12 경사로 -------------------------------------------------------------------------
_c12 = PCam(eye=(0, 1.9, -3.8), focal=460, cx=540, cy=380)


def _ramp(length, height, width, rot, x=0.0, z=0.0):
    s = s3.prism([(0.0, 0.0), (length, 0.0), (0.0, height)], width).rotated_x(-90)
    return oriented(s).rotated_y(rot).moved(x, 0, z)


_r12 = _ramp(2.6, 1.0, 1.4, 35, -1.0, 0.0)
_c12i = PCam(eye=(0, 2.0, -4.0), focal=460, cx=540, cy=360)
_scene12i = [s3.box(1.4, 1.2, 1.6).rotated_y(-25).moved(1.3, 0.6, 1.0), _ramp(2.4, 1.2, 1.6, 155, 0.9, 1.6)]

LESSONS["F04-12"] = {
    "summary": "경사로는 기울어진 평면(F04-10)을 가진 쐐기입니다. 올라가는 경사선이 수평선 위의 경사 소실점으로 모이는 것을 이용해 경사로와 단상을 연결합니다.",
    "skill": "경사 소실점으로 오르막·내리막 경사로를 그리고 다른 입체와 연결하는 능력",
    "minutes": 20,
    "theory": (
        "### 경사로 — 기울어진 면을 가진 쐐기\n"
        "경사로는 F03-06의 쐐기를 원근으로 그린 것입니다. 바닥 모서리와 높이 모서리는 평소대로 두 VP와 수직을 따르고, **경사면의 오르는 선만** 경사 소실점으로 갑니다.\n\n"
        "**순서**\n"
        "1. 경사로의 바닥(사각형)을 두 VP로 그립니다.\n"
        "2. 높은 쪽 끝에 세로 모서리를 세워 높이를 정합니다.\n"
        "3. 낮은 쪽 바닥 모서리와 높은 쪽 꼭대기를 잇는 경사선을 긋습니다. 두 경사선(양쪽 가장자리)을 연장하면 **오르막 방향 VP를 지나는 수직선 위**에서 만납니다.\n"
        "4. 내리막이면 경사 소실점이 수평선 **아래**에 생깁니다.\n\n"
        "**연결**: 경사로가 단상과 이어질 때, 경사로 꼭대기 모서리와 단상 윗면 모서리는 같은 높이·같은 VP를 공유합니다.\n\n"
        "**점검**: 양쪽 경사선이 같은 경사 소실점으로 모이는가? 경사로 꼭대기와 단상 윗면이 어긋나지 않는가?"
    ),
    "why": "도로의 오르막, 무대 경사로, 미끄럼틀, 산길처럼 경사진 지면은 장면에 높낮이 변화를 줍니다. 단상·건물과의 연결이 맞아야 공간이 이어집니다.",
    "review": "오르막 경사로와 내리막 경사로를 하나씩 그리고, 각각 경사 소실점이 수평선 위/아래 어디에 생기는지 확인하세요.",
    "steps": [
        ("1단계: 경사로 바닥을 두 소실점으로 그리고 높은 쪽 세로 모서리를 세웁니다.", DP([horizon(_c12, 0, 1080)], GUIDE, 2) + DP(lines(_r12, _c12), GUIDE, 2)),
        ("2단계: 낮은 끝과 높은 끝을 잇는 경사선을 긋습니다. 양쪽 경사선은 수평선 위의 경사 소실점으로 모입니다.",
         DP([horizon(_c12, 0, 1080)], GUIDE, 2) + DP(lines(_r12, _c12), GOOD, 3)),
        ("3단계: 보이는 면을 정리해 경사로를 완성합니다.", DP(lines(_r12, _c12), INK, 4)),
    ],
    "mistake": ("흔한 실수: 경사선 두 개가 서로 다른 곳으로 향해 경사면이 비틀린 경사로",
                DP([horizon(_c12, 0, 1080)], GUIDE, 2) + DP([[(200, 640), (520, 470)], [(320, 700), (640, 560)], [(520, 470), (520, 560)], [(640, 560), (640, 640)]], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오르막 경사로(쐐기)를 2점 투시로 그리세요. 회색 수평선이 주어지고, 표시된 점은 보이는 꼭짓점입니다. 양쪽 경사선이 같은 경사 소실점으로 모이도록 합니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(lines(_r12, _c12), [horizon(_c12, 0, 1080)], key_points=visible_vertices(_r12, _c12)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 단상(상자)에서 내려오는 경사로를 그리세요. 경사로 꼭대기는 단상 윗면과 같은 높이에서 이어지고, 앞 물체가 가리는 선은 그리지 않습니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_scene12i, _c12i), [horizon(_c12i, 0, 1080)], tol=26.0),
    },
    "demo": ["모서리 {n}"],
}

# F04-13 반사와 투시 ---------------------------------------------------------------------
_c13 = PCam(eye=(0, 1.2, -4.0), focal=520, cx=540, cy=400)
_obj13 = [s3.box(0.3, 2.4, 0.3).moved(-1.4, 1.2, 1.0), s3.box(1.2, 0.9, 1.2).rotated_y(30).moved(0.9, 0.45, 2.0)]
_ref13 = [mirrored_y(o) for o in _obj13]
_c13i = PCam(eye=(0, 1.0, -5.0), focal=480, cx=540, cy=360)
_house13 = house_solid(3.0, 2.2, 3.4, 1.3).rotated_y(30).moved(0, 0, 3.0)
_ref13i = mirrored_y(_house13)

LESSONS["F04-13"] = {
    "summary": "수면 반사는 물체를 수면 아래로 뒤집은 '거꾸로 된 물체'를 같은 시점에서 본 것입니다. 수면에 닿는 지점에서 같은 길이만큼 아래로 내려 반사를 그립니다.",
    "skill": "수면을 기준으로 뒤집은 물체를 같은 원근으로 그려 반사를 정확히 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 반사와 투시 — 거꾸로 된 물체를 본다\n"
        "잔잔한 수면은 거울입니다. 수면 반사는 '물체를 위아래로 그린 그림'이 아니라, **물체를 수면 아래로 뒤집어 놓은 가상의 물체**를 같은 눈높이에서 본 모습입니다.\n\n"
        "**규칙**\n"
        "1. 물체가 수면에 닿는 점(또는 물체 아래 수면 위의 점)을 찾습니다.\n"
        "2. 그 점에서 물체 높이만큼 **아래로** 같은 길이를 잽니다. 수직선은 수직 그대로 뒤집힙니다.\n"
        "3. 가로 모서리는 원래와 **같은 소실점**으로 갑니다(뒤집어도 방향은 같음).\n"
        "4. 반사에서 보이는 면은 원래와 다를 수 있습니다. 원래 물체는 윗면이 보여도, 반사는 **아랫면**이 보입니다.\n\n"
        "**점검**: 기둥의 반사 길이가 원래 길이와 같은가(원근상)? 반사의 가로선이 원래와 같은 소실점으로 가는가? 반사에서 윗면 대신 아랫면이 보이는가?"
    ),
    "why": "물가 풍경, 비 온 뒤 도로, 유리·대리석 바닥 반사는 장면을 아름답게 만들고 공간을 넓혀 보입니다. 잘못 그리면 바로 티가 납니다.",
    "review": "물가에 선 막대와 상자를 그리고 반사를 넣어 보세요. 반사에서 상자의 아랫면이 보이는지 확인합니다.",
    "steps": [
        ("1단계: 물체가 수면에 닿는 점에서 수직선을 아래로 연장합니다.",
         DP([horizon(_c13, 0, 1080)], GUIDE, 1, True) + DP([l for o in _obj13 for l in lines(o, _c13)], INK, 3)
         + DP([seg3(_c13, (-1.4, 0, 1.0), (-1.4, -2.4, 1.0))], GUIDE, 2, True)),
        ("2단계: 물체 높이만큼 같은 길이를 아래로 재고, 가로 모서리는 원래와 같은 소실점으로 보냅니다.",
         DP([l for o in _obj13 for l in lines(o, _c13)], INK, 3) + DP(lines(_ref13[0], _c13), GOOD, 3)),
        ("3단계: 뒤집힌 상자는 아랫면이 보입니다. 보이는 면을 정리해 반사를 완성합니다.",
         DP([l for o in _obj13 for l in lines(o, _c13)], INK, 3) + DP(s3.scene_lines_of(_ref13, _ref13, _c13, always_occluders=_obj13), GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 원래 그림을 그대로 뒤집어 붙여, 반사에서도 윗면이 보이고 길이가 짧아진 예",
                DP([l for o in _obj13 for l in lines(o, _c13)], INK, 3)
                + DP([[(x, 2 * _c13.project((0, 0, 2.0))[1] - y) for x, y in l] for l in lines(_obj13[1], _c13)], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 막대와 상자가 수면 위에 서 있습니다. 수면 아래로 뒤집힌 반사를 그리세요. 막대 반사 길이는 원래와 같고, 상자 반사에서는 아랫면이 보입니다. 표시된 점은 반사의 꼭짓점입니다. 자동 평가: 반사 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines_of(_ref13, _ref13, _c13, always_occluders=_obj13), [l for o in _obj13 for l in lines(o, _c13)] + [horizon(_c13, 0, 1080)],
                      key_points=[p for o in _ref13 for p in visible_vertices(o, _c13)
                                  if not any(s3._in_poly(s3.outline(r, _c13))(*p) for r in _obj13)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 호숫가 집의 수면 반사를 그리세요. 지붕 꼭대기 반사가 가장 아래에 옵니다. 회색 선은 집입니다. 자동 평가: 반사 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines_of([_ref13i], [_ref13i], _c13i, always_occluders=[_house13]), lines(_house13, _c13i) + [horizon(_c13i, 0, 1080)], tol=26.0),
    },
    "demo": ["반사 윤곽 {n}"],
}

# F04-14 인체의 단축 ---------------------------------------------------------------------
_c14 = PCam(eye=(0.15, 1.5, -1.9), focal=1000, cx=480, cy=560)
_sh, _el, _wr = (0.35, 1.45, 0.4), (0.15, 1.35, -0.2), (0.0, 1.45, -0.75)
_arm = [s3.sphere(0.13).moved(*_sh), cyl_between(_sh, _el, 0.11), s3.sphere(0.1).moved(*_el), cyl_between(_el, _wr, 0.085),
        s3.box(0.22, 0.26, 0.08).rotated_x(70).moved(_wr[0], _wr[1] + 0.04, _wr[2] - 0.08)]
_c14i = PCam(eye=(0.0, 1.0, -2.0), focal=800, cx=540, cy=400)
_hip, _kn, _an = (0.0, 0.95, 0.4), (0.05, 0.75, -0.15), (0.05, 0.1, -0.05)
_leg = [s3.sphere(0.16).moved(*_hip), cyl_between(_hip, _kn, 0.14), s3.sphere(0.12).moved(*_kn), cyl_between(_kn, _an, 0.1),
        s3.box(0.2, 0.12, 0.38).moved(_an[0], 0.04, _an[2] - 0.12)]

LESSONS["F04-14"] = {
    "summary": "팔다리가 우리 쪽을 향하면 길이는 짧아지고 단면은 둥글어집니다. 팔다리를 원기둥으로 보고 원근의 단축과 겹침으로 앞으로 뻗은 팔을 그립니다.",
    "skill": "팔다리를 원기둥으로 보고 원근 단축과 겹침으로 앞으로 뻗은 동작을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 인체의 단축 — 원기둥이 우리를 향할 때\n"
        "팔을 우리 쪽으로 뻗으면 팔이 **짧아 보이고**(단축), 손이 **커 보입니다**. 팔을 원기둥으로 보면 원리가 분명해집니다. 우리를 향한 원기둥은 길이가 줄고 단면 타원이 **둥글어집니다**.\n\n"
        "**순서**\n"
        "1. 어깨·팔꿈치·손목을 3D 공간의 점으로 정합니다. 화면에서 가까운 점일수록 아래·앞으로 옵니다.\n"
        "2. 관절에 구(공)를, 관절 사이에 원기둥을 놓습니다. 가까운 원기둥일수록 굵게 보입니다.\n"
        "3. **겹침**이 핵심입니다. 앞쪽(가까운) 부위가 뒤쪽 부위를 가립니다. 아래팔이 위팔을, 손이 아래팔을 덮습니다.\n"
        "4. 원기둥의 단면 타원(소매 끝, 손목)을 둥글게 그려 방향을 보여 줍니다.\n\n"
        "**점검**: 가까운 부위가 더 크고 굵은가? 앞 부위가 뒤 부위를 가리는 겹침이 분명한가? 실제 길이보다 짧게(단축) 그렸는가?"
    ),
    "why": "앞으로 뻗은 주먹, 다가오는 발, 손짓처럼 역동적인 동작과 액션 장면은 단축 없이는 그릴 수 없습니다. H01 인체 동세의 원근 버전입니다.",
    "review": "거울 앞에서 팔을 앞으로 뻗은 모습을 보고 원기둥과 구로 단순화해 그려 보세요. 손이 얼마나 커 보이는지 비교합니다.",
    "steps": [
        ("1단계: 어깨·팔꿈치·손목을 공간의 점으로 정합니다. 가까울수록 크게 보입니다.",
         [dot(*D(_c14.project(p)), ACCENT, int(6 + 4 * i)) for i, p in enumerate((_sh, _el, _wr))]),
        ("2단계: 관절에 구, 관절 사이에 원기둥을 놓습니다. 우리를 향한 원기둥은 짧고 굵어 보입니다.", DP(_wire_list := [l for s in _arm for l in lines(s, _c14)], GUIDE, 2)),
        ("3단계: 앞 부위가 뒤 부위를 가리는 겹침을 정리합니다.", DP(s3.scene_lines(_arm, _c14), INK, 3)),
    ],
    "mistake": ("흔한 실수: 팔을 옆에서 본 길이 그대로 그려 앞으로 뻗었는데도 길고 가늘어 보이고, 겹침이 없는 예",
                DP(s3.scene_lines([s3.sphere(0.13).moved(*_sh), cyl_between(_sh, (0.9, 1.35, 0.4), 0.11), cyl_between((0.9, 1.35, 0.4), (1.5, 1.45, 0.4), 0.085)], _c14), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "우리 쪽으로 뻗은 팔을 원기둥과 구로 그리세요: 어깨 구 → 위팔 원기둥 → 팔꿈치 구 → 아래팔 원기둥 → 손(납작한 상자). 앞 부위가 뒤 부위를 가립니다. 표시된 점은 어깨·팔꿈치·손목 위치입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_arm, _c14), [], tol=24.0, key_points=[_c14.project(p) for p in (_sh, _el, _wr)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 무릎을 우리 쪽으로 내밀며 걸어 나오는 다리를 원기둥과 구로 그리세요(엉덩이 관절, 허벅지, 무릎, 정강이, 발). 회색 십자 표시는 엉덩이·무릎·발목 관절의 위치이며, 이 위치에 맞춰 그립니다. 허벅지가 크게 단축됩니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_leg, _c14i), [m for j in (_hip, _kn, _an) for m in _cross(_c14i.project(j))], tol=24.0,
                      key_points=[_c14i.project(j) for j in (_hip, _kn, _an)]),
    },
    "demo": ["윤곽 {n}"],
}

# F04-15 원근법 종합 장면 ----------------------------------------------------------------
_c15 = PCam(eye=(0, 1.6, -6), focal=480, cx=560, cy=470)
_street = [s3.box(3.0, 5.0, 8.0).moved(-4.2, 2.5, 6.0), s3.box(3.0, 3.6, 5.0).moved(4.0, 1.8, 3.5),
           house_solid(3.0, 2.4, 4.0, 1.4).moved(4.0, 0, 10.5), s3.box(0.25, 3.0, 0.25).moved(-1.9, 1.5, 1.0),
           s3.box(0.25, 3.0, 0.25).moved(-1.9, 1.5, 6.0), s3.cylinder(0.35, 0.9).moved(1.6, 0.45, 0.0)]
_road15 = [clip(_c15.project((x, 0, -4.0)), _c15.project((x, 0, 600))) for x in (-2.5, 2.5)]

LESSONS["F04-15"] = {
    "summary": "수평선 하나를 정하고 1점·2점 투시 건물, 반복 기둥, 원근 속 원기둥을 한 장면에 배치해 같은 눈높이·같은 소실점으로 묶습니다.",
    "skill": "하나의 눈높이와 소실점 체계로 여러 물체를 묶어 원근 장면을 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 원근법 종합 장면 — 하나의 눈, 하나의 수평선\n"
        "장면 전체는 **한 사람의 눈**으로 본 것입니다. 그래서 수평선은 하나이고, 같은 방향의 선은 같은 소실점을 공유합니다.\n\n"
        "**순서**\n"
        "1. **수평선**: 장면의 눈높이를 정합니다. 서 있는 사람이면 약 1.6m입니다.\n"
        "2. **소실점**: 거리 방향의 주 소실점을 정합니다(1점 투시 거리).\n"
        "3. **큰 물체**: 건물을 먼저 세웁니다. 땅에 닿는 선과 처마선이 같은 소실점으로 갑니다.\n"
        "4. **반복 요소**: 가로등·기둥은 대각선 연장으로 간격을 줄입니다(F04-08).\n"
        "5. **작은 물체·원기둥**: 통·화분은 눈높이에 맞는 타원 두께로(F04-09).\n"
        "6. **겹침**: 가까운 물체가 먼 물체를 가리도록 정리합니다.\n\n"
        "**크기 기준**: 눈높이가 1.6m이면, 땅에 서 있는 모든 사람의 **눈이 수평선 위에** 옵니다. 사람을 넣을 때 이 규칙으로 크기를 맞춥니다.\n\n"
        "**평가 안내**: 가이드 실습(주어진 거리 장면)은 선 편차로 자동 평가하고, 독립 창작 장면은 체크리스트로 점검합니다."
    ),
    "why": "트랙 전체를 한 장면에 쓰는 원근 종합입니다. 웹툰 배경, 콘셉트 아트의 환경(S03, A04)은 이 장면 구성에서 출발합니다.",
    "review": "오늘의 거리 장면에 서 있는 사람 3명(가까이·중간·멀리)을 넣어 보세요. 세 사람의 눈이 모두 수평선 위에 오는지 확인합니다.",
    "steps": [
        ("1단계: 수평선(눈높이)과 거리 소실점, 도로 가장자리를 정합니다.", DP([horizon(_c15, 0, 1080)] + _road15, GUIDE, 2)
         + [dot(*D(_c15.vanishing_point((0, 0, 1))), ACCENT, 7)]),
        ("2단계: 큰 건물을 같은 소실점으로 세우고, 기둥을 반복 간격으로 놓습니다.",
         DP([horizon(_c15, 0, 1080)] + _road15, GUIDE, 2) + DP([l for s in _street[:5] for l in lines(s, _c15)], GOOD, 2)),
        ("3단계: 원기둥(통)을 더하고 앞 물체가 가리는 선을 정리해 장면을 완성합니다.",
         DP([horizon(_c15, 0, 1080)] + _road15, GUIDE, 2) + DP(s3.scene_lines(_street, _c15), INK, 3)),
    ],
    "mistake": ("흔한 실수: 건물마다 다른 수평선과 소실점을 써서 한 장면인데 땅이 기울고 건물이 떠 보이는 예",
                DP(lines(_street[0], _c15), WRONG, 3) + DP(lines(_street[1], PCam(eye=(0, 4.0, -6), focal=480, cx=560, cy=300)), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 수평선과 도로가 주어진 1점 투시 거리 장면을 그리세요: 왼쪽 큰 건물, 오른쪽 건물과 박공지붕 집, 왼쪽 가로등 두 개, 앞쪽 통. 모든 깊이 방향 선은 같은 소실점으로 모이고, 가까운 물체가 먼 물체를 가립니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_street, _c15), [horizon(_c15, 0, 1080)] + _road15 + vp_mark(_c15.vanishing_point((0, 0, 1))),
                      key_points=[_c15.vanishing_point((0, 0, 1))]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "창작: 내가 정한 장소(골목, 교실, 기차역, 판타지 마을 등)를 1점 또는 2점 투시 장면으로 그리세요. 건물·반복 요소·원기둥 물체·사람 2명 이상을 넣고, 체크리스트로 스스로 점검합니다(약 40분).",
        "spec": _rubric([
            "수평선이 하나이고, 같은 방향의 선이 모두 같은 소실점으로 모이는가",
            "반복 요소(기둥, 창, 타일)의 간격이 멀어질수록 일정한 비율로 좁아지는가",
            "원기둥 물체의 타원 두께가 눈높이와의 거리에 맞는가",
            "서 있는 사람들의 눈이 수평선 높이에 있는가(같은 땅 위라면)",
            "가까운 물체가 먼 물체를 가리는 겹침이 정리되어 있는가",
        ]),
    },
    "demo": ["보이는 선 {n}"],
}
