"""Authored content for track A03 (실사 인물화).

Every head is the construction model of authored_h03 lit by a directional light. Shading lines are
computed, not drawn by eye: the terminator is where the face surface's normal turns away from the
light (n·L = 0), the half-tone edge where n·L reaches a given value, the nose's cast shadow is the
nose ridge projected along the light onto the face surface, the shadow line of a hair mass is the
great circle of its dome facing away from the light, a figure's cast shadow is its mannequin projected
onto the ground along the light. Measuring lines (plumb lines, facial angle, head units) follow from
the model's landmarks. Skin-tone zones are a colour exercise. Likeness and finish are self-checked
(PRODUCT_SPEC §91). Exercise space 1080x1080, diagram 800x640.
"""

import math

import authored_f06 as K
import authored_h03 as H
import authored_h05 as H5
import figure2d as F
from authored_h03 import R1, check_at, cross_at, dots, dp, rubric, spec
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG

LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(앱이 머리 모형과 광원 방향에서 계산한 명암 경계·측정선 기준). 닮음과 묘사의 완성도는 자동 평가하지 않습니다."


# ---------------------------------------------------------------------------------------------- light on the head model
def light(az_deg, el_deg, front=0.55):
    """Unit vector toward the light in head-local axes (x right, y down, z toward the viewer).
    az: 0 = from the viewer's right, 180 = from the left; el: height above the horizon."""
    a, e = math.radians(az_deg), math.radians(el_deg)
    v = (math.cos(a) * math.cos(e), -math.sin(e), front)
    n = math.sqrt(sum(c * c for c in v))
    return tuple(c / n for c in v)


def normal(x, y):
    """Surface normal of the face surface z = face_z(x, y) (y down)."""
    e = 1e-3
    dzdx = (H.face_z(x + e, y) - H.face_z(x - e, y)) / (2 * e)
    dzdy = (H.face_z(x, y + e) - H.face_z(x, y - e)) / (2 * e)
    n = (-dzdx, -dzdy, 1.0)
    m = math.sqrt(sum(c * c for c in n))
    return tuple(c / m for c in n)


def ndotl(x, y, L):
    n = normal(x, y)
    return n[0] * L[0] + n[1] * L[1] + n[2] * L[2]


def iso_line(h, L, level=0.0, y0=-0.9, y1=1.95, half=1.0, steps=24):
    """Points on the face where n·L == level, scanned across each row (the light side is where n·L is larger)."""
    pts = []
    for i in range(steps + 1):
        y = y0 + (y1 - y0) * i / steps
        prev = None
        xs = [-half + 2 * half * k / 80 for k in range(81)]
        hit = None
        for x in xs:
            v = ndotl(x, y, L) - level
            if prev is not None and (v > 0) != (prev[1] > 0):
                t = prev[1] / (prev[1] - v)
                hit = prev[0] + (x - prev[0]) * t
                break
            prev = (x, v)
        if hit is not None:
            pts.append((hit, y, H.face_z(hit, y)))
    return h.path(pts)


def cast_on_face(p, L, iters=30):
    """Where the ray from p away from the light meets the face surface."""
    lo, hi = 0.0, 3.0
    for _ in range(iters):
        t = (lo + hi) / 2
        q = (p[0] - L[0] * t, p[1] - L[1] * t, p[2] - L[2] * t)
        if q[2] > H.face_z(q[0], q[1]):
            lo = t
        else:
            hi = t
    t = (lo + hi) / 2
    return (p[0] - L[0] * t, p[1] - L[1] * t, H.face_z(p[0] - L[0] * t, p[1] - L[1] * t))


def nose_shadow(h, L):
    """The nose's cast shadow: its ridge (root -> tip -> wing) projected along the light onto the face."""
    tipz = H.face_z(0, 0.85) + 0.4
    ridge = [(0.0, 0.2 + 0.65 * i / 8, H.face_z(0, 0.2) + 0.02 + (tipz - H.face_z(0, 0.2)) * (i / 8) ** 1.4) for i in range(9)]
    side = 1 if L[0] < 0 else -1  # the shadow falls on the side away from the light
    wing = (0.24 * side, 0.98, H.face_z(0.24, 0.98) + 0.05)
    # Only the part that lands on the face (cheek and upper lip) is drawn; a very low light would throw
    # the tip's shadow past the cheek.
    shadow = [q for q in (cast_on_face(p, L) for p in ridge) if abs(q[0]) <= 0.75 and q[1] <= 1.15] + [wing]
    return h.path(shadow)


def nose_core(h, L):
    """The nose's own shading edge: where its bridge turns into the side plane facing away from the light
    (the face surface model has no nose, so this follows the nose wedge of the head model)."""
    side = 1 if L[0] < 0 else -1
    tipz = H.face_z(0, 0.85) + 0.32
    pts = [(side * 0.1, 0.15 + 0.7 * i / 8, H.face_z(0.1, 0.15) + (tipz - H.face_z(0.1, 0.15)) * (i / 8) ** 1.4) for i in range(9)]
    return h.path(pts)


def dome_terminator(c, r, L, cam_front=True):
    """Shadow line of a sphere (e.g. a hair mass) of screen centre c and radius r: the great circle n·L = 0,
    front half only, orthographic view."""
    # basis perpendicular to L
    ax = (-L[1], L[0], 0.0) if abs(L[2]) < 0.9 else (1.0, 0.0, 0.0)
    m = math.sqrt(sum(v * v for v in ax))
    a = tuple(v / m for v in ax)
    b = (L[1] * a[2] - L[2] * a[1], L[2] * a[0] - L[0] * a[2], L[0] * a[1] - L[1] * a[0])
    pts = []
    for k in range(0, 361, 8):
        t = math.radians(k)
        v = tuple(a[i] * math.cos(t) + b[i] * math.sin(t) for i in range(3))
        if v[2] >= -0.02:
            pts.append((c[0] + r * v[0], c[1] + r * v[1], v[2]))
    # keep the longest run of consecutive visible points (in order around the circle)
    pts.sort(key=lambda q: math.atan2(q[1] - c[1], q[0] - c[0]))
    return R1([(x, y) for x, y, _ in pts])


def silhouette_far(h, s):
    """Far-side contour of a turned face, through the bony landmarks that make it bump in and out:
    temple, brow ridge, cheekbone (out), cheek hollow (in), jaw angle (out), chin."""
    marks = [(0.8, -0.75, 0.0), (0.84, -0.05, 0.06), (0.8, 0.2, 0.0), (0.9, 0.5, 0.05), (0.78, 0.95, -0.02),
             (0.84, 1.38, 0.0), (0.62, 1.75, 0.0), (0.3, 2.0, 0.0)]
    pts = [(s * x, y, H.face_z(s * x, y) + dz) for x, y, dz in marks]
    return R1(H.smooth([h.P(p) for p in pts], 4))


def offset(pl, dx=0.0, dy=0.0):
    return R1([(x + dx, y + dy) for x, y in pl])


LESSONS = {}

# ============================================================================================= A03-01 실사 얼굴 관찰
_h01 = H.Head(540, 430, 150)
_plumb01 = R1([_h01.P(_h01.surf(0.2, -0.1)), _h01.P(_h01.surf(0.2, 1.5))])
_tri01 = R1([_h01.P(_h01.surf(-0.41, _h01.eye_y())), _h01.P(_h01.surf(0.41, _h01.eye_y())), _h01.P(_h01.surf(0, H.MOUTH_Y + 0.02)),
             _h01.P(_h01.surf(-0.41, _h01.eye_y()))])
_feat01 = lambda h: [*h.eye(-1)[:2], *h.eye(1)[:2], h.nose()[3], h.mouth_line(), h.sphere(), h.jaw_both()]  # noqa: E731
_i01 = H.Head(540, 440, 140, yaw=-30)
_plumb01i = R1([_i01.P(_i01.surf(-0.2, -0.1)), _i01.P(_i01.surf(-0.2, 1.5))])
_tri01i = R1([_i01.P(_i01.surf(-0.41, _i01.eye_y())), _i01.P(_i01.surf(0.41, _i01.eye_y())), _i01.P(_i01.surf(0, H.MOUTH_Y + 0.02)),
              _i01.P(_i01.surf(-0.41, _i01.eye_y()))])
LESSONS["A03-01"] = {
    "summary": "실사 인물화는 아는 얼굴이 아니라 보이는 얼굴을 그립니다. 수직선(다림줄)과 이목구비를 잇는 삼각형으로 위치와 간격을 재고, 기준 비례(H03)와 이 사람이 다른 곳을 찾습니다.",
    "skill": "다림줄과 측정 삼각형으로 실제 얼굴의 위치와 간격을 재는 능력",
    "minutes": 25,
    "theory": (
        "### 보이는 대로 재기\n"
        "실사 인물화에서 가장 큰 적은 **머릿속의 얼굴**입니다. '눈은 이렇게 생겼다'는 기억 대신 **눈앞의 이 얼굴**을 잽니다.\n\n"
        "**다림줄(수직선)**: 한 점에서 수직으로 선을 내려 아래에 무엇이 걸리는지 봅니다.\n"
        "- 눈 안쪽 끝에서 내린 선이 콧볼 바깥에 닿는가, 안쪽인가?\n"
        "- 눈동자에서 내린 선이 입꼬리에 닿는가?\n"
        "- 연필을 팔을 뻗어 수직으로 들고 대상에 대 보면 됩니다.\n\n"
        "**측정 삼각형**: 두 눈동자와 입 가운데를 이으면 삼각형이 됩니다. 이 삼각형이 정삼각형에 가까운지, 길쭉한지가 그 사람의 인상을 크게 좌우합니다.\n\n"
        "**비교 측정**: 연필로 한 길이(예: 눈 폭)를 재서 다른 길이(눈 사이, 코 길이)가 그 몇 배인지 비교합니다. 절대 길이가 아니라 **비율**을 잽니다.\n\n"
        "**기준과의 차이**: H03-02의 기준 비례에서 이 사람이 어디가 다른지 적습니다(눈 사이가 넓다, 아래 얼굴이 길다). 닮음은 그 **차이**에서 나옵니다.\n\n"
        "**참고 사진**: 출처와 이용 조건이 확인된 사진, 또는 본인·가족 사진(허락받은)을 씁니다."
    ),
    "why": "측정 없이 그린 초상은 '누군가'는 되어도 '그 사람'이 되지 않습니다. 재는 습관이 닮음의 출발점입니다.",
    "review": "가족 사진 한 장에서 다림줄 세 개와 측정 삼각형을 그리고, 기준 비례와 다른 점 세 가지를 적어 보세요.",
    "steps": [
        ("1단계: 눈 안쪽 끝에서 수직선(다림줄)을 내려 콧볼과 입의 위치를 확인합니다.", dp(_feat01(_h01), GUIDE, 2) + dp([_plumb01], GOOD, 4)),
        ("2단계: 두 눈동자와 입 가운데를 이어 측정 삼각형을 그립니다.", dp(_feat01(_h01) + [_plumb01], GUIDE, 2) + dp([_tri01], GOOD, 4)),
        ("3단계: 삼각형의 비율을 기준과 비교해 이 사람만의 차이를 찾습니다.",
         dp(_feat01(_h01), GUIDE, 2) + dp([_plumb01, _tri01], INK, 3) + dots([_tri01[0], _tri01[1], _tri01[2]]) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 측정 없이 기억 속 얼굴로 그려 눈 사이와 입 위치가 대상과 다른 예",
                dp(_feat01(_h01), GUIDE, 2) + dp([R1([(470, 470), (610, 470), (540, 650), (470, 470)])], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 얼굴에서 왼쪽 눈 안쪽 끝(화면 오른쪽 눈의 안쪽)에서 내리는 다림줄과, 두 눈동자와 입 가운데를 잇는 측정 삼각형을 그으세요. " + LINE_NOTE,
        "spec": spec([_plumb01, _tri01], _feat01(_h01), tol=20.0, key_points=[_tri01[0], _tri01[1], _tri01[2]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돈 얼굴에 가까운 쪽 눈 안쪽 끝의 다림줄과 측정 삼각형을 그리세요. 돌아간 얼굴이라 삼각형이 비스듬히 좁아집니다. " + LINE_NOTE,
        "spec": spec([_plumb01i, _tri01i], _feat01(_i01), tol=22.0),
    },
    "demo": ["다림줄", "측정 삼각형"],
}

# ============================================================================================= A03-02 큰 명암 덩어리
_L02 = light(160, 35)
_h02 = H.Head(540, 440, 150)
_term02 = iso_line(_h02, _L02, 0.0)
_ns02 = nose_shadow(_h02, _L02)
_L02i = light(15, 40)
_i02 = H.Head(540, 450, 145, yaw=15)
LESSONS["A03-02"] = {
    "summary": "실사 명암은 작은 부분이 아니라 빛을 받는 덩어리와 그림자 덩어리 두 개로 시작합니다. 광원 방향으로 얼굴을 가르는 명암 경계(터미네이터)와 코가 드리우는 그림자를 먼저 잡습니다.",
    "skill": "광원 방향에 따라 얼굴을 빛과 그림자 두 덩어리로 나누는 능력",
    "minutes": 25,
    "theory": (
        "### 빛과 그림자, 두 덩어리\n"
        "초보자는 눈 밑, 코 옆, 입가에 작은 그림자를 여기저기 넣습니다. 그러면 얼굴이 얼룩덜룩해집니다. 먼저 **두 덩어리**로 나눕니다(F05).\n\n"
        "**명암 경계(터미네이터)**: 면이 빛을 향하다가 등지기 시작하는 선입니다. 얼굴에서는 광원 반대쪽 볼과 이마 옆을 세로로 지나갑니다. 선의 모양은 얼굴의 **입체(굴곡)**를 그대로 따릅니다. 광대에서 튀어나오고 볼에서 들어갑니다.\n\n"
        "**캐스트 섀도(드리운 그림자)**: 튀어나온 형태가 빛을 가려 다른 면에 떨어뜨리는 그림자. 얼굴에서는 **코 그림자**가 가장 큽니다. 광원 반대쪽 아래로 떨어지며, 광원이 높을수록 길어집니다.\n\n"
        "**눈을 가늘게 뜨기**: 대상을 실눈으로 보면 작은 명암이 사라지고 큰 덩어리만 보입니다.\n\n"
        "**두 값으로**: 처음에는 빛 = 종이 흰색, 그림자 = 한 가지 중간 회색으로만 칠합니다. 이것만으로 얼굴이 입체로 서면 성공입니다. 세부 명암은 그다음입니다."
    ),
    "why": "큰 덩어리가 맞으면 세부가 서툴러도 얼굴이 입체로 보이고, 큰 덩어리가 틀리면 세부를 아무리 다듬어도 평평합니다.",
    "review": "옆에서 빛을 받은 인물 사진을 흑백으로 바꾸고 실눈으로 본 뒤, 빛과 그림자 두 값으로만 칠해 보세요.",
    "steps": [
        ("1단계: 광원 방향(왼쪽 위)을 정하고 얼굴 형태를 잡습니다.", dp([_h02.sphere(), _h02.jaw_both(), *_h02.eye(-1)[:2], *_h02.eye(1)[:2], _h02.nose()[3]], GUIDE, 2)
         + [{"shape": "ARROW", "x1": H.D((140, 120))[0], "y1": H.D((140, 120))[1], "x2": H.D((300, 230))[0], "y2": H.D((300, 230))[1], "color": ACCENT}]),
        ("2단계: 광원 반대쪽 볼을 지나는 명암 경계를 얼굴의 굴곡을 따라 긋습니다.", dp([_h02.sphere(), _h02.jaw_both()], GUIDE, 2) + dp([_term02], GOOD, 4)),
        ("3단계: 코가 광원 반대쪽 아래로 드리우는 그림자를 더합니다.", dp([_h02.sphere(), _h02.jaw_both(), _term02], INK, 2) + dp([_ns02], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 광원과 상관없이 눈 밑·코 양옆·입가에 작은 그림자를 흩뿌려 얼굴이 얼룩진 예",
                dp([_h02.sphere(), _h02.jaw_both()], GUIDE, 2)
                + dp([offset(_h02.eye(-1)[1], 0, 14), offset(_h02.eye(1)[1], 0, 14), R1([(500, 560), (505, 610)]), R1([(580, 560), (575, 610)]), R1([(470, 640), (480, 660)]), R1([(610, 640), (600, 660)])], WRONG, 3)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "빛이 왼쪽 위 앞에서 옵니다. 오른쪽 볼을 지나는 명암 경계와 코가 드리우는 그림자 선을 그으세요. " + LINE_NOTE,
        "spec": spec([_term02, _ns02], [_h02.sphere(), _h02.jaw_both(), *_h02.eye(-1)[:2], *_h02.eye(1)[:2], _h02.nose()[3]], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 위에서 오는 얼굴(조금 오른쪽으로 돎)의 명암 경계와 코 그림자를 그리세요. " + LINE_NOTE,
        "spec": spec([iso_line(_i02, _L02i, 0.0), nose_shadow(_i02, _L02i)], [_i02.sphere(), _i02.jaw_both(), *_i02.eye(-1)[:2], *_i02.eye(1)[:2]], tol=28.0),
    },
    "demo": ["명암 경계", "코 그림자"],
}

# ============================================================================================= A03-03 두상 입체와 광원
_h03 = H.Head(540, 440, 150, yaw=25, pitch=-4)


def _planes(h):
    """Big planes of the head: brow ridge, front/side boundary (temple -> cheekbone -> jaw), under-cheek plane, chin box."""
    out = []
    for s in (-1, 1):
        out.append(h.path(h.surf_line([(s * 0.78, -0.75), (s * 0.82, 0.05), (s * 0.74, 0.62), (s * 0.6, 1.4), (s * 0.3, 1.95)], 0.0, 6)))
        out.append(h.path(h.surf_line([(s * 0.72, 0.62), (s * 0.4, 1.05), (s * 0.38, 1.3)], 0.02, 6)))
    out.append(h.path(h.surf_line([(-0.78, 0.02), (0, -0.04), (0.78, 0.02)], 0.04, 10)))
    out.append(h.path(h.surf_line([(-0.3, 1.62), (0.3, 1.62)], 0.02, 6)))
    return out


_pl03 = _planes(_h03)
_i03 = H.Head(540, 450, 140, yaw=-35, pitch=6)
LESSONS["A03-03"] = {
    "summary": "실제 두상은 둥근 공보다 여러 평면이 꺾이는 덩어리에 가깝습니다. 이마·눈썹뼈·광대·턱의 면이 꺾이는 경계를 찾으면, 빛이 어느 면에서 어두워지는지 정확히 알 수 있습니다.",
    "skill": "두상의 큰 면(앞면·옆면·광대 아래·턱)의 경계를 찾아 광원에 따른 명암 변화를 예측하는 능력",
    "minutes": 25,
    "theory": (
        "### 면으로 보는 두상\n"
        "H03의 공과 평면 구조를 한 단계 더 쪼갭니다. 실제 얼굴의 명암은 **면이 꺾이는 곳**에서 바뀝니다.\n\n"
        "**큰 면들**\n"
        "- **앞면**: 이마에서 턱까지 얼굴 정면. 관자놀이–광대–턱으로 내려오는 꺾임선이 앞면과 옆면을 가릅니다.\n"
        "- **눈썹뼈 띠**: 눈 위로 가로지르는 돌출. 그 아래 눈구멍은 대부분 그늘입니다.\n"
        "- **광대 아래 면**: 광대에서 입꼬리 쪽으로 비스듬히 들어가는 면. 위에서 빛이 오면 어두워져 볼이 꺼져 보입니다.\n"
        "- **턱 상자**: 턱끝은 작은 상자처럼 앞면·옆면·아랫면이 있습니다.\n\n"
        "**명암 예측**: 광원 방향을 정하면 각 면이 빛을 **얼마나 정면으로** 받는지에 따라 밝기 순서가 정해집니다(F05). 같은 면은 같은 밝기로 칠하고, 꺾이는 경계에서만 밝기를 바꿉니다.\n\n"
        "**면 → 둥글게**: 면으로 명암을 정확히 잡은 뒤, 경계를 부드럽게 문질러 피부의 둥근 느낌을 냅니다. 처음부터 둥글게 그리면 면의 위치를 놓칩니다."
    ),
    "why": "면을 알면 사진의 애매한 명암도 해석할 수 있고, 사진이 없는 각도와 조명도 그려 낼 수 있습니다.",
    "review": "석고상이나 마네킹 머리 사진에서 면이 꺾이는 곳에 선을 그어 면 지도를 만들고, 가장 밝은 면과 가장 어두운 면을 표시해 보세요.",
    "steps": [
        ("1단계: 관자놀이–광대–턱으로 내려오는, 앞면과 옆면의 경계를 양쪽에 긋습니다.", dp(_h03.construction(), GUIDE, 2) + dp([_pl03[0], _pl03[2]], GOOD, 4)),
        ("2단계: 광대 아래로 비스듬히 들어가는 면의 경계를 더합니다.", dp(_h03.construction() + [_pl03[0], _pl03[2]], GUIDE, 2) + dp([_pl03[1], _pl03[3]], GOOD, 4)),
        ("3단계: 눈썹뼈 띠와 턱 상자의 경계로 면 지도를 완성합니다.", dp(_h03.construction(), GUIDE, 2) + dp(_pl03[:4], INK, 3) + dp(_pl03[4:], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 얼굴을 매끈한 달걀로만 보고 명암을 가장자리에만 둥글게 넣어 뼈의 구조가 사라진 예",
                dp(_h03.construction(), GUIDE, 2)
                + dp([K.ellipse_poly(540, 560, 200, 260, 40) + [K.ellipse_poly(540, 560, 200, 260, 40)[0]]], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽으로 돈 회색 머리에 면 지도를 그으세요: 양쪽 앞면·옆면 경계, 양쪽 광대 아래 면 경계, 눈썹뼈 띠, 턱 상자 아랫선. " + LINE_NOTE,
        "spec": spec(_pl03, _h03.construction(), tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돌고 고개를 조금 든 머리의 면 지도를 그리세요. " + LINE_NOTE,
        "spec": spec(_planes(_i03), _i03.construction(), tol=28.0),
    },
    "demo": ["왼쪽 앞면 경계", "왼쪽 광대 아래", "오른쪽 앞면 경계", "오른쪽 광대 아래", "눈썹뼈 띠", "턱 상자"],
}

# ============================================================================================= A03-04 실사 눈
_h04 = H.Head(540 - 0.41 * 900, 560 - 0.4 * 900, 900)
_e04 = _h04.eye(1)
_lid04 = offset(_e04[0], 0, 18)          # thickness of the upper lid: its lower edge, just under the lash line
_shade04 = offset(_e04[0], 0, 40)        # the lid's shadow on the eyeball
_ledge04 = offset(_e04[1], 0, -14)       # the lower lid's wet ledge (its top plane)
_i04 = H.Head(0, 0, 900, yaw=-30)
_ci = [p for pl in _i04.eye(1) for p in pl]
_i04.cx += 540 - sum(x for x, _ in _ci) / len(_ci)
_i04.cy += 560 - sum(y for _, y in _ci) / len(_ci)
_e04i = _i04.eye(1)
LESSONS["A03-04"] = {
    "summary": "실사 눈은 선이 아니라 두께가 있는 눈꺼풀과 둥근 안구의 명암입니다. 윗눈꺼풀은 두께가 있어 안구 위에 그림자를 드리우고, 아랫눈꺼풀은 위를 향한 작은 턱(면)이 있어 빛을 받습니다.",
    "skill": "눈꺼풀의 두께와 안구 위 그림자로 실사 눈의 입체를 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 눈 = 공 + 두께 있는 눈꺼풀\n"
        "H03-06의 구조에 **두께와 명암**을 더합니다.\n\n"
        "**윗눈꺼풀의 두께**: 윗눈꺼풀은 종이처럼 얇지 않고 **두께**가 있습니다. 속눈썹 선 바로 아래에 눈꺼풀 아랫면이 띠처럼 보입니다(특히 3/4).\n\n"
        "**안구 위 그림자**: 윗눈꺼풀과 속눈썹이 안구 위쪽에 **그림자**를 드리웁니다. 그래서 흰자위(공막)의 위쪽은 아래쪽보다 어둡습니다. 흰자위를 하얗게 칠하면 눈이 튀어나와 보입니다.\n\n"
        "**아랫눈꺼풀의 턱**: 아랫눈꺼풀 위쪽에는 **위를 향한 작은 면**(젖은 턱)이 있어 빛을 받아 밝습니다. 눈과 아랫눈꺼풀 사이를 선 대신 이 밝은 면으로 나타냅니다.\n\n"
        "**안구는 공**: 흰자위도 공의 명암을 따릅니다. 눈꼬리 쪽, 눈머리 쪽이 가운데보다 어둡습니다.\n\n"
        "**하이라이트**: 홍채 위 반사점은 광원 쪽에 하나. 두 눈의 반사점 위치가 같은 방향이어야 같은 빛을 받는 것처럼 보입니다."
    ),
    "why": "눈은 실사 초상에서 가장 먼저 보이고 가장 오래 보는 곳입니다. 두께와 그림자가 있어야 눈이 얼굴 안으로 들어가 보입니다.",
    "review": "거울에 비친 자기 눈을 10분 동안 관찰하며 윗눈꺼풀 두께와 흰자위의 어두운 곳을 그려 보세요.",
    "steps": [
        ("1단계: 윗눈꺼풀(속눈썹 선)과, 그 바로 아래 눈꺼풀 두께의 아랫선을 긋습니다.", dp([_e04[1], _h04.iris(1)], GUIDE, 2) + dp([_e04[0], _lid04], GOOD, 4)),
        ("2단계: 윗눈꺼풀이 안구 위에 드리우는 그림자 선을 긋습니다.", dp([_e04[0], _lid04, _e04[1], _h04.iris(1)], INK, 2) + dp([_shade04], GOOD, 4)),
        ("3단계: 아랫눈꺼풀 위의 밝은 턱(면)을 선 위에 한 줄 더해 두께를 보여 줍니다.",
         dp([_e04[0], _lid04, _shade04, _e04[1], _h04.iris(1)], INK, 2) + dp([_ledge04], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 눈꺼풀을 가는 선 하나로, 흰자위를 새하얗게 그려 눈이 얼굴 위에 붙은 스티커처럼 보이는 예",
                dp([_e04[0], _e04[1]], WRONG, 2) + dp([_h04.iris(1)], INK, 2) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "크게 확대한 눈입니다. 윗눈꺼풀 선, 눈꺼풀 두께의 아랫선, 안구 위 그림자 선, 아랫눈꺼풀의 턱 선을 차례로 그으세요. " + LINE_NOTE,
        "spec": spec([_e04[0], _lid04, _shade04, _ledge04], [_e04[1], _h04.iris(1)], tol=20.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돈 얼굴의 먼 쪽 눈에 윗눈꺼풀 선과 두께선, 아랫눈꺼풀 턱 선을 그리세요. " + LINE_NOTE,
        "spec": spec([_e04i[0], offset(_e04i[0], 0, 16), offset(_e04i[1], 0, -12)], [_e04i[1], _i04.iris(1)], tol=22.0),
    },
    "demo": ["윗눈꺼풀", "눈꺼풀 두께", "안구 위 그림자", "아랫눈꺼풀 턱"],
}

# ============================================================================================= A03-05 실사 코
_L05 = light(150, 45)
_h05 = H.Head(540, 540 - 0.55 * 560, 560, yaw=10)
_ns05 = nose_shadow(_h05, _L05)
_n05 = _h05.nose()
_core05 = nose_core(_h05, _L05)
_ref05 = [_n05[0], _n05[1], _n05[2], _n05[3]]
_L05i = light(30, 50)
_i05 = H.Head(540, 540 - 0.55 * 540, 540, yaw=-12)
LESSONS["A03-05"] = {
    "summary": "실사 코는 윤곽선이 거의 없습니다. 콧등의 밝은 면, 광원 반대쪽 옆면의 그늘, 콧구멍 쪽 아랫면의 어둠, 그리고 볼과 윗입술에 떨어지는 코 그림자의 모양으로 코를 만듭니다.",
    "skill": "코를 윤곽선 대신 면의 명암과 드리운 그림자로 표현하는 능력",
    "minutes": 25,
    "theory": (
        "### 선 없는 코\n"
        "실제 코에는 윤곽선이 없습니다. 코는 **면의 밝기 차이**로만 보입니다(H03-08의 쐐기를 명암으로).\n\n"
        "**밝은 곳**: 콧등과 코끝 위쪽. 코끝에는 작은 반사광(하이라이트)이 있습니다.\n\n"
        "**중간**: 광원 반대쪽 옆면. 콧등과 옆면이 만나는 꺾임에서 명암이 바뀝니다.\n\n"
        "**어두운 곳**: 아랫면(콧구멍 쪽)은 아래를 향해 가장 어둡습니다. 콧구멍은 검은 구멍이 아니라 **어두운 면 속의 더 어두운 곳**입니다.\n\n"
        "**코 그림자**: 코가 광원 반대쪽 볼과 윗입술 위로 드리우는 그림자. 이 그림자의 **모양과 길이**가 광원의 방향과 높이를 알려 줍니다. 광원이 높으면 아래로 길게, 옆이면 볼 쪽으로 넓게 떨어집니다.\n\n"
        "**경계**: 그림자 경계는 코에 가까운 쪽이 선명하고 멀어질수록 흐려집니다.\n\n"
        "**콧볼**: 콧볼의 위쪽 주름(콧방울 홈)만 살짝 어둡게 해 볼과 구분합니다."
    ),
    "why": "코를 선으로 그리면 실사 초상에서 가장 먼저 어색해 보입니다. 면과 그림자로 그리면 코가 얼굴에서 튀어나옵니다.",
    "review": "손전등으로 자기 코를 여러 방향에서 비추며 코 그림자의 모양이 어떻게 바뀌는지 세 번 그려 보세요.",
    "steps": [
        ("1단계: 코의 쐐기(콧등·옆면·아랫면)를 연하게 잡습니다.", dp(_ref05, GOOD, 3)),
        ("2단계: 광원 반대쪽 옆면에서 명암이 바뀌는 경계를 찾습니다.", dp(_ref05, GUIDE, 2) + dp([_core05], GOOD, 4)),
        ("3단계: 코가 광원 반대쪽 아래로 드리우는 그림자 모양을 그립니다.", dp(_ref05 + [_core05], GUIDE, 2) + dp([_ns05], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 코를 진한 윤곽선과 검은 콧구멍 두 개로 그려 명암 없이 납작한 예",
                dp([R1([_h05.P(_n05[4]), _h05.P(_h05.surf(-0.24, 0.98, 0.05)), _h05.P(_h05.surf(0.24, 0.98, 0.05)), _h05.P(_n05[4])])], WRONG, 5)
                + dots([_h05.P(_h05.surf(-0.1, 0.98, 0.05)), _h05.P(_h05.surf(0.1, 0.98, 0.05))], WRONG, 12) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "빛이 왼쪽 위에서 오는 코를 크게 확대했습니다. 광원 반대쪽 옆면의 명암 경계와, 코가 드리우는 그림자 선을 그으세요. " + LINE_NOTE,
        "spec": spec([_core05, _ns05], _ref05, tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 위에서 오는 코(조금 왼쪽으로 돎)의 명암 경계와 그림자 선을 그리세요. " + LINE_NOTE,
        "spec": spec([nose_core(_i05, _L05i), nose_shadow(_i05, _L05i)], list(_i05.nose()[:4]), tol=26.0),
    },
    "demo": ["옆면 명암 경계", "코 그림자"],
}

# ============================================================================================= A03-06 실사 입
_h06 = H.Head(540, 540 - H.MOUTH_Y * 620, 620)
_m06 = [_h06.upper_lip(), _h06.mouth_line(), _h06.lower_lip()]
_phil06 = [_h06.path(_h06.surf_line([(s * 0.1, 1.0), (s * 0.1, H.MOUTH_Y - 0.11)], 0.05, 4)) for s in (-1, 1)]
_under06 = _h06.path(_h06.surf_line([(-0.22, H.MOUTH_Y + 0.25), (0, H.MOUTH_Y + 0.3), (0.22, H.MOUTH_Y + 0.25)], 0.02, 5, curve=True))
_i06 = H.Head(560, 540 - H.MOUTH_Y * 600, 600, yaw=-25)
LESSONS["A03-06"] = {
    "summary": "실사 입은 입술 윤곽보다 면의 방향으로 그립니다. 윗입술은 아래를 향해 어둡고, 아랫입술은 위를 향해 밝으며, 아랫입술 아래에 그림자가 생깁니다. 인중의 두 능선이 윗입술 산으로 이어집니다.",
    "skill": "입술 면의 방향에 따른 명암과 인중·아랫입술 그림자로 실사 입을 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 입술의 면\n"
        "H03-09의 입을 명암으로 그립니다. 핵심은 **면이 향하는 방향**입니다(위에서 빛이 온다고 할 때).\n\n"
        "**윗입술**: **아래를 향한 면**이라 보통 아랫입술보다 어둡습니다. 가운데 산(큐피드의 활)을 기준으로 좌우 두 면으로 나뉩니다.\n\n"
        "**아랫입술**: **위를 향한 둥근 면**이라 빛을 받아 밝고, 가운데에 반사광이 생깁니다.\n\n"
        "**입선**: 입술이 만나는 선이 입에서 가장 어둡습니다. 입꼬리에서는 살짝 깊어지며 끝납니다.\n\n"
        "**아랫입술 그림자**: 아랫입술이 튀어나와 그 아래 턱 위에 **그림자**가 생깁니다. 이 그림자가 아랫입술의 두께를 보여 줍니다.\n\n"
        "**인중**: 코 밑에서 윗입술 산까지 내려오는 두 개의 작은 능선과 그 사이 홈. 두 능선이 윗입술 산의 위치를 정합니다.\n\n"
        "**윤곽선 금지**: 입술 테두리를 선으로 두르지 않습니다. 입술과 피부의 경계는 색과 밝기 차이로만 보입니다(특히 아랫입술 아래쪽 경계는 거의 사라짐)."
    ),
    "why": "입은 표정과 개성을 담는 곳입니다. 면의 방향으로 그리면 립스틱 스티커가 아닌 살아 있는 입이 됩니다.",
    "review": "인물 사진의 입을 흑백으로 바꿔 윗입술·아랫입술·아랫입술 그림자의 밝기를 세 단계로 나눠 그려 보세요.",
    "steps": [
        ("1단계: 코 밑에서 윗입술 산으로 내려오는 인중의 두 능선을 찾습니다.", dp(_m06, GUIDE, 2) + dp(_phil06, GOOD, 4)),
        ("2단계: 아래를 향한 윗입술 면과 가장 어두운 입선을 잡습니다.", dp(_phil06 + [_m06[2]], GUIDE, 2) + dp(_m06[:2], GOOD, 4)),
        ("3단계: 위를 향한 아랫입술과 그 아래 그림자 선으로 두께를 보여 줍니다.", dp(_phil06 + _m06[:2], INK, 2) + dp([_m06[2], _under06], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 입술 테두리를 진한 선으로 두르고 위아래 입술을 같은 밝기로 칠한 예",
                dp([R1(_m06[0] + _m06[2][::-1])], WRONG, 5) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "크게 확대한 입입니다. 인중 능선 두 개, 윗입술 선, 입선, 아랫입술 선, 아랫입술 아래 그림자 선을 그으세요. " + LINE_NOTE,
        "spec": spec(_phil06 + _m06 + [_under06], [], tol=22.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돈 얼굴의 입에 윗입술·입선·아랫입술·아랫입술 그림자 선을 그리세요. " + LINE_NOTE,
        "spec": spec([_i06.upper_lip(), _i06.mouth_line(), _i06.lower_lip(),
                      _i06.path(_i06.surf_line([(-0.22, H.MOUTH_Y + 0.25), (0, H.MOUTH_Y + 0.3), (0.22, H.MOUTH_Y + 0.25)], 0.02, 5, curve=True))], [], tol=24.0),
    },
    "demo": ["왼쪽 인중 능선", "오른쪽 인중 능선", "윗입술", "입선", "아랫입술", "아랫입술 그림자"],
}

# ============================================================================================= A03-07 실사 귀
_p07 = H.Profile(720, 330, 360, s=1)


def _concha(p):
    return p.poly([(-0.22 + 0.11 * math.cos(math.radians(a)), 0.62 + 0.16 * math.sin(math.radians(a))) for a in range(-60, 241, 20)])


def _helix_shadow(p):
    """The helix rim overhangs: its shadow is a band just inside the rim, along the top and back."""
    pts = []
    for a in range(-10, 170, 15):
        t = math.radians(a)
        pts.append((-0.15 - 0.17 * math.sin(t) - 0.08, 0.52 - 0.38 * math.cos(t) + 0.04 * math.sin(t)))
    return p.poly(pts)


def _tragus(p):
    return p.poly([(-0.06, 0.55), (0.0, 0.62), (-0.04, 0.72)])


_q07 = H.Profile(560, 470, 150, s=-1)
LESSONS["A03-07"] = {
    "summary": "실사 귀는 귓바퀴 테두리가 안쪽으로 그림자를 드리우고, 귓구멍 앞 오목한 그릇(이개강)이 가장 어둡습니다. 밝은 능선과 어두운 홈이 번갈아 나오는 지형으로 그립니다.",
    "skill": "귀의 능선과 홈을 밝고 어두운 띠로 나눠 실사 귀를 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 귀 = 능선과 골짜기\n"
        "H03-10의 귀 구조에 명암을 올립니다. 귀는 작은 **산맥 지형**처럼 능선(밝음)과 골짜기(어둠)가 번갈아 나옵니다.\n\n"
        "**귓바퀴(이륜)**: 바깥 테두리 능선. 위쪽은 빛을 받아 밝고, 테두리가 안쪽으로 말려 있어 **바로 안쪽에 그림자 띠**가 생깁니다.\n\n"
        "**대이륜**: 안쪽 Y자 능선. 귓바퀴와 나란히 밝은 능선이 하나 더 있습니다.\n\n"
        "**이개강(그릇)**: 귓구멍 앞의 오목한 곳. 귀에서 **가장 어두운** 곳입니다.\n\n"
        "**이주**: 얼굴 쪽에서 귓구멍을 덮는 작은 돌기. 이개강 앞에서 밝게 튀어나옵니다.\n\n"
        "**귓불**: 부드럽고 둥근 덩어리. 아래쪽이 머리에 붙는 곳에 작은 그림자.\n\n"
        "**머리와의 관계**: 귀 뒤쪽은 머리 옆면에서 떨어져 있어 **귀 뒤 그림자**가 머리 위에 생깁니다. 귀가 머리에서 살짝 벌어져 있음을 이 그림자로 보여 줍니다."
    ),
    "why": "귀는 머리카락에 가려지지 않으면 측면·3/4 초상에서 크게 보입니다. 지형으로 그리면 몇 개의 띠만으로도 사실적입니다.",
    "review": "옆얼굴 사진 세 장의 귀에서 가장 어두운 곳 세 군데에 점을 찍고, 모두 같은 구조(이개강, 귓바퀴 안쪽)인지 확인해 보세요.",
    "steps": [
        ("1단계: 귓바퀴 테두리와 귓불을 잡습니다.", dp([_p07.ear(), _p07.lobe()], GOOD, 4)),
        ("2단계: 테두리 바로 안쪽의 그림자 띠와 대이륜 능선을 긋습니다.", dp([_p07.ear(), _p07.lobe()], INK, 2) + dp([_helix_shadow(_p07), _p07.antihelix()], GOOD, 4)),
        ("3단계: 귀에서 가장 어두운 이개강(그릇)과 그 앞의 이주를 더합니다.",
         dp([_p07.ear(), _p07.lobe(), _helix_shadow(_p07), _p07.antihelix()], INK, 2) + dp([_concha(_p07), _tragus(_p07)], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 귀를 윤곽선과 물음표 모양 곡선 하나로만 그려 능선과 골짜기가 없는 예",
                dp([_p07.ear()], WRONG, 4) + dp([_p07.poly([(-0.2, 0.3), (-0.3, 0.45), (-0.2, 0.6), (-0.15, 0.75)])], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "크게 확대한 귀입니다. 귓바퀴 안쪽 그림자 띠, 대이륜 능선, 이개강(그릇) 윤곽, 이주를 그으세요. 회색은 귓바퀴와 귓불입니다. " + LINE_NOTE,
        "spec": spec([_helix_shadow(_p07), _p07.antihelix(), _concha(_p07), _tragus(_p07)], [_p07.ear(), _p07.lobe()], tol=20.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽을 보는 옆얼굴의 귀에 귓바퀴, 안쪽 그림자 띠, 이개강을 그리세요. " + LINE_NOTE,
        "spec": spec([_q07.ear(), _helix_shadow(_q07), _concha(_q07)], [_q07.cranium(), _q07.face_profile(), _q07.jaw()], tol=22.0),
    },
    "demo": ["귓바퀴 안 그림자", "대이륜", "이개강", "이주"],
}

# ============================================================================================= A03-08 피부 명암 경계
_L08 = light(170, 20)
_h08 = H.Head(540, 440, 150)
_half08 = iso_line(_h08, _L08, 0.35)
_term08 = iso_line(_h08, _L08, 0.0)
_L08i = light(10, 25)
_i08 = H.Head(540, 450, 145, yaw=-10)
LESSONS["A03-08"] = {
    "summary": "피부의 명암은 빛 → 중간톤 → 명암 경계 → 그림자로 이어지며, 경계는 날카롭지 않고 띠처럼 부드럽습니다. 중간톤이 시작되는 선과 명암 경계선 두 개를 잡으면 그 사이가 피부의 부드러운 전환이 됩니다.",
    "skill": "중간톤 시작선과 명암 경계선으로 피부의 부드러운 명암 전환을 설계하는 능력",
    "minutes": 25,
    "theory": (
        "### 피부는 부드럽게 꺾인다\n"
        "석고상은 명암 경계가 비교적 또렷하지만, 피부는 빛이 살짝 스며들어(투과) **경계가 부드럽습니다**.\n\n"
        "**명암 단계**(F05)\n"
        "1. **빛**: 빛을 정면으로 받는 면.\n"
        "2. **중간톤**: 면이 빛에서 비스듬해지며 점점 어두워지는 구간. 피부에서는 이 구간이 **넓습니다**.\n"
        "3. **명암 경계(코어 섀도)**: 빛을 등지기 시작하는 선. 그림자 쪽에서 가장 어두운 띠.\n"
        "4. **그림자와 반사광**: 주변에서 튄 빛 때문에 그림자 안쪽 가장자리가 살짝 밝아짐.\n\n"
        "**두 선으로 설계**: 중간톤이 **시작되는 선**과 **명암 경계선**을 먼저 긋습니다. 두 선 사이를 고르게 그라데이션으로 칠하면 피부의 둥근 전환이 됩니다.\n\n"
        "**경계의 날카로움**: 뼈가 피부 가까이 있는 곳(광대, 이마 옆, 콧등)은 경계가 **조금 더 선명**하고, 살이 두꺼운 곳(볼, 턱 아래)은 **더 부드럽습니다**.\n\n"
        "**그림자 속 색**: 피부의 그림자는 회색이 아니라 **조금 더 붉고 채도가 높은** 색입니다(A03-09)."
    ),
    "why": "피부의 부드러운 전환이 실사 초상의 생명감을 만듭니다. 경계를 계획하지 않으면 경계가 너무 딱딱하거나 흐려져 입체가 사라집니다.",
    "review": "옆에서 빛을 받은 얼굴 사진에서 중간톤이 시작되는 선과 명암 경계선을 각각 다른 색으로 그어 보세요.",
    "steps": [
        ("1단계: 옆에 가까운 광원(왼쪽 낮게)을 정하고 얼굴 형태를 잡습니다.", dp([_h08.sphere(), _h08.jaw_both(), *_h08.eye(-1)[:2], *_h08.eye(1)[:2]], GUIDE, 2)),
        ("2단계: 빛에서 중간톤이 시작되는 선을 긋습니다.", dp([_h08.sphere(), _h08.jaw_both()], GUIDE, 2) + dp([_half08], ACCENT, 4)),
        ("3단계: 그보다 광원 반대쪽에 명암 경계선을 긋습니다. 두 선 사이가 부드러운 전환입니다.",
         dp([_h08.sphere(), _h08.jaw_both()], GUIDE, 2) + dp([_half08], ACCENT, 3) + dp([_term08], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 빛과 그림자를 칼로 자른 듯한 선 하나로 나눠 피부가 플라스틱처럼 딱딱해 보이는 예",
                dp([_h08.sphere(), _h08.jaw_both()], GUIDE, 2) + dp([R1([(600, 260), (600, 760)])], WRONG, 5) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "빛이 왼쪽에서 낮게 옵니다. 중간톤이 시작되는 선(광원 쪽)과 명암 경계선(그보다 오른쪽)을 그으세요. " + LINE_NOTE,
        "spec": spec([_half08, _term08], [_h08.sphere(), _h08.jaw_both(), *_h08.eye(-1)[:2], *_h08.eye(1)[:2]], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽에서 낮게 오는 얼굴의 중간톤 시작선과 명암 경계선을 그리세요. " + LINE_NOTE,
        "spec": spec([iso_line(_i08, _L08i, 0.35), iso_line(_i08, _L08i, 0.0)], [_i08.sphere(), _i08.jaw_both()], tol=28.0),
    },
    "demo": ["중간톤 시작선", "명암 경계선"],
}

# ============================================================================================= A03-09 피부 색조 (colour)
_h09 = H.Head(540, 380, 175)


def _band(h, y0, y1, n=10):
    """Polygon of the face between heights y0 and y1 (head units), inside the face outline."""
    def half(y):
        # cranium round above the eyes, cheeks nearly straight down to the jaw angle, then in to the chin
        if y < 0.4:
            return 0.86 * math.sqrt(max(H.RS ** 2 - y * y, 0.0))
        if y < 1.4:
            return 0.86 * math.sqrt(H.RS ** 2 - 0.16) - 0.06 * (y - 0.4)
        t = (y - 1.4) / (2.05 - 1.4)
        return max(0.12, (0.86 * math.sqrt(H.RS ** 2 - 0.16) - 0.06) * (1 - 0.85 * t ** 1.3))
    left = [(h.cx - half(y0 + (y1 - y0) * i / n) * h.u, h.cy + (y0 + (y1 - y0) * i / n) * h.u) for i in range(n + 1)]
    right = [(h.cx + half(y1 - (y1 - y0) * i / n) * h.u, h.cy + (y1 - (y1 - y0) * i / n) * h.u) for i in range(n + 1)]
    return left + right


_skin = {"top": K.hexc(40, 0.35, 0.86), "mid": K.hexc(10, 0.46, 0.82), "low": K.hexc(30, 0.2, 0.72)}
_regions09 = [
    K.region("top", "이마(머리카락선~눈썹)", _band(_h09, -0.95, -0.05), _skin["top"], hue=K.hue(25, 55), saturation=K.rng(0.15, 0.6)),
    K.region("mid", "가운데(눈썹~코 밑)", _band(_h09, 0.05, 0.95), _skin["mid"], hue=K.hue(350, 25), saturation=K.rng(0.3, 0.75)),
    K.region("low", "아래(코 밑~턱)", _band(_h09, 1.05, 1.95), _skin["low"], hue=K.hue(10, 60), saturation=K.rng(0.05, 0.35)),
]
_spec09 = K.cspec(_regions09, [K.rel("MORE_SATURATED", "mid", "low", 0.1), K.rel("WARMER", "mid", "low", 0.05),
                               K.rel("SIMILAR_LIGHTNESS", "top", "mid", hi=0.18)], free=True)
_h09i = H.Head(540, 380, 170)
_regions09i = [
    K.region("top", "이마", _band(_h09i, -0.95, -0.05), K.hexc(45, 0.3, 0.8), hue=K.hue(30, 60), saturation=K.rng(0.15, 0.55)),
    K.region("mid", "가운데", _band(_h09i, 0.05, 0.95), K.hexc(12, 0.5, 0.76), hue=K.hue(350, 25), saturation=K.rng(0.3, 0.75)),
    K.region("low", "아래", _band(_h09i, 1.05, 1.95), K.hexc(35, 0.16, 0.62), hue=K.hue(15, 70), saturation=K.rng(0.05, 0.3)),
]
_spec09i = K.cspec(_regions09i, [K.rel("MORE_SATURATED", "mid", "low", 0.1), K.rel("WARMER", "mid", "low", 0.05)], free=True)
LESSONS["A03-09"] = {
    "summary": "피부색은 한 가지가 아닙니다. 이마는 노란 기, 코와 볼이 있는 가운데는 혈색이 돌아 붉은 기, 입 주변과 턱은 채도가 낮고 차분한(수염 자국이 있으면 푸르스름한) 색을 띱니다.",
    "skill": "얼굴을 세 구역으로 나눠 노란 기·붉은 기·차분한 색으로 피부 색조를 설계하는 능력",
    "minutes": 25,
    "theory": (
        "### 얼굴의 세 색 구역\n"
        "피부를 한 가지 살구색으로 칠하면 마네킹처럼 보입니다. 얼굴은 삼등분(H03-02)과 비슷하게 **세 색 구역**으로 나뉩니다.\n\n"
        "**위(이마)**: 뼈가 피부 가까이 있고 혈관이 적어 **노란 기**가 돕니다.\n\n"
        "**가운데(눈 아래~코 밑)**: 코, 볼, 귀에 혈관이 많아 **붉은 기**가 가장 강하고 **채도가 높습니다**. 추위나 감정에 따라 더 붉어집니다.\n\n"
        "**아래(입 주변~턱)**: 채도가 낮고 차분합니다. 수염이 나는 사람은 **푸르스름한·초록빛 회색**이 섞입니다.\n\n"
        "**같은 밝기, 다른 색**: 세 구역은 밝기는 비슷하고 **색상과 채도**가 다릅니다. 밝기까지 바꾸면 명암(A03-08)과 섞여 헷갈립니다.\n\n"
        "**그림자의 색**: 그림자 속 피부는 회색이 아니라 **채도가 조금 높은 붉은 갈색**입니다. 빛 쪽은 조금 더 노랗습니다.\n\n"
        "**피부톤은 다양**: 밝은 피부, 어두운 피부 모두 이 구역 차이가 있습니다. 바탕 피부색만 바꾸고 구역의 관계는 유지합니다."
    ),
    "why": "세 구역의 색 차이만 넣어도 얼굴에 피가 도는 것처럼 보입니다. 실사 채색의 첫 단계입니다.",
    "review": "인물 사진에서 이마·볼·턱의 색을 앱의 스포이트로 찍어 색상과 채도를 비교해 보세요.",
    "steps": [
        ("1단계: 얼굴을 이마·가운데·아래 세 구역으로 나눕니다.", K.layout(_regions09)),
        ("2단계: 이마는 노란 기, 가운데는 붉은 기(가장 높은 채도)로 칠합니다.", K.layout(_regions09, {"top": _skin["top"], "mid": _skin["mid"]})),
        ("3단계: 아래는 채도가 낮은 차분한 색으로 칠해 세 구역을 완성합니다.", K.layout(_regions09, K.examples(_regions09)) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 얼굴 전체를 한 가지 살구색으로 칠해 혈색 없이 마네킹처럼 보이는 예",
                K.layout(_regions09, {r["id"]: "#F2C9A8" for r in _regions09}) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "FULL",
        "instructions": "얼굴의 세 구역을 칠하세요: 이마는 노란 기가 도는 피부색, 가운데는 붉은 기가 돌고 채도가 가장 높은 피부색, 아래(입 주변·턱)는 채도가 낮은 차분한 피부색. 세 구역의 밝기는 비슷하게 합니다. " + K.SCORING_NOTE,
        "spec": _spec09,
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 조금 더 어두운 바탕 피부의 얼굴 세 구역을 같은 원리로 칠하세요(가운데가 가장 붉고 채도가 높게, 아래가 가장 차분하게). " + K.SCORING_NOTE,
        "spec": _spec09i,
    },
    "demo": ["{n}"],
}

# ============================================================================================= A03-10 머리카락 묘사
_h10 = H.Head(540, 470, 140)
_hair10 = H5.Hair(_h10, thick=0.22, length=1.3, part=0.25)
_L10 = light(150, 40)
_dome10 = dome_terminator((_h10.cx, _h10.cy), _hair10.r, _L10)
_edges10 = [R1([(_h10.cx - _hair10.r * 0.97 + 2, _h10.cy + 40 + 40 * i), (_h10.cx - _hair10.r * 1.07, _h10.cy + 70 + 40 * i)]) for i in range(3)]
_h10i = H.Head(540, 470, 135)
_hair10i = H5.Hair(_h10i, thick=0.25, length=1.0, part=-0.2)
_L10i = light(25, 35)
LESSONS["A03-10"] = {
    "summary": "실사 머리카락은 가닥이 아니라 명암 덩어리입니다. 머리 전체를 공으로 보고 광원 반대쪽의 그림자 경계를 먼저 잡은 뒤, 가닥은 윤곽 가장자리와 빛과 그림자 경계에만 몇 개 그립니다.",
    "skill": "머리카락을 명암 덩어리로 칠하고 가닥 묘사를 가장자리에만 절제해 넣는 능력",
    "minutes": 25,
    "theory": (
        "### 가닥은 마지막에, 조금만\n"
        "실사 머리카락을 가닥 하나하나 그리면 철사 뭉치처럼 보입니다. 실제로 보면 머리카락은 **부드러운 명암 덩어리**입니다.\n\n"
        "**1. 큰 명암**: 머리 전체를 공(H05-01의 부피)으로 보고, 광원 반대쪽의 **그림자 경계**를 먼저 잡습니다. 덩어리(H05-02) 사이 깊은 골도 어둡게 묶습니다.\n\n"
        "**2. 광택**: 결을 가로지르는 하이라이트 띠(H05-07). 실사에서는 띠의 가장자리를 부드럽게 녹입니다.\n\n"
        "**3. 가닥은 두 곳에만**\n"
        "- **윤곽 가장자리**: 머리 실루엣 밖으로 빠져나온 잔머리 몇 가닥. 배경과의 경계를 부드럽게 합니다.\n"
        "- **명암 경계**: 빛과 그림자가 만나는 곳에 결 방향으로 가닥 몇 개.\n"
        "나머지는 덩어리로 둡니다.\n\n"
        "**머리와 얼굴의 경계**: 이마 헤어라인은 딱 끊기지 않고 잔머리로 피부에 녹아듭니다.\n\n"
        "**점검**: 실눈으로 봤을 때 머리가 하나의 둥근 덩어리로 보이는가?"
    ),
    "why": "가닥을 절제해야 오히려 더 사실적인 머리카락이 됩니다. 시간도 줄고 그림도 깔끔해집니다.",
    "review": "인물 사진의 머리카락을 흑백으로 바꾸고 실눈으로 본 뒤, 명암 덩어리 세 단계로만 칠해 보세요.",
    "steps": [
        ("1단계: 머리 부피 전체를 하나의 공으로 잡습니다.", dp([_h10.sphere(), _h10.jaw_both()], GUIDE, 2) + dp([_hair10.volume()], GOOD, 3)),
        ("2단계: 광원(왼쪽 위) 반대쪽에 머리 덩어리의 그림자 경계를 긋습니다.", dp([_h10.sphere(), _hair10.volume()], GUIDE, 2) + dp([_dome10], GOOD, 4)),
        ("3단계: 윤곽 가장자리에만 잔머리 가닥 몇 개를 더합니다.", dp([_h10.sphere(), _hair10.volume(), _dome10], INK, 2) + dp(_edges10, GOOD, 3) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 머리 전체를 같은 굵기의 가닥으로 빽빽하게 채워 명암 덩어리 없이 철사 뭉치처럼 보이는 예",
                dp([_h10.sphere(), _hair10.volume()], GUIDE, 2) + dp(_hair10.strands(9), WRONG, 2) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "빛이 왼쪽 위에서 옵니다. 회색 머리 부피에 그림자 경계를 긋고, 왼쪽 윤곽 바깥으로 빠져나온 잔머리 세 가닥을 그으세요. " + LINE_NOTE,
        "spec": spec([_dome10] + _edges10, [_h10.sphere(), _h10.jaw_both(), _hair10.volume()], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 위에서 오는 머리 덩어리의 그림자 경계를 그리세요. " + LINE_NOTE,
        "spec": spec([dome_terminator((_h10i.cx, _h10i.cy), _hair10i.r, _L10i)], [_h10i.sphere(), _h10i.jaw_both(), _hair10i.volume()], tol=28.0),
    },
    "demo": ["그림자 경계", "잔머리 1", "잔머리 2", "잔머리 3"],
}

# ============================================================================================= A03-11 측면 인물화
_p11 = H.Profile(470, 440, 160, s=1)
_eline11 = _p11.poly([(1.4, 0.88), (1.08, 1.88)])          # nose tip -> chin: the lips sit just behind it
_fangle11 = _p11.poly([(0.85, -1.0), (1.08, 1.88)])         # forehead -> chin: the facial angle
_q11 = H.Profile(610, 440, 150, s=-1)
LESSONS["A03-11"] = {
    "summary": "측면 초상의 닮음은 옆선의 각도에서 나옵니다. 이마에서 턱끝을 잇는 얼굴 각도선과 코끝에서 턱끝을 잇는 선(E라인)을 긋고, 그 선에 대해 이마·입술·턱이 얼마나 나오고 들어가는지 잽니다.",
    "skill": "얼굴 각도선과 E라인으로 측면 초상의 옆선을 재고 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 옆선은 각도로 잰다\n"
        "H03-03의 측면 구조를 **측정**으로 바꿉니다. 옆얼굴의 개성은 옆선의 **각도와 들고남**입니다.\n\n"
        "**얼굴 각도선**: 이마의 가장 튀어나온 곳에서 턱끝까지 잇는 선. 이 선이 수직에서 얼마나 기우는지가 얼굴 전체의 인상입니다. 앞으로 기울면 턱이 나온 얼굴, 뒤로 기울면 턱이 들어간 얼굴.\n\n"
        "**E라인(코끝–턱끝)**: 코끝과 턱끝을 잇는 선. 입술이 이 선에 **닿는지, 뒤에 있는지, 넘어가는지**를 봅니다. 사람마다 크게 다른 부분입니다.\n\n"
        "**재는 법**: 연필을 대상의 이마와 턱끝에 맞춰 각도를 재고, 그 각도 그대로 종이에 옮깁니다(F02 각도 측정). 다음에 코끝, 입술, 턱 홈이 그 선에서 얼마나 떨어져 있는지 비교합니다.\n\n"
        "**측면의 명암**: 빛이 얼굴 정면 쪽에서 오면 옆선이 밝고 귀와 뒤통수 쪽이 어둡습니다. 옆선 바로 안쪽의 얇은 그림자로 이마·볼의 둥근 정도를 보여 줍니다.\n\n"
        "**목**: 목은 머리 뒤쪽 아래에서 비스듬히 앞으로 기울어 내려옵니다."
    ),
    "why": "측면 초상은 옆선 하나가 닮음의 대부분을 결정합니다. 각도를 재면 처음 그리는 얼굴도 금방 닮게 됩니다.",
    "review": "가족의 옆얼굴 사진에서 얼굴 각도선과 E라인을 그어, 입술이 E라인에 대해 어디 있는지 비교해 보세요.",
    "steps": [
        ("1단계: 이마의 가장 나온 곳에서 턱끝까지 얼굴 각도선을 긋습니다.", dp([_p11.cranium(), _p11.face_profile(), _p11.jaw()], GUIDE, 2) + dp([_fangle11], GOOD, 4)),
        ("2단계: 코끝과 턱끝을 잇는 E라인을 긋고 입술 위치를 확인합니다.", dp([_p11.cranium(), _p11.face_profile(), _p11.jaw(), _fangle11], GUIDE, 2) + dp([_eline11], GOOD, 4)),
        ("3단계: 두 선을 기준으로 옆선의 들고남을 맞춰 측면을 그립니다.", dp([_p11.cranium(), _fangle11, _eline11], GUIDE, 2) + dp([_p11.face_profile(), _p11.jaw()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 측정 없이 옆선을 그려 입술이 코끝–턱끝 선을 크게 넘어가 입이 튀어나와 보이는 예",
                dp([_p11.cranium(), _eline11], GUIDE, 2)
                + dp([_p11.poly([(0.85, -1.0), (1.1, -0.05), (0.98, 0.15), (1.4, 0.88), (1.2, 1.0), (1.45, 1.25), (1.5, 1.5), (1.08, 1.88)])], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽을 보는 옆얼굴에 얼굴 각도선(이마~턱끝), E라인(코끝~턱끝), 얼굴 옆선을 그으세요. 표시된 점은 이마, 코끝, 턱끝입니다. " + LINE_NOTE,
        "spec": spec([_fangle11, _eline11, _p11.face_profile()], [_p11.cranium(), _p11.jaw()], tol=22.0,
                     key_points=[_p11.P(0.85, -1.0), _p11.P(1.4, 0.88), _p11.P(1.08, 1.88)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽을 보는 옆얼굴에 얼굴 각도선, E라인, 얼굴 옆선, 턱선을 그리세요. " + LINE_NOTE,
        "spec": spec([_q11.poly([(0.85, -1.0), (1.08, 1.88)]), _q11.poly([(1.4, 0.88), (1.08, 1.88)]), _q11.face_profile(), _q11.jaw()], [_q11.cranium()], tol=24.0),
    },
    "demo": ["얼굴 각도선", "E라인", "얼굴 옆선"],
}

# ============================================================================================= A03-12 3/4 인물화
_h12 = H.Head(540, 440, 150, yaw=38)
_L12 = light(160, 35, 0.4)
_far12 = silhouette_far(_h12, 1)
_term12 = iso_line(_h12, _L12, 0.0)
_h12i = H.Head(540, 450, 145, yaw=-42, pitch=5)
_L12i = light(20, 40, 0.4)
LESSONS["A03-12"] = {
    "summary": "3/4 초상에서는 먼 쪽 얼굴의 윤곽(광대·볼·턱)이 실루엣이 되고, 먼 쪽 눈구멍과 콧날 옆이 그늘지기 쉽습니다. 먼 쪽 윤곽선과 명암 경계를 함께 잡으면 얼굴이 돌아간 입체가 섭니다.",
    "skill": "3/4 초상에서 먼 쪽 윤곽과 명암 경계를 함께 잡아 입체를 세우는 능력",
    "minutes": 25,
    "theory": (
        "### 3/4 초상의 핵심 — 먼 쪽 윤곽\n"
        "H03-04의 3/4 구조 위에 실사 관찰을 더합니다.\n\n"
        "**먼 쪽 윤곽**: 얼굴이 돌아가면 먼 쪽의 **이마 옆 → 눈썹뼈 → 광대 → 볼 → 턱**이 실루엣이 됩니다. 이 선은 매끈한 곡선이 아니라 뼈가 만드는 **들고남**이 있습니다. 광대에서 튀어나오고 볼에서 들어갑니다.\n\n"
        "**콧날과 먼 쪽 눈**: 코가 먼 쪽 눈의 안쪽을 일부 가립니다. 콧날이 먼 쪽 볼 윤곽 안에 있는지 밖으로 나오는지 봅니다(각도에 따라 다름).\n\n"
        "**명암**: 빛이 가까운 쪽에서 오면 먼 쪽 볼이 그늘지고, 명암 경계가 먼 쪽 광대 앞을 지납니다. 반대로 빛이 먼 쪽에서 오면 가까운 쪽 얼굴 대부분이 그림자에 들어가는 극적인 조명이 됩니다(렘브란트 조명: 그림자 쪽 볼에 작은 빛 삼각형).\n\n"
        "**측정**: 다림줄로 먼 쪽 눈꼬리 아래에 무엇이 있는지, 콧볼과 먼 쪽 볼 윤곽 사이의 간격이 얼마인지 잽니다."
    ),
    "why": "3/4는 초상화에서 가장 많이 쓰는 각도이고, 먼 쪽 윤곽이 닮음과 입체를 모두 결정합니다.",
    "review": "3/4 인물 사진에서 먼 쪽 윤곽만 따라 그리고, 광대와 볼이 들고나는 곳에 점을 찍어 보세요.",
    "steps": [
        ("1단계: 3/4 머리 구조(공, 중심선, 턱)를 잡습니다.", dp(_h12.construction(), GUIDE, 2) + dp([_h12.center_line()], GOOD, 3)),
        ("2단계: 먼 쪽 얼굴의 윤곽(이마 옆~광대~볼~턱)을 들고남이 있게 긋습니다.", dp(_h12.construction(), GUIDE, 2) + dp([_far12], GOOD, 4)),
        ("3단계: 빛이 가까운 쪽(왼쪽)에서 올 때의 명암 경계를 먼 쪽 볼 앞에 긋습니다.", dp(_h12.construction() + [_far12], GUIDE, 2) + dp([_term12], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 먼 쪽 윤곽을 매끈한 반원으로 그려 광대와 볼의 구조가 사라지고 얼굴이 풍선처럼 보이는 예",
                dp(_h12.construction(), GUIDE, 2) + dp([R1([(_h12.P((1.0, y, 0.2))) for y in (-0.8, 0.0, 0.8, 1.5)])], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽으로 돈 3/4 머리입니다. 먼 쪽 얼굴 윤곽(화면 오른쪽)과, 빛이 왼쪽에서 올 때의 명암 경계를 그으세요. " + LINE_NOTE,
        "spec": spec([_far12, _term12], _h12.construction(), tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돌고 고개를 조금 든 3/4 머리의 먼 쪽 윤곽과, 빛이 오른쪽에서 올 때의 명암 경계를 그리세요. " + LINE_NOTE,
        "spec": spec([silhouette_far(_h12i, -1), iso_line(_h12i, _L12i, 0.0)], _h12i.construction(), tol=28.0),
    },
    "demo": ["먼 쪽 윤곽", "명암 경계"],
}

# ============================================================================================= A03-13 전신 인물의 비례
_P13 = F.Pose((470, 540), 120)
_top13, _HU = _P13.j["head_top"][1], 120.0
_x13 = 760
_ruler13 = R1([(_x13, _top13), (_x13, _top13 + 7.5 * _HU)])
_ticks13 = [R1([(_x13 - 26, _top13 + k * _HU), (_x13 + 26, _top13 + k * _HU)]) for k in range(8)]
_P13i = F.Pose((600, 560), 112, l_arm=(25, 15), r_arm=(-20, -30), l_leg=(10, 0, 90), r_leg=(-8, 4, -90))
_top13i = _P13i.j["head_top"][1]
_ruler13i = R1([(260, _top13i), (260, _top13i + 7.5 * 112)])
_ticks13i = [R1([(236, _top13i + k * 112), (284, _top13i + k * 112)]) for k in range(8)]
LESSONS["A03-13"] = {
    "summary": "실제 성인은 약 7~7.5등신입니다. 머리 하나 높이를 단위로 재면 젖꼭지(2), 배꼽(3), 가랑이(4, 키의 절반), 무릎 아래(약 5.5~6), 발바닥(7~7.5)에 기준점이 놓입니다.",
    "skill": "머리 높이를 단위로 전신의 비례를 재고 기준점을 잡는 능력",
    "minutes": 25,
    "theory": (
        "### 머리로 잰다\n"
        "실사 전신 인물은 **머리 높이**(정수리~턱)를 단위로 잽니다. 성인은 약 **7~7.5머리**(만화의 8등신은 이상화).\n\n"
        "**기준점(머리 단위, 정수리에서)**\n"
        "- **1**: 턱.\n"
        "- **2**: 젖꼭지 높이.\n"
        "- **3**: 배꼽 근처.\n"
        "- **4**: 가랑이, 키의 **절반**.\n"
        "- **5~6**: 무릎(약 5.5~6 사이).\n"
        "- **7~7.5**: 발바닥.\n\n"
        "**가로 비율**: 어깨 너비는 남성 약 2머리, 여성은 조금 좁게. 골반은 여성이 상대적으로 넓습니다.\n\n"
        "**팔의 길이**: 팔을 내리면 손목이 가랑이 높이, 손끝은 허벅지 가운데쯤.\n\n"
        "**재는 법**: 대상(모델·사진)에서 머리 높이를 연필로 재서 몇 번 들어가는지 셉니다(F02 비교 측정). 그다음 종이 옆에 같은 간격으로 눈금을 찍어 기준점을 옮깁니다.\n\n"
        "**개인차와 단축**: 키가 작거나 큰 사람, 아이(4~6머리)는 다릅니다. 앉거나 기울면 단축(H01-13)으로 눈금이 줄어듭니다. 눈금은 **서 있는 정면 자세**에서 가장 정확합니다."
    ),
    "why": "얼굴을 잘 그려도 전신 비례가 틀리면 인물이 어색합니다. 머리 단위 측정은 빠르고 정확한 기준입니다.",
    "review": "전신 인물 사진에서 머리 높이로 눈금을 찍어 키가 몇 머리인지, 가랑이가 절반에 있는지 확인해 보세요.",
    "steps": [
        ("1단계: 인물 옆에 정수리에서 발바닥까지 세로 자를 긋습니다.", dp(_P13.mannequin(), GUIDE, 2) + dp([_ruler13], GOOD, 4)),
        ("2단계: 머리 높이 간격으로 눈금 여덟 개를 찍습니다.", dp(_P13.mannequin() + [_ruler13], GUIDE, 2) + dp(_ticks13, GOOD, 4)),
        ("3단계: 눈금 2(젖꼭지)·3(배꼽)·4(가랑이)가 몸의 기준점과 맞는지 확인합니다.",
         dp(_P13.mannequin() + [_ruler13] + _ticks13, GUIDE, 2) + dots([(_x13, _top13 + k * _HU) for k in (2, 3, 4)]) + check_at(980, 120)),
    ],
    "mistake": ("흔한 실수: 머리를 너무 크게 그려 5등신이 되어 성인이 아이처럼 보이는 예",
                dp([R1([(_x13 - 26, _top13 + k * 160), (_x13 + 26, _top13 + k * 160)]) for k in range(6)], WRONG, 3)
                + dp([K.ellipse_poly(470, _top13 + 80, 60, 80, 30) + [K.ellipse_poly(470, _top13 + 80, 60, 80, 30)[0]]], WRONG, 3) + cross_at(980, 120)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 인물 오른쪽에 정수리~발바닥 세로 자와, 머리 높이 간격의 눈금 여덟 개(정수리 포함)를 그으세요. " + LINE_NOTE,
        "spec": spec([_ruler13] + _ticks13, _P13.mannequin(), tol=20.0, key_points=[(_x13, _top13), (_x13, _top13 + 4 * _HU)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 다른 자세의 인물 왼쪽에 세로 자와 머리 높이 눈금 여덟 개를 그리세요. " + LINE_NOTE,
        "spec": spec([_ruler13i] + _ticks13i, _P13i.mannequin(), tol=22.0),
    },
    "demo": ["세로 자"] + [f"눈금 {k}" for k in range(8)],
}

# ============================================================================================= A03-14 의상과 배경 통합
_P14 = F.Pose((360, 560), 82)
_ground14 = max(_P14.j["l_ankle"][1], _P14.j["r_ankle"][1]) + 6


def _cast(pose, ground, kx, ky):
    """Cast shadow of a mannequin on the ground: each point drops along the light by its height above the ground."""
    out = []
    for pl in pose.mannequin():
        out.append(R1([(x + (ground - y) * kx, ground + (ground - y) * ky) for x, y in pl]))
    return out


_shadow14 = _cast(_P14, _ground14, 0.55, 0.1)
_hz14 = R1([(60, _P14.j["head"][1]), (1020, _P14.j["head"][1])])
_P14i = F.Pose((700, 560), 80)
_ground14i = max(_P14i.j["l_ankle"][1], _P14i.j["r_ankle"][1]) + 6
_shadow14i = _cast(_P14i, _ground14i, -0.5, 0.12)
LESSONS["A03-14"] = {
    "summary": "인물이 배경 속에 있으려면 같은 빛을 받아야 합니다. 광원 방향으로 인물의 그림자를 땅에 드리우고, 눈높이(지평선)를 인물 눈에 맞추면 인물이 배경 위에 떠 있지 않고 서 있게 됩니다.",
    "skill": "광원에 따른 땅 그림자와 지평선으로 인물을 배경에 통합하는 능력",
    "minutes": 25,
    "theory": (
        "### 같은 빛, 같은 땅\n"
        "인물을 잘 그려도 배경과 따로 놀면 오려 붙인 사진처럼 보입니다. 두 가지로 묶습니다.\n\n"
        "**1. 땅 그림자**: 인물은 광원 반대쪽 땅에 **그림자**를 드리웁니다(F05 캐스트 섀도).\n"
        "- 그림자는 **발에서 시작**합니다. 발과 그림자가 떨어져 있으면 인물이 떠 보입니다.\n"
        "- 광원이 낮을수록(아침·저녁) 길고, 높을수록(한낮) 짧게 발밑에 모입니다.\n"
        "- 그림자는 땅 위에 누워 있으므로 원근(F04)에 따라 납작하게 보입니다.\n"
        "- 발이 땅에 닿는 곳(접지점)이 가장 어둡습니다.\n\n"
        "**2. 같은 눈높이**: 지평선(눈높이)이 인물과 맞아야 합니다(A02-09). 같은 땅에 선 사람들은 눈높이 지평선 근처에 눈이 옵니다.\n\n"
        "**3. 같은 빛의 색**: 배경의 빛이 따뜻하면(노을) 인물의 빛 쪽도 따뜻하고 그림자는 상대적으로 차갑게(F06). 배경이 푸른 그늘이면 인물의 그림자도 푸른 기를 띱니다.\n\n"
        "**의상**: 옷의 주름 명암(H05)도 같은 광원을 따릅니다. 얼굴만 다른 방향에서 빛을 받지 않게 합니다."
    ),
    "why": "광원과 땅이 통일되면 그림 전체가 하나의 장면이 됩니다. 실사 인물화를 작품으로 완성하는 마지막 연결고리입니다.",
    "review": "해가 낮은 시간에 사람의 그림자를 관찰하고, 그림자 길이와 해의 높이의 관계를 두 장면으로 그려 보세요.",
    "steps": [
        ("1단계: 인물의 눈높이에 지평선을 맞추고 광원(왼쪽 위)을 정합니다.", dp(_P14.mannequin(), GUIDE, 2) + dp([_hz14], GOOD, 3)
         + [{"shape": "ARROW", "x1": H.D((120, 120))[0], "y1": H.D((120, 120))[1], "x2": H.D((260, 260))[0], "y2": H.D((260, 260))[1], "color": ACCENT}]),
        ("2단계: 발에서 시작해 광원 반대쪽(오른쪽) 땅으로 그림자를 드리웁니다.", dp(_P14.mannequin() + [_hz14], GUIDE, 2) + dp(_shadow14, GOOD, 3)),
        ("3단계: 그림자가 발에 붙어 있고 땅 위에 납작하게 누웠는지 확인합니다.", dp(_P14.mannequin() + [_hz14], INK, 2) + dp(_shadow14, GOOD, 3)
         + dots([_P14.j["l_ankle"], _P14.j["r_ankle"]]) + check_at(980, 60)),
    ],
    "mistake": ("흔한 실수: 그림자를 발에서 떨어뜨리고 광원 쪽으로 드리워 인물이 공중에 떠 있는 예",
                dp(_P14.mannequin() + [_hz14], GUIDE, 2) + dp([R1([(x, y + 70) for x, y in pl]) for pl in _cast(_P14, _ground14, -0.45, 0.1)], WRONG, 2) + cross_at(980, 60)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "빛이 왼쪽 위에서 옵니다. 회색 인물이 오른쪽 땅에 드리우는 그림자(인물의 각 부분이 땅에 눕는 모양)를 그으세요. 표시된 점은 발입니다. " + LINE_NOTE,
        "spec": spec(_shadow14, _P14.mannequin() + [_hz14], tol=26.0, key_points=[_P14.j["l_ankle"], _P14.j["r_ankle"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 빛이 오른쪽 위에서 오는 인물의 땅 그림자를 그리세요. 그림자는 왼쪽으로 눕습니다. " + LINE_NOTE,
        "spec": spec(_shadow14i, _P14i.mannequin(), tol=28.0),
    },
    "demo": ["{n}"],
}

# ============================================================================================= A03-15 실사 인물 완성작
_h15 = H.Head(540, 440, 150, yaw=-28)
_L15 = light(25, 40, 0.5)
_g15 = [_h15.center_line(), _h15.brow_line(), iso_line(_h15, _L15, 0.0), nose_shadow(_h15, _L15)]
LESSONS["A03-15"] = {
    "summary": "측정 → 구조 → 큰 명암 덩어리 → 면과 경계 → 이목구비 묘사 → 색조와 마무리 순서로 실사 인물 한 점을 완성합니다. 각 단계에서 실눈으로 큰 덩어리를 다시 확인합니다.",
    "skill": "측정에서 마무리까지 순서를 지켜 실사 인물화 한 점을 완성하는 능력",
    "minutes": 60,
    "theory": (
        "### 실사 인물 한 점을 끝까지\n"
        "이 트랙의 순서를 지키면 어느 단계에서 틀렸는지 찾을 수 있습니다.\n\n"
        "**1. 측정(A03-01)**: 다림줄, 측정 삼각형, 머리 단위.\n\n"
        "**2. 구조(H03)**: 공 → 중심선·눈썹선 → 삼등분. 돌아간 각도와 먼 쪽 윤곽(A03-12).\n\n"
        "**3. 큰 명암(A03-02)**: 광원을 하나로 정하고 빛과 그림자 두 덩어리로. 코 그림자.\n\n"
        "**4. 면과 경계(A03-03, 08)**: 면이 꺾이는 곳에서 밝기를 바꾸고, 중간톤 띠로 부드럽게.\n\n"
        "**5. 이목구비(A03-04~07)**: 눈꺼풀 두께, 코의 면, 입술의 방향, 귀의 지형. 윤곽선이 아니라 면으로.\n\n"
        "**6. 색과 마무리(A03-09, 10, 14)**: 세 색 구역, 머리카락 덩어리, 배경과 같은 빛.\n\n"
        "**점검**: 한 단계를 마칠 때마다 그림을 작게 줄이거나(앱 확대·축소), 좌우 반전, 실눈으로 큰 덩어리가 대상과 같은지 봅니다.\n\n"
        "**평가 안내**: 가이드 실습은 주어진 머리의 구조선과 명암 경계를 자동 평가합니다. 자신의 인물화(독립 실습)는 체크리스트로 점검합니다."
    ),
    "why": "실사 인물화 한 점을 끝까지 완성해 보면 관찰과 구조와 명암이 하나로 연결됩니다. 이후의 모든 인물 그림의 기준이 됩니다.",
    "review": "완성한 인물화와 참고 사진을 나란히 놓고 작게 줄여 비교해, 가장 다른 곳 한 군데를 고쳐 보세요.",
    "steps": [
        ("1단계: 왼쪽으로 돈 머리의 공, 중심선, 눈썹선으로 구조를 잡습니다.", dp(_h15.construction(), GUIDE, 2) + dp(_g15[:2], GOOD, 4)),
        ("2단계: 빛이 오른쪽 위에서 올 때의 명암 경계로 큰 덩어리를 나눕니다.", dp(_h15.construction() + _g15[:2], GUIDE, 2) + dp([_g15[2]], GOOD, 4)),
        ("3단계: 코 그림자와 이목구비를 올려 얼굴을 완성합니다.",
         dp(_h15.construction() + _g15[:3], INK, 2) + dp([_g15[3]], GOOD, 4) + dp([*_h15.eye(-1)[:2], *_h15.eye(1)[:2], _h15.mouth_line()], INK, 2) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 구조와 큰 명암 없이 눈부터 정밀하게 묘사해, 눈은 사실적인데 얼굴 전체가 평평하고 기울어진 예",
                dp([_h15.sphere()], GUIDE, 2) + dp([offset(pl, -40, -30) for pl in [*_h15.eye(-1)[:3], *_h15.eye(1)[:3]]], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "왼쪽으로 돈 회색 머리에 중심선, 눈썹선, 명암 경계(빛이 오른쪽 위에서 옴), 코 그림자 선을 그으세요. " + LINE_NOTE,
        "spec": spec(_g15, _h15.construction(), tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "출처와 이용 조건이 확인된 사진, 또는 허락받은 가족·본인 사진으로 실사 인물화 한 점을 완성하세요. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "다림줄과 측정 삼각형으로 이목구비 위치를 확인했는가",
            "광원이 하나로 일관되고, 빛과 그림자 두 덩어리가 실눈으로도 읽히는가",
            "이목구비를 윤곽선이 아니라 면과 그림자(눈꺼풀 두께, 코 그림자, 아랫입술 그림자)로 그렸는가",
            "피부에 세 색 구역의 차이가 있고, 그림자가 회색이 아닌가",
            "작게 줄이거나 좌우 반전했을 때 대상과 닮아 보이는가",
        ]),
    },
    "demo": ["중심선", "눈썹선", "명암 경계", "코 그림자"],
}


# ---------------------------------------------------------------------------------------------- self-checks
assert ndotl(-0.6, 0.3, _L02) > ndotl(0.6, 0.3, _L02), "light from the left: the left cheek is brighter"
assert sum(x for x, _ in _term02) / len(_term02) > _h02.cx, "light from the left: the terminator lies on the right"
assert sum(x for x, _ in _ns02) / len(_ns02) > _h02.cx, "the nose shadow falls away from the light"
assert _ticks13[4][0][1] - _top13 == 4 * _HU, "the crotch is four head units below the crown"
assert all(min(x for x, _ in pl) >= min(_P14.j["l_ankle"][0], _P14.j["r_ankle"][0]) - 30 for pl in _shadow14), "the cast shadow falls away from the light, starting at the feet"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        for _seg in _lesson[_kind]["spec"].get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
