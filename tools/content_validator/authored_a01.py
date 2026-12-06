"""Authored content for track A01 (일본풍 캐릭터 일러스트).

Figures are constructed by anime2d.py (head circle → jaw → eye boxes → hair masses, heads-tall charts)
and figure2d.py (2D mannequin for poses and costumes); colour exercises are COLOR_REGIONS layouts built
from the same head. Nothing is traced from an external image. Objective exercises score lines or
painted colours that follow exactly from the shown construction (key points, rules stated in the
instructions); creative tasks (own character, own expression sheet) are rubric self-checks, as
CURRICULUM §A01 asks for consistency and intent there. Exercise space 1080x1080, diagram 800x640.
"""

import math

import anime2d as A
import authored_f06 as K
import figure2d as F
from authored_f06 import cspec, examples, layout, region, rel, rng, swatches
from authored_f06 import hue as hrange
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, arrow, cps, flat, poly, segments_of

D = K.D
R1 = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731
LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(앱이 계산한 구성선 기준). 그림의 개성이나 매력은 자동 평가하지 않습니다."
CURVE_NOTE = "자동 평가: 목표 곡선과의 편차와 곡선을 따라 그린 비율."
COLOR_NOTE = K.SCORING_NOTE
HAIR = "#B4233C"
SKIN = "#F6D5C3"


def dp(polys, color=INK, width=3, dashed=False):
    return [poly([D(p) for p in pl], color, width, dashed) for pl in polys if len(pl) >= 2]


def fill(pl, color, outline=INK, width=2):
    q = poly([D(p) for p in pl], outline, width, closed=True)
    q["fill"] = color
    return q


def dots(points, color=ACCENT, r=6):
    from curriculum_geometry import dot
    return [dot(*D(p), color, r) for p in points]


def check_at(x, y):
    return K.check(*D((x, y)))


def cross_at(x, y):
    return K.cross(*D((x, y)))


def spec_lines(target, reference, tol=22.0, key_points=None):
    s = {"targetType": "LINE_SEGMENTS", "segments": segments_of([R1(p) for p in target if len(p) >= 2]), "tolerancePx": tol,
         "reference": [flat(R1(p)) for p in reference if len(p) >= 2]}
    if key_points:
        s["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return s


def spec_curves(curves, reference, tol=30.0, key_points=None):
    s = {"targetType": "CURVE_PATH", "curves": [cps(*c) for c in curves], "tolerancePx": tol,
         "reference": [flat(R1(p)) for p in reference if len(p) >= 2]}
    if key_points:
        s["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return s


def rubric(items):
    return {"targetType": "RUBRIC_COMPOSITION", "checklistKo": items}


# ---------------------------------------------------------------------------------------------- face pieces
def eyes(h, style="round"):
    lids, irises, lashes = [], [], []
    for s in (-1, 1):
        lid, iris, lash, _ = h.eye(s, style)
        lids.append(lid)
        irises.append(iris)
        lashes.append(lash)
    return lids, irises, lashes


def face_art(h, style="round", mood="neutral", hair=True, color=INK):
    """A finished line drawing of the head, as diagram primitives."""
    lids, irises, lashes = eyes(h, style)
    out = []
    if hair:
        out += dp([h.hair_volume(), h.bangs()] + h.side_locks(), HAIR, 3)
    out += dp([h.jaw()] + h.ears() + h.neck(), color, 3)
    out += dp(lids, color, 5) + dp(irises, color, 2) + dp(lashes, color, 2)
    out += dp(h.brows(mood) + [h.mouth(mood), h.nose_mark()], color, 2)
    return out


def construction(h):
    return [h.skull(), h.center_line(), h.eye_line()]


# ============================================================================================= A01-01 캐릭터 실루엣
def _silhouette_a(cx=540, top=110, u=170):
    """A girl with twin tails and a flared coat (readable shapes: round head, two tails, triangle coat)."""
    head = A.ellipse(cx, top + 0.55 * u, 0.55 * u, 0.58 * u, 24)
    pts = []
    pts += [(cx - 0.45 * u, top + 0.75 * u), (cx - 1.0 * u, top + 0.6 * u), (cx - 1.35 * u, top + 1.2 * u), (cx - 1.2 * u, top + 2.4 * u),
            (cx - 0.95 * u, top + 1.3 * u), (cx - 0.5 * u, top + 1.15 * u)]                     # left twin tail
    pts += [(cx - 0.35 * u, top + 1.3 * u), (cx - 0.6 * u, top + 1.5 * u), (cx - 1.05 * u, top + 3.5 * u),  # coat left
            (cx - 0.35 * u, top + 3.5 * u), (cx - 0.3 * u, top + 4.8 * u), (cx - 0.05 * u, top + 4.8 * u),
            (cx, top + 3.6 * u), (cx + 0.05 * u, top + 4.8 * u), (cx + 0.3 * u, top + 4.8 * u), (cx + 0.35 * u, top + 3.5 * u),
            (cx + 1.05 * u, top + 3.5 * u), (cx + 0.6 * u, top + 1.5 * u), (cx + 0.35 * u, top + 1.3 * u)]
    pts += [(cx + 0.5 * u, top + 1.15 * u), (cx + 0.95 * u, top + 1.3 * u), (cx + 1.2 * u, top + 2.4 * u), (cx + 1.35 * u, top + 1.2 * u),
            (cx + 1.0 * u, top + 0.6 * u), (cx + 0.45 * u, top + 0.75 * u)]                    # right twin tail
    top_arc = [(cx + 0.55 * u * math.cos(math.radians(a)), top + 0.55 * u - 0.58 * u * math.sin(math.radians(a))) for a in range(20, 161, 10)]
    return pts + top_arc + [pts[0]]


def _silhouette_b(cx, top, u, kind):
    """Small silhouettes for shape-language diagrams: circle (friendly), square (sturdy), triangle (sharp)."""
    if kind == "circle":
        return [A.ellipse(cx, top + 0.5 * u, 0.5 * u, 0.5 * u, 20), A.ellipse(cx, top + 1.8 * u, 0.8 * u, 0.85 * u, 24)]
    if kind == "square":
        return [[(cx - 0.45 * u, top), (cx + 0.45 * u, top), (cx + 0.45 * u, top + 0.9 * u), (cx - 0.45 * u, top + 0.9 * u), (cx - 0.45 * u, top)],
                [(cx - 0.9 * u, top + 1.0 * u), (cx + 0.9 * u, top + 1.0 * u), (cx + 0.8 * u, top + 2.7 * u), (cx - 0.8 * u, top + 2.7 * u), (cx - 0.9 * u, top + 1.0 * u)]]
    return [[(cx, top - 0.5 * u), (cx + 0.5 * u, top + 0.9 * u), (cx - 0.5 * u, top + 0.9 * u), (cx, top - 0.5 * u)],
            [(cx, top + 0.95 * u), (cx + 0.85 * u, top + 2.7 * u), (cx - 0.85 * u, top + 2.7 * u), (cx, top + 0.95 * u)]]


_sil = _silhouette_a()
_sil_region = [region("sil", "실루엣", _sil[:-1], "#1E1B2E", lightness=rng(0.0, 0.3))]
_sil_i = [region("tri", "날카로운 캐릭터", [(300, 140), (470, 900), (130, 900)], "#20202A", lightness=rng(0.0, 0.3)),
          region("sq", "든든한 캐릭터", [(620, 260), (960, 260), (960, 900), (620, 900)], "#20202A", lightness=rng(0.0, 0.3))]

LESSONS = {}
LESSONS["A01-01"] = {
    "summary": "캐릭터를 까맣게 칠해도 누구인지 알아볼 수 있어야 합니다. 머리 모양·소품·옷의 큰 외곽(실루엣)으로 캐릭터를 먼저 설계합니다.",
    "skill": "캐릭터의 특징이 드러나는 실루엣을 큰 도형으로 설계하고 검게 칠해 가독성을 확인하는 능력",
    "minutes": 15,
    "theory": (
        "### 실루엣 — 까맣게 칠해도 읽히는가\n"
        "게임·애니메이션 캐릭터는 작게 보이거나 빠르게 움직여도 알아볼 수 있어야 합니다. 그래서 디자이너는 세부보다 **외곽 실루엣**을 먼저 정합니다.\n\n"
        "**도형 언어**\n"
        "- **원**: 둥근 머리·통통한 몸 → 친근함, 귀여움.\n"
        "- **사각형**: 넓은 어깨·각진 몸 → 든든함, 힘, 고집.\n"
        "- **삼각형**: 뾰족한 머리카락·좁은 허리·넓게 퍼지는 망토 → 날카로움, 속도, 위험.\n\n"
        "**특징 부위를 밖으로**: 트윈테일, 큰 모자, 망토 자락, 무기처럼 캐릭터를 상징하는 부위를 몸 바깥으로 뻗게 하면 실루엣만으로 구별됩니다. 팔을 몸에 붙이면 덩어리가 하나로 뭉쳐 읽히지 않습니다.\n\n"
        "**점검 방법**: 캐릭터 레이어를 잠그고 검은색으로 채워 봅니다. 다른 캐릭터와 나란히 놓고 3초 안에 구별되는가?"
    ),
    "why": "실루엣이 강한 캐릭터는 썸네일·게임 화면·군중 속에서도 눈에 띕니다. 이후 얼굴과 의상 디자인은 이 큰 외곽 안에서 정리합니다.",
    "review": "좋아하는 캐릭터 세 명의 그림을 흑백 실루엣으로만 따라 그려 보세요. 무엇이 그 캐릭터를 알아보게 하는지 한 줄씩 적어 봅니다.",
    "steps": [
        ("1단계: 성격에 맞는 큰 도형을 고릅니다 — 원(친근), 사각(든든), 삼각(날카로움).",
         dp(_silhouette_b(250, 260, 150, "circle"), GOOD, 3) + dp(_silhouette_b(540, 260, 150, "square"), GOOD, 3) + dp(_silhouette_b(830, 260, 150, "triangle"), GOOD, 3)),
        ("2단계: 트윈테일·코트 자락처럼 캐릭터를 상징하는 부위를 몸 바깥으로 뻗게 그립니다.", dp([_sil], GOOD, 3)),
        ("3단계: 실루엣을 검게 칠해 무엇인지 읽히는지 확인합니다.", [fill(_sil, "#1E1B2E")] + check_at(900, 200)),
    ],
    "mistake": ("흔한 실수: 머리카락과 팔을 몸에 붙여 실루엣이 한 덩어리 감자 모양이 되어 누구인지 읽히지 않는 예",
                [fill(A.ellipse(540, 560, 260, 420, 40), "#1E1B2E")] + cross_at(900, 200)),
    "G": {
        "policy": "OBJECTIVE",
        "instructions": "회색 외곽선은 트윈테일과 퍼지는 코트를 가진 캐릭터의 실루엣입니다. 외곽선 안을 어두운 색(남색·검정 계열)으로 빈틈없이 채워 실루엣이 읽히는지 확인하세요. " + COLOR_NOTE,
        "spec": cspec(_sil_region, palette=["#1E1B2E", "#9CA3AF", "#F6D5C3"], brush=46),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 두 캐릭터의 기본 도형 실루엣을 어둡게 칠하세요. 왼쪽 삼각형은 날카로운 캐릭터, 오른쪽 사각형은 든든한 캐릭터의 몸입니다. 칠한 뒤 두 실루엣이 성격을 말하는지 생각해 보세요. " + COLOR_NOTE,
        "spec": cspec(_sil_i, free=True, brush=46),
    },
    "demo": ["실루엣 칠하기"],
}

# ============================================================================================= A01-02 데포르메 비례
_b2 = A.body_chart(540, 150, 380, 2)
_b3 = A.body_chart(540, 120, 280, 3)
_b5 = A.body_chart(0, 0, 1, 5)


def _chart_lines(b):
    return [b["head"], b["torso"]] + b["legs"]


def _chart_diag(cx, top, unit, heads, color=GOOD, half=None):
    b = A.body_chart(cx, top, unit, heads)
    half = half or 1.1 * unit
    return dp([b["head"], b["torso"]] + b["legs"] + b["arms"], color, 3) + dp(A.ruler(cx - half, cx + half, b["ticks"]), GUIDE, 1, True)


LESSONS["A01-02"] = {
    "summary": "SD(데포르메) 캐릭터는 머리를 크게, 몸을 짧게 줄인 비례입니다. 머리 하나를 단위로 2등신·3등신·5등신의 몸 길이를 정확히 나눕니다.",
    "skill": "머리 길이를 단위로 2·3등신 데포르메 비례의 머리·몸통·다리 위치를 나누는 능력",
    "minutes": 15,
    "theory": (
        "### 데포르메 — 머리를 단위로 몸을 줄인다\n"
        "**등신**은 키가 머리 길이(정수리~턱)의 몇 배인지입니다. 실제 성인은 약 7~7.5등신, 일반 애니메이션 캐릭터는 6.5~8등신입니다.\n\n"
        "**데포르메 비례(이 강의의 기준)**\n"
        "- **2등신**: 머리 1칸, 몸 1칸. 몸통은 목이 거의 없이 턱 바로 밑에서 1.55칸까지, 다리는 나머지 0.45칸. 어깨 폭은 머리 폭보다 좁습니다(머리 폭 1칸, 어깨 0.72칸).\n"
        "- **3등신**: 머리 1칸, 몸통 1칸(1.05~2칸, 어깨 폭 0.9칸, 엉덩이 0.72칸), 다리 1칸.\n"
        "- **5등신**: 가랑이가 2.6칸, 어깨 폭 약 1.35칸. 아동·작은 체구의 캐릭터.\n\n"
        "**줄일 때 남기는 것**: 손발은 작은 덩어리로 단순화하고, 눈은 더 크게, 코와 입은 점이나 짧은 선으로 줄입니다. 대신 머리 모양·소품 같은 **캐릭터의 특징은 크게** 남깁니다.\n\n"
        "**그리는 순서**: 전체 키를 정하고 머리 단위로 칸을 나눕니다(가로 보조선) → 머리 타원 → 몸통 사다리꼴 → 다리 → 팔."
    ),
    "why": "SD 비례는 굿즈·이모티콘·게임 UI에서 가장 많이 쓰입니다. 등신을 단위로 재는 습관은 일반 비례 캐릭터에서도 그대로 쓰입니다.",
    "review": "같은 캐릭터를 2등신·3등신·5등신으로 나란히 그려 보세요. 머리 단위 가로선을 먼저 긋습니다.",
    "steps": [
        ("1단계: 키를 정하고 머리 길이 단위로 가로 보조선을 나눕니다(2등신 = 2칸).",
         dp(A.ruler(140, 940, A.body_chart(540, 120, 400, 2)["ticks"]), GUIDE, 2, True)),
        ("2단계: 첫 칸에 머리 타원, 둘째 칸 위쪽에 짧은 몸통 사다리꼴과 다리를 그립니다.", _chart_diag(540, 120, 400, 2)),
        ("3단계: 같은 키로 2·3·5등신을 비교합니다. 머리가 작아질수록 다리가 길어집니다.",
         _chart_diag(200, 200, 340, 2, half=170) + _chart_diag(540, 200, 680 / 3, 3, half=150) + _chart_diag(860, 200, 136, 5, half=150) + check_at(1000, 100)),
    ],
    "mistake": ("흔한 실수: 머리만 크게 그리고 몸은 일반 비례 그대로 둬 큰 머리 인형처럼 어색해진 예",
                dp([A.ellipse(540, 240, 160, 170, 30)], WRONG, 3) + dp([[(470, 410), (610, 410), (590, 760), (490, 760), (470, 410)],
                                                                    [(510, 760), (500, 1040)], [(570, 760), (580, 1040)]], WRONG, 3) + cross_at(900, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 가로선은 머리 길이 단위(2칸 = 2등신)입니다. 첫 칸에 머리 타원(폭 1칸), 둘째 칸에 몸통 사다리꼴(턱 밑에서 1.55칸까지, 어깨가 엉덩이보다 조금 넓게)과 두 다리를 그리세요. 점은 머리 중심·몸통 모서리·발끝입니다. " + LINE_NOTE,
        "spec": spec_lines(_chart_lines(_b2), A.ruler(160, 920, _b2["ticks"]), tol=24.0,
                           key_points=[(540, 150 + 0.5 * 380)] + _b2["torso"][:4] + [l[1] for l in _b2["legs"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 3칸 가로선 위에 3등신 캐릭터를 그리세요: 첫 칸 머리 타원(폭 약 1칸), 1.05칸에서 2칸까지 몸통 사다리꼴(어깨 폭 0.9칸, 엉덩이 폭 0.72칸), 2칸에서 3칸까지 두 다리. " + LINE_NOTE,
        "spec": spec_lines(_chart_lines(_b3), A.ruler(200, 880, _b3["ticks"]), tol=26.0),
    },
    "demo": ["머리", "몸통", "왼쪽 다리", "오른쪽 다리"],
}

# ============================================================================================= A01-03 애니메이션풍 얼굴
_h3 = A.Head(540, 420, 250)
_h3i = A.Head(600, 380, 210)


def _face_construction_target(h):
    return [h.jaw(), h.center_line(), h.eye_line(), h.mouth_mark()]


LESSONS["A01-03"] = {
    "summary": "애니메이션풍 얼굴은 원(두개골)에 좁은 턱을 붙여 만듭니다. 눈선을 원의 가운데보다 조금 아래에 두고 턱을 원 아래로 반지름의 0.3배만큼 내립니다.",
    "skill": "두개골 원에서 턱선·중심선·눈선·입선을 애니메이션풍 비례로 세우는 능력",
    "minutes": 20,
    "theory": (
        "### 원 + 턱 — 애니메이션풍 얼굴의 뼈대\n"
        "사실적인 얼굴은 눈이 머리 높이의 절반에 있고 코·입이 큽니다. 애니메이션풍 얼굴은 **눈을 크게, 조금 낮게**, 코와 입은 작게 줄이고 **턱을 좁게** 만듭니다.\n\n"
        "**이 강의의 기준(정면, 원의 반지름 R)**\n"
        "- **두개골**: 반지름 R인 원.\n"
        "- **턱 끝**: 원의 중심에서 아래로 **1.3R**(원 밑보다 0.3R 아래).\n"
        "- **얼굴 옆선**: 원의 양옆에서 수직으로 조금 내려온 뒤, 광대(중심에서 0.86R 옆, 0.6R 아래)를 지나 턱 끝으로 좁아집니다.\n"
        "- **중심선**: 정수리에서 턱 끝까지 세로선. 얼굴이 돌아가면 이 선이 함께 휩니다(3/4 얼굴).\n"
        "- **눈선**: 원 중심보다 **0.15R 아래**의 가로선. 눈의 아래 가장자리가 이 선 근처에 놓입니다.\n"
        "- **코**: 중심에서 약 0.6R 아래 짧은 표시. **입**: 0.9R 아래 짧은 선.\n"
        "- **귀**: 눈선과 코 사이 높이, 얼굴 옆.\n\n"
        "**3/4 얼굴**: 중심선을 돌아간 쪽으로 옮기고 원의 곡면을 따라 휘게 그립니다. 먼 쪽 눈은 좁아지고, 먼 쪽 볼은 광대에서 안쪽으로 꺾입니다(H03-04).\n\n"
        "**점검**: 턱이 원 밑에서 반지름의 약 1/3만 내려왔는가? 눈선이 원 중심보다 아래인가?"
    ),
    "why": "모든 애니메이션풍 캐릭터 얼굴은 이 뼈대 위에 눈·머리카락·표정을 올립니다. 뼈대가 같으면 여러 각도·표정에서도 같은 캐릭터로 보입니다.",
    "review": "원 다섯 개를 크기를 바꿔 그리고 각각 턱선·중심선·눈선·입선을 이 강의의 비율로 올려 보세요.",
    "steps": [
        ("1단계: 두개골 원과 정수리에서 턱 끝(중심에서 1.3R 아래)까지 중심선을 긋습니다.",
         dp([_h3.skull()], GUIDE, 2) + dp([_h3.center_line()], GOOD, 3) + dots([_h3.chin_pt, (_h3.cx, _h3.cy)])),
        ("2단계: 원 옆에서 광대를 지나 턱 끝으로 좁아지는 턱선, 원 중심보다 0.15R 아래의 눈선을 긋습니다.",
         dp([_h3.skull()], GUIDE, 2) + dp([_h3.center_line()], GUIDE, 2) + dp([_h3.jaw(), _h3.eye_line()], GOOD, 3)),
        ("3단계: 눈선 위에 큰 눈, 0.6R 아래 코, 0.9R 아래 입을 올려 얼굴을 완성합니다.",
         dp(construction(_h3), GUIDE, 1) + face_art(_h3, hair=False) + check_at(940, 120)),
    ],
    "mistake": ("흔한 실수: 사실적 얼굴처럼 턱을 길게 내리고 눈을 원 중심보다 위에 둬 얼굴이 길고 나이 들어 보이는 예",
                dp([_h3.skull()], GUIDE, 2) + dp([A.chain([_h3.p(-1, 0)], A.qbez(_h3.p(-1, 0.3), _h3.p(-0.7, 1.8), _h3.p(0, 1.85), 8),
                                                          A.qbez(_h3.p(0, 1.85), _h3.p(0.7, 1.8), _h3.p(1, 0.3), 8), [_h3.p(1, 0)]),
                                                  [_h3.p(-1, -0.25), _h3.p(1, -0.25)]], WRONG, 3) + cross_at(940, 120)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 원은 두개골입니다. 표시된 점(정수리·턱 끝·광대·눈선 양끝·입선 양끝)을 이어 턱선(원 옆 → 광대 → 턱 끝 → 반대쪽), 중심선, 눈선, 입선을 그리세요. " + LINE_NOTE,
        "spec": spec_lines(_face_construction_target(_h3), [_h3.skull()], tol=22.0,
                           key_points=[_h3.crown, _h3.chin_pt, _h3.p(-0.86, 0.6), _h3.p(0.86, 0.6)] + _h3.eye_line() + _h3.mouth_mark()),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 다른 크기의 두개골 원에 같은 비율로 턱선·중심선·눈선(원 중심보다 반지름의 0.15배 아래)·입선(0.9배 아래)을 그리세요. 턱 끝은 원 중심에서 반지름의 1.3배 아래입니다. " + LINE_NOTE,
        "spec": spec_lines(_face_construction_target(_h3i), [_h3i.skull()], tol=24.0),
    },
    "demo": ["턱선", "중심선", "눈선", "입선"],
}

# ============================================================================================= A01-04 눈 스타일 변형
_eh = A.Head(540, 420, 520)  # a big head so the eye boxes fill the canvas


def _eye_target(h, style):
    lids, irises, _ = eyes(h, style)
    return lids + irises


def _eye_boxes(h):
    out = []
    for s in (-1, 1):
        x0, y0, x1, y1 = h.eye_box(s)
        out.append([(x0, y0), (x1, y0), (x1, y1), (x0, y1), (x0, y0)])
    return out


def _eye_keys(h, style):
    return [k for s in (-1, 1) for k in h.eye(s, style)[3]]


_mini = [A.Head(150 + i * 260, 520, 120) for i in range(4)]
LESSONS["A01-04"] = {
    "summary": "눈은 캐릭터 성격을 가장 크게 바꾸는 부위입니다. 윗눈꺼풀 곡선의 높낮이(눈꼬리)와 홍채 크기만 바꿔 동그란 눈·올라간 눈·처진 눈·가는 눈을 그립니다.",
    "skill": "눈 상자 안에서 윗눈꺼풀 곡선과 홍채 타원으로 눈 스타일을 의도대로 바꾸는 능력",
    "minutes": 20,
    "theory": (
        "### 눈 — 윗눈꺼풀과 홍채\n"
        "애니메이션풍 눈은 **두꺼운 윗눈꺼풀 선**, **세로로 긴 홍채 타원**, 짧은 아랫속눈썹으로 단순화합니다. 눈 하나를 **눈 상자**(폭 약 반지름의 반, 두 눈 사이는 눈 하나 폭)에 넣고 그립니다.\n\n"
        "**눈꺼풀 곡선 = 눈머리 → 꼭대기 → 눈꼬리**\n"
        "- **동그란 눈**(기본, 순함): 눈머리와 눈꼬리가 상자 높이의 약 60% 지점, 꼭대기는 상자 위쪽 가운데보다 눈머리 쪽.\n"
        "- **올라간 눈(츠리메)**: 눈꼬리를 상자 위 20% 높이까지 올림 → 강함·도도함. 꼭대기도 눈꼬리 쪽으로.\n"
        "- **처진 눈(타레메)**: 눈꼬리를 상자 아래 80% 높이로 내림 → 온화함·졸림.\n"
        "- **가는 눈**: 꼭대기를 낮춰 눈꺼풀을 납작하게, 홍채도 작게 → 냉정함·여유.\n\n"
        "**홍채**: 상자 가운데에 세로로 긴 타원. 위쪽은 눈꺼풀에 살짝 가려집니다. 홍채가 클수록 어려 보이고, 작을수록 날카롭습니다.\n\n"
        "**대칭**: 정면에서 두 눈은 중심선을 기준으로 거울처럼 같습니다. 한쪽만 고치면 짝눈이 됩니다."
    ),
    "why": "같은 얼굴도 눈꼬리 높이 하나로 다른 성격이 됩니다. 눈 스타일을 의도대로 고를 수 있어야 캐릭터를 설계할 수 있습니다.",
    "review": "같은 얼굴 틀에 네 가지 눈 스타일을 그리고 각 얼굴에 어울리는 성격을 한 단어로 붙여 보세요.",
    "steps": [
        ("1단계: 눈선 위에 눈 상자 두 개를 놓습니다. 두 눈 사이는 눈 하나 폭입니다.", dp(_eye_boxes(_eh), GUIDE, 2) + dp([[(_eh.cx, _eh.eye_y - 0.5 * _eh.R), (_eh.cx, _eh.eye_y + 0.25 * _eh.R)]], GUIDE, 1, True)),
        ("2단계: 눈머리 → 꼭대기 → 눈꼬리로 두꺼운 윗눈꺼풀을, 그 아래 세로로 긴 홍채를 그립니다.",
         dp(_eye_boxes(_eh), GUIDE, 1) + dp(eyes(_eh)[0], GOOD, 6) + dp(eyes(_eh)[1], GOOD, 3) + dots(_eye_keys(_eh, "round"))),
        ("3단계: 눈꼬리 높이만 바꿔 동그란·올라간·처진·가는 눈을 비교합니다.",
         [p for i, st in enumerate(["round", "tsurime", "tareme", "narrow"]) for p in dp([_mini[i].jaw()], GUIDE, 2) + dp(eyes(_mini[i], st)[0], INK, 4) + dp(eyes(_mini[i], st)[1], INK, 2)]),
    ],
    "mistake": ("흔한 실수: 두 눈의 눈꼬리 높이가 달라(한쪽은 올라가고 한쪽은 처짐) 정면 얼굴이 짝눈으로 보이는 예",
                dp(_eye_boxes(_eh), GUIDE, 1) + dp([eyes(_eh, "tsurime")[0][0], eyes(_eh, "tareme")[0][1]], WRONG, 6) + cross_at(940, 900)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상자 두 개는 눈 상자입니다. 각 상자에 동그란 눈을 그리세요: 표시된 눈머리에서 상자 위쪽을 지나 눈꼬리까지 이어지는 윗눈꺼풀 곡선, 상자 가운데의 세로로 긴 홍채 타원. " + LINE_NOTE,
        "spec": spec_lines(_eye_target(_eh, "round"), _eye_boxes(_eh), tol=22.0, key_points=_eye_keys(_eh, "round")),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 상자에 올라간 눈(츠리메)을 그리세요: 눈머리는 상자 높이의 약 70% 지점, 눈꼬리는 상자 위 20% 지점까지 올리고, 꼭대기는 눈꼬리 쪽에 둡니다. 홍채는 동그란 눈보다 조금 작게. " + LINE_NOTE,
        "spec": spec_lines(_eye_target(_eh, "tsurime"), _eye_boxes(_eh), tol=24.0),
    },
    "demo": ["왼쪽 눈꺼풀", "오른쪽 눈꺼풀", "왼쪽 홍채", "오른쪽 홍채"],
}

# ============================================================================================= A01-05 헤어 디자인
_hh = A.Head(540, 470, 270)


def _face_ref(h):
    lids, irises, _ = eyes(h)
    return [h.skull(), h.jaw()] + lids + irises + [h.mouth_mark()]


def _side_part_target(h):
    return [h.hair_volume(1.16), h.side_part_bangs()] + h.side_locks(1.6)


LESSONS["A01-05"] = {
    "summary": "머리카락은 한 올씩이 아니라 덩어리로 그립니다. 두개골보다 바깥에 볼륨선을 잡고, 가르마에서 퍼지는 앞머리 덩어리와 옆머리를 얹습니다.",
    "skill": "두개골 바깥의 볼륨선과 가르마에서 퍼지는 앞머리·옆머리 덩어리로 헤어스타일을 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 머리카락 = 두개골 위의 덩어리\n"
        "**1. 볼륨선**: 머리카락은 두께가 있습니다. 두개골 원보다 **반지름의 10~15% 바깥**에 머리 전체의 외곽선을 그립니다. 두개골에 딱 붙여 그리면 머리가 작아지고 납작해 보입니다.\n\n"
        "**2. 가르마와 흐름**: 모든 머리카락은 **가르마(또는 정수리)에서 출발**해 바깥으로 흐릅니다. 가르마 위치를 먼저 정하고, 앞머리 덩어리들이 그곳에서 부채꼴로 퍼지게 합니다.\n\n"
        "**3. 앞머리 덩어리**: 앞머리는 끝이 뾰족한 덩어리 3~5개로 나눕니다. 덩어리 크기를 다르게 하고(큰 것-작은 것-중간), 끝은 눈썹 높이 근처에서 멈춰 눈을 가리지 않게 합니다.\n\n"
        "**4. 옆머리·뒷머리**: 귀 앞을 지나 턱선 근처까지 내려오는 옆머리, 어깨 뒤로 떨어지는 뒷머리를 얹습니다. 옆머리는 얼굴 옆선보다 바깥에서 시작합니다.\n\n"
        "**5. 디테일은 마지막에**: 몇 가닥의 삐침 머리, 덩어리 안쪽의 흐름선은 큰 덩어리가 정해진 뒤에만 넣습니다."
    ),
    "why": "헤어스타일은 실루엣과 함께 캐릭터를 알아보게 하는 가장 큰 특징입니다. 덩어리로 설계하면 각도가 바뀌어도 같은 머리 모양을 유지할 수 있습니다.",
    "review": "같은 얼굴에 가르마 위치만 바꾼 앞머리 세 가지(가운데·옆·뒤로 넘김)를 덩어리로 그려 보세요.",
    "steps": [
        ("1단계: 두개골 원보다 조금 바깥에 머리 전체의 볼륨선을 잡습니다.", dp(_face_ref(_hh), GUIDE, 2) + dp([_hh.hair_volume()], GOOD, 4)),
        ("2단계: 가르마에서 퍼지는 뾰족한 앞머리 덩어리를 크기를 달리해 얹습니다. 끝은 눈썹 높이에서 멈춥니다.",
         dp(_face_ref(_hh), GUIDE, 2) + dp([_hh.hair_volume()], INK, 3) + dp([_hh.bangs()], GOOD, 4) + dots([_hh.p(0.15, -0.58)] + _hh.bang_tips())),
        ("3단계: 얼굴 옆선 바깥에서 옆머리를 내려 헤어스타일을 완성합니다.", face_art(_hh) + check_at(960, 100)),
    ],
    "mistake": ("흔한 실수: 머리카락을 두개골 원에 딱 붙여 그리고 같은 크기의 가닥을 빽빽하게 늘어놓아 머리가 작고 납작한 예",
                dp([_hh.jaw()], GUIDE, 2) + dp([_hh.skull()] + [[_hh.p(-0.9 + i * 0.12, -0.45 + 0.1 * math.sin(i)), _hh.p(-0.86 + i * 0.12, -0.2)] for i in range(15)], WRONG, 3) + cross_at(960, 100)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 얼굴에 머리카락을 그리세요: (1) 두개골 원보다 조금 바깥을 지나는 볼륨선(관자놀이에서 정수리를 넘어 반대쪽 관자놀이까지), (2) 가르마 점에서 퍼지는 앞머리 덩어리 3개(표시된 끝점까지 뾰족하게), (3) 양쪽 옆머리(얼굴 옆선 바깥에서 턱 높이까지). " + LINE_NOTE,
        "spec": spec_lines([_hh.hair_volume(), _hh.bangs()] + _hh.side_locks(), _face_ref(_hh), tol=26.0,
                           key_points=[_hh.p(0.15, -0.58)] + _hh.bang_tips() + [s[-1] for s in _hh.side_locks()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 얼굴에 옆 가르마 헤어를 그리세요: 볼륨선은 두개골보다 반지름의 약 16% 바깥, 가르마는 정수리 오른쪽(화면 기준)에 두고 그곳에서 왼쪽 관자놀이까지 크게 쓸어내리는 앞머리 한 덩어리, 옆머리는 턱보다 길게 쇄골 높이까지 내립니다. " + LINE_NOTE,
        "spec": spec_lines(_side_part_target(_hh), _face_ref(_hh), tol=30.0),
    },
    "demo": ["볼륨선", "앞머리", "왼쪽 옆머리", "오른쪽 옆머리"],
}

# ============================================================================================= A01-06 표정 시트
_MOODS = [("joy", "기쁨"), ("angry", "화남"), ("sad", "슬픔"), ("surprised", "놀람")]
_xh = [A.Head(290 + (i % 2) * 500, 250 + (i // 2) * 500, 150) for i in range(4)]


def _expr_ref(h):
    lids, irises, _ = eyes(h)
    return [h.jaw()] + lids + irises


def _expr_target(h, mood):
    return h.brows(mood) + [h.mouth(mood)]


_xi = [A.Head(290 + (i % 2) * 500, 250 + (i // 2) * 500, 150) for i in range(4)]
LESSONS["A01-06"] = {
    "summary": "표정은 눈썹과 입이 대부분을 만듭니다. 눈썹 안쪽 끝의 높낮이와 입 모양만으로 기쁨·화남·슬픔·놀람을 구별되게 그립니다.",
    "skill": "눈썹 기울기와 입 모양의 조합으로 기본 감정이 구별되는 표정 시트를 만드는 능력",
    "minutes": 20,
    "theory": (
        "### 표정 — 눈썹과 입\n"
        "표정 시트는 같은 캐릭터의 감정을 한 장에 모은 설정 자료입니다. 얼굴 틀(턱·눈 위치)은 그대로 두고 **눈썹과 입**만 바꿔도 감정의 대부분이 전달됩니다.\n\n"
        "| 감정 | 눈썹 | 입 |\n|---|---|---|\n"
        "| 기쁨 | 부드럽게 아치, 살짝 올라감 | 크게 벌린 U자(윗선은 곧게) |\n"
        "| 화남 | **안쪽 끝이 내려감**(눈 쪽으로) | 넓게 처진 ∩자 |\n"
        "| 슬픔 | **안쪽 끝이 올라감**, 바깥이 처짐 | 작은 ∩자 |\n"
        "| 놀람 | 높이 올라간 큰 아치 | 작은 세로 타원(오) |\n\n"
        "**핵심은 눈썹 안쪽 끝**: 화남과 슬픔은 눈썹 기울기가 정반대입니다. 안쪽이 내려가면 공격적, 올라가면 약해 보입니다.\n\n"
        "**강도 조절**: 같은 감정도 입 크기와 눈썹 기울기로 약하게~강하게 조절합니다. 눈 모양(감은 눈 ∩, 커진 눈)과 볼 홍조·땀방울 같은 기호는 강도를 더합니다.\n\n"
        "**일관성**: 감정이 바뀌어도 눈 크기·머리 모양·얼굴 비율은 같아야 같은 캐릭터로 보입니다."
    ),
    "why": "표정 시트는 애니메이션·웹툰·게임 스탠딩 일러스트 제작의 기본 자료입니다. 감정이 정확히 읽히면 대사 없이도 장면이 전달됩니다.",
    "review": "거울을 보고 네 감정을 지어 보며 눈썹 안쪽 끝이 어디로 움직이는지 관찰하고 메모해 보세요.",
    "steps": [
        ("1단계: 같은 얼굴 틀(턱·눈) 네 개를 나란히 둡니다. 틀은 바꾸지 않습니다.", [p for h in _xh for p in dp(_expr_ref(h), GUIDE, 2)]),
        ("2단계: 눈썹 안쪽 끝의 높낮이로 감정의 방향을 정합니다(화남은 내려감, 슬픔은 올라감).",
         [p for h, (m, _) in zip(_xh, _MOODS) for p in dp(_expr_ref(h), GUIDE, 2) + dp(h.brows(m), GOOD, 4)]),
        ("3단계: 입 모양을 더해 기쁨·화남·슬픔·놀람을 완성합니다.",
         [p for h, (m, _) in zip(_xh, _MOODS) for p in dp(_expr_ref(h), INK, 2) + dp(_expr_target(h, m), GOOD, 4)] + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 화남과 슬픔에 같은 눈썹(안쪽이 내려감)을 써서 슬픈 얼굴이 화난 얼굴로 읽히는 예",
                [p for h in _xh[1:3] for p in dp(_expr_ref(h), GUIDE, 2) + dp(h.brows("angry"), WRONG, 4)] + dp([_xh[1].mouth("angry"), _xh[2].mouth("sad")], INK, 3) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 얼굴 네 개(왼쪽 위부터 기쁨·화남·슬픔·놀람)에 눈썹 두 개와 입을 그리세요. 기쁨: 부드러운 아치 + U자 입, 화남: 안쪽 끝이 내려간 눈썹 + 넓은 ∩ 입, 슬픔: 안쪽 끝이 올라간 눈썹 + 작은 ∩ 입, 놀람: 높은 아치 + 작은 세로 타원 입. 점은 눈썹 양끝입니다. " + LINE_NOTE,
        "spec": spec_lines([p for h, (m, _) in zip(_xh, _MOODS) for p in _expr_target(h, m)], [p for h in _xh for p in _expr_ref(h)], tol=22.0,
                           key_points=[pt for h, (m, _) in zip(_xh, _MOODS) for b in h.brows(m) for pt in (b[0], b[-1])]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자기 캐릭터(또는 A01-03~05에서 만든 얼굴)로 표정 시트를 만드세요: 기본·기쁨·화남·슬픔·놀람·부끄러움 6칸. 같은 얼굴 틀을 복사해 눈썹·입·눈만 바꿉니다. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "여섯 칸의 얼굴 틀(턱선·눈 위치·머리 모양)이 모두 같아 같은 캐릭터로 보이는가",
            "화남은 눈썹 안쪽 끝이 내려가고 슬픔은 올라가 두 감정이 구별되는가",
            "기쁨·놀람의 입 모양이 서로 다르게(U자와 작은 세로 타원) 읽히는가",
            "부끄러움을 홍조·시선 회피 같은 기호로 다른 감정과 구별했는가",
            "다른 사람에게 보여 줬을 때 감정 이름을 맞히는가(6개 중 5개 이상)",
        ]),
    },
    "demo": ["{n}"],
}

# ============================================================================================= A01-07 포즈 변형
SHY = F.Pose((540, 560), 104, pelvis_tilt=-5, spine=(184, 178, 172), shoulder_tilt=4, neck=168,
             l_arm=(-6, -40), r_arm=(6, 40), l_leg=(-2, 10, 90), r_leg=(2, -10, -90))
PROUD = F.Pose((540, 560), 104, pelvis_tilt=8, spine=(176, 182, 186), shoulder_tilt=-8, neck=186,
               l_arm=(50, -60), r_arm=(-150, -170), l_leg=(-16, 4, 85), r_leg=(14, 6, -95))
WAVE = F.Pose((540, 560), 104, pelvis_tilt=-7, spine=(186, 178, 174), shoulder_tilt=7, neck=174,
              l_arm=(10, 20), r_arm=(-150, -120), l_leg=(-10, -6, 95), r_leg=(10, -20, -90))
_gs = F.fit_cubic([SHY.j[n] for n in ("head_top", "head", "neck", "chest", "pelvis", "l_knee", "l_ankle")])
_gp = F.fit_cubic([PROUD.j[n] for n in ("head_top", "head", "neck", "chest", "pelvis", "r_knee", "r_ankle")])
_gw = F.fit_cubic([WAVE.j[n] for n in ("r_hand", "r_wrist", "r_elbow", "r_shoulder", "chest", "pelvis", "l_knee", "l_ankle")])

LESSONS["A01-07"] = {
    "summary": "같은 캐릭터라도 포즈가 성격을 말합니다. 동세선 하나로 수줍음(안으로 웅크림)과 자신감(몸을 펴고 넓게)을 먼저 정하고 그 위에 몸을 올립니다.",
    "skill": "캐릭터의 성격·감정에 맞는 동세선을 골라 포즈를 변형하는 능력",
    "minutes": 20,
    "theory": (
        "### 포즈 — 성격을 몸으로\n"
        "H01에서 배운 동세선·세 덩어리·골반과 어깨 기울기를 캐릭터 연기에 씁니다. 포즈를 정할 때는 **이 캐릭터가 지금 어떤 기분인가**부터 묻습니다.\n\n"
        "**열린 포즈 / 닫힌 포즈**\n"
        "- **닫힌 포즈**(수줍음·불안·추위): 몸을 안으로 모읍니다. 어깨가 올라가고, 팔이 몸 앞에 붙고, 무릎이 안쪽으로 모이며 고개를 숙입니다. 동세선은 짧고 **앞으로 굽은 C자**.\n"
        "- **열린 포즈**(자신감·기쁨·도발): 몸을 펴고 공간을 넓게 씁니다. 가슴을 내밀고, 다리를 벌려 서고, 팔이 몸에서 멀어집니다. 동세선은 길고 **S자 또는 뒤로 젖힌 C자**.\n\n"
        "**과장**: 애니메이션풍 포즈는 실제보다 기울기를 더 크게 줍니다. 골반과 어깨의 반대 기울기(콘트라포스토)를 강하게 하면 생기가 생깁니다.\n\n"
        "**손은 감정의 확성기**: 손을 흔들거나 허리에 짚거나 입가에 대는 동작이 감정을 분명하게 만듭니다. 그때 동세선은 손끝에서 시작합니다(H01-01).\n\n"
        "**같은 캐릭터 유지**: 포즈가 바뀌어도 비례(등신)·머리 모양·의상은 그대로입니다."
    ),
    "why": "스탠딩 일러스트·캐릭터 시트·만화 컷에서 포즈는 대사보다 먼저 성격을 전달합니다.",
    "review": "한 캐릭터를 수줍은 포즈·자신감 있는 포즈·인사하는 포즈로 30초씩 동세선만 그려 보세요.",
    "steps": [
        ("1단계: 감정을 정하고 동세선을 고릅니다. 수줍음은 짧게 앞으로 굽은 선.", dp(SHY.mannequin(), GUIDE, 2) + dp([F.bezier(_gs)], GOOD, 4)),
        ("2단계: 자신감은 길게 펴진 S자. 골반과 어깨의 반대 기울기를 크게 줍니다.", dp(PROUD.mannequin(), GUIDE, 2) + dp([F.bezier(_gp)], GOOD, 4)),
        ("3단계: 손으로 감정을 키웁니다. 손을 흔드는 포즈는 손끝에서 지지발까지 동세선을 잇습니다.",
         dp(WAVE.mannequin(), INK, 2) + dp([F.bezier(_gw)], GOOD, 4) + check_at(920, 160)),
    ],
    "mistake": ("흔한 실수: 감정과 관계없이 차렷 자세에 곧은 동세선을 써서 수줍음도 자신감도 읽히지 않는 예",
                dp(F.Pose((540, 560), 104).mannequin(), GUIDE, 2) + dp([[F.Pose((540, 560), 104).j["head_top"], (540, 1000)]], WRONG, 4) + cross_at(920, 160)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹은 수줍은 포즈입니다. 머리 꼭대기에서 몸통 중심을 지나 체중을 받는 발 발목까지 앞으로 굽은 동세선을 한 획으로 그으세요. 점은 시작점과 끝점입니다. " + CURVE_NOTE,
        "spec": spec_curves([_gs], SHY.mannequin(), key_points=[_gs[0], _gs[3]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손을 흔드는 회색 마네킹의 동세선을 그리세요. 힘이 손끝으로 나가므로 들어 올린 손끝에서 시작해 몸통을 지나 체중을 받는 발 발목에서 끝납니다. " + CURVE_NOTE,
        "spec": spec_curves([_gw], WAVE.mannequin()),
    },
    "demo": ["동세선"],
}

# ============================================================================================= A01-08 의상 디자인
STAND = F.Pose((540, 520), 112, pelvis_tilt=0, spine=(180, 180, 180), neck=180, l_arm=(12, 6), r_arm=(-12, -6),
               l_leg=(-4, 0, 90), r_leg=(4, 0, -90))


def _outfit(p, skirt_flare=1.45, skirt_len=0.55):
    j = p.j
    ls, rs, wl, wr = j["l_shoulder"], j["r_shoulder"], j["l_hip"], j["r_hip"]
    waist_y = j["waist"][1]
    cx = j["waist"][0]
    half_w = abs(wl[0] - wr[0]) * 0.42
    blouse = [ls, rs, (cx + (1 if rs[0] > cx else -1) * half_w, waist_y), (cx - (1 if rs[0] > cx else -1) * half_w, waist_y), ls]
    knee_y = (j["l_knee"][1] + j["r_knee"][1]) / 2
    hem_y = waist_y + (knee_y - waist_y) * (1 + skirt_len) / 1.55
    hw = abs(wl[0] - wr[0]) * 0.5 * skirt_flare
    skirt = [(cx - half_w, waist_y), (cx + half_w, waist_y), (cx + hw, hem_y), (cx - hw, hem_y), (cx - half_w, waist_y)]
    sleeves = []
    for s in "lr":
        sh, el = j[f"{s}_shoulder"], j[f"{s}_elbow"]
        mid = ((sh[0] + el[0]) / 2, (sh[1] + el[1]) / 2)
        dx, dy = el[0] - sh[0], el[1] - sh[1]
        d = math.hypot(dx, dy)
        nx, ny = -dy / d * 26, dx / d * 26
        sleeves.append([(sh[0] + nx, sh[1] + ny), (mid[0] + nx * 1.4, mid[1] + ny * 1.4), (mid[0] - nx * 1.4, mid[1] - ny * 1.4), (sh[0] - nx, sh[1] - ny)])
    collar = [[j["neck"], (cx, (j["neck"][1] + j["chest"][1]) / 2 + 20)], [(cx, (j["neck"][1] + j["chest"][1]) / 2 + 20), (ls[0] + (cx - ls[0]) * 0.35, j["neck"][1] + 10)],
              [(cx, (j["neck"][1] + j["chest"][1]) / 2 + 20), (rs[0] + (cx - rs[0]) * 0.35, j["neck"][1] + 10)]]
    return dict(blouse=blouse, skirt=skirt, sleeves=sleeves, collar=collar, hem_y=hem_y)


_o = _outfit(STAND)
_oi = _outfit(STAND, skirt_flare=1.0, skirt_len=1.25)
_o_target = [_o["blouse"], _o["skirt"]] + _o["sleeves"]
_oi_target = [_oi["blouse"], _oi["skirt"]] + _oi["sleeves"]

LESSONS["A01-08"] = {
    "summary": "옷은 몸 위에 얹는 덩어리입니다. 어깨·허리·무릎 같은 관절 위치에 맞춰 상의·치마·소매의 큰 형태를 먼저 정하고, 길이와 퍼짐으로 인상을 바꿉니다.",
    "skill": "마네킹의 관절 위치에 맞춰 상의·하의·소매의 큰 형태를 설계하고 길이·퍼짐을 의도대로 바꾸는 능력",
    "minutes": 20,
    "theory": (
        "### 의상 — 몸 위의 큰 형태\n"
        "옷을 그릴 때 주름과 장식부터 그리면 몸과 따로 놉니다. 먼저 **몸의 기준점**에 옷의 큰 형태를 맞춥니다.\n\n"
        "**기준점**\n"
        "- **어깨점**: 상의와 소매가 시작되는 곳. 어깨선이 어깨점보다 안쪽이면 옷이 작아 보입니다.\n"
        "- **허리선**: 상의 끝·치마 시작. 허리선을 올리면(하이웨이스트) 다리가 길어 보입니다.\n"
        "- **무릎·발목**: 치마·바지 길이의 기준. 무릎 위·무릎·종아리·발목 길이로 인상이 크게 달라집니다.\n\n"
        "**길이와 퍼짐이 인상을 만든다**\n"
        "- 짧고 넓게 퍼지는 A라인 치마 → 활발함·귀여움.\n"
        "- 길고 곧은 치마·코트 → 차분함·어른스러움.\n"
        "- 부푼 소매(퍼프) → 화려함·고전풍. 좁은 소매 → 활동적.\n\n"
        "**도형 언어 연결**: 의상은 실루엣(A01-01)의 대부분을 차지합니다. 삼각형(퍼지는 치마·망토), 사각형(각진 재킷), 원(부푼 소매)을 의도적으로 고릅니다.\n\n"
        "**주름은 마지막**: 큰 형태가 정해진 뒤 관절(팔꿈치·허리)과 당기는 방향에 주름을 넣습니다(A04-07)."
    ),
    "why": "의상은 캐릭터의 직업·성격·세계관을 한눈에 알려 줍니다. 몸의 기준점에 맞춰 설계해야 포즈가 바뀌어도 옷이 자연스럽게 따라옵니다.",
    "review": "같은 마네킹에 치마 길이 세 가지(무릎 위·무릎·발목)를 그려 보고 각각 어떤 성격으로 보이는지 적어 보세요.",
    "steps": [
        ("1단계: 마네킹의 어깨점·허리선·무릎 높이를 표시합니다.",
         dp(STAND.mannequin(), GUIDE, 2) + dots([STAND.j["l_shoulder"], STAND.j["r_shoulder"], STAND.j["waist"], STAND.j["l_knee"], STAND.j["r_knee"]])),
        ("2단계: 어깨점에서 허리선까지 상의, 허리선에서 퍼지는 A라인 치마를 큰 형태로 그립니다.",
         dp(STAND.mannequin(), GUIDE, 2) + dp([_o["blouse"], _o["skirt"]], GOOD, 3)),
        ("3단계: 어깨점에서 시작하는 부푼 소매와 옷깃을 더해 의상을 완성합니다.",
         dp(STAND.mannequin(), GUIDE, 1) + dp(_o_target + _o["collar"], INK, 3) + check_at(900, 150)),
    ],
    "mistake": ("흔한 실수: 상의를 어깨점보다 안쪽에서 시작하고 치마를 허리가 아닌 골반 아래에서 시작해 옷이 몸에서 떠 보이는 예",
                dp(STAND.mannequin(), GUIDE, 2) + dp([[(x * 0.7 + 540 * 0.3, y + 40) for x, y in _o["blouse"]],
                                                    [(x, y + 90) for x, y in _o["skirt"]]], WRONG, 3) + cross_at(900, 150)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹에 의상의 큰 형태를 그리세요: 양 어깨점에서 허리선까지 상의(사다리꼴), 허리선에서 무릎 위까지 넓게 퍼지는 A라인 치마, 어깨점에서 위팔 절반까지 부푼 소매 두 개. 점은 어깨점·허리 양끝·치마 끝입니다. " + LINE_NOTE,
        "spec": spec_lines(_o_target, STAND.mannequin(), tol=26.0,
                           key_points=[_o["blouse"][0], _o["blouse"][1], _o["skirt"][0], _o["skirt"][1], _o["skirt"][2], _o["skirt"][3]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 마네킹에 차분한 인상의 의상을 그리세요: 상의와 소매는 같고, 치마는 허리에서 거의 퍼지지 않고 곧게 내려가 무릎보다 한참 아래(종아리 중간)까지 오는 긴 치마입니다. " + LINE_NOTE,
        "spec": spec_lines(_oi_target, STAND.mannequin(), tol=28.0),
    },
    "demo": ["상의", "치마", "왼쪽 소매", "오른쪽 소매"],
}

# ============================================================================================= A01-09 캐릭터 선화
_lh = A.Head(540, 430, 260)
_clean9 = [_lh.jaw(), _lh.hair_volume(), _lh.bangs()]


def _rough(lines, amp=11):
    out = []
    for k, pl in enumerate(lines):
        rp = A.resample(pl, 16)
        for j, ph in enumerate((0.3, 2.1, 4.4)):
            out.append(A.jitter(rp, amp * (0.6 + 0.3 * j), ph + k, 2.5 + j * 0.7))
    return out


_b9 = A.body_chart(540, 90, 300, 3)
_clean9i = [_b9["head"], _b9["torso"]] + _b9["legs"] + _b9["arms"]

LESSONS["A01-09"] = {
    "summary": "선화는 여러 번 그은 밑그림 선 가운데 '맞는 선' 하나를 골라 깨끗한 한 줄로 정리하는 작업입니다. 외곽은 굵게, 안쪽 선은 가늘게 강약을 줍니다.",
    "skill": "거친 밑그림에서 의도한 선을 골라 한 획의 깨끗한 선화로 정리하고 선 굵기에 강약을 주는 능력",
    "minutes": 20,
    "theory": (
        "### 선화 — 밑그림에서 한 줄을 고른다\n"
        "밑그림(러프)은 여러 번 겹쳐 그은 탐색의 선입니다. 선화는 그중 **형태가 맞는 선을 골라** 한 번에 깨끗이 긋는 단계입니다.\n\n"
        "**준비**: 러프 레이어의 불투명도를 20~40%로 낮추고 그 위에 새 레이어를 만듭니다. 러프는 따라 그릴 선이 아니라 **참고**입니다.\n\n"
        "**한 획으로**: 짧게 끊어 덧칠하면 선이 털처럼 거칠어집니다. 팔 전체로 길게 긋고(F01), 안 되면 지우고 다시 긋습니다. 손떨림 보정을 올리면 긴 곡선이 매끄러워집니다.\n\n"
        "**선의 강약**\n"
        "- **외곽선**은 굵게: 캐릭터를 배경에서 분리합니다.\n"
        "- **안쪽 선**(옷 주름, 머리카락 흐름)은 가늘게.\n"
        "- **겹치는 곳·그림자 쪽**은 굵게, 빛을 받는 쪽은 가늘게 또는 끊어서.\n"
        "- 선 끝은 필압을 빼서 **가늘게 사라지게**(입·출).\n\n"
        "**만화풍과 극화풍**: 만화풍은 매끈한 외곽선과 적은 선, 극화풍은 해칭과 굵기 변화가 많은 사실적인 선입니다. 자료실의 비교 그림을 보세요.\n\n"
        "**점검**: 러프를 끄고 선화만 봤을 때 형태가 끊기거나 겹친 곳이 없는가?"
    ),
    "why": "깨끗한 선화는 채색 영역(A01-10)을 나누는 기준이 됩니다. 선이 정리되지 않으면 채색도 번지고 흐려집니다.",
    "review": "예전 낙서 한 장을 골라 러프를 흐리게 깔고 선화만 다시 그어 보세요. 외곽선과 안쪽 선의 굵기를 다르게 합니다.",
    "steps": [
        ("1단계: 러프를 흐리게 깔고, 여러 선 가운데 형태가 맞는 선을 고릅니다.", dp(_rough(_clean9), GUIDE, 2)),
        ("2단계: 고른 선을 한 획으로 길게 긋습니다. 짧게 덧칠하지 않습니다.", dp(_rough(_clean9), GUIDE, 1) + dp(_clean9, GOOD, 3)),
        ("3단계: 외곽선은 굵게, 안쪽 선은 가늘게 강약을 주고 러프를 끕니다.",
         dp([_lh.jaw(), _lh.hair_volume()], INK, 5) + dp([_lh.bangs()] + _lh.ears(), INK, 2) + dp(eyes(_lh)[0], INK, 5) + dp(eyes(_lh)[1], INK, 2) + check_at(960, 100)),
    ],
    "mistake": ("흔한 실수: 짧은 선을 여러 번 덧그어 선화가 털처럼 거칠고, 외곽선과 안쪽 선 굵기가 같아 형태가 묻히는 예",
                dp([A.jitter(A.resample(pl, 14)[i:i + 5], 6, i) for pl in _clean9 for i in range(0, len(A.resample(pl, 14)) - 4, 3)], WRONG, 2) + cross_at(960, 100)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 러프 위에 깨끗한 선화를 그으세요: 턱선 한 줄, 머리 볼륨선 한 줄, 앞머리 한 줄. 겹친 러프 선들의 가운데를 지나는 선을 골라 각각 한 획으로 긋습니다. 점은 각 선의 시작과 끝입니다. " + LINE_NOTE,
        "spec": spec_lines(_clean9, _rough(_clean9), tol=20.0, key_points=[p for pl in _clean9 for p in (pl[0], pl[-1])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 3등신 캐릭터 러프를 정리하세요: 머리 타원, 몸통, 두 다리, 두 팔을 러프 선들의 가운데를 지나는 깨끗한 선으로 긋습니다. " + LINE_NOTE,
        "spec": spec_lines(_clean9i, _rough(_clean9i, 13), tol=22.0),
    },
    "demo": ["턱선", "볼륨선", "앞머리"],
}

# ============================================================================================= colour layouts (A01-10..13)
_ch = A.Head(540, 345, 265)


def _cel_regions(h, ex):
    p = h.p
    vol = h.hair_volume()                     # right end → over the top → left end
    bangs = h.bangs()                         # left temple → right temple
    hair_base = vol + bangs                   # closes from the right temple back to the arc start
    shadow_low = [(x, y + 0.15 * h.R) for x, y in bangs]
    skin_shadow = bangs + shadow_low[::-1]
    jaw = h.jaw()
    left = [q for q in h.jaw_side(-1) if q[1] > shadow_low[0][1]]
    right = [q for q in h.jaw_side(1) if q[1] > shadow_low[-1][1]]
    skin = shadow_low + right + left[::-1][1:]
    # neck under the jaw
    nl, nr = h.cx - 0.34 * h.R, h.cx + 0.34 * h.R
    under = [q for q in jaw if nl < q[0] < nr and q[1] > h.cy + 0.9 * h.R]
    under.sort(key=lambda q: q[0])
    neck = [(nl, h.jaw_y(nl))] + under + [(nr, h.jaw_y(nr)), (nr, h.cy + 1.75 * h.R), (nl, h.cy + 1.75 * h.R)]
    lock_l = [vol[-1], p(-1.13, 0.7), p(-1.0, 1.25), p(-1.0, 0.205)]
    lock_r = [vol[0], p(1.0, 0.205), p(1.0, 1.25), p(1.13, 0.7)]
    shirt = [p(-0.34, 1.75), p(0.34, 1.75), p(1.4, 1.95), p(1.75, 2.5), p(-1.75, 2.5), p(-1.4, 1.95)]
    return dict(hair=hair_base, hair_l=lock_l, hair_r=lock_r, skin_sh=skin_shadow, skin=skin, neck=neck, shirt=shirt)


_cel = _cel_regions(_ch, None)

_CEL = dict(skin="#FBE0CF", skin_sh="#EBAA98", hair="#7782DE", hair_sh="#4C52A8", shirt="#2F3B63")


def _cel_spec(colors, free):
    c = colors
    regs = [
        region("hair", "머리카락(기본색)", _cel["hair"], c["hair"], **({"lightness": rng(0.35, 0.9)} if free else {"matchColor": c["hair"]})),
        region("hair_l", "뒷머리 왼쪽(그림자색)", _cel["hair_l"], c["hair_sh"], **({"lightness": rng(0.15, 0.75)} if free else {"matchColor": c["hair_sh"]})),
        region("hair_r", "뒷머리 오른쪽(그림자색)", _cel["hair_r"], c["hair_sh"], **({"lightness": rng(0.15, 0.75)} if free else {"matchColor": c["hair_sh"]})),
        region("skin_sh", "앞머리 그림자", _cel["skin_sh"], c["skin_sh"], hue=hrange(0, 45), **({"lightness": rng(0.6, 0.9)} if free else {"matchColor": c["skin_sh"]})),
        region("skin", "피부(기본색)", _cel["skin"], c["skin"], hue=hrange(5, 50), **({"lightness": rng(0.78, 0.98)} if free else {"matchColor": c["skin"]})),
        region("neck", "목(그림자색)", _cel["neck"], c["skin_sh"], hue=hrange(0, 45), **({"lightness": rng(0.6, 0.9)} if free else {"matchColor": c["skin_sh"]})),
        region("shirt", "옷", _cel["shirt"], c["shirt"], **({"lightness": rng(0.0, 1.0)} if free else {"matchColor": c["shirt"]})),
    ]
    rels = [rel("LIGHTER", "skin", "skin_sh", 0.06), rel("HUE_DIFF", "skin", "skin_sh", None, 25),
            rel("LIGHTER", "hair", "hair_l", 0.08), rel("HUE_DIFF", "hair", "hair_l", None, 35),
            rel("SIMILAR_LIGHTNESS", "hair_l", "hair_r", None, 0.05), rel("SIMILAR_LIGHTNESS", "skin_sh", "neck", None, 0.06)]
    return regs, rels


_cel_g, _cel_rel = _cel_spec(_CEL, False)
_CEL_I = dict(skin="#FCE3D0", skin_sh="#F0B19C", hair="#E9A33E", hair_sh="#B86A2A", shirt="#B3263A")
_cel_i, _cel_rel_i = _cel_spec(_CEL_I, True)


def _cel_fill(colors):
    c = colors
    return {"hair": c["hair"], "hair_l": c["hair_sh"], "hair_r": c["hair_sh"], "skin_sh": c["skin_sh"], "skin": c["skin"], "neck": c["skin_sh"], "shirt": c["shirt"]}


def _face_lines_over(h):
    lids, irises, lashes = eyes(h)
    return dp(lids, INK, 5) + dp(irises, INK, 2) + dp(h.brows() + [h.mouth(), h.nose_mark()], INK, 2)


LESSONS["A01-10"] = {
    "summary": "셀 채색(애니메이션 채색)은 기본색 하나와 그림자색 하나를 경계가 또렷하게 나눠 칠합니다. 그림자색은 기본색보다 어둡고 색상은 거의 같게, 채도는 조금 높게 고릅니다.",
    "skill": "기본색과 그림자색 두 단계로 피부·머리카락을 또렷하게 나눠 칠하고 그림자색을 기본색에 맞게 고르는 능력",
    "minutes": 25,
    "theory": (
        "### 셀 채색 — 기본색 + 그림자색 두 단계\n"
        "애니메이션 제작에서 유래한 채색 방식입니다. 그라데이션 없이 **경계가 또렷한 면**으로 칠해 깔끔하고 빠릅니다.\n\n"
        "**순서**\n"
        "1. **밑색(기본색)**: 선화 아래 레이어에 영역별로 기본색을 빈틈없이 칠합니다(채우기 도구 + 틈 메우기).\n"
        "2. **그림자 레이어**: 기본색 위에 클리핑 레이어를 만들고 그림자 모양을 칠합니다.\n"
        "3. **그림자 위치**: 빛이 위에서 올 때 앞머리 아래 이마, 턱 아래 목, 머리카락 안쪽(뒷머리)에 그림자가 생깁니다.\n\n"
        "**그림자색 고르는 법**\n"
        "- 기본색보다 **명도를 낮춥니다**(지각 명도 차이 약 0.06~0.15).\n"
        "- **색상은 거의 같게**(25° 이내). 피부 그림자를 회색으로 칠하면 더럽고 아파 보입니다.\n"
        "- 피부 그림자는 조금 **붉게, 채도를 높게** 하면 혈색이 삽니다(F06 따뜻한 그림자 참고).\n\n"
        "**경계**: 그림자 경계는 형태를 따라 또렷하게. 앞머리 그림자는 앞머리 끝 모양을 그대로 따라 이마에 떨어집니다.\n\n"
        "**같은 그림자 단계는 같은 색**: 목과 이마의 피부 그림자, 좌우 뒷머리는 같은 단계이므로 같은 색입니다."
    ),
    "why": "셀 채색은 애니메이션·게임 일러스트의 기본 채색입니다. 그림자색을 정확히 고르는 감각은 부드러운 채색(A01-11)과 빛 연출(A01-12)의 기초입니다.",
    "review": "피부 기본색 세 가지(밝은·보통·짙은)를 고르고 각각에 맞는 그림자색을 만들어 색 견본으로 나란히 칠해 보세요.",
    "steps": [
        ("1단계: 영역별로 기본색(밑색)을 빈틈없이 칠합니다.",
         layout([r for r in _cel_g if r["id"] in ("hair", "skin", "shirt")], {"hair": _CEL["hair"], "skin": _CEL["skin"], "shirt": _CEL["shirt"]}) + _face_lines_over(_ch)),
        ("2단계: 앞머리 그림자·목·뒷머리에 그림자 모양을 잡습니다(위에서 오는 빛).",
         layout(_cel_g, {"hair": _CEL["hair"], "skin": _CEL["skin"], "shirt": _CEL["shirt"], "skin_sh": "#E2E8F0", "neck": "#E2E8F0", "hair_l": "#E2E8F0", "hair_r": "#E2E8F0"})
         + _face_lines_over(_ch)),
        ("3단계: 기본색보다 어둡고 색상은 같은 그림자색을 칠해 셀 채색을 완성합니다.", layout(_cel_g, _cel_fill(_CEL)) + _face_lines_over(_ch) + check_at(960, 100)),
    ],
    "mistake": ("흔한 실수: 피부 그림자를 회색으로 칠해 얼굴이 칙칙하고 아파 보이는 예",
                layout(_cel_g, dict(_cel_fill(_CEL), skin_sh="#A8A8A8", neck="#A8A8A8")) + _face_lines_over(_ch) + cross_at(960, 100)),
    "G": {
        "policy": "OBJECTIVE",
        "instructions": "팔레트의 색으로 셀 채색을 하세요: 피부 기본색(가장 밝은 살구색), 앞머리 그림자와 목은 피부 그림자색(조금 어둡고 붉은 살구색), 머리카락은 파란 보라 기본색, 뒷머리 두 곳은 그보다 어두운 그림자색, 옷은 남색입니다. 회색은 함정 색입니다. " + COLOR_NOTE,
        "spec": cspec(_cel_g, _cel_rel, palette=[_CEL["skin"], _CEL["skin_sh"], _CEL["hair"], _CEL["hair_sh"], _CEL["shirt"], "#A8A8A8"], brush=34),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색으로 셀 채색을 하세요. 머리카락·옷 색은 마음대로 고르되, 그림자색은 각 기본색보다 어둡고 색상은 비슷하게(피부 25°, 머리 35° 이내) 고릅니다. 피부는 살구색 계열, 같은 단계의 그림자(목과 이마, 좌우 뒷머리)는 같은 색으로 칠합니다. " + COLOR_NOTE,
        "spec": cspec(_cel_i, _cel_rel_i, free=True, brush=34),
    },
    "demo": ["{n}번 영역"],
}

def _blend(t):
    stops = [(0.05, _CYL_C["hl"]), (0.24, _CYL_C["light"]), (0.49, _CYL_C["half"]), (0.73, _CYL_C["core"]), (0.93, _CYL_C["refl"])]
    if t <= stops[0][0]:
        return stops[0][1]
    for (a, ca), (b, cb) in zip(stops, stops[1:]):
        if t <= b:
            k = (t - a) / (b - a)
            ra, rb = [int(ca[i:i + 2], 16) for i in (1, 3, 5)], [int(cb[i:i + 2], 16) for i in (1, 3, 5)]
            return "#%02X%02X%02X" % tuple(round(x + (y - x) * k) for x, y in zip(ra, rb))
    return stops[-1][1]


# ---- A01-11 부드러운 채색: a cylinder (arm) in five bands
_CYL = [("hl", "하이라이트", 0.0, 0.1), ("light", "밝은 면", 0.1, 0.38), ("half", "중간톤", 0.38, 0.6), ("core", "그림자 중심", 0.6, 0.86), ("refl", "반사광", 0.86, 1.0)]
_CYL_C = {"hl": "#FFF1E6", "light": "#FBDCC8", "half": "#F2C1AA", "core": "#D98C7A", "refl": "#E5A592"}


def _cyl_regions(x0, x1, y0, y1, colors, free):
    out = []
    for rid, label, a, b in _CYL:
        xa, xb = x0 + (x1 - x0) * a, x0 + (x1 - x0) * b
        # A near-white highlight has no reliable hue; it is judged by lightness instead.
        rules = {"lightness": rng(0.9, 1.0)} if rid == "hl" else {"hue": hrange(0, 45)}
        if not free:
            rules["matchColor"] = colors[rid]
        out.append(region(rid, label, [(xa, y0), (xb, y0), (xb, y1), (xa, y1)], colors[rid], **rules))
    return out


_cyl_rel = [rel("LIGHTER", "hl", "light", 0.03), rel("LIGHTER", "light", "half", 0.04), rel("LIGHTER", "half", "core", 0.06),
            rel("LIGHTER", "refl", "core", 0.03), rel("LIGHTER", "half", "refl", 0.01), rel("HUE_DIFF", "light", "core", None, 25)]
_cyl_g = _cyl_regions(140, 940, 200, 880, _CYL_C, False)
_CYL_I = {"hl": "#FFF4EC", "light": "#F7D9C4", "half": "#EDBCA3", "core": "#C97B6B", "refl": "#DC9D88"}
_cyl_i = _cyl_regions(240, 840, 140, 940, _CYL_I, True)

LESSONS["A01-11"] = {
    "summary": "부드러운 채색은 밝은 면에서 그림자로 명도가 단계적으로 내려가는 흐름입니다. 하이라이트 → 밝은 면 → 중간톤 → 그림자 중심 → 반사광 순서와 명도 차이를 지킵니다.",
    "skill": "둥근 형태에서 하이라이트·밝은 면·중간톤·그림자 중심·반사광의 명도 순서를 지켜 부드럽게 칠하는 능력",
    "minutes": 25,
    "theory": (
        "### 부드러운 채색 — 명도의 계단을 매끄럽게\n"
        "팔·다리·목처럼 둥근 형태는 빛을 받으면 명도가 **연속적으로** 바뀝니다(F04 명암 단계). 부드러운 채색(브러시 채색, '반셀')은 셀 채색의 두 단계를 다섯 단계로 늘리고 경계를 흐립니다.\n\n"
        "**원기둥(팔)의 다섯 단계** — 빛이 왼쪽에서 올 때\n"
        "1. **하이라이트**: 빛을 정면으로 받는 가장 밝은 띠.\n"
        "2. **밝은 면**: 넓게 밝은 부분.\n"
        "3. **중간톤**: 빛과 그림자의 경계. 채도가 가장 높게 보이는 곳 — 피부는 여기에 붉은 기를 더하면 살아납니다.\n"
        "4. **그림자 중심(코어 섀도)**: 가장 어두운 띠. 형태가 꺾이는 곳.\n"
        "5. **반사광**: 바닥·옷에서 튕긴 빛. 그림자 중심보다는 밝지만 **중간톤보다 어둡게**. 반사광을 너무 밝게 하면 형태가 납작해집니다.\n\n"
        "**흐리기**: 단계를 먼저 면으로 칠한 뒤 경계만 에어브러시·흐림 도구로 섞습니다. 처음부터 흐리면 명도 순서가 무너집니다.\n\n"
        "**색상 유지**: 다섯 단계 모두 같은 색 계열(피부는 살구~붉은 기). 그림자로 갈수록 회색을 섞지 말고 명도를 낮추고 채도를 약간 올립니다."
    ),
    "why": "부드러운 채색은 일러스트의 입체감과 피부의 질감을 만듭니다. 반사광 명도 하나만 틀려도 형태가 납작해집니다.",
    "review": "원기둥과 구를 각각 다섯 단계 띠로 칠한 뒤 경계만 흐려 보세요. 흐리기 전과 후를 나란히 비교합니다.",
    "steps": [
        ("1단계: 빛 방향을 정하고 원기둥을 다섯 띠로 나눕니다(왼쪽에서 오는 빛).",
         layout(_cyl_g, None) + [arrow(*D((60, 120)), *D((180, 220)), ACCENT, 4)]),
        ("2단계: 밝은 쪽부터 명도를 단계적으로 낮춰 칠합니다. 반사광은 그림자 중심보다 조금만 밝게.", layout(_cyl_g, examples(_cyl_g))),
        ("3단계: 띠의 경계만 흐려 부드럽게 이어지게 합니다.",
         [fill([(140 + 800 * i / 40, 200), (140 + 800 * (i + 1) / 40, 200), (140 + 800 * (i + 1) / 40, 880), (140 + 800 * i / 40, 880)],
               _blend(i / 40), _blend(i / 40), 1) for i in range(40)] + check_at(980, 100)),
    ],
    "mistake": ("흔한 실수: 반사광을 하이라이트만큼 밝게 칠해 원기둥이 납작한 띠처럼 보이는 예",
                layout(_cyl_g, dict(examples(_cyl_g), refl="#FFF1E6")) + cross_at(980, 100)),
    "G": {
        "policy": "OBJECTIVE",
        "instructions": "빛이 왼쪽에서 오는 원기둥(팔)을 다섯 띠로 칠하세요. 왼쪽부터 하이라이트(가장 밝음) → 밝은 면 → 중간톤 → 그림자 중심(가장 어두움) → 반사광(그림자 중심보다 조금 밝고 중간톤보다 어두움). 팔레트에서 알맞은 피부색을 고릅니다. " + COLOR_NOTE,
        "spec": cspec(_cyl_g, _cyl_rel, palette=list(_CYL_C.values()) + ["#9E9E9E"], brush=36),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색(살구·붉은 피부색 계열)으로 같은 순서의 다섯 단계를 칠하세요: 명도가 하이라이트 > 밝은 면 > 중간톤 > 반사광 > 그림자 중심 순서여야 하고, 밝은 면과 그림자 중심의 색상 차이는 25° 이내입니다. " + COLOR_NOTE,
        "spec": cspec(_cyl_i, _cyl_rel, free=True, brush=36),
    },
    "demo": ["{n}번 영역"],
}


# ---- A01-12 빛과 림라이트: back-lit bust
def _rim_layout(cx, cy, r, band, body_top, body_bottom, body_half_top, body_half_bottom, side=1):
    """Head disc split into a rim band on the lit side and the shadowed rest; body trapezoid likewise."""
    def pt(rad, a):
        return (cx + rad * math.cos(math.radians(a)), cy - rad * math.sin(math.radians(a)))
    lit = range(-60, 61, 5) if side == 1 else range(120, 241, 5)
    rim = [pt(r, a) for a in lit] + [pt(r - band, a) for a in reversed(list(lit))]
    if side == 1:
        dark = [pt(r, a) for a in range(60, 301, 6)] + [pt(r - band, a) for a in range(300, 419, 6)] + [pt(r - band, 60)]
    else:
        dark = [pt(r, a) for a in range(240, 481, 6)] + [pt(r - band, a) for a in range(480, 599, 6)] + [pt(r - band, 600)]
    head = [pt(r, a) for a in range(0, 360, 6)]
    tl, tr = (cx - body_half_top, body_top), (cx + body_half_top, body_top)
    bl, br = (cx - body_half_bottom, body_bottom), (cx + body_half_bottom, body_bottom)
    if side == 1:
        body_rim = [tr, br, (br[0] - band, br[1]), (tr[0] - band, tr[1])]
        body_dark = [tl, (tr[0] - band, tr[1]), (br[0] - band, br[1]), bl]
    else:
        body_rim = [(tl[0] + band, tl[1]), (bl[0] + band, bl[1]), bl, tl]
        body_dark = [(tl[0] + band, tl[1]), tr, br, (bl[0] + band, bl[1])]
    body = [tl, tr, br, bl]
    bg = [(40, 40), (1040, 40), (1040, 1040), (40, 1040)]
    return dict(rim=rim, dark=dark, body_rim=body_rim, body_dark=body_dark, bg=bg, holes=[head, body])


_rl = _rim_layout(540, 380, 220, 46, 640, 1040, 230, 430)
_RIM = dict(bg="#FFD9A0", rim="#FFE7B8", dark="#3E3A63", body_dark="#3E3A63")


def _rim_spec(L, colors, free, light_hue=(25, 60)):
    bg = region("bg", "배경(밝은 노을)", L["bg"], colors["bg"], **({"lightness": rng(0.75, 1.0)} if free else {"matchColor": colors["bg"]}))
    bg["holes"] = [[round(c, 1) for p in h for c in p] for h in L["holes"]]
    regs = [bg,
            region("rim", "머리 림라이트", L["rim"], colors["rim"], hue=hrange(*light_hue), **({"lightness": rng(0.8, 1.0)} if free else {"matchColor": colors["rim"]})),
            region("dark", "머리(역광 그림자)", L["dark"], colors["dark"], **({"lightness": rng(0.15, 0.5)} if free else {"matchColor": colors["dark"]})),
            region("body_rim", "어깨 림라이트", L["body_rim"], colors["rim"], hue=hrange(*light_hue), **({"lightness": rng(0.8, 1.0)} if free else {"matchColor": colors["rim"]})),
            region("body_dark", "몸(역광 그림자)", L["body_dark"], colors["body_dark"], **({"lightness": rng(0.15, 0.5)} if free else {"matchColor": colors["body_dark"]}))]
    rels = [rel("LIGHTER", "rim", "dark", 0.35), rel("LIGHTER", "body_rim", "body_dark", 0.35), rel("SIMILAR_LIGHTNESS", "rim", "body_rim", None, 0.05),
            rel("LIGHTER", "bg", "dark", 0.3), rel("HUE_DIFF", "rim", "bg", None, 30)]
    return regs, rels


_rim_g, _rim_rel = _rim_spec(_rl, _RIM, False)
_rli = _rim_layout(560, 360, 200, 44, 600, 1040, 220, 420, side=-1)
_RIM_I = dict(bg="#BFE3FF", rim="#E3F4FF", dark="#2F3550", body_dark="#2F3550")
_rim_i, _rim_rel_i = _rim_spec(_rli, _RIM_I, True, light_hue=(170, 240))


def _rim_fill(colors):
    return {"bg": colors["bg"], "rim": colors["rim"], "dark": colors["dark"], "body_rim": colors["rim"], "body_dark": colors["body_dark"]}


LESSONS["A01-12"] = {
    "summary": "역광에서는 캐릭터 대부분이 그림자이고, 빛이 오는 쪽 외곽에만 가는 밝은 띠(림라이트)가 생깁니다. 림라이트는 광원 색을 따르고 그림자보다 훨씬 밝게 칠합니다.",
    "skill": "광원 방향에 맞춰 외곽에 림라이트를 넣고 그림자와의 명도 차이·광원 색을 맞추는 능력",
    "minutes": 25,
    "theory": (
        "### 빛과 림라이트\n"
        "**림라이트(윤곽광)**는 캐릭터 뒤나 옆에서 오는 빛이 외곽을 따라 가늘게 비추는 빛입니다. 캐릭터를 배경에서 떼어 내고 극적인 분위기를 만듭니다.\n\n"
        "**역광의 세 가지 규칙**\n"
        "1. **대부분은 그림자**: 빛이 뒤에서 오면 보는 쪽 면은 그림자입니다. 전체를 어둡게(명도 0.15~0.5) 칠합니다.\n"
        "2. **빛이 오는 쪽 외곽만 밝게**: 광원 쪽 외곽선을 따라 일정한 폭의 띠를 칠합니다. 띠는 형태(머리 곡면, 어깨)를 따라 휩니다. 반대쪽 외곽에는 넣지 않습니다.\n"
        "3. **광원 색을 따른다**: 노을이면 주황·노랑, 달빛·하늘이면 하늘색. 림라이트와 배경(광원)은 **색상이 비슷**합니다(F06 색온도).\n\n"
        "**명도 차이**: 림라이트는 그림자보다 **아주 밝게**(지각 명도 차이 0.35 이상). 차이가 작으면 빛이 아니라 얼룩으로 보입니다.\n\n"
        "**같은 빛은 같은 색**: 머리와 어깨의 림라이트는 같은 광원에서 왔으므로 같은 밝기·같은 색입니다.\n\n"
        "**레이어**: 그림자까지 칠한 뒤 맨 위에 '더하기(발광)'나 '스크린' 레이어로 림라이트를 넣으면 빛처럼 보입니다."
    ),
    "why": "림라이트는 캐릭터 일러스트의 분위기를 한 번에 바꾸는 연출입니다. 광원 방향과 색을 일관되게 지키는 습관이 배경 통합(A04-14)으로 이어집니다.",
    "review": "같은 캐릭터 실루엣에 노을 역광(주황)과 달빛 역광(하늘색) 두 버전의 림라이트를 칠해 비교해 보세요.",
    "steps": [
        ("1단계: 광원(오른쪽 뒤의 노을) 위치를 정하고 캐릭터 전체를 역광 그림자로 어둡게 칠합니다.",
         layout(_rim_g, {"bg": _RIM["bg"], "rim": _RIM["dark"], "dark": _RIM["dark"], "body_rim": _RIM["dark"], "body_dark": _RIM["dark"]}) + [arrow(*D((1020, 120)), *D((860, 260)), ACCENT, 4)]),
        ("2단계: 빛이 오는 쪽 외곽을 따라 일정한 폭의 띠를 잡습니다. 반대쪽에는 넣지 않습니다.",
         layout(_rim_g, {"bg": _RIM["bg"], "rim": "#E2E8F0", "dark": _RIM["dark"], "body_rim": "#E2E8F0", "body_dark": _RIM["dark"]})),
        ("3단계: 띠를 광원 색(노을의 밝은 노랑)으로 그림자보다 훨씬 밝게 칠해 완성합니다.", layout(_rim_g, _rim_fill(_RIM)) + check_at(140, 120)),
    ],
    "mistake": ("흔한 실수: 림라이트를 광원과 반대쪽에 넣고 색도 광원과 다른 분홍으로 칠해 빛의 방향이 엉킨 예",
                layout(_rim_spec(_rim_layout(540, 380, 220, 46, 640, 1040, 230, 430, side=-1), _RIM, False)[0],
                       {"bg": _RIM["bg"], "rim": "#F4A6C8", "dark": _RIM["dark"], "body_rim": "#F4A6C8", "body_dark": _RIM["dark"]}) + cross_at(140, 120)),
    "G": {
        "policy": "OBJECTIVE",
        "instructions": "노을이 캐릭터 오른쪽 뒤에서 비춥니다. 배경은 밝은 노을색, 머리와 몸의 넓은 부분은 짙은 남보라 그림자, 오른쪽 외곽의 띠 두 곳(머리·어깨)은 밝은 노랑 림라이트로 칠하세요. " + COLOR_NOTE,
        "spec": cspec(_rim_g, _rim_rel, palette=[_RIM["bg"], _RIM["rim"], _RIM["dark"], "#F4A6C8"], brush=30),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 이번에는 달빛이 왼쪽 뒤에서 비춥니다. 배경은 밝은 하늘색, 캐릭터는 어두운 그림자(명도 0.15~0.5), 왼쪽 외곽의 띠 두 곳은 달빛 색(하늘색 계열, 그림자보다 아주 밝게)으로 칠하세요. 두 림라이트는 같은 색입니다. " + COLOR_NOTE,
        "spec": cspec(_rim_i, _rim_rel_i, free=True, brush=30),
    },
    "demo": ["{n}번 영역"],
}

# ---- A01-13 캐릭터 색상 설계: 70 / 25 / 5
def _coat_layout(cx=540, top=140):
    coat = [(cx - 160, top), (cx + 160, top), (cx + 330, top + 820), (cx - 330, top + 820)]
    shirt = [(cx - 95, top + 10), (cx + 95, top + 10), (cx + 120, top + 520), (cx - 120, top + 520)]
    ribbon = [(cx - 85, top + 60), (cx, top + 120), (cx + 85, top + 60), (cx + 85, top + 190), (cx, top + 130), (cx - 85, top + 190)]
    return coat, shirt, ribbon


_cc, _cs, _cr = _coat_layout()
_PAL = dict(main="#2E4A7D", sub="#EDE6D6", accent="#E0283C")


def _color_design_spec(colors, free):
    main = region("main", "주조색(코트, 약 70%)", _cc, colors["main"], **({"saturation": rng(0.15, 0.65)} if free else {"matchColor": colors["main"]}))
    main["holes"] = [[round(c, 1) for p in _cs for c in p]]
    sub = region("sub", "보조색(셔츠, 약 25%)", _cs, colors["sub"], **({"saturation": rng(0.0, 0.45)} if free else {"matchColor": colors["sub"]}))
    sub["holes"] = [[round(c, 1) for p in _cr for c in p]]
    acc = region("accent", "강조색(리본, 약 5%)", _cr, colors["accent"], **({"saturation": rng(0.6, 1.0)} if free else {"matchColor": colors["accent"]}))
    rels = [rel("MORE_SATURATED", "accent", "main", 0.2), rel("MORE_SATURATED", "accent", "sub", 0.3), rel("HUE_DIFF", "accent", "main", 90)]
    return [main, sub, acc], rels


_cd_g, _cd_rel = _color_design_spec(_PAL, False)
_PAL_I = dict(main="#3C5B3F", sub="#E8E1CF", accent="#F2B01E")
_cd_i, _cd_rel_i = _color_design_spec(_PAL_I, True)

LESSONS["A01-13"] = {
    "summary": "캐릭터 색은 주조색(약 70%)·보조색(약 25%)·강조색(약 5%)으로 설계합니다. 강조색은 채도가 가장 높고 주조색과 색상이 크게 달라 시선을 끌어야 합니다.",
    "skill": "주조색·보조색·강조색의 면적 비율과 채도·색상 대비로 캐릭터 배색을 설계하는 능력",
    "minutes": 25,
    "theory": (
        "### 70 : 25 : 5 — 캐릭터 배색\n"
        "색을 많이 쓸수록 캐릭터는 산만해집니다. 대부분의 인기 캐릭터는 **세 가지 역할의 색**으로 정리됩니다.\n\n"
        "- **주조색(약 70%)**: 코트·드레스처럼 가장 넓은 면. 캐릭터의 첫인상(차분한 남색 → 지적, 빨강 → 열정). 채도는 너무 높지 않게.\n"
        "- **보조색(약 25%)**: 셔츠·안감·머리카락. 주조색을 받쳐 주는 밝거나 무채색에 가까운 색.\n"
        "- **강조색(약 5%)**: 리본·눈동자·보석·무기 장식. **가장 채도가 높고** 주조색과 **색상이 멀리** 떨어진 색(보색 쪽, F06-03). 작은 면적이라 시선이 그곳으로 모입니다.\n\n"
        "**명도 구조도 확인**: 흑백으로 바꿨을 때 얼굴 주변에 가장 강한 명도 대비가 오도록 합니다(F07 초점).\n\n"
        "**머리카락·눈 색**: 머리카락은 보조색 역할을 하거나 주조색과 같은 계열로 묶고, 눈동자는 강조색으로 쓰면 얼굴에 시선이 갑니다.\n\n"
        "**색 견본 만들기**: 설정화(A01-14)에 색 견본(칩)과 색 이름·코드를 함께 기록해 다음 그림에서도 같은 색을 씁니다."
    ),
    "why": "배색이 정리된 캐릭터는 작게 보여도 알아볼 수 있고 굿즈·게임 UI에서도 일관됩니다.",
    "review": "좋아하는 캐릭터 세 명의 색을 주조·보조·강조로 나눠 색 견본을 만들어 보세요. 강조색이 어디에 쓰였는지 적습니다.",
    "steps": [
        ("1단계: 면적이 가장 넓은 곳(코트)에 주조색을 정합니다.", layout(_cd_g, {"main": _PAL["main"]})),
        ("2단계: 셔츠에 주조색을 받쳐 주는 밝은 보조색을 칠합니다.", layout(_cd_g, {"main": _PAL["main"], "sub": _PAL["sub"]})),
        ("3단계: 리본처럼 작은 곳에 채도가 가장 높고 색상이 먼 강조색을 넣습니다.",
         layout(_cd_g, examples(_cd_g)) + swatches([_PAL["main"], _PAL["sub"], _PAL["accent"]], 640, 60, 40) + check_at(960, 560)),
    ],
    "mistake": ("흔한 실수: 코트·셔츠·리본을 모두 채도 높은 원색으로 칠해 시선이 갈 곳이 없고 산만한 예",
                layout(_cd_g, {"main": "#E0283C", "sub": "#1FA34A", "accent": "#F2D21E"}) + cross_at(960, 560)),
    "G": {
        "policy": "OBJECTIVE",
        "instructions": "팔레트로 배색하세요: 코트(넓은 면)는 차분한 남색 주조색, 셔츠는 밝은 크림 보조색, 리본은 채도가 가장 높은 빨강 강조색입니다. 초록은 함정 색입니다. " + COLOR_NOTE,
        "spec": cspec(_cd_g, _cd_rel, palette=[_PAL["main"], _PAL["sub"], _PAL["accent"], "#1FA34A"], brush=34),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색으로 자기만의 배색을 하세요: 코트 주조색(채도 0.15~0.65), 셔츠 보조색(채도 0.45 이하), 리본 강조색(채도가 가장 높고, 주조색과 색상이 90° 이상 다름). " + COLOR_NOTE,
        "spec": cspec(_cd_i, _cd_rel_i, free=True, brush=34),
    },
    "demo": ["{n}번 영역"],
}

# ============================================================================================= A01-14 캐릭터 설정화
_tf = A.body_chart(300, 120, 125, 7)  # front view, 7 heads (875 px)


def _turn_lines(b, x0=170, x1=960):
    t = b["ticks"]
    eye = t[0] + 0.55 * (t[1] - t[0])
    shoulder = b["torso"][0][1]
    crotch = b["torso"][2][1]
    knee = (crotch + t[-1]) / 2
    return [[(x0, y), (x1, y)] for y in (t[0], eye, t[1], shoulder, crotch, knee, t[-1])]


def _side_view(cx, b):
    """Simple side view from the same chart: head oval offset forward, torso as a narrower slab, one leg line."""
    t = b["ticks"]
    u = t[1] - t[0]
    head = A.ellipse(cx + 0.05 * u, t[0] + 0.5 * u, 0.45 * u, 0.5 * u, 28)
    shoulder, crotch = b["torso"][0][1], b["torso"][2][1]
    torso = [(cx - 0.3 * u, shoulder), (cx + 0.25 * u, shoulder), (cx + 0.3 * u, (shoulder + crotch) / 2), (cx + 0.2 * u, crotch), (cx - 0.35 * u, crotch), (cx - 0.3 * u, shoulder)]
    leg = [(cx - 0.05 * u, crotch), (cx, t[-1])]
    return [head, torso, leg]


_tf_lines = _turn_lines(_tf)
_tf_i = A.body_chart(260, 150, 160, 5)
_tfi_lines = _turn_lines(_tf_i, 140, 960)
_tf_i_ref = [_tf_i["head"], _tf_i["torso"]] + _tf_i["legs"] + _tf_i["arms"]

LESSONS["A01-14"] = {
    "summary": "설정화(캐릭터 시트)는 다른 사람이 보고도 같은 캐릭터를 그릴 수 있게 하는 자료입니다. 정면·측면·뒷면을 같은 높이의 가로 안내선에 맞춰 그리고 색 견본·표정·소품을 정리합니다.",
    "skill": "정면 그림의 기준 높이를 가로 안내선으로 옮겨 정면·측면·뒷면 턴어라운드의 높이를 일치시키는 능력",
    "minutes": 25,
    "theory": (
        "### 설정화 — 다시 그릴 수 있게 정리한다\n"
        "애니메이션·게임 제작에서는 여러 사람이 같은 캐릭터를 그립니다. 설정화는 그 기준입니다.\n\n"
        "**담는 것**\n"
        "- **턴어라운드**: 정면·측면·뒷면(필요하면 3/4). 같은 키, 같은 비례.\n"
        "- **색 견본**: 주조·보조·강조색 칩과 색 코드(A01-13).\n"
        "- **표정**: 기본 감정 몇 개(A01-06).\n"
        "- **소품·디테일 확대**: 장신구, 무기, 신발, 머리 장식의 구조.\n"
        "- **짧은 소개**: 이름, 나이, 성격, 키(등신).\n\n"
        "**가로 안내선(높이 맞추기)**: 정면 그림에서 **정수리·눈·턱·어깨·가랑이·무릎·발바닥** 높이를 가로선으로 옆까지 길게 긋습니다. 측면·뒷면은 이 선에 맞춰 그립니다. 그래서 어느 그림에서도 눈 높이와 다리 길이가 같습니다.\n\n"
        "**측면에서 달라지는 것**: 머리는 앞뒤로 길어 보이고(뒤통수), 몸통은 폭이 좁고 가슴·등의 두께가 보입니다. 높이는 하나도 바뀌지 않습니다.\n\n"
        "자료실의 공개 라이선스 설정화(Kiki, Libbie, 캐릭터 모델 시트)를 함께 보며 어떻게 정리했는지 관찰하세요."
    ),
    "why": "설정화가 있어야 여러 장의 그림·여러 각도에서 캐릭터가 흔들리지 않습니다. 오리지널 캐릭터를 만들 때 가장 먼저 남겨야 할 자료입니다.",
    "review": "자료실의 설정화 한 장을 골라 정면에서 가로 안내선을 긋고, 측면·뒷면이 그 선에 맞는지 확인해 보세요.",
    "steps": [
        ("1단계: 정면 그림을 먼저 그리고 머리 단위로 키를 확인합니다(7등신).",
         dp([_tf["head"], _tf["torso"]] + _tf["legs"] + _tf["arms"], INK, 3)),
        ("2단계: 정수리·눈·턱·어깨·가랑이·무릎·발바닥 높이에서 가로 안내선을 옆으로 길게 긋습니다.",
         dp([_tf["head"], _tf["torso"]] + _tf["legs"] + _tf["arms"], INK, 2) + dp(_tf_lines, GOOD, 2, True)),
        ("3단계: 안내선에 맞춰 측면과 뒷면을 그리고 색 견본을 붙입니다.",
         dp([_tf["head"], _tf["torso"]] + _tf["legs"] + _tf["arms"], INK, 2) + dp(_tf_lines, GUIDE, 1, True) + dp(_side_view(600, _tf), INK, 3)
         + dp([A.body_chart(860, 120, 125, 7)[k] for k in ("head", "torso")] + A.body_chart(860, 120, 125, 7)["legs"], INK, 3)
         + swatches([_PAL["main"], _PAL["sub"], _PAL["accent"]], 600, 560, 30) + check_at(1000, 60)),
    ],
    "mistake": ("흔한 실수: 안내선 없이 측면을 따로 그려 측면의 눈 높이와 다리 길이가 정면과 달라진 예",
                dp([_tf["head"], _tf["torso"]] + _tf["legs"], INK, 2) + dp([[(x, y - 60) for x, y in pl] for pl in _side_view(620, _tf)[:2]] + [[(620, 560), (630, 900)]], WRONG, 3)
                + cross_at(1000, 60)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "왼쪽 회색 그림은 7등신 캐릭터의 정면입니다. 정수리·눈·턱·어깨·가랑이·무릎·발바닥 높이(표시된 점)에서 오른쪽 끝까지 수평 안내선 7개를 그으세요. " + LINE_NOTE,
        "spec": spec_lines(_tf_lines, [_tf["head"], _tf["torso"]] + _tf["legs"] + _tf["arms"], tol=18.0, key_points=[l[0] for l in _tf_lines]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 5등신 캐릭터 정면에서 같은 7개 높이(정수리·눈·턱·어깨·가랑이·무릎·발바닥)의 수평 안내선을 오른쪽 끝까지 그으세요. 눈은 머리 칸의 가운데보다 조금 아래, 무릎은 가랑이와 발바닥의 가운데입니다. " + LINE_NOTE,
        "spec": spec_lines(_tfi_lines, _tf_i_ref, tol=20.0),
    },
    "demo": ["안내선 {n}"],
}

# ============================================================================================= A01-15 독립 캐릭터 일러스트
HERO = F.Pose((640, 600), 100, pelvis_tilt=8, spine=(176, 182, 186), shoulder_tilt=-8, neck=186,
              l_arm=(50, -60), r_arm=(-50, 60), l_leg=(30, -8, 85), r_leg=(-26, 8, -95))


def _triangle(p, pad=70):
    j = p.j
    feet = sorted([j["l_ankle"], j["r_ankle"], j["l_toe"], j["r_toe"]], key=lambda q: q[0])
    base_y = max(q[1] for q in feet) + 10
    top = j["head_top"]
    return [(top[0], top[1] - 10), (feet[-1][0] + pad, base_y), (feet[0][0] - pad, base_y), (top[0], top[1] - 10)]


_thirds = [[(360, 40), (360, 1040)], [(720, 40), (720, 1040)], [(40, 360), (1040, 360)], [(40, 720), (1040, 720)]]
_tri = _triangle(HERO)
_hero_g = F.fit_cubic([HERO.j[n] for n in ("head_top", "head", "neck", "chest", "pelvis", "r_knee", "r_ankle")])

LESSONS["A01-15"] = {
    "summary": "A01에서 배운 실루엣·비례·얼굴·머리카락·표정·포즈·의상·선화·채색을 한 장의 캐릭터 일러스트로 모읍니다. 먼저 큰 삼각형 구도와 화면 3분할 위치를 잡고 시작합니다.",
    "skill": "구도(3분할·삼각형)를 먼저 잡고 A01의 단계를 순서대로 적용해 독립 캐릭터 일러스트를 완성하는 능력",
    "minutes": 40,
    "theory": (
        "### 한 장의 캐릭터 일러스트 — 순서가 완성도를 만든다\n"
        "**작업 순서**\n"
        "1. **콘셉트 한 줄**: 누구인가, 지금 어떤 기분인가(예: \"첫 출전 전날 밤, 겁나지만 웃는 견습 기사\").\n"
        "2. **썸네일 구도**: 작은 칸에 3~5개. 캐릭터 전체를 **큰 삼각형**에 넣으면 안정되고, 높이 든 손이나 무기가 꼭짓점이 되면 역동적입니다. 얼굴은 화면 **3분할 교차점** 근처에 둡니다(F07).\n"
        "3. **동세선과 마네킹**(H01, A01-07) → **실루엣 확인**(A01-01).\n"
        "4. **얼굴·머리카락·의상**(A01-03~08) → **선화**(A01-09).\n"
        "5. **채색**: 배색 설계(A01-13) → 셀 또는 부드러운 채색(A01-10, 11) → 빛 연출(A01-12).\n"
        "6. **마무리**: 얼굴 주변 대비 확인, 좌우 반전으로 형태 점검, 불필요한 디테일 정리.\n\n"
        "**막혔을 때**: 앞 단계로 돌아갑니다. 채색이 어색하면 대개 명도 구조, 포즈가 어색하면 동세선이 원인입니다.\n\n"
        "**참고 자료**: 다른 작가의 그림을 그대로 베끼지 말고, 자료실의 공개 자료·직접 찍은 사진·마네킹으로 구조를 확인합니다. 모작 연습과 창작을 구분합니다."
    ),
    "why": "단계별로 익힌 기술을 한 장에 묶어 봐야 어느 단계가 약한지 보입니다. 이 그림이 다음 과정(A02~A05)의 출발점이 됩니다.",
    "review": "완성한 그림을 흑백·좌우 반전·작은 썸네일로 바꿔 보고, 각각에서 가장 먼저 눈에 띄는 문제를 하나씩 적어 보세요.",
    "steps": [
        ("1단계: 화면을 3분할하고 캐릭터 전체가 들어갈 큰 삼각형을 잡습니다. 얼굴은 교차점 근처.",
         dp(_thirds, GUIDE, 1, True) + dp([_tri], GOOD, 3) + dots([HERO.j["head"]])),
        ("2단계: 삼각형 안에 머리 꼭대기에서 지지발까지 동세선과 마네킹을 올립니다.",
         dp(_thirds, GUIDE, 1, True) + dp([_tri], GUIDE, 2) + dp(HERO.mannequin(), INK, 2) + dp([F.bezier(_hero_g)], GOOD, 4)),
        ("3단계: 얼굴·머리카락·의상·채색을 A01 순서대로 올려 완성합니다.",
         dp(_thirds, GUIDE, 1, True) + dp(HERO.mannequin(), GUIDE, 1) + [fill(_tri, "#DCE3F0", GUIDE, 2)] + dp(HERO.mannequin(), INK, 3)
         + dp([A.ellipse(HERO.j["head"][0], HERO.j["head"][1], 52, 60, 24)], INK, 3) + check_at(1000, 60)),
    ],
    "mistake": ("흔한 실수: 구도 없이 화면 한가운데 작게 세워 위아래가 비고 얼굴이 시선의 중심에서 벗어난 예",
                dp(_thirds, GUIDE, 1, True) + dp([[(x * 0.45 + 300, y * 0.45 + 420) for x, y in pl] for pl in HERO.mannequin()], WRONG, 2) + cross_at(1000, 60)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 선은 화면 3분할, 회색 마네킹은 양손을 허리에 짚고 당당하게 선 자세입니다(얼굴이 오른쪽 위 교차점 근처). 구도를 잡으세요: (1) 머리 꼭대기를 꼭짓점으로 양발 바깥을 밑변으로 하는 큰 삼각형, (2) 머리 꼭대기에서 체중을 받는 발 발목까지의 동세선. 점은 삼각형 꼭짓점입니다. " + LINE_NOTE,
        "spec": spec_lines([_tri, F.bezier(_hero_g, 16)], _thirds + HERO.mannequin(), tol=28.0, key_points=_tri[:3]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자기 오리지널 캐릭터(또는 A01-14 설정화의 캐릭터)로 한 장의 일러스트를 완성하세요. 콘셉트 한 줄 → 썸네일 3개 → 동세선·마네킹 → 선화 → 배색·채색 → 빛 연출 순서로 진행하고, 각 단계 파일을 남깁니다. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "콘셉트 한 줄(누구·어떤 기분)이 포즈와 표정에서 읽히는가",
            "썸네일 단계에서 삼각형·3분할 구도를 정했고 얼굴이 시선의 중심 근처에 있는가",
            "검게 칠한 실루엣만으로 캐릭터의 특징(머리 모양·소품·의상)이 구별되는가",
            "얼굴 비례(눈선·턱)와 등신이 설정화와 같은가",
            "선화에 외곽·안쪽 선의 강약이 있고 끊기거나 겹친 선이 없는가",
            "주조·보조·강조색 비율이 지켜졌고 그림자색이 회색이 아닌 같은 색 계열인가",
            "광원 방향이 한 곳으로 일관되고 림라이트·그림자가 그 방향과 맞는가",
        ]),
    },
    "demo": ["삼각형 구도", "동세선"],
}


# ---------------------------------------------------------------------------------------------- self-checks
for _pose in (SHY, PROUD, WAVE, STAND, HERO):
    assert all(0 <= x <= 1080 and 0 <= y <= 1080 for pl in _pose.mannequin() for x, y in pl), "a mannequin leaves the canvas"
for _h in (_h3, _h3i, _hh, _lh, _ch):
    assert _h.cy - 1.2 * _h.R >= 0 and _h.chin_pt[1] <= 1080, "head leaves the canvas"
assert _h3.eye_line()[0][1] > _h3.cy, "anime eye line sits below the circle centre"
assert _h3.chin_pt[1] - (_h3.cy + _h3.R) < 0.35 * _h3.R, "chin drops only about 0.3R below the circle"
_ang, _sad = _xh[1].brows("angry")[0], _xh[2].brows("sad")[0]
assert _ang[0][1] > _ang[-1][1] and _sad[0][1] < _sad[-1][1], "angry brows drop at the inner end, sad brows rise"
