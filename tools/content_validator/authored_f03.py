"""Authored content for track F03 (입체와 공간).

Targets are computed from real 3D solids (solid3d.py): visible edges and silhouettes under an
orthographic camera, hidden edges for the transparent box, occlusion between solids, and visible
halves of section/contour circles. The learner sees construction references (axes, given edges,
outlines) and draws the rest. Exercise space 1080x1080, diagram space 800x640.
"""

import math

import solid3d as s3
from curriculum_geometry import (
    ACCENT, GOOD, GUIDE, INK, WRONG,
    arrow, dot, flat, line, poly, segments_of,
)
from solid3d import Camera

R = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731


def _spec(target_lines, reference_lines, tol=26.0, key_points=None, **extra):
    spec = {
        "targetType": "LINE_SEGMENTS",
        "segments": segments_of([R(p) for p in target_lines]),
        "tolerancePx": tol,
        "reference": [flat(p) for p in reference_lines],
    }
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    spec.update(extra)
    return spec


def _rubric(checklist):
    return {"targetType": "RUBRIC_COMPOSITION", "checklistKo": list(checklist)}


def _lines(solid, cam, hidden=False):
    return s3.drawn_edges(solid, cam, hidden=hidden)


def _P(polys, color=INK, width=3, dashed=False):
    return [poly(p, color, width, dashed) for p in polys if len(p) >= 2]


def _visible_vertices(solid, cam):
    facing = [cam.facing(solid.normal(f)) for f in solid.faces]
    out = []
    for i, v in enumerate(solid.verts):
        if any(facing[k] for k, f in enumerate(solid.faces) if i in f):
            out.append(cam.project(v))
    return out


def _axis_line(cam, a, b):
    return [cam.project(a), cam.project(b)]


def _section_loop(points3d, cam):
    return [cam.project(p) for p in points3d] + [cam.project(points3d[0])]


# ---------- extra solids ----------

def _house(w=1.2, h=0.8, d=1.6, roof=0.6):
    # pentagon profile in XY, extruded along Z
    prof = [(-w / 2, -h / 2), (w / 2, -h / 2), (w / 2, h / 2), (0, h / 2 + roof), (-w / 2, h / 2)]
    s = s3.prism([(x, y) for x, y in prof], d)  # extruded along Y using (x,z)=(x,y)
    return s.rotated_x(-90)


def _obelisk(w=0.8, h=1.4, top=0.6):
    x, z = w / 2, w / 2
    y0, y1 = -h / 2, h / 2
    v = [(-x, y0, -z), (x, y0, -z), (x, y0, z), (-x, y0, z), (-x, y1, -z), (x, y1, -z), (x, y1, z), (-x, y1, z), (0, y1 + top, 0)]
    f = [[0, 1, 2, 3], [0, 4, 5, 1], [1, 5, 6, 2], [2, 6, 7, 3], [3, 7, 4, 0], [4, 8, 5], [5, 8, 6], [6, 8, 7], [7, 8, 4]]
    s = s3.Solid(v, f)
    c = s.center()
    for k, face in enumerate(s.faces):
        mid = tuple(sum(s.verts[i][a] for i in face) / len(face) for a in range(3))
        if sum(s.normal(face)[a] * (mid[a] - c[a]) for a in range(3)) < 0:
            s.faces[k] = face[::-1]
    return s


def _wedge():
    return s3.prism([(-0.7, -0.4), (0.7, -0.4), (-0.7, 0.45)], 1.2).rotated_x(-90)


def _chamfer_box():
    prof = [(-0.6, -0.5), (0.6, -0.5), (0.6, 0.15), (0.25, 0.5), (-0.6, 0.5)]
    return s3.prism(prof, 1.0).rotated_x(-90)


def _frame(t):
    t = s3._norm(t)
    up = (0.0, 1.0, 0.0) if abs(t[1]) < 0.9 else (1.0, 0.0, 0.0)
    a = s3._norm(s3._cross(t, up))
    b = s3._norm(s3._cross(a, t))
    return a, b


def _tube(spine, radii, n=40):
    rings_pts, rings_nrm = [], []
    verts, faces = [], []
    idx = []
    for k, (p, r) in enumerate(zip(spine, radii)):
        t = s3._sub(spine[min(k + 1, len(spine) - 1)], spine[max(k - 1, 0)])
        a, b = _frame(t)
        ring = []
        pts, nrm = [], []
        for i in range(n):
            ang = 2 * math.pi * i / n
            d = tuple(a[j] * math.cos(ang) + b[j] * math.sin(ang) for j in range(3))
            ring.append(len(verts))
            verts.append(tuple(p[j] + d[j] * r for j in range(3)))
            pts.append(verts[-1])
            nrm.append(d)
        pts.append(pts[0]); nrm.append(nrm[0])
        idx.append(ring)
        rings_pts.append(pts)
        rings_nrm.append(nrm)
    for k in range(len(idx) - 1):
        for i in range(n):
            j = (i + 1) % n
            faces.append([idx[k][i], idx[k][j], idx[k + 1][j], idx[k + 1][i]])
    faces.append(idx[0][::-1])
    faces.append(idx[-1])
    s = s3.Solid(verts, faces, smooth=True)
    # orient each quad outward using the local spine point
    for k in range(len(idx) - 1):
        for i in range(n):
            fi = k * n + i
            f = s.faces[fi]
            mid = tuple(sum(s.verts[q][a] for q in f) / 4 for a in range(3))
            sp = tuple((spine[k][a] + spine[k + 1][a]) / 2 for a in range(3))
            if sum(s.normal(f)[a] * (mid[a] - sp[a]) for a in range(3)) < 0:
                s.faces[fi] = f[::-1]
    for fi in (len(s.faces) - 2, len(s.faces) - 1):
        f = s.faces[fi]
        mid = tuple(sum(s.verts[q][a] for q in f) / len(f) for a in range(3))
        c = s.center()
        if sum(s.normal(f)[a] * (mid[a] - c[a]) for a in range(3)) < 0:
            s.faces[fi] = f[::-1]
    return s, rings_pts, rings_nrm


def _bean():
    spine = [(math.cos(math.radians(a)) * 0.9, math.sin(math.radians(a)) * 0.45 - 0.1, 0.0) for a in range(200, 341, 7)]
    m = len(spine)
    radii = [0.06 + 0.32 * math.sin(math.pi * k / (m - 1)) ** 0.6 for k in range(m)]
    return _tube(spine, radii)


def _worm():
    spine = [(-1.1 + 2.2 * k / 24, 0.35 * math.sin(k / 24 * 2 * math.pi), 0.25 * math.cos(k / 24 * math.pi)) for k in range(25)]
    radii = [0.05 + 0.22 * math.sin(math.pi * k / 24) ** 0.5 for k in range(25)]
    return _tube(spine, radii)


_DOME_PROFILE = [(0.7 * math.cos(math.radians(a)) + 1e-4, 0.7 * math.sin(math.radians(a)) - 0.35) for a in range(0, 91, 5)]
_VASE_PROFILE = [(0.32, -0.7), (0.42, -0.55), (0.5, -0.3), (0.48, -0.05), (0.36, 0.2), (0.22, 0.4), (0.2, 0.55), (0.28, 0.7)]


def _revolve_ring(profile_r, y, n=96, slope=0.0):
    """Ring on a surface of revolution; slope = dr/dy there, so the normal tilts up/down correctly."""
    pts, radial = s3.circle3d((0, y, 0), profile_r, "y", n)
    nrm = [(d[0], -slope * profile_r, d[2]) for d in radial]
    return pts, nrm


def _profile_slope(profile, k):
    a = profile[max(k - 1, 0)]
    b = profile[min(k + 1, len(profile) - 1)]
    return (b[0] - a[0]) / (b[1] - a[1])


# ======================================================================================
LESSONS = {}

# F03-01 정육면체 -------------------------------------------------------------------------
_c1 = Camera(35, 25, 230, 540, 560)
_cube = s3.box()
_c1_near = _cube.verts[4]  # (-.5,-.5,.5)?
_near_idx = max(range(8), key=lambda i: _c1.depth(_cube.verts[i]))
_nv = _cube.verts[_near_idx]
_axes = [[_c1.project(_nv), _c1.project(tuple(_nv[a] - (1 if _nv[a] > 0 else -1) * (1 if a == k else 0) for a in range(3)))] for k in range(3)]
_c1i = Camera(18, 12, 240, 560, 560)
_near_i = max(range(8), key=lambda i: _c1i.depth(_cube.verts[i]))
_vert_edge_i = [_c1i.project(_cube.verts[_near_i]), _c1i.project((_cube.verts[_near_i][0], -_cube.verts[_near_i][1], _cube.verts[_near_i][2]))]
_dc = Camera(35, 25, 170, 400, 330)

LESSONS["F03-01"] = {
    "summary": "가장 가까운 꼭짓점에서 뻗는 세 축으로 정육면체를 세우고, 평행한 모서리끼리 같은 방향을 유지합니다.",
    "skill": "세 축 방향과 평행 관계로 정육면체를 정확히 세우는 능력",
    "minutes": 15,
    "theory": (
        "### 정육면체 — 세 방향, 네 개씩\n"
        "정육면체에는 모서리가 12개 있지만 **방향은 세 가지**뿐입니다. 세로 방향 4개, 왼쪽으로 물러나는 방향 4개, 오른쪽으로 물러나는 방향 4개. "
        "같은 방향의 모서리는 서로 평행합니다(이 트랙은 평행 투영을 씁니다. 멀수록 좁아지는 원근은 F04에서 다룹니다).\n\n"
        "**순서**\n"
        "1. 가장 가까운 꼭짓점을 정하고, 거기서 세 축(세로 1, 물러나는 방향 2)을 긋습니다.\n"
        "2. 각 축 위에 모서리 길이를 정합니다. 보는 각도에 따라 물러나는 모서리는 짧아 보입니다(단축).\n"
        "3. 나머지 모서리는 **이미 그은 같은 방향의 모서리와 평행하게** 긋습니다.\n"
        "4. 보이는 면은 3개, 보이는 모서리는 9개입니다. 숨은 3개는 F03-10에서 다룹니다.\n\n"
        "**점검**: 평행해야 할 모서리 네 개가 정말 평행한가? 윗면이 마름모처럼 너무 납작하거나 너무 크지 않은가?"
    ),
    "why": "정육면체는 모든 입체 드로잉의 기본 상자입니다. 상자를 정확히 세우면 그 안에 원기둥·구·인체 덩어리까지 넣을 수 있습니다.",
    "review": "각도를 바꿔 정육면체 3개를 그리고, 각 상자에서 세 방향의 모서리가 4개씩 평행한지 색을 달리해 확인해 보세요.",
    "steps": [
        ("1단계: 가장 가까운 꼭짓점에서 세 축(세로 하나, 물러나는 방향 둘)을 긋습니다.",
         _P([[_dc.project(_nv), _dc.project(tuple(_nv[a] - (1 if _nv[a] > 0 else -1) * (1 if a == k else 0) for a in range(3)))] for k in range(3)], GOOD, 4)
         + [dot(*_dc.project(_nv), ACCENT, 8)]),
        ("2단계: 같은 방향의 모서리는 평행합니다. 예를 들어 세로 모서리 4개(파란색)는 모두 평행하고, 나머지 두 방향도 4개씩입니다.",
         _P(_lines(_cube, _dc), GUIDE, 2) + _P(_lines(_cube, _dc, hidden=True), GUIDE, 1, True)
         + _P([[_dc.project(_cube.verts[a]), _dc.project(_cube.verts[b])] for a, b in ((0, 3), (1, 2), (5, 6), (4, 7))], GOOD, 4)),
        ("3단계: 보이는 9개 모서리로 정육면체를 완성합니다. 보이는 면은 3개입니다.", _P(_lines(_cube, _dc), INK, 4)),
    ],
    "mistake": ("흔한 실수: 평행해야 할 모서리가 벌어져(원근도 평행도 아닌) 상자가 뒤틀린 예",
                [poly([(250, 220), (420, 160), (600, 230), (430, 300), (250, 220)], WRONG, 3),
                 line(250, 220, 260, 450, WRONG, 3), line(430, 300, 420, 560, WRONG, 3), line(600, 230, 560, 440, WRONG, 3),
                 line(260, 450, 420, 560, WRONG, 3), line(420, 560, 560, 440, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 세 축(가장 가까운 꼭짓점에서 뻗은 모서리)에서 시작해 정육면체의 보이는 모서리 9개를 완성하세요. 표시된 점은 보이는 꼭짓점 7개입니다. 같은 방향 모서리끼리 평행하게 긋습니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_cube, _c1), _axes, key_points=_visible_vertices(_cube, _c1)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 세로 모서리 하나만 주어진 정육면체를 완성하세요(이번에는 정면에 더 가깝게 돌아간 각도). 세로 모서리 길이를 기준으로 물러나는 모서리의 짧아짐을 판단합니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_cube, _c1i), [_vert_edge_i], tol=30.0),
    },
    "demo": ["모서리 {n}"],
}

# F03-02 직육면체와 단면 ------------------------------------------------------------------
_c2 = Camera(30, 22, 220, 540, 560)
_b2 = s3.box(2.0, 0.9, 0.9)
_sec2 = [(0, -0.45, -0.45), (0, 0.45, -0.45), (0, 0.45, 0.45), (0, -0.45, 0.45)]
_c2i = Camera(40, 20, 230, 540, 540)
_b2i = s3.box(0.9, 2.0, 0.9)
_yi = -1.0 + 2.0 / 3
_sec2i = [(-0.45, _yi, -0.45), (0.45, _yi, -0.45), (0.45, _yi, 0.45), (-0.45, _yi, 0.45)]
_d2 = Camera(30, 22, 150, 400, 320)

LESSONS["F03-02"] = {
    "summary": "직육면체의 비례를 세 축 길이로 정하고, 상자를 가로지르는 단면을 그려 속까지 입체로 이해합니다.",
    "skill": "직육면체를 비례대로 세우고 내부를 가로지르는 단면을 정확히 그리는 능력",
    "minutes": 15,
    "theory": (
        "### 직육면체와 단면 — 상자를 잘라 본다\n"
        "직육면체는 세 축의 길이가 서로 다른 상자입니다. 정육면체처럼 세 방향 평행 규칙은 같고, **각 축의 길이 비율**만 다릅니다(예: 가로 2 : 세로 1 : 깊이 1).\n\n"
        "**단면**은 상자를 칼로 잘랐을 때 생기는 면입니다. 단면을 그려 보면 입체를 '껍데기'가 아니라 '속이 찬 덩어리'로 이해하게 됩니다.\n\n"
        "**단면 그리기**\n"
        "1. 자를 위치를 정합니다(예: 가로 길이의 가운데).\n"
        "2. 그 위치에서 각 면 위에 자른 선을 긋습니다. 윗면에서는 깊이 방향과 평행, 앞면에서는 세로 방향과 평행합니다.\n"
        "3. 네 선이 만나 닫힌 사각형(단면)이 되는지 확인합니다. 뒷면·아랫면의 선은 숨어 있지만 단면 이해를 위해 연하게 이어 봅니다.\n\n"
        "**점검**: 단면의 네 변이 각각 상자의 어떤 모서리와 평행한지 말할 수 있는가? 가운데를 잘랐다면 단면이 정확히 가운데에 있는가?"
    ),
    "why": "단면은 원기둥의 타원, 인체 몸통의 굴곡, 자동차 차체처럼 복잡한 입체를 이해하는 핵심 도구입니다. F03-13 등고선으로 이어집니다.",
    "review": "책 한 권을 상자로 보고 그린 뒤, 두께 방향 가운데를 자른 단면을 그려 보세요. 단면 각 변이 어느 모서리와 평행한지 확인합니다.",
    "steps": [
        ("1단계: 세 축의 길이 비율(가로 2 : 세로 1 : 깊이 1)로 직육면체를 세웁니다.", _P(_lines(_b2, _d2), INK, 3)),
        ("2단계: 자를 위치(가로의 가운데)를 윗면과 앞면에 표시합니다.",
         _P(_lines(_b2, _d2), GUIDE, 2) + [dot(*_d2.project(p), ACCENT, 7) for p in _sec2]),
        ("3단계: 각 면 위에 자른 선을 이어 닫힌 단면을 만듭니다. 숨은 쪽 선은 연하게 이어 봅니다.",
         _P(_lines(_b2, _d2), GUIDE, 2) + _P([_section_loop(_sec2, _d2)], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 단면 선을 상자 모서리와 평행하게 긋지 않아 단면이 비틀린 예",
                _P(_lines(_b2, _d2), GUIDE, 2) + [poly([(_d2.project(_sec2[0])[0] + 30, _d2.project(_sec2[0])[1]), _d2.project(_sec2[1]),
                                                     (_d2.project(_sec2[2])[0] - 40, _d2.project(_sec2[2])[1]), _d2.project(_sec2[3]),
                                                     (_d2.project(_sec2[0])[0] + 30, _d2.project(_sec2[0])[1])], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 직육면체(가로 2 : 세로 1 : 깊이 1)를 가로 길이의 가운데에서 세로로 자른 단면을 그리세요. 표시된 점이 단면의 네 꼭짓점입니다. 숨은 쪽 변까지 이어 닫힌 사각형으로 그립니다. 자동 평가: 단면 편차와 길이 충족률.",
        "spec": _spec([_section_loop(_sec2, _c2)], _lines(_b2, _c2), key_points=[_c2.project(p) for p in _sec2]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 세로로 긴 회색 직육면체(1 : 2 : 1)를 아래에서 1/3 높이에서 수평으로 자른 단면을 그리세요. 자동 평가: 단면 편차와 길이 충족률.",
        "spec": _spec([_section_loop(_sec2i, _c2i)], _lines(_b2i, _c2i)),
    },
    "demo": ["단면 한 바퀴"],
}

# F03-03 구와 타원 단면 ------------------------------------------------------------------
_c3 = Camera(25, 25, 380, 540, 540)
_sph = s3.sphere(0.5)
_eq = s3.circle3d((0, 0, 0), 0.5, "y")[0]
_mer = s3.circle3d((0, 0, 0), 0.5, "x")[0]
_c3i = Camera(20, 45, 380, 540, 540)
_lats = [s3.circle3d((0, y, 0), math.sqrt(0.25 - y * y), "y")[0] for y in (-0.25, 0.0, 0.25)]
_d3 = Camera(25, 25, 300, 400, 320)

LESSONS["F03-03"] = {
    "summary": "구의 외곽은 언제나 원이지만, 구를 지나는 단면은 보는 각도에 따라 타원으로 보입니다. 단면 타원으로 구의 방향을 나타냅니다.",
    "skill": "구를 지나는 단면을 올바른 타원으로 그려 구의 기울기와 입체감을 표현하는 능력",
    "minutes": 15,
    "theory": (
        "### 구와 타원 단면 — 원 안의 타원\n"
        "구는 어느 방향에서 봐도 외곽이 **원**입니다. 그래서 외곽만으로는 구가 어느 쪽을 향하는지 알 수 없습니다. "
        "구 위에 적도와 경선 같은 **단면선**을 그리면 방향과 입체감이 생깁니다.\n\n"
        "**규칙**\n"
        "1. 구의 중심을 지나는 단면(적도, 경선)은 외곽 원에 **양 끝이 닿는** 타원입니다. 타원의 장축 길이는 원의 지름과 같습니다.\n"
        "2. 단면이 우리 쪽으로 기울수록 타원이 둥글어지고, 눈높이와 나란할수록 납작해집니다.\n"
        "3. 적도와 경선은 서로 수직인 단면이라, 한쪽이 납작하면 다른 쪽은 둥급니다.\n"
        "4. 중심을 지나지 않는 단면(위도선)은 더 작은 원이며, 외곽에 닿지 않을 수 있습니다.\n\n"
        "**점검**: 중심 단면 타원의 양 끝이 외곽 원에 정확히 닿는가? 위도선들의 납작한 정도가 서로 일관되는가?"
    ),
    "why": "머리, 눈알, 관절, 과일처럼 둥근 형태의 방향은 단면 타원으로 표현합니다. H03 얼굴의 머리 십자 축이 바로 이 원리입니다.",
    "review": "구 세 개를 그리고 각각 다른 방향의 적도·경선을 넣어, 구가 위·옆·아래를 향하는 것처럼 보이게 해 보세요.",
    "steps": [
        ("1단계: 외곽 원을 그립니다. 구는 어느 방향에서 봐도 외곽이 원입니다.", _P(_lines(_sph, _d3), INK, 3)),
        ("2단계: 중심을 지나는 적도 단면은 양 끝이 외곽에 닿는 타원입니다.",
         _P(_lines(_sph, _d3), GUIDE, 2) + _P([s3.full_curve(_eq, _d3)], GOOD, 4)),
        ("3단계: 적도와 수직인 경선 단면을 더하면 구의 방향이 분명해집니다.",
         _P(_lines(_sph, _d3), GUIDE, 2) + _P([s3.full_curve(_eq, _d3)], INK, 3) + _P([s3.full_curve(_mer, _d3)], GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 중심 단면 타원이 외곽 원에 닿지 않거나(작게 그림) 끝이 뾰족해 구가 납작한 원반처럼 보이는 예",
                _P(_lines(_sph, _d3), GUIDE, 2) + [poly([(260, 330), (400, 290), (540, 330), (400, 370), (260, 330)], WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 구의 외곽 원 안에 서로 수직인 중심 단면 두 개(적도와 경선)를 타원으로 그리세요. 각 타원의 양 끝은 외곽 원에 닿아야 합니다. 앞뒤 전체를 한 바퀴씩 그립니다. 자동 평가: 단면 타원 편차와 길이 충족률.",
        "spec": _spec([s3.full_curve(_eq, _c3), s3.full_curve(_mer, _c3)], _lines(_sph, _c3), tol=26.0,
                      key_points=[_c3.project(p) for p in (_eq[0], _eq[24], _eq[48], _eq[72], _mer[24], _mer[72])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위에서 더 내려다본 회색 구에 수평 단면 세 개(위쪽 1/4, 가운데, 아래쪽 1/4 높이)를 그리세요. 가운데 단면만 외곽에 닿고, 위·아래 단면은 더 작습니다. 자동 평가: 단면 편차와 길이 충족률.",
        "spec": _spec([s3.full_curve(p, _c3i) for p in _lats], _lines(_sph, _c3i), tol=26.0),
    },
    "demo": ["적도 단면", "경선 단면"],
}

# F03-04 원기둥 ---------------------------------------------------------------------------
_c4 = Camera(30, 22, 300, 540, 560)
_cyl = s3.cylinder(0.45, 1.3)
_c4i = Camera(35, 20, 300, 540, 560)
_cyl_i = s3.cylinder(0.35, 1.5).rotated_z(90)
_d4 = Camera(30, 22, 210, 400, 330)

LESSONS["F03-04"] = {
    "summary": "중심축에 수직인 두 타원과 그 타원에 접하는 두 직선으로 원기둥을 세웁니다. 가까운 타원은 더 둥급니다는 착각을 바로잡습니다.",
    "skill": "축에 수직인 타원 단면과 접선으로 원기둥을 정확히 세우는 능력",
    "minutes": 15,
    "theory": (
        "### 원기둥 — 축, 두 타원, 두 접선\n"
        "원기둥은 같은 원 두 개를 축으로 이은 입체입니다. 비스듬히 보면 위·아래 원이 타원으로 보입니다.\n\n"
        "**순서**\n"
        "1. **중심축**을 먼저 긋습니다. 원기둥이 기울어 있으면 축도 기울입니다.\n"
        "2. 축의 양 끝에 **축에 수직인** 타원을 그립니다. 타원의 단축은 축과 같은 방향에 놓입니다(이것이 가장 중요한 규칙입니다).\n"
        "3. 두 타원의 가장 바깥 점을 잇는 **접선** 두 개를 긋습니다. 이 선은 타원에 스치듯 닿아야지 꺾여 들어가면 안 됩니다.\n"
        "4. 위에서 내려다보면 윗면 타원은 전체가 보이고, 아랫면 타원은 앞쪽 절반만 보입니다.\n\n"
        "**평행 투영 주의**: 이 트랙은 평행 투영이라 두 타원의 납작한 정도가 같습니다. 원근(F04)에서는 눈높이에서 먼 타원이 더 둥글어집니다.\n\n"
        "**점검**: 타원의 단축이 축과 일직선인가? 아랫면이 직선으로 잘린 '깡통 바닥'처럼 그려지지 않았는가?"
    ),
    "why": "컵, 병, 기둥, 팔다리, 손가락처럼 원통형 사물이 많습니다. 축과 타원 단면 관계를 알면 어떤 방향으로 기울어진 원통도 그릴 수 있습니다.",
    "review": "세운 원기둥, 눕힌 원기둥, 비스듬히 기운 원기둥을 하나씩 그리고, 각각 타원의 단축이 축 방향과 일치하는지 확인하세요.",
    "steps": [
        ("1단계: 중심축을 먼저 긋습니다.", [line(*_d4.project((0, -0.65, 0)), *_d4.project((0, 0.65, 0)), ACCENT, 3)]),
        ("2단계: 축 양 끝에 축과 수직인 타원을 그립니다. 타원의 단축은 축 방향과 일치합니다.",
         [line(*_d4.project((0, -0.65, 0)), *_d4.project((0, 0.65, 0)), ACCENT, 2, True)]
         + _P([s3.full_curve(s3.circle3d((0, 0.65, 0), 0.45, "y")[0], _d4), s3.full_curve(s3.circle3d((0, -0.65, 0), 0.45, "y")[0], _d4)], GOOD, 3)),
        ("3단계: 두 타원에 접하는 직선 두 개를 긋고, 아랫면은 보이는 앞쪽 절반만 남깁니다.", _P(_lines(_cyl, _d4), INK, 4)),
    ],
    "mistake": ("흔한 실수: 아랫면을 직선으로 잘라 그리거나, 타원 단축이 축과 어긋나 원기둥이 비틀린 예",
                [poly(s3.full_curve(s3.circle3d((0, 0.65, 0), 0.45, "y")[0], _d4), WRONG, 3)]
                + [line(*_d4.project((-0.45 * 0.866, 0.65, 0.45 * 0.5)), *_d4.project((-0.45 * 0.866, -0.65, 0.45 * 0.5)), WRONG, 3)]
                + [line(*_d4.project((0.45 * 0.866, 0.65, -0.45 * 0.5)), *_d4.project((0.45 * 0.866, -0.65, -0.45 * 0.5)), WRONG, 3)]
                + [line(*_d4.project((-0.45 * 0.866, -0.65, 0.45 * 0.5)), *_d4.project((0.45 * 0.866, -0.65, -0.45 * 0.5)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 중심축을 기준으로 세워진 원기둥을 그리세요: 윗면 타원(전체) → 양옆 접선 두 개 → 아랫면 타원의 보이는 앞쪽 절반. 표시된 점은 위·아래 타원의 좌우 끝입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(_lines(_cyl, _c4), [_axis_line(_c4, (0, -0.75, 0), (0, 0.75, 0))],
                      key_points=[_c4.project(p) for p in ((-0.45, 0.65, 0), (0.45, 0.65, 0), (-0.45, -0.65, 0), (0.45, -0.65, 0))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 옆으로 눕힌 원기둥을 회색 축을 따라 그리세요. 이번에는 양 끝 타원이 세로로 서 있고, 타원의 단축이 눕힌 축 방향과 일치해야 합니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(_lines(_cyl_i, _c4i), [_axis_line(_c4i, (-0.85, 0, 0), (0.85, 0, 0))], tol=28.0),
    },
    "demo": ["원기둥 윤곽"],
}

# F03-05 원뿔 -----------------------------------------------------------------------------
_c5 = Camera(30, 22, 320, 540, 560)
_cone = s3.cone(0.5, 1.2)
_c5i = Camera(25, 18, 300, 540, 540)
_cone_i = s3.cone(0.45, 1.3).rotated_z(150).rotated_x(35)
_d5 = Camera(30, 22, 220, 400, 330)

LESSONS["F03-05"] = {
    "summary": "축 위의 꼭짓점과 축에 수직인 바닥 타원을 정하고, 꼭짓점에서 타원에 접하는 두 선으로 원뿔을 만듭니다.",
    "skill": "꼭짓점과 바닥 타원, 접선으로 다양한 방향의 원뿔을 세우는 능력",
    "minutes": 15,
    "theory": (
        "### 원뿔 — 꼭짓점에서 타원으로\n"
        "원뿔은 바닥 원 하나와 꼭짓점 하나로 이루어집니다. 원기둥과 마찬가지로 **축**이 기준입니다.\n\n"
        "**순서**\n"
        "1. 축을 긋고 한쪽 끝을 꼭짓점, 다른 쪽 끝을 바닥 중심으로 정합니다.\n"
        "2. 바닥 중심에 **축에 수직인** 타원을 그립니다(단축이 축 방향).\n"
        "3. 꼭짓점에서 타원에 **접하는** 두 선을 긋습니다. 접점은 타원의 좌우 끝이 아니라, 꼭짓점 쪽으로 조금 올라간 곳일 수 있습니다.\n"
        "4. 위에서 보면 바닥 타원은 앞쪽 일부만 보이고, 아래에서 올려다보거나 원뿔이 기울어 바닥이 우리를 향하면 바닥 타원 전체가 보입니다.\n\n"
        "**점검**: 꼭짓점에서 내려온 선이 타원에 스치듯 닿는가(타원을 뚫고 들어가거나 떨어져 있지 않은가)? 기울어진 원뿔에서도 타원의 단축이 축과 일직선인가?"
    ),
    "why": "모자, 깔때기, 나무 실루엣, 손가락 끝, 뿔처럼 끝이 모이는 형태는 원뿔에서 출발합니다. 원뿔 단면은 원근 속 원(F04) 이해에도 쓰입니다.",
    "review": "똑바로 선 원뿔, 거꾸로 선 원뿔, 옆으로 누운 원뿔을 그리고 각각 바닥 타원이 어디까지 보이는지 생각해 보세요.",
    "steps": [
        ("1단계: 축을 긋고 꼭짓점과 바닥 중심을 정합니다.",
         [line(*_d5.project((0, -0.6, 0)), *_d5.project((0, 0.6, 0)), ACCENT, 3), dot(*_d5.project((0, 0.6, 0)), GOOD, 8)]),
        ("2단계: 바닥 중심에 축과 수직인 타원을 그립니다.",
         [line(*_d5.project((0, -0.6, 0)), *_d5.project((0, 0.6, 0)), ACCENT, 2, True)]
         + _P([s3.full_curve(s3.circle3d((0, -0.6, 0), 0.5, "y")[0], _d5)], GOOD, 3)),
        ("3단계: 꼭짓점에서 타원에 접하는 두 선을 긋고, 바닥의 보이는 부분만 남깁니다.", _P(_lines(_cone, _d5), INK, 4)),
    ],
    "mistake": ("흔한 실수: 꼭짓점에서 타원의 좌우 끝으로 선을 그어 접선이 꺾여 들어가고, 바닥을 직선으로 닫은 예",
                [line(*_d5.project((0, 0.6, 0)), *_d5.project((-0.5, -0.6, 0)), WRONG, 3),
                 line(*_d5.project((0, 0.6, 0)), *_d5.project((0.5, -0.6, 0)), WRONG, 3),
                 line(*_d5.project((-0.5, -0.6, 0)), *_d5.project((0.5, -0.6, 0)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 축을 따라 똑바로 선 원뿔을 그리세요: 바닥 타원의 보이는 부분 → 꼭짓점에서 타원에 접하는 두 선. 표시된 점은 꼭짓점과 바닥 타원의 좌우 끝입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(_lines(_cone, _c5), [_axis_line(_c5, (0, -0.6, 0), (0, 0.6, 0))],
                      key_points=[_c5.project(p) for p in ((0, 0.6, 0), (-0.5, -0.6, 0), (0.5, -0.6, 0))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 꼭짓점이 아래쪽으로 기울어진 원뿔을 회색 축을 따라 그리세요. 이번에는 바닥이 비스듬히 우리를 향해 바닥 타원 전체가 보입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(_lines(_cone_i, _c5i), [_axis_line(_c5i, *[tuple(v) for v in (
            s3.Solid([(0, -0.65, 0), (0, 0.65, 0)], []).rotated_z(150).rotated_x(35).verts)])], tol=28.0),
    },
    "demo": ["원뿔 윤곽"],
}

# F03-06 쐐기와 각기둥 --------------------------------------------------------------------
_c6 = Camera(-35, 22, 260, 540, 560)
_wdg = _wedge()
_c6i = Camera(20, 28, 280, 540, 560)
_hexp = s3.prism(s3.regular_poly_xz(0.55, 6, 0), 1.2)
_d6 = Camera(-35, 22, 180, 400, 330)

LESSONS["F03-06"] = {
    "summary": "단면 모양(삼각형, 육각형)을 먼저 그리고 그 단면을 축 방향으로 밀어내 쐐기와 각기둥을 만듭니다.",
    "skill": "단면 다각형을 축 방향으로 밀어내 각기둥과 쐐기를 정확히 그리는 능력",
    "minutes": 15,
    "theory": (
        "### 쐐기와 각기둥 — 단면을 밀어낸다\n"
        "각기둥은 하나의 다각형 단면을 **한 방향으로 밀어낸** 입체입니다. 삼각기둥(쐐기), 육각기둥(연필), 오각기둥(집 모양)이 모두 같은 원리입니다.\n\n"
        "**순서**\n"
        "1. 앞쪽 단면(삼각형, 육각형)을 먼저 그립니다. 단면 자체도 비스듬히 보이므로 정다각형이 찌그러져 보입니다.\n"
        "2. 단면의 각 꼭짓점에서 **같은 방향, 같은 길이**의 평행선을 긋습니다(밀어내기 방향).\n"
        "3. 평행선 끝을 이어 뒤쪽 단면을 만듭니다. 뒤 단면은 앞 단면과 똑같은 모양입니다.\n"
        "4. 뒤 단면에서 가려진 변은 지웁니다.\n\n"
        "**쐐기**는 한쪽이 경사면인 삼각기둥입니다. 경사면의 기울기가 단면 삼각형의 빗변 각도로 정해집니다.\n\n"
        "**점검**: 밀어낸 모서리들이 모두 평행하고 길이가 같은가? 뒤 단면이 앞 단면과 같은 모양인가?"
    ),
    "why": "지붕, 문짝 받침, 연필, 너트, 계단 블록 등 많은 인공물이 각기둥입니다. 단면을 밀어내는 사고는 3D 모델링의 기본 방식이기도 합니다.",
    "review": "삼각형·오각형·육각형 단면을 하나씩 그리고 같은 방향으로 밀어내 각기둥 3개를 만들어 보세요. 밀어낸 모서리가 평행한지 확인합니다.",
    "steps": [
        ("1단계: 앞쪽 단면(삼각형)을 먼저 그립니다.",
         _P([[_d6.project(p) for p in _wdg.verts[3:6]] + [_d6.project(_wdg.verts[3])]], GOOD, 4)),
        ("2단계: 단면의 꼭짓점마다 같은 방향, 같은 길이의 평행선을 긋습니다.",
         _P(_lines(_wdg, _d6), GUIDE, 2) + _P([[_d6.project(_wdg.verts[i]), _d6.project(_wdg.verts[i + 3])] for i in range(3)], ACCENT, 3)),
        ("3단계: 평행선 끝을 이어 뒤 단면을 만들고, 가려진 변을 지웁니다.", _P(_lines(_wdg, _d6), INK, 4)),
    ],
    "mistake": ("흔한 실수: 밀어낸 모서리의 방향·길이가 제각각이라 뒤 단면이 앞 단면과 다른 모양이 된 쐐기",
                [poly([(200, 420), (380, 460), (210, 280), (200, 420)], WRONG, 3), poly([(460, 330), (600, 400), (500, 200), (460, 330)], WRONG, 3),
                 line(200, 420, 460, 330, WRONG, 3), line(380, 460, 600, 400, WRONG, 3), line(210, 280, 500, 200, WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "쐐기(삼각기둥)를 그리세요. 회색 선은 앞쪽 삼각형 단면입니다. 꼭짓점마다 평행하게 밀어낸 뒤 뒤 단면을 잇고, 보이는 모서리만 남깁니다. 표시된 점은 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_wdg, _c6), [[_c6.project(p) for p in _wdg.verts[3:6]] + [_c6.project(_wdg.verts[3])]],
                      key_points=_visible_vertices(_wdg, _c6)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 세워진 육각기둥(연필 모양)을 그리세요. 회색 선은 윗면 육각형 하나뿐입니다. 아래로 밀어낸 모서리 중 보이는 것과 아랫면의 보이는 변만 그립니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_hexp, _c6i), [[_c6i.project(_hexp.verts[6 + i]) for i in range(6)] + [_c6i.project(_hexp.verts[6])]], tol=28.0),
    },
    "demo": ["모서리 {n}"],
}

# F03-07 물체 회전 ------------------------------------------------------------------------
_c7a = Camera(20, 22, 170, 280, 330)
_c7b = Camera(110, 22, 170, 760, 740)
_blk = s3.box(1.6, 0.8, 0.8)
_c7ia = Camera(30, 20, 180, 280, 330)
_c7ib = Camera(150, 20, 180, 760, 740)
_d7a = Camera(20, 22, 110, 200, 240)
_d7b = Camera(110, 22, 110, 590, 420)

LESSONS["F03-07"] = {
    "summary": "같은 물체를 수직축으로 돌려 보면 보이는 면과 단축이 어떻게 바뀌는지 추적해, 다른 방향에서 본 모습을 그립니다.",
    "skill": "물체를 머릿속에서 회전해 다른 방향에서 본 모습을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 물체 회전 — 머릿속에서 돌린다\n"
        "같은 상자도 돌리면 보이는 면, 각 면의 폭, 모서리 방향이 모두 바뀝니다. 물체를 **수직축을 중심으로 회전**시키는 상상은 "
        "캐릭터·소품을 여러 방향에서 일관되게 그리는 핵심 능력입니다(턴어라운드).\n\n"
        "**추적 방법**\n"
        "1. 원래 모습에서 각 면에 이름을 붙입니다(긴 면 A, 짧은 면 B).\n"
        "2. 위에서 내려다본 평면도를 상상합니다. 회전은 평면도 위에서 상자를 돌리는 것과 같습니다.\n"
        "3. 90° 돌리면 긴 면과 짧은 면이 자리를 바꿉니다. 정면에 가까워진 면은 넓어지고, 옆으로 비켜난 면은 좁아집니다(단축).\n"
        "4. 높이(세로 모서리)는 회전해도 변하지 않습니다. 세로 모서리를 기준으로 잡으세요.\n\n"
        "**점검**: 회전 전후로 세로 높이가 같은가? 긴 면이 어느 쪽으로 갔는지 평면도로 설명할 수 있는가?"
    ),
    "why": "캐릭터 턴어라운드, 소품 설계도, 웹툰에서 같은 물건을 여러 컷에 그릴 때 회전 사고가 필요합니다.",
    "review": "휴대폰이나 책을 돌려 가며 0°, 45°, 90°에서 본 모습을 그리고, 긴 면이 어떻게 좁아지고 넓어지는지 비교해 보세요.",
    "steps": [
        ("1단계: 원래 모습에서 긴 면과 짧은 면을 구분합니다.", _P(_lines(_blk, _d7a), INK, 3)),
        ("2단계: 위에서 본 평면도에서 상자를 90° 돌린다고 상상합니다.",
         _P(_lines(_blk, _d7a), GUIDE, 2) + [poly([(470, 180), (630, 180), (630, 260), (470, 260), (470, 180)], GUIDE, 2),
                                             poly([(510, 140), (590, 140), (590, 300), (510, 300), (510, 140)], GOOD, 3), arrow(640, 200, 600, 140, ACCENT)]),
        ("3단계: 돌린 뒤의 모습을 그립니다. 세로 높이는 그대로이고 긴 면과 짧은 면이 자리를 바꿉니다.",
         _P(_lines(_blk, _d7a), GUIDE, 2) + _P(_lines(_blk, _d7b), GOOD, 4)),
    ],
    "mistake": ("흔한 실수: 회전한 뒤 세로 높이가 달라지고, 긴 면이 여전히 같은 쪽에 남아 있는 예",
                _P(_lines(_blk, _d7a), GUIDE, 2) + _P(_lines(s3.box(1.6, 1.2, 0.8), Camera(40, 22, 110, 590, 420)), WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "왼쪽 위 회색 상자(가로 2 : 세로 1 : 깊이 1)를 수직축으로 90° 돌린 모습을 오른쪽 아래에 같은 크기로 그리세요. 표시된 점은 돌린 상자의 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_blk, _c7b), _lines(_blk, _c7a), key_points=_visible_vertices(_blk, _c7b)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 위 회색 쐐기를 수직축으로 120° 돌린 모습을 오른쪽 아래에 같은 크기로 그리세요. 경사면이 어느 쪽을 향하게 되는지 평면도로 먼저 생각합니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_wdg, _c7ib), _lines(_wdg, _c7ia), tol=28.0),
    },
    "demo": ["돌린 상자 모서리 {n}"],
}

# F03-08 입체 결합 ------------------------------------------------------------------------
_c8 = Camera(32, 20, 230, 540, 600)
_house_s = _house()
_walls = s3.box(1.2, 0.8, 1.6)
_c8i = Camera(28, 18, 260, 540, 640)
_obl = _obelisk()
_d8 = Camera(32, 20, 160, 400, 360)

LESSONS["F03-08"] = {
    "summary": "두 입체를 면과 면이 맞닿게 결합할 때 접합선이 어디에 생기는지 찾아, 하나의 덩어리처럼 그립니다.",
    "skill": "입체를 면끼리 결합해 접합선과 새 모서리를 정확히 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 입체 결합 — 맞닿는 면에서 이어진다\n"
        "복잡한 물체는 단순 입체를 붙여 만든 것으로 볼 수 있습니다. 집은 상자 위에 삼각기둥(지붕)을, 탑은 상자 위에 사각뿔을 얹은 모양입니다.\n\n"
        "**결합 규칙**\n"
        "1. 아래 입체를 먼저 정확히 세웁니다.\n"
        "2. 위에 얹을 입체의 **맞닿는 면**이 아래 입체의 어느 면과 일치하는지 정합니다(지붕 바닥 = 상자 윗면).\n"
        "3. 맞닿는 면의 꼭짓점에서 새 입체를 세웁니다. 지붕의 용마루(꼭대기 선)는 상자의 긴 모서리와 평행합니다.\n"
        "4. 두 입체가 같은 평면을 공유하는 곳(박공벽과 앞 벽)은 선이 이어지고, 각도가 꺾이는 곳(처마)은 접합선이 생깁니다.\n\n"
        "**점검**: 얹은 입체의 모서리가 아래 입체의 모서리와 평행해야 할 곳에서 평행한가? 용마루가 정확히 가운데에 있는가?"
    ),
    "why": "건물, 가구, 로봇, 무기 등 대부분의 사물은 입체 결합입니다. 결합 지점을 정확히 그리면 복잡한 사물도 단단해 보입니다.",
    "review": "상자 위에 다른 입체(원기둥, 삼각기둥, 사각뿔)를 하나씩 얹어 3개의 결합 형태를 그려 보세요. 접합선이 생기는 곳을 다른 색으로 표시합니다.",
    "steps": [
        ("1단계: 아래 입체(상자)를 먼저 세웁니다.", _P(_lines(_walls, _d8), INK, 3)),
        ("2단계: 맞닿는 면(상자 윗면)의 가운데에 용마루 선을 상자의 긴 모서리와 평행하게 정합니다.",
         _P(_lines(_walls, _d8), GUIDE, 2) + _P([[_d8.project((0, 1.0, -0.8)), _d8.project((0, 1.0, 0.8))]], GOOD, 4)),
        ("3단계: 용마루와 처마를 이어 지붕을 얹고, 하나의 덩어리로 정리합니다.", _P(_lines(_house_s, _d8), INK, 4)),
    ],
    "mistake": ("흔한 실수: 용마루를 상자 모서리와 평행하지 않게 얹어 지붕이 비틀린 집",
                _P(_lines(_walls, _d8), GUIDE, 2) + [line(*_d8.project((0.2, 1.0, -0.8)), *_d8.project((-0.3, 1.1, 0.8)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상자(벽) 위에 삼각 지붕을 얹어 집 모양 입체를 완성하세요. 보이는 모서리를 모두 그립니다(벽 포함). 표시된 점은 보이는 꼭짓점이며 용마루 양 끝을 포함합니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_house_s, _c8), _lines(_walls.moved(0, 0, 0), _c8) if False else _lines(s3.box(1.2, 0.8, 1.6), _c8),
                      key_points=_visible_vertices(_house_s, _c8)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 세로로 긴 사각기둥 위에 사각뿔을 얹은 탑(오벨리스크)을 그리세요. 뿔의 꼭짓점은 윗면 중심 바로 위에 있습니다. 회색 선은 바닥 사각형입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_obl, _c8i), [[_c8i.project(_obl.verts[i]) for i in (0, 1, 2, 3, 0)]], tol=28.0),
    },
    "demo": ["모서리 {n}"],
}

# F03-09 공간 속 겹침 ---------------------------------------------------------------------
_c9 = Camera(30, 20, 170, 540, 600)
_scene9 = [s3.box(1, 1, 1).moved(-0.9, 0, -0.6), s3.box(1, 1, 1).moved(0.2, 0, 0.3), s3.box(1, 1, 1).moved(1.1, 0, -1.2)]
_c9i = Camera(25, 22, 180, 540, 600)
_scene9i = [s3.box(1.2, 0.8, 0.9).moved(-0.6, -0.1, -0.5), s3.cylinder(0.38, 1.1).moved(0.55, 0.05, 0.45), s3.sphere(0.4).moved(-0.2, -0.1, 0.9)]
_d9 = Camera(30, 20, 115, 400, 380)


def _wire(solids, cam):
    out = []
    for s in solids:
        out += s3.drawn_edges(s, cam) + s3.drawn_edges(s, cam, hidden=True)
    return out


LESSONS["F03-09"] = {
    "summary": "여러 입체가 앞뒤로 놓였을 때, 가까운 입체가 먼 입체를 가리는 부분을 찾아 보이는 선만으로 공간의 깊이를 만듭니다.",
    "skill": "공간 속 여러 입체의 앞뒤를 판단해 가려진 선을 정확히 정리하는 능력",
    "minutes": 20,
    "theory": (
        "### 공간 속 겹침 — 무엇이 앞에 있는가\n"
        "F02-08에서는 평면 도형의 겹침을 다뤘습니다. 입체에서는 **바닥에서의 위치**로 앞뒤가 정해집니다. 바닥에 놓인 물체는 "
        "화면에서 **아래쪽에 닿을수록 가깝습니다**(눈높이가 물체보다 위에 있을 때).\n\n"
        "**순서**\n"
        "1. 각 입체가 바닥에 닿는 자리(발자국)를 먼저 그려 앞뒤를 정합니다.\n"
        "2. 가장 앞의 입체를 완전한 윤곽으로 그립니다.\n"
        "3. 뒤의 입체는 앞 입체의 **외곽 실루엣** 안으로 들어가는 선을 그리지 않습니다. 모서리가 실루엣에 닿는 곳에서 멈춥니다.\n"
        "4. 서로 닿아 있는 물체와 떨어져 있는 물체를 구분합니다. 떨어져 있다면 발자국 사이에 틈이 보여야 합니다.\n\n"
        "**점검**: 앞 물체의 실루엣에서 뒤 물체의 선이 정확히 멈추는가(T자)? 앞뒤 판단이 발자국 위치와 일치하는가?"
    ),
    "why": "정물, 실내 배경, 군중, 무기와 소품 배치 등 장면에는 언제나 여러 물체가 겹칩니다. 앞뒤가 정확하면 공간이 깊어 보입니다.",
    "review": "책상 위 물건 3개를 서로 일부 가리게 놓고, 발자국부터 그려 앞뒤를 정한 뒤 보이는 선만으로 그려 보세요.",
    "steps": [
        ("1단계: 각 입체가 바닥에 닿는 발자국으로 앞뒤를 정합니다.",
         _P([[_d9.project((c[0] + x * 0.5, -0.5, c[2] + z * 0.5)) for x, z in ((-1, -1), (1, -1), (1, 1), (-1, 1), (-1, -1))]
             for c in ((-0.9, 0, -0.6), (0.2, 0, 0.3), (1.1, 0, -1.2))], GOOD, 3)),
        ("2단계: 가장 앞의 상자를 완전한 윤곽으로 그립니다.", _P(_lines(_scene9[1], _d9), INK, 4) + _P(_wire([_scene9[0], _scene9[2]], _d9), GUIDE, 1, True)),
        ("3단계: 뒤의 상자들은 앞 상자의 실루엣에서 선을 멈춰 보이는 부분만 그립니다.", _P(s3.scene_lines(_scene9, _d9), INK, 3)),
    ],
    "mistake": ("흔한 실수: 뒤 상자의 선을 앞 상자 위로 그어 투명한 철사처럼 보이고 앞뒤가 모호한 예", _P(_wire(_scene9, _d9), WRONG, 2)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색으로 투명하게 겹쳐 그려진 정육면체 세 개를, 실제로 보이는 선만 남겨 그리세요. 바닥에서 가장 앞(화면 아래쪽)에 놓인 상자가 다른 상자를 가립니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_scene9, _c9), _wire(_scene9, _c9), tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 철사처럼 겹친 상자·원기둥·구를 보이는 선만으로 그리세요. 구가 가장 앞, 상자가 가장 뒤입니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_scene9i, _c9i), _wire(_scene9i, _c9i), tol=26.0),
    },
    "demo": ["보이는 선 {n}"],
}

# F03-10 투명 상자 ------------------------------------------------------------------------
_c10 = Camera(35, 25, 240, 540, 560)
_c10i = Camera(55, 18, 220, 540, 560)
_b10i = s3.box(1.6, 1.0, 0.8)
_d10 = Camera(35, 25, 170, 400, 330)

LESSONS["F03-10"] = {
    "summary": "보이지 않는 뒤쪽 모서리까지 상자를 유리처럼 투명하게 그려, 숨은 구조까지 맞는지 검산합니다.",
    "skill": "숨은 모서리까지 포함한 투명 상자를 그려 입체 구조를 검산하는 능력",
    "minutes": 15,
    "theory": (
        "### 투명 상자 — 뒤쪽까지 그려 검산한다\n"
        "상자를 유리로 만들었다고 상상하고 **뒤쪽 숨은 모서리 3개**까지 그리면, 상자가 정말 맞게 섰는지 바로 드러납니다. "
        "앞에서 보기에 괜찮은 상자도 뒤쪽 모서리를 그려 보면 평행이 어긋나 있는 경우가 많습니다.\n\n"
        "**순서**\n"
        "1. 보이는 9개 모서리로 상자를 그립니다.\n"
        "2. 가장 먼 꼭짓점(숨은 꼭짓점)을 찾습니다. 보이는 세 꼭짓점에서 각각 평행선을 그어 만나는 점입니다.\n"
        "3. 숨은 꼭짓점에서 뻗는 숨은 모서리 3개를 연하게(또는 점선으로) 긋습니다.\n"
        "4. 세 숨은 모서리가 **한 점에서 정확히 만나는지** 확인합니다. 만나지 않는다면 어딘가의 평행이 틀린 것입니다.\n\n"
        "**쓰임**: 상자 안에 원기둥·의자·자동차를 넣을 때, 투명 상자의 뒤쪽 모서리가 물체의 뒤쪽 위치를 정해 줍니다."
    ),
    "why": "투명 상자는 입체 드로잉의 검산 도구입니다. 상자 안에 다른 물체를 넣어 구성하는 모든 작업(가구, 차량, 건물)의 기초입니다.",
    "review": "상자를 하나 그리고 숨은 모서리 3개를 그어, 세 선이 한 점에서 만나는지 확인해 보세요. 어긋나면 어느 평행이 틀렸는지 찾아 고칩니다.",
    "steps": [
        ("1단계: 보이는 9개 모서리로 상자를 그립니다.", _P(_lines(_cube, _d10), INK, 3)),
        ("2단계: 보이는 세 꼭짓점에서 평행선을 그어 숨은 꼭짓점을 찾습니다.",
         _P(_lines(_cube, _d10), GUIDE, 2) + [dot(*_d10.project(_cube.verts[min(range(8), key=lambda i: _d10.depth(_cube.verts[i]))]), ACCENT, 8)]),
        ("3단계: 숨은 모서리 3개를 연하게 그어, 한 점에서 만나는지 검산합니다.",
         _P(_lines(_cube, _d10), INK, 3) + _P(_lines(_cube, _d10, hidden=True), GOOD, 3, True)),
    ],
    "mistake": ("흔한 실수: 숨은 모서리 세 개가 한 점에서 만나지 않아 상자 뒤쪽이 뒤틀린 것이 드러난 예",
                _P(_lines(_cube, _d10), GUIDE, 2)
                + [line(*_d10.project((-0.5, -0.5, -0.5)), *_d10.project((0.5, -0.5, -0.5)), WRONG, 3),
                   line(*_d10.project((-0.5, -0.5, -0.5)), *_d10.project((-0.5, 0.5, -0.5)), WRONG, 3),
                   line(*[c + 25 for c in _d10.project((-0.5, -0.5, -0.5))], *_d10.project((-0.5, -0.5, 0.5)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 정육면체(보이는 모서리 9개)에 숨은 모서리 3개를 더하세요. 표시된 점이 숨은 꼭짓점입니다. 세 선이 그 점에서 정확히 만나야 합니다. 자동 평가: 숨은 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_cube, _c10, hidden=True), _lines(_cube, _c10),
                      key_points=[_c10.project(_cube.verts[min(range(8), key=lambda i: _c10.depth(_cube.verts[i]))])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 정면에 가깝게 놓인 직육면체(가로 2 : 세로 1.25 : 깊이 1)를 투명 상자로 그리세요. 보이는 모서리 9개와 숨은 모서리 3개, 모두 12개입니다. 자동 평가: 12개 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_b10i, _c10i) + _lines(_b10i, _c10i, hidden=True), [], tol=28.0),
    },
    "demo": ["숨은 모서리 {n}"],
}

# F03-11 절단과 구멍 ----------------------------------------------------------------------
_c11 = Camera(35, 22, 260, 540, 560)
_chb = _chamfer_box()
_c11i = Camera(28, 18, 260, 540, 560)
_hb = s3.box(1.4, 1.0, 0.8)
_hole_front = s3.circle3d((0, 0, 0.4), 0.28, "z")[0]
_hole_back = s3.circle3d((0, 0, -0.4), 0.28, "z")[0]


def _hole_lines(cam):
    front = s3.full_curve(_hole_front, cam)
    inside = s3._in_poly(front[:-1])
    back = [cam.project(p) for p in _hole_back]
    from curriculum_geometry import visible_runs
    back_vis = [r for r in visible_runs(back, [lambda x, y: not inside(x, y)], closed=False)]
    return [front] + back_vis


_d11 = Camera(35, 22, 180, 400, 330)

LESSONS["F03-11"] = {
    "summary": "상자의 모서리를 잘라내거나 구멍을 뚫을 때, 새로 생기는 면과 안쪽으로 보이는 선을 입체 규칙대로 그립니다.",
    "skill": "절단면과 관통 구멍의 새 모서리를 입체 규칙에 맞게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 절단과 구멍 — 빼기로 만드는 형태\n"
        "입체는 붙이기(F03-08)뿐 아니라 **빼기**로도 만듭니다. 모서리를 비스듬히 잘라내면(모따기) 새 경사면이 생기고, 구멍을 뚫으면 안쪽 벽이 보입니다.\n\n"
        "**모따기(절단)**\n"
        "1. 원래 상자를 가볍게 그립니다.\n"
        "2. 잘라낼 모서리의 양쪽 면 위에 절단선을 긋습니다. 절단선은 그 모서리와 평행합니다.\n"
        "3. 두 절단선을 이어 새 경사면을 만들고, 잘려 나간 모서리를 지웁니다.\n\n"
        "**관통 구멍**\n"
        "1. 앞면에 구멍의 원(앞면에서 타원)을 그립니다. 타원의 단축은 구멍 축(앞면에 수직) 방향입니다.\n"
        "2. 같은 타원을 구멍 축 방향으로 밀어 뒷면 쪽 타원을 정합니다.\n"
        "3. 뒷면 타원은 **앞 구멍 안으로 보이는 부분만** 그립니다. 그 사이로 안쪽 벽이 보입니다.\n\n"
        "**점검**: 절단선이 원래 모서리와 평행한가? 뒤쪽 구멍 선이 앞 구멍 밖으로 삐져나오지 않았는가?"
    ),
    "why": "기계 부품, 건축 디테일, 가구, 무기·소품 디자인에는 모따기와 구멍이 흔합니다. 빼기로 형태를 생각하면 디자인 폭이 넓어집니다.",
    "review": "상자 하나에 모서리 하나를 모따기하고, 다른 상자에 관통 구멍을 뚫어 보세요. 뒤쪽 구멍 선이 앞 구멍 안에서만 보이는지 확인합니다.",
    "steps": [
        ("1단계: 원래 상자를 가볍게 그리고, 잘라낼 모서리 양쪽 면에 평행한 절단선을 정합니다.",
         _P(_lines(s3.box(1.2, 1.0, 1.0), _d11), GUIDE, 2) + _P([[_d11.project((0.25, 0.5, -0.5)), _d11.project((0.25, 0.5, 0.5))],
                                                                [_d11.project((0.6, 0.15, -0.5)), _d11.project((0.6, 0.15, 0.5))]], GOOD, 3)),
        ("2단계: 두 절단선을 이어 새 경사면을 만들고 잘려 나간 모서리를 지웁니다.", _P(_lines(_chb, _d11), INK, 4)),
        ("3단계: 관통 구멍은 앞 타원과, 앞 구멍 안으로 보이는 뒤쪽 타원 일부로 표현합니다.",
         _P(_lines(_hb, _d11), INK, 3) + _P(_hole_lines(_d11), GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 뒤쪽 구멍 타원을 앞 구멍 밖까지 그려 구멍이 아니라 겹친 고리처럼 보이는 예",
                _P(_lines(_hb, _d11), GUIDE, 2) + _P([s3.full_curve(_hole_front, _d11), s3.full_curve(_hole_back, _d11)], WRONG, 3)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상자의 오른쪽 위 모서리를 비스듬히 잘라낸(모따기) 입체를 그리세요. 잘린 뒤의 보이는 모서리를 모두 그립니다. 표시된 점은 보이는 꼭짓점입니다. 자동 평가: 모서리 편차와 길이 충족률.",
        "spec": _spec(_lines(_chb, _c11), _lines(s3.box(1.2, 1.0, 1.0), _c11), key_points=_visible_vertices(_chb, _c11)),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 상자의 앞면 가운데에서 뒷면까지 원형 구멍을 뚫은 모습을 그리세요: 앞면 구멍 타원 + 앞 구멍 안으로 보이는 뒤쪽 구멍 선. 자동 평가: 구멍 선 편차와 길이 충족률.",
        "spec": _spec(_hole_lines(_c11i), _lines(_hb, _c11i), tol=24.0),
    },
    "demo": ["모서리 {n}"],
}

# F03-12 유기적 입체 ----------------------------------------------------------------------
_c12 = Camera(20, 30, 300, 540, 560)
_bean_s, _bean_rings, _bean_nrm = _bean()
_ring_ids = [4, 8, 12, 16]
_c12i = Camera(25, 22, 300, 540, 540)
_worm_s, _worm_rings, _worm_nrm = _worm()
_worm_ids = [3, 7, 11, 15, 19]
_d12 = Camera(20, 30, 210, 400, 330)

LESSONS["F03-12"] = {
    "summary": "콩·애벌레처럼 휘고 굵기가 변하는 유기적 덩어리를, 몸을 감싸는 단면선(크로스 컨투어)으로 입체감 있게 표현합니다.",
    "skill": "휘어진 유기적 덩어리에 형태를 따라 감기는 단면선을 그려 입체를 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 유기적 입체 — 몸을 감싸는 선\n"
        "생물과 자연물은 상자처럼 반듯하지 않고, 휘어지고 굵기가 변합니다. 이런 형태는 **중심선(척추)**을 따라 굵기가 변하는 관으로 보면 이해하기 쉽습니다.\n\n"
        "**크로스 컨투어(단면선)**\n"
        "1. 덩어리의 중심선을 먼저 그립니다. 휘어진 방향이 형태의 동세입니다.\n"
        "2. 중심선 위 여러 지점에서, 중심선에 **수직으로** 몸을 한 바퀴 감는 단면을 상상합니다.\n"
        "3. 단면 중 **보이는 앞쪽 절반만** 그립니다. 외곽선 끝에서 끝까지 이어지는 곡선이 됩니다.\n"
        "4. 단면선의 휘는 방향과 정도는 그 지점에서 몸이 어느 쪽으로 향하는지를 보여 줍니다. 굵은 곳은 크게, 가는 곳은 작게 휩니다.\n\n"
        "**점검**: 단면선이 외곽선에 정확히 닿는가? 중심선에 수직인가(외곽선에 비스듬히 닿지 않는가)? 휘는 방향이 이웃 단면과 자연스럽게 이어지는가?"
    ),
    "why": "인체의 팔다리·몸통, 동물의 몸, 촉수, 나무줄기, 옷 주름처럼 유기적인 형태의 입체감은 단면선으로 이해하고 표현합니다.",
    "review": "바나나나 소시지 같은 휘어진 물체를 그리고, 단면선 5개를 넣어 굵기 변화와 휘는 방향을 표현해 보세요.",
    "steps": [
        ("1단계: 휘어진 중심선과 굵기 변화로 외곽을 잡습니다.", _P(_lines(_bean_s, _d12), INK, 3)),
        ("2단계: 중심선에 수직으로 몸을 감는 단면을 상상합니다(앞뒤 전체).",
         _P(_lines(_bean_s, _d12), GUIDE, 2) + _P([s3.full_curve(_bean_rings[k], _d12) for k in _ring_ids], GUIDE, 1, True)),
        ("3단계: 단면의 보이는 앞쪽 절반만 그려 덩어리의 방향을 보여 줍니다.",
         _P(_lines(_bean_s, _d12), INK, 3) + _P([r for k in _ring_ids for r in s3.contour(_bean_rings[k], _bean_nrm[k], _d12)], GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 단면선을 모두 같은 방향·같은 곡률로 그려 덩어리가 휘어 보이지 않고 납작한 띠처럼 보이는 예",
                _P(_lines(_bean_s, _d12), GUIDE, 2) + [poly([(x - 40, 300), (x, 330), (x + 40, 300)], WRONG, 3) for x in (240, 330, 420, 510)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 콩 모양 덩어리 위에 단면선 4개를 그리세요. 각 단면선은 중심선에 수직으로 몸을 감는 곡선의 보이는 앞쪽 절반이며, 외곽선 끝에서 끝까지 닿습니다. 표시된 점은 단면선의 양 끝입니다. 자동 평가: 단면선 편차와 길이 충족률.",
        "spec": _spec([r for k in _ring_ids for r in s3.contour(_bean_rings[k], _bean_nrm[k], _c12)], _lines(_bean_s, _c12), tol=24.0,
                      key_points=[p for k in _ring_ids for r in s3.contour(_bean_rings[k], _bean_nrm[k], _c12) for p in (r[0], r[-1])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, S자로 휘며 앞뒤로도 기울어진 회색 애벌레 모양 덩어리에 단면선 5개를 그리세요. 몸이 우리 쪽으로 향하는 곳과 멀어지는 곳에서 단면선이 휘는 방향이 달라집니다. 자동 평가: 단면선 편차와 길이 충족률.",
        "spec": _spec([r for k in _worm_ids for r in s3.contour(_worm_rings[k], _worm_nrm[k], _c12i)], _lines(_worm_s, _c12i), tol=26.0),
    },
    "demo": ["단면선 {n}"],
}

# F03-13 단면과 등고선 --------------------------------------------------------------------
_c13 = Camera(25, 28, 420, 540, 620)
_dome = s3.revolve(_DOME_PROFILE, 64, close_top=False, close_bottom=True)
_dome_levels = [-0.35 + 0.7 * t for t in (0.0, 0.25, 0.5, 0.75)]
_dome_rings = []
for _y in _dome_levels:
    _r = math.sqrt(max(0.49 - (_y + 0.35) ** 2, 0.0))
    _pts, _ = s3.circle3d((0, _y, 0), _r, "y", 96)
    _dome_rings.append((_pts, [(p[0], p[1] + 0.35, p[2]) for p in _pts]))  # sphere normal = p - centre
_c13i = Camera(20, 18, 520, 540, 560)
_vase = s3.revolve(_VASE_PROFILE, 64)
_vase_levels = [(-0.55, 0.42), (-0.3, 0.5), (-0.05, 0.48), (0.2, 0.36), (0.4, 0.22)]
_vase_rings = [_revolve_ring(r, y, slope=_profile_slope(_VASE_PROFILE, [q[1] for q in _VASE_PROFILE].index(y)))
               for y, r in _vase_levels]
_d13 = Camera(25, 28, 300, 400, 400)

LESSONS["F03-13"] = {
    "summary": "같은 간격의 수평 단면(등고선)을 겹쳐 그리면 돔·꽃병 같은 회전체의 부피와 곡률이 드러납니다.",
    "skill": "일정 간격의 수평 단면을 겹쳐 회전체의 부피와 곡률을 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 단면과 등고선 — 층으로 쌓아 본다\n"
        "지도에서 산의 높이를 등고선으로 나타내듯, 입체도 **같은 간격의 수평 단면**을 겹치면 형태가 드러납니다. "
        "등고선 간격이 촘촘한 곳은 가파르고, 넓은 곳은 완만합니다.\n\n"
        "**회전체(돔, 꽃병, 병)**\n"
        "1. 중심축과 외곽(실루엣)을 먼저 그립니다.\n"
        "2. 일정한 높이 간격으로 축에 수직인 단면 타원을 그립니다. 타원의 폭은 그 높이에서의 외곽 폭과 같아야 합니다.\n"
        "3. 위에서 내려다보면 단면 타원의 **앞쪽 절반**이 보입니다. 꼭대기에 가까운 작은 단면은 전체가 보일 수도 있습니다.\n"
        "4. 단면 타원의 납작한 정도는 모든 높이에서 같습니다(평행 투영). 높이에 따라 폭만 달라집니다.\n\n"
        "**점검**: 각 단면의 양 끝이 외곽선에 정확히 닿는가? 등고선 간격이 같은데 단면 크기 변화로 곡면의 완만함·가파름이 보이는가?"
    ),
    "why": "돔 지붕, 꽃병, 그릇, 머리와 가슴처럼 둥근 부피를 이해하는 데 쓰입니다. 3D 모델링의 단면 사고와 지형 드로잉(S03)으로도 이어집니다.",
    "review": "꽃병이나 컵을 그리고 같은 높이 간격으로 단면 5개를 넣어, 단면 크기 변화가 외곽 곡선과 일치하는지 확인하세요.",
    "steps": [
        ("1단계: 중심축과 외곽(실루엣)을 먼저 잡습니다.", _P(_lines(_dome, _d13), INK, 3) + [line(*_d13.project((0, -0.35, 0)), *_d13.project((0, 0.4, 0)), ACCENT, 2, True)]),
        ("2단계: 같은 높이 간격으로 축에 수직인 단면 타원을 정합니다. 폭은 그 높이의 외곽 폭과 같습니다.",
         _P(_lines(_dome, _d13), GUIDE, 2) + _P([s3.full_curve(p, _d13) for p, _ in _dome_rings], GUIDE, 1, True)),
        ("3단계: 보이는 앞쪽 부분만 등고선으로 남기면 돔의 부피가 드러납니다.",
         _P(_lines(_dome, _d13), INK, 3) + _P([r for p, n in _dome_rings for r in s3.contour(p, n, _d13)], GOOD, 3)),
    ],
    "mistake": ("흔한 실수: 단면 폭이 외곽과 맞지 않아(외곽 밖으로 삐져나감) 등고선이 형태를 설명하지 못하는 예",
                _P(_lines(_dome, _d13), GUIDE, 2) + [poly(s3.full_curve(s3.circle3d((0, y, 0), 0.75, "y")[0], _d13)[:49], WRONG, 3) for y in (-0.15, 0.05)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 돔(반구) 위에 같은 높이 간격의 수평 등고선 4개를 그리세요(바닥 포함). 위에서 내려다본 각도라 각 단면의 보이는 부분만 그립니다. 표시된 점은 각 등고선의 양 끝입니다. 자동 평가: 등고선 편차와 길이 충족률.",
        "spec": _spec([r for p, n in _dome_rings for r in s3.contour(p, n, _c13)], _lines(_dome, _c13), tol=24.0,
                      key_points=[pt for p, n in _dome_rings for r in s3.contour(p, n, _c13) for pt in (r[0], r[-1])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 꽃병에 수평 단면 5개(아래 몸통부터 목까지)를 그리세요. 각 단면의 폭은 그 높이의 외곽 폭과 같습니다. 자동 평가: 단면 편차와 길이 충족률.",
        "spec": _spec([r for p, n in _vase_rings for r in s3.contour(p, n, _c13i)], _lines(_vase, _c13i), tol=24.0),
    },
    "demo": ["등고선 {n}"],
}

# F03-14 사물을 입체로 분해 ---------------------------------------------------------------
_c14 = Camera(28, 20, 240, 540, 620)
_lamp3 = [s3.cylinder(0.45, 0.12).moved(0, -0.9, 0), s3.cylinder(0.06, 1.1).moved(0, -0.3, 0), s3.cone(0.55, 0.7).moved(0, 0.45, 0)]
_c14i = Camera(30, 18, 220, 540, 600)
_robot = [s3.box(0.9, 1.0, 0.6).moved(0, -0.3, 0), s3.box(0.6, 0.45, 0.45).moved(0, 0.5, 0), s3.sphere(0.12).moved(0, 0.85, 0),
          s3.cylinder(0.12, 0.8).moved(-0.6, -0.25, 0), s3.cylinder(0.12, 0.8).moved(0.6, -0.25, 0)]
_d14 = Camera(28, 20, 160, 400, 380)

LESSONS["F03-14"] = {
    "summary": "주변 사물을 상자·원기둥·원뿔·구의 조합으로 분해해, 각 부분의 축과 크기 관계를 입체로 잡습니다.",
    "skill": "사물을 기본 입체의 조합으로 분해해 축과 크기 관계를 입체로 잡는 능력",
    "minutes": 20,
    "theory": (
        "### 사물을 입체로 분해 — 2D 도형에서 3D 입체로\n"
        "F02-11에서는 사물을 평면 도형(원, 사각형)으로 분해했습니다. 이번에는 같은 일을 **입체**로 합니다. 램프는 납작한 원기둥(받침) + 가는 원기둥(기둥) + 원뿔(갓)입니다.\n\n"
        "**순서**\n"
        "1. 사물 전체를 관통하는 **공통 축**을 찾습니다(램프는 세로축 하나).\n"
        "2. 축을 따라 각 부분을 기본 입체로 정하고, 높이와 지름의 비율을 잽니다.\n"
        "3. 모든 원형 단면은 같은 축에 수직이므로 **타원의 납작한 정도가 같아야** 합니다.\n"
        "4. 부분끼리 겹치는 곳에서는 앞 입체가 뒤 입체를 가립니다(F03-09).\n\n"
        "**점검**: 축이 하나인 사물에서 모든 타원의 단축이 그 축 위에 있는가? 부분의 비율(갓 지름 : 받침 지름)이 실물과 비슷한가?"
    ),
    "why": "소품, 가전, 탈것, 캐릭터 장비를 그릴 때 입체 분해로 구조를 먼저 잡으면 어떤 각도에서도 일관되게 그릴 수 있습니다.",
    "review": "주변 사물 하나(스탠드, 텀블러, 의자)를 기본 입체 3~5개로 분해해 그리고, 공통 축과 타원 방향이 일관된지 확인하세요.",
    "steps": [
        ("1단계: 사물을 관통하는 공통 축을 찾습니다.", [line(*_d14.project((0, -0.96, 0)), *_d14.project((0, 0.8, 0)), ACCENT, 3)]),
        ("2단계: 축을 따라 받침(납작한 원기둥), 기둥(가는 원기둥), 갓(원뿔)을 정합니다. 모든 타원의 납작한 정도가 같습니다.",
         [line(*_d14.project((0, -0.96, 0)), *_d14.project((0, 0.8, 0)), ACCENT, 2, True)]
         + _P([s3.full_curve(s3.circle3d((0, y, 0), r, "y")[0], _d14) for y, r in ((-0.84, 0.45), (0.1, 0.55))], GOOD, 3)),
        ("3단계: 각 입체를 완성하고 앞 입체가 뒤 입체를 가리는 부분을 정리합니다.", _P(s3.scene_lines(_lamp3, _d14), INK, 3)),
    ],
    "mistake": ("흔한 실수: 부분마다 타원의 납작한 정도가 달라 하나의 축에 꿰어진 물체로 보이지 않는 램프",
                [poly(s3.full_curve(s3.circle3d((0, -0.84, 0), 0.45, "y")[0], Camera(28, 50, 160, 400, 380)), WRONG, 3),
                 poly(s3.full_curve(s3.circle3d((0, 0.1, 0), 0.55, "y")[0], Camera(28, 8, 160, 400, 380)), WRONG, 3),
                 line(*_d14.project((0, -0.8, 0)), *_d14.project((0, 0.1, 0)), WRONG, 3)]),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 축을 따라 램프를 기본 입체로 그리세요: 납작한 원기둥 받침 → 가는 원기둥 기둥 → 원뿔 갓. 앞의 입체가 가리는 선은 그리지 않습니다. 표시된 점은 받침과 갓 타원의 좌우 끝입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_lamp3, _c14), [_axis_line(_c14, (0, -0.96, 0), (0, 0.8, 0))], tol=26.0,
                      key_points=[_c14.project(p) for p in ((-0.45, -0.84, 0), (0.45, -0.84, 0), (-0.55, 0.1, 0), (0.55, 0.1, 0))]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 기본 입체로 만든 장난감 로봇을 그리세요: 몸통 상자, 머리 상자, 안테나 구, 양팔 원기둥. 회색 선은 바닥에 닿는 몸통의 발자국입니다. 자동 평가: 윤곽 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_robot, _c14i), [[_c14i.project(p) for p in ((-0.45, -0.8, -0.3), (0.45, -0.8, -0.3), (0.45, -0.8, 0.3), (-0.45, -0.8, 0.3), (-0.45, -0.8, -0.3))]], tol=26.0),
    },
    "demo": ["윤곽 {n}"],
}

# F03-15 입체 창작 종합 -------------------------------------------------------------------
_c15 = Camera(30, 22, 190, 540, 640)
_still = [s3.box(1.0, 0.7, 0.8).moved(-0.8, -0.15, -0.5), s3.cylinder(0.32, 1.2).moved(0.5, 0.1, -0.7), s3.sphere(0.3).moved(0.1, -0.2, 0.5)]
_ground = [(-1.8, -0.5, -1.6), (1.6, -0.5, -1.6), (1.6, -0.5, 1.2), (-1.8, -0.5, 1.2)]
_d15 = Camera(30, 22, 130, 400, 400)

LESSONS["F03-15"] = {
    "summary": "상자·원기둥·구를 한 바닥 위에 배치해 겹침과 단면까지 정리하고, 마지막에는 기본 입체로 나만의 사물을 설계합니다.",
    "skill": "기본 입체를 배치·결합·겹침 정리해 하나의 입체 구성을 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 입체 창작 종합 — 바닥, 배치, 겹침, 설계\n"
        "이 트랙의 도구를 한 장면에 모읍니다.\n\n"
        "**순서**\n"
        "1. **바닥면**: 모든 물체가 놓일 바닥을 하나 정합니다. 같은 바닥 위의 물체는 같은 평행 방향을 공유합니다.\n"
        "2. **발자국**: 각 물체가 바닥에 닿는 자리(상자는 사각형, 원기둥·구는 타원)를 먼저 그려 배치와 앞뒤를 정합니다.\n"
        "3. **입체 세우기**: 상자(F03-01·02), 원기둥(F03-04), 구(F03-03)를 발자국 위에 세웁니다.\n"
        "4. **겹침 정리**: 앞 물체의 실루엣에서 뒤 물체의 선을 멈춥니다(F03-09).\n"
        "5. **검산**: 상자는 투명 상자로(F03-10), 원형 물체는 단면 타원의 방향으로 점검합니다.\n\n"
        "**창작(독립 실습)**: 기본 입체 3개 이상을 결합(F03-08)·절단(F03-11)해 나만의 사물(램프, 우편함, 작은 건물 등)을 설계합니다. 정답 형태가 없으므로 체크리스트로 스스로 점검합니다."
    ),
    "why": "트랙 전체를 한 장면에 쓰는 첫 입체 구성입니다. 원근법(F04)과 명암(F05)은 이렇게 세운 입체 위에서 진행됩니다.",
    "review": "오늘 구성한 장면을 다른 높이(조금 더 내려다본 시점)에서 다시 그려 보세요. 발자국부터 시작하는 순서를 지켰는지 확인합니다.",
    "steps": [
        ("1단계: 바닥면을 정하고 각 물체의 발자국으로 배치와 앞뒤를 정합니다.",
         _P([[_d15.project(p) for p in _ground + [_ground[0]]]], GUIDE, 2)
         + _P([[_d15.project((c[0] + x, -0.5, c[2] + z)) for x, z in ((-0.5, -0.4), (0.5, -0.4), (0.5, 0.4), (-0.5, 0.4), (-0.5, -0.4))] for c in ((-0.8, 0, -0.5),)], GOOD, 3)
         + _P([s3.full_curve(s3.circle3d((0.5, -0.5, -0.7), 0.32, "y")[0], _d15), s3.full_curve(s3.circle3d((0.1, -0.5, 0.5), 0.22, "y")[0], _d15)], GOOD, 3)),
        ("2단계: 발자국 위에 상자·원기둥·구를 세웁니다.", _P(_wire(_still, _d15), GUIDE, 1, True) + _P([[_d15.project(p) for p in _ground + [_ground[0]]]], GUIDE, 2)),
        ("3단계: 앞 물체가 가리는 선을 정리해 하나의 장면으로 완성합니다.",
         _P(s3.scene_lines(_still, _d15), INK, 3) + _P([[_d15.project(p) for p in _ground + [_ground[0]]]], GUIDE, 2)),
    ],
    "mistake": ("흔한 실수: 물체마다 다른 시점(내려다보는 각도)으로 그려 같은 바닥 위에 놓인 것처럼 보이지 않는 장면",
                _P(_lines(_still[0], Camera(30, 50, 130, 400, 400)), WRONG, 3) + _P(_lines(_still[1], Camera(30, 5, 130, 400, 400)), WRONG, 3)
                + _P([[_d15.project(p) for p in _ground + [_ground[0]]]], GUIDE, 2)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 바닥면 위에 상자(왼쪽 뒤), 원기둥(오른쪽 뒤), 구(가운데 앞)를 배치한 장면을 보이는 선만으로 그리세요. 표시된 점은 각 물체가 바닥에 닿는 자리의 중심입니다. 자동 평가: 보이는 선 편차와 길이 충족률.",
        "spec": _spec(s3.scene_lines(_still, _c15), [[_c15.project(p) for p in _ground + [_ground[0]]]], tol=26.0,
                      key_points=[_c15.project(p) for p in ((-0.8, -0.5, -0.5), (0.5, -0.5, -0.7), (0.1, -0.5, 0.5))]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "창작: 기본 입체 3개 이상을 결합·절단해 나만의 사물(예: 우편함, 탁상 램프, 작은 건물, 로봇)을 설계해 그리세요. 바닥 발자국부터 시작하고, 체크리스트로 스스로 점검합니다(약 30분).",
        "spec": _rubric([
            "기본 입체 3개 이상을 썼고, 각 입체의 종류(상자·원기둥·원뿔·구·각기둥)를 말할 수 있는가",
            "모든 입체가 같은 바닥면과 같은 시점(내려다보는 각도)을 공유하는가",
            "원형 단면 타원의 단축이 각 입체의 축 방향과 일치하는가",
            "결합·절단 부위의 새 모서리가 입체 규칙(평행, 접선)에 맞는가",
            "앞 입체가 가리는 선을 정리했고, 투명 상자 등으로 숨은 구조를 한 번 검산했는가",
        ]),
    },
    "demo": ["보이는 선 {n}"],
}
