"""Authored content for track H02 (인체 해부학).

Artistic anatomy is taught through self-made, simplified construction geometry, never traced from an
anatomical plate: bones are landmark lines and masses (skull circle and jaw, rib-cage egg, sternum and
costal arch, spine S-curve, pelvis bowl and tilt, clavicles, long-bone shafts, hand and foot bones by
proportion), and each muscle is a spindle drawn between its origin and its insertion. A spindle keeps
its volume: when the joint brings origin and insertion closer the belly gets shorter and thicker
(length * width^2 is constant), when they move apart it gets longer and thinner. Only those construction
lines are scored; drawings from life are self-checked (PRODUCT_SPEC §91: no automatic anatomy grading of
a figure drawing). This is a drawing aid in the tradition of artistic anatomy, not a medical reference.
Exercise space 1080x1080, diagram 800x640.
"""

import math

import authored_a02 as A2
import figure2d as F
from authored_h03 import R1, check_at, cross_at, dots, dp, rubric, smooth, spec
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG

LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(단원에서 정한 뼈 랜드마크와 근육의 기시·정지로 계산한 구성선 기준). 해부학적 묘사의 사실성은 자동 평가하지 않습니다."
rect = A2.rect


def lerp(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)


def circle(c, r, n=36):
    return F.ellipse(c, r, r, 0.0, n)


def oval(c, rx, ry, tilt=0.0, n=40):
    return F.ellipse(c, rx, ry, tilt, n)


def closed(pts, n=6):
    """A smooth closed outline through the given points."""
    return R1(smooth(list(pts) + [pts[0]], n))


def curve(pts, n=6):
    return R1(smooth(list(pts), n))


def mirror(pl, cx=540):
    return R1([(2 * cx - x, y) for x, y in pl])


def spindle(a, b, w, bias=0.5, side=0.0, n=14):
    """A muscle belly from origin a to insertion b: half-width w at `bias` along its length. side shifts the
    belly toward one side of the a-b line (+1 = left of a->b, -1 = right), as when a muscle lies in front
    of the bone; with |side| = 1 one edge runs straight along a-b, as when the belly lies on a bone.
    Returns a closed outline."""
    L = math.dist(a, b)
    ux, uy = (b[0] - a[0]) / L, (b[1] - a[1]) / L
    nx, ny = -uy, ux
    up, lo = [], []
    for i in range(n + 1):
        t = i / n
        # a smooth bulge that peaks at `bias` and goes to zero at both tendons
        s = math.sin(math.pi * (t ** (math.log(0.5) / math.log(bias))))
        c = (a[0] + ux * L * t + nx * side * w * s, a[1] + uy * L * t + ny * side * w * s)
        up.append((c[0] + nx * w * s, c[1] + ny * w * s))
        lo.append((c[0] - nx * w * s, c[1] - ny * w * s))
    return R1(up + lo[::-1][1:] + [up[0]])


def keep_volume(w, L0, L1):
    """Belly half-width after the muscle changes length from L0 to L1 with its volume kept (L * w^2 const)."""
    return w * math.sqrt(L0 / L1)


def rotate_all(polys, c, deg):
    return [R1([F.rot(p, c, deg) for p in pl]) for pl in polys]


LESSONS = {}

# ============================================================================================= H02-01 두개골과 목


class SkullSide:
    """Side skull facing +x, built on the cranium circle (centre c, radius R): the face hangs below the
    front half, the ear opening sits just behind the circle's vertical centre line, the mastoid just
    behind and below it, and the neck leans forward so the back of its base (C7) sits higher than the
    pit of the neck (sternal notch)."""

    def __init__(self, c, R):
        self.c, self.R = c, R

    def p(self, u, v):
        return (self.c[0] + u * self.R, self.c[1] + v * self.R)

    def cranium(self):
        return circle(self.c, self.R, 40)

    def face(self):
        return curve([self.p(0.93, 0.35), self.p(1.02, 0.42), self.p(0.95, 0.62), self.p(1.08, 0.98), self.p(0.95, 1.12),
                      self.p(0.96, 1.3), self.p(0.86, 1.48)])

    def jaw(self):
        return curve([self.p(0.02, 0.62), self.p(0.0, 0.95), self.p(0.08, 1.2), self.p(0.4, 1.38), self.p(0.86, 1.48)], 5)

    def ear(self):
        return self.p(0.0, 0.55)

    def mastoid(self):
        return self.p(-0.14, 0.78)

    def notch(self):
        return self.p(0.42, 2.3)

    def c7(self):
        return self.p(-0.55, 1.85)

    def scm(self):
        return R1([self.mastoid(), self.notch()])

    def neck_base(self):
        return R1([self.c7(), self.notch()])

    def neck(self):
        return [curve([self.p(-0.78, 0.62), self.p(-0.72, 1.3), self.c7()], 5), curve([self.p(0.6, 1.55), self.p(0.48, 1.95), self.notch()], 5)]


_S01 = SkullSide((470, 300), 175)
# I: front view — both mastoids behind the jaw, the two SCMs converge in a V on the pit of the neck
_c01i, _R01i = (540, 300), 165
_mast01i = [(540 - sg * 150, 470) for sg in (1, -1)]
_notch01i = (540, 760)
_scm01i = [R1([m, (540 + (m[0] - 540) * 0.12, 755)]) for m in _mast01i]
_clav01i = [curve([(540 + sg * 22, 765), (540 + sg * 120, 785), (540 + sg * 230, 760), (540 + sg * 300, 748)], 5) for sg in (-1, 1)]
_head01i = [circle(_c01i, _R01i, 40), curve([(540 - 150, 330), (540 - 140, 470), (540 - 90, 560), (540, 600), (540 + 90, 560), (540 + 140, 470), (540 + 150, 330)], 5)]
LESSONS["H02-01"] = {
    "summary": "머리는 두개골 둥근 덩어리에 얼굴과 턱이 붙은 형태이고, 목은 앞으로 기울어진 원통입니다. 귀 뒤 꼭지돌기에서 쇄골 사이 오목한 곳까지 비스듬히 내려오는 흉쇄유돌근이 목의 방향을 보여 주는 가장 중요한 선입니다.",
    "skill": "두개골 덩어리·턱선과 흉쇄유돌근으로 머리와 목의 연결을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 두개골과 목의 연결\n"
        "**두개골**: 둥근 **뇌두개(머리통)**와 그 앞 아래에 붙은 **얼굴뼈**로 나눕니다. 옆에서 보면 머리통은 원, 얼굴은 원의 앞쪽 아래에 매달립니다(H03 룸스 방식).\n\n"
        "**랜드마크**\n"
        "- **귓구멍**: 옆에서 본 원의 세로 중심선 바로 뒤. 턱뼈 가지(위로 올라가는 부분)가 그 앞에서 올라갑니다.\n"
        "- **턱각**: 턱이 꺾이는 모서리. 귀 아래, 원 아래쪽 근처.\n"
        "- **꼭지돌기(유양돌기)**: 귀 바로 뒤 아래의 뼈 돌기. 손가락으로 만져집니다.\n\n"
        "**목은 앞으로 기운 원통**: 목은 수직이 아닙니다. 뒤쪽 목뿌리(7번 목뼈, 고개 숙이면 튀어나오는 뼈)가 앞쪽 목뿌리(쇄골 사이 오목한 곳)보다 **높습니다**. 그래서 목 밑은 앞으로 비스듬히 내려갑니다.\n\n"
        "**흉쇄유돌근(SCM)**: 꼭지돌기에서 쇄골 안쪽과 흉골 위까지 비스듬히 내려오는 띠 근육입니다. 앞에서 보면 두 근육이 **V자**로 모여 목 아래 오목한 곳을 만듭니다. 고개를 돌리면 반대쪽 근육이 도드라집니다.\n\n"
        "**뒤쪽은 승모근**: 뒤통수 아래에서 어깨로 퍼지며 목 뒤의 경사를 만듭니다(H02-08)."
    ),
    "why": "목을 원통처럼 똑바로 세우면 머리가 몸에 꽂힌 것처럼 보입니다. 흉쇄유돌근 하나만 정확히 놓아도 고개 방향과 목의 기울기가 살아납니다.",
    "review": "거울 앞에서 고개를 좌우로 돌려 흉쇄유돌근이 어느 쪽에서 도드라지는지, 귀 뒤 꼭지돌기와 쇄골 사이 오목한 곳을 손으로 짚어 확인하세요.",
    "steps": [
        ("1단계: 옆에서 본 머리통 원을 그리고 얼굴과 턱선을 원의 앞 아래에 붙입니다.", dp([_S01.cranium(), _S01.face(), _S01.jaw()], GOOD, 4) + dots([_S01.ear()])),
        ("2단계: 목 뒤 목뿌리(7번 목뼈)를 앞 목뿌리(쇄골 사이)보다 높게 잡아 앞으로 기운 목을 세웁니다.",
         dp([_S01.cranium(), _S01.face(), _S01.jaw()], INK, 3) + dp(_S01.neck() + [_S01.neck_base()], GOOD, 4) + dots([_S01.c7(), _S01.notch()])),
        ("3단계: 귀 뒤 꼭지돌기에서 쇄골 사이 오목한 곳까지 흉쇄유돌근을 비스듬히 긋습니다.",
         dp([_S01.cranium(), _S01.face(), _S01.jaw()] + _S01.neck() + [_S01.neck_base()], INK, 3) + dp([_S01.scm()], GOOD, 6) + dots([_S01.mastoid(), _S01.notch()]) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 목을 수직 원통으로 세우고 목뿌리를 수평으로 그어 머리가 몸에 꽂힌 듯한 예",
                dp([_S01.cranium(), _S01.face(), _S01.jaw()], INK, 3) + dp([R1([_S01.p(-0.5, 1.3), _S01.p(-0.5, 2.3)]), R1([_S01.p(0.4, 1.4), _S01.p(0.4, 2.3)]), R1([_S01.p(-0.5, 2.3), _S01.p(0.4, 2.3)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆모습 머리와 목의 구조선을 그으세요: 머리통 원, 귀 아래 턱각을 지나 턱끝까지 턱선, 7번 목뼈에서 쇄골 사이로 앞으로 기운 목뿌리선, 꼭지돌기에서 쇄골 사이까지 흉쇄유돌근. " + LINE_NOTE,
        "spec": spec([_S01.cranium(), _S01.jaw(), _S01.neck_base(), _S01.scm()], [_S01.face()] + _S01.neck(), tol=22.0,
                     key_points=[_S01.ear(), _S01.mastoid(), _S01.c7(), _S01.notch()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 정면 머리(회색) 아래에 목 구조를 그리세요: 양쪽 꼭지돌기(턱 뒤 귀 아래)에서 목 아래 오목한 곳으로 V자로 모이는 흉쇄유돌근 두 개와, 오목한 곳에서 어깨로 뻗는 쇄골 두 개. " + LINE_NOTE,
        "spec": spec(_scm01i + _clav01i, _head01i, tol=24.0),
    },
    "demo": ["머리통", "턱선", "목뿌리선", "흉쇄유돌근"],
}

# ============================================================================================= H02-02 흉곽


def egg(c, rx, ry, taper=0.18, tilt=0.0, n=48):
    """The rib cage as an egg: narrower at the top (taper) and widest low, optionally tilted."""
    pts = []
    for i in range(n + 1):
        t = 2 * math.pi * i / n
        s = math.sin(t)
        pts.append((c[0] + rx * math.cos(t) * (1 + taper * s), c[1] + ry * s))
    return R1([F.rot(p, c, tilt) for p in pts])


_c02, _rx02, _ry02 = (540, 560), 220, 290
_egg02 = egg(_c02, _rx02, _ry02)
_notch02 = (540, _c02[1] - _ry02 + 15)
_xiph02 = (540, _c02[1] + 40)
_sternum02 = R1([_notch02, _xiph02])
_arch02 = curve([(540 - 140, _c02[1] + 240), (540 - 85, _c02[1] + 125), _xiph02, (540 + 85, _c02[1] + 125), (540 + 140, _c02[1] + 240)], 5)
_clav02 = [curve([(540 + sg * 20, _notch02[1] + 5), (540 + sg * 120, _notch02[1] + 25), (540 + sg * 230, _notch02[1] - 5), (540 + sg * 300, _notch02[1] - 15)], 5) for sg in (-1, 1)]
# I: side view facing +x — the egg tilts back (top toward -x), the sternum lies on its front surface and slopes
# forward-down, the costal margin runs from the sternum's lower end down and back along the bottom of the egg
_c02i, _T02i = (540, 560), -14


def egg_pt(c, rx, ry, taper, tilt, t, k=1.0):
    s = math.sin(t)
    return F.rot((c[0] + k * rx * math.cos(t) * (1 + taper * s), c[1] + k * ry * s), c, tilt)


_egg02i = egg(_c02i, 170, 285, taper=0.12, tilt=_T02i)
_ster02i = R1([egg_pt(_c02i, 170, 285, 0.12, _T02i, t) for t in (-1.05, -0.75, -0.45, -0.15, 0.12)])
_marg02i = curve([egg_pt(_c02i, 170, 285, 0.12, _T02i, t, 0.96) for t in (0.12, 0.6, 1.1, 1.6, 2.0)], 5)
_spine02i = curve([egg_pt(_c02i, 170, 285, 0.12, _T02i, t, 1.08) for t in (3.9, 3.6, 3.14, 2.7, 2.4)], 5)
LESSONS["H02-02"] = {
    "summary": "흉곽은 위가 좁고 아래가 넓은 달걀 모양의 단단한 덩어리입니다. 정면에서는 가운데 흉골과 그 아래에서 거꾸로 된 V자로 벌어지는 늑골궁(갈비뼈 아래 테두리)이 몸통의 방향을 알려 줍니다.",
    "skill": "달걀형 흉곽에 흉골·늑골궁·쇄골 랜드마크를 배치하는 능력",
    "minutes": 25,
    "theory": (
        "### 흉곽 = 달걀\n"
        "**형태**: 위가 좁고 아래가 넓은 **달걀**입니다. 어깨가 넓어 보이는 것은 흉곽이 아니라 쇄골·견갑골·근육 때문입니다. 위쪽 흉곽은 생각보다 좁습니다.\n\n"
        "**흉골**: 가운데 세로 뼈. 위 끝은 **쇄골 사이 오목한 곳**, 아래 끝(명치, 검상돌기)은 흉곽 높이의 약 절반보다 조금 아래.\n\n"
        "**늑골궁(갈비뼈 아래 테두리)**: 명치에서 양쪽 아래로 벌어지는 **거꾸로 된 V자(아치)**. 마른 사람이나 숨을 들이쉴 때 잘 보이고, 몸통이 비틀리면 이 아치가 돌아갑니다.\n\n"
        "**쇄골**: 흉골 위 끝에서 어깨 끝까지 거의 수평으로 뻗은 가벼운 S자 뼈. 바깥쪽이 조금 올라갑니다.\n\n"
        "**옆에서 보면**: 달걀이 **뒤로 기울어** 있습니다. 흉골은 앞 아래로 비스듬하고, 늑골궁은 뒤에서 앞으로 올라옵니다. 등 쪽은 척추가 둥글게 감쌉니다(H02-03).\n\n"
        "**단단한 상자**: 흉곽은 휘지 않는 덩어리입니다. 몸통이 굽거나 비틀리는 것은 흉곽과 골반 사이(허리)에서 일어납니다."
    ),
    "why": "흉곽의 크기와 기울기를 잡아야 가슴, 어깨, 팔이 제자리에 붙습니다. 늑골궁은 몸통 방향을 읽는 가장 좋은 단서입니다.",
    "review": "숨을 크게 들이쉬고 거울을 보며 명치와 늑골궁의 V자를 찾아 손가락으로 따라가 보세요.",
    "steps": [
        ("1단계: 위가 좁고 아래가 넓은 달걀로 흉곽을 그립니다.", dp([_egg02], GOOD, 4)),
        ("2단계: 쇄골 사이 오목한 곳에서 명치까지 흉골을, 명치에서 양쪽 아래로 늑골궁 아치를 긋습니다.", dp([_egg02], INK, 3) + dp([_sternum02, _arch02], GOOD, 4) + dots([_notch02, _xiph02])),
        ("3단계: 흉골 위 끝에서 어깨로 쇄골 두 개를 뻗습니다. 바깥쪽이 조금 올라갑니다.", dp([_egg02, _sternum02, _arch02], INK, 3) + dp(_clav02, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 흉곽을 어깨너비의 역삼각형 상자로 그리고 늑골궁 없이 아래를 평평하게 끝낸 예",
                dp([R1([(240, 290), (840, 290), (650, 850), (430, 850), (240, 290)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 흉곽을 그으세요: 위가 좁고 아래가 넓은 달걀, 쇄골 사이에서 명치까지 흉골, 명치에서 양쪽 아래로 벌어지는 늑골궁 아치, 양쪽 쇄골. " + LINE_NOTE,
        "spec": spec([_egg02, _sternum02, _arch02] + _clav02, [], tol=22.0, key_points=[_notch02, _xiph02]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽을 보는 옆모습 흉곽을 그리세요: 뒤로 약 14° 기운 달걀, 달걀 앞면을 따라 앞 아래로 비스듬한 흉골, 흉골 아래 끝에서 달걀 아래쪽을 따라 뒤로 돌아가는 늑골 테두리. 회색 선은 등의 척추입니다. " + LINE_NOTE,
        "spec": spec([_egg02i, _ster02i, _marg02i], [_spine02i], tol=24.0),
    },
    "demo": ["흉곽 달걀", "흉골", "늑골궁", "왼쪽 쇄골", "오른쪽 쇄골"],
}

# ============================================================================================= H02-03 골반과 척추
# side view facing +x: cervical and lumbar curves bow forward, thoracic and sacral curves bow back
_spine03 = curve([(520, 120), (548, 220), (522, 300), (470, 450), (492, 600), (548, 690), (528, 765)], 6)
_sacrum03 = curve([(528, 765), (500, 830), (468, 880)], 4)
_psis03, _asis03, _pubis03 = (490, 755), (665, 780), (645, 900)
_tilt03 = R1([_psis03, _asis03])
_front03 = R1([_asis03, _pubis03])
_pel03 = closed([(470, 700), (560, 680), (690, 740), (665, 780), (660, 860), (645, 900), (560, 900), (480, 860)], 5)
_rib03 = egg((600, 450), 140, 230, taper=0.12, tilt=-14)
_skull03 = circle((560, 40), 80)
# I: front view of the pelvis bowl
_c03i = 540
_crest03i = [curve([(_c03i + sg * 40, 520), (_c03i + sg * 150, 470), (_c03i + sg * 250, 510), (_c03i + sg * 260, 600), (_c03i + sg * 200, 650)], 6) for sg in (-1, 1)]
_asis03i = [(_c03i + sg * 200, 650) for sg in (-1, 1)]
_pubis03i = (540, 820)
_inner03i = [R1([a, (_c03i + (a[0] - _c03i) * 0.2, 815)]) for a in _asis03i]
_sockets03i = [circle((_c03i + sg * 175, 735), 45) for sg in (-1, 1)]
_lumbar03i = R1([(540, 200), (540, 520)])
LESSONS["H02-03"] = {
    "summary": "척추는 옆에서 보면 목과 허리는 앞으로, 등과 엉치는 뒤로 휜 S자입니다. 골반은 그 아래에 앞으로 조금 기울어진 그릇으로, 뒤쪽 위앞엉덩뼈가시(PSIS)보다 앞쪽 위앞엉덩뼈가시(ASIS)가 조금 낮습니다.",
    "skill": "척추의 네 굴곡과 골반의 기울기를 옆·앞에서 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 척추의 S자와 골반 그릇\n"
        "**척추의 네 굴곡**(옆에서, 오른쪽을 볼 때)\n"
        "- **목(경추)**: 앞으로 볼록.\n"
        "- **등(흉추)**: 뒤로 볼록. 흉곽이 여기에 붙습니다.\n"
        "- **허리(요추)**: 다시 앞으로 볼록. 흉곽과 골반 사이에서 몸이 굽고 비틀리는 곳.\n"
        "- **엉치뼈(천골)**: 뒤로 기울며 꼬리뼈로 끝납니다.\n\n"
        "S자는 충격을 흡수하는 용수철입니다. 등 뒤 윤곽선을 그릴 때 이 굴곡을 따라갑니다.\n\n"
        "**골반 = 앞으로 기운 그릇**: 위에서 보면 그릇이고, 옆에서 보면 **앞으로 조금 기울어** 있습니다.\n"
        "- **ASIS(위앞엉덩뼈가시)**: 골반 앞 양쪽의 뼈 돌기. 마른 사람은 엉덩이 앞쪽에 튀어나와 보입니다.\n"
        "- **PSIS(위뒤엉덩뼈가시)**: 등 아래 두 보조개 위치. ASIS보다 조금 높습니다.\n"
        "- 서 있을 때 **ASIS와 치골은 거의 같은 수직선**에 놓입니다.\n\n"
        "**정면 골반**: 엉덩뼈 능선(골반 위 테두리)이 양쪽으로 날개처럼 퍼지고, ASIS에서 안쪽 아래 치골로 모입니다. 고관절 소켓은 ASIS 아래 안쪽에 있습니다."
    ),
    "why": "척추의 굴곡과 골반의 기울기가 서 있는 자세, 엉덩이 모양, 허리 곡선을 결정합니다. 이것이 틀리면 근육을 아무리 그려도 자세가 어색합니다.",
    "review": "옆으로 서서 사진을 찍고 목·등·허리의 굴곡과 ASIS 위치(바지 허리선 앞 양쪽 뼈)를 찾아 표시해 보세요.",
    "steps": [
        ("1단계: 목과 허리는 앞으로, 등은 뒤로 휜 척추 S자를 긋습니다.", dp([_skull03, _rib03], GUIDE, 2) + dp([_spine03], GOOD, 5)),
        ("2단계: 엉치뼈를 뒤 아래로 기울여 꼬리뼈까지 잇고, 그 둘레에 골반 덩어리를 놓습니다.", dp([_skull03, _rib03, _spine03], INK, 3) + dp([_sacrum03, _pel03], GOOD, 4)),
        ("3단계: PSIS에서 조금 낮은 ASIS로 골반 기울기선을, ASIS에서 치골로 수직선을 긋습니다.",
         dp([_skull03, _rib03, _spine03, _sacrum03, _pel03], INK, 3) + dp([_tilt03, _front03], GOOD, 5) + dots([_psis03, _asis03, _pubis03]) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 척추를 일직선으로 세우고 골반을 수평 상자로 그려 허리 곡선이 사라진 예",
                dp([_skull03, _rib03], GUIDE, 2) + dp([R1([(520, 120), (520, 880)]), rect(450, 720, 680, 900)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆모습 척추와 골반을 그으세요: 목·허리가 앞으로, 등이 뒤로 휜 척추 S자, 뒤 아래로 기운 엉치뼈, PSIS에서 조금 낮은 ASIS로 골반 기울기선, ASIS에서 치골로 수직선. " + LINE_NOTE,
        "spec": spec([_spine03, _sacrum03, _tilt03, _front03], [_skull03, _rib03, _pel03], tol=22.0, key_points=[_psis03, _asis03, _pubis03]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 정면 골반을 그리세요: 양쪽으로 날개처럼 퍼지는 엉덩뼈 능선(ASIS에서 끝남), ASIS에서 치골로 모이는 선 두 개, 고관절 소켓 원 두 개. 회색 선은 허리 척추입니다. " + LINE_NOTE,
        "spec": spec(_crest03i + _inner03i + _sockets03i, [_lumbar03i], tol=24.0),
    },
    "demo": ["척추 S자와 엉치뼈", "골반 기울기선과 ASIS–치골선"],
}

# ============================================================================================= H02-04 어깨 관절


def unit(a, b):
    L = math.dist(a, b)
    return ((b[0] - a[0]) / L, (b[1] - a[1]) / L), L


def deltoid(clav_pt, acromion, head, elbow, out):
    """The deltoid from its origin (outer third of the clavicle and the acromion) to its insertion on the
    humerus a little below the middle (0.45 of the way to the elbow), bulging outward over the humeral head.
    out = +1 when the outside of the arm is to the right of the head->elbow direction... given as a sign."""
    (ux, uy), L = unit(head, elbow)
    nx, ny = -uy * out, ux * out
    ins = (head[0] + ux * 0.45 * L, head[1] + uy * 0.45 * L)
    bulge = (head[0] + nx * 62 + ux * 0.12 * L, head[1] + ny * 62 + uy * 0.12 * L)
    low_out = (head[0] + nx * 40 + ux * 0.32 * L, head[1] + ny * 40 + uy * 0.32 * L)
    inner = (head[0] - nx * 38 + ux * 0.22 * L, head[1] - ny * 38 + uy * 0.22 * L)
    top = (acromion[0] + nx * 12, acromion[1] + ny * 12 - 10)
    return closed([clav_pt, top, bulge, low_out, ins, inner], 5)


def girdle(notch, acromion, sg):
    """Clavicle from the sternal notch to the acromion: a gentle S, the outer end slightly higher."""
    m1 = lerp(notch, acromion, 0.35)
    m2 = lerp(notch, acromion, 0.75)
    return curve([notch, (m1[0], m1[1] + 14), (m2[0], m2[1] - 6), acromion], 5)


_notch04 = (540, 330)
_acr04 = [(540 + sg * 235, 305) for sg in (-1, 1)]
_head04 = [(540 + sg * 245, 350) for sg in (-1, 1)]
_elbow04 = [(540 + sg * 285, 720) for sg in (-1, 1)]
_clav04 = [girdle((540 + sg * 18, 338), a, sg) for sg, a in zip((-1, 1), _acr04)]
_hum04 = [R1([h, e]) for h, e in zip(_head04, _elbow04)]
_clavpt04 = [lerp(_notch04, a, 0.68) for a in _acr04]
_delt04 = [deltoid(cp, a, h, e, -sg) for sg, cp, a, h, e in zip((-1, 1), _clavpt04, _acr04, _head04, _elbow04)]
_egg04 = egg((540, 540), 190, 250)
# I: the subject's left arm (viewer's right) raised to 125 degrees: past ~90 degrees the clavicle swings up too
_acr04i = (540 + 225, 250)
_head04i = (540 + 240, 285)
_elbow04i = F.add(_head04i, 125, 330)
_clav04i = girdle((558, 338), _acr04i, 1)
_hum04i = R1([_head04i, _elbow04i])
_delt04i = deltoid(lerp(_notch04, _acr04i, 0.68), _acr04i, _head04i, _elbow04i, -1)
LESSONS["H02-04"] = {
    "summary": "어깨는 쇄골·견갑골·상완골이 만나는 곳이고, 삼각근이 그 위를 덮어 둥근 어깨를 만듭니다. 삼각근은 쇄골 바깥쪽과 견봉에서 시작해 상완골 중간쯤에 붙습니다. 팔을 높이 들면 쇄골도 함께 올라갑니다.",
    "skill": "쇄골·견봉·상완골과 삼각근의 기시·정지로 어깨를 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 어깨 = 견갑대 + 상완골 + 삼각근\n"
        "**견갑대**: 쇄골(앞)과 견갑골(뒤)이 고리처럼 흉곽 위에 얹혀 있습니다. 흉곽과 뼈로 이어진 곳은 **쇄골 안쪽 끝(흉골)** 한 곳뿐이라 어깨는 아주 자유롭게 움직입니다.\n\n"
        "**견봉**: 쇄골 바깥 끝과 만나는 견갑골의 지붕. 어깨 가장 위의 단단한 점입니다. 상완골 머리는 그 바로 아래 바깥에 있습니다.\n\n"
        "**삼각근**: 이름처럼 거꾸로 된 삼각형(방패) 모양.\n"
        "- **기시**: 쇄골 바깥 1/3 + 견봉 + 견갑골 가시(뒤).\n"
        "- **정지**: 상완골 바깥쪽, **팔 길이의 절반보다 조금 위**(삼각근 조면).\n"
        "- 상완골 머리를 덮으며 바깥으로 둥글게 부풀어 어깨의 너비를 만듭니다. 아래 끝은 팔 근육 사이로 **쐐기처럼** 파고듭니다.\n\n"
        "**팔을 들면**: 약 90°까지는 상완골이 혼자 돌고, 그 이상은 **견갑골이 돌고 쇄골이 함께 올라갑니다**. 그래서 팔을 머리 위로 든 쪽은 어깨선이 올라가고 목이 짧아 보입니다. 삼각근은 짧아지며 뭉칩니다."
    ),
    "why": "어깨를 공처럼 몸통에 붙이면 팔을 들었을 때 어색해집니다. 쇄골과 삼각근의 연결을 알면 어떤 팔 동작에서도 어깨가 자연스럽게 이어집니다.",
    "review": "한 팔을 천천히 머리 위로 들며 반대 손으로 쇄골 바깥 끝을 짚어, 몇 도쯤부터 쇄골이 따라 올라가는지 느껴 보세요.",
    "steps": [
        ("1단계: 쇄골 사이 오목한 곳에서 양쪽 견봉까지 쇄골을 긋습니다. 바깥 끝이 조금 높습니다.", dp([_egg04], GUIDE, 2) + dp(_clav04, GOOD, 4) + dots(_acr04)),
        ("2단계: 견봉 바로 아래 바깥의 상완골 머리에서 팔꿈치까지 상완골 축을 내립니다.", dp([_egg04], GUIDE, 2) + dp(_clav04, INK, 3) + dp(_hum04, GOOD, 4)),
        ("3단계: 쇄골 바깥 1/3과 견봉에서 상완골 중간보다 조금 위까지 삼각근 방패를 씌웁니다.",
         dp([_egg04], GUIDE, 2) + dp(_clav04 + _hum04, INK, 3) + dp(_delt04, GOOD, 4) + dots(_clavpt04) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 어깨를 몸통 옆에 붙인 공으로 그려 쇄골과 이어지지 않고 팔이 공에 꽂힌 예",
                dp([_egg04], GUIDE, 2) + dp([circle((540 + sg * 260, 380), 70) for sg in (-1, 1)] + [R1([(540 + sg * 260, 450), (540 + sg * 270, 720)]) for sg in (-1, 1)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 어깨를 그으세요(회색 흉곽 참고): 쇄골 사이에서 견봉까지 쇄골 두 개, 상완골 축 두 개, 쇄골 바깥 1/3·견봉에서 상완골 중간보다 조금 위까지 덮는 삼각근 두 개. " + LINE_NOTE,
        "spec": spec(_clav04 + _hum04 + _delt04, [_egg04], tol=24.0, key_points=[_notch04] + _acr04),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 화면 오른쪽 팔을 125° 들어 올린 어깨를 그리세요: 따라 올라간 쇄골, 위로 뻗은 상완골 축, 짧아진 삼각근. 회색은 흉곽과 반대쪽 쇄골입니다. " + LINE_NOTE,
        "spec": spec([_clav04i, _hum04i, _delt04i], [_egg04, _clav04[0]], tol=26.0),
    },
    "demo": ["왼쪽 쇄골", "오른쪽 쇄골", "왼쪽 상완골", "오른쪽 상완골", "왼쪽 삼각근", "오른쪽 삼각근"],
}

# ============================================================================================= H02-05 상완의 근육
# side view of the right arm hanging, facing +x (front = +x)
_sh05, _el05, _wr05 = (480, 110), (520, 630), (570, 1000)
_hum05 = R1([_sh05, _el05])
_fore05 = R1([_el05, _wr05])
_bic05 = spindle((492, 200), (536, 680), 34, 0.6, side=-1)
_tri05 = spindle((474, 210), (506, 640), 38, 0.4, side=1)
_brach05 = spindle((505, 430), (538, 690), 16, 0.6, side=-1)
_delt05 = closed([(445, 80), (520, 70), (560, 150), (530, 280), (505, 360), (462, 270), (440, 160)], 5)
# I: the same arm raised forward by 70 degrees about the shoulder (everything turns with the bone)
_I05 = rotate_all([_hum05, R1([_el05, lerp(_el05, _wr05, 0.4)]), _bic05, _tri05, _brach05, _delt05], _sh05, -70)
_I05 = [R1([(x - 150, y + 300) for x, y in pl]) for pl in _I05]
LESSONS["H02-05"] = {
    "summary": "상완(위팔)은 앞의 이두근, 그 아래 깊은 곳의 상완근, 뒤의 삼두근으로 덮여 있습니다. 이두근은 어깨 앞에서 시작해 팔꿈치 바로 아래 요골에 붙어 앞쪽이 둥글고, 삼두근은 뒤쪽 위가 두툼하며 팔꿈치 끝(주두)으로 모입니다.",
    "skill": "상완골 축에 이두근·상완근·삼두근을 기시·정지에 맞게 배치하는 능력",
    "minutes": 25,
    "theory": (
        "### 위팔의 앞과 뒤\n"
        "**상완골**: 어깨에서 팔꿈치까지 한 개의 뼈. 근육은 이 축의 앞뒤에 붙습니다.\n\n"
        "**이두근(앞)**\n"
        "- **기시**: 어깨 앞(견갑골의 오훼돌기와 관절 위).\n"
        "- **정지**: 팔꿈치를 **지나** 요골 위쪽(팔꿈치 바로 아래).\n"
        "- 배가 **아래쪽**에 있어 팔꿈치 위가 볼록합니다. 팔꿈치를 굽히고 손바닥을 위로 돌릴 때 일합니다.\n\n"
        "**상완근(앞 깊은 곳)**: 이두근 아래에서 상완골 아래 절반에 붙어 척골로 갑니다. 옆에서 보면 이두근 아래 뒤쪽으로 조금 보여 팔의 두께를 만듭니다.\n\n"
        "**삼두근(뒤)**\n"
        "- **기시**: 견갑골과 상완골 뒤.\n"
        "- **정지**: 팔꿈치 끝(척골의 주두).\n"
        "- 배가 **위쪽**에 있어 뒤쪽 위가 두툼하고, 아래는 납작한 힘줄 판으로 주두에 모입니다. 팔을 펼 때 일합니다.\n\n"
        "**앞뒤 엇갈림**: 앞은 아래가, 뒤는 위가 두꺼워 옆모습 윤곽이 **엇갈린 곡선**이 됩니다. 이 엇갈림이 팔을 살아 있게 보이게 합니다.\n\n"
        "**팔을 들어도 관계는 같다**: 팔 전체가 어깨를 중심으로 돌 뿐, 근육의 기시와 정지는 뼈에 붙어 함께 돕니다."
    ),
    "why": "위팔은 원통이 아니라 앞뒤 근육이 엇갈린 형태입니다. 이것을 알면 팔 윤곽선이 단조롭지 않고 힘이 느껴집니다.",
    "review": "팔을 내린 채 옆에서 사진을 찍어 앞 윤곽의 가장 볼록한 곳(아래)과 뒤 윤곽의 가장 볼록한 곳(위)이 엇갈리는지 확인하세요.",
    "steps": [
        ("1단계: 어깨에서 팔꿈치까지 상완골 축, 팔꿈치에서 손목까지 아래팔 축을 긋습니다.", dp([_delt05], GUIDE, 2) + dp([_hum05, _fore05], GOOD, 4) + dots([_sh05, _el05])),
        ("2단계: 앞에 이두근 — 어깨 앞에서 팔꿈치 바로 아래까지, 배는 아래쪽에 둡니다. 그 아래 뒤로 상완근이 조금 보입니다.",
         dp([_delt05], GUIDE, 2) + dp([_hum05, _fore05], INK, 3) + dp([_bic05, _brach05], GOOD, 4)),
        ("3단계: 뒤에 삼두근 — 배는 위쪽에 두껍게, 아래는 팔꿈치 끝으로 모읍니다.",
         dp([_delt05], GUIDE, 2) + dp([_hum05, _fore05, _bic05, _brach05], INK, 3) + dp([_tri05], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 위팔을 앞뒤가 똑같이 볼록한 소시지로 그려 근육의 엇갈림이 없는 예",
                dp([_delt05], GUIDE, 2) + dp([spindle((505, 250), (515, 610), 95, 0.5)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "옆모습 위팔을 그으세요(회색 삼각근 참고): 상완골 축, 앞쪽 이두근(배가 아래쪽, 팔꿈치 바로 아래까지), 이두근 뒤 아래의 상완근, 뒤쪽 삼두근(배가 위쪽, 팔꿈치 끝으로). " + LINE_NOTE,
        "spec": spec([_hum05, _bic05, _brach05, _tri05], [_delt05, _fore05], tol=22.0, key_points=[_sh05, _el05]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 팔을 앞으로 70° 든 모습으로 상완골 축, 이두근, 상완근, 삼두근을 그리세요. 근육은 뼈와 함께 돌고, 앞뒤 엇갈림은 그대로입니다(회색은 삼각근과 아래팔). " + LINE_NOTE,
        "spec": spec([_I05[0], _I05[2], _I05[4], _I05[3]], [_I05[5], _I05[1]], tol=24.0),
    },
    "demo": ["상완골", "이두근", "상완근", "삼두근"],
}

# ============================================================================================= H02-06 전완의 근육
# front view of the subject's right forearm, palm forward (supinated): the thumb side (radius) is on the viewer's left
_med06, _lat06 = (620, 230), (455, 225)          # medial epicondyle (inner, viewer's right) and lateral (outer)
_rad06 = R1([(480, 260), (440, 820)])            # radius: from the outer elbow to the thumb side of the wrist
_uln06 = R1([(590, 255), (600, 830)])            # ulna: from the inner elbow to the little-finger side
_flex06 = closed([_med06, (655, 330), (640, 520), (590, 700), (560, 800), (520, 760), (545, 520), (575, 320)], 5)
_brad06 = closed([(430, 40), (470, 120), (480, 300), (455, 520), (440, 760), (420, 810), (400, 560), (395, 320), (405, 150)], 5)
_hum06 = R1([(540, 0), (540, 220)])
_wrist06 = R1([(425, 850), (620, 860)])
# I: pronated (palm back) — the ulna stays put; the radius swings across in front of it (an X), carrying the
# thumb side of the wrist inward, and the brachioradialis follows the radius in a spiral
_rad06i = curve([(480, 260), (530, 520), (635, 815)], 4)
_uln06i = R1([(590, 255), (600, 830)])
_brad06i = curve([(430, 40), (465, 200), (505, 420), (580, 640), (655, 790)], 5)
LESSONS["H02-06"] = {
    "summary": "아래팔에는 요골과 척골 두 뼈가 있습니다. 손바닥을 뒤집으면 요골이 척골 위로 X자로 넘어갑니다. 근육은 안쪽 팔꿈치에서 시작하는 굴근 덩어리와 바깥쪽 팔꿈치 위에서 시작하는 완요골근·신근 덩어리로 크게 나뉩니다.",
    "skill": "요골·척골과 굴근·완요골근 덩어리로 아래팔의 회전을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 두 뼈와 두 덩어리\n"
        "**요골과 척골**\n"
        "- **척골**: 새끼손가락 쪽. 팔꿈치에서 단단히 경첩처럼 물려 있어 거의 돌지 않습니다. 팔꿈치 끝(주두)이 척골입니다.\n"
        "- **요골**: 엄지 쪽. 손목을 넓게 받치고, 손바닥을 뒤집을 때 **척골 둘레를 돌아 X자로 넘어갑니다**(회내).\n"
        "- 손바닥이 앞을 볼 때(회외) 두 뼈는 나란합니다.\n\n"
        "**두 근육 덩어리**\n"
        "- **굴근 덩어리**: 안쪽 팔꿈치(내측 상과)에서 시작해 손바닥 쪽으로. 손목과 손가락을 굽힙니다. 아래팔 안쪽의 볼록함.\n"
        "- **완요골근과 신근 덩어리**: 바깥쪽 팔꿈치 **위**(상완골 아래 바깥)에서 시작해 요골을 따라 손목 엄지 쪽으로. 팔꿈치 바깥의 높은 볼록함을 만듭니다.\n\n"
        "**위는 두껍고 아래는 힘줄**: 근육 배는 팔꿈치 가까이 위쪽 절반에 있고, 손목 쪽은 가는 힘줄이라 아래팔은 **위가 넓고 손목이 납작한** 형태입니다.\n\n"
        "**회전을 따라 비틀린다**: 손을 뒤집으면 완요골근이 요골을 따라 **나선형**으로 감깁니다. 아래팔 윤곽이 비틀려 보이는 이유입니다."
    ),
    "why": "아래팔의 비틀림을 모르면 손을 돌린 팔이 막대처럼 보입니다. 두 뼈와 두 덩어리만 알아도 손 방향이 자연스럽게 이어집니다.",
    "review": "손바닥을 앞으로 했다가 뒤로 뒤집으며 손목 엄지 쪽 뼈(요골 끝)가 어떻게 움직이는지 반대 손으로 짚어 보세요.",
    "steps": [
        ("1단계: 손바닥이 앞을 볼 때 엄지 쪽 요골과 새끼손가락 쪽 척골을 나란히 긋습니다.", dp([_hum06, _wrist06], GUIDE, 2) + dp([_rad06, _uln06], GOOD, 4) + dots([_med06, _lat06])),
        ("2단계: 안쪽 팔꿈치에서 굴근 덩어리를 손바닥 쪽으로 내립니다. 배는 위쪽에 있습니다.", dp([_hum06, _wrist06], GUIDE, 2) + dp([_rad06, _uln06], INK, 3) + dp([_flex06], GOOD, 4)),
        ("3단계: 바깥 팔꿈치 위에서 요골을 따라 손목 엄지 쪽까지 완요골근·신근 덩어리를 붙입니다.",
         dp([_hum06, _wrist06], GUIDE, 2) + dp([_rad06, _uln06, _flex06], INK, 3) + dp([_brad06], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 손바닥을 뒤집었는데 두 뼈를 그대로 나란히 두고 아래팔을 곧은 원통으로 그린 예",
                dp([_hum06], GUIDE, 2) + dp([R1([(450, 250), (450, 830)]), R1([(610, 250), (610, 830)]), R1([(410, 240), (410, 840)]), R1([(650, 240), (650, 840)])], WRONG, 3) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "손바닥이 앞을 보는 아래팔을 그으세요: 엄지 쪽 요골과 새끼손가락 쪽 척골(나란히), 안쪽 팔꿈치에서 내려오는 굴근 덩어리, 바깥 팔꿈치 위에서 요골을 따라 내려오는 완요골근 덩어리. " + LINE_NOTE,
        "spec": spec([_rad06, _uln06, _flex06, _brad06], [_hum06, _wrist06], tol=24.0, key_points=[_med06, _lat06]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손바닥을 뒤로 뒤집은(회내) 같은 아래팔을 그리세요: 척골은 그대로, 요골은 척골 위로 X자로 넘어가 손목 반대편에 닿고, 완요골근은 요골을 따라 나선으로 감깁니다. " + LINE_NOTE,
        "spec": spec([_rad06i, _uln06i, _brad06i], [_hum06, _wrist06], tol=26.0),
    },
    "demo": ["요골", "척골", "굴근 덩어리", "완요골근 덩어리"],
}

# ============================================================================================= H02-07 손의 뼈와 힘줄


def hand_bones(wrist, spread=1.0, scale=1.0):
    """Back of a right hand, thumb on the viewer's left. The carpal block sits on the wrist; metacarpals fan
    from it to the knuckles, which lie on an arc (the middle knuckle highest); each finger's phalanges
    shrink toward the tip (about 1 : 0.65 : 0.5). Returns (carpal, metacarpals, knuckle arc, fingers)."""
    wx, wy = wrist

    def P(x, y):
        return (wx + x * scale, wy + y * scale)
    carpal = closed([P(-105, 0), P(-120, -95), P(-60, -125), P(60, -125), P(115, -95), P(105, 0)], 4)
    bases = [P(-70, -125), P(-22, -132), P(24, -130), P(68, -120)]
    knuckles = [P(-110, -395), P(-40, -420), P(30, -410), P(92, -375)]
    prox = [150, 165, 155, 120]
    mets, fingers = [], []
    for i, (b, k, L) in enumerate(zip(bases, knuckles, prox)):
        mets.append(R1([b, k]))
        ang = math.degrees(math.atan2(k[0] - b[0], k[1] - b[1])) + (i - 1.5) * 6 * (spread - 1)
        pts, p = [k], k
        for f in (1.0, 0.65, 0.5):
            p = F.add(p, ang, L * f * scale)
            pts.append(p)
        fingers.append(R1(pts))
    tb = P(-115, -70)
    tk = P(-215, -245)
    t_ang = math.degrees(math.atan2(tk[0] - tb[0], tk[1] - tb[1])) - 10 * (spread - 1)
    t1 = F.add(tk, t_ang, 120 * scale)
    t2 = F.add(t1, t_ang + 8, 95 * scale)
    mets.insert(0, R1([tb, tk]))
    fingers.insert(0, R1([tk, t1, t2]))
    arc = curve(knuckles, 6)
    return carpal, mets, arc, fingers


_W07 = (560, 1000)
_carp07, _mets07, _arc07, _fing07 = hand_bones(_W07, 1.0, 1.0)
_carp07i, _mets07i, _arc07i, _fing07i = hand_bones((560, 1010), 2.6, 0.95)
_tend07i = [R1([(560, 990), m[1]]) for m in _mets07i[1:]]
LESSONS["H02-07"] = {
    "summary": "손등은 손목뼈 덩어리, 부채처럼 퍼지는 다섯 개의 손허리뼈, 손가락뼈로 이루어집니다. 손허리뼈 끝의 손가락 관절(너클)은 직선이 아니라 가운뎃손가락이 가장 높은 호를 이루고, 손가락 마디는 끝으로 갈수록 짧아집니다.",
    "skill": "손목뼈·손허리뼈·너클 호·손가락 마디 비율로 손의 골격을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 손의 골격\n"
        "**세 부분**\n"
        "- **손목뼈(수근골)**: 작은 뼈 여덟 개가 모인 덩어리. 손목에 얹힌 납작한 상자로 단순화합니다.\n"
        "- **손허리뼈(중수골)**: 손등 안에서 손목뼈부터 **부채꼴**로 퍼집니다. 손등의 길이는 손 전체의 약 절반입니다.\n"
        "- **손가락뼈(지골)**: 엄지는 두 마디, 나머지는 세 마디.\n\n"
        "**너클의 호**: 주먹을 쥐면 튀어나오는 손가락 관절들은 일직선이 아니라 **가운뎃손가락이 가장 높은 호**입니다. 손가락 끝들도 비슷한 호를 이룹니다.\n\n"
        "**마디 비율**: 손가락 마디는 끝으로 갈수록 짧아집니다(대략 1 : 0.65 : 0.5). 손가락의 첫 마디는 손바닥에서 보면 짧아 보이지만 손등 너클부터 재면 깁니다.\n\n"
        "**엄지는 다른 축**: 엄지 손허리뼈는 손목에서 비스듬히 따로 나와, 다른 손가락과 마주 볼 수 있습니다.\n\n"
        "**힘줄**: 손등에는 손목 가운데에서 각 너클로 퍼지는 신근 힘줄이 있어, 손가락을 펴면 부채살처럼 드러납니다. 손가락을 벌리면 힘줄 부채도 함께 넓어집니다."
    ),
    "why": "손 그림이 어색한 가장 큰 이유는 손등과 손가락의 길이 관계와 너클 호를 모르기 때문입니다. 골격 비율을 알면 손이 어떤 자세에서도 일관됩니다(H04).",
    "review": "자신의 손등을 펴고 너클의 호와 손가락 마디 길이를 자로 재서 1 : 0.65 : 0.5에 얼마나 가까운지 확인하세요.",
    "steps": [
        ("1단계: 손목 위에 손목뼈 상자를 놓고 다섯 손허리뼈를 부채꼴로 뻗습니다. 엄지는 따로 비스듬히.", dp([_carp07] + _mets07, GOOD, 4)),
        ("2단계: 손허리뼈 끝을 이어 가운뎃손가락이 가장 높은 너클 호를 긋습니다.", dp([_carp07] + _mets07, INK, 3) + dp([_arc07], GOOD, 4)),
        ("3단계: 손가락을 끝으로 갈수록 짧아지는 마디로 잇습니다(약 1 : 0.65 : 0.5).", dp([_carp07] + _mets07 + [_arc07], INK, 3) + dp(_fing07, GOOD, 4) + dots([p for f in _fing07 for p in f[1:-1]]) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 너클을 일직선으로 놓고 손가락 세 마디를 같은 길이로 나눈 예",
                dp([_carp07] + _mets07[1:], INK, 3) + dp([R1([(450, 600), (660, 600)])] + [R1([(x, 600), (x, 330)]) for x in (470, 535, 600, 655)], WRONG, 4) + dots([(x, y) for x in (470, 535, 600, 655) for y in (510, 420)], WRONG) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른손 손등 골격을 그으세요: 손목뼈 상자, 부채꼴로 퍼지는 손허리뼈 다섯 개(엄지는 비스듬히), 가운뎃손가락이 가장 높은 너클 호, 끝으로 갈수록 짧아지는 손가락 다섯 개. " + LINE_NOTE,
        "spec": spec([_carp07] + _mets07 + [_arc07] + _fing07, [], tol=22.0, key_points=[m[1] for m in _mets07]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 손가락을 활짝 벌린 같은 손을 그리세요: 손허리뼈와 너클 호는 그대로, 손가락은 더 넓게 부채꼴로, 엄지는 더 벌어집니다. 손목 가운데에서 네 너클로 퍼지는 신근 힘줄도 그으세요. " + LINE_NOTE,
        "spec": spec(_mets07i + [_arc07i] + _fing07i + _tend07i, [_carp07i], tol=24.0),
    },
    "demo": ["손목뼈", "엄지 손허리뼈", "검지 손허리뼈", "중지 손허리뼈", "약지 손허리뼈", "소지 손허리뼈", "너클 호",
             "엄지", "검지", "중지", "약지", "소지"],
}

# ============================================================================================= H02-08 가슴과 등
_egg08 = egg((540, 560), 200, 270)
_clav08 = [girdle((540 + sg * 18, 305), (540 + sg * 250, 285), sg) for sg in (-1, 1)]
_ins08 = [(540 + sg * 235, 420) for sg in (-1, 1)]       # pectoral insertion on the humerus, under the deltoid
_pec08 = [closed([(540 + sg * 140, 318), (540 + sg * 22, 322), (540 + sg * 22, 495), (540 + sg * 90, 535), (540 + sg * 175, 505),
                  (540 + sg * 225, 445), _ins08[i], (540 + sg * 200, 370)], 5) for i, sg in enumerate((-1, 1))]
_ster08 = R1([(540, 305), (540, 600)])
_delt08 = [deltoid(lerp((540, 305), (540 + sg * 250, 285), 0.68), (540 + sg * 250, 285), (540 + sg * 262, 330), (540 + sg * 295, 700), -sg) for sg in (-1, 1)]
# I: back view — trapezius kite (skull base, both acromions, lower thoracic spine) and latissimus dorsi from
# the lower back and the iliac crest up to the armpit
_trap08i = closed([(540, 120), (600, 220), (540 + 240, 300), (610, 420), (540, 640), (470, 420), (540 - 240, 300), (480, 220)], 3)
_lat08i = [closed([(540, 520), (540, 840), (540 + sg * 170, 800), (540 + sg * 190, 680), (540 + sg * 240, 470), (540 + sg * 215, 420), (540 + sg * 150, 480)], 3) for sg in (-1, 1)]
_spine08i = R1([(540, 120), (540, 900)])
LESSONS["H02-08"] = {
    "summary": "가슴의 대흉근은 쇄골과 흉골에서 부채처럼 시작해 겨드랑이 앞을 지나 상완골에 붙습니다. 등의 승모근은 뒤통수에서 어깨와 등 가운데로 퍼지는 연(마름모)이고, 광배근은 허리와 골반에서 올라와 겨드랑이 뒤로 감겨 상완골에 붙습니다.",
    "skill": "대흉근 부채와 승모근·광배근의 기시·정지로 가슴과 등을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 몸통에서 팔로 가는 큰 근육\n"
        "**대흉근(가슴)**\n"
        "- **기시**: 쇄골 안쪽 절반 + 흉골 + 위쪽 갈비뼈.\n"
        "- **정지**: 상완골 위쪽 앞, **삼각근 바로 아래**.\n"
        "- 넓은 부채가 겨드랑이 앞에서 **비틀리며 좁아져** 겨드랑이 앞 주름(앞 액와 벽)을 만듭니다. 팔을 들면 부채가 펼쳐집니다.\n\n"
        "**승모근(등 위)**: 뒤통수 아래, 목뼈, 등뼈 위쪽에서 시작해 쇄골 바깥과 견봉·견갑골 가시에 붙습니다. 양쪽을 합치면 **연(마름모)** 모양이고 위 꼭짓점은 뒤통수, 아래 꼭짓점은 등 중간(12번 등뼈 근처)입니다. 목에서 어깨로 흐르는 경사를 만듭니다.\n\n"
        "**광배근(등 아래)**: 등 아래쪽 척추, 허리 근막, **골반 능선**에서 넓게 시작해 겨드랑이 뒤로 감겨 올라가 상완골 앞쪽에 붙습니다. 몸통 옆의 **V자 실루엣**과 겨드랑이 뒤 주름(뒤 액와 벽)을 만듭니다.\n\n"
        "**겨드랑이 = 두 벽 사이**: 앞벽은 대흉근, 뒷벽은 광배근. 겨드랑이 구멍은 두 근육이 상완골로 들어가는 사이의 틈입니다."
    ),
    "why": "가슴과 등의 큰 근육은 몸통과 팔을 잇는 다리입니다. 기시와 정지를 알면 팔을 어떻게 들어도 가슴과 겨드랑이 형태가 맞게 변합니다.",
    "review": "팔을 앞으로, 옆으로, 위로 들면서 겨드랑이 앞뒤 주름(대흉근, 광배근)이 어떻게 변하는지 거울로 관찰하세요.",
    "steps": [
        ("1단계: 흉곽 위에 흉골과 쇄골을 긋습니다. 대흉근은 여기서 시작합니다.", dp([_egg08] + _delt08, GUIDE, 2) + dp([_ster08] + _clav08, GOOD, 4)),
        ("2단계: 쇄골 안쪽 절반과 흉골에서 시작해 삼각근 바로 아래 상완골로 좁아지는 대흉근 부채를 그립니다.",
         dp([_egg08] + _delt08, GUIDE, 2) + dp([_ster08] + _clav08, INK, 3) + dp(_pec08, GOOD, 4) + dots(_ins08)),
        ("3단계: 뒤에서 보면 승모근 연이 뒤통수에서 어깨와 등 중간으로 퍼집니다.", dp([_spine08i], GUIDE, 2) + dp([_trap08i], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 대흉근을 가슴 위에 붙인 두 개의 둥근 판으로 그려 팔과 이어지지 않는 예",
                dp([_egg08] + _delt08, GUIDE, 2) + dp([oval((540 + sg * 110, 450), 100, 85) for sg in (-1, 1)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 가슴을 그으세요(회색 흉곽·삼각근 참고): 흉골, 쇄골 두 개, 쇄골 안쪽과 흉골에서 시작해 삼각근 아래 상완골(회색 점)로 좁아지는 대흉근 두 개. " + LINE_NOTE,
        "spec": spec([_ster08] + _clav08 + _pec08, [_egg08] + _delt08, tol=24.0, key_points=_ins08 + [(540, 305)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 뒤에서 본 등을 그리세요: 뒤통수·양 어깨 끝·등 중간을 꼭짓점으로 하는 승모근 연, 허리와 골반 능선에서 겨드랑이 뒤로 올라가는 광배근 두 개. 회색 선은 척추입니다. " + LINE_NOTE,
        "spec": spec([_trap08i] + _lat08i, [_spine08i], tol=26.0),
    },
    "demo": ["흉골", "왼쪽 쇄골", "오른쪽 쇄골", "왼쪽 대흉근", "오른쪽 대흉근"],
}

# ============================================================================================= H02-09 복부와 옆구리
_egg09 = egg((540, 300), 200, 260)
_pel09 = [curve([(540 + sg * 60, 840), (540 + sg * 200, 780), (540 + sg * 215, 720)], 4) for sg in (-1, 1)]
_rect09 = closed([(540 - 95, 470), (540 + 95, 470), (540 + 85, 700), (540 + 40, 920), (540 - 40, 920), (540 - 85, 700)], 3)
_alba09 = R1([(540, 470), (540, 920)])
_ints09 = [curve([(540 - 92, y + 8), (540 - 45, y - 4), (540, y), (540 + 45, y - 4), (540 + 92, y + 8)], 4) for y in (545, 625, 705)]
_navel09 = (540, 770)
_ing09 = [R1([(540 + sg * 205, 735), (540 + sg * 45, 915)]) for sg in (-1, 1)]
_obl09 = [closed([(540 + sg * 110, 480), (540 + sg * 210, 470), (540 + sg * 232, 620), (540 + sg * 215, 735), (540 + sg * 130, 760), (540 + sg * 100, 620)], 4) for sg in (-1, 1)]
# I: side view facing +x — belly front contour, the oblique flank pad bulging over the iliac crest
_front09i = curve([(640, 300), (660, 420), (655, 520), (690, 650), (700, 760), (670, 880)], 5)
_crest09i = curve([(420, 700), (520, 690), (630, 760)], 4)
_flank09i = closed([(470, 470), (600, 480), (630, 600), (610, 720), (520, 700), (440, 690), (430, 580)], 5)
_ribs09i = curve([(640, 470), (560, 540), (450, 560)], 4)
_back09i = curve([(420, 250), (395, 450), (430, 650), (410, 820)], 5)
LESSONS["H02-09"] = {
    "summary": "배 가운데의 복직근은 갈비뼈에서 치골까지 이어지는 긴 띠로, 배꼽 위에 가로 힘줄 세 줄이 있어 덩어리로 나뉩니다. 옆구리의 외복사근은 갈비뼈에서 골반 능선으로 내려와 골반 위에 두툼한 살집을 만들고, 앞쪽은 사타구니의 서혜인대(V선)로 끝납니다.",
    "skill": "복직근의 띠와 가로 힘줄, 외복사근과 서혜인대로 복부를 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 배의 앞과 옆\n"
        "**복직근**: 흉곽 아래(5~7번 갈비뼈 연골)에서 치골까지 이어지는 두 줄의 띠. 가운데는 **백선**이라는 힘줄이 세로로 가릅니다.\n"
        "- **가로 힘줄(건획)**: 보통 **배꼽 위에 세 줄**이 있어 이른바 '식스팩' 덩어리를 만듭니다. 배꼽 아래는 덩어리 없이 한 판입니다.\n"
        "- 위가 넓고 아래로 갈수록 좁아져 치골에서 모입니다.\n\n"
        "**외복사근(옆구리)**: 아래쪽 갈비뼈들에서 시작해 비스듬히 앞 아래로 내려와 **골반 능선**과 복부 앞 힘줄에 붙습니다.\n"
        "- 골반 능선 **바로 위**에 두툼한 살집(옆구리 패드)을 만들어, 서 있을 때 골반 위로 살짝 넘칩니다.\n"
        "- 앞쪽 아래 경계는 ASIS에서 치골로 이어지는 **서혜인대** — 사타구니의 V선.\n\n"
        "**옆에서 보면**: 배 앞 윤곽은 명치 아래에서 살짝 들어갔다가 배꼽 아래에서 둥글게 나오고, 옆구리 패드가 골반 능선 위로 얹힙니다.\n\n"
        "**비틀림**: 몸통을 비틀면 외복사근이 늘어나고 줄어들며, 백선이 곡선이 되어 비틀림 방향을 보여 줍니다."
    ),
    "why": "복부 구조를 모르면 배를 평평하게 그리거나 근육 덩어리를 아무 데나 그립니다. 백선, 가로 힘줄, 서혜인대의 위치만 알아도 몸통 앞면이 정리됩니다.",
    "review": "윗몸일으키기 자세로 배에 힘을 주고 배꼽 위 가로 힘줄과 골반 위 옆구리 살집을 손으로 찾아보세요.",
    "steps": [
        ("1단계: 흉곽 아래에서 치골까지 위가 넓고 아래가 좁은 복직근 띠와 가운데 백선을 긋습니다.", dp([_egg09] + _pel09, GUIDE, 2) + dp([_rect09, _alba09], GOOD, 4)),
        ("2단계: 배꼽 위에 가로 힘줄 세 줄을 넣습니다. 배꼽 아래는 한 판입니다.", dp([_egg09] + _pel09, GUIDE, 2) + dp([_rect09, _alba09], INK, 3) + dp(_ints09, GOOD, 4) + dots([_navel09])),
        ("3단계: 옆구리 외복사근을 골반 능선 위에 얹고, ASIS에서 치골로 서혜인대 V선을 긋습니다.",
         dp([_egg09] + _pel09, GUIDE, 2) + dp([_rect09, _alba09] + _ints09, INK, 3) + dp(_obl09 + _ing09, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 가로 힘줄을 배꼽 아래까지 똑같은 간격으로 그어 덩어리 여덟 개가 치골까지 이어진 예",
                dp([_egg09] + _pel09, GUIDE, 2) + dp([_rect09, _alba09] + [R1([(450, y), (630, y)]) for y in (545, 625, 705, 785, 865)], WRONG, 3) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 복부를 그으세요(회색 흉곽·골반 참고): 복직근 띠, 백선, 배꼽 위 가로 힘줄 세 줄, 양쪽 옆구리 외복사근, ASIS에서 치골로 서혜인대 두 줄. " + LINE_NOTE,
        "spec": spec([_rect09, _alba09] + _ints09 + _obl09 + _ing09, [_egg09] + _pel09, tol=24.0, key_points=[_navel09]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽을 보는 옆모습 배를 그리세요: 명치 아래 살짝 들어갔다 배꼽 아래 둥글게 나오는 배 앞 윤곽, 골반 능선, 그 위에 얹힌 옆구리 패드, 흉곽 아래 테두리. 회색 선은 등 윤곽입니다. " + LINE_NOTE,
        "spec": spec([_front09i, _crest09i, _flank09i, _ribs09i], [_back09i], tol=26.0),
    },
    "demo": ["복직근 띠", "백선", "첫째 가로 힘줄", "둘째 가로 힘줄", "셋째 가로 힘줄", "왼쪽 외복사근", "오른쪽 외복사근", "왼쪽 서혜인대", "오른쪽 서혜인대"],
}

# ============================================================================================= H02-10 둔부와 고관절
# back view: sacrum triangle, iliac crests from the PSIS dimples, gluteus medius fans from the crest to the
# greater trochanter, gluteus maximus runs diagonally from the sacrum and crest down past the trochanter
_sac10 = closed([(540 - 62, 640), (540 + 62, 640), (540, 820)], 2)
_psis10 = [(540 + sg * 62, 650) for sg in (-1, 1)]
_crest10 = [curve([(540 + sg * 62, 650), (540 + sg * 150, 575), (540 + sg * 240, 600)], 4) for sg in (-1, 1)]
_troch10 = [(540 + sg * 250, 800) for sg in (-1, 1)]
_med10 = [closed([(540 + sg * 140, 590), (540 + sg * 238, 602), (540 + sg * 262, 720), _troch10[i], (540 + sg * 200, 700)], 4) for i, sg in enumerate((-1, 1))]
_max10 = [closed([(540 + sg * 40, 660), (540 + sg * 150, 612), (540 + sg * 268, 880), (540 + sg * 130, 962), (540 + sg * 30, 900)], 2)
          for sg in (-1, 1)]
_legs10 = [R1([(540 + sg * 250, 800), (540 + sg * 175, 1060)]) for sg in (-1, 1)]
# I: side view facing +x
_crest10i = curve([(420, 470), (540, 430), (660, 470)], 4)
_troch10i = (560, 650)
_max10i = closed([(420, 480), (470, 520), (530, 640), (560, 720), (540, 800), (450, 800), (395, 700), (385, 580)], 5)
_med10i = closed([(490, 445), (640, 470), (600, 600), _troch10i, (530, 560)], 4)
_tfl10i = spindle((655, 480), (612, 720), 26, 0.4, side=1)
_femur10i = R1([_troch10i, (620, 1040)])
LESSONS["H02-10"] = {
    "summary": "엉덩이는 대둔근과 중둔근이 만듭니다. 중둔근은 골반 능선 바로 아래에서 넓적다리뼈 바깥의 큰돌기(대전자)로 모이는 부채이고, 대둔근은 엉치뼈와 골반 뒤에서 비스듬히 내려와 대전자 아래를 지나 붙는 두꺼운 사각형입니다.",
    "skill": "엉치뼈·골반 능선·대전자 랜드마크와 대둔근·중둔근으로 엉덩이를 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 엉덩이의 뼈와 근육\n"
        "**랜드마크(뒤에서)**\n"
        "- **엉치뼈**: 허리 아래 가운데의 거꾸로 된 삼각형. 위 양 끝에 PSIS의 **두 보조개**.\n"
        "- **골반 능선**: 보조개에서 옆으로 올라가 허리 양옆으로 이어지는 뼈 테두리.\n"
        "- **대전자**: 넓적다리뼈 바깥 위의 큰돌기. 엉덩이 옆 가장 넓은 곳 근처에서 만져집니다. 근육이 얇아 서 있을 때 **옆 엉덩이가 살짝 오목**해 보이는 곳.\n\n"
        "**중둔근**: 골반 능선 아래 바깥에서 시작해 **대전자로 모이는 부채**. 엉덩이 위 바깥쪽의 볼록함. 한 발로 설 때 골반을 받칩니다(H01 콘트라포스토).\n\n"
        "**대둔근**: 엉치뼈와 골반 뒤에서 시작해 **비스듬히 바깥 아래로** 내려가 대전자 아래 넓적다리뼈와 장경인대에 붙습니다. 엉덩이 덩어리 대부분이며, 아래 경계가 엉덩이 주름입니다. 섬유 방향이 비스듬하므로 엉덩이는 **사각형을 기울여 놓은** 형태입니다.\n\n"
        "**옆에서**: 대둔근은 뒤로, 중둔근은 위로, 그 앞에 대퇴근막장근(TFL)이 ASIS에서 내려와 장경인대로 이어집니다. 대전자 둘레는 세 근육 사이의 오목한 곳입니다."
    ),
    "why": "엉덩이를 공 두 개로 그리면 걷거나 한 발로 섰을 때 형태가 맞지 않습니다. 대전자와 두 근육의 방향을 알면 골반의 기울기에 따라 엉덩이가 자연스럽게 변합니다.",
    "review": "한 발로 서서 손으로 대전자와 중둔근을 짚고, 지지하는 쪽 엉덩이 위 바깥이 단단해지는 것을 느껴 보세요.",
    "steps": [
        ("1단계: 엉치뼈 삼각형과 위 양 끝의 보조개(PSIS), 그곳에서 옆으로 올라가는 골반 능선을 긋습니다.", dp(_legs10, GUIDE, 2) + dp([_sac10] + _crest10, GOOD, 4) + dots(_psis10)),
        ("2단계: 골반 능선 아래에서 대전자로 모이는 중둔근 부채를 그립니다.", dp(_legs10, GUIDE, 2) + dp([_sac10] + _crest10, INK, 3) + dp(_med10, GOOD, 4) + dots(_troch10)),
        ("3단계: 엉치뼈와 골반 뒤에서 비스듬히 내려가 대전자 아래를 지나는 대둔근을 얹습니다.",
         dp(_legs10, GUIDE, 2) + dp([_sac10] + _crest10 + _med10, INK, 3) + dp(_max10, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 엉덩이를 수평으로 나란한 공 두 개로 그려 대전자와 근육 방향이 사라진 예",
                dp(_legs10, GUIDE, 2) + dp([circle((540 + sg * 125, 800), 125) for sg in (-1, 1)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "뒤에서 본 엉덩이를 그으세요: 엉치뼈 삼각형, 보조개에서 옆으로 올라가는 골반 능선 두 개, 대전자(회색 점)로 모이는 중둔근 두 개, 비스듬히 내려가는 대둔근 두 개. " + LINE_NOTE,
        "spec": spec([_sac10] + _crest10 + _med10 + _max10, _legs10, tol=24.0, key_points=_psis10 + _troch10),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽을 보는 옆모습 엉덩이를 그리세요: 골반 능선, 대전자로 모이는 중둔근, 뒤쪽의 대둔근 덩어리, ASIS에서 앞 아래로 내려가는 대퇴근막장근. 회색 선은 넓적다리뼈입니다. " + LINE_NOTE,
        "spec": spec([_crest10i, _med10i, _max10i, _tfl10i], [_femur10i], tol=26.0),
    },
    "demo": ["엉치뼈", "왼쪽 골반 능선", "오른쪽 골반 능선", "왼쪽 중둔근", "오른쪽 중둔근", "왼쪽 대둔근", "오른쪽 대둔근"],
}

# ============================================================================================= H02-11 허벅지
# front view of the subject's left leg (viewer's right side): the femur slants inward from the greater trochanter
# to the knee; sartorius runs from the ASIS across the thigh to the inner knee; rectus femoris runs straight
# down the middle to the kneecap; vastus medialis is a teardrop low on the inside; vastus lateralis the long
# outer mass
_asis11, _troch11, _pat11 = (650, 140), (760, 270), (590, 800)
_fem11 = R1([_troch11, (600, 790)])
_sart11 = curve([_asis11, (620, 330), (540, 560), (500, 760), (520, 860)], 5)
_recf11 = spindle((640, 200), (595, 740), 52, 0.45)
_vmed11 = closed([(540, 560), (575, 640), (585, 740), (560, 790), (515, 760), (505, 670)], 5)
_vlat11 = closed([(700, 260), (770, 330), (760, 560), (700, 740), (640, 760), (690, 520)], 5)
_patc11 = circle(_pat11, 38)
_pelv11 = curve([(430, 110), (560, 60), (650, 140), (760, 270)], 4)
_shin11 = R1([(590, 840), (600, 1060)])
# I: side view facing +x — the femur bows forward, quadriceps in front, hamstrings behind from the sit bone
# to below the knee, and the iliotibial band down the outside
_fem11i = curve([(470, 200), (520, 480), (540, 760)], 4)
_quad11i = closed([(540, 180), (610, 300), (640, 520), (620, 700), (580, 770), (540, 700), (530, 450)], 5)
_ham11i = closed([(420, 230), (470, 260), (480, 500), (500, 700), (480, 790), (430, 700), (400, 460)], 5)
_it11i = curve([(500, 170), (520, 450), (545, 780)], 4)
_pel11i = closed([(400, 120), (560, 100), (580, 220), (420, 240)], 3)
LESSONS["H02-11"] = {
    "summary": "넓적다리뼈는 엉덩이 바깥의 대전자에서 무릎 안쪽으로 비스듬히 기울어 내려옵니다. 앞쪽 대퇴사두근은 가운데 대퇴직근, 바깥의 긴 외측광근, 무릎 위 안쪽의 물방울 모양 내측광근으로 나뉘고, 봉공근이 ASIS에서 무릎 안쪽까지 허벅지를 비스듬히 가로지릅니다.",
    "skill": "기울어진 넓적다리뼈 위에 대퇴사두근과 봉공근을 배치하는 능력",
    "minutes": 25,
    "theory": (
        "### 허벅지의 구조\n"
        "**넓적다리뼈는 비스듬하다**: 골반 바깥의 대전자에서 시작해 **무릎 안쪽으로** 모입니다. 그래서 서 있을 때 무릎끼리 가깝고 허벅지 바깥선은 비스듬합니다.\n\n"
        "**대퇴사두근(앞, 넷)**\n"
        "- **대퇴직근**: ASIS 아래에서 무릎뼈까지 **가운데로 곧게**. 앞 허벅지의 중심선.\n"
        "- **외측광근**: 바깥쪽 전체를 덮는 길고 큰 덩어리.\n"
        "- **내측광근**: 무릎 위 **안쪽에 낮게 처진 물방울**. 무릎 안쪽이 바깥보다 낮게 볼록한 이유.\n"
        "- (중간광근은 대퇴직근 아래 깊이 있어 형태에 드러나지 않습니다.)\n"
        "- 네 근육이 무릎뼈로 모여 힘줄로 정강이에 붙습니다.\n\n"
        "**봉공근**: 몸에서 가장 긴 근육. **ASIS에서 시작해 허벅지를 비스듬히 가로질러 무릎 안쪽 아래**에 붙습니다. 앞쪽 바깥 덩어리(사두근)와 안쪽 덩어리(내전근)를 나누는 경계선입니다.\n\n"
        "**옆에서**: 넓적다리뼈는 앞으로 살짝 휘고, 앞은 사두근, 뒤는 엉덩이 아래 앉는 뼈(좌골)에서 무릎 아래로 가는 **햄스트링**, 바깥에는 엉덩이에서 무릎 바깥까지 **장경인대**가 띠처럼 내려갑니다."
    ),
    "why": "허벅지를 곧은 원통으로 그리면 다리가 막대처럼 보입니다. 넓적다리뼈의 기울기와 봉공근의 대각선, 내측광근의 낮은 물방울이 다리를 살아 있게 만듭니다.",
    "review": "의자에 앉아 다리를 펴며 허벅지에 힘을 주고, 무릎 위 안쪽의 내측광근 물방울과 봉공근의 대각선 홈을 찾아보세요.",
    "steps": [
        ("1단계: 대전자에서 무릎 안쪽으로 기울어 내려오는 넓적다리뼈와 무릎뼈를 긋습니다.", dp([_pelv11, _shin11], GUIDE, 2) + dp([_fem11, _patc11], GOOD, 4) + dots([_troch11, _asis11])),
        ("2단계: 가운데 대퇴직근을 곧게, 바깥에 외측광근, 무릎 위 안쪽에 낮은 내측광근 물방울을 놓습니다.",
         dp([_pelv11, _shin11], GUIDE, 2) + dp([_fem11, _patc11], INK, 3) + dp([_recf11, _vlat11, _vmed11], GOOD, 4)),
        ("3단계: ASIS에서 허벅지를 비스듬히 가로질러 무릎 안쪽 아래로 봉공근을 긋습니다.",
         dp([_pelv11, _shin11], GUIDE, 2) + dp([_fem11, _patc11, _recf11, _vlat11, _vmed11], INK, 3) + dp([_sart11], GOOD, 5) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 넓적다리뼈를 수직으로 세우고 허벅지를 양쪽이 같은 원통으로 그려 무릎 안쪽 물방울이 없는 예",
                dp([_pelv11, _shin11], GUIDE, 2) + dp([R1([(700, 270), (700, 790)]), R1([(560, 270), (560, 790)]), R1([(630, 270), (630, 790)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 허벅지(화면 오른쪽 다리)를 그으세요: 대전자에서 무릎 안쪽으로 기운 넓적다리뼈, 무릎뼈, 가운데 대퇴직근, 바깥 외측광근, 무릎 위 안쪽의 내측광근, ASIS에서 무릎 안쪽으로 가로지르는 봉공근. " + LINE_NOTE,
        "spec": spec([_fem11, _patc11, _recf11, _vlat11, _vmed11, _sart11], [_pelv11, _shin11], tol=24.0, key_points=[_asis11, _troch11, _pat11]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽을 보는 옆모습 허벅지를 그리세요: 앞으로 살짝 휜 넓적다리뼈, 앞의 대퇴사두근 덩어리, 뒤의 햄스트링 덩어리, 바깥의 장경인대 띠. 회색은 골반입니다. " + LINE_NOTE,
        "spec": spec([_fem11i, _quad11i, _ham11i, _it11i], [_pel11i], tol=26.0),
    },
    "demo": ["넓적다리뼈", "무릎뼈", "대퇴직근", "외측광근", "내측광근", "봉공근"],
}

# ============================================================================================= H02-12 무릎과 종아리
# side view of a lower leg facing +x
_pat12 = oval((610, 200), 30, 42)
_tib12 = curve([(595, 270), (605, 520), (590, 820), (580, 900)], 4)
_gas12 = closed([(470, 150), (520, 190), (530, 330), (510, 520), (480, 620), (440, 560), (400, 380), (420, 230)], 5)
_sol12 = closed([(470, 420), (520, 470), (515, 640), (490, 720), (460, 680), (445, 540)], 5)
_ach12 = R1([(480, 640), (470, 870)])
_heel12 = curve([(470, 870), (500, 930), (600, 940), (800, 950)], 4)
_thigh12 = R1([(560, 0), (590, 170)])
# I: back view — two heads of the gastrocnemius, the inner one lower and fuller, meeting the Achilles tendon
_med12i = closed([(560, 200), (640, 260), (665, 420), (630, 600), (580, 640), (560, 500)], 5)
_lat12i = closed([(520, 200), (440, 250), (420, 380), (450, 530), (500, 560), (520, 420)], 5)
_ach12i = R1([(545, 600), (540, 900)])
_pit12i = curve([(430, 140), (540, 175), (650, 140)], 4)
_outline12i = [R1([(420, 120), (410, 900)]), R1([(670, 120), (650, 900)])]
LESSONS["H02-12"] = {
    "summary": "무릎 앞은 무릎뼈와 그 아래 정강뼈의 곧은 앞면이 만들고, 종아리 뒤는 비복근(장딴지)이 볼록하게 만듭니다. 비복근은 안쪽 머리가 더 크고 낮게 내려오며, 아래는 가자미근 위로 아킬레스건이 되어 발뒤꿈치에 붙습니다.",
    "skill": "정강뼈 앞면·무릎뼈와 비복근·가자미근·아킬레스건으로 무릎 아래를 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 무릎과 종아리\n"
        "**무릎뼈**: 무릎 앞의 작은 방패. 대퇴사두근 힘줄 안에 있고, 아래로 힘줄이 정강뼈 위 앞의 돌기에 붙습니다.\n\n"
        "**정강뼈 앞면**: 무릎 아래에서 발목까지 **피부 바로 아래**에 있는 곧은 뼈. 그래서 정강이 앞 윤곽은 **거의 곧고 단단합니다**. 근육 윤곽은 뒤쪽에만 생깁니다.\n\n"
        "**비복근(장딴지)**: 넓적다리뼈 아래 뒤에서 두 머리로 시작해 종아리 위 절반을 볼록하게 만듭니다.\n"
        "- **안쪽 머리가 더 크고 더 낮게** 내려옵니다. 뒤에서 보면 안쪽 볼록함이 아래에 있습니다.\n"
        "- 아래로 납작한 힘줄이 되어 **아킬레스건**으로 이어집니다.\n\n"
        "**가자미근**: 비복근 아래 깊은 곳의 넓적한 근육. 옆에서 보면 비복근 아래 양옆으로 비어져 나와 종아리 아래쪽 두께를 만듭니다.\n\n"
        "**아킬레스건**: 종아리 근육이 모여 **발뒤꿈치**에 붙는 굵은 힘줄. 발목 뒤가 가늘게 잘록해지는 이유입니다.\n\n"
        "**옆 윤곽 리듬**: 앞(정강이)은 곧게, 뒤(종아리)는 위가 볼록 → 아래로 가늘게. 앞뒤가 엇갈리는 리듬입니다."
    ),
    "why": "종아리를 앞뒤 대칭으로 그리면 다리에 힘이 없어 보입니다. 곧은 정강이와 볼록한 장딴지, 안쪽이 낮은 비복근이 아래 다리의 특징입니다.",
    "review": "발끝으로 서서 거울로 종아리 뒤를 보고, 비복근 안쪽 머리가 바깥쪽보다 낮게 내려오는지 확인하세요.",
    "steps": [
        ("1단계: 무릎뼈와 피부 바로 아래의 곧은 정강뼈 앞면을 긋습니다.", dp([_thigh12, _heel12], GUIDE, 2) + dp([_pat12, _tib12], GOOD, 4)),
        ("2단계: 무릎 뒤에서 비복근을 위쪽 절반에 볼록하게, 그 아래 양옆으로 가자미근을 붙입니다.", dp([_thigh12, _heel12], GUIDE, 2) + dp([_pat12, _tib12], INK, 3) + dp([_gas12, _sol12], GOOD, 4)),
        ("3단계: 종아리 근육을 아킬레스건으로 모아 발뒤꿈치에 붙입니다.", dp([_thigh12, _heel12], GUIDE, 2) + dp([_pat12, _tib12, _gas12, _sol12], INK, 3) + dp([_ach12], GOOD, 5) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 정강이 앞까지 근육처럼 볼록하게 그려 아래 다리가 앞뒤 대칭인 소시지가 된 예",
                dp([_thigh12, _heel12], GUIDE, 2) + dp([spindle((540, 200), (530, 880), 110, 0.45)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽을 보는 옆모습 무릎 아래를 그으세요: 무릎뼈, 곧은 정강뼈 앞면, 위쪽이 볼록한 비복근, 그 아래 가자미근, 발뒤꿈치로 가는 아킬레스건. " + LINE_NOTE,
        "spec": spec([_pat12, _tib12, _gas12, _sol12, _ach12], [_thigh12, _heel12], tol=24.0, key_points=[(610, 200), (470, 870)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 뒤에서 본 오른쪽 종아리를 그리세요(화면 오른쪽이 안쪽): 무릎 뒤 오금선, 더 크고 낮게 내려오는 안쪽 비복근, 더 높은 바깥 비복근, 가운데 아킬레스건. 회색은 다리 윤곽입니다. " + LINE_NOTE,
        "spec": spec([_pit12i, _med12i, _lat12i, _ach12i], _outline12i, tol=26.0),
    },
    "demo": ["무릎뼈", "정강뼈 앞면", "비복근", "가자미근", "아킬레스건"],
}

# ============================================================================================= H02-13 발목과 발
# inner (medial) side of the right foot, toes to +x: the inner ankle bone is higher, the arch lifts the inner side
_mal13 = (520, 560)
_malc13 = circle(_mal13, 30)
_arch13 = curve([(430, 860), (520, 830), (640, 790), (760, 830), (860, 862)], 5)
_top13 = curve([(560, 470), (600, 600), (700, 700), (860, 800), (940, 840)], 5)
_heel13 = curve([(470, 470), (450, 700), (410, 800), (430, 860)], 5)
_toe13 = curve([(860, 862), (930, 870), (950, 850), (940, 840)], 3)
_ground13 = R1([(300, 880), (1040, 880)])
# I: front view — the inner ankle bone sits higher than the outer one; the foot is a wedge high on the inside
_mi13i, _lo13i = (450, 560), (650, 610)
_mall13i = R1([_mi13i, _lo13i])
_wedge13i = closed([(430, 620), (470, 600), (690, 700), (740, 800), (360, 800), (390, 700)], 3)
_toes13i = [R1([(380 + 80 * i, 800), (370 + 88 * i, 860)]) for i in range(5)]
_shin13i = [R1([(470, 200), (450, 540)]), R1([(630, 200), (650, 590)])]
LESSONS["H02-13"] = {
    "summary": "발목의 안쪽 복사뼈는 바깥쪽보다 높고, 바깥쪽은 더 낮고 뒤에 있습니다. 발은 안쪽이 아치로 높고 바깥쪽이 땅에 닿는 쐐기 모양이라, 안쪽에서 보면 뒤꿈치와 엄지발가락 밑만 땅에 닿습니다.",
    "skill": "복사뼈 높이 차이와 발의 아치·쐐기 형태로 발목과 발을 구성하는 능력",
    "minutes": 25,
    "theory": (
        "### 발목과 발의 구조\n"
        "**복사뼈 두 개**\n"
        "- **안쪽 복사뼈**(정강뼈 끝): **높고** 앞쪽.\n"
        "- **바깥 복사뼈**(종아리뼈 끝): **낮고** 뒤쪽.\n"
        "- 앞에서 보면 두 복사뼈를 잇는 선이 **바깥쪽 아래로 기울어** 있습니다. 발목을 그릴 때 이 기울기를 꼭 지킵니다.\n\n"
        "**발은 쐐기**: 앞에서 보면 안쪽(엄지 쪽)이 높고 바깥쪽(새끼 쪽)이 낮은 쐐기 모양입니다. 발등은 안쪽에서 바깥쪽으로 비스듬히 내려갑니다.\n\n"
        "**안쪽 아치**: 안쪽에서 보면 **뒤꿈치**와 **엄지발가락 밑(볼)** 두 곳만 땅에 닿고 그 사이가 아치로 떠 있습니다. 바깥쪽은 거의 전체가 땅에 닿습니다.\n\n"
        "**세 덩어리**: 뒤꿈치(종골) 덩어리, 발등 쐐기, 발가락. 발가락은 바닥을 누르며 약간 아래로 굽어 땅을 잡습니다.\n\n"
        "**발뒤꿈치**: 아킬레스건이 붙는 곳. 옆에서 보면 발목 뒤로 둥글게 튀어나옵니다."
    ),
    "why": "발목의 복사뼈를 같은 높이로 그리거나 발을 평평한 판으로 그리면 서 있는 인물이 불안해 보입니다. 아치와 쐐기만 알아도 발이 땅을 딛고 섭니다.",
    "review": "맨발로 서서 두 복사뼈 높이를 손가락으로 비교하고, 젖은 발로 종이를 밟아 아치가 떠 있는 발자국 모양을 확인해 보세요.",
    "steps": [
        ("1단계: 안쪽에서 본 발 — 높은 안쪽 복사뼈와 발등에서 발가락까지 내려가는 윗선을 긋습니다.", dp([_ground13], GUIDE, 2) + dp([_malc13, _top13], GOOD, 4)),
        ("2단계: 뒤꿈치를 둥글게 붙이고, 뒤꿈치와 엄지발가락 밑만 땅에 닿는 아치를 긋습니다.", dp([_ground13], GUIDE, 2) + dp([_malc13, _top13], INK, 3) + dp([_heel13, _arch13], GOOD, 4)),
        ("3단계: 엄지발가락을 바닥을 누르듯 붙여 발을 완성합니다.", dp([_ground13], GUIDE, 2) + dp([_malc13, _top13, _heel13, _arch13], INK, 3) + dp([_toe13], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 발바닥 전체를 땅에 붙인 납작한 판으로 그리고 복사뼈를 가운데 낮게 놓은 예",
                dp([_ground13], GUIDE, 2) + dp([R1([(430, 880), (940, 880), (940, 820), (560, 640), (470, 640), (430, 880)]), circle((520, 760), 30)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "안쪽에서 본 오른발을 그으세요(발가락이 오른쪽): 높은 안쪽 복사뼈 원, 발등에서 발끝으로 내려가는 윗선, 둥근 뒤꿈치, 뒤꿈치와 엄지발가락 밑만 땅에 닿는 아치, 엄지발가락. " + LINE_NOTE,
        "spec": spec([_malc13, _top13, _heel13, _arch13, _toe13], [_ground13], tol=24.0, key_points=[_mal13, (430, 860), (860, 862)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 앞에서 본 오른발을 그리세요: 안쪽(화면 왼쪽)이 높고 바깥쪽이 낮은 두 복사뼈를 잇는 기울어진 선, 안쪽이 높은 발 쐐기, 다섯 발가락. 회색은 정강이 윤곽입니다. " + LINE_NOTE,
        "spec": spec([_mall13i, _wedge13i] + _toes13i, _shin13i, tol=26.0),
    },
    "demo": ["안쪽 복사뼈", "발등 윗선", "뒤꿈치·아치·엄지발가락"],
}

# ============================================================================================= H02-14 근육의 수축과 신전
# The leg from the side, facing +x. Quadriceps: hip front -> over the kneecap -> shin; hamstrings: sit bone ->
# behind the knee. Bending the knee 90 degrees stretches the quadriceps (its path wraps over the knee) and
# shortens the hamstrings; each belly keeps its volume, so width = w0 * sqrt(L0 / L1).
_W14Q, _W14H = 46, 42
_hipA, _kneeA, _ankA = (260, 170), (280, 560), (270, 940)          # standing leg
_qA = ((300, 210), (318, 545))
_hA = ((225, 230), (250, 600))
_hipB, _kneeB = (580, 470), (950, 490)                              # seated leg: thigh horizontal
_ankB = (950, 870)
_qB = ((600, 430), (985, 500))                                      # longer: it wraps over the bent knee
_hB = ((620, 520), (900, 540))                                      # shorter: sit bone to just behind the knee
_LqA, _LqB = math.dist(*_qA), math.dist(*_qB)
_LhA, _LhB = math.dist(*_hA), math.dist(*_hB)
_quadA = spindle(*_qA, _W14Q, 0.55, side=-1)
_hamA = spindle(*_hA, _W14H, 0.45, side=1)
_quadB = spindle(*_qB, keep_volume(_W14Q, _LqA, _LqB), 0.55, side=-1)
_hamB = spindle(*_hB, keep_volume(_W14H, _LhA, _LhB), 0.5, side=1)
_boneA = [R1([_hipA, _kneeA]), R1([_kneeA, _ankA])]
_boneB = [R1([_hipB, _kneeB]), R1([_kneeB, _ankB])]
# I: the arm — elbow bent to about 90 degrees: biceps shorter and thicker, triceps longer and thinner
_shI, _elI = (330, 300), (360, 700)
_wrI = (720, 650)
_bA, _bB = ((345, 360), (385, 740)), ((345, 360), (420, 690))
_tA, _tB = ((310, 360), (330, 690)), ((310, 360), (330, 770))
_bicI = spindle(*_bB, keep_volume(36, math.dist(*_bA), math.dist(*_bB)), 0.6, side=-1)
_triI = spindle(*_tB, keep_volume(40, math.dist(*_tA), math.dist(*_tB)), 0.4, side=1)
_armI = [R1([_shI, _elI]), R1([_elI, _wrI])]
LESSONS["H02-14"] = {
    "summary": "근육은 수축하면 짧고 두꺼워지고, 늘어나면 길고 가늘어집니다. 부피는 그대로이기 때문입니다. 무릎을 굽히면 뒤의 햄스트링은 짧고 두툼해지고, 앞의 대퇴사두근은 무릎을 감싸며 길고 납작해집니다.",
    "skill": "관절 각도에 따라 근육의 길이와 두께가 부피를 유지하며 바뀌는 것을 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 수축과 신전\n"
        "**부피는 그대로**: 근육은 물이 든 풍선처럼 부피가 거의 일정합니다. 길이가 짧아지면 굵어지고, 길어지면 가늘어집니다(길이 × 두께² ≈ 일정). 두께는 길이 비의 제곱근으로 변합니다: 길이가 3/4이 되면 두께는 약 1.15배.\n\n"
        "**짝을 이루는 근육**: 관절 앞뒤의 근육은 반대로 일합니다.\n"
        "- 무릎을 굽히면 **햄스트링(뒤)**이 수축 → 짧고 두툼, **대퇴사두근(앞)**이 신전 → 무릎을 감싸며 길고 납작.\n"
        "- 팔꿈치를 굽히면 **이두근(앞)**이 수축 → 둥글게 솟음, **삼두근(뒤)**이 신전 → 길고 납작.\n\n"
        "**기시와 정지가 가까워지면 수축**: 근육이 붙은 두 점 사이 거리를 보면 됩니다. 거리가 줄면 그 근육은 짧고 두꺼워집니다. 관절을 감싸고 지나가는 근육은 굽힐 때 경로가 길어집니다.\n\n"
        "**힘을 줄 때와 쉴 때**: 같은 길이라도 힘을 주면 단단하고 윤곽이 또렷하며, 쉬면 부드럽게 처집니다. 무거운 물건을 드는 쪽 근육은 또렷하게 그립니다.\n\n"
        "**그릴 때 순서**: 뼈 자세 → 각 근육의 기시·정지 사이 거리 비교 → 짧아진 근육은 두껍게, 길어진 근육은 가늘게."
    ),
    "why": "모든 자세에서 근육을 같은 모양으로 그리면 몸이 고무 인형처럼 보입니다. 수축과 신전을 구분하면 자세에 힘과 무게가 실립니다.",
    "review": "앉아서 무릎을 굽혔다 펴며 허벅지 뒤와 앞을 손으로 만져, 어느 쪽이 짧고 단단해지는지 느껴 보세요.",
    "steps": [
        ("1단계: 선 다리 — 앞의 대퇴사두근과 뒤의 햄스트링을 기시·정지 사이에 그립니다.", dp(_boneA, INK, 3) + dp([_quadA, _hamA], GOOD, 4)),
        ("2단계: 앉은 다리 — 무릎을 감싸는 대퇴사두근은 길어져 가늘고 납작해집니다.", dp(_boneA + _boneB, INK, 3) + dp([_quadA, _hamA], GUIDE, 2) + dp([_quadB], GOOD, 4)),
        ("3단계: 햄스트링은 기시·정지가 가까워져 짧고 두꺼워집니다(부피는 그대로).", dp(_boneA + _boneB, INK, 3) + dp([_quadA, _hamA], GUIDE, 2) + dp([_quadB, _hamB], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 무릎을 굽혔는데 근육을 선 자세와 똑같은 길이·두께로 붙여 늘어나고 줄어드는 변화가 없는 예",
                dp(_boneB, INK, 3) + dp([spindle((600, 430), (930, 450), _W14Q, 0.55, side=-1), spindle((620, 520), (950, 540), _W14H, 0.45, side=1)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "두 다리의 대퇴사두근(앞)과 햄스트링(뒤)을 그으세요. 왼쪽 선 다리는 보통 두께, 오른쪽 앉은 다리는 대퇴사두근이 길고 가늘게(무릎을 감쌈), 햄스트링이 짧고 두껍게. " + LINE_NOTE,
        "spec": spec([_quadA, _hamA, _quadB, _hamB], _boneA + _boneB, tol=24.0, key_points=[_kneeA, _kneeB]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 팔꿈치를 약 90° 굽힌 팔(회색 뼈)에 이두근과 삼두근을 그리세요: 이두근은 짧고 둥글게 솟고, 삼두근은 팔꿈치를 감싸며 길고 납작하게. " + LINE_NOTE,
        "spec": spec([_bicI, _triI], _armI, tol=26.0),
    },
    "demo": ["선 다리 대퇴사두근", "선 다리 햄스트링", "앉은 다리 대퇴사두근", "앉은 다리 햄스트링"],
}

# ============================================================================================= H02-15 전신 구조 종합
# A front mannequin (figure2d, 8-head canon) with the landmarks of this track placed on its joints
_P15 = F.Pose((540, 560), 108, l_arm=(12, 8), r_arm=(-12, -8), l_leg=(4, 0, 90), r_leg=(-4, 0, -90))
_j = _P15.j
_notch15 = (540, _j["neck"][1] + 0.12 * 108)
_clav15 = [girdle((540 + sg * 12, _notch15[1]), _j[k], sg) for sg, k in ((1, "l_shoulder"), (-1, "r_shoulder"))]
_rib15 = egg(_j["chest"], 0.82 * 108, 1.05 * 108)
_arch15 = curve([(540 - 0.62 * 108, _j["chest"][1] + 0.85 * 108), (540, _j["chest"][1] + 0.1 * 108), (540 + 0.62 * 108, _j["chest"][1] + 0.85 * 108)], 4)
_pel15 = curve([(540 - 0.8 * 108, _j["pelvis"][1] - 0.35 * 108), (540 - 0.55 * 108, _j["pelvis"][1] + 0.05 * 108), (540, _j["pelvis"][1] + 0.5 * 108),
                (540 + 0.55 * 108, _j["pelvis"][1] + 0.05 * 108), (540 + 0.8 * 108, _j["pelvis"][1] - 0.35 * 108)], 4)
_knee15 = [circle(_j[k], 0.2 * 108) for k in ("l_knee", "r_knee")]
LESSONS["H02-15"] = {
    "summary": "지금까지 배운 뼈 랜드마크를 한 사람 위에 모읍니다. 쇄골, 흉곽 달걀과 늑골궁, 골반 그릇, 무릎뼈를 마네킹 관절 위에 정확한 높이로 놓으면 그 위에 근육을 얹어 어떤 자세도 구조적으로 그릴 수 있습니다.",
    "skill": "전신 마네킹 위에 쇄골·흉곽·늑골궁·골반·무릎 랜드마크를 배치하는 능력",
    "minutes": 40,
    "theory": (
        "### 랜드마크로 전신을 묶는다\n"
        "**순서**: 동세선과 마네킹(H01) → **뼈 랜드마크** → 근육 덩어리 → 윤곽. 근육부터 그리면 위치가 흔들립니다.\n\n"
        "**정면에서 꼭 찾을 랜드마크**\n"
        "- **쇄골 사이 오목한 곳과 쇄골**: 목과 어깨의 경계(H02-01, 04).\n"
        "- **흉곽 달걀과 늑골궁**: 몸통 위 덩어리의 방향(02).\n"
        "- **ASIS와 골반 그릇**: 몸통 아래 덩어리의 방향(03).\n"
        "- **무릎뼈**: 다리의 중간(11, 12).\n"
        "- **복사뼈**: 안쪽 높고 바깥쪽 낮게(13).\n\n"
        "**뼈가 드러나는 곳**: 근육이 얇아 피부 바로 아래 뼈가 보이는 곳(쇄골, 늑골궁, ASIS, 무릎, 정강이, 복사뼈, 팔꿈치 끝)은 체형과 상관없이 위치가 일정합니다. 그래서 랜드마크가 됩니다.\n\n"
        "**근육은 랜드마크 사이에**: 각 근육은 기시와 정지 두 랜드마크 사이에 걸칩니다. 자세가 바뀌면 랜드마크를 먼저 옮기고 근육을 따라 늘이거나 줄입니다(14).\n\n"
        "**실물 연습**: 사진이나 모델을 보고 먼저 랜드마크만 점으로 찍은 다음 근육을 얹습니다. 해부학 책의 도판을 베끼기보다 실제 몸에서 찾는 연습이 실력을 만듭니다.\n\n"
        "**평가 안내**: 가이드 실습은 마네킹 위 랜드마크 배치를 자동 평가합니다. 실물 전신 해부 스터디(독립 실습)는 체크리스트로 점검합니다."
    ),
    "why": "해부학 지식은 조각조각 외우면 쓸 수 없습니다. 랜드마크로 전신을 묶어야 실제 인물 그림에 적용됩니다.",
    "review": "전신 사진 한 장에서 쇄골, 늑골궁, ASIS, 무릎뼈, 복사뼈를 점으로 표시해 마네킹 비율과 비교해 보세요.",
    "steps": [
        ("1단계: 마네킹 위에 쇄골과 흉곽 달걀을 놓습니다.", dp(_P15.mannequin(), GUIDE, 2) + dp(_clav15 + [_rib15], GOOD, 4)),
        ("2단계: 흉곽 아래 늑골궁과 골반 그릇(ASIS에서 치골로)을 긋습니다.", dp(_P15.mannequin(), GUIDE, 2) + dp(_clav15 + [_rib15], INK, 3) + dp([_arch15, _pel15], GOOD, 4)),
        ("3단계: 무릎뼈를 놓아 다리의 중간을 표시합니다.", dp(_P15.mannequin(), GUIDE, 2) + dp(_clav15 + [_rib15, _arch15, _pel15], INK, 3) + dp(_knee15, GOOD, 4) + check_at(1000, 60)),
    ],
    "mistake": ("흔한 실수: 흉곽을 골반까지 길게 내려 허리가 없어지고, 무릎뼈를 다리 중간보다 위에 놓은 예",
                dp(_P15.mannequin(), GUIDE, 2) + dp([egg((540, _j["chest"][1] + 80), 90, 220)] + [circle((_j[k][0], _j[k][1] - 110), 22) for k in ("l_knee", "r_knee")], WRONG, 4) + cross_at(1000, 60)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹 위에 랜드마크를 그으세요: 쇄골 두 개, 흉곽 달걀, 늑골궁 아치, 골반 그릇선(ASIS에서 치골로), 무릎뼈 두 개. " + LINE_NOTE,
        "spec": spec(_clav15 + [_rib15, _arch15, _pel15] + _knee15, _P15.mannequin(), tol=24.0, key_points=[_notch15, _j["l_knee"], _j["r_knee"]]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "전신 사진이나 모델을 보고 해부 스터디 한 장을 그리세요: 마네킹 → 랜드마크 → 주요 근육 덩어리 순서로. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "동세선과 마네킹을 먼저 세웠는가",
            "쇄골·늑골궁·ASIS·무릎뼈·복사뼈 랜드마크를 근육보다 먼저 찾았는가",
            "흉곽과 골반 덩어리의 기울기가 자세와 맞는가",
            "주요 근육(삼각근·대흉근·복직근·대퇴사두근·비복근)이 기시와 정지 사이에 놓였는가",
            "굽힌 관절 쪽 근육은 짧고 두껍게, 반대쪽은 길고 가늘게 그렸는가",
            "자료 사진의 출처와 이용 조건을 기록했는가",
        ]),
    },
    "demo": ["왼쪽 쇄골", "오른쪽 쇄골", "흉곽 달걀", "늑골궁", "골반 그릇선", "왼쪽 무릎뼈", "오른쪽 무릎뼈"],
}


# ---------------------------------------------------------------------------------------------- self-checks
assert _S01.c7()[1] < _S01.notch()[1], "the back of the neck's base (C7) is higher than the pit of the neck"
assert _psis03[1] < _asis03[1] and abs(_asis03[0] - _pubis03[0]) < 30, "PSIS above ASIS; ASIS and pubis nearly on one vertical"
assert _troch11[0] > _fem11[-1][0], "the femur slants inward from the trochanter to the knee"
assert _mi13i[1] < _lo13i[1] and _mal13[1] < 600, "the inner ankle bone is higher than the outer one"
assert _LqB > _LqA and _LhB < _LhA, "bending the knee stretches the quadriceps and shortens the hamstrings"
assert keep_volume(_W14H, _LhA, _LhB) > _W14H > keep_volume(_W14Q, _LqA, _LqB) * 1.0 or keep_volume(_W14Q, _LqA, _LqB) < _W14Q, "shorter bellies are thicker, longer ones thinner"
assert math.dist(*_bB) < math.dist(*_bA) and math.dist(*_tB) > math.dist(*_tA), "a bent elbow shortens the biceps and stretches the triceps"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        for _seg in _lesson[_kind]["spec"].get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
