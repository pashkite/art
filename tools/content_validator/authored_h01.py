"""Authored content for track H01 (인체 기초와 동세).

All figures are the self-made 2D mannequin of figure2d.py (forward kinematics, joint limits) or simple
3D solids (solid3d), never traced from external images. Objective exercises score construction lines
that follow exactly from the mannequin's joints — line of action, masses, pelvis/shoulder tilt, spine
flow, head-unit marks, the plumb line of balance, the mannequin itself — as PRODUCT_SPEC §91 asks
(reference points and comparison guides, no automatic anatomy grading). Drawing from a live model or
photo is self-checked. Exercise space 1080x1080, diagram space 800x640.
"""

import math

import authored_f04 as F4
import authored_f06 as K
import figure2d as F
import solid3d as s3
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, arrow, cps, flat, line, poly, segments_of
from solid3d import Camera, PerspectiveCamera as PCam

R = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731
D = K.D
LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(마네킹 관절에서 계산한 구성선 기준). 해부학적 정확성은 자동 평가하지 않습니다."
CURVE_NOTE = "자동 평가: 목표 곡선과의 편차와 곡선을 따라 그린 비율(마네킹 관절에서 계산한 동세선 기준)."


def _spec(target, reference, tol=24.0, key_points=None):
    spec = {"targetType": "LINE_SEGMENTS", "segments": segments_of([R(p) for p in target if len(p) >= 2]), "tolerancePx": tol,
            "reference": [flat(R(p)) for p in reference if len(p) >= 2]}
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return spec


def _curves(curves, reference, tol=30.0, key_points=None):
    spec = {"targetType": "CURVE_PATH", "curves": [cps(*c) for c in curves], "tolerancePx": tol,
            "reference": [flat(R(p)) for p in reference if len(p) >= 2]}
    if key_points:
        spec["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return spec


def dp(polys, color=INK, width=3, dashed=False):
    return [poly([D(p) for p in pl], color, width, dashed) for pl in polys if len(pl) >= 2]


def cross(p, r=12):
    return [[(p[0] - r, p[1]), (p[0] + r, p[1])], [(p[0], p[1] - r), (p[0], p[1] + r)]]


def crosses(points, r=12):
    return [c for p in points for c in cross(p, r)]


def check_at(x, y):
    return K.check(*D((x, y)))


def cross_at(x, y):
    return K.cross(*D((x, y)))


def gesture_through(pose, names):
    return F.fit_cubic([pose.j[n] for n in names])


def ground(y, x0=120, x1=960):
    return [[(x0, y), (x1, y)]]


# --------------------------------------------------------------------------------------------- poses
# Spine/neck angles: 180 = upright; below 180 leans toward +x (screen right), above 180 toward -x.
# A figure facing +x (facing=1) leans forward with angles < 180; facing -x, with angles > 180.
CONTRA = F.Pose((540, 540), 104, pelvis_tilt=-8, spine=(186, 176, 174), shoulder_tilt=7, neck=176,
                l_arm=(8, 5), r_arm=(-14, -28), l_leg=(-10, -6, 95), r_leg=(10, -26, -90))  # relaxed free knee keeps the foot on the floor
CONTRA_R = F.Pose((540, 540), 104, pelvis_tilt=9, spine=(174, 184, 186), shoulder_tilt=-8, neck=184,
                  l_arm=(30, 60), r_arm=(-8, -4), l_leg=(-12, 4, 80), r_leg=(10, 6, -95))
REACH = F.Pose((560, 620), 92, pelvis_tilt=-5, spine=(190, 200, 205), shoulder_tilt=12, neck=200,
               l_arm=(150, 160), r_arm=(-30, -10), l_leg=(10, 0, 90), r_leg=(-20, -10, -90))
HIPS = F.Pose((540, 540), 104, pelvis_tilt=7, spine=(176, 182, 184), shoulder_tilt=-6, neck=183,
              l_arm=(45, -55), r_arm=(-45, 55), l_leg=(-14, 3, 85), r_leg=(9, 5, -95))
SIDE_STAND = F.Pose((540, 540), 104, spine=(172, 190, 186), neck=178, l_arm=(4, 18), r_arm=(-4, 10), l_leg=(2, -2, 90), r_leg=(-2, -2, 90),
                     view="side", facing=1)
SIDE_BEND = F.Pose((420, 600), 96, spine=(152, 136, 128), neck=142, l_arm=(40, 30), r_arm=(30, 20), l_leg=(-4, -6, 90), r_leg=(4, -4, 90),
                    view="side", facing=1)
WALK = F.Pose((540, 500), 104, spine=(176, 178, 180), neck=178, l_arm=(-25, -5), r_arm=(25, 60), l_leg=(25, 10, 95), r_leg=(-20, -35, 60),
              view="side", facing=1)
WALK_L = F.Pose((540, 500), 104, spine=(182, 181, 180), neck=181, l_arm=(5, 25), r_arm=(-8, -30), l_leg=(-2, 0, -90), r_leg=(-22, 45, -90),
                view="side", facing=-1)
RUN = F.Pose((520, 470), 98, spine=(160, 162, 168), neck=165, l_arm=(-50, 30), r_arm=(45, 120), l_leg=(70, -10, 90), r_leg=(-35, -45, -20),
             view="side", facing=1)
RUN_L = F.Pose((560, 470), 98, spine=(200, 198, 192), neck=195, l_arm=(50, -30), r_arm=(-45, -120), l_leg=(-70, 10, -90), r_leg=(35, 45, 20),
               view="side", facing=-1)
SIT = F.Pose((470, 600), 104, spine=(178, 180, 184), neck=184, l_arm=(20, 80), r_arm=(10, 70), l_leg=(90, 0, 90), r_leg=(85, -5, 90),
             view="side", facing=1)
def _seated_on_floor(origin, H, thighs, **kw):
    """Floor-seated pose whose feet rest exactly on the floor through the bottom of the pelvis."""
    floor = origin[1] + 0.45 * H
    legs = []
    for th in thighs:
        knee_y = origin[1] + math.cos(math.radians(th)) * F.L["thigh"] * H
        c = (floor - knee_y) / (F.L["shin"] * H)
        legs.append((th, math.degrees(math.acos(max(-1.0, min(1.0, c)))), 90))  # shin down and slightly forward
    return F.Pose(origin, H, l_leg=legs[0], r_leg=legs[1], view="side", facing=1, **kw), floor


SIT_GROUND, SIT_FLOOR = _seated_on_floor((420, 780), 96, (112, 106), spine=(166, 160, 168), neck=168, l_arm=(70, 100), r_arm=(60, 95))
FLAMINGO = F.Pose((540, 520), 100, spine=(182, 178, 178), neck=180, l_arm=(30, 50), r_arm=(-20, -30), l_leg=(0, -2, 90), r_leg=(70, -50, 60),
                  view="side", facing=1)
PULL_A = F.Pose((330, 560), 88, spine=(200, 202, 196), neck=192, l_arm=(70, 80), r_arm=(65, 78), l_leg=(28, 15, 90), r_leg=(40, 25, 90),
                view="side", facing=1)
PULL_B = F.Pose((760, 560), 88, spine=(160, 158, 164), neck=168, l_arm=(-70, -80), r_arm=(-65, -78), l_leg=(-28, -15, -90), r_leg=(-40, -25, -90),
                view="side", facing=-1)
PUSH_A = F.Pose((380, 580), 88, spine=(150, 146, 148), neck=150, l_arm=(115, 95), r_arm=(110, 92), l_leg=(-25, -30, 80), r_leg=(20, -5, 90),
                view="side", facing=1)
PUSH_B = F.Pose((200, 600), 80, spine=(148, 144, 146), neck=148, l_arm=(118, 98), r_arm=(112, 96), l_leg=(-28, -30, 80), r_leg=(18, -6, 90),
                view="side", facing=1)
CROUCH = F.Pose((560, 640), 100, spine=(155, 160, 170), neck=168, l_arm=(60, 20), r_arm=(40, -10), l_leg=(110, -10, 90), r_leg=(60, -60, 70),
                view="side", facing=1)

LESSONS = {}

# ============================================================================================= H01-01 동세선
_g01 = CONTRA.gesture(support="l")
_i01 = gesture_through(REACH, ["l_hand", "l_wrist", "l_elbow", "l_shoulder", "chest", "pelvis", "r_knee", "r_ankle"])
LESSONS["H01-01"] = {
    "summary": "동세선은 자세 전체를 관통하는 한 줄의 흐름입니다. 머리부터 체중을 받는 발까지 이어지는 곡선 하나로 자세의 방향과 힘을 먼저 잡습니다.",
    "skill": "머리에서 지지발까지 자세 전체를 관통하는 동세선을 한 획으로 잡는 능력",
    "minutes": 15,
    "theory": (
        "### 동세선 — 자세를 한 줄로\n"
        "인체를 그릴 때 팔다리부터 그리면 뻣뻣한 인형이 됩니다. 먼저 자세 전체의 **흐름**을 한 줄로 잡습니다. 이 선을 **동세선(액션 라인)**이라고 합니다.\n\n"
        "**어디서 어디로**: 보통 머리 꼭대기에서 시작해 몸통 중심을 지나 **체중을 받는 발(지지발)**로 끝납니다. 팔을 뻗는 자세처럼 힘이 손끝으로 나가면 손끝에서 시작해 지지발로 이어집니다.\n\n"
        "**모양**\n"
        "- **C자**: 한쪽으로 활처럼 휜 자세(기대기, 뻗기).\n"
        "- **S자**: 위아래가 반대로 휜 자세(콘트라포스토, 걷기).\n"
        "- **곧은 선**: 긴장하거나 정지한 자세. 곧은 선만 쓰면 정적이므로, 대부분의 자세에서 약간의 곡선을 찾습니다.\n\n"
        "**한 획으로**: 여러 번 덧그리지 말고 팔 전체로 빠르게 한 번에 긋습니다(F01 팔 스트로크). 동세선은 정확한 윤곽이 아니라 **방향과 힘**입니다.\n\n"
        "**점검**: 선이 지지발에서 끝나는가? 선만 봐도 자세의 기울기와 힘의 방향이 느껴지는가?"
    ),
    "why": "동세선은 크로키·캐릭터 포즈·애니메이션의 첫 획입니다. 이 선이 살아 있으면 나머지 구조를 올려도 자세가 굳지 않습니다.",
    "review": "인물 사진 다섯 장에서 머리부터 지지발까지 동세선만 한 획씩 그어 보세요. 각 선이 C자인지 S자인지 적어 봅니다.",
    "steps": [
        ("1단계: 체중을 받는 발(지지발)을 찾습니다. 동세선은 이 발에서 끝납니다.",
         dp(CONTRA.mannequin(), GUIDE, 2) + dp(cross(CONTRA.j["l_ankle"], 16), ACCENT, 4)),
        ("2단계: 머리 꼭대기에서 출발해 몸통 중심을 지나는 흐름을 봅니다.",
         dp(CONTRA.mannequin(), GUIDE, 2) + dp([F.bezier(_g01)[:22]], GOOD, 4)),
        ("3단계: 지지발까지 한 획으로 이어 S자 동세선을 완성합니다.", dp(CONTRA.mannequin(), GUIDE, 2) + dp([F.bezier(_g01)], GOOD, 4) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 몸의 기울기와 상관없이 정수리에서 발 사이로 곧은 수직선을 그어 흐름이 사라진 예",
                dp(CONTRA.mannequin(), GUIDE, 2) + dp([[CONTRA.j["head_top"], (CONTRA.j["head_top"][0], CONTRA.j["l_ankle"][1])]], WRONG, 4) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹은 왼쪽 다리(화면 오른쪽)에 체중을 실은 자세입니다. 머리 꼭대기에서 몸통 중심을 지나 지지발 발목까지 동세선을 한 획으로 그으세요. 표시된 점은 시작점과 끝점입니다. " + CURVE_NOTE,
        "spec": _curves([_g01], CONTRA.mannequin(), key_points=[_g01[0], _g01[3]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위로 손을 뻗은 회색 마네킹의 동세선을 그리세요. 힘이 손끝으로 나가므로 들어 올린 손끝에서 시작해 몸통을 지나 체중을 받는 발 발목에서 끝납니다. " + CURVE_NOTE,
        "spec": _curves([_i01], REACH.mannequin()),
    },
    "demo": ["동세선"],
}

# ============================================================================================= H01-02 머리와 몸통 덩어리
_run_g = gesture_through(RUN, ["head_top", "head", "neck", "chest", "pelvis", "r_knee", "r_ankle"])
LESSONS["H01-02"] = {
    "summary": "동세선 위에 머리(달걀), 흉곽(큰 달걀), 골반(상자) 세 덩어리를 올립니다. 세 덩어리의 크기와 기울기만 맞아도 자세의 무게와 방향이 섭니다.",
    "skill": "동세선 위에 머리·흉곽·골반 세 덩어리를 크기와 기울기에 맞게 배치하는 능력",
    "minutes": 15,
    "theory": (
        "### 세 덩어리 — 머리·흉곽·골반\n"
        "인체의 몸통은 **휘지 않는 세 덩어리**와 그것을 잇는 **휘는 부분**(목, 허리)으로 볼 수 있습니다.\n"
        "- **머리**: 달걀 모양. 크기의 기준(머리 하나 = 1등신).\n"
        "- **흉곽**: 머리보다 큰 달걀(세로 약 머리 1.8개). 위가 좁고 아래가 넓게 기웁니다.\n"
        "- **골반**: 납작한 상자 또는 그릇. 흉곽보다 작고 좌우가 넓습니다.\n\n"
        "**동세선 위에 꿰기**: 세 덩어리의 중심을 동세선 위(또는 가까이)에 놓습니다. 덩어리의 **기울기**가 자세를 말합니다 — 흉곽과 골반이 서로 다른 방향으로 기울면 몸이 살아 움직입니다(F01 → H01-05).\n\n"
        "**크기 관계를 지킨다**: 흉곽이 머리보다 작거나 골반이 흉곽만 하면 인체로 읽히지 않습니다. 덩어리 크기는 머리 단위로 비교합니다.\n\n"
        "**점검**: 세 덩어리의 크기 순서(흉곽 > 골반 ≈ 머리 폭의 2배 > 머리)가 맞는가? 각 덩어리가 동세선의 흐름을 따라 기울었는가?"
    ),
    "why": "세 덩어리는 인체 구조의 뼈대입니다. 이후 팔다리·근육·옷 주름이 모두 이 덩어리의 방향을 따릅니다.",
    "review": "인물 사진에서 머리·흉곽·골반을 달걀과 상자로만 그려 보세요. 동세선을 먼저 긋고 그 위에 덩어리를 올립니다.",
    "steps": [
        ("1단계: 동세선과 세 덩어리의 중심 위치를 정합니다.", dp([F.bezier(_g01)], GUIDE, 2) + dp(crosses([CONTRA.j["head"], CONTRA.j["chest"], CONTRA.j["pelvis"]]), ACCENT, 3)),
        ("2단계: 머리(달걀)와 흉곽(큰 달걀)을 올립니다. 흉곽은 머리보다 훨씬 큽니다.", dp([F.bezier(_g01)], GUIDE, 2) + dp(CONTRA.masses()[:2], GOOD, 3)),
        ("3단계: 골반 상자를 기울여 올리면 몸통의 무게와 방향이 섭니다.", dp([F.bezier(_g01)], GUIDE, 2) + dp(CONTRA.masses(), GOOD, 3) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 흉곽을 머리만 하게 그리고 골반을 기울기 없이 수평으로 둬 몸통이 납작하고 뻣뻣한 예",
                dp([F.bezier(_g01)], GUIDE, 2) + dp([CONTRA.head_mass(), F.ellipse(CONTRA.j["chest"], 40, 52), [(470, 500), (610, 500), (600, 580), (480, 580), (470, 500)]], WRONG, 3) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 동세선과 십자 표시(머리·흉곽·골반 중심) 위에 세 덩어리를 그리세요: 머리 달걀, 머리보다 큰 흉곽 달걀(약간 기울어짐), 골반 상자(반대쪽으로 기울어짐). " + LINE_NOTE,
        "spec": _spec(CONTRA.masses(), [F.bezier(_g01)] + crosses([CONTRA.j["head"], CONTRA.j["chest"], CONTRA.j["pelvis"]]), tol=22.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 달리는 자세의 동세선(회색)과 덩어리 중심(십자) 위에 머리·흉곽·골반 덩어리를 그리세요. 상체가 앞으로 기울었으므로 세 덩어리도 함께 기웁니다. " + LINE_NOTE,
        "spec": _spec(RUN.masses(), [F.bezier(_run_g)] + crosses([RUN.j["head"], RUN.j["chest"], RUN.j["pelvis"]]), tol=22.0),
    },
    "demo": ["덩어리 {n}"],
}

# ============================================================================================= H01-03 골반 기울기
def _no_pelvis(p):
    j = p.j
    return [p.head_mass(), p.rib_mass(), [j["neck"], j["chin"]], [j["l_shoulder"], j["r_shoulder"]]] + \
        [[j[f"{s}_shoulder"], j[f"{s}_elbow"], j[f"{s}_wrist"], j[f"{s}_hand"]] for s in "lr"] + \
        [[j[f"{s}_knee"], j[f"{s}_ankle"], j[f"{s}_toe"]] for s in "lr"]


def _pelvis_target(p):
    j = p.j
    return [p.pelvis_mass(), [j["l_hip"], j["r_hip"]], [j["l_hip"], j["l_knee"]], [j["r_hip"], j["r_knee"]]]


LESSONS["H01-03"] = {
    "summary": "한쪽 다리에 체중을 실으면 그쪽 골반이 올라가고 반대쪽이 내려갑니다. 지지 다리 쪽이 높은 골반 기울기를 정확히 잡습니다.",
    "skill": "지지 다리에 따른 골반의 기울기 방향과 각도를 정확히 잡는 능력",
    "minutes": 15,
    "theory": (
        "### 골반 기울기 — 지지 다리 쪽이 올라간다\n"
        "두 다리에 똑같이 서 있으면 골반은 수평입니다. 하지만 사람은 대개 **한쪽 다리에 체중을 싣고** 섭니다.\n\n"
        "**원리**: 체중을 받는 다리(지지 다리)가 몸을 밀어 올리므로 **그쪽 엉덩이(고관절)가 높아지고**, 힘을 뺀 다리 쪽은 아래로 처집니다. 골반 상자가 지지 다리 쪽으로 높게 기웁니다.\n\n"
        "**그리는 순서**\n"
        "1. 지지 다리를 찾습니다(무릎이 펴지고 발이 몸의 중심 아래에 가까운 다리).\n"
        "2. 양쪽 고관절을 잇는 **골반선**을 지지 다리 쪽이 높게 긋습니다.\n"
        "3. 골반선에 맞춰 골반 상자를 기울이고, 고관절에서 무릎으로 넓적다리를 잇습니다.\n\n"
        "**흔한 오해**: 골반선을 수평으로 두면 체중이 실린 느낌이 사라지고 차렷 자세처럼 보입니다.\n\n"
        "**점검**: 지지 다리 쪽 고관절이 더 높은가? 넓적다리가 고관절에서 정확히 시작하는가?"
    ),
    "why": "골반 기울기는 서 있는 인물을 자연스럽게 만드는 가장 작은 차이입니다. 이 기울기가 어깨 기울기(H01-05)와 척추 곡선을 결정합니다.",
    "review": "거울 앞에서 한쪽 다리에 체중을 싣고 서서 바지 허리선이 어느 쪽으로 기우는지 관찰해 보세요.",
    "steps": [
        ("1단계: 무릎이 펴지고 발이 중심 아래에 있는 다리를 찾습니다(지지 다리).", dp(_no_pelvis(CONTRA), GUIDE, 2) + dp(cross(CONTRA.j["l_ankle"], 16), ACCENT, 4)),
        ("2단계: 양 고관절을 잇는 골반선을 지지 다리 쪽이 높게 긋습니다.", dp(_no_pelvis(CONTRA), GUIDE, 2) + dp([[CONTRA.j["l_hip"], CONTRA.j["r_hip"]]], GOOD, 4)),
        ("3단계: 골반 상자를 같은 기울기로 그리고 고관절에서 넓적다리를 잇습니다.", dp(_no_pelvis(CONTRA), GUIDE, 2) + dp(_pelvis_target(CONTRA), GOOD, 3) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 골반선을 반대로(힘을 뺀 다리 쪽을 높게) 기울여 체중이 엉뚱한 다리에 실린 것처럼 보이는 예",
                dp(_no_pelvis(CONTRA), GUIDE, 2) + dp([[(CONTRA.j["l_hip"][0], CONTRA.j["r_hip"][1]), (CONTRA.j["r_hip"][0], CONTRA.j["l_hip"][1])]], WRONG, 4) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "골반이 빠진 회색 마네킹에 골반을 그리세요: 양쪽 고관절(표시된 점)을 잇는 골반선, 그 기울기를 따른 골반 상자, 고관절에서 무릎까지의 넓적다리 두 개입니다. 체중은 화면 오른쪽 다리에 실렸습니다. " + LINE_NOTE,
        "spec": _spec(_pelvis_target(CONTRA), _no_pelvis(CONTRA), tol=22.0, key_points=[CONTRA.j["l_hip"], CONTRA.j["r_hip"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 이번에는 화면 왼쪽 다리에 체중을 실은 마네킹에 골반선·골반 상자·넓적다리 두 개를 그리세요. 지지 다리 쪽 고관절이 높습니다. " + LINE_NOTE,
        "spec": _spec(_pelvis_target(CONTRA_R), _no_pelvis(CONTRA_R), tol=22.0),
    },
    "demo": ["골반 {n}"],
}

# ============================================================================================= H01-04 척추의 흐름
def _spine_curves(p):
    """Two smooth curves through the spine joints: thoracic (neck → chest → waist) and lumbar (waist → pelvis)."""
    j = p.j
    back = 1 if p.facing == 1 else -1

    def off(q, k):
        a = math.radians(-p.ang["spine"][1] + 180)
        return (q[0] - back * k * p.H * math.cos(a), q[1] - back * k * p.H * math.sin(a))
    t0, t1, t2 = off(j["neck"], 0.15), off(j["chest"], 0.55), off(j["waist"], 0.35)
    l2 = off(j["pelvis"], 0.45)
    c1 = (2 * t1[0] - (t0[0] + t2[0]) / 2, 2 * t1[1] - (t0[1] + t2[1]) / 2)
    mid = ((t2[0] + l2[0]) / 2 + back * 0.12 * p.H, (t2[1] + l2[1]) / 2)
    return [[t0, c1, t2], [t2, mid, l2]], [t0, t1, t2, l2]


_sp_g, _lm_g = _spine_curves(SIDE_STAND)
_sp_i, _lm_i = _spine_curves(SIDE_BEND)
LESSONS["H01-04"] = {
    "summary": "옆에서 본 척추는 곧은 기둥이 아니라 목·등·허리에서 번갈아 휜 S자입니다. 등 쪽의 흐름을 두 곡선으로 잡아 자세의 탄력을 표현합니다.",
    "skill": "옆모습에서 척추의 S자 흐름(등은 볼록, 허리는 오목)을 곡선으로 잡는 능력",
    "minutes": 15,
    "theory": (
        "### 척추의 흐름 — 옆에서 본 S자\n"
        "척추는 정면에서는 곧게 보이지만 **옆에서 보면 S자**로 휘어 있습니다.\n"
        "- **목(경추)**: 앞으로 약간 볼록.\n"
        "- **등(흉추)**: 뒤로 볼록 — 흉곽을 감싸며 등이 둥글게 나옵니다.\n"
        "- **허리(요추)**: 앞으로 볼록 — 등 쪽에서 보면 허리가 오목하게 들어갑니다.\n"
        "- **엉덩이(천골)**: 다시 뒤로 나옵니다.\n\n"
        "**등선으로 그리기**: 인체를 그릴 때는 척추 자체보다 **등 표면의 흐름**을 봅니다. 목 뒤 → 볼록한 등 → 오목한 허리 → 엉덩이로 이어지는 두 개의 곡선으로 단순화합니다.\n\n"
        "**자세에 따라**: 앞으로 숙이면 허리의 오목함이 펴지고 등 전체가 하나의 큰 볼록 곡선이 됩니다. 뒤로 젖히면 허리가 더 깊게 들어갑니다.\n\n"
        "**점검**: 서 있는 옆모습에서 등이 볼록하고 허리가 오목한가? 숙인 자세에서 등과 허리가 하나의 큰 곡선으로 이어지는가?"
    ),
    "why": "척추의 흐름은 자세의 탄력과 성격(꼿꼿함, 구부정함, 당당함)을 결정합니다. 옆모습 인물의 설득력은 등선에서 나옵니다.",
    "review": "옆으로 선 사람, 앉아서 휴대폰을 보는 사람, 허리를 숙인 사람의 사진에서 등선만 따라 그려 비교해 보세요.",
    "steps": [
        ("1단계: 옆모습에서 목 뒤·등·허리·엉덩이의 기준점을 찾습니다.", dp(SIDE_STAND.mannequin(), GUIDE, 2) + dp(crosses(_lm_g), ACCENT, 3)),
        ("2단계: 목 뒤에서 허리까지 뒤로 볼록한 등 곡선을 긋습니다.", dp(SIDE_STAND.mannequin(), GUIDE, 2) + dp([F.bezier(_sp_g[0])], GOOD, 4)),
        ("3단계: 허리에서 엉덩이까지 오목하게 들어갔다 나오는 곡선을 이어 S자를 완성합니다.",
         dp(SIDE_STAND.mannequin(), GUIDE, 2) + dp([F.bezier(c) for c in _sp_g], GOOD, 4) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 등선을 곧은 직선으로 그어 인체가 판자처럼 뻣뻣해 보이는 예",
                dp(SIDE_STAND.mannequin(), GUIDE, 2) + dp([[_lm_g[0], _lm_g[3]]], WRONG, 4) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆으로 선 회색 마네킹의 등선을 두 곡선으로 그리세요: 목 뒤에서 허리까지 뒤로 볼록한 곡선, 허리에서 엉덩이까지 오목하게 들어갔다 나오는 곡선입니다. 표시된 점은 목 뒤·등·허리·엉덩이입니다. " + CURVE_NOTE,
        "spec": _curves(_sp_g, SIDE_STAND.mannequin(), tol=26.0, key_points=_lm_g),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 앞으로 숙인 회색 마네킹의 등선을 두 곡선으로 그리세요. 숙이면 허리의 오목함이 줄어 등과 허리가 하나의 큰 볼록한 흐름으로 이어집니다. " + CURVE_NOTE,
        "spec": _curves(_sp_i, SIDE_BEND.mannequin(), tol=26.0),
    },
    "demo": ["등선 {n}"],
}

# ============================================================================================= H01-05 어깨와 골반 관계
def _sides(p):
    j = p.j
    return [[j["l_shoulder"], j["l_hip"]], [j["r_shoulder"], j["r_hip"]]]


def _legs_hips(p):
    j = p.j
    return [[j["l_hip"], j["r_hip"]]] + [[j[f"{s}_hip"], j[f"{s}_knee"], j[f"{s}_ankle"], j[f"{s}_toe"]] for s in "lr"] + [p.head_mass(), [j["neck"], j["chin"]]]


def _arms_shoulders(p):
    j = p.j
    return [[j["l_shoulder"], j["r_shoulder"]]] + [[j[f"{s}_shoulder"], j[f"{s}_elbow"], j[f"{s}_wrist"], j[f"{s}_hand"]] for s in "lr"] + \
        [[j[f"{s}_knee"], j[f"{s}_ankle"], j[f"{s}_toe"]] for s in "lr"] + [p.head_mass(), [j["neck"], j["chin"]]]


LESSONS["H01-05"] = {
    "summary": "한쪽 다리에 체중을 실으면 골반과 어깨가 서로 반대 방향으로 기웁니다(콘트라포스토). 몸통 한쪽은 눌리고 반대쪽은 늘어나는 관계를 잡습니다.",
    "skill": "골반과 어깨의 반대 기울기와 몸통 양옆의 눌림·늘어남을 표현하는 능력",
    "minutes": 15,
    "theory": (
        "### 어깨와 골반 — 반대로 기운다\n"
        "한쪽 다리에 체중을 실으면 그쪽 골반이 올라갑니다(H01-03). 그러면 몸은 균형을 잡기 위해 **어깨를 반대쪽으로** 기울입니다. 이 관계를 고대 조각에서 온 말로 **콘트라포스토**라고 합니다.\n\n"
        "**몸통 양옆**\n"
        "- 어깨와 골반이 **가까워지는 쪽**: 옆구리가 **눌립니다**(짧아짐, 주름).\n"
        "- **멀어지는 쪽**: 옆구리가 **늘어납니다**(길어짐, 매끈).\n\n"
        "**그리는 순서**: 골반선 → 반대로 기운 어깨선 → 같은 쪽 어깨와 고관절을 잇는 두 옆선. 두 옆선의 길이 차이가 눌림과 늘어남입니다.\n\n"
        "**점검**: 어깨선과 골반선이 서로 반대로 기울었는가? 지지 다리 쪽 옆선이 더 짧은가?"
    ),
    "why": "콘트라포스토는 서 있는 인물을 자연스럽고 우아하게 만드는 가장 오래된 원리입니다. 패션 일러스트와 캐릭터 대기 자세의 기본입니다.",
    "review": "한쪽 다리에 체중을 싣고 거울을 보며 어깨선과 바지 허리선을 손가락으로 따라 기울기 방향을 확인해 보세요.",
    "steps": [
        ("1단계: 지지 다리 쪽이 높은 골반선을 확인합니다.", dp(_legs_hips(CONTRA), GUIDE, 2) + dp([[CONTRA.j["l_hip"], CONTRA.j["r_hip"]]], ACCENT, 4)),
        ("2단계: 어깨선을 골반과 반대 방향으로 기울여 긋습니다.", dp(_legs_hips(CONTRA), GUIDE, 2) + dp([[CONTRA.j["l_shoulder"], CONTRA.j["r_shoulder"]]], GOOD, 4)),
        ("3단계: 같은 쪽 어깨와 고관절을 이어 옆선을 그립니다. 지지 다리 쪽은 눌려 짧고, 반대쪽은 늘어나 깁니다.",
         dp(_legs_hips(CONTRA), GUIDE, 2) + dp([[CONTRA.j["l_shoulder"], CONTRA.j["r_shoulder"]]] + _sides(CONTRA), GOOD, 4) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 어깨를 골반과 같은 방향으로 기울여 몸 전체가 한쪽으로 쓰러지는 것처럼 보이는 예",
                dp(_legs_hips(CONTRA), GUIDE, 2) + dp([[(CONTRA.j["l_shoulder"][0], CONTRA.j["r_shoulder"][1]), (CONTRA.j["r_shoulder"][0], CONTRA.j["l_shoulder"][1])]], WRONG, 4) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 골반선과 다리, 머리가 주어졌습니다. 골반과 반대로 기운 어깨선을 긋고, 같은 쪽 어깨 끝과 고관절을 잇는 몸통 옆선 두 개를 그리세요. 표시된 점은 양 어깨 끝입니다. " + LINE_NOTE,
        "spec": _spec([[CONTRA.j["l_shoulder"], CONTRA.j["r_shoulder"]]] + _sides(CONTRA), _legs_hips(CONTRA), tol=22.0,
                      key_points=[CONTRA.j["l_shoulder"], CONTRA.j["r_shoulder"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 이번에는 어깨선과 팔(회색)이 주어집니다. 어깨와 반대로 기운 골반선을 긋고, 몸통 옆선 두 개를 그리세요. 체중은 화면 왼쪽 다리에 실렸습니다. " + LINE_NOTE,
        "spec": _spec([[CONTRA_R.j["l_hip"], CONTRA_R.j["r_hip"]]] + _sides(CONTRA_R), _arms_shoulders(CONTRA_R), tol=22.0),
    },
    "demo": ["선 {n}"],
}

# ============================================================================================= H01-06 기본 신체 비례
_top06, _H06 = 100.0, 110.0
_ticks06 = [[(450, _top06 + k * _H06), (630, _top06 + k * _H06)] for k in range(1, 9)]
_ref06 = [F.ellipse((540, _top06 + _H06 / 2), 0.38 * _H06, 0.5 * _H06), [(540, _top06), (540, _top06 + 8 * _H06)], [(380, _top06 + 8 * _H06), (700, _top06 + 8 * _H06)]]
_top06i, _H06i = 160.0, 140.0
_ticks06i = [[(420, _top06i + k * _H06i), (660, _top06i + k * _H06i)] for k in range(1, 7)]
_ref06i = [F.ellipse((540, _top06i + _H06i / 2), 0.45 * _H06i, 0.5 * _H06i), [(540, _top06i), (540, _top06i + 6 * _H06i)], [(360, _top06i + 6 * _H06i), (720, _top06i + 6 * _H06i)]]
_canon = [(1, "턱"), (2, "가슴(젖꼭지)"), (3, "배꼽"), (4, "가랑이"), (5, "넓적다리 중간"), (6, "무릎 아래"), (7, "정강이"), (8, "발바닥")]

LESSONS["H01-06"] = {
    "summary": "머리 높이를 단위로 몸 전체를 재면 비례가 흔들리지 않습니다. 8등신 기준표의 눈금(턱·가슴·배꼽·가랑이·무릎)을 직접 재서 표시합니다.",
    "skill": "머리 단위로 신체 비례 눈금을 재고 주요 위치를 표시하는 능력",
    "minutes": 15,
    "theory": (
        "### 기본 신체 비례 — 머리로 잰다\n"
        "인체의 길이는 **머리 높이(정수리~턱)를 한 단위**로 재면 편합니다. 이를 'n등신'이라고 부릅니다.\n\n"
        "**8등신 기준표**(그리기용 이상화 기준)\n"
        + "\n".join(f"- {k}등신: {name}" for k, name in _canon) + "\n\n"
        "**실제 사람은 다양하다**: 실제 성인은 대체로 7~7.5등신이며 체형·나이·개인에 따라 다릅니다. 8등신은 '정답'이 아니라 **재는 도구**입니다. 어린이는 머리가 상대적으로 커서 등신 수가 작고, 캐릭터 그림에서는 6등신·3등신처럼 의도적으로 바꾸기도 합니다.\n\n"
        "**재는 법**: 머리를 먼저 그리고, 그 높이를 연필이나 손가락으로 잰 뒤 아래로 같은 간격을 옮겨 눈금을 찍습니다. 전체 키를 먼저 정했다면 등신 수로 나눕니다.\n\n"
        "**점검**: 눈금 간격이 모두 머리 높이와 같은가? 가랑이가 키의 절반(4등신) 근처에 오는가?"
    ),
    "why": "비례 눈금은 크로키와 캐릭터 디자인에서 다리가 짧아지거나 머리가 커지는 실수를 막는 가장 빠른 점검 도구입니다.",
    "review": "전신 사진에서 머리 높이를 재고 몸 전체가 몇 등신인지 세어 보세요. 사람마다 다른 것을 확인합니다.",
    "steps": [
        ("1단계: 머리를 그리고 정수리부터 턱까지를 한 단위로 정합니다.", dp(_ref06[:2], INK, 3) + dp([[(660, _top06), (660, _top06 + _H06)]], ACCENT, 3)),
        ("2단계: 같은 간격으로 아래로 눈금을 옮겨 찍습니다.", dp(_ref06, INK, 2) + dp(_ticks06[:4], GOOD, 3)),
        ("3단계: 8개의 눈금을 모두 표시하고 주요 위치(가슴·배꼽·가랑이·무릎)를 확인합니다.", dp(_ref06, INK, 2) + dp(_ticks06, GOOD, 3) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 눈대중으로 눈금을 찍어 아래로 갈수록 간격이 좁아져 다리가 짧아진 예",
                dp(_ref06, INK, 2) + dp([[(450, _top06 + y), (630, _top06 + y)] for y in (110, 220, 320, 410, 490, 560, 620, 670)], WRONG, 3) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 머리 높이를 한 단위로, 중심선을 따라 아래로 8등신 눈금 8개(가로선)를 정확히 같은 간격으로 그으세요. 마지막 눈금은 바닥선과 겹칩니다. " + LINE_NOTE,
        "spec": _spec(_ticks06, _ref06, tol=14.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 머리가 큰 6등신 캐릭터 비례를 재 보세요. 회색 머리 높이를 단위로 중심선을 따라 눈금 6개(가로선)를 같은 간격으로 긋습니다. 마지막 눈금은 바닥입니다. " + LINE_NOTE,
        "spec": _spec(_ticks06i, _ref06i, tol=14.0),
    },
    "demo": ["{n}등신 눈금"],
}

# ============================================================================================= H01-07 지지발과 무게중심
def _plumb(p, support, ground_y):
    j = p.j
    foot = [j[f"{support}_ankle"], j[f"{support}_toe"]]
    xs = [q[0] for q in foot]
    pad = 0.2 * p.H
    return [[j["neck"], (j["neck"][0], ground_y)], [(min(xs) - pad, ground_y), (max(xs) + pad, ground_y)]]


_gy07 = CONTRA.j["l_ankle"][1] + 6
_gy07i = FLAMINGO.j["l_ankle"][1] + 6
LESSONS["H01-07"] = {
    "summary": "서 있는 사람이 넘어지지 않으려면 목 아래 오목한 곳에서 내린 수직선이 체중을 받는 발 위에 떨어져야 합니다. 수직선과 지지면으로 균형을 점검합니다.",
    "skill": "목 밑점에서 내린 수직선과 지지면으로 서 있는 자세의 균형을 점검하는 능력",
    "minutes": 15,
    "theory": (
        "### 지지발과 무게중심 — 수직선 하나로 점검\n"
        "서 있는 자세가 넘어질 것처럼 보이는 이유는 대개 **무게중심이 발 위에 있지 않기** 때문입니다.\n\n"
        "**목 밑점 수직선**: 그림에서는 몸 전체의 무게중심 대신 **목 아래 오목한 점(쇄골 사이)**에서 바닥까지 **수직선**을 내려 점검합니다. 가만히 서 있는 자세에서 이 선은 **체중을 받는 발(지지발)** 위, 또는 두 발 사이의 지지면 안에 떨어집니다.\n\n"
        "**지지면**: 바닥에 닿은 발이 만드는 영역입니다. 한 발로 서면 그 발 하나, 두 발로 서면 두 발과 그 사이입니다.\n\n"
        "**움직임은 예외**: 걷기·달리기·밀기처럼 움직이는 자세는 일부러 무게중심을 지지면 밖으로 내보내 '넘어지며 나아가는' 힘을 만듭니다(H01-10, 11). 정지 자세에서만 이 점검을 그대로 씁니다.\n\n"
        "**점검**: 수직선이 정확히 수직인가? 지지발(지지면) 안에 떨어지는가?"
    ),
    "why": "균형 점검은 서 있는 인물이 '떠 보이거나 쓰러져 보이는' 문제를 가장 빨리 찾아냅니다. 캐릭터 대기 자세와 패션 일러스트의 기본입니다.",
    "review": "한 발로 서서 거울을 보세요. 목 밑점에서 수직으로 내린 선이 딛고 있는 발 위로 떨어지는지 확인합니다.",
    "steps": [
        ("1단계: 목 아래 오목한 점(쇄골 사이)을 찾습니다.", dp(CONTRA.mannequin(), GUIDE, 2) + dp(cross(CONTRA.j["neck"], 16), ACCENT, 4) + dp(ground(_gy07), INK, 2)),
        ("2단계: 그 점에서 바닥까지 정확한 수직선을 내립니다.", dp(CONTRA.mannequin(), GUIDE, 2) + dp(ground(_gy07), INK, 2) + dp(_plumb(CONTRA, "l", _gy07)[:1], GOOD, 4)),
        ("3단계: 지지발 아래 지지면을 표시하고, 수직선이 그 안에 떨어지는지 확인합니다.",
         dp(CONTRA.mannequin(), GUIDE, 2) + dp(ground(_gy07), INK, 2) + dp(_plumb(CONTRA, "l", _gy07), GOOD, 4) + check_at(800, 300)),
    ],
    "mistake": ("흔한 실수: 상체를 지지발 밖으로 기울여 그려 수직선이 발 밖에 떨어지고 인물이 쓰러질 것처럼 보이는 예",
                dp(F.Pose((540, 540), 104, spine=(200, 205, 205), neck=205, l_leg=(-6, 2, 95), r_leg=(12, -2, -80), l_arm=(20, 20), r_arm=(-20, -20)).mannequin(), GUIDE, 2)
                + dp([[(300, 200), (300, _gy07)]], WRONG, 4) + dp(ground(_gy07), INK, 2) + cross_at(800, 300)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹의 목 아래 오목한 점(표시된 점)에서 바닥선까지 수직선을 내리고, 체중을 받는 발(화면 오른쪽) 아래에 지지면을 가로선으로 표시하세요. 수직선이 지지면 안에 떨어지는지 확인합니다. " + LINE_NOTE,
        "spec": _spec(_plumb(CONTRA, "l", _gy07), CONTRA.mannequin() + ground(_gy07), tol=18.0, key_points=[CONTRA.j["neck"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 한 발로 선 옆모습 마네킹의 목 밑점에서 바닥까지 수직선을 내리고, 딛고 있는 발 아래에 지지면을 표시하세요. " + LINE_NOTE,
        "spec": _spec(_plumb(FLAMINGO, "l", _gy07i), FLAMINGO.mannequin() + ground(_gy07i), tol=18.0),
    },
    "demo": ["{n}"],
}


# ============================================================================================= H01-08~11 자세 구성
def _pose_lesson(lid, g_pose, i_pose, g_extra, i_extra, meta, g_support="l", i_support="l"):
    g_gest = g_pose.gesture(support=g_support)
    i_gest = i_pose.gesture(support=i_support)
    g_ref = [F.bezier(g_gest)] + crosses(g_pose.joint_points()) + g_extra
    i_ref = [F.bezier(i_gest)] + crosses(i_pose.joint_points()) + i_extra
    LESSONS[lid] = {
        **meta["text"],
        "steps": [
            (meta["steps"][0], dp(g_extra, INK, 2) + dp([F.bezier(g_gest)], ACCENT, 3) + dp(crosses(g_pose.joint_points(), 10), GUIDE, 2)),
            (meta["steps"][1], dp(g_extra, INK, 2) + dp([F.bezier(g_gest)], GUIDE, 2) + dp(g_pose.masses(), GOOD, 3)),
            (meta["steps"][2], dp(g_extra, INK, 2) + dp(g_pose.mannequin(), GOOD, 3) + check_at(860, 200)),
        ],
        "mistake": (meta["mistake"][0], dp(g_extra, INK, 2)
                    + dp(meta["mistake"][1].mannequin() if hasattr(meta["mistake"][1], "mannequin") else meta["mistake"][1], WRONG, 3) + cross_at(860, 200)),
        "G": {"policy": "OBJECTIVE", "guide": "KEY_POINTS", "instructions": meta["G"] + " " + LINE_NOTE,
              "spec": _spec(g_pose.mannequin(), g_ref, tol=24.0)},
        "I": {"policy": "OBJECTIVE", "instructions": meta["I"] + " " + LINE_NOTE, "spec": _spec(i_pose.mannequin(), i_ref, tol=26.0)},
        "demo": ["마네킹 {n}"],
    }


def _distorted(p, legs=1.0, arms=1.0):
    """Mannequin drawn with wrong limb lengths (for mistake diagrams): legs and arms scaled from hip/shoulder."""
    j = p.j
    out = p.masses() + [[j["neck"], j["chin"]], [j["l_shoulder"], j["r_shoulder"]], [j["l_hip"], j["r_hip"]]]
    for side in "lr":
        for root, chain, k in ((f"{side}_shoulder", ["elbow", "wrist", "hand"], arms), (f"{side}_hip", ["knee", "ankle", "toe"], legs)):
            o = j[root]
            out.append([o] + [(o[0] + (j[f"{side}_{n}"][0] - o[0]) * k, o[1] + (j[f"{side}_{n}"][1] - o[1]) * k) for n in chain])
    return out


_chair09 = [[(330, 620), (610, 620)], [(340, 620), (340, 900)], [(600, 620), (600, 900)], [(340, 620), (340, 380)]]
_floor = lambda p, s="l": ground(max(p.j[f"{s}_ankle"][1], p.j[f"{s}_toe"][1]) + 8)  # noqa: E731

_pose_lesson("H01-08", CONTRA, HIPS, ground(CONTRA.j["l_ankle"][1] + 8), ground(HIPS.j["r_ankle"][1] + 8), {
    "text": {
        "summary": "동세선 → 세 덩어리 → 관절을 잇는 팔다리 순서로 서 있는 자세의 마네킹을 세웁니다. 관절 위치를 지키면 길이와 균형이 흔들리지 않습니다.",
        "skill": "동세선과 관절 위치를 따라 서 있는 자세의 마네킹을 순서대로 세우는 능력",
        "minutes": 20,
        "theory": (
            "### 서 있는 자세 — 순서대로 세운다\n"
            "지금까지 배운 것을 순서대로 쌓아 서 있는 인물을 만듭니다.\n"
            "1. **동세선**(H01-01): 머리에서 지지발까지의 흐름.\n"
            "2. **세 덩어리**(H01-02): 머리·흉곽·골반. 골반은 지지 다리 쪽이 높게(H01-03), 어깨는 반대로(H01-05).\n"
            "3. **관절 점**: 어깨·팔꿈치·손목, 고관절·무릎·발목을 점으로 찍습니다. 위팔과 아래팔, 넓적다리와 정강이의 **길이 비율**을 유지합니다(위팔 ≈ 머리 1.5개, 넓적다리 ≈ 머리 2개).\n"
            "4. **팔다리 잇기**: 관절 점을 선으로 잇고, 발과 손의 방향을 표시합니다.\n\n"
            "**마네킹은 비계다**: 이 단계에서는 근육이나 옷을 그리지 않습니다. 비계가 맞아야 살을 붙였을 때 자세가 무너지지 않습니다.\n\n"
            "**점검**: 지지발이 수직선 아래에 있는가(H01-07)? 좌우 팔다리 길이가 같은 비율인가?"
        ),
        "why": "마네킹 구성은 모든 인물화의 출발점입니다. 이후 해부학(H02), 손발(H04), 옷(H05)이 모두 이 비계 위에 올라갑니다.",
        "review": "서 있는 인물 사진 세 장을 마네킹(동세선·덩어리·관절선)으로만 3분 안에 그려 보세요.",
    },
    "steps": ["1단계: 동세선과 관절 점의 위치를 확인합니다.", "2단계: 머리·흉곽·골반 덩어리를 올립니다.", "3단계: 관절 점을 이어 팔다리와 손발을 그려 마네킹을 완성합니다."],
    "mistake": ("흔한 실수: 관절 점을 무시하고 다리를 몸통보다 짧게, 팔을 너무 길게 그려 비례가 무너진 마네킹",
                _distorted(F.Pose((540, 600), 104, pelvis_tilt=0, spine=(180, 180, 180), l_arm=(15, 15), r_arm=(-15, -15), l_leg=(-3, 0, 90), r_leg=(3, 0, -90)), legs=0.6, arms=1.35)),
    "G": "회색 동세선과 관절 십자 표시를 따라 서 있는 자세의 마네킹을 그리세요: 머리·흉곽·골반 덩어리, 어깨선·골반선, 목, 팔(어깨-팔꿈치-손목-손), 다리(고관절-무릎-발목-발끝).",
    "I": "가이드 없이, 허리에 손을 얹고 선 자세의 마네킹을 같은 방법으로 그리세요. 회색 동세선과 관절 십자 표시가 기준입니다.",
}, i_support="r")

_pose_lesson("H01-09", SIT, SIT_GROUND, _chair09, ground(SIT_FLOOR), {
    "text": {
        "summary": "앉으면 체중이 엉덩이와 의자(또는 바닥)로 옮겨 가고, 넓적다리가 수평에 가까워집니다. 지지면이 바뀐 자세의 마네킹을 세웁니다.",
        "skill": "체중이 엉덩이로 옮겨 간 앉은 자세의 마네킹을 지지면에 맞게 세우는 능력",
        "minutes": 20,
        "theory": (
            "### 앉은 자세 — 지지면이 바뀐다\n"
            "앉으면 체중을 받는 곳이 발에서 **엉덩이(좌골)**로 옮겨 갑니다. 지지면이 의자나 바닥이 되므로 자세의 균형을 다시 봐야 합니다.\n\n"
            "**의자에 앉기(옆모습)**\n"
            "- 골반이 의자 면에 **얹힙니다**. 골반 아래쪽이 의자 높이와 맞아야 합니다.\n"
            "- 넓적다리는 **수평에 가깝게** 앞으로, 정강이는 바닥으로 거의 수직.\n"
            "- 무릎 높이 ≈ 의자 높이. 넓적다리가 짧아 보이면 단축(H01-13)을 의심합니다.\n\n"
            "**바닥에 앉기**: 골반이 바닥에 닿고 무릎이 위로 올라옵니다. 팔로 무릎을 감싸면 동세선이 등을 따라 둥글게(C자) 휩니다.\n\n"
            "**상체는 자유롭다**: 앉으면 다리가 체중을 받지 않으므로 상체를 기대거나 숙이는 변화가 많습니다. 등선의 흐름(H01-04)을 같이 봅니다.\n\n"
            "**점검**: 골반이 지지면(의자·바닥)에 닿아 있는가? 넓적다리 길이가 서 있을 때와 같은 비율인가?"
        ),
        "why": "앉은 자세는 일상 장면·만화·초상화에서 가장 많이 그리는 자세입니다. 골반이 의자에 얹히지 않으면 인물이 떠 보입니다.",
        "review": "의자에 앉은 사람과 바닥에 앉은 사람 사진을 마네킹으로 그리고, 골반이 지지면에 닿는 위치를 표시해 보세요.",
    },
    "steps": ["1단계: 의자 면과 골반이 얹힐 위치, 동세선을 확인합니다.", "2단계: 골반을 의자 면에 얹고 흉곽과 머리를 올립니다.", "3단계: 넓적다리를 수평으로, 정강이를 바닥으로 내려 마네킹을 완성합니다."],
    "mistake": ("흔한 실수: 골반을 의자 위에 띄우고 넓적다리를 아래로 기울여 그려 의자에서 미끄러지는 것처럼 보이는 예",
                F.Pose((470, 520), 104, spine=(178, 180, 184), neck=184, l_arm=(20, 80), r_arm=(10, 70), l_leg=(50, 0, 90), r_leg=(45, -5, 90), view="side", facing=1)),
    "G": "회색 의자에 앉은 옆모습 마네킹을 동세선과 관절 십자 표시를 따라 그리세요: 덩어리 셋, 목, 팔, 의자 면에 수평으로 놓인 넓적다리와 바닥으로 내려간 정강이·발.",
    "I": "가이드 없이, 바닥에 앉아 두 팔로 무릎을 감싼 옆모습 마네킹을 그리세요. 골반은 바닥에 닿고 무릎은 위로 올라옵니다. 회색 동세선과 관절 표시가 기준입니다.",
})

_pose_lesson("H01-10", WALK, WALK_L, _floor(WALK), _floor(WALK_L), {
    "text": {
        "summary": "걷기는 앞으로 넘어지다 다리로 받기를 반복하는 동작입니다. 앞으로 뻗은 다리와 반대쪽 팔이 함께 나가는 교차를 지켜 걷는 마네킹을 세웁니다.",
        "skill": "다리와 반대쪽 팔이 교차하는 걷기 자세의 마네킹을 세우는 능력",
        "minutes": 20,
        "theory": (
            "### 걷는 자세 — 넘어지며 받는다\n"
            "걷기는 몸을 앞으로 약간 넘어뜨리고 다리를 내밀어 받는 동작의 반복입니다.\n\n"
            "**접지 자세(가장 잘 읽히는 순간)**: 앞발 뒤꿈치가 막 땅에 닿고 뒷발 앞꿈치가 땅을 밀고 있는 순간. 다리가 거꾸로 된 V자를 만들어 걷는 동작이 가장 분명하게 읽힙니다.\n\n"
            "**팔과 다리의 교차**: 오른다리가 앞으로 나가면 **왼팔**이 앞으로 나갑니다. 같은 쪽 팔다리가 함께 나가면 로봇처럼 어색합니다.\n\n"
            "**지나가는 자세**: 한 다리로 몸을 받치고 다른 다리가 무릎을 굽혀 앞으로 지나가는 순간. 이때 몸이 가장 높이 올라갑니다.\n\n"
            "**점검**: 앞으로 나간 다리와 반대쪽 팔이 함께 앞에 있는가? 뒷다리의 무릎은 뒤로만 접혔는가(무릎이 반대로 꺾이지 않음)?"
        ),
        "why": "걷기는 인물이 등장하는 모든 장면의 기본 동작이고 애니메이션의 첫 과제입니다. 교차가 틀리면 바로 어색함이 드러납니다.",
        "review": "걷는 사람 동영상을 멈춰 접지 자세와 지나가는 자세를 찾아 각각 마네킹으로 그려 보세요.",
    },
    "steps": ["1단계: 접지 자세의 동세선과 관절 위치를 확인합니다.", "2단계: 덩어리를 올리고, 몸이 앞으로 약간 기운 것을 확인합니다.", "3단계: 앞다리와 반대쪽 팔이 앞으로 나가도록 팔다리를 이어 완성합니다."],
    "mistake": ("흔한 실수: 앞으로 나간 다리와 같은 쪽 팔을 앞으로 내밀어 로봇처럼 걷는 예",
                F.Pose((540, 500), 104, spine=(176, 178, 180), neck=178, l_arm=(25, 60), r_arm=(-25, -5), l_leg=(25, 10, 95), r_leg=(-20, -35, 60), view="side", facing=1)),
    "G": "회색 동세선과 관절 표시를 따라 오른쪽으로 걷는 접지 자세의 옆모습 마네킹을 그리세요. 앞다리와 반대쪽 팔이 함께 앞으로 나갑니다.",
    "I": "가이드 없이, 왼쪽으로 걷는 '지나가는 자세'의 마네킹을 그리세요. 한 다리로 서고 다른 다리는 무릎을 굽혀 앞으로 지나갑니다. 회색 동세선과 관절 표시가 기준입니다.",
}, g_support="l", i_support="l")

_pose_lesson("H01-11", RUN, RUN_L, _floor(RUN, "r"), _floor(RUN_L, "r"), {
    "text": {
        "summary": "달리기는 두 발이 모두 땅에서 떨어지는 순간이 있는 동작입니다. 상체가 앞으로 크게 기울고 팔다리가 크게 접히는 달리기 마네킹을 세웁니다.",
        "skill": "상체 기울기와 크게 접힌 팔다리로 달리기 자세의 마네킹을 세우는 능력",
        "minutes": 20,
        "theory": (
            "### 달리는 자세 — 크게 기울고 크게 접힌다\n"
            "걷기와 달리기의 차이는 **두 발이 모두 공중에 뜨는 순간**이 있느냐입니다. 그래서 달리기는 걷기보다 모든 것이 커집니다.\n\n"
            "**특징**\n"
            "- **상체 기울기**: 몸이 앞으로 크게 기웁니다. 빠를수록 더 기웁니다. 동세선이 앞으로 강하게 기울어진 직선 또는 C자가 됩니다.\n"
            "- **미는 다리**: 땅을 밀어내는 뒷다리가 길게 펴져 동세선과 이어집니다.\n"
            "- **앞다리**: 무릎이 높이 올라오고 정강이가 접힙니다.\n"
            "- **팔**: 팔꿈치를 약 90° 굽혀 다리와 반대로 크게 흔듭니다.\n\n"
            "**균형이 아니라 추진**: 정지 자세와 달리 무게중심이 지지발 **앞**에 있어야 앞으로 나아가는 느낌이 납니다(H01-07의 예외).\n\n"
            "**점검**: 상체가 충분히 앞으로 기울었는가? 미는 다리와 상체가 하나의 동세선으로 이어지는가? 팔다리가 반대로 교차하는가?"
        ),
        "why": "달리기는 액션 장면의 기본 동작입니다. 상체를 세워 그리면 달리는 것이 아니라 걷는 것처럼 보입니다.",
        "review": "육상 선수 사진에서 미는 다리부터 머리까지 동세선을 긋고, 상체 기울기 각도를 걷는 사람과 비교해 보세요.",
    },
    "steps": ["1단계: 앞으로 크게 기운 동세선과 미는 다리를 확인합니다.", "2단계: 기울어진 동세선을 따라 덩어리를 올립니다.", "3단계: 앞다리는 높이 접고 팔은 반대로 크게 흔들어 완성합니다."],
    "mistake": ("흔한 실수: 상체를 꼿꼿이 세우고 다리만 벌려 달리는 것이 아니라 걷는 것처럼 보이는 예",
                F.Pose((520, 470), 98, spine=(182, 180, 180), neck=180, l_arm=(-30, 30), r_arm=(30, 100), l_leg=(40, -10, 90), r_leg=(-30, -45, -20), view="side", facing=1)),
    "G": "회색 동세선과 관절 표시를 따라 오른쪽으로 달리는 옆모습 마네킹을 그리세요. 상체가 앞으로 크게 기울고, 미는 뒷다리는 길게 펴지며, 앞다리 무릎은 높이 올라옵니다.",
    "I": "가이드 없이, 왼쪽으로 달리는 마네킹을 같은 원리로 그리세요. 회색 동세선과 관절 표시가 기준입니다.",
}, g_support="r", i_support="r")

# ============================================================================================= H01-12 몸통 비틀기
_cam12 = Camera(20, 12, 150, 540, 900)


def _torso(rib_yaw, pelvis_yaw):
    rib = s3.box(2.0, 2.2, 1.2).rotated_y(rib_yaw).moved(0, 3.2, 0)
    pel = s3.box(1.8, 1.0, 1.1).rotated_y(pelvis_yaw).moved(0, 1.2, 0)
    return [rib, pel]


def _front_midline(box, cam):
    """Vertical centre line of the box's widest camera-facing side face (its 'front')."""
    best, best_w = None, -1.0
    for f in box.faces:
        n = box.normal(f)
        if abs(n[1]) > 0.5 or not cam.facing_at(n, s3._face_centroid(box, f)):
            continue
        vs = [box.verts[i] for i in f]
        w = max(math.dist((p[0], p[2]), (q[0], q[2])) for p in vs for q in vs)
        if w > best_w:
            best, best_w = vs, w
    top = [v for v in best if v[1] > sum(q[1] for q in best) / len(best)]
    bot = [v for v in best if v[1] <= sum(q[1] for q in best) / len(best)]
    mid = lambda vs: tuple(sum(v[i] for v in vs) / len(vs) for i in range(3))  # noqa: E731
    return [cam.project(mid(top)), cam.project(mid(bot))]


def _twist_lines(rib_yaw, pelvis_yaw):
    solids = _torso(rib_yaw, pelvis_yaw)
    return s3.scene_lines(solids, _cam12), [_front_midline(b, _cam12) for b in solids]


_tw_g, _mid_g = _twist_lines(35, -15)
_tw_i, _mid_i = _twist_lines(-30, 20)
_flat12, _ = _twist_lines(10, 10)
LESSONS["H01-12"] = {
    "summary": "몸통을 비틀면 흉곽과 골반이 서로 다른 방향을 봅니다. 두 덩어리를 각자의 방향으로 돌린 상자로 그리고, 앞 중심선이 휘어 이어지는 것을 잡습니다.",
    "skill": "흉곽과 골반을 서로 다른 방향의 상자로 그려 몸통 비틀기를 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 몸통 비틀기 — 두 상자가 다른 곳을 본다\n"
        "흉곽과 골반은 허리(요추)로 이어져 있어 **서로 다른 방향으로 돌 수 있습니다**. 공을 던지거나 뒤를 돌아볼 때 몸통이 비틀립니다.\n\n"
        "**상자로 단순화**: 흉곽과 골반을 각각 상자로 그리면 방향이 분명해집니다(F03 입체). 앞면이 어느 쪽을 보는지, 옆면이 얼마나 보이는지가 회전 각도를 말해 줍니다.\n\n"
        "**앞 중심선**: 상자 앞면의 세로 중심선(가슴 중심, 배꼽-가랑이 선)을 그리면 두 상자의 방향 차이가 바로 보입니다. 실제 몸에서는 이 중심선이 허리에서 **휘어 이어집니다**.\n\n"
        "**한계**: 흉곽과 골반의 회전 차이는 보통 40~50° 안팎입니다. 그 이상 비틀려 보이면 부자연스럽습니다.\n\n"
        "**점검**: 두 상자의 앞면 방향이 다른가? 각 상자의 앞 중심선이 그 상자의 앞면 가운데를 지나는가?"
    ),
    "why": "비틀기는 정적인 인물에 움직임과 긴장을 더하는 가장 효과적인 방법입니다. 스포츠·액션·뒤돌아보는 장면에 필수입니다.",
    "review": "공을 던지는 사람 사진에서 흉곽과 골반을 상자로 그리고 각 상자의 앞 중심선을 표시해 회전 차이를 확인해 보세요.",
    "steps": [
        ("1단계: 비틀지 않은 상태 — 흉곽과 골반 상자가 같은 방향을 봅니다.", dp(_flat12, INK, 3)),
        ("2단계: 흉곽 상자를 한쪽으로 돌리고, 골반 상자는 반대쪽으로 약간 돌립니다.", dp(_tw_g, GOOD, 3)),
        ("3단계: 각 상자의 앞 중심선을 그려 두 방향의 차이를 확인합니다.", dp(_tw_g, INK, 3) + dp(_mid_g, GOOD, 4) + check_at(860, 200)),
    ],
    "mistake": ("흔한 실수: 흉곽만 돌리고 골반 상자는 그대로 둬 허리가 끊어진 것처럼 보이고 중심선이 이어지지 않는 예",
                dp(_twist_lines(70, 0)[0], WRONG, 3) + cross_at(860, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "흉곽 상자는 오른쪽으로 약 35°, 골반 상자는 왼쪽으로 약 15° 돈 비틀린 몸통을 그리세요: 두 상자의 보이는 모서리와 각 상자 앞면의 세로 중심선입니다. " + LINE_NOTE,
        "spec": _spec(_tw_g + _mid_g, [], tol=24.0, key_points=[p for m in _mid_g for p in m]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 반대로 비튼 몸통을 그리세요: 흉곽은 왼쪽으로 약 30°, 골반은 오른쪽으로 약 20° 돌았습니다. 두 상자의 보이는 모서리와 앞 중심선을 그립니다. 회색 십자는 두 중심선의 양 끝입니다. " + LINE_NOTE,
        "spec": _spec(_tw_i + _mid_i, crosses([p for m in _mid_i for p in m]), tol=26.0),
    },
    "demo": ["선 {n}"],
}

# ============================================================================================= H01-13 단축 자세
_LYING_ANCHORS = [(0, 0.24, 2.4), (0, 0.2, 1.05), (-0.216, 0.16, 0.1), (0.216, 0.16, 0.1), (-0.234, 0.12, -0.6), (0.234, 0.12, -0.6)]


def _lying(cam):
    head = s3.sphere(0.24).moved(0, 0.24, 2.4)
    chest = s3.box(0.75, 0.42, 0.8).moved(0, 0.25, 1.7)
    pelvis = s3.box(0.65, 0.36, 0.45).moved(0, 0.2, 1.05)
    legs = [F4.cyl_between((x, 0.18, 0.85), (x * 1.2, 0.16, 0.1), 0.13) for x in (-0.18, 0.18)] + \
           [F4.cyl_between((x * 1.2, 0.16, 0.1), (x * 1.3, 0.12, -0.6), 0.1) for x in (-0.18, 0.18)]
    solids = [head, chest, pelvis] + legs
    return s3.scene_lines(solids, cam)


_cam13g = PCam(eye=(0.0, 1.1, -1.6), pitch=-24, focal=820, cx=540, cy=360)
_cam13i = PCam(eye=(0.2, 1.9, 3.6), yaw=180, pitch=-42, focal=700, cx=540, cy=330)
_fs_g, _fs_i = _lying(_cam13g), _lying(_cam13i)
# Placement anchors: head centre, pelvis centre, both knees, both feet (fix camera, scale and position).
_anc13g = [_cam13g.project(p) for p in _LYING_ANCHORS]
_anc13i = [_cam13i.project(p) for p in _LYING_ANCHORS]
_side13 = _lying(PCam(eye=(3.2, 0.6, 1.0), yaw=-90, pitch=-8, focal=520, cx=540, cy=560))
LESSONS["H01-13"] = {
    "summary": "누운 인물을 발끝 쪽에서 보면 다리는 짧고 크게, 머리는 작고 멀리 보입니다. 덩어리를 겹쳐 앞이 뒤를 가리게 그려 단축을 표현합니다.",
    "skill": "가까운 부위는 크게·먼 부위는 작게 겹쳐 그려 인체의 단축을 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 단축 자세 — 겹치고 크기가 바뀐다\n"
        "인체가 우리 쪽을 향해 누워 있거나 뻗어 있으면 길이가 **짧게 줄어 보입니다**(단축). F04-14에서 팔과 다리의 단축을 원기둥으로 다뤘고, 여기서는 **몸 전체**를 다룹니다.\n\n"
        "**세 가지 신호**\n"
        "1. **겹침**: 가까운 덩어리가 먼 덩어리를 가립니다. 발끝 쪽에서 보면 정강이가 넓적다리를, 넓적다리가 골반을 가립니다.\n"
        "2. **크기 변화**: 가까운 부위(발, 무릎)는 크게, 먼 부위(머리)는 작게. 실제 길이 비례(H01-06)는 그대로지만 화면상 크기가 크게 달라집니다.\n"
        "3. **둥근 단면**: 원통 부위(팔다리)의 끝이 원이나 타원으로 보입니다.\n\n"
        "**그리는 순서**: 가장 가까운 덩어리부터 그리고, 그 뒤로 숨는 덩어리는 보이는 부분만 그립니다. 머리부터 그리면 다리를 넣을 자리가 모자랍니다.\n\n"
        "**점검**: 앞의 덩어리가 뒤의 덩어리를 가리는가? 가까운 무릎이 먼 머리보다 크게 그려졌는가?"
    ),
    "why": "단축은 인체 그림에서 가장 어려운 부분이지만 장면에 깊이와 박력을 줍니다. 누운 인물, 손을 뻗는 인물, 위아래 시점 장면에 필요합니다.",
    "review": "침대에 누운 사람을 발끝 쪽과 머리 쪽에서 각각 찍어, 덩어리가 어떻게 겹치고 크기가 달라지는지 비교해 보세요.",
    "steps": [
        ("1단계(옆에서 본 모습): 실제 길이와 덩어리 배치를 확인합니다.", dp(_side13, INK, 3)),
        ("2단계: 발끝 쪽에서 보면 가까운 다리가 크고, 덩어리가 앞에서부터 겹칩니다.", dp(_fs_g[:6], GOOD, 3)),
        ("3단계: 가려지는 골반·흉곽·머리는 보이는 부분만 그려 단축을 완성합니다.", dp(_fs_g, GOOD, 3) + check_at(860, 200)),
    ],
    "mistake": ("흔한 실수: 발끝 쪽 시점인데 옆에서 본 길이 그대로 그려 단축이 없고 덩어리가 겹치지 않는 예",
                dp([[(x * 0.8 + 100, y * 0.8 + 50) for x, y in l] for l in _side13], WRONG, 3) + cross_at(860, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "발끝 쪽에서 내려다본 누운 마네킹(원기둥 다리, 상자 골반·흉곽, 구 머리)의 보이는 윤곽을 그리세요. 가까운 다리는 크고, 뒤의 덩어리는 가려진 부분을 그리지 않습니다. " + LINE_NOTE,
        "spec": _spec(_fs_g, [], tol=26.0, key_points=_anc13g),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 누운 마네킹을 이번에는 머리 쪽에서 내려다본 모습으로 그리세요. 회색 십자는 머리 중심, 골반 중심, 두 무릎, 두 발끝의 위치입니다(위치와 크기의 기준). 머리가 가장 크고 가까우며, 다리는 멀어져 작아집니다. " + LINE_NOTE,
        "spec": _spec(_fs_i, crosses(_anc13i, 12), tol=28.0),
    },
    "demo": ["윤곽 {n}"],
}

# ============================================================================================= H01-14 두 인물 관계
_rope14 = [[PULL_A.j["l_hand"], PULL_B.j["l_hand"]]]
_ga14, _gb14 = PULL_A.gesture(support="r"), PULL_B.gesture(support="r")
_gp1, _gp2 = PUSH_A.gesture(support="l"), PUSH_B.gesture(support="l")
_box14 = [[(PUSH_A.j["l_hand"][0], PUSH_A.j["l_hand"][1] - 90), (PUSH_A.j["l_hand"][0] + 220, PUSH_A.j["l_hand"][1] - 90),
           (PUSH_A.j["l_hand"][0] + 220, PUSH_A.j["l_ankle"][1] + 6), (PUSH_A.j["l_hand"][0], PUSH_A.j["l_ankle"][1] + 6), (PUSH_A.j["l_hand"][0], PUSH_A.j["l_hand"][1] - 90)]]
LESSONS["H01-14"] = {
    "summary": "두 인물이 힘을 주고받으면 두 동세선이 서로 반응합니다. 줄다리기처럼 서로 반대로 기울거나, 함께 밀며 같은 방향으로 기우는 관계를 동세선으로 먼저 잡습니다.",
    "skill": "두 인물 사이의 힘 관계를 서로 반응하는 두 동세선으로 잡는 능력",
    "minutes": 20,
    "theory": (
        "### 두 인물 관계 — 동세선끼리 대화한다\n"
        "두 인물이 함께 있는 장면은 각자 따로 그리면 어색합니다. **힘이 어디서 어디로 흐르는지**를 먼저 정하고, 두 동세선이 서로 반응하게 그립니다.\n\n"
        "**당기기(줄다리기)**: 두 사람이 줄을 사이에 두고 **서로 반대 방향으로** 뒤로 기웁니다. 두 동세선이 바깥쪽으로 기운 대칭에 가까운 모양이 되고, 줄이 두 손을 잇는 긴장선이 됩니다.\n\n"
        "**함께 밀기**: 두 사람이 같은 물체를 밀면 **같은 방향으로** 앞으로 기웁니다. 두 동세선이 평행에 가깝게 반복되어 리듬(F07-05)을 만듭니다.\n\n"
        "**접점**: 손과 손, 손과 물체가 닿는 **접점**에 힘이 모입니다. 접점의 위치를 먼저 정하면 두 인물의 거리와 기울기가 정해집니다.\n\n"
        "**점검**: 두 동세선의 기울기가 힘의 방향과 맞는가? 접점(줄, 물체)에서 두 인물이 실제로 이어지는가?"
    ),
    "why": "인물 간의 상호작용은 이야기 장면의 핵심입니다. 싸움, 춤, 포옹, 협동 장면 모두 두 동세선의 관계에서 시작합니다.",
    "review": "두 사람이 함께 있는 사진(춤, 운동, 대화)에서 두 동세선만 그어 서로 어떻게 반응하는지 관찰해 보세요.",
    "steps": [
        ("1단계: 힘이 모이는 접점(줄)을 정합니다.", dp(_rope14, INK, 4) + dp(crosses([PULL_A.j["l_hand"], PULL_B.j["l_hand"]], 14), ACCENT, 3)),
        ("2단계: 줄을 당기는 두 사람의 동세선을 서로 반대쪽으로 기울여 긋습니다.", dp(_rope14, INK, 3) + dp([F.bezier(_ga14), F.bezier(_gb14)], GOOD, 4)),
        ("3단계: 동세선 위에 마네킹을 세워 두 인물의 긴장 관계를 완성합니다.",
         dp(_rope14, INK, 3) + dp(PULL_A.mannequin() + PULL_B.mannequin(), GUIDE, 2) + dp([F.bezier(_ga14), F.bezier(_gb14)], GOOD, 3) + check_at(540, 150)),
    ],
    "mistake": ("흔한 실수: 줄다리기인데 두 사람이 똑바로 서 있어 힘의 긴장이 전혀 느껴지지 않는 예",
                dp(_rope14, INK, 3) + dp([[(330, 300), (330, 900)], [(760, 300), (760, 900)]], WRONG, 4) + cross_at(540, 150)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 줄과 두 마네킹이 주어졌습니다. 줄을 당기는 두 사람의 동세선을 각각 그리세요: 머리 꼭대기에서 몸통을 지나 뒤쪽 지지발 발목까지, 서로 반대 방향으로 기울어집니다. " + CURVE_NOTE,
        "spec": _curves([_ga14, _gb14], _rope14 + PULL_A.mannequin() + PULL_B.mannequin(), key_points=[_ga14[0], _ga14[3], _gb14[0], _gb14[3]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 무거운 상자를 함께 미는 두 사람의 동세선을 그리세요. 두 사람 모두 오른쪽으로 크게 기울고, 동세선은 머리 꼭대기에서 뒤로 뻗은 미는 발 발목까지 이어집니다. 회색 마네킹과 상자가 기준입니다. " + CURVE_NOTE,
        "spec": _curves([_gp1, _gp2], _box14 + PUSH_A.mannequin() + PUSH_B.mannequin()),
    },
    "demo": ["동세선 {n}"],
}

# ============================================================================================= H01-15 독립 인체 크로키
_cg = CROUCH.gesture(support="r")
_c15 = [F.bezier(_cg)] + CROUCH.masses()
LESSONS["H01-15"] = {
    "summary": "짧은 시간 안에 동세선 → 세 덩어리 → 지지점 순서로 자세의 핵심만 잡는 크로키 연습입니다. 실제 모델이나 사진을 보고 시간 제한 안에 그립니다.",
    "skill": "시간 제한 안에 동세·덩어리·지지 균형의 핵심만 잡는 인체 크로키 능력",
    "minutes": 45,
    "theory": (
        "### 독립 인체 크로키 — 핵심만, 빠르게\n"
        "크로키는 30초~5분 정도의 짧은 시간에 자세의 **핵심**만 잡는 연습입니다. 세부를 그릴 시간이 없으므로 무엇이 중요한지 고르는 힘이 길러집니다.\n\n"
        "**시간별 목표**\n"
        "- **30초**: 동세선 하나.\n"
        "- **1분**: 동세선 + 세 덩어리(H01-02).\n"
        "- **2~3분**: + 골반·어깨 기울기(H01-03, 05), 지지발과 무게중심(H01-07).\n"
        "- **5분**: + 팔다리 관절선(H01-08~11), 단축과 겹침(H01-13).\n\n"
        "**순서를 지킨다**: 시간이 짧을수록 앞 단계에 집중합니다. 팔다리부터 그리면 시간 안에 자세 전체를 잡지 못합니다.\n\n"
        "**참고 자료**: 앱의 크로키 기능(타이머·참고 자료 순환)을 쓰거나, 옷 입은 인물 사진·실제 모델을 봅니다. 출처와 이용 조건이 확인된 자료만 씁니다.\n\n"
        "**평가 안내**: 가이드 실습은 주어진 마네킹의 동세선과 세 덩어리를 자동 평가합니다. 실제 모델·사진 크로키(독립 실습)는 체크리스트로 점검합니다."
    ),
    "why": "크로키는 인체 그림의 기초 체력입니다. 매일 짧게 반복하면 동세를 보는 눈과 손이 빨라집니다.",
    "review": "매일 1분 크로키 10장을 그리고, 동세선이 살아 있는 것과 굳은 것을 나눠 보세요.",
    "steps": [
        ("1단계(30초): 쪼그려 앉은 자세의 동세선을 한 획으로 잡습니다.", dp(CROUCH.mannequin(), GUIDE, 1) + dp([F.bezier(_cg)], GOOD, 4)),
        ("2단계(1분): 동세선 위에 머리·흉곽·골반 덩어리를 올립니다.", dp([F.bezier(_cg)], INK, 3) + dp(CROUCH.masses(), GOOD, 3)),
        ("3단계(3분): 지지발과 팔다리 관절선을 더해 자세를 완성합니다.", dp([F.bezier(_cg)], INK, 2) + dp(CROUCH.mannequin(), GOOD, 3) + check_at(860, 200)),
    ],
    "mistake": ("흔한 실수: 시간 안에 손가락과 얼굴부터 그리다 동세와 덩어리를 놓쳐 자세 전체가 무너진 예",
                dp([F.ellipse((560, 260), 50, 66)] + [[(520 + i * 8, 600), (522 + i * 8, 660)] for i in range(5)], WRONG, 3) + cross_at(860, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "1분 크로키: 쪼그려 앉은 회색 마네킹을 보고 동세선(머리 꼭대기에서 체중을 받는 발 발목까지)과 머리·흉곽·골반 덩어리를 그리세요. " + LINE_NOTE,
        "spec": _spec(_c15, CROUCH.mannequin(), tol=26.0, key_points=[_cg[0], _cg[3]]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실제 모델 또는 출처가 확인된 옷 입은 인물 사진으로 시간 제한 크로키를 하세요: 30초 5장, 1분 5장, 3분 2장(앱의 크로키 타이머 사용 가능). 체크리스트로 스스로 점검합니다.",
        "spec": {"targetType": "RUBRIC_COMPOSITION", "checklistKo": [
            "모든 크로키를 동세선부터 시작했고, 동세선이 지지발에서 끝나는가",
            "1분 이상 크로키에서 머리·흉곽·골반 덩어리의 크기 순서와 기울기가 맞는가",
            "골반과 어깨의 기울기 방향이 자세와 맞는가(한쪽 다리에 체중을 실은 자세는 반대로 기욺)",
            "정지 자세에서 목 밑점 수직선이 지지발(지지면) 안에 떨어지는가",
            "시간 안에 자세 전체를 잡았는가(세부부터 그리다 시간이 끝나지 않았는가)",
        ]},
    },
    "demo": ["{n}"],
}


# ---------------------------------------------------------------------------------------------- self-checks
# Lesson content must demonstrate its own principle (review findings on PR #9):
for _pose, _support in ((CONTRA, "l"), (CONTRA_R, "r"), (HIPS, "r")):
    _free = "r" if _support == "l" else "l"
    assert _pose.j[f"{_support}_hip"][1] < _pose.j[f"{_free}_hip"][1], "the supporting hip must be the higher one"
    assert _pose.j[f"{_support}_shoulder"][1] > _pose.j[f"{_free}_shoulder"][1], "shoulders tilt opposite to the pelvis"
for _pose, _support, _gy in ((CONTRA, "l", _gy07), (FLAMINGO, "l", _gy07i)):
    _line, _base = _plumb(_pose, _support, _gy)
    assert _base[0][0] <= _line[0][0] <= _base[1][0], "the plumb line must fall inside the support base"
for _pose, _floor_y in ((SIT_GROUND, SIT_FLOOR), (CONTRA, _gy07), (FLAMINGO, _gy07i)):
    assert all(y <= _floor_y + 1.0 for pl in _pose.mannequin() for _, y in pl), "no part of a figure may go below its floor"
