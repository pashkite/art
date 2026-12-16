"""Authored content for track H05 (머리카락과 의상).

Hair is built on the head construction model of authored_h03 (cranium sphere, hairline, thirds): the
hair volume sits outside the skull by a thickness, splits into a few big masses, and strands flow
from the part. Cloth is built from simple, self-made geometry: tension folds run between two support
points, gravity folds hang as catenaries, compression folds stack as zigzags on a tube, joint folds
radiate from the inside of a bend, a skirt is a cone between two ellipses. Nothing is traced from an
external image. Objective exercises score those construction lines (PRODUCT_SPEC §91); costume design
from life is self-checked. Exercise space 1080x1080, diagram 800x640.
"""

import math

import authored_h03 as H
import figure2d as F
from authored_h03 import R1, check_at, cross_at, dots, dp, rubric, spec
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG

LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(앱이 머리 모형·천 구조에서 계산한 선 기준). 그림의 질감이나 멋은 자동 평가하지 않습니다."


# ---------------------------------------------------------------------------------------------- hair geometry
def arc(c, r, a0, a1, step=10, ry=None):
    ry = r if ry is None else ry
    n = max(2, int(abs(a1 - a0) / step))
    return R1([(c[0] + r * math.cos(math.radians(a0 + (a1 - a0) * i / n)), c[1] + ry * math.sin(math.radians(a0 + (a1 - a0) * i / n)))
               for i in range(n + 1)])


def bez(p0, p1, p2, p3=None, n=16):
    pts = []
    for i in range(n + 1):
        t = i / n
        if p3 is None:
            x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0]
            y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1]
        else:
            x = (1 - t) ** 3 * p0[0] + 3 * (1 - t) ** 2 * t * p1[0] + 3 * (1 - t) * t * t * p2[0] + t ** 3 * p3[0]
            y = (1 - t) ** 3 * p0[1] + 3 * (1 - t) ** 2 * t * p1[1] + 3 * (1 - t) * t * t * p2[1] + t ** 3 * p3[1]
        pts.append((x, y))
    return R1(pts)


class Hair:
    """Hair on a front-facing H.Head: volume outside the skull, part, masses and strand flow."""

    def __init__(self, head, thick=0.14, length=1.2, part=0.25):
        self.h, self.thick, self.length, self.part = head, thick, length, part
        self.c = (head.cx, head.cy)
        self.r = (H.RS + thick) * head.u

    def u(self, v):
        return v * self.h.u

    def skull(self):
        return self.h.sphere()

    def volume(self):
        """Outer silhouette: a dome a little bigger than the skull, falling straight down at the sides to `length`."""
        top = arc(self.c, self.r, 180, 360, 8)
        bottom = self.c[1] + self.u(self.length)
        left = [(self.c[0] - self.r, self.c[1]), (self.c[0] - self.r * 0.97, bottom)]
        right = [(self.c[0] + self.r * 0.97, bottom), (self.c[0] + self.r, self.c[1])]
        return R1(left[::-1] + top[1:-1] + right[::-1])

    def part_point(self):
        return (self.c[0] + self.u(self.part), self.c[1] - self.r * 0.96)

    def hairline(self):
        return self.h.hairline()

    def bangs(self):
        """Fringe as three clumps from the part down to the brow line, each a pointed curved mass."""
        p = self.part_point()
        brow = self.c[1] + self.u(0.05)
        tips = [self.c[0] + self.u(x) for x in (-0.55, -0.05, 0.45)]
        out = []
        for i, tx in enumerate(tips):
            side = -1 if tx < p[0] else 1
            out.append(bez(p, (tx - side * self.u(0.25), self.c[1] - self.u(0.55)), (tx, brow), n=14))
        return out

    def side_mass(self, s):
        top = (self.c[0] + s * self.r * 0.75, self.c[1] - self.r * 0.66)
        bottom = (self.c[0] + s * self.r * 0.82, self.c[1] + self.u(self.length))
        inner = (self.c[0] + s * self.u(0.82), self.c[1] + self.u(self.length) - self.u(0.1))
        return bez(top, (self.c[0] + s * self.r * 1.08, self.c[1] + self.u(0.2)), bottom, n=14) + bez(bottom, inner, inner, n=4)[1:]

    def strands(self, n=5, wave=0.0, wind=0.0, phase=0.0):
        """Flow lines from the part over the dome and down the sides; wave adds S-bends, wind pushes ends sideways."""
        p = self.part_point()
        out = []
        for i in range(n):
            t = (i + 0.5) / n
            s = -1 if t < 0.5 else 1
            spread = abs(t - 0.5) * 2
            # long hair frames the face: every strand comes down outside the cheeks
            x_side = self.c[0] + s * self.r * (0.82 + 0.2 * spread)
            end_y = self.c[1] + self.u(self.length) * (0.75 + 0.25 * (1 - spread))
            pts = []
            for k in range(17):
                v = k / 16
                # dome part: from the part outward along the skull; fall part: down the side
                x = p[0] + (x_side - p[0]) * min(1.0, v * 1.6)
                y = p[1] + (end_y - p[1]) * v
                y = min(y, end_y)
                bulge = math.sin(math.pi * min(1.0, v * 1.6)) * self.u(0.12) * s
                wv = math.sin(v * math.pi * 3 + phase + i) * self.u(wave) * v
                wd = self.u(wind) * v * v
                pts.append((x + bulge + wv + wd, y))
            out.append(R1(pts))
        return out

    def highlight(self, y=-0.45, width=0.12):
        """A broken band of light across the dome (the sheen ring of a sphere), drawn as two zigzag edges."""
        r = self.r
        out = []
        for edge in (0, 1):
            pts = []
            for k in range(13):
                a = math.radians(205 + k * 130 / 12)
                yy = y + edge * width + (0.04 if k % 2 else -0.04)
                pts.append((self.c[0] + r * 0.86 * math.cos(a), self.c[1] + self.u(yy) + (r * 0.2) * (math.sin(a) + 0.8)))
            out.append(R1(pts))
        return out


def coil(start, end, loops=5, r=26.0, n_per=14):
    """A ringlet: a helix along start->end seen from the side (a chain of loops)."""
    dx, dy = end[0] - start[0], end[1] - start[1]
    L = math.hypot(dx, dy)
    ux, uy = dx / L, dy / L
    nx, ny = -uy, ux
    pts = []
    total = loops * n_per
    for i in range(total + 1):
        t = i / total
        a = 2 * math.pi * loops * t
        along = L * t + r * 0.55 * math.sin(a)
        side = r * math.cos(a) * (1 - 0.3 * t)
        pts.append((start[0] + ux * along + nx * side, start[1] + uy * along + ny * side))
    return R1(pts)


def short_cut(h, nape=0.95):
    """Short hair: close to the skull, a soft top and tapered sides that end above the ears."""
    c, u = (h.cx, h.cy), h.u
    r = (H.RS + 0.07) * u
    top = arc(c, r, 195, 345, 8)
    left = bez((c[0] - r * 0.92, c[1] + u * 0.1), (c[0] - r * 1.0, c[1] - u * 0.25), top[0], n=8)
    right = bez(top[-1], (c[0] + r * 1.0, c[1] - u * 0.25), (c[0] + r * 0.92, c[1] + u * 0.1), n=8)
    return R1(left[:-1] + top + right[1:])


# ---------------------------------------------------------------------------------------------- cloth geometry
def catenary(a, b, sag, n=18):
    """A hanging fold between two support points; sag is the drop of the lowest point below the chord."""
    pts = []
    for i in range(n + 1):
        t = i / n
        x = a[0] + (b[0] - a[0]) * t
        # 0 at both supports, `sag` at the middle: the curve hangs down (screen y grows downward)
        y = a[1] + (b[1] - a[1]) * t + sag * (math.cosh(1.2) - math.cosh((t - 0.5) * 2.4)) / (math.cosh(1.2) - 1)
        pts.append((x, y))
    return R1(pts)


def tension_lines(a, b, n=4, spread=60.0):
    """Tension folds: lines that leave one support point, fan out a little and converge on the other."""
    out = []
    mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
    dx, dy = b[0] - a[0], b[1] - a[1]
    L = math.hypot(dx, dy)
    nx, ny = -dy / L, dx / L
    for i in range(n):
        off = (i - (n - 1) / 2) * spread / max(1, n - 1)
        start = (a[0] + nx * off * 0.15, a[1] + ny * off * 0.15)
        end = (b[0] + nx * off * 0.15, b[1] + ny * off * 0.15)
        mid = (mx + nx * off, my + ny * off)
        out.append(bez(start, mid, end, n=14))
    return out


def tube(x0, x1, y_top, y_bot):
    return [R1([(x0, y_top), (x0, y_bot)]), R1([(x1, y_top), (x1, y_bot)])]


def compression(x0, x1, y_top, y_bot, folds=5):
    """Compression folds on a tube pushed together: stacked zigzag rings, alternating direction."""
    out = []
    h = (y_bot - y_top) / folds
    for i in range(folds):
        y = y_top + h * (i + 0.5)
        tilt = h * 0.35 * (1 if i % 2 else -1)
        out.append(R1([(x0, y - tilt), ((x0 + x1) / 2, y + h * 0.28), (x1, y + tilt)]))
    return out


def bent_arm(shoulder, upper, fore, bend_deg, width=46.0):
    """A sleeve over a bent arm: centre line shoulder-elbow-wrist and both outlines."""
    elbow = (shoulder[0] + upper, shoulder[1] + upper * 0.15)
    a = math.radians(-bend_deg)
    wrist = (elbow[0] + fore * math.cos(a), elbow[1] + fore * math.sin(a))
    return shoulder, elbow, wrist


def joint_folds(elbow, inner_dir_deg, n=4, length=90.0, spread=70.0):
    """Folds radiating from the inside of a bend (elbow pit, back of the knee), opening outward."""
    out = []
    for i in range(n):
        ang = math.radians(inner_dir_deg + (i - (n - 1) / 2) * spread / max(1, n - 1))
        start = (elbow[0] + 10 * math.cos(ang), elbow[1] + 10 * math.sin(ang))
        end = (elbow[0] + length * math.cos(ang), elbow[1] + length * math.sin(ang))
        mid = ((start[0] + end[0]) / 2 + 8 * math.sin(ang), (start[1] + end[1]) / 2 - 8 * math.cos(ang))
        out.append(bez(start, mid, end, n=8))
    return out


def skirt(waist_c, waist_rx, hem_y, hem_rx, folds=5, ry_ratio=0.18, flare=1.0):
    """A skirt as a cone: waist ellipse, a hem that waves in and out (folds), and fold lines from waist to hem."""
    wc = waist_c
    waist = arc(wc, waist_rx, 0, 360, 15, ry=waist_rx * ry_ratio)
    hem = []
    n = 36
    for i in range(n + 1):
        a = math.radians(i * 180 / n)  # front half of the hem only
        wob = 1 + 0.07 * flare * math.sin(a * folds * 2)
        hem.append((wc[0] + hem_rx * wob * math.cos(a), hem_y + hem_rx * ry_ratio * wob * math.sin(a)))
    hem = R1(hem)
    lines = []
    for i in range(folds):
        a = math.radians(180 * (i + 0.5) / folds)
        top = (wc[0] + waist_rx * 0.9 * math.cos(a), wc[1] + waist_rx * ry_ratio * math.sin(a))
        bottom = (wc[0] + hem_rx * 0.95 * math.cos(a), hem_y + hem_rx * ry_ratio * math.sin(a))
        lines.append(R1([top, ((top[0] + bottom[0]) / 2, (top[1] + bottom[1]) / 2 + 6), bottom]))
    sides = [R1([(wc[0] - waist_rx, wc[1]), (wc[0] - hem_rx, hem_y)]), R1([(wc[0] + waist_rx, wc[1]), (wc[0] + hem_rx, hem_y)])]
    return waist, hem, lines, sides


def thick_folds(a, b, n=2, sag=120.0, thickness=36.0):
    """Thick cloth (leather, wool coat): few, wide, round folds nested under one another; each fold is a
    tube drawn with two edges, so its thickness shows."""
    out = []
    for i in range(n):
        depth = sag * (0.75 + 0.6 * i)
        top = catenary(a, b, depth)
        bot = catenary((a[0] + 14, a[1] + thickness * 0.35), (b[0] - 14, b[1] + thickness * 0.35), depth + thickness)
        out += [top, bot]
    return out


def thin_folds(a, b, n=6, sag=120.0):
    return [catenary((a[0], a[1] + i * 12), (b[0], b[1] + i * 12), sag * (0.6 + 0.08 * i)) for i in range(n)]


LESSONS = {}

# ============================================================================================= H05-01 두상과 헤어라인
_h01 = H.Head(540, 470, 140)
_hair01 = Hair(_h01, thick=0.16, length=0.4)
_i01 = H.Head(540, 470, 135, yaw=-30, pitch=6)
_volume_i01 = arc((_i01.cx, _i01.cy), (H.RS + 0.16) * _i01.u, 185, 355, 8)
LESSONS["H05-01"] = {
    "summary": "머리카락은 두개골 위에 두께를 가진 층으로 얹힙니다. 먼저 두상(공)을 그리고, 이마의 헤어라인과 두개골 밖으로 띄운 머리 부피선을 잡습니다.",
    "skill": "두상 위에 헤어라인과 머리카락 부피를 두께에 맞게 올리는 능력",
    "minutes": 20,
    "theory": (
        "### 머리카락은 두개골 위의 두꺼운 모자\n"
        "머리카락을 그릴 때 가장 흔한 실수는 **두개골을 잊는 것**입니다. 머리카락이 아무리 풍성해도 그 아래에는 H03의 공(두개골)이 있습니다.\n\n"
        "**1. 두상 먼저**: 얼굴 구조(H03-01)대로 공과 턱을 그립니다. 머리카락 때문에 보이지 않을 부분도 그립니다.\n\n"
        "**2. 헤어라인**: 머리카락이 시작되는 이마의 경계선입니다. 정면에서는 이마 위를 **둥글게 감고**, 관자놀이에서 아래로 내려가 귀 앞까지 이어집니다. 가운데가 조금 내려온 M자 모양도 흔합니다.\n\n"
        "**3. 부피(두께)**: 머리카락은 두피에서 **바깥으로 떠** 있습니다. 공보다 조금 큰 선으로 두개골 위를 감싸세요. 짧고 눌린 머리는 얇게, 풍성한 머리는 두껍게 띄웁니다.\n\n"
        "**4. 정수리와 가르마**: 머리카락이 퍼져 나오는 출발점입니다. 정수리(뒤)와 가르마(앞) 위치를 정하면 머리카락 흐름의 방향이 정해집니다.\n\n"
        "**점검**: 머리카락을 지우면 두개골이 정상 크기인가? 머리 위가 납작하게 눌려 보이지 않는가?"
    ),
    "why": "두상이 맞아야 어떤 헤어스타일을 얹어도 머리가 작거나 찌그러져 보이지 않습니다.",
    "review": "인물 사진 세 장에서 머리카락 윤곽 안쪽에 두개골 공을 그려 넣고, 머리카락 두께가 어디가 두꺼운지 적어 보세요.",
    "steps": [
        ("1단계: 얼굴 구조대로 두개골 공과 턱을 그립니다.", dp([_h01.sphere(), _h01.jaw_both()], GOOD, 4)),
        ("2단계: 이마를 둥글게 감는 헤어라인을 긋습니다.", dp([_h01.sphere(), _h01.jaw_both()], GUIDE, 2) + dp([_hair01.hairline()], GOOD, 4)),
        ("3단계: 두개골 밖으로 두께만큼 띄운 머리 부피선을 그립니다.",
         dp([_h01.sphere(), _h01.jaw_both(), _hair01.hairline()], GUIDE, 2) + dp([arc((_h01.cx, _h01.cy), _hair01.r, 180, 360, 8)], GOOD, 4)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 머리카락 윤곽을 두개골 안쪽에 그려 머리 위가 깎여 나간 듯 작아진 예",
                dp([_h01.sphere(), _h01.jaw_both()], GUIDE, 2) + dp([arc((_h01.cx, _h01.cy + 40), _h01.u * 1.0, 190, 350, 8)], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 두상 위에 헤어라인(이마를 감는 선)과 머리 부피선(두개골보다 조금 큰 윗부분 호)을 그으세요. " + LINE_NOTE,
        "spec": spec([_hair01.hairline(), arc((_h01.cx, _h01.cy), _hair01.r, 180, 360, 8)], [_h01.sphere(), _h01.jaw_both()], tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돌고 살짝 고개를 든 두상에 헤어라인과 머리 부피선을 그리세요. " + LINE_NOTE,
        "spec": spec([_i01.hairline(), _volume_i01], [_i01.sphere(), _i01.jaw_both()], tol=26.0),
    },
    "demo": ["헤어라인", "머리 부피선"],
}

# ============================================================================================= H05-02 머리카락 큰 덩어리
_h02 = H.Head(540, 420, 135)
_hair02 = Hair(_h02, thick=0.2, length=1.6, part=0.28)
_i02h = H.Head(540, 420, 130)
_hair02i = Hair(_i02h, thick=0.24, length=1.0, part=-0.3)
_masses = lambda hr: hr.bangs() + [hr.side_mass(-1), hr.side_mass(1)]  # noqa: E731
LESSONS["H05-02"] = {
    "summary": "머리카락은 가닥이 아니라 몇 개의 큰 덩어리로 먼저 봅니다. 앞머리, 옆머리 양쪽, 뒷머리로 나누고 각 덩어리가 가르마에서 어디로 흐르는지 잡습니다.",
    "skill": "머리카락을 앞머리·옆머리·뒷머리 큰 덩어리로 나눠 흐름을 잡는 능력",
    "minutes": 20,
    "theory": (
        "### 가닥이 아니라 덩어리\n"
        "머리카락 수만 가닥을 하나씩 그릴 수는 없습니다. 실제로 머리카락은 **뭉쳐서 덩어리**로 움직입니다. 그래서 큰 덩어리 → 작은 덩어리 → 가닥 순서로 그립니다.\n\n"
        "**큰 덩어리 나누기**\n"
        "- **앞머리**: 가르마에서 이마로 내려오는 덩어리. 2~4개의 뾰족한 다발로 나눕니다.\n"
        "- **옆머리**: 관자놀이에서 귀 옆으로 떨어지는 양쪽 덩어리. 머리 옆면(H03)을 감싸고 내려옵니다.\n"
        "- **뒷머리**: 정수리에서 뒤로 넘어가 목 뒤로 떨어지는 덩어리. 정면에서는 옆머리 뒤로 조금 보입니다.\n\n"
        "**흐름의 출발점**: 모든 덩어리는 **가르마와 정수리**에서 시작합니다. 덩어리 윗부분은 두상을 따라 둥글게 휘고, 아랫부분은 중력으로 떨어집니다.\n\n"
        "**크기 차이**: 덩어리 크기를 일부러 다르게 합니다. 같은 크기 다발이 나란히 있으면 빗처럼 단조롭습니다. 큰 다발 사이에 작은 다발을 끼우면 자연스럽습니다.\n\n"
        "**점검**: 눈을 가늘게 뜨고 봤을 때 덩어리 서너 개로 읽히는가?"
    ),
    "why": "덩어리가 잡혀야 명암(H05-07)과 움직임(H05-06)을 덩어리 단위로 올릴 수 있습니다. 가닥부터 그리면 머리가 지저분해집니다.",
    "review": "헤어스타일 사진 다섯 장에서 머리카락을 큰 덩어리 3~5개로만 나눠 윤곽을 그려 보세요.",
    "steps": [
        ("1단계: 가르마 위치를 정하고, 두상보다 두꺼운 전체 머리 부피를 그립니다.",
         dp([_h02.sphere(), _h02.jaw_both()], GUIDE, 2) + dp([_hair02.volume()], GOOD, 3) + dots([_hair02.part_point()])),
        ("2단계: 가르마에서 이마로 내려오는 앞머리 다발 세 개를 그립니다. 크기를 다르게 합니다.",
         dp([_h02.sphere(), _hair02.volume()], GUIDE, 2) + dp(_hair02.bangs(), GOOD, 4)),
        ("3단계: 머리 옆면을 감싸고 떨어지는 옆머리 덩어리 양쪽을 더합니다.",
         dp([_h02.sphere(), _hair02.volume()], GUIDE, 2) + dp(_hair02.bangs(), INK, 3) + dp([_hair02.side_mass(-1), _hair02.side_mass(1)], GOOD, 4)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 머리카락을 같은 굵기의 가는 선 여러 개로만 채워 덩어리가 없고 빗자루처럼 보이는 예",
                dp([_h02.sphere(), _h02.jaw_both()], GUIDE, 2)
                + dp([[(_h02.cx - 160 + i * 32, 270), (_h02.cx - 160 + i * 32, 560)] for i in range(11)], WRONG, 2) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 머리 부피 안에 앞머리 다발 세 개(가르마에서 이마로)와 양쪽 옆머리 덩어리를 그으세요. 표시된 점은 가르마입니다. " + LINE_NOTE,
        "spec": spec(_masses(_hair02), [_h02.sphere(), _h02.jaw_both(), _hair02.volume()], tol=26.0, key_points=[_hair02.part_point()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 가르마가 왼쪽에 있고 어깨 위 길이인 머리의 앞머리 다발 세 개와 옆머리 덩어리 두 개를 그리세요. " + LINE_NOTE,
        "spec": spec(_masses(_hair02i), [_i02h.sphere(), _i02h.jaw_both(), _hair02i.volume()], tol=28.0),
    },
    "demo": ["앞머리 다발 1", "앞머리 다발 2", "앞머리 다발 3", "왼쪽 옆머리", "오른쪽 옆머리"],
}

# ============================================================================================= H05-03 직모
_h03 = H.Head(540, 330, 120)
_hair03 = Hair(_h03, thick=0.15, length=4.4, part=0.0)
_i03h = H.Head(540, 330, 115)
_hair03i = Hair(_i03h, thick=0.15, length=3.8, part=0.3)
LESSONS["H05-03"] = {
    "summary": "직모는 가르마에서 두상을 따라 둥글게 넘어간 뒤 거의 곧게 떨어집니다. 흐름선은 서로 나란하고, 끝은 다발별로 모여 가늘어집니다.",
    "skill": "직모의 흐름을 두상 위 곡선과 곧은 낙하선으로 나란히 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 직모 — 둥글게 넘어가 곧게 떨어진다\n"
        "곧은 머리카락은 두 구간으로 나뉩니다.\n\n"
        "**1. 두상 구간**: 가르마에서 출발해 **두상을 따라 둥글게** 넘어갑니다. 공 위를 지나므로 곡선입니다.\n\n"
        "**2. 낙하 구간**: 두상을 벗어나면 중력으로 **거의 곧게** 떨어집니다. 어깨나 등에 닿으면 그 면을 따라 꺾입니다.\n\n"
        "**흐름선은 나란히**: 가닥들은 서로 **엇갈리지 않고 나란히** 흐릅니다. 몇 가닥이 엇갈려도 큰 흐름은 같은 방향이어야 정돈된 직모로 보입니다.\n\n"
        "**끝 처리**: 직모 끝은 다발별로 **모여 뾰족하게** 끝납니다. 끝을 모두 같은 높이로 자르면 가발처럼 보이므로 다발마다 길이를 조금씩 다르게 합니다.\n\n"
        "**선의 강약**: 두상 위(빛을 받는 곳)는 선을 가늘고 적게, 귀 아래·목 뒤(그늘)는 진하고 촘촘하게 넣으면 입체가 생깁니다.\n\n"
        "**점검**: 흐름선이 가르마에서 시작하는가? 두상 위에서 휘고 그 아래에서 곧은가?"
    ),
    "why": "직모는 가장 흔한 헤어스타일이고, 흐름선이 조금만 엇나가도 지저분해 보입니다. 나란한 흐름을 익히면 다른 머리 모양도 정돈해 그릴 수 있습니다.",
    "review": "긴 직모 사진 세 장에서 가르마부터 끝까지 흐름선 다섯 개만 그어, 휘는 구간과 곧은 구간을 표시해 보세요.",
    "steps": [
        ("1단계: 가르마에서 두상을 따라 둥글게 넘어가는 흐름의 시작을 봅니다.",
         dp([_h03.sphere(), _h03.jaw_both(), _hair03.volume()], GUIDE, 2) + dp([pl[:7] for pl in _hair03.strands(5)], GOOD, 4)),
        ("2단계: 두상을 벗어나면 흐름선을 곧게 아래로 이어 나란히 떨어뜨립니다.",
         dp([_h03.sphere(), _hair03.volume()], GUIDE, 2) + dp(_hair03.strands(5), GOOD, 4)),
        ("3단계: 다발 끝을 길이가 다르게 모아 가늘게 끝냅니다.",
         dp([_h03.sphere(), _hair03.volume()], GUIDE, 2) + dp(_hair03.strands(5), INK, 3)
         + dots([pl[-1] for pl in _hair03.strands(5)]) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 흐름선이 서로 엇갈리고 두상 위에서도 곧게 그어 머리 위가 납작하고 엉킨 예",
                dp([_h03.sphere(), _hair03.volume()], GUIDE, 2)
                + dp([[(420, 200), (600, 800)], [(640, 200), (450, 800)], [(500, 210), (520, 790)], [(580, 210), (680, 760)]], WRONG, 3)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "가운데 가르마의 긴 직모입니다. 가르마(표시된 점)에서 두상을 따라 넘어가 곧게 떨어지는 흐름선 다섯 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_hair03.strands(5), [_h03.sphere(), _h03.jaw_both(), _hair03.volume()], tol=28.0, key_points=[_hair03.part_point()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 가르마가 오른쪽에 있는 긴 직모의 흐름선 다섯 개를 그리세요. " + LINE_NOTE,
        "spec": spec(_hair03i.strands(5), [_i03h.sphere(), _i03h.jaw_both(), _hair03i.volume()], tol=30.0),
    },
    "demo": ["흐름선 1", "흐름선 2", "흐름선 3", "흐름선 4", "흐름선 5"],
}

# ============================================================================================= H05-04 곱슬머리
_c04 = [coil((330 + i * 200, 280), (310 + i * 200, 800), loops=5, r=52) for i in range(3)]
_c04i = [coil((300 + i * 230, 240), (330 + i * 230, 860), loops=6, r=62) for i in range(3)]
LESSONS["H05-04"] = {
    "summary": "곱슬머리는 가닥이 용수철(나선)처럼 감겨 있습니다. 나선을 옆에서 보면 고리가 이어진 사슬이 되고, 고리 크기와 간격으로 곱슬의 정도를 나타냅니다.",
    "skill": "곱슬머리 다발을 나선 고리의 연속으로 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 곱슬 = 용수철\n"
        "곱슬머리 한 다발은 **용수철(나선)**입니다. 이것을 옆에서 보면 **고리가 이어진 사슬**처럼 보입니다.\n\n"
        "**나선 그리기**\n"
        "- 다발의 **중심선**(흐름 방향)을 먼저 긋습니다.\n"
        "- 중심선을 따라 고리를 감습니다. 고리의 앞쪽(우리 쪽)은 진하게, 뒤로 돌아가는 쪽은 가늘게 그리면 나선이 입체로 보입니다.\n"
        "- 아래로 갈수록 무게 때문에 고리가 **늘어나고 작아집니다**.\n\n"
        "**곱슬의 종류**\n"
        "- **웨이브**: 고리 없이 S자로 크게 출렁임(H05-06의 파동).\n"
        "- **컬**: 고리가 크고 느슨함.\n"
        "- **코일(강한 곱슬)**: 고리가 작고 촘촘함. 전체 부피가 크게 부풀어 덩어리 윤곽이 구름처럼 둥글어집니다.\n\n"
        "**덩어리 먼저**: 곱슬도 H05-02처럼 큰 덩어리를 먼저 잡습니다. 모든 고리를 그리지 말고 **덩어리 가장자리와 빛을 받는 곳**에만 고리를 그리고, 안쪽은 어둡게 묶습니다."
    ),
    "why": "곱슬머리는 질감 표현의 대표 과제입니다. 나선 구조를 알면 리본, 전화선, 덩굴처럼 감긴 형태도 그릴 수 있습니다.",
    "review": "볼펜 스프링이나 리본을 감아 옆에서 보고, 고리가 겹치는 순서를 관찰해 세 번 그려 보세요.",
    "steps": [
        ("1단계: 다발의 흐름을 정하는 중심선을 긋습니다.",
         dp([[(330 + i * 200, 280), (310 + i * 200, 800)] for i in range(3)], GOOD, 3, dashed=True)),
        ("2단계: 중심선을 따라 고리를 감아 나선 다발을 만듭니다.",
         dp([[(330 + i * 200, 280), (310 + i * 200, 800)] for i in range(3)], GUIDE, 2) + dp([_c04[0]], GOOD, 4)),
        ("3단계: 나머지 다발도 감고, 아래로 갈수록 고리를 작게 합니다.", dp(_c04, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 곱슬을 지그재그 선으로만 그려 나선의 입체감 없이 번개처럼 보이는 예",
                dp([R1([(330 + i * 200 + (45 if k % 2 else -45), 280 + k * 52) for k in range(11)]) for i in range(3)], WRONG, 3)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 점선 중심선을 따라 곱슬 다발 세 개를 고리가 이어지는 나선으로 그으세요. " + LINE_NOTE,
        "spec": spec(_c04, [[(330 + i * 200, 280), (310 + i * 200, 800)] for i in range(3)], tol=30.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 길고 고리가 큰 컬 다발 세 개를 그리세요. 회색은 다발 위치입니다. " + LINE_NOTE,
        "spec": spec(_c04i, [[(300 + i * 230, 240), (330 + i * 230, 860)] for i in range(3)], tol=32.0),
    },
    "demo": ["곱슬 다발 1", "곱슬 다발 2", "곱슬 다발 3"],
}

# ============================================================================================= H05-05 짧은 머리
_h05 = H.Head(540, 470, 145)
_i05 = H.Head(540, 480, 135)
LESSONS["H05-05"] = {
    "summary": "짧은 머리는 두개골 모양이 그대로 드러납니다. 두상에 바짝 붙은 얇은 층으로 그리고, 옆과 뒤는 짧게 깎여 귀 위에서 끝납니다.",
    "skill": "짧은 머리를 두상에 붙은 얇은 층과 정돈된 경계로 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 짧은 머리 — 두상이 곧 모양\n"
        "머리가 짧을수록 **두개골 모양이 그대로 보입니다**. 그래서 두상(H05-01)이 틀리면 바로 드러납니다.\n\n"
        "**얇은 층**: 두께를 아주 얇게, 두개골에서 조금만 띄웁니다. 정수리에 약간의 부피, 옆과 뒤는 거의 두피에 붙습니다.\n\n"
        "**경계(라인)**\n"
        "- 이마의 헤어라인과 관자놀이의 각.\n"
        "- **귀 위**에서 끝나는 옆선(구레나룻).\n"
        "- 목덜미에서 짧게 정리되는 뒷선.\n\n"
        "**결의 방향**: 짧은 머리도 정수리에서 사방으로 퍼지는 결이 있습니다. 짧은 획을 그 방향으로 몇 개만 넣습니다.\n\n"
        "**명암**: 짧은 머리는 머리 위가 밝고 옆이 어두운 **공의 명암**(F05)을 그대로 따릅니다.\n\n"
        "**점검**: 머리카락을 지운 두상과 윤곽이 거의 같은가? 옆머리가 귀 위에서 끝나는가?"
    ),
    "why": "짧은 머리는 남성 캐릭터, 운동선수, 군인 등 많은 인물의 기본입니다. 두상을 정확히 보여 주는 연습이 됩니다.",
    "review": "짧은 머리 인물 사진에서 머리카락 윤곽과 두개골 윤곽이 얼마나 떨어져 있는지 위·옆·뒤에서 비교해 보세요.",
    "steps": [
        ("1단계: 두상 위에 아주 얇게 띄운 머리 윤곽을 그립니다.",
         dp([_h05.sphere(), _h05.jaw_both()], GUIDE, 2) + dp([short_cut(_h05)], GOOD, 4)),
        ("2단계: 이마 헤어라인과 귀 앞의 구레나룻으로 경계를 정합니다.",
         dp([_h05.sphere(), _h05.jaw_both(), short_cut(_h05)], GUIDE, 2) + dp([_h05.hairline()], GOOD, 4)
         + dp([_h05.ear(-1), _h05.ear(1)], INK, 2)),
        ("3단계: 정수리에서 퍼지는 짧은 결을 몇 개만 넣습니다.",
         dp([_h05.sphere(), _h05.jaw_both(), short_cut(_h05), _h05.hairline()], GUIDE, 2)
         + dp([R1([(_h05.cx + x * 0.5, _h05.cy - 150), (_h05.cx + x, _h05.cy - 120)]) for x in (-90, -40, 20, 70)], GOOD, 3)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 짧은 머리를 두상에서 크게 띄워 헬멧을 쓴 것처럼 보이는 예",
                dp([_h05.sphere(), _h05.jaw_both()], GUIDE, 2) + dp([arc((_h05.cx, _h05.cy), _h05.u * 1.5, 170, 370, 10)], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 두상에 짧은 머리 윤곽(두상에 바짝 붙어 귀 위에서 끝나는 선)과 헤어라인을 그으세요. " + LINE_NOTE,
        "spec": spec([short_cut(_h05), _h05.hairline()], [_h05.sphere(), _h05.jaw_both(), _h05.ear(-1), _h05.ear(1)], tol=22.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 조금 작은 두상에 짧은 머리 윤곽과 헤어라인을 그리세요. " + LINE_NOTE,
        "spec": spec([short_cut(_i05), _i05.hairline()], [_i05.sphere(), _i05.jaw_both()], tol=24.0),
    },
    "demo": ["짧은 머리 윤곽", "헤어라인"],
}

# ============================================================================================= H05-06 긴 머리와 움직임
_h06 = H.Head(480, 300, 115)
_hair06 = Hair(_h06, thick=0.18, length=4.2, part=0.1)
_wind06 = _hair06.strands(5, wave=0.18, wind=2.2)
_i06h = H.Head(580, 300, 115)
_hair06i = Hair(_i06h, thick=0.18, length=4.0, part=-0.1)
_wind06i = _hair06i.strands(5, wave=0.22, wind=-2.4, phase=1.0)
LESSONS["H05-06"] = {
    "summary": "긴 머리는 움직임을 가장 잘 보여 줍니다. 바람이나 몸의 움직임 방향으로 끝이 휘고, 흐름선이 S자 파동을 이루며, 뿌리 쪽보다 끝이 더 크게 움직입니다.",
    "skill": "바람과 움직임에 따라 긴 머리 흐름선을 S자 파동으로 휘게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 움직이는 긴 머리\n"
        "긴 머리는 **천처럼** 움직입니다. 두 가지 힘을 생각합니다.\n\n"
        "**1. 고정점과 자유 끝**: 뿌리(두상)는 고정, 끝은 자유입니다. 그래서 **끝으로 갈수록 크게** 움직입니다. 뿌리 근처는 두상을 따라가고, 어깨 아래부터 바람을 탑니다.\n\n"
        "**2. 파동**: 움직이는 머리는 채찍처럼 **S자 파동**을 그립니다. 파동은 뿌리에서 끝으로 전달되므로, 끝이 한 박자 늦게 따라옵니다.\n\n"
        "**바람 방향**: 모든 다발이 대체로 **같은 방향**으로 휘어야 바람이 하나로 느껴집니다. 몇 다발만 반대로 휘거나 흩날리게 하면 생동감이 생깁니다.\n\n"
        "**몸의 움직임**: 고개를 홱 돌리면 머리카락은 **반대 방향**으로 남았다가 따라옵니다(관성). 달리면 뒤로 날립니다.\n\n"
        "**흐름선 먼저**: 큰 S자 흐름선 3~5개를 먼저 긋고, 그 사이에 덩어리와 가닥을 채웁니다."
    ),
    "why": "흩날리는 머리카락은 캐릭터 일러스트에서 감정과 장면의 분위기를 가장 쉽게 살리는 장치입니다.",
    "review": "바람에 날리는 머리 사진 세 장에서 S자 흐름선만 따라 그리고, 바람이 어느 쪽에서 오는지 화살표로 표시해 보세요.",
    "steps": [
        ("1단계: 뿌리는 두상을 따라 고정하고, 바람 방향(오른쪽)을 정합니다.",
         dp([_h06.sphere(), _h06.jaw_both(), _hair06.volume()], GUIDE, 2) + [{"shape": "ARROW", **{k: v for k, v in zip(("x1", "y1", "x2", "y2"), (*H.D((150, 900)), *H.D((420, 900))))}, "color": ACCENT}]),
        ("2단계: 끝으로 갈수록 바람 쪽으로 크게 휘는 S자 흐름선을 긋습니다.",
         dp([_h06.sphere(), _h06.jaw_both()], GUIDE, 2) + dp(_wind06, GOOD, 4)),
        ("3단계: 흐름선 끝을 흩어 다발 끝을 정리합니다. 뿌리 근처는 거의 움직이지 않습니다.",
         dp([_h06.sphere(), _h06.jaw_both()], GUIDE, 2) + dp(_wind06, INK, 3) + dots([pl[-1] for pl in _wind06]) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 바람이 부는데 뿌리부터 끝까지 같은 각도로 기울인 곧은 선으로 그려 머리가 판자처럼 굳은 예",
                dp([_h06.sphere(), _h06.jaw_both()], GUIDE, 2)
                + dp([[(420 + i * 30, 220), (720 + i * 30, 820)] for i in range(5)], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "바람이 왼쪽에서 오른쪽으로 붑니다. 가르마(표시된 점)에서 출발해 끝으로 갈수록 오른쪽으로 크게 휘는 흐름선 다섯 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_wind06, [_h06.sphere(), _h06.jaw_both()], tol=32.0, key_points=[_hair06.part_point()]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 바람이 오른쪽에서 왼쪽으로 부는 긴 머리의 흐름선 다섯 개를 그리세요. " + LINE_NOTE,
        "spec": spec(_wind06i, [_i06h.sphere(), _i06h.jaw_both()], tol=34.0),
    },
    "demo": ["흐름선 1", "흐름선 2", "흐름선 3", "흐름선 4", "흐름선 5"],
}

# ============================================================================================= H05-07 머리카락 빛과 그림자
_h07 = H.Head(540, 460, 145)
_hair07 = Hair(_h07, thick=0.2, length=1.4)
_hl07 = _hair07.highlight(-0.55, 0.14)
_i07h = H.Head(540, 470, 135)
_hair07i = Hair(_i07h, thick=0.22, length=1.3)
_hl07i = _hair07i.highlight(-0.35, 0.16)
LESSONS["H05-07"] = {
    "summary": "머리카락은 두상이라는 공 위에서 빛을 받으므로, 공의 명암을 따르면서 결을 가로지르는 띠 모양의 하이라이트(광택 고리)가 생깁니다. 하이라이트는 매끈한 띠가 아니라 다발마다 끊긴 지그재그입니다.",
    "skill": "두상의 명암 위에 결을 가로지르는 끊긴 하이라이트 띠를 올리는 능력",
    "minutes": 25,
    "theory": (
        "### 머리카락의 빛 — 공 + 광택 띠\n"
        "머리카락 명암은 두 겹입니다.\n\n"
        "**1. 큰 명암(공)**: 머리 전체는 두상이라는 **공**입니다. F05의 공 명암대로 빛 쪽은 밝고, 반대쪽과 목덜미는 어둡습니다. 덩어리(H05-02) 사이의 깊은 곳은 가장 어둡습니다.\n\n"
        "**2. 광택 띠(하이라이트)**: 머리카락 한 가닥 한 가닥이 빛을 반사해, 두상을 **가로로 감는 띠**가 생깁니다. 이 띠는 결(흐름) 방향과 **수직**입니다.\n\n"
        "**띠의 모양**\n"
        "- 공 위의 위선처럼 **휜 띠**입니다(머리의 방향을 따라 휨).\n"
        "- 다발마다 높낮이가 달라 **지그재그로 끊깁니다**. 매끈한 고리로 그리면 플라스틱 헬멧처럼 보입니다.\n"
        "- 띠 위아래 경계는 결 방향으로 짧은 획을 넣어 부드럽게 녹입니다.\n\n"
        "**머리 색에 따라**: 검은 머리는 띠가 좁고 밝기 대비가 강하며, 밝은 머리는 띠가 넓고 대비가 약합니다.\n\n"
        "**점검**: 하이라이트가 결과 수직인가? 다발마다 끊겨 있는가?"
    ),
    "why": "광택 띠 하나로 머리카락이 윤기 있고 둥근 입체로 보입니다. 애니메이션·일러스트 채색에서 가장 많이 쓰는 표현입니다.",
    "review": "검은 머리와 밝은 머리 사진에서 하이라이트 띠의 폭과 위치를 비교하고, 띠가 결과 수직인지 확인해 보세요.",
    "steps": [
        ("1단계: 머리 전체를 공으로 보고 빛 방향(왼쪽 위)과 어두운 쪽을 정합니다.",
         dp([_h07.sphere(), _hair07.volume()], GUIDE, 2) + dp([arc((_h07.cx, _h07.cy), _hair07.r * 0.98, 300, 400, 8)], INK, 4)),
        ("2단계: 결과 수직으로 두상을 감는 하이라이트 띠의 위아래 경계를 그립니다.",
         dp([_h07.sphere(), _hair07.volume()], GUIDE, 2) + dp(_hl07, GOOD, 4)),
        ("3단계: 띠를 다발마다 지그재그로 끊어 매끈한 고리가 되지 않게 합니다.",
         dp([_h07.sphere(), _hair07.volume()] + _hair07.strands(5), GUIDE, 2) + dp(_hl07, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 하이라이트를 매끈한 하얀 고리 하나로 그려 머리가 플라스틱 헬멧처럼 보이는 예",
                dp([_h07.sphere(), _hair07.volume()], GUIDE, 2) + dp([arc((_h07.cx, _h07.cy + 20), _hair07.r * 0.8, 200, 340, 8, ry=_hair07.r * 0.5)], WRONG, 5)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 머리 위에 두상을 가로로 감는 하이라이트 띠의 위 경계와 아래 경계를 지그재그로 그으세요. " + LINE_NOTE,
        "spec": spec(_hl07, [_h07.sphere(), _hair07.volume()], tol=28.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 조금 더 낮은 위치에 폭이 넓은 하이라이트 띠(밝은 머리)를 지그재그 두 선으로 그리세요. " + LINE_NOTE,
        "spec": spec(_hl07i, [_i07h.sphere(), _hair07i.volume()], tol=30.0),
    },
    "demo": ["띠 위 경계", "띠 아래 경계"],
}

# ============================================================================================= H05-08 천의 장력
_a08, _b08 = (240, 300), (840, 760)
_t08 = tension_lines(_a08, _b08, 4, 140)
_a08i, _b08i = (220, 760), (860, 280)
_t08i = tension_lines(_a08i, _b08i, 5, 180)
LESSONS["H05-08"] = {
    "summary": "천이 두 지점 사이에서 당겨지면, 그 두 지점을 잇는 방향으로 긴 주름이 생깁니다. 주름은 당기는 점에서 시작해 조금 퍼졌다가 반대쪽 점으로 모입니다.",
    "skill": "당기는 두 지점을 찾아 그 사이에 장력 주름을 놓는 능력",
    "minutes": 20,
    "theory": (
        "### 장력 주름 — 당기는 두 점 사이\n"
        "옷 주름은 아무 데나 생기지 않습니다. 대부분 **천을 붙잡는 점(지지점)**과 **당기는 힘**에서 생깁니다.\n\n"
        "**지지점**: 천이 몸이나 다른 것에 걸리거나 눌린 곳. 어깨, 팔꿈치, 무릎, 가슴, 엉덩이, 손으로 잡은 곳이 대표적입니다.\n\n"
        "**장력 주름**\n"
        "- 두 지지점 사이가 당겨지면 그 **두 점을 잇는 방향**으로 길고 팽팽한 주름이 생깁니다.\n"
        "- 주름은 한 점에서 시작해 **살짝 퍼졌다가** 반대 점으로 **모입니다**(방추형).\n"
        "- 팽팽할수록 주름이 **곧고 날카롭습니다**. 느슨해지면 곡선이 되고 중력 주름(H05-09)으로 바뀝니다.\n\n"
        "**예**: 팔을 들면 겨드랑이에서 허리 반대쪽으로, 앉으면 무릎에서 엉덩이로, 걸으면 앞 무릎에서 뒤 허리로 장력 주름이 생깁니다.\n\n"
        "**순서**: 주름을 그리기 전에 **지지점 두 곳에 점을 찍고** 그 사이에 주름을 놓습니다. 지지점이 없는 주름은 이유가 없어 보입니다."
    ),
    "why": "주름의 원인을 알면 옷이 몸의 움직임을 설명해 줍니다. 장력 주름은 몸의 자세를 가장 분명하게 보여 주는 주름입니다.",
    "review": "셔츠를 입고 팔을 여러 방향으로 들어 거울로 보며, 주름이 어느 두 점 사이에 생기는지 점과 선으로 기록해 보세요.",
    "steps": [
        ("1단계: 천을 붙잡고 당기는 두 지지점을 찾습니다.", dots([_a08, _b08], ACCENT, 12)),
        ("2단계: 한 점에서 출발해 살짝 퍼지며 반대 점으로 모이는 주름 하나를 긋습니다.", dots([_a08, _b08], ACCENT, 10) + dp([_t08[1]], GOOD, 4)),
        ("3단계: 같은 방향으로 주름을 더해 방추형 다발을 완성합니다.", dots([_a08, _b08], ACCENT, 10) + dp(_t08, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 지지점과 상관없이 가로 주름을 그어 천이 왜 구겨졌는지 알 수 없는 예",
                dots([_a08, _b08], ACCENT, 10) + dp([[(300, 400 + i * 80), (780, 420 + i * 80)] for i in range(4)], WRONG, 3)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "천이 표시된 두 지지점 사이에서 당겨졌습니다. 한 점에서 출발해 살짝 퍼졌다가 반대 점으로 모이는 장력 주름 네 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_t08, [], tol=26.0, key_points=[_a08, _b08]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽 아래와 오른쪽 위 지지점 사이의 장력 주름 다섯 개를 그리세요. 회색 점이 지지점입니다. " + LINE_NOTE,
        "spec": spec(_t08i, [[(_a08i[0] - 6, _a08i[1]), (_a08i[0] + 6, _a08i[1])], [(_b08i[0] - 6, _b08i[1]), (_b08i[0] + 6, _b08i[1])]], tol=28.0),
    },
    "demo": ["장력 주름 1", "장력 주름 2", "장력 주름 3", "장력 주름 4"],
}

# ============================================================================================= H05-09 중력에 의한 주름
_p09 = [(220, 260), (860, 260)]
# Every fold hangs from the same two supports; outer folds are longer and hang deeper.
_g09 = [catenary(_p09[0], _p09[1], 110 + 120 * i) for i in range(4)]
_p09i = [(200, 300), (880, 220)]
_g09i = [catenary(_p09i[0], _p09i[1], 150 + 150 * i) for i in range(3)]
LESSONS["H05-09"] = {
    "summary": "천이 두 지점에 걸려 늘어지면 중력이 가운데를 끌어내려 U자(현수선) 주름이 겹겹이 생깁니다. 안쪽 주름일수록 짧고 얕게, 바깥 주름일수록 길고 깊게 처집니다.",
    "skill": "두 지점에 걸린 천의 처짐을 현수선 U자 주름으로 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 중력 주름 — 걸린 천의 U자\n"
        "천이 두 지점에 걸려 **느슨하게** 늘어지면 중력이 가운데를 아래로 끌어당깁니다. 이때 생기는 곡선을 **현수선**(늘어진 줄의 곡선)이라고 합니다.\n\n"
        "**모양**\n"
        "- 두 지지점에서 거의 **수직에 가깝게** 내려오다가, 가운데에서 **둥글게** 바닥을 칩니다. 단순한 원호가 아니라 바닥이 조금 넓은 U자입니다.\n"
        "- 여러 겹이 생기면 **바깥(아래) 주름일수록 길고 깊게** 처집니다. 겹들은 지지점 근처에서 모이고 가운데에서 벌어집니다.\n\n"
        "**어디서 보이나**: 커튼 걸이, 목에 두른 스카프, 넓은 소매 아래, 드레이프 드레스의 가슴 부분, 두 팔로 든 천.\n\n"
        "**장력과의 관계**: 지지점이 가까워질수록(느슨할수록) 깊게 처지고, 멀어질수록(팽팽할수록) 얕아지다가 결국 곧은 장력 주름(H05-08)이 됩니다.\n\n"
        "**한쪽 지지점**: 한 점에만 걸린 천은 그 점에서 **수직으로** 주름이 떨어집니다(커튼, 망토)."
    ),
    "why": "드레이프와 늘어진 천은 의상에 무게와 우아함을 줍니다. 처짐의 모양이 맞아야 천의 무게가 느껴집니다.",
    "review": "수건 양 끝을 손으로 잡고 간격을 바꿔 가며 처지는 주름을 관찰해, 간격별로 세 번 그려 보세요.",
    "steps": [
        ("1단계: 천이 걸린 두 지지점을 정합니다.", dots(_p09, ACCENT, 12)),
        ("2단계: 지지점에서 내려와 가운데에서 둥글게 바닥을 치는 첫 U자 주름을 긋습니다.", dots(_p09, ACCENT, 10) + dp([_g09[0]], GOOD, 4)),
        ("3단계: 바깥으로 갈수록 길고 깊게 처지는 주름을 겹겹이 더합니다.", dots(_p09, ACCENT, 10) + dp(_g09, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 처지는 천의 주름을 모두 같은 깊이의 반원으로 그려 무게가 느껴지지 않는 예",
                dots(_p09, ACCENT, 10) + dp([arc((540, 300 + i * 60), 300, 0, 180, 10, ry=80) for i in range(4)], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "표시된 두 지점에 걸린 천입니다. 안쪽은 얕고 바깥으로 갈수록 깊게 처지는 U자 주름 네 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_g09, [], tol=26.0, key_points=_p09),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽이 더 높은 두 지점에 걸린 천의 U자 주름 세 개를 그리세요. 가장 낮은 점이 낮은 쪽 지지점 방향으로 치우칩니다. " + LINE_NOTE,
        "spec": spec(_g09i, [[(_p09i[0][0] - 6, _p09i[0][1]), (_p09i[0][0] + 6, _p09i[0][1])], [(_p09i[1][0] - 6, _p09i[1][1]), (_p09i[1][0] + 6, _p09i[1][1])]], tol=28.0),
    },
    "demo": ["U자 주름 1", "U자 주름 2", "U자 주름 3", "U자 주름 4"],
}

# ============================================================================================= H05-10 압축 주름
_tube10 = tube(420, 660, 200, 880)
_cmp10 = compression(420, 660, 380, 820, 5)
_tube10i = tube(380, 700, 180, 900)
_cmp10i = compression(380, 700, 300, 860, 6)
LESSONS["H05-10"] = {
    "summary": "천이 밀려 모이면 원통을 감는 지그재그 주름이 층층이 쌓입니다. 소매를 걷거나 바짓단이 발목에 쌓일 때처럼, 주름 방향이 한 층씩 번갈아 기웁니다.",
    "skill": "밀려 쌓인 천을 원통을 감는 지그재그 압축 주름으로 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 압축 주름 — 아코디언처럼 쌓인다\n"
        "천이 원통(팔, 다리) 위에서 **밀려 모이면** 갈 곳이 없어 접힙니다. 이것이 **압축 주름**입니다.\n\n"
        "**모양**\n"
        "- 원통을 **가로로 감는** 주름이 층층이 쌓입니다.\n"
        "- 각 층이 **반대 방향으로 번갈아 기울어** 지그재그(지그재그 접힘, 지퍼 모양)가 됩니다.\n"
        "- 원통 위에 있으므로 각 주름은 원통의 단면처럼 **휜 선**입니다(F03 원통).\n\n"
        "**어디서**: 걷어 올린 소매, 발목에 쌓인 바짓단, 손목의 소매 끝, 앉았을 때 배 위의 셔츠.\n\n"
        "**강약**: 한가운데에 주름이 가장 많이 몰리고, 끝으로 갈수록 성기게 풀립니다. 주름 사이 접힌 안쪽은 가장 어둡습니다.\n\n"
        "**점검**: 주름이 원통을 감는가(통 밖으로 튀어나오지 않는가)? 기울기가 번갈아 바뀌는가?"
    ),
    "why": "압축 주름은 옷이 몸에 걸쳐 있다는 증거입니다. 소매와 바짓단만 잘 그려도 옷이 사실적으로 보입니다.",
    "review": "긴소매를 팔꿈치까지 걷어 올리고 쌓인 주름의 기울기 방향을 위에서부터 차례로 화살표로 기록해 보세요.",
    "steps": [
        ("1단계: 천이 감싼 원통(팔 또는 다리)의 양 윤곽을 그립니다.", dp(_tube10, GOOD, 4)),
        ("2단계: 원통을 가로로 감는 첫 주름을 기울여 긋습니다.", dp(_tube10, GUIDE, 2) + dp([_cmp10[0]], GOOD, 4)),
        ("3단계: 기울기를 번갈아 바꾸며 주름을 층층이 쌓습니다.", dp(_tube10, GUIDE, 2) + dp(_cmp10, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 압축 주름을 모두 같은 방향의 평행한 가로선으로 그어 사다리처럼 보이는 예",
                dp(_tube10, GUIDE, 2) + dp([[(420, 400 + i * 90), (660, 400 + i * 90)] for i in range(5)], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 원통(걷어 올린 소매)에 기울기가 번갈아 바뀌는 압축 주름 다섯 개를 위에서부터 그으세요. " + LINE_NOTE,
        "spec": spec(_cmp10, _tube10, tol=24.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 굵은 원통(바짓단)에 압축 주름 여섯 개를 번갈아 기울여 그리세요. " + LINE_NOTE,
        "spec": spec(_cmp10i, _tube10i, tol=26.0),
    },
    "demo": ["주름 1", "주름 2", "주름 3", "주름 4", "주름 5"],
}

# ============================================================================================= H05-11 관절의 주름
_sh11, _el11, _wr11 = bent_arm((180, 520), 360, 330, 75)
_arm11 = [R1([_sh11, _el11]), R1([_el11, _wr11])]
_fold11 = joint_folds(_el11, -124, 4, 170, 70)
_sh11i, _el11i, _wr11i = bent_arm((200, 380), 380, 340, 110)
_arm11i = [R1([_sh11i, _el11i]), R1([_el11i, _wr11i])]
_fold11i = joint_folds(_el11i, -140, 5, 170, 80)
LESSONS["H05-11"] = {
    "summary": "팔꿈치나 무릎이 굽으면 안쪽(접히는 쪽)에서 주름이 부챗살처럼 퍼져 나가고, 바깥쪽 천은 팽팽하게 당겨집니다.",
    "skill": "굽은 관절 안쪽에서 퍼지는 주름과 바깥쪽 장력을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 관절 주름 — 안쪽은 접히고 바깥은 당겨진다\n"
        "관절이 굽으면 소매나 바지가 한쪽은 접히고 반대쪽은 당겨집니다.\n\n"
        "**안쪽(오금, 팔오금)**\n"
        "- 천이 **눌려 접히는** 곳입니다. 관절 안쪽 한 점에서 주름이 **부챗살처럼 퍼져** 나갑니다.\n"
        "- 굽힌 각도가 클수록 주름이 많고 깊습니다.\n"
        "- 주름 안쪽 골이 가장 어둡습니다.\n\n"
        "**바깥쪽(팔꿈치, 무릎뼈)**\n"
        "- 천이 뼈에 걸려 **팽팽하게** 당겨집니다. 주름은 거의 없고 관절 끝을 감싸는 매끈한 곡선이 됩니다.\n"
        "- 여기서 시작하는 장력 주름(H05-08)이 위아래로 뻗기도 합니다.\n\n"
        "**지지점**: 관절 안쪽의 접히는 점이 주름의 출발점입니다. 이 점을 먼저 찍고 주름을 퍼뜨립니다.\n\n"
        "**점검**: 주름이 관절 안쪽에서 시작하는가? 바깥쪽은 매끈하게 당겨져 있는가?"
    ),
    "why": "팔다리를 굽힌 자세는 매우 흔합니다. 관절 주름이 맞아야 옷 속에 팔다리가 있다는 것이 느껴집니다.",
    "review": "긴소매를 입고 팔을 45°, 90°, 135°로 굽혀 사진을 찍고, 각도에 따라 팔오금 주름 수가 어떻게 바뀌는지 비교해 보세요.",
    "steps": [
        ("1단계: 어깨–팔꿈치–손목의 팔 중심선으로 굽힌 각도를 잡습니다.", dp(_arm11, GOOD, 5) + dots([_el11])),
        ("2단계: 팔꿈치 안쪽(접히는 쪽)에 주름이 시작될 점을 찾습니다.", dp(_arm11, GUIDE, 3) + dots([_el11], ACCENT, 12) + dp([_fold11[1]], GOOD, 4)),
        ("3단계: 그 점에서 부챗살처럼 퍼지는 주름을 더합니다. 바깥쪽은 매끈하게 둡니다.", dp(_arm11, GUIDE, 3) + dp(_fold11, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 굽힌 팔의 바깥쪽(팔꿈치 뼈 쪽)에 주름을 몰아 그려 천이 반대로 접힌 듯한 예",
                dp(_arm11, GUIDE, 3) + dp(joint_folds(_el11, 56, 4, 160, 70), WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 선은 굽힌 팔의 중심선입니다. 팔꿈치 안쪽(표시된 점)에서 부챗살처럼 퍼지는 주름 네 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_fold11, _arm11, tol=24.0, key_points=[_el11]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 깊이 굽힌 팔의 팔꿈치 안쪽에서 퍼지는 주름 다섯 개를 그리세요. " + LINE_NOTE,
        "spec": spec(_fold11i, _arm11i, tol=26.0),
    },
    "demo": ["주름 1", "주름 2", "주름 3", "주름 4"],
}

# ============================================================================================= H05-12 셔츠와 바지
_P12 = F.Pose((540, 520), 120)  # H = one head height; origin = pelvis
_j12 = _P12.j


def _shirt(p, loose=1.0):
    j = p.j
    ls, rs = j["l_shoulder"], j["r_shoulder"]
    lh, rh = j["l_hip"], j["r_hip"]
    w = 18 * loose
    body = R1([(ls[0] + w, ls[1] - 6), (lh[0] + w * 1.6, lh[1] + 30), (rh[0] - w * 1.6, rh[1] + 30), (rs[0] - w, rs[1] - 6)])
    collar = R1([(ls[0] - 30 + (rs[0] - ls[0]) * 0.35, ls[1] - 26), ((ls[0] + rs[0]) / 2, ls[1] + 30), (rs[0] + 30 - (rs[0] - ls[0]) * 0.35, rs[1] - 26)])
    sl = R1([(ls[0] + w, ls[1] - 6), (j["l_elbow"][0] + 30, j["l_elbow"][1] + 10), (j["l_elbow"][0] - 30, j["l_elbow"][1] + 10), (ls[0] - 20, ls[1] + 70)])
    sr = R1([(rs[0] - w, rs[1] - 6), (j["r_elbow"][0] - 30, j["r_elbow"][1] + 10), (j["r_elbow"][0] + 30, j["r_elbow"][1] + 10), (rs[0] + 20, rs[1] + 70)])
    return [body, collar, sl, sr]


def _trousers(p):
    j = p.j
    waist = R1([(j["l_hip"][0] + 24, j["l_hip"][1] - 20), (j["r_hip"][0] - 24, j["r_hip"][1] - 20)])
    crotch = ((j["l_hip"][0] + j["r_hip"][0]) / 2, j["l_hip"][1] + 70)
    left = R1([(j["l_hip"][0] + 24, j["l_hip"][1] - 20), (j["l_knee"][0] + 34, j["l_knee"][1]), (j["l_ankle"][0] + 32, j["l_ankle"][1] + 10)])
    left_in = R1([crotch, (j["l_knee"][0] - 30, j["l_knee"][1]), (j["l_ankle"][0] - 30, j["l_ankle"][1] + 10)])
    right = R1([(j["r_hip"][0] - 24, j["r_hip"][1] - 20), (j["r_knee"][0] - 34, j["r_knee"][1]), (j["r_ankle"][0] - 32, j["r_ankle"][1] + 10)])
    right_in = R1([(crotch[0] + 1, crotch[1]), (j["r_knee"][0] + 30, j["r_knee"][1]), (j["r_ankle"][0] + 30, j["r_ankle"][1] + 10)])
    return [waist, left, left_in, right, right_in]


LESSONS["H05-12"] = {
    "summary": "셔츠와 바지는 몸의 덩어리(흉곽·골반)와 팔다리 원통을 감싼 천입니다. 어깨·가슴·허리·엉덩이·무릎 같은 지지점에서 몸에 붙고, 그 사이에서 떨어지거나 당겨집니다.",
    "skill": "마네킹의 지지점에 맞춰 셔츠와 바지의 윤곽을 입히는 능력",
    "minutes": 25,
    "theory": (
        "### 옷은 몸 위에 걸린 천\n"
        "옷을 그리기 전에 **몸을 먼저** 그립니다(H01 마네킹). 옷은 몸의 **지지점**에 걸리고, 그 사이에서 떨어지거나 당겨집니다.\n\n"
        "**셔츠**\n"
        "- **어깨**가 가장 큰 지지점입니다. 어깨선(솔기)은 어깨 끝에 걸립니다.\n"
        "- 가슴에서 허리로는 거의 곧게 떨어지고, 허리에서 바지 안에 넣으면 주름이 모입니다.\n"
        "- **목둘레(칼라)**는 목을 감는 원통의 단면처럼 휩니다.\n"
        "- 소매는 팔 원통을 감싸고, 팔꿈치에서 관절 주름(H05-11)이 생깁니다.\n\n"
        "**바지**\n"
        "- **허리와 엉덩이**에 걸립니다. 허리선은 골반의 기울기를 따릅니다.\n"
        "- 가랑이에서 다리 원통 두 개로 나뉩니다. 안쪽 선은 가랑이에서 시작합니다.\n"
        "- **무릎**이 앞으로 나온 곳에서 천이 걸리고, 그 아래는 발목으로 떨어집니다. 발목에서 압축 주름(H05-10)이 쌓이기도 합니다.\n\n"
        "**여유(헐렁함)**: 몸과 옷 사이 간격으로 핏을 정합니다. 붙는 옷은 몸 윤곽을 따르고, 헐렁한 옷은 지지점 사이에서 곧게 떨어집니다."
    ),
    "why": "캐릭터의 대부분은 옷을 입고 있습니다. 몸 위에 옷을 입히는 순서를 지키면 옷 속에 몸이 있는 것처럼 보입니다.",
    "review": "옷을 입은 인물 사진에서 옷이 몸에 닿는 지지점에 점을 찍고, 그 사이에서 천이 떨어지는지 당겨지는지 적어 보세요.",
    "steps": [
        ("1단계: 마네킹을 그리고 어깨·허리·엉덩이·무릎의 지지점을 찾습니다.",
         dp(_P12.mannequin(), GUIDE, 2) + dots([_j12[k] for k in ("l_shoulder", "r_shoulder", "l_hip", "r_hip", "l_knee", "r_knee")])),
        ("2단계: 어깨에 걸린 셔츠의 몸판·칼라·소매 윤곽을 입힙니다.", dp(_P12.mannequin(), GUIDE, 2) + dp(_shirt(_P12), GOOD, 4)),
        ("3단계: 허리에 걸려 무릎을 지나 발목으로 떨어지는 바지 윤곽을 더합니다.",
         dp(_P12.mannequin(), GUIDE, 2) + dp(_shirt(_P12), INK, 3) + dp(_trousers(_P12), GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 몸 없이 옷 윤곽만 그려 어깨가 없고 소매가 몸통에서 뜬 셔츠",
                dp([R1([(400, 260), (380, 600), (700, 600), (680, 260), (400, 260)]), R1([(400, 270), (300, 420)]), R1([(680, 270), (780, 420)])], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹 위에 셔츠를 입히세요: 몸판, 칼라, 양쪽 소매 윤곽을 그으세요. 표시된 점은 어깨 지지점입니다. " + LINE_NOTE,
        "spec": spec(_shirt(_P12), _P12.mannequin(), tol=28.0, key_points=[_j12["l_shoulder"], _j12["r_shoulder"]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 마네킹에 바지를 입히세요: 허리선, 양쪽 다리의 바깥선과 안쪽선(가랑이에서 시작)을 그리세요. " + LINE_NOTE,
        "spec": spec(_trousers(_P12), _P12.mannequin(), tol=30.0),
    },
    "demo": ["몸판", "칼라", "왼쪽 소매", "오른쪽 소매"],
}

# ============================================================================================= H05-13 치마와 드레스
_w13, _hem13, _lines13, _sides13 = skirt((540, 300), 150, 820, 330, folds=5)
_w13i, _hem13i, _lines13i, _sides13i = skirt((540, 260), 140, 700, 420, folds=7, flare=1.8)
LESSONS["H05-13"] = {
    "summary": "치마는 허리에 걸린 원뿔입니다. 허리 타원과 밑단 타원을 잇고, 밑단은 주름 수만큼 물결치며, 주름선은 허리에서 밑단으로 퍼집니다.",
    "skill": "치마를 허리와 밑단 타원을 잇는 원뿔로 세우고 주름을 넣는 능력",
    "minutes": 25,
    "theory": (
        "### 치마 = 원뿔\n"
        "치마는 허리에서 걸려 아래로 퍼지는 **원뿔(또는 원통)**입니다(F03 원뿔).\n\n"
        "**1. 허리 타원**: 허리를 감는 타원. 눈높이보다 아래에 있으면 앞쪽이 아래로 휜 타원으로 보입니다.\n\n"
        "**2. 밑단 타원**: 허리보다 크고, 눈높이에서 더 멀어 **더 둥글게(두껍게)** 보입니다. 원뿔의 바닥입니다.\n\n"
        "**3. 옆선**: 허리 타원과 밑단 타원의 양끝을 잇습니다. 퍼짐 정도(플레어)를 여기서 정합니다.\n\n"
        "**4. 주름**: 밑단은 **물결**치며, 물결 하나가 주름 하나입니다. 주름선은 허리 근처에서 좁게 시작해 **밑단으로 퍼집니다**. 밑단이 앞으로 나온 곳은 밝고 들어간 곳은 어둡습니다.\n\n"
        "**치마 종류**\n"
        "- **타이트·펜슬**: 원통에 가깝고 주름이 거의 없음.\n"
        "- **A라인**: 적당히 퍼진 원뿔, 주름 3~5개.\n"
        "- **플레어·서큘러**: 크게 퍼지고 밑단 물결이 깊고 많음.\n\n"
        "**드레스**: 윗부분은 셔츠처럼 어깨와 가슴에 걸리고(H05-12), 허리 아래는 치마 원뿔로 이어집니다."
    ),
    "why": "치마와 드레스는 캐릭터 의상에서 실루엣을 가장 크게 바꿉니다. 원뿔 구조를 알면 어떤 각도에서도 밑단이 자연스럽습니다.",
    "review": "A라인 치마와 플레어 치마 사진을 비교해 밑단 물결의 수와 깊이를 세어 보세요.",
    "steps": [
        ("1단계: 허리 타원과 그보다 크고 둥근 밑단 타원을 정하고 옆선으로 이어 원뿔을 만듭니다.",
         dp([_w13] + _sides13, GOOD, 4) + dp([arc((540, 820), 330, 0, 180, 10, ry=330 * 0.18)], GUIDE, 2, dashed=True)),
        ("2단계: 밑단을 주름 수만큼 물결치게 그립니다.", dp([_w13] + _sides13, GUIDE, 2) + dp([_hem13], GOOD, 4)),
        ("3단계: 허리에서 밑단 물결로 퍼지는 주름선을 넣습니다.", dp([_w13, _hem13] + _sides13, GUIDE, 2) + dp(_lines13, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 밑단을 곧은 가로선으로 잘라 치마가 평평한 삼각형 종이처럼 보이는 예",
                dp([R1([(390, 300), (690, 300)]), R1([(390, 300), (210, 820), (870, 820), (690, 300)])], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 허리 타원과 옆선이 있는 A라인 치마입니다. 물결치는 밑단과 허리에서 밑단으로 퍼지는 주름선 다섯 개를 그으세요. " + LINE_NOTE,
        "spec": spec([_hem13] + _lines13, [_w13] + _sides13, tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 크게 퍼진 플레어 치마의 물결치는 밑단과 주름선 일곱 개를 그리세요. " + LINE_NOTE,
        "spec": spec([_hem13i] + _lines13i, [_w13i] + _sides13i, tol=28.0),
    },
    "demo": ["밑단", "주름선 1", "주름선 2", "주름선 3", "주름선 4", "주름선 5"],
}

# ============================================================================================= H05-14 가죽과 두꺼운 천
_a14, _b14 = (200, 300), (880, 300)
_thick14 = thick_folds(_a14, _b14, 2, 220, 40)
_thin14 = thin_folds((200, 300), (880, 300), 6, 260)
_thick14i = thick_folds((240, 240), (840, 340), 3, 200, 34)
LESSONS["H05-14"] = {
    "summary": "두꺼운 천(가죽, 모직 코트, 데님)은 주름이 적고 크며 접힌 곳이 둥글고 두껍습니다. 얇은 천(실크, 셔츠)은 주름이 많고 가늘며 날카롭게 접힙니다.",
    "skill": "천의 두께에 따라 주름의 수·크기·접힘 모양을 다르게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 천의 두께가 주름을 정한다\n"
        "같은 자세라도 천의 **두께와 뻣뻣함**에 따라 주름이 완전히 달라집니다.\n\n"
        "| | 얇은 천 (실크, 얇은 셔츠) | 두꺼운 천 (가죽, 모직, 데님) |\n"
        "|---|---|---|\n"
        "| 주름 수 | 많음 | 적음 |\n"
        "| 주름 크기 | 작고 가늚 | 크고 넓음 |\n"
        "| 접힌 곳 | 날카롭고 얇음 | **둥글고 두꺼움**(두 겹의 두께가 보임) |\n"
        "| 몸과의 관계 | 몸 윤곽을 따라 붙음 | 몸에서 떨어져 자기 모양을 유지 |\n\n"
        "**두꺼운 주름 그리기**: 주름 하나를 **선 하나가 아니라 두께가 있는 관**으로 그립니다. 접힌 곳의 윗선과 아랫선 두 줄 사이에 두께가 보입니다.\n\n"
        "**가죽**: 뻣뻣해서 주름이 몇 개만 굵게 생기고, 오래 입으면 같은 곳에 주름 자국이 남습니다. 표면이 매끈해 **좁고 강한 반사광**이 주름 꼭대기에 생깁니다.\n\n"
        "**모직·데님**: 두껍지만 가죽보다 부드럽습니다. 반사광은 넓고 약합니다."
    ),
    "why": "천의 재질은 캐릭터의 성격과 세계관(가죽 재킷, 실크 드레스, 갑옷 아래 천)을 말해 줍니다. 두께 표현이 맞아야 재질이 읽힙니다.",
    "review": "가죽 재킷과 실크 셔츠 사진을 나란히 놓고 팔꿈치 주름의 수와 접힘 모양을 비교해 그려 보세요.",
    "steps": [
        ("1단계: 얇은 천 — 같은 두 지점에서 가늘고 많은 주름이 생깁니다.", dots([_a14, _b14], ACCENT, 10) + dp(_thin14, GUIDE, 2)),
        ("2단계: 두꺼운 천 — 주름이 두 개뿐이고, 각 주름은 두께가 있는 관입니다.", dots([_a14, _b14], ACCENT, 10) + dp(_thick14[:2], GOOD, 4)),
        ("3단계: 두꺼운 주름 두 개를 모두 두 줄(위·아래)로 그려 둥근 두께를 보여 줍니다.", dots([_a14, _b14], ACCENT, 10) + dp(_thick14, GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 가죽 재킷에 실크처럼 가늘고 많은 주름을 그어 얇은 천처럼 보이는 예",
                dots([_a14, _b14], ACCENT, 10) + dp(thin_folds((200, 320), (880, 320), 9, 200), WRONG, 2) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "표시된 두 지점에 걸린 두꺼운 가죽입니다. 두꺼운 주름 두 개를 각각 위·아래 두 줄로 그어 두께를 보여 주세요. " + LINE_NOTE,
        "spec": spec(_thick14, [], tol=28.0, key_points=[_a14, _b14]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽이 조금 낮은 두 지점에 걸린 모직 천의 두꺼운 주름 세 개를 두 줄씩 그리세요. " + LINE_NOTE,
        "spec": spec(_thick14i, [[(234, 240), (246, 240)], [(834, 340), (846, 340)]], tol=30.0),
    },
    "demo": ["주름 1 위", "주름 1 아래", "주름 2 위", "주름 2 아래"],
}

# ============================================================================================= H05-15 의상 캐릭터 종합
_body15 = F.Pose((540, 540), 118)
# Head model fitted to the mannequin's head: crown at head_top, chin one head height below (3.1 model units).
_h15 = H.Head(540, _body15.j["head_top"][1] + H.RS * 118 / 3.1, 118 / 3.1)
_hair15 = Hair(_h15, thick=0.2, length=2.2, part=0.2)
_w15, _hem15, _lines15, _sides15 = skirt((540, _body15.j["pelvis"][1] - 10), 95, _body15.j["l_knee"][1] + 20, 230, folds=5)
LESSONS["H05-15"] = {
    "summary": "두상과 머리 덩어리, 몸 위의 옷 지지점, 천의 두께와 주름 종류를 순서대로 쌓아 의상을 입은 캐릭터 한 명을 완성합니다.",
    "skill": "머리카락과 의상을 몸의 구조와 주름 원인에 맞춰 설계하는 능력",
    "minutes": 45,
    "theory": (
        "### 의상 캐릭터 한 명을 끝까지\n"
        "이 트랙에서 배운 것을 **순서대로** 쌓습니다.\n\n"
        "**1. 몸**: 마네킹(H01)으로 자세를 잡습니다. 옷 아래 몸을 먼저 그립니다.\n\n"
        "**2. 머리**: 두상 → 헤어라인 → 부피(H05-01) → 큰 덩어리(H05-02) → 흐름(직모·곱슬·움직임, H05-03~06).\n\n"
        "**3. 옷 실루엣**: 지지점(어깨, 허리, 무릎)에 걸고(H05-12), 치마는 원뿔로(H05-13).\n\n"
        "**4. 주름의 이유**: 자세가 만드는 장력(H05-08), 처짐(H05-09), 압축(H05-10), 관절(H05-11)을 찾아 **이유가 있는 주름만** 넣습니다.\n\n"
        "**5. 재질**: 천의 두께에 맞게 주름 수와 접힘 모양을 정합니다(H05-14).\n\n"
        "**6. 빛**: 머리 광택 띠(H05-07)와 옷 주름의 명암을 같은 광원에서 넣습니다.\n\n"
        "**평가 안내**: 가이드 실습은 주어진 캐릭터의 머리 덩어리와 치마 구조선을 자동 평가합니다. 자신의 의상 디자인(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "캐릭터 디자인의 대부분은 머리 모양과 의상입니다. 구조와 주름의 이유를 알고 디자인하면 어떤 자세로 움직여도 무너지지 않습니다.",
    "review": "자신의 캐릭터 한 명을 정해 정면 전신 의상 설정화를 그리고, 주름마다 원인(장력·처짐·압축·관절)을 표시해 보세요.",
    "steps": [
        ("1단계: 마네킹과 두상, 머리 부피로 캐릭터의 바탕을 잡습니다.",
         dp(_body15.mannequin(), GUIDE, 2) + dp([_h15.sphere(), _hair15.volume()], GOOD, 3)),
        ("2단계: 앞머리 다발과 옆머리 덩어리, 허리에 걸린 치마 원뿔을 세웁니다.",
         dp(_body15.mannequin() + [_h15.sphere()], GUIDE, 2) + dp(_hair15.bangs() + [_hair15.side_mass(-1), _hair15.side_mass(1), _w15] + _sides15, GOOD, 3)),
        ("3단계: 치마 밑단 물결과 주름선을 넣어 의상을 완성합니다.",
         dp(_body15.mannequin() + [_h15.sphere()], GUIDE, 2) + dp(_hair15.bangs() + [_hair15.side_mass(-1), _hair15.side_mass(1), _w15] + _sides15, INK, 2)
         + dp([_hem15] + _lines15, GOOD, 3) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 몸과 지지점 없이 치마와 머리를 그려 옷이 몸에서 떠 있고 머리가 두상보다 작은 예",
                dp([arc((540, 210), 50, 180, 360, 15), R1([(470, 420), (300, 800), (780, 800), (610, 420)])], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 마네킹 캐릭터에 앞머리 다발 세 개, 옆머리 덩어리 두 개, 치마 밑단과 주름선 다섯 개를 그으세요. " + LINE_NOTE,
        "spec": spec(_hair15.bangs() + [_hair15.side_mass(-1), _hair15.side_mass(1), _hem15] + _lines15,
                     _body15.mannequin() + [_h15.sphere(), _hair15.volume(), _w15] + _sides15, tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자신의 캐릭터 한 명의 정면 전신 의상 설정화를 그리세요. 실제 옷이나 사진을 참고할 때는 출처와 이용 조건이 확인된 자료만 씁니다. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "옷 아래 몸(마네킹)부터 그리고 옷을 어깨·허리·무릎 지지점에 걸었는가",
            "머리카락이 두상보다 두껍게 얹혀 있고 큰 덩어리 3~5개로 읽히는가",
            "모든 주름에 원인(장력·처짐·압축·관절)이 있는가",
            "천의 두께(얇은 천·두꺼운 천)에 맞게 주름 수와 접힘 모양이 다른가",
            "머리 광택과 옷 명암이 같은 광원을 따르는가",
        ]),
    },
    "demo": ["앞머리 1", "앞머리 2", "앞머리 3", "왼쪽 옆머리", "오른쪽 옆머리", "치마 밑단", "주름선 1", "주름선 2", "주름선 3", "주름선 4", "주름선 5"],
}


# ---------------------------------------------------------------------------------------------- self-checks
assert _hair01.r > H.RS * _h01.u, "hair volume sits outside the skull"
assert all(max(y for _, y in pl) > max(y for _, y in _g09[0]) for pl in _g09[1:]), "outer gravity folds hang lower"
assert len(_thick14) // 2 < len(_thin14), "thick cloth has fewer folds than thin cloth"
assert max(y for _, y in _hem13) > _w13[0][1], "the hem is below the waist"
for _pl in _wind06:
    assert _pl[-1][0] - _pl[0][0] > 0, "wind from the left pushes the ends right"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        for _seg in _lesson[_kind]["spec"].get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
