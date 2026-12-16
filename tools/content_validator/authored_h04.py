"""Authored content for track H04 (손과 발).

Hands are drawn from a small self-made 3D hand model, never traced from a photograph: a palm plate with
the knuckles on an arc, fingers as three-segment chains (proximal : middle : distal about 1 : 0.62 : 0.48)
that flex toward the palm side at each joint, and a thumb whose metacarpal starts low on the wrist and can
abduct and oppose. A pose is a set of joint angles; a view is a rotation followed by an orthographic
projection, so foreshortening, fists and grips come from the same model (a grip places the finger joints on
the circle of the held cylinder, each segment a chord). Feet are built from a side profile (heel ball,
wedge, ball, toes) that rotates about the ball for tip-toe and heel heights, and a top/sole outline. Only
these construction lines are scored; hand and foot studies from life are self-checked (PRODUCT_SPEC §91).
Exercise space 1080x1080, diagram 800x640.
"""

import math

import authored_a02 as A2
import figure2d as F
from authored_h03 import R1, check_at, cross_at, dots, dp, rubric, smooth, spec
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG

LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(단원의 손·발 구조 모델에서 관절 각도로 계산한 구성선 기준). 손발 묘사의 사실성은 자동 평가하지 않습니다."
rect = A2.rect


def circle(c, r, n=36):
    return F.ellipse(c, r, r, 0.0, n)


def curve(pts, n=6):
    return R1(smooth(list(pts), n))


def closed(pts, n=6):
    return R1(smooth(list(pts) + [pts[0]], n))


def _norm(v):
    L = math.sqrt(sum(c * c for c in v)) or 1.0
    return tuple(c / L for c in v)


def _add(a, b, k=1.0):
    return tuple(x + k * y for x, y in zip(a, b))


# ------------------------------------------------------------------------------------------ hand model
# Local frame of a LEFT hand seen palm-on (palm toward the viewer): x to the little-finger side (viewer's
# right), y along the fingers (negative = toward the fingertips, up on screen), z out of the palm toward
# the viewer. One unit = palm length (wrist crease to the middle knuckle). Flexion turns a finger toward +z.
KNUCKLES = {"index": (-0.33, -1.0, 0.0), "middle": (-0.1, -1.04, 0.0), "ring": (0.13, -1.0, 0.0), "little": (0.33, -0.9, 0.0)}
LENGTHS = {"index": (0.46, 0.28, 0.22), "middle": (0.5, 0.32, 0.24), "ring": (0.47, 0.3, 0.23), "little": (0.37, 0.22, 0.19)}
FAN = {"index": -6.0, "middle": 0.0, "ring": 5.0, "little": 11.0}
ORDER = ("index", "middle", "ring", "little")
CMC = (-0.36, -0.14, 0.04)
THUMB = (0.42, 0.33, 0.27)


class Hand:
    """pose: {finger: (mcp, pip, dip) flexion in degrees}, spread multiplies the finger fan,
    thumb: (abduction in the palm plane, opposition toward the palm, mcp flexion, ip flexion)."""

    def __init__(self, pose=None, spread=1.0, thumb=(38.0, 20.0, 10.0, 10.0)):
        pose = pose or {}
        self.chains = {}
        for f in ORDER:
            a = math.radians(FAN[f] * spread)
            u = (math.sin(a), -math.cos(a), 0.0)
            p, th, pts = KNUCKLES[f], 0.0, [KNUCKLES[f]]
            for L, flex in zip(LENGTHS[f], pose.get(f, (0.0, 0.0, 0.0))):
                th += math.radians(flex)
                p = _add(p, (u[0] * math.cos(th) * L, u[1] * math.cos(th) * L, math.sin(th) * L))
                pts.append(p)
            self.chains[f] = pts
        ab, op, f1, f2 = (math.radians(v) for v in thumb)
        d = _norm((-math.sin(ab) * math.cos(op), -math.cos(ab) * math.cos(op), math.sin(op)))
        # thumb flexion bends it across the palm: toward +x and toward the palm (+z)
        w = _norm((1.0, -0.2, 0.35))
        w = _norm(_add(w, d, -sum(a * b for a, b in zip(w, d))))
        pts, p, th = [CMC], CMC, 0.0
        for L, flex in zip(THUMB, (0.0, f1, f2)):
            th += flex
            v = _norm(_add(tuple(c * math.cos(th) for c in d), tuple(c * math.sin(th) for c in w)))
            p = _add(p, tuple(c * L for c in v))
            pts.append(p)
        self.chains["thumb"] = pts

    @staticmethod
    def palm_outline():
        return [(-0.42, 0.0, 0.0), (-0.52, -0.3, 0.0), (-0.47, -0.62, 0.0), (-0.4, -0.95, 0.0), KNUCKLES["index"], KNUCKLES["middle"],
                KNUCKLES["ring"], KNUCKLES["little"], (0.42, -0.82, 0.0), (0.45, -0.4, 0.0), (0.4, 0.0, 0.0), (-0.42, 0.0, 0.0)]

    @staticmethod
    def knuckle_arc():
        return [KNUCKLES[f] for f in ORDER]

    @staticmethod
    def thenar():
        return [(-0.22 - 0.2 * math.cos(t) * 0.9 - 0.06 * math.sin(t), -0.32 + 0.3 * math.sin(t), 0.03) for t in (2 * math.pi * i / 24 for i in range(25))]

    @staticmethod
    def hypothenar():
        return [(0.3 + 0.12 * math.cos(t), -0.45 + 0.36 * math.sin(t), 0.02) for t in (2 * math.pi * i / 24 for i in range(25))]

    @staticmethod
    def pad_line():
        return [(-0.42, -0.8, 0.0), (-0.2, -0.76, 0.0), (0.05, -0.75, 0.0), (0.25, -0.73, 0.0), (0.43, -0.7, 0.0)]

    @staticmethod
    def tendons():
        return [[(0.0, -0.05, 0.0), KNUCKLES[f]] for f in ORDER]


class View:
    """Orthographic view: roll about z, then yaw about y, then pitch about x; scale and screen position of the
    wrist centre. mirror=True flips x (the same hand seen from its back)."""

    def __init__(self, at, scale, yaw=0.0, pitch=0.0, roll=0.0, mirror=False):
        self.at, self.s, self.mirror = at, scale, mirror
        self.r = [math.radians(v) for v in (roll, yaw, pitch)]

    def p(self, q):
        x, y, z = q
        if self.mirror:
            x, z = -x, -z
        r, yw, pt = self.r
        x, y = x * math.cos(r) - y * math.sin(r), x * math.sin(r) + y * math.cos(r)
        x, z = x * math.cos(yw) + z * math.sin(yw), -x * math.sin(yw) + z * math.cos(yw)
        y, z = y * math.cos(pt) - z * math.sin(pt), y * math.sin(pt) + z * math.cos(pt)
        return (self.at[0] + self.s * x, self.at[1] + self.s * y)

    def line(self, pts, smooth_n=0):
        out = [self.p(q) for q in pts]
        return R1(smooth(out, smooth_n)) if smooth_n else R1(out)


def hand_lines(h, v, palm=True, arc=False, thumb=True, fingers=ORDER):
    out = []
    if palm:
        out.append(v.line(Hand.palm_outline(), 4))
    if arc:
        out.append(v.line(Hand.knuckle_arc(), 5))
    out += [v.line(h.chains[f]) for f in fingers]
    if thumb:
        out.append(v.line(h.chains["thumb"]))
    return out


def joints(h, v, fingers=ORDER + ("thumb",)):
    return [v.p(q) for f in fingers for q in h.chains[f][1:-1]]


LESSONS = {}

# ============================================================================================= H04-01 손바닥 덩어리
_V01 = View((540, 960), 380)
_H01 = Hand()
_pads01 = [_V01.line(Hand.palm_outline(), 4), _V01.line(Hand.thenar()), _V01.line(Hand.hypothenar()), _V01.line(Hand.pad_line(), 4)]
_ref01 = hand_lines(_H01, _V01, palm=False)
_V01i = View((560, 960), 380, yaw=-38, pitch=12)
_pads01i = [_V01i.line(Hand.palm_outline(), 4), _V01i.line(Hand.thenar()), _V01i.line(Hand.hypothenar()), _V01i.line(Hand.pad_line(), 4)]
_ref01i = hand_lines(_H01, _V01i, palm=False)
LESSONS["H04-01"] = {
    "summary": "손바닥은 납작한 판이 아니라 세 개의 살집으로 나뉜 덩어리입니다. 엄지 아래의 두툼한 엄지두덩, 새끼손가락 쪽의 긴 새끼두덩, 손가락 뿌리를 따라 이어지는 손가락 밑 살집이 손바닥 가운데의 오목한 곳을 둘러쌉니다.",
    "skill": "손바닥 외곽과 엄지두덩·새끼두덩·손가락 밑 살집으로 손바닥 덩어리를 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 손바닥 = 사각 판 + 세 살집\n"
        "**사각 판**: 손바닥은 길이와 폭이 비슷한 사각형입니다. 손가락 쪽 가장자리는 가운뎃손가락이 가장 높은 **호**이고, 손목 쪽은 좁아집니다. 손바닥 길이는 가운뎃손가락 길이와 거의 같습니다.\n\n"
        "**세 살집**\n"
        "- **엄지두덩**: 엄지 뿌리 아래의 가장 크고 둥근 살집. 엄지를 움직이는 근육들입니다. 손바닥 아래 1/3 바깥쪽을 차지하고, 경계선이 손바닥의 큰 주름(생명선)입니다.\n"
        "- **새끼두덩**: 새끼손가락 쪽 가장자리를 따라 길게 이어지는 좁은 살집.\n"
        "- **손가락 밑 살집**: 손가락 뿌리를 따라 가로로 이어지는 띠. 손가락 마디 주름은 손등 너클보다 **아래**에 있습니다. 그래서 손바닥 쪽에서 본 손가락은 짧아 보입니다.\n\n"
        "**가운데는 오목**: 세 살집 사이의 손바닥 가운데는 움푹합니다. 손을 오므리면 더 깊어집니다.\n\n"
        "**돌려 보아도 같은 구조**: 손바닥을 비스듬히 돌리면 사각 판이 기울고, 살집들은 판 위에 붙은 채 함께 돌아갑니다."
    ),
    "why": "손바닥을 평평한 판으로 그리면 손이 장갑처럼 보입니다. 세 살집의 위치만 알아도 손바닥에 두께와 탄력이 생깁니다.",
    "review": "자신의 손바닥을 오므렸다 펴며 세 살집과 가운데 오목한 곳이 어떻게 변하는지 관찰하세요.",
    "steps": [
        ("1단계: 손가락 쪽이 호인 사각 판으로 손바닥 외곽을 잡습니다.", dp(_ref01, GUIDE, 2) + dp(_pads01[:1], GOOD, 4)),
        ("2단계: 엄지 뿌리 아래에 크고 둥근 엄지두덩, 새끼손가락 쪽에 긴 새끼두덩을 놓습니다.", dp(_ref01, GUIDE, 2) + dp(_pads01[:1], INK, 3) + dp(_pads01[1:3], GOOD, 4)),
        ("3단계: 손가락 뿌리를 따라 손가락 밑 살집의 경계를 긋습니다. 너클보다 아래입니다.", dp(_ref01, GUIDE, 2) + dp(_pads01[:3], INK, 3) + dp(_pads01[3:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손바닥을 살집 없는 직사각형으로 그리고 손가락이 그 위 가장자리에서 바로 시작하는 예",
                dp(_ref01, GUIDE, 2) + dp([rect(380, 560, 700, 960)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "손바닥 쪽에서 본 손(회색 손가락 참고)에 손바닥 덩어리를 그으세요: 손가락 쪽이 호인 손바닥 외곽, 엄지 아래 엄지두덩, 새끼손가락 쪽 새끼두덩, 손가락 뿌리를 따라가는 손가락 밑 살집 경계. " + LINE_NOTE,
        "spec": spec(_pads01, _ref01, tol=22.0, key_points=[_V01.p(KNUCKLES[f]) for f in ORDER]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 비스듬히 돌린 손바닥(회색 손가락 참고)에 같은 네 구조선을 그리세요: 기울어진 손바닥 외곽, 엄지두덩, 새끼두덩, 손가락 밑 살집 경계. " + LINE_NOTE,
        "spec": spec(_pads01i, _ref01i, tol=24.0),
    },
    "demo": ["손바닥 외곽", "엄지두덩", "새끼두덩", "손가락 밑 살집"],
}

# ============================================================================================= H04-02 손가락 관절
_V02 = View((300, 980), 400, yaw=90)
_states02 = [(0, 0, 0), (40, 55, 30), (80, 100, 60)]
_ch02 = [_V02.line(Hand({"index": s}).chains["index"]) for s in _states02]
_palm02 = _V02.line([(0, 0, 0), (0, -1.0, 0)])
_states02i = [(0, 95, 70), (90, 0, 0), (85, 105, 65)]
_ch02i = [_V02.line(Hand({"middle": s}).chains["middle"]) for s in _states02i]
_palm02i = _V02.line([(0, 0, 0), (0, -1.04, 0)])
_kn02 = _V02.p(KNUCKLES["index"])
LESSONS["H04-02"] = {
    "summary": "손가락은 세 마디로, 끝으로 갈수록 짧아집니다(약 1 : 0.62 : 0.48). 관절은 손바닥 쪽으로만 굽는 경첩이고, 세 관절을 함께 굽히면 손가락 끝이 손바닥을 향해 말려 들어갑니다. 관절을 하나씩 따로 굽힐 수도 있습니다.",
    "skill": "마디 길이 비율과 손바닥 쪽으로만 굽는 세 관절로 손가락의 굽힘을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 손가락 = 세 마디 경첩\n"
        "**마디 길이**: 손가락뼈는 뿌리부터 끝까지 약 **1 : 0.62 : 0.48**로 짧아집니다. 손등에서 너클부터 재면 첫 마디가 가장 깁니다.\n\n"
        "**경첩 관절**: 세 관절(손가락 뿌리 MCP, 가운데 PIP, 끝 DIP)은 모두 **손바닥 쪽으로만** 굽습니다. 손등 쪽으로는 거의 젖혀지지 않습니다. 옆으로는 뿌리 관절만 조금 벌어집니다.\n\n"
        "**함께 굽히면 말린다**: 세 관절을 함께 굽히면 각이 더해져 손가락 끝이 손바닥 쪽으로 돌아옵니다. 손가락 끝이 지나가는 길은 손바닥을 향하는 나선형 곡선입니다.\n\n"
        "**관절을 따로**: 뿌리만 굽히면 '책상 모양'(손가락이 곧게 앞으로), 가운데와 끝만 굽히면 '갈고리 모양'(가방 손잡이 걸기). 손 제스처마다 어떤 관절이 굽었는지 먼저 정합니다.\n\n"
        "**마디 덩어리**: 각 마디는 둥근 모서리의 상자입니다. 굽힌 관절의 손등 쪽은 각이 지고(뼈), 손바닥 쪽은 살이 접혀 주름이 생깁니다."
    ),
    "why": "손가락을 고무처럼 휘게 그리면 뼈가 없어 보입니다. 마디 길이와 세 경첩을 지키면 어떤 굽힘도 설득력이 생깁니다.",
    "review": "검지를 펴고, 뿌리만 굽히고, 끝 두 마디만 굽히고, 전부 굽혀 보며 옆에서 마디 모양을 관찰하세요.",
    "steps": [
        ("1단계: 옆에서 본 곧은 검지 — 너클에서 세 마디가 1 : 0.62 : 0.48로 짧아집니다.", dp([_palm02], INK, 3) + dp(_ch02[:1], GOOD, 4) + dots([_kn02] + [_V02.p(q) for q in Hand().chains["index"][1:3]])),
        ("2단계: 세 관절을 조금씩 굽히면 손가락이 손바닥 쪽으로 휘어 듭니다.", dp([_palm02] + _ch02[:1], INK, 3) + dp(_ch02[1:2], GOOD, 4)),
        ("3단계: 끝까지 굽히면 끝마디가 손바닥을 향해 돌아와 말립니다. 마디 길이는 변하지 않습니다.", dp([_palm02] + _ch02[:2], INK, 3) + dp(_ch02[2:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손가락을 관절 없이 바나나처럼 고르게 휘어 마디 길이와 꺾임이 사라진 예",
                dp([_palm02], INK, 3) + dp([curve([_kn02, (_kn02[0] + 120, _kn02[1] - 160), (_kn02[0] + 300, _kn02[1] - 120), (_kn02[0] + 330, _kn02[1] + 40)], 8)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆에서 본 검지를 같은 너클(회색 점)에서 세 번 그으세요: 곧게 편 손가락, 세 관절을 조금씩 굽힌 손가락, 끝까지 말아 굽힌 손가락. 마디 길이(1 : 0.62 : 0.48)는 그대로입니다. " + LINE_NOTE,
        "spec": spec(_ch02, [_palm02], tol=20.0, key_points=[_kn02]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 너클에서 가운뎃손가락의 세 자세를 그리세요: 갈고리(뿌리는 펴고 가운데·끝만 굽힘), 책상 모양(뿌리만 90° 굽히고 나머지는 곧게), 끝까지 말아 쥠. " + LINE_NOTE,
        "spec": spec(_ch02i, [_palm02i], tol=22.0),
    },
    "demo": ["곧은 손가락", "조금 굽힌 손가락", "말아 쥔 손가락"],
}

# ============================================================================================= H04-03 엄지와 대립 운동
_V03 = View((540, 960), 380)
_thumbs03 = [(12, 4, 5, 5), (62, 8, 0, 0), (15, 45, 60, 35)]
_th03 = [_V03.line(Hand(thumb=t).chains["thumb"]) for t in _thumbs03]
_ref03 = hand_lines(Hand(), _V03, thumb=False, arc=True)
_cmc03 = _V03.p(CMC)
_H03i = Hand({"little": (55, 45, 20), "ring": (20, 15, 5)}, thumb=(10, 35, 70, 40))
_V03i = View((560, 960), 380, yaw=-35, pitch=10)
_ref03i = hand_lines(_H03i, _V03i, thumb=False, fingers=("index", "middle", "ring"))
_tgt03i = [_V03i.line(_H03i.chains["thumb"]), _V03i.line(_H03i.chains["little"])]
LESSONS["H04-03"] = {
    "summary": "엄지는 손목 가까이에서 따로 시작하는 손가락입니다. 엄지 손허리뼈가 손목뼈 위에서 안장처럼 움직여 옆으로 벌어지고(외전), 손바닥 앞으로 돌아 다른 손가락과 마주 봅니다(대립). 이 대립 운동 덕분에 물건을 집을 수 있습니다.",
    "skill": "손목 가까이의 엄지 뿌리에서 모음·벌림·대립 자세의 엄지를 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 엄지는 다른 축\n"
        "**뿌리가 낮다**: 엄지의 움직이는 뿌리(손목손허리 관절)는 **손목 바로 위**에 있습니다. 다른 손가락의 뿌리(너클)보다 훨씬 아래입니다. 그래서 엄지두덩 전체가 엄지와 함께 움직입니다.\n\n"
        "**두 마디 + 긴 손허리뼈**: 엄지는 손가락뼈가 두 마디뿐이지만, 손허리뼈가 자유롭게 움직여 사실상 세 마디처럼 씁니다.\n\n"
        "**세 가지 자세**\n"
        "- **모음**: 검지 옆에 붙임. 엄지 끝이 검지 첫 마디 근처에 옵니다.\n"
        "- **벌림(외전)**: 옆으로 크게 벌려 엄지와 검지 사이에 넓은 물갈퀴가 생깁니다.\n"
        "- **대립**: 엄지가 손바닥 **앞으로 돌아 나오며** 다른 손가락 끝과 마주 봅니다. 엄지 손톱이 손바닥 쪽에서 보이지 않고 옆을 향하게 됩니다.\n\n"
        "**새끼손가락과 마주 보기**: 엄지가 새끼손가락 끝에 닿으려면 엄지는 손바닥을 가로지르고, 새끼손가락도 굽으며 돌아 마중 나옵니다. 손바닥이 오목하게 접힙니다.\n\n"
        "**그릴 때**: 엄지는 다른 손가락과 같은 방향으로 그리지 말고, 뿌리를 손목 가까이 잡은 뒤 방향을 따로 정합니다."
    ),
    "why": "엄지를 다른 손가락처럼 너클 줄에 붙이면 손이 동물 발처럼 보입니다. 뿌리 위치와 대립 운동을 알면 집기·쥐기 제스처가 자연스러워집니다.",
    "review": "엄지 끝으로 검지부터 새끼손가락까지 차례로 닿아 보며, 엄지두덩과 손바닥이 어떻게 접히는지 관찰하세요.",
    "steps": [
        ("1단계: 엄지 뿌리를 손목 바로 위(회색 점)에 잡고, 검지 옆에 붙인 모음 자세를 긋습니다.", dp(_ref03, GUIDE, 2) + dp(_th03[:1], GOOD, 4) + dots([_cmc03])),
        ("2단계: 옆으로 크게 벌린 엄지 — 엄지와 검지 사이가 넓어집니다.", dp(_ref03, GUIDE, 2) + dp(_th03[:1], INK, 3) + dp(_th03[1:2], GOOD, 4) + dots([_cmc03])),
        ("3단계: 손바닥 앞으로 돌아 나와 손가락과 마주 보는 대립 자세.", dp(_ref03, GUIDE, 2) + dp(_th03[:2], INK, 3) + dp(_th03[2:], GOOD, 4) + dots([_cmc03]) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 엄지를 너클 줄에서 다른 손가락처럼 위로 뻗어 뿌리가 너무 높은 예",
                dp(_ref03, GUIDE, 2) + dp([R1([_V03.p((-0.45, -0.85, 0)), _V03.p((-0.75, -1.55, 0))])], WRONG, 5) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "손바닥 쪽에서 본 손(회색)에 엄지를 세 번 그으세요. 모두 손목 바로 위 뿌리(회색 점)에서 시작합니다: 검지 옆에 붙인 모음, 옆으로 크게 벌린 벌림, 손바닥 앞으로 돌아 나온 대립. " + LINE_NOTE,
        "spec": spec(_th03, _ref03, tol=22.0, key_points=[_cmc03]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 비스듬히 돌린 손에서 엄지 끝과 새끼손가락 끝이 마주 닿으러 가는 모습을 그리세요: 손바닥을 가로지르는 엄지(뿌리는 손목 위)와 굽으며 마중 나오는 새끼손가락. 회색은 나머지 손가락입니다. " + LINE_NOTE,
        "spec": spec(_tgt03i, _ref03i, tol=24.0),
    },
    "demo": ["모은 엄지", "벌린 엄지", "대립한 엄지"],
}

# ============================================================================================= H04-04 정면 펼친 손


def tip_arc(h, v):
    return v.line([h.chains[f][-1] for f in ORDER], 5)


_H04 = Hand()
_V04 = View((540, 960), 380)
_open04 = hand_lines(_H04, _V04, arc=True) + [tip_arc(_H04, _V04)]
_H04i = Hand(spread=2.6, thumb=(70, 8, 0, 0))
_V04i = View((560, 980), 360, roll=-8)
_open04i = hand_lines(_H04i, _V04i, arc=True) + [tip_arc(_H04i, _V04i)]
LESSONS["H04-04"] = {
    "summary": "펼친 손바닥은 손바닥 판, 가운뎃손가락이 가장 높은 너클 호, 같은 모양의 손가락 끝 호, 그리고 손목 가까이에서 따로 나오는 엄지로 구성합니다. 손바닥 길이와 가운뎃손가락 길이는 거의 같습니다.",
    "skill": "손바닥 판·너클 호·손끝 호·엄지로 펼친 손을 비례에 맞게 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 펼친 손의 비례\n"
        "**절반씩**: 손목 주름에서 가운뎃손가락 너클까지(손바닥)와 너클에서 손끝까지(손가락)가 **거의 같습니다**. 손바닥 쪽에서 보면 손가락 주름이 너클보다 낮아 손가락이 짧아 보이니, 손등 너클 위치로 잽니다.\n\n"
        "**두 개의 호**: 너클 줄과 손가락 끝 줄은 모두 **가운뎃손가락이 가장 높은 호**입니다. 검지와 약지는 비슷하고, 새끼손가락은 약지 끝마디 주름 근처까지 옵니다.\n\n"
        "**손가락은 부채꼴**: 손가락을 곧게 펴도 완전히 평행하지 않고 손목 쪽 한 점을 향해 조금씩 모입니다. 벌리면 부채가 넓어지고, 가운뎃손가락은 거의 움직이지 않습니다.\n\n"
        "**엄지는 따로**: 손목 위에서 비스듬히 나와 다른 손가락보다 낮은 곳에서 끝납니다(H04-03).\n\n"
        "**순서**: 손바닥 판 → 너클 호 → 손끝 호 → 손가락 마디 → 엄지 → 살집과 윤곽."
    ),
    "why": "펼친 손은 손 그림의 기본 비례표입니다. 두 호와 절반 비례만 지켜도 손가락이 너무 길거나 짧은 실수가 사라집니다.",
    "review": "자신의 손을 종이에 대고 윤곽을 따라 그린 뒤 너클 호와 손끝 호, 손바닥과 손가락 길이를 재어 비교하세요.",
    "steps": [
        ("1단계: 손바닥 판과 가운뎃손가락이 가장 높은 너클 호를 긋습니다.", dp(_open04[:2], GOOD, 4)),
        ("2단계: 손가락 네 개를 부채꼴로 뻗고, 손끝을 이어 너클과 같은 모양의 호를 확인합니다.", dp(_open04[:2], INK, 3) + dp(_open04[2:6] + _open04[7:], GOOD, 4)),
        ("3단계: 손목 위에서 비스듬히 엄지를 붙여 완성합니다.", dp(_open04[:6] + _open04[7:], INK, 3) + dp(_open04[6:7], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손가락 끝을 일직선으로 맞추고 손가락을 손바닥보다 훨씬 길게 그린 예",
                dp(_open04[:1], INK, 3) + dp([R1([_V04.p(KNUCKLES[f]), (_V04.p(KNUCKLES[f])[0], 40)]) for f in ORDER] + [R1([(380, 40), (680, 40)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "손바닥 쪽에서 본 펼친 손을 그으세요: 손바닥 판, 너클 호, 손가락 네 개(마디가 끝으로 짧아짐), 손목 위에서 나오는 엄지, 손끝을 잇는 호. 손바닥과 가운뎃손가락 길이는 거의 같게. " + LINE_NOTE,
        "spec": spec(_open04, [], tol=22.0, key_points=[_V04.p((0, 0, 0)), _V04.p(KNUCKLES["middle"])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손가락을 활짝 벌리고 엄지를 크게 벌린 손을 조금 기울여 그리세요: 손바닥 판, 너클 호, 넓은 부채꼴 손가락, 엄지, 손끝 호. " + LINE_NOTE,
        "spec": spec(_open04i, [], tol=24.0),
    },
    "demo": ["손바닥 판", "너클 호", "검지", "중지", "약지", "소지", "엄지", "손끝 호"],
}

# ============================================================================================= H04-05 손등
_H05 = Hand(thumb=(30, 15, 10, 10))
_V05 = View((540, 960), 380, mirror=True)
_back05 = [_V05.line(Hand.palm_outline(), 4), _V05.line(Hand.knuckle_arc(), 5)] + [_V05.line(t) for t in Hand.tendons()]
_fing05 = [_V05.line(_H05.chains[f]) for f in ORDER + ("thumb",)]
_V05i = View((540, 1000), 400, pitch=-45, mirror=True)
_H05i = Hand({f: (15, 20, 10) for f in ORDER}, thumb=(30, 15, 10, 10))
_back05i = [_V05i.line(Hand.palm_outline(), 4), _V05i.line(Hand.knuckle_arc(), 5)] + [_V05i.line(t) for t in Hand.tendons()] + [_V05i.line(_H05i.chains[f]) for f in ORDER + ("thumb",)]
LESSONS["H04-05"] = {
    "summary": "손등은 손바닥보다 평평하고 뼈와 힘줄이 드러납니다. 너클이 가운뎃손가락에서 가장 높은 호로 튀어나오고, 손목 가운데에서 각 너클로 신근 힘줄이 부채살처럼 퍼집니다. 손등에서 보면 손가락이 너클부터 시작해 길어 보입니다.",
    "skill": "손등 판·너클 호·신근 힘줄·손가락으로 손등을 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 손등의 특징\n"
        "**평평하고 단단하다**: 손등은 살집이 적어 손바닥보다 평평하고, 손허리뼈와 힘줄이 비쳐 보입니다. 손등 판은 너클 쪽이 조금 넓고 손목 쪽이 좁습니다.\n\n"
        "**너클 호**: 주먹을 쥐지 않아도 너클은 가운뎃손가락이 가장 높은 **호**입니다. 손을 쥐면 너클이 각진 봉우리로 튀어나옵니다.\n\n"
        "**신근 힘줄**: 손목 가운데 근처에서 각 너클로 퍼지는 **부채살**. 손가락을 펴고 힘을 주면 또렷합니다.\n\n"
        "**손가락이 길어 보인다**: 손바닥 쪽에서는 손가락이 손가락 밑 살집 주름에서 시작하지만, 손등에서는 **너클에서** 시작합니다. 같은 손가락이 손등에서 더 길어 보입니다.\n\n"
        "**엄지는 옆에서 보인다**: 손등에서 엄지는 손바닥 옆 가장자리에서 비스듬히 나와 손톱이 옆을 향합니다.\n\n"
        "**기울이면**: 손등을 뒤로 젖혀 보면(단축) 손등 판이 짧아지고 너클 호가 더 굽어 보입니다."
    ),
    "why": "손등은 일상 자세에서 가장 자주 보이는 면입니다. 너클 호와 힘줄 부채만 넣어도 손등이 단단하고 생생해집니다.",
    "review": "손가락을 펴고 힘을 주어 손등 힘줄 부채를 확인하고, 주먹을 쥐어 너클 호가 어떻게 솟는지 비교해 보세요.",
    "steps": [
        ("1단계: 손등 판과 가운뎃손가락이 가장 높은 너클 호를 긋습니다.", dp(_back05[:2], GOOD, 4)),
        ("2단계: 손목 가운데에서 각 너클로 신근 힘줄 부채를 그립니다.", dp(_back05[:2], INK, 3) + dp(_back05[2:], GOOD, 4)),
        ("3단계: 너클에서 시작하는 손가락과 옆으로 나오는 엄지를 붙입니다.", dp(_back05, INK, 3) + dp(_fing05, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손등 손가락을 손바닥처럼 너클보다 아래 주름에서 시작해 손가락이 짧고 힘줄이 없는 예",
                dp(_back05[:1], INK, 3) + dp([R1([_V05.p((x, -0.8, 0)), _V05.p((x, -1.55, 0))]) for x in (-0.33, -0.1, 0.13, 0.33)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "손등을 그으세요: 손등 판, 너클 호, 손목 가운데에서 너클로 퍼지는 힘줄 네 개, 너클에서 시작하는 손가락 네 개, 옆으로 나오는 엄지. " + LINE_NOTE,
        "spec": spec(_back05 + _fing05, [], tol=22.0, key_points=[_V05.p(KNUCKLES[f]) for f in ORDER]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손등을 뒤로 기울여(짧아 보이게) 손가락을 살짝 굽힌 손을 그리세요: 짧아진 손등 판, 더 굽은 너클 호, 힘줄, 손가락, 엄지. " + LINE_NOTE,
        "spec": spec(_back05i, [], tol=24.0),
    },
    "demo": ["손등 판", "너클 호"] + [f"{n} 힘줄" for n in ("검지", "중지", "약지", "소지")] + ["검지", "중지", "약지", "소지", "엄지"],
}

# ============================================================================================= H04-06 주먹
_FIST = {f: (85, 100, 60) for f in ORDER}
_H06 = Hand(_FIST, thumb=(20, 45, 55, 30))
_V06 = View((400, 900), 420, yaw=90)
_fist06 = [_V06.line([(0, 0, 0), (0, -1.0, 0)])] + [_V06.line(_H06.chains[f]) for f in ("index", "little", "thumb")]
_V06i = View((540, 760), 420, yaw=20, pitch=50, mirror=True)
_fist06i = [_V06i.line(Hand.palm_outline(), 4), _V06i.line(Hand.knuckle_arc(), 5)] + [_V06i.line(_H06.chains[f]) for f in ORDER + ("thumb",)]
LESSONS["H04-06"] = {
    "summary": "주먹은 손가락이 세 관절 모두 굽어 손바닥 안으로 말려 들어간 덩어리입니다. 옆에서 보면 손가락 첫 마디가 손바닥과 거의 직각을 이루며 너클이 각진 모서리가 되고, 엄지는 검지와 중지의 가운데 마디 위를 덮습니다.",
    "skill": "세 관절을 굽힌 손가락과 덮는 엄지로 주먹 덩어리를 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 주먹 = 상자\n"
        "**손가락이 접혀 상자가 된다**: 손가락 첫 마디가 너클에서 거의 **직각**으로 굽고, 가운데·끝마디가 다시 손바닥 쪽으로 접혀 손끝이 손바닥의 손가락 밑 살집에 닿습니다. 옆에서 보면 계단 모양입니다.\n\n"
        "**너클이 모서리**: 주먹의 앞면은 첫 마디 손등이 이루는 평평한 면이고, 그 위 모서리가 너클 호입니다. 너클 호가 주먹의 방향을 알려 줍니다.\n\n"
        "**엄지의 자리**: 엄지는 검지와 중지 가운데 마디 위를 **가로질러 덮습니다**. 엄지를 손가락 안에 넣으면 약한 주먹입니다.\n\n"
        "**새끼 쪽이 더 깊다**: 새끼손가락은 짧고 너클이 낮아 주먹 아래쪽이 조금 좁고 비스듬합니다.\n\n"
        "**그리는 순서**: 손바닥 판 → 너클 호 → 첫 마디 면(주먹 앞면) → 접힌 가운데·끝마디 → 엄지."
    ),
    "why": "주먹은 액션 그림에 가장 자주 나오는 손입니다. 상자처럼 각진 구조를 알면 어떤 각도의 주먹도 힘 있게 그릴 수 있습니다.",
    "review": "주먹을 쥐고 옆, 앞, 위에서 보며 너클 호와 첫 마디 면, 엄지 위치를 관찰하세요.",
    "steps": [
        ("1단계: 옆에서 본 손바닥선과, 너클에서 직각으로 굽는 첫 마디를 긋습니다.", dp(_fist06[:1], INK, 3) + dp([_V06.line(_H06.chains["index"][:2])], GOOD, 5)),
        ("2단계: 가운데·끝마디를 다시 손바닥 쪽으로 접어 손끝이 손바닥에 닿게 합니다.", dp(_fist06[:1], INK, 3) + dp(_fist06[1:3], GOOD, 4)),
        ("3단계: 엄지를 검지·중지 가운데 마디 위로 덮어 주먹을 완성합니다.", dp(_fist06[:3], INK, 3) + dp(_fist06[3:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손가락을 둥글게만 말아 너클 모서리 없는 공 모양 주먹을 그리고 엄지를 안에 숨긴 예",
                dp(_fist06[:1], INK, 3) + dp([circle(_V06.p((0, -0.95, 0.32)), 150)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆에서 본 주먹을 그으세요: 손바닥선, 너클에서 직각으로 굽어 손바닥으로 돌아오는 검지와 새끼손가락, 가운데 마디 위를 덮는 엄지. " + LINE_NOTE,
        "spec": spec(_fist06, [], tol=22.0, key_points=[_V06.p(KNUCKLES["index"]), _V06.p(CMC)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손등 쪽에서 비스듬히 내려다본 주먹을 그리세요: 손등 판, 너클 호, 접힌 네 손가락, 엄지. " + LINE_NOTE,
        "spec": spec(_fist06i, [], tol=24.0),
    },
    "demo": ["손바닥선과 검지", "새끼손가락", "엄지"],
}

# ============================================================================================= H04-07 물건 쥔 손


def grip_chain(knuckle, lengths, R):
    """Finger joints on the circle of a held cylinder whose axis runs across the palm and which touches the
    palm at the knuckle: each segment is a chord of the circle (central angle 2 asin(L / 2R))."""
    x, y0, _ = knuckle
    cy, cz = y0, R
    pts, a = [knuckle], 0.0
    for L in lengths:
        a += 2 * math.asin(min(1.0, L / (2 * R)))
        pts.append((x, cy - R * math.sin(a), cz - R * math.cos(a)))
    return pts


def grip(R, view, thumb):
    cyl = view.line([(0, KNUCKLES["middle"][1] - R * math.sin(t), R - R * math.cos(t)) for t in (2 * math.pi * i / 40 for i in range(41))])
    chains = [view.line(grip_chain(KNUCKLES[f], LENGTHS[f], R)) for f in ("index", "little")]
    th = view.line(Hand(thumb=thumb).chains["thumb"])
    return cyl, chains, th


_V07 = View((360, 960), 400, yaw=90)
_cyl07, _ch07, _th07 = grip(0.36, _V07, (5, 70, 40, 20))
_palm07 = _V07.line([(0, 0, 0), (0, -1.0, 0)])
_cyl07i, _ch07i, _th07i = grip(0.22, _V07, (5, 60, 55, 30))
LESSONS["H04-07"] = {
    "summary": "물건을 쥔 손은 손가락이 물건의 표면을 따라 감깁니다. 원통을 쥐면 각 마디가 원 위의 현이 되어 관절이 원둘레에 놓이고, 원통이 가늘수록 손가락이 더 많이 감깁니다. 엄지는 반대쪽에서 마주 눌러 잡습니다.",
    "skill": "쥔 물건의 형태를 먼저 그리고 손가락 마디를 그 표면에 감아 쥔 손을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 물건이 먼저\n"
        "**물건을 먼저 그린다**: 쥔 손은 물건의 형태가 결정합니다. 컵 손잡이, 칼자루, 펜 같은 물건을 먼저 그리고 손을 그 둘레에 감습니다.\n\n"
        "**마디는 원의 현**: 원통을 쥘 때 손가락 마디는 곧은 뼈이므로 곡면에 딱 붙지 못하고 **현(원 위 두 점을 잇는 직선)**이 됩니다. 관절이 원둘레 위에 놓이고 마디 사이가 원 안쪽을 지납니다.\n\n"
        "**굵기와 감김**: 원통이 굵으면 손가락이 반 바퀴쯤 감기고, 가늘면 거의 한 바퀴를 감아 손끝이 손바닥 가까이 돌아옵니다. 마디 길이는 같으므로 한 마디가 차지하는 원의 각도가 커집니다.\n\n"
        "**엄지는 반대쪽**: 엄지는 손가락들의 반대쪽에서 물건을 눌러 고정합니다. 힘껏 쥐면 엄지 끝이 검지나 중지 위에 겹칩니다.\n\n"
        "**손가락마다 조금씩 다르다**: 새끼손가락은 짧아 덜 감기고, 손가락이 물건을 따라 비스듬히 계단처럼 놓입니다."
    ),
    "why": "물건과 손이 따로 노는 그림은 손이 물건을 들고 있는 것처럼 보이지 않습니다. 물건의 표면에 마디를 감으면 무게와 힘이 전해집니다.",
    "review": "굵은 컵과 가는 펜을 차례로 쥐어 보며, 손가락이 얼마나 감기는지와 엄지 위치가 어떻게 달라지는지 비교하세요.",
    "steps": [
        ("1단계: 쥘 원통(옆에서 본 원)을 손바닥에 닿게 먼저 그립니다.", dp([_palm07], INK, 3) + dp([_cyl07], GOOD, 4)),
        ("2단계: 너클에서 시작해 관절이 원둘레에 놓이도록 마디를 현으로 감습니다.", dp([_palm07, _cyl07], INK, 3) + dp(_ch07, GOOD, 4)),
        ("3단계: 가는 원통이면 같은 마디가 원의 더 큰 각도를 차지해 손가락이 더 많이 감깁니다. 엄지는 원통 반대쪽에서 눌러 잡습니다.", dp([_palm07], INK, 3) + dp([_cyl07] + _ch07, GUIDE, 2) + dp([_cyl07i] + _ch07i, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 원통을 그리지 않고 손가락을 둥글게 말아 물건이 손가락을 뚫고 지나가는 예",
                dp([_palm07], INK, 3) + dp([circle(_V07.p((0, -1.0, 0.25)), 110)] + [curve([_V07.p(KNUCKLES["index"]), _V07.p((0, -1.45, 0.2)), _V07.p((0, -1.2, 0.55))], 6)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆에서 본, 굵은 원통을 쥔 손을 그으세요: 손바닥에 닿는 원통의 원, 관절이 원둘레에 놓이도록 감은 검지와 새끼손가락(엄지는 원통 반대쪽에 있어 이 실습에서는 생략). " + LINE_NOTE,
        "spec": spec([_cyl07] + _ch07, [_palm07], tol=22.0, key_points=[_V07.p(KNUCKLES["index"])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 가는 원통을 쥔 손을 그리세요: 작은 원, 더 많이 감기는 검지와 새끼손가락(관절은 원둘레에). " + LINE_NOTE,
        "spec": spec([_cyl07i] + _ch07i, [_palm07], tol=24.0),
    },
    "demo": ["원통", "검지", "새끼손가락"],
}

# ============================================================================================= H04-08 손의 단축
_H08 = Hand({f: (10, 10, 5) for f in ORDER})
_V08 = View((540, 860), 400, pitch=62)
_fs08 = hand_lines(_H08, _V08, arc=True) + [tip_arc(_H08, _V08)]
_H08i = Hand({"middle": (85, 100, 60), "ring": (85, 100, 60), "little": (85, 100, 60)}, thumb=(20, 45, 55, 30))
_V08i = View((540, 820), 420, pitch=70, yaw=-15)
_fs08i = hand_lines(_H08i, _V08i, arc=True)
LESSONS["H04-08"] = {
    "summary": "손이 보는 사람 쪽으로 향하면 손바닥과 손가락이 짧아 보입니다(단축). 길이를 재서 그리지 말고, 너클 호와 손끝 호가 더 굽은 타원이 되는 것과 앞으로 나온 손가락 끝이 손바닥과 겹치는 것을 그려야 합니다.",
    "skill": "너클 호·손끝 호의 휘어짐과 겹침으로 단축된 손을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 단축된 손\n"
        "**길이가 줄어든다**: 손이 보는 사람 쪽으로 기울수록 손바닥과 손가락이 짧게 보입니다. 머릿속의 '실제 길이'대로 그리면 손이 납작하게 펴진 것처럼 보입니다.\n\n"
        "**호가 더 굽는다**: 너클 호와 손끝 호는 원래 완만한 호이지만, 기울어진 원판처럼 보이면서 **더 굽은 타원 호**가 됩니다(F03 타원). 호의 굽기가 기울기를 보여 줍니다.\n\n"
        "**겹침**: 가까운 손가락 끝이 손바닥과 먼 손가락을 **가립니다**. 앞에 있는 마디부터 그리고, 뒤에 있는 것은 가려진 만큼 지웁니다.\n\n"
        "**마디 상자**: 마디를 원통이나 상자로 생각하면 단축된 길이와 끝 면(손톱, 손가락 끝 원)이 보입니다. 가리키는 손가락은 끝이 원으로 보일 만큼 짧아집니다.\n\n"
        "**참고 사진 필수**: 단축은 상상으로 그리기 어려운 각도입니다. 자신의 손을 촬영해 비교합니다."
    ),
    "why": "앞으로 내민 손은 화면에 박력을 주지만 가장 실패하기 쉬운 각도입니다. 호의 굽기와 겹침 규칙으로 설득력 있게 그릴 수 있습니다.",
    "review": "휴대폰 카메라 쪽으로 손을 내밀어 사진을 찍고, 너클 호와 손끝 호가 얼마나 굽어 보이는지 표시해 보세요.",
    "steps": [
        ("1단계: 기울어진 손바닥 판은 짧아지고, 너클 호는 더 굽은 타원 호가 됩니다.", dp(_fs08[:2], GOOD, 4)),
        ("2단계: 짧아진 손가락을 너클에서 뻗고 손끝 호도 같은 방향으로 굽게 잇습니다.", dp(_fs08[:2], INK, 3) + dp(_fs08[2:6] + _fs08[7:], GOOD, 4)),
        ("3단계: 엄지를 더해 완성합니다. 앞에 있는 것이 뒤의 것을 가립니다.", dp(_fs08[:6] + _fs08[7:], INK, 3) + dp(_fs08[6:7], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손을 앞으로 내밀었는데 손가락을 실제 길이대로 길게 그려 손이 펴진 채 누워 보이는 예",
                dp(_fs08[:2], INK, 3) + dp([R1([_V08.p(KNUCKLES[f]), (_V08.p(KNUCKLES[f])[0], 120)]) for f in ORDER], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "보는 사람 쪽으로 기울어진 손바닥을 그으세요: 짧아진 손바닥 판, 굽은 너클 호, 짧아진 손가락 네 개, 엄지, 같은 방향으로 굽은 손끝 호. " + LINE_NOTE,
        "spec": spec(_fs08, [], tol=22.0, key_points=[_V08.p(KNUCKLES[f]) for f in ORDER]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 검지로 보는 사람을 가리키는 손을 그리세요(검지만 펴고 나머지는 접음): 짧아진 손바닥 판, 너클 호, 아주 짧아진 검지, 접힌 손가락, 엄지. " + LINE_NOTE,
        "spec": spec(_fs08i, [], tol=24.0),
    },
    "demo": ["손바닥 판", "너클 호", "검지", "중지", "약지", "소지", "엄지", "손끝 호"],
}

# ============================================================================================= H04-09 손 제스처
_POINT = {"index": (0, 0, 0), "middle": (85, 100, 60), "ring": (85, 100, 60), "little": (85, 100, 60)}
_H09 = Hand(_POINT, thumb=(15, 45, 60, 35))
_V09 = View((520, 980), 400, yaw=-30)
_g09 = hand_lines(_H09, _V09, arc=True)
_VSIGN = {"index": (0, 0, 0), "middle": (0, 0, 0), "ring": (85, 100, 60), "little": (85, 100, 60)}
_H09i = Hand(_VSIGN, spread=3.2, thumb=(15, 45, 60, 35))
_V09i = View((540, 980), 400, roll=6)
_g09i = hand_lines(_H09i, _V09i, arc=True)
LESSONS["H04-09"] = {
    "summary": "손 제스처는 어떤 손가락이 펴지고 어떤 손가락이 접혔는지로 정해집니다. 가리키기는 검지만 펴고 나머지를 주먹처럼 접으며 엄지가 접힌 손가락을 덮습니다. 손바닥 판과 너클 호를 먼저 잡고 손가락마다 관절 각도를 정합니다.",
    "skill": "손가락별 관절 각도를 정해 가리키기·브이 같은 제스처를 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 제스처 = 손가락별 각도 조합\n"
        "**먼저 판과 호**: 어떤 제스처든 손바닥 판과 너클 호부터 잡습니다. 손가락은 너클에서 출발합니다.\n\n"
        "**손가락마다 상태를 정한다**: 펴짐 / 조금 굽음 / 주먹처럼 접힘(H04-02, 06).\n"
        "- **가리키기**: 검지 펴짐, 나머지 접힘, 엄지가 중지 가운데 마디를 덮음.\n"
        "- **브이(V)**: 검지와 중지 펴서 벌림, 약지·새끼 접힘, 엄지가 약지 위를 덮음.\n"
        "- **오케이**: 엄지와 검지 끝이 만나 고리, 나머지는 펴서 부채꼴로 조금 굽음.\n"
        "- **엄지 척**: 네 손가락 주먹, 엄지만 위로.\n\n"
        "**한 손가락만 움직이지 않는다**: 한 손가락을 접으면 이웃 손가락도 조금 따라 굽습니다(힘줄이 이어져 있음). 완전히 곧은 손가락 옆에 완전히 접힌 손가락은 긴장된 손입니다.\n\n"
        "**연기**: 같은 제스처도 손목 각도와 손가락의 힘 빼기로 감정이 달라집니다. 힘을 빼면 손가락이 조금씩 더 굽고 부채가 자연스럽게 벌어집니다."
    ),
    "why": "손 제스처는 얼굴 다음으로 감정과 의도를 많이 전합니다. 손가락별 각도로 생각하면 어떤 제스처도 구조적으로 그릴 수 있습니다.",
    "review": "거울 앞에서 가리키기, 브이, 오케이, 엄지 척을 하며 손가락마다 어떤 관절이 굽었는지 적어 보세요.",
    "steps": [
        ("1단계: 비스듬한 손바닥 판과 너클 호를 잡습니다.", dp(_g09[:2], GOOD, 4)),
        ("2단계: 검지는 곧게 펴고, 중지·약지·새끼는 주먹처럼 접습니다.", dp(_g09[:2], INK, 3) + dp(_g09[2:6], GOOD, 4)),
        ("3단계: 엄지가 접힌 중지 위를 덮게 해 가리키기를 완성합니다.", dp(_g09[:6], INK, 3) + dp(_g09[6:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 접힌 손가락을 손바닥 아래에 짧은 막대로만 붙여 접힌 마디의 부피가 없는 예",
                dp(_g09[:3], INK, 3) + dp([R1([_V09.p(KNUCKLES[f]), _V09.p((KNUCKLES[f][0], -0.85, 0))]) for f in ("middle", "ring", "little")], WRONG, 5) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "가리키는 손을 그으세요: 손바닥 판, 너클 호, 곧게 편 검지, 접힌 중지·약지·새끼, 접힌 손가락 위를 덮는 엄지. " + LINE_NOTE,
        "spec": spec(_g09, [], tol=22.0, key_points=[_V09.p(KNUCKLES[f]) for f in ORDER]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 브이(V) 손을 그리세요: 손바닥 판, 너클 호, 벌려 편 검지와 중지, 접힌 약지와 새끼, 약지 위를 덮는 엄지. " + LINE_NOTE,
        "spec": spec(_g09i, [], tol=24.0),
    },
    "demo": ["손바닥 판", "너클 호", "검지", "중지", "약지", "소지", "엄지"],
}

# ------------------------------------------------------------------------------------------ foot model


class FootSide:
    """Outer side of a right foot, toes to +x, standing on the ground line G; L = foot length. raise_deg turns the
    heel, ankle and arch up about the ball (tip-toe or a heel), while the toes stay flat on the ground."""

    def __init__(self, hx, G, L, raise_deg=0.0):
        self.hx, self.G, self.L, self.r = hx, G, L, raise_deg
        self.ball = (hx + 0.72 * L, G)

    def _p(self, u, v, rigid=True):
        q = (self.hx + u * self.L, self.G - v * self.L)
        return F.rot(q, self.ball, self.r) if rigid else q

    def heel(self):
        c = self._p(0.13, 0.12)
        return circle(c, 0.12 * self.L)

    def top(self):
        return curve([self._p(0.3, 0.5), self._p(0.36, 0.33), self._p(0.55, 0.24), self._p(0.72, 0.13)] + [self._p(0.86, 0.08, False), self._p(1.0, 0.04, False)], 5)

    def sole(self):
        return curve([self._p(0.05, 0.06), self._p(0.15, 0.0), self._p(0.45, 0.0), self._p(0.72, 0.0), self._p(1.0, 0.0, False)], 4)

    def toes(self):
        return R1([self._p(0.72, 0.13), self._p(0.72, 0.0)])

    def ankle(self):
        return self._p(0.2, 0.27)

    def back(self):
        return curve([self._p(0.16, 0.55), self._p(0.1, 0.3), self._p(0.02, 0.12), self._p(0.05, 0.06)], 4)

    def outline(self):
        return [self.back(), self.top(), self.sole()]


def foot_top(cx, top, L, mirror=False):
    """A right foot seen from above, toes up: heel at the bottom, the inner (big-toe) edge nearly straight, the
    outer edge curved; the toe tips step down from the big toe outward."""
    s = -1 if mirror else 1

    def P(u, v):
        return (cx + s * u * L, top + v * L)
    outline = closed([P(-0.17, 0.02), P(-0.2, 0.25), P(-0.16, 0.6), P(-0.12, 0.9), P(0.0, 0.98), P(0.12, 0.9), P(0.16, 0.6),
                      P(0.24, 0.3), P(0.24, 0.13), P(0.16, 0.06), P(0.04, 0.03)], 4)
    inner = R1([P(-0.2, 0.25), P(-0.13, 0.92)])
    tips = curve([P(-0.13, 0.0), P(0.0, 0.05), P(0.08, 0.08), P(0.15, 0.12), P(0.21, 0.17)], 4)
    return outline, inner, tips, P


LESSONS_FOOT_NOTE = None

# ============================================================================================= H04-10 발의 기본 덩어리
_F10 = FootSide(170, 900, 760)
_G10 = R1([(40, 900), (1040, 900)])
_parts10 = [_F10.heel(), _F10.top(), _F10.sole(), _F10.toes()]
_ft10i, _in10i, _tip10i, _P10i = foot_top(540, 110, 860)
LESSONS["H04-10"] = {
    "summary": "발은 세 덩어리로 단순화합니다. 둥근 뒤꿈치, 발목에서 발볼까지 내려가는 쐐기(발등), 납작한 발가락 덩어리입니다. 옆에서 보면 발등선은 발목에서 발끝으로 비스듬히 내려가고, 발바닥은 뒤꿈치와 발볼에서 땅에 닿습니다.",
    "skill": "뒤꿈치·쐐기·발가락 세 덩어리로 발을 옆과 위에서 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 발 = 뒤꿈치 + 쐐기 + 발가락\n"
        "**뒤꿈치**: 발 뒤의 둥근 덩어리. 아킬레스건이 붙고, 옆에서 보면 발목보다 뒤로 둥글게 나옵니다.\n\n"
        "**쐐기**: 발목에서 발볼까지 발등이 **비스듬히 내려가는 경사면**. 발에서 가장 높은 곳은 발목 앞, 가장 낮은 곳은 발가락입니다.\n\n"
        "**발가락 덩어리**: 발볼(발가락 뿌리)에서 꺾여 땅에 납작하게 놓입니다. 발 길이의 약 1/4.\n\n"
        "**위에서 보면**: 안쪽(엄지 쪽) 가장자리는 거의 곧고, 바깥쪽은 둥글게 휩니다. 발가락 끝을 이으면 엄지에서 새끼발가락으로 **비스듬히 내려가는 선**입니다(둘째 발가락이 가장 긴 사람도 있음).\n\n"
        "**발 길이**: 대략 머리 길이와 비슷하고, 아래팔 길이와도 비슷합니다. 인물 전신에서 발을 너무 작게 그리면 서 있는 힘이 없어 보입니다."
    ),
    "why": "발을 한 덩어리 신발 모양으로 그리면 걷거나 서는 동작에서 발목이 꺾이는 곳을 알 수 없습니다. 세 덩어리로 나누면 어떤 자세도 구조적으로 그릴 수 있습니다.",
    "review": "맨발을 옆과 위에서 사진으로 찍고, 뒤꿈치·쐐기·발가락 세 덩어리와 발가락 끝 기울기를 표시해 보세요.",
    "steps": [
        ("1단계: 바닥선 위에 둥근 뒤꿈치를 놓습니다.", dp([_G10], GUIDE, 2) + dp(_parts10[:1], GOOD, 4)),
        ("2단계: 발목 앞에서 발볼로 비스듬히 내려가는 쐐기 발등선과, 뒤꿈치와 발볼이 닿는 발바닥선을 긋습니다.", dp([_G10], GUIDE, 2) + dp(_parts10[:1], INK, 3) + dp(_parts10[1:3], GOOD, 4)),
        ("3단계: 발볼에서 발가락 덩어리를 나눕니다.", dp([_G10], GUIDE, 2) + dp(_parts10[:3], INK, 3) + dp(_parts10[3:], GOOD, 5) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 발을 발등이 평평한 상자로 그려 발목과 발가락의 높이 차이가 없는 예",
                dp([_G10], GUIDE, 2) + dp([rect(170, 700, 930, 900)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆에서 본 발(발가락이 오른쪽)의 세 덩어리를 그으세요: 둥근 뒤꿈치, 발목 앞에서 발끝으로 비스듬히 내려가는 발등선, 발바닥선, 발볼에서 나누는 발가락 경계. " + LINE_NOTE,
        "spec": spec(_parts10, [_G10], tol=22.0, key_points=[_F10.ball, _F10.ankle()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위에서 본 오른발을 그리세요(발가락이 위): 외곽(안쪽은 거의 곧고 바깥쪽은 휨), 안쪽 가장자리 직선, 엄지에서 새끼발가락으로 내려가는 발가락 끝선. " + LINE_NOTE,
        "spec": spec([_ft10i, _in10i, _tip10i], [], tol=24.0),
    },
    "demo": ["뒤꿈치", "발등선", "발바닥선", "발가락 경계"],
}

# ============================================================================================= H04-11 발가락
_ft11, _in11, _tip11, _P11 = foot_top(540, 80, 900)
_TOE_X = (-0.13, 0.0, 0.08, 0.15, 0.21)
_TOE_LEN = ((0.11, 0.1), (0.07, 0.04, 0.035), (0.065, 0.035, 0.03), (0.055, 0.03, 0.028), (0.045, 0.025, 0.025))
_BASE_V = (0.3, 0.3, 0.31, 0.33, 0.36)


def toe_chains(P, curl=0.0):
    """Toe chains from the toe roots (ball line) to the tips; curl shortens the visible segments (toes bent
    down and gripping, seen from above)."""
    out = []
    for x, lens, v in zip(_TOE_X, _TOE_LEN, _BASE_V):
        pts, cur = [P(x * 1.05, v)], v
        for k, L in enumerate(lens):
            cur -= L * (1 - curl * (0.3 + 0.35 * k))
            pts.append(P(x, cur))
        out.append(R1(pts))
    return out


_toes11 = toe_chains(_P11)
_ball11 = curve([_P11(-0.19, 0.31), _P11(0.0, 0.3), _P11(0.24, 0.38)], 4)
_tips11 = R1([c[-1] for c in _toes11])
# I: side view of the toes bent up on tip-toe: the toes stay flat on the ground while the foot pivots at the ball
_F11i = FootSide(160, 880, 740, raise_deg=32)
_side11i = _F11i.outline() + [_F11i.toes()]
LESSONS["H04-11"] = {
    "summary": "엄지발가락은 두 마디로 크고 넓으며, 나머지 네 발가락은 세 마디로 작고 짧습니다. 발가락 뿌리(발볼)는 바깥쪽으로 갈수록 뒤로 물러나 비스듬한 선을 이루고, 발가락 끝도 그 선을 따라 내려갑니다.",
    "skill": "엄지발가락과 나머지 발가락의 마디·크기·뿌리선으로 발가락을 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 발가락의 구조\n"
        "**엄지발가락**: 두 마디, 가장 크고 넓으며 발가락 전체 폭의 약 1/3. 체중을 밀어내는 발가락입니다. 끝이 살짝 위로 들립니다.\n\n"
        "**나머지 네 발가락**: 세 마디지만 짧고, 끝마디는 아래로 굽어 바닥을 잡습니다. 위에서 보면 마디가 짧게 겹쳐 보입니다.\n\n"
        "**뿌리선(발볼)**: 발가락 뿌리는 일직선이 아니라 **바깥쪽으로 갈수록 뒤로 물러나는 비스듬한 선**입니다. 그래서 새끼발가락이 엄지보다 한참 뒤에서 시작합니다.\n\n"
        "**끝선**: 발가락 끝을 이으면 엄지(또는 둘째)에서 새끼로 비스듬히 내려갑니다.\n\n"
        "**발끝으로 서면**: 발가락은 땅에 그대로 놓이고 발볼에서 **위로 꺾입니다**. 발등은 발볼을 중심으로 일어서고, 발가락 뿌리 관절이 크게 굽습니다."
    ),
    "why": "발가락을 손가락처럼 길고 고르게 그리면 발이 손처럼 보입니다. 큰 엄지와 작은 네 발가락, 비스듬한 뿌리선이 발다움을 만듭니다.",
    "review": "맨발을 위에서 보고 발가락 뿌리선과 끝선의 기울기를 그려 보고, 발끝으로 서서 발가락이 꺾이는 곳을 확인하세요.",
    "steps": [
        ("1단계: 위에서 본 발 외곽 안에 바깥쪽으로 물러나는 발볼(뿌리)선을 긋습니다.", dp([_ft11], GUIDE, 2) + dp([_ball11], GOOD, 4)),
        ("2단계: 크고 두 마디인 엄지발가락과, 작고 세 마디인 네 발가락을 뿌리선에서 뻗습니다.", dp([_ft11], GUIDE, 2) + dp([_ball11], INK, 3) + dp(_toes11, GOOD, 4)),
        ("3단계: 발가락 끝을 이어 엄지에서 새끼로 내려가는 끝선을 확인합니다.", dp([_ft11], GUIDE, 2) + dp([_ball11] + _toes11, INK, 3) + dp([_tips11], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 발가락 다섯 개를 같은 크기·같은 뿌리 높이로 나란히 세워 손가락처럼 보이는 예",
                dp([_ft11], GUIDE, 2) + dp([R1([_P11(x, 0.3), _P11(x, 0.06)]) for x in (-0.13, -0.05, 0.03, 0.11, 0.19)] + [R1([_P11(-0.2, 0.3), _P11(0.24, 0.3)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "위에서 본 오른발(회색 외곽)의 발가락을 그으세요: 바깥쪽으로 물러나는 발볼 뿌리선, 두 마디의 큰 엄지발가락, 세 마디의 작은 발가락 넷, 발가락 끝을 잇는 비스듬한 끝선. " + LINE_NOTE,
        "spec": spec([_ball11] + _toes11 + [_tips11], [_ft11], tol=20.0, key_points=[c[0] for c in _toes11]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 바깥쪽에서 본 발끝으로 선 오른발을 그리세요: 발볼을 중심으로 일어선 뒤꿈치와 발등(뒤 윤곽, 발등선, 발바닥선), 땅에 납작하게 남은 발가락, 발볼의 꺾임선. " + LINE_NOTE,
        "spec": spec(_side11i, [R1([(40, 880), (1040, 880)])], tol=24.0),
    },
    "demo": ["발볼 뿌리선", "엄지발가락", "둘째 발가락", "셋째 발가락", "넷째 발가락", "새끼발가락", "발가락 끝선"],
}

# ============================================================================================= H04-12 발바닥과 아치


def sole_view(cx, top, L, arch=0.55):
    """Sole of a right foot, toes up, seen from below (so the big toe is on the viewer's right): heel pad,
    the outer band that touches the ground, the ball pad and the toe pads. arch = how deep the inner notch is."""
    def P(u, v):
        return (cx - u * L, top + v * L)
    heel = F.ellipse(P(0.0, 0.84), 0.13 * L, 0.11 * L, 0.0, 32)
    band = curve([P(0.12, 0.78), P(0.17, 0.55), P(0.2, 0.38)], 4)
    inner = curve([P(-0.11, 0.78), P(-0.11 + 0.1 * arch, 0.6), P(-0.15, 0.4)], 4)
    ball = curve([P(-0.2, 0.36), P(-0.05, 0.27), P(0.12, 0.3), P(0.22, 0.38)], 4)
    pads = [circle(P(x, v), r * L) for x, v, r in ((-0.13, 0.12, 0.055), (0.0, 0.15, 0.035), (0.07, 0.18, 0.032), (0.13, 0.22, 0.03), (0.19, 0.27, 0.028))]
    return [heel, band, inner, ball] + pads


_sole12 = sole_view(540, 60, 900)
_sole12i = sole_view(540, 80, 860, arch=1.6)
LESSONS["H04-12"] = {
    "summary": "발바닥은 뒤꿈치 살집, 바깥쪽 띠, 발볼, 발가락 끝 살집이 땅에 닿고, 안쪽은 아치로 떠 있습니다. 그래서 발자국은 안쪽이 움푹 들어간 모양이 됩니다. 아치가 높을수록 안쪽 홈이 깊고 바깥 띠가 가늘어집니다.",
    "skill": "뒤꿈치·바깥 띠·발볼·발가락 살집과 안쪽 아치로 발바닥을 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 땅에 닿는 곳과 뜬 곳\n"
        "**땅에 닿는 네 곳**\n"
        "- **뒤꿈치 살집**: 둥글고 두꺼운 쿠션.\n"
        "- **바깥쪽 띠**: 새끼발가락 쪽 가장자리를 따라 이어지는 가는 띠.\n"
        "- **발볼**: 발가락 뿌리 아래의 가로 살집. 엄지 쪽이 가장 크고 두껍습니다.\n"
        "- **발가락 끝 살집**: 엄지는 크고, 나머지는 작은 원.\n\n"
        "**안쪽 아치**: 뒤꿈치와 엄지 쪽 발볼 사이의 안쪽이 **떠 있어** 발자국에서 움푹 빠집니다(H02-13). 아치는 걸을 때 용수철 역할을 합니다.\n\n"
        "**아치 높이는 사람마다**: 높은 아치는 안쪽 홈이 깊고 바깥 띠가 가늘며, 평발은 홈이 거의 없습니다. 캐릭터 설정에 따라 다르게 그릴 수 있습니다.\n\n"
        "**발바닥이 보이는 자세**: 무릎 꿇기, 엎드리기, 달리는 뒷발 등에서 발바닥이 보입니다. 이때 뒤꿈치와 발볼 살집이 가장 두드러지고, 아치 쪽은 그늘이 집니다."
    ),
    "why": "발바닥이 보이는 자세는 생각보다 많습니다. 땅에 닿는 살집과 뜬 아치를 구분하면 발바닥에 입체감과 무게가 생깁니다.",
    "review": "젖은 발로 종이나 바닥을 밟아 발자국을 보고, 안쪽 홈의 깊이와 바깥 띠의 폭을 확인하세요.",
    "steps": [
        ("1단계: 둥근 뒤꿈치 살집과 바깥쪽 가는 띠를 그립니다.", dp(_sole12[:2], GOOD, 4)),
        ("2단계: 안쪽 아치의 홈 경계와 발가락 뿌리 아래의 발볼을 긋습니다.", dp(_sole12[:2], INK, 3) + dp(_sole12[2:4], GOOD, 4)),
        ("3단계: 큰 엄지 살집과 작은 발가락 살집을 붙입니다.", dp(_sole12[:4], INK, 3) + dp(_sole12[4:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 발바닥을 안쪽 홈 없이 매끈한 타원으로 그려 아치가 없는 평평한 판처럼 보이는 예",
                dp([F.ellipse((540, 520), 190, 420, 0.0, 40)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "아래에서 본 오른발 발바닥을 그으세요(발가락이 위, 엄지가 오른쪽): 뒤꿈치 살집, 바깥쪽 띠, 안쪽 아치 홈의 경계, 발볼, 발가락 살집 다섯 개. " + LINE_NOTE,
        "spec": spec(_sole12, [], tol=20.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 아치가 높은 발의 발바닥을 그리세요: 같은 구성이지만 안쪽 아치 홈의 경계가 훨씬 깊게 들어갑니다. " + LINE_NOTE,
        "spec": spec(_sole12i, [], tol=22.0),
    },
    "demo": ["뒤꿈치 살집", "바깥 띠", "아치 경계", "발볼", "엄지 살집", "둘째 살집", "셋째 살집", "넷째 살집", "새끼 살집"],
}

# ============================================================================================= H04-13 측면 발
_F13 = FootSide(150, 880, 780)
_G13 = R1([(40, 880), (1040, 880)])
_out13 = _F13.outline() + [_F13.heel(), circle(_F13.ankle(), 26)]
_F13i = FootSide(170, 900, 700, raise_deg=22)
_out13i = _F13i.outline() + [_F13i.heel(), circle(_F13i.ankle(), 24), _F13i.toes()]
LESSONS["H04-13"] = {
    "summary": "바깥쪽에서 본 발은 바닥에 거의 전부 닿아 평평하고, 바깥 복사뼈는 안쪽보다 낮고 뒤에 있습니다. 발목 뒤로 둥근 뒤꿈치가 나오고, 발등선은 발목 앞에서 발끝으로 완만하게 내려갑니다.",
    "skill": "바깥쪽 발의 윤곽·낮은 복사뼈·뒤꿈치를 그리고 발볼 중심의 움직임을 적용하는 능력",
    "minutes": 20,
    "theory": (
        "### 바깥쪽에서 본 발\n"
        "**바닥에 평평하게**: 바깥쪽은 아치가 없어 뒤꿈치부터 새끼발가락까지 바닥에 거의 붙습니다(안쪽 H02-13과 비교).\n\n"
        "**바깥 복사뼈**: 안쪽 복사뼈보다 **낮고 조금 뒤**에 있습니다. 발 옆모습에서 발목 아래 뒤쪽의 둥근 돌기.\n\n"
        "**윤곽 리듬**: 뒤는 아킬레스건 → 둥근 뒤꿈치, 위는 발목 앞의 높은 곳 → 완만한 발등 경사 → 발가락, 아래는 곧은 바닥선.\n\n"
        "**발볼이 축**: 발뒤꿈치를 들면 발 전체가 **발볼을 중심으로** 돌고 발가락은 바닥에 남습니다. 걷기의 마지막 순간(A05-08 올라감)과 발끝으로 서기가 이 움직임입니다. 발 길이는 변하지 않습니다."
    ),
    "why": "옆모습 발은 걷기·달리기 그림에서 가장 많이 나옵니다. 평평한 바깥 바닥과 발볼 축을 알면 걸음마다 발 모양이 자연스럽게 바뀝니다.",
    "review": "옆으로 서서 뒤꿈치를 천천히 들어 보며 발볼을 중심으로 발이 도는 것과 바깥 복사뼈 위치를 관찰하세요.",
    "steps": [
        ("1단계: 바닥에 평평하게 닿는 바닥선과 둥근 뒤꿈치를 긋습니다.", dp([_G13], GUIDE, 2) + dp([_out13[2], _out13[3]], GOOD, 4)),
        ("2단계: 아킬레스건에서 뒤꿈치로 내려오는 뒤 윤곽과, 발목 앞에서 발끝으로 내려가는 발등선을 긋습니다.", dp([_G13], GUIDE, 2) + dp([_out13[2], _out13[3]], INK, 3) + dp(_out13[:2], GOOD, 4)),
        ("3단계: 발목 아래 뒤쪽에 낮은 바깥 복사뼈를 놓습니다.", dp([_G13], GUIDE, 2) + dp(_out13[:4], INK, 3) + dp(_out13[4:], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 뒤꿈치를 들었는데 발가락까지 함께 들어 발이 통째로 기울어진 예",
                dp([_G13], GUIDE, 2) + dp([R1([F.rot(p, (150, 880), -18) for p in pl]) for pl in _F13.outline()], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "바깥쪽에서 본 오른발(발가락이 오른쪽)을 그으세요: 뒤 윤곽, 발등선, 평평한 바닥선, 둥근 뒤꿈치, 낮고 뒤에 있는 바깥 복사뼈. " + LINE_NOTE,
        "spec": spec(_out13, [_G13], tol=22.0, key_points=[_F13.ankle(), _F13.ball]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 뒤꿈치를 22° 들어 올린 같은 발을 그리세요: 발볼을 중심으로 돈 뒤 윤곽·발등선·바닥선·뒤꿈치·복사뼈, 바닥에 남은 발가락과 발볼의 꺾임선. " + LINE_NOTE,
        "spec": spec(_out13i, [R1([(40, 900), (1040, 900)])], tol=24.0),
    },
    "demo": ["뒤 윤곽", "발등선", "바닥선", "뒤꿈치", "바깥 복사뼈"],
}

# ============================================================================================= H04-14 신발과 발의 관계


def offset_out(pl, d, center):
    """Pushes each point away from a centre by d (a simple even margin around a closed foot outline)."""
    out = []
    for x, y in pl:
        vx, vy = x - center[0], y - center[1]
        L = math.hypot(vx, vy) or 1.0
        out.append((x + vx / L * d, y + vy / L * d))
    return R1(out)


_F14 = FootSide(170, 820, 700)
_foot14 = _F14.outline()
_c14 = (_F14.hx + 0.5 * 700, 820 - 0.12 * 700)
_upper14 = offset_out(list(reversed(_foot14[0])) + list(_foot14[1]), 22, _c14)
_toebox14 = curve([_F14._p(0.86, 0.11, False), (_F14.hx + 1.06 * 700, 820 - 0.07 * 700), (_F14.hx + 1.08 * 700, 820 - 0.02 * 700)], 4)
_sole14 = R1([(_F14.hx - 15, 820), (_F14.hx - 15, 860), (_F14.hx + 1.08 * 700, 860), (_F14.hx + 1.08 * 700, 820 - 0.02 * 700)])
_open14 = R1([_F14._p(0.14, 0.42), _F14._p(0.36, 0.44)])
_F14i = FootSide(200, 880, 640, raise_deg=24)
_foot14i = _F14i.outline()
_heelpt14i = _F14i._p(0.1, 0.0)
_stil14i = R1([_heelpt14i, (_heelpt14i[0] + 10, 880)])
_shoe14i = offset_out(_F14i.sole() + [_F14i._p(1.0, 0.06, False)], 10, (_F14i.ball[0], _F14i.ball[1] - 60))
_vamp14i = R1([_F14i._p(0.62, 0.17), _F14i._p(0.72, 0.18)])
LESSONS["H04-14"] = {
    "summary": "신발은 발 위에 두께를 입힌 껍데기입니다. 발을 먼저 그리고 그 둘레에 일정한 두께를 더하며, 앞코는 발가락보다 조금 길고 밑창은 두께가 있습니다. 굽이 높으면 발이 발볼을 중심으로 돌아 뒤꿈치가 올라가고, 신발이 그 형태를 따릅니다.",
    "skill": "발 구조 위에 신발의 두께·앞코·밑창·굽을 입히는 능력",
    "minutes": 25,
    "theory": (
        "### 발 먼저, 신발은 그 위에\n"
        "**발부터**: 신발만 그리면 발이 들어갈 자리가 없거나 발목이 어긋납니다. 발(H04-10, 13)을 연하게 그리고 그 위에 신발을 입힙니다.\n\n"
        "**일정한 두께**: 신발 윗면은 발등을 따라 **일정한 두께**로 떠 있습니다. 발목 입구는 복사뼈 아래에서 열립니다.\n\n"
        "**앞코와 밑창**\n"
        "- **앞코**: 발가락보다 1~2cm 길고, 발가락 덩어리를 감싸며 끝이 둥글게 들립니다.\n"
        "- **밑창**: 바닥에 두께가 있어 발이 땅에서 떠 있습니다. 운동화는 두껍고 구두는 얇습니다.\n\n"
        "**굽이 높으면**: 발은 **발볼을 중심으로 돌아** 뒤꿈치가 올라가고 발등이 가파르게 섭니다(H04-13). 발가락은 앞쪽에 눌려 바닥과 평평하게 남습니다. 굽은 뒤꿈치 바로 아래에서 바닥으로 내려갑니다.\n\n"
        "**주름**: 걸을 때 발볼에서 신발이 꺾이며 앞쪽에 가로 주름이 생깁니다."
    ),
    "why": "신발은 캐릭터 디자인에서 자주 나오지만 발과 따로 그리면 어색합니다. 발 위에 두께를 입히면 어떤 신발도 발에 맞게 그릴 수 있습니다.",
    "review": "운동화와 굽 있는 신발을 옆에서 촬영하고, 발이 신발 안에서 어디에 놓이는지 상상해 연하게 겹쳐 그려 보세요.",
    "steps": [
        ("1단계: 옆에서 본 발을 연하게 그립니다.", dp(_foot14, GOOD, 3)),
        ("2단계: 발등을 따라 일정한 두께로 신발 윗면을 두르고, 발가락보다 조금 긴 앞코를 붙입니다.", dp(_foot14, GUIDE, 2) + dp([_upper14, _toebox14], GOOD, 4)),
        ("3단계: 두께 있는 밑창과 복사뼈 아래의 발목 입구를 그어 신발을 완성합니다.", dp(_foot14, GUIDE, 2) + dp([_upper14, _toebox14], INK, 3) + dp([_sole14, _open14], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 신발을 발과 상관없는 납작한 배 모양으로 그려 발목 위치와 발등 높이가 맞지 않는 예",
                dp(_foot14, GUIDE, 2) + dp([curve([(150, 760), (400, 800), (700, 790), (960, 770), (980, 830), (150, 830), (150, 760)], 6)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 발 위에 운동화를 그으세요: 발등을 따라 일정한 두께로 띄운 윗면, 발가락보다 조금 긴 앞코, 두께 있는 밑창, 복사뼈 아래의 발목 입구. " + LINE_NOTE,
        "spec": spec([_upper14, _toebox14, _sole14, _open14], _foot14, tol=24.0, key_points=[_F14.ball]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 굽 높은 구두를 신은 발을 그리세요: 발볼을 중심으로 돌아 뒤꿈치가 올라간 발(뒤 윤곽, 발등선, 바닥선), 그 아래를 따르는 구두 바닥, 뒤꿈치 아래에서 바닥까지 내려가는 굽. " + LINE_NOTE,
        "spec": spec(_foot14i + [_shoe14i, _stil14i], [R1([(40, 880), (1040, 880)]), _vamp14i], tol=24.0),
    },
    "demo": ["신발 윗면", "앞코", "밑창", "발목 입구"],
}

# ============================================================================================= H04-15 손발 모작 종합
_V15 = View((300, 900), 260)
_hand15 = hand_lines(Hand(), _V15, arc=True)
_F15 = FootSide(560, 900, 450)
_foot15 = [_F15.heel(), _F15.top(), _F15.sole(), _F15.toes()]
LESSONS["H04-15"] = {
    "summary": "손과 발을 함께 모작하며 지금까지의 구조를 적용합니다. 사진이나 실물을 보고 바로 윤곽을 따라 그리지 말고, 손바닥 판·너클 호·손가락 마디, 뒤꿈치·쐐기·발가락 덩어리로 먼저 구조를 잡은 다음 형태를 다듬습니다.",
    "skill": "구조 잡기 → 형태 다듬기 순서로 손과 발을 모작하는 능력",
    "minutes": 45,
    "theory": (
        "### 모작은 구조부터\n"
        "**순서**\n"
        "1. **큰 덩어리**: 손은 손바닥 판과 너클 호, 발은 뒤꿈치·쐐기·발가락.\n"
        "2. **방향과 단축**: 판이 어느 쪽으로 기울었는지, 호가 얼마나 굽었는지(H04-08).\n"
        "3. **마디와 관절**: 손가락별·발가락별 관절 각도(H04-02, 09, 11).\n"
        "4. **살집과 윤곽**: 엄지두덩, 뒤꿈치 살집, 주름, 손톱.\n\n"
        "**모작 자료**: 자신의 손발 사진이 가장 좋습니다(각도를 마음대로, 저작권 걱정 없음). 다른 사진을 쓸 때는 출처와 이용 조건을 기록합니다.\n\n"
        "**같은 자료 여러 번**: 같은 사진을 2분, 10분, 30분으로 여러 번 그리면 구조 잡기가 빨라집니다.\n\n"
        "**비교 점검**: 완성 후 원본과 나란히 놓고 손바닥 대 손가락 비율, 너클 호의 굽기, 엄지 뿌리 위치, 복사뼈 높이를 비교합니다.\n\n"
        "**평가 안내**: 가이드 실습은 손과 발의 구조 잡기를 자동 평가합니다. 실물·사진 모작(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "손발은 그림 실력이 가장 잘 드러나는 부분입니다. 구조부터 잡는 습관이 들면 어떤 자세의 손발도 같은 방법으로 해결됩니다.",
    "review": "자신의 손과 발을 각각 세 가지 각도로 촬영해, 구조 잡기만 2분씩 해 보세요.",
    "steps": [
        ("1단계: 손은 손바닥 판과 너클 호, 발은 뒤꿈치와 쐐기부터 잡습니다.", dp(_hand15[:2] + _foot15[:2], GOOD, 4)),
        ("2단계: 손가락 마디와 엄지, 발바닥선을 더합니다.", dp(_hand15[:2] + _foot15[:2], INK, 3) + dp(_hand15[2:] + _foot15[2:3], GOOD, 4)),
        ("3단계: 발가락 경계를 나누고 구조를 점검한 뒤 형태를 다듬습니다.", dp(_hand15 + _foot15[:3], INK, 3) + dp(_foot15[3:], GOOD, 5) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 구조 없이 손가락과 발 윤곽부터 따라 그려 비율이 어긋난 예",
                dp([curve([(200, 900), (180, 600), (230, 380), (280, 600), (330, 360), (380, 600), (430, 900)], 6),
                    curve([(560, 900), (600, 760), (760, 820), (1010, 880), (1010, 900), (560, 900)], 6)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "한 장에 손과 발의 구조를 그으세요. 왼쪽 손(손바닥 쪽): 손바닥 판, 너클 호, 손가락 네 개, 엄지. 오른쪽 발(옆): 뒤꿈치, 발등선, 발바닥선, 발가락 경계. " + LINE_NOTE,
        "spec": spec(_hand15 + _foot15, [R1([(520, 900), (1040, 900)])], tol=22.0, key_points=[_V15.p((0, 0, 0)), _F15.ball]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자신의 손과 발 사진(또는 실물)을 보고 각각 한 장씩 모작하세요: 구조 잡기 → 방향과 단축 → 마디 → 살집과 윤곽 순서로. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "손바닥 판·너클 호, 발 뒤꿈치·쐐기·발가락 덩어리부터 잡았는가",
            "손바닥과 가운뎃손가락 길이 비율이 원본과 맞는가",
            "엄지 뿌리가 손목 가까이에서 시작하는가",
            "단축된 부분의 호가 원본처럼 굽고 겹침이 맞는가",
            "안쪽 복사뼈가 바깥보다 높게 그려졌는가",
            "자료의 출처와 이용 조건을 기록했는가(자기 사진이면 생략)",
        ]),
    },
    "demo": ["손바닥 판", "너클 호", "검지", "중지", "약지", "소지", "엄지", "뒤꿈치", "발등선", "발바닥선", "발가락 경계"],
}


# ---------------------------------------------------------------------------------------------- self-checks
for _f in ORDER:
    _l = LENGTHS[_f]
    assert _l[0] > _l[1] > _l[2], "finger segments shrink toward the tip"
assert abs(sum(LENGTHS["middle"]) - abs(KNUCKLES["middle"][1])) < 0.1, "the middle finger is about as long as the palm"
assert CMC[1] > KNUCKLES["index"][1] + 0.6, "the thumb's root sits near the wrist, far below the knuckles"
for _f in ("index", "little"):
    for _R, _ch in ((0.36, grip_chain(KNUCKLES[_f], LENGTHS[_f], 0.36)), (0.22, grip_chain(KNUCKLES[_f], LENGTHS[_f], 0.22))):
        for _q in _ch:
            assert abs(math.hypot(_q[1] - KNUCKLES[_f][1], _q[2] - _R) - _R) < 1e-6, "grip joints lie on the held cylinder"
assert abs(math.dist(_F13i._p(0.0, 0.0), _F13i.ball) - math.dist(_F13._p(0.0, 0.0), _F13.ball) * 700 / 780) < 1.0, "a raised heel keeps the foot's length"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        for _seg in _lesson[_kind]["spec"].get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
