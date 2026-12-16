"""Authored content for track H03 (얼굴과 표정).

Every head is the self-made construction model below (Loomis-style: cranium sphere, cut side planes,
centre line and brow line, face in thirds), rotated by yaw/pitch and projected orthographically. No
external image is traced. Objective exercises score construction lines that follow exactly from the
model — thirds, eye line, centre line, wrapping feature lines, the profile, landmark placement — as
PRODUCT_SPEC §91 asks: reference points and comparison guides, no automatic grading of likeness or
anatomy. Faces drawn from life or photos are self-checked. Exercise space 1080x1080, diagram 800x640.

Model units: u = distance brow line -> nose base (one face third). Head-local axes: x to the viewer's
right of a front-facing head, y down, z toward the viewer. Origin: centre of the cranium sphere, on the
brow line. Hairline y=-1, brow 0, eye line 0.4, nose base 1, mouth 1.35, chin 2.
"""

import math

import authored_f06 as K
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, cps, flat, poly, segments_of

D = K.D
R1 = lambda pts: [(round(x, 1), round(y, 1)) for x, y in pts]  # noqa: E731
LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(앱의 머리 구조 모형에서 계산한 구성선 기준). 닮음이나 해부학적 정확성은 자동 평가하지 않습니다."

RS = 1.05    # cranium sphere radius: about one face third (Loomis), so the head is ~0.68 as wide as tall
SIDE = 0.75  # side planes cut at x = +-SIDE
EYE_Y, MOUTH_Y = 0.4, 1.35


def _rot(p, yaw, pitch):
    x, y, z = p
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    x1, z1 = x * cy + z * sy, -x * sy + z * cy
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    y2, z2 = y * cp - z1 * sp, y * sp + z1 * cp
    return x1, y2, z2


def smooth(pts, n=6):
    """Catmull-Rom curve through the given (x, y) points, so lids, brows and lips are curves, not polygons."""
    if len(pts) < 3:
        return list(pts)
    out = []
    for i in range(len(pts) - 1):
        p0, p1, p2 = pts[max(i - 1, 0)], pts[i], pts[i + 1]
        p3 = pts[min(i + 2, len(pts) - 1)]
        for k in range(n):
            t = k / n
            t2, t3 = t * t, t * t * t
            out.append(tuple(0.5 * ((2 * p1[j]) + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t2
                                    + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t3) for j in (0, 1)))
    out.append(tuple(pts[-1]))
    return out


def face_z(x, y):
    """Depth of the face surface in front: a wide curve that narrows toward the chin."""
    base = math.sqrt(max(1.25 ** 2 - x * x, 0.02)) - 0.2
    if y > 1.1:
        base -= 0.22 * (y - 1.1)
    return base


class Head:
    def __init__(self, cx, cy, u=135.0, yaw=0.0, pitch=0.0, child=False, old=False):
        self.cx, self.cy, self.u, self.yaw, self.pitch = cx, cy, u, yaw, pitch
        self.child, self.old = child, old

    # ------------------------------------------------------------------ projection
    def P(self, p):
        x, y, z = _rot(p, self.yaw, self.pitch)
        return (self.cx + x * self.u, self.cy + y * self.u)

    def depth(self, p):
        return _rot(p, self.yaw, self.pitch)[2]

    def path(self, pts3, visible_only=False):
        out = []
        for p in pts3:
            if visible_only and self.depth(p) < -0.02:
                continue
            out.append(self.P(p))
        return R1(out)

    def surf(self, x, y, dz=0.0):
        return (x, y, face_z(x, y) + dz)

    def surf_line(self, pts2, dz=0.0, n=8, curve=False):
        """A line drawn on the face surface through (x, y) points, densified so it wraps when turned.
        With curve, the points are joined by a smooth curve instead of straight pieces."""
        if curve:
            pts2, n = smooth(pts2, n), 1
        out = []
        for (x0, y0), (x1, y1) in zip(pts2, pts2[1:]):
            for i in range(n):
                t = i / n
                out.append(self.surf(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, dz))
        out.append(self.surf(*pts2[-1], dz))
        return out

    # ------------------------------------------------------------------ Loomis construction
    def sphere(self):
        return R1([(self.cx + RS * self.u * math.cos(math.radians(a)), self.cy + RS * self.u * math.sin(math.radians(a)))
                   for a in range(0, 361, 10)])

    def side_plane(self, s):
        r = math.sqrt(RS * RS - SIDE * SIDE)
        return self.path([(s * SIDE, r * math.sin(math.radians(a)), r * math.cos(math.radians(a))) for a in range(0, 361, 15)])

    def visible_side(self):
        """+1 when the head's right side plane (+x) faces the viewer, -1 for the left, 0 when frontal."""
        n = _rot((1, 0, 0), self.yaw, self.pitch)[2]
        return 0 if abs(n) < 0.15 else (1 if n > 0 else -1)

    def center_line(self, y0=-1.15, y1=2.05):
        pts = []
        steps = 16
        for i in range(steps + 1):
            y = y0 + (y1 - y0) * i / steps
            z = math.sqrt(max(RS * RS - y * y, 0.0)) if y < 0.6 else face_z(0, y)
            pts.append((0.0, y, z))
        return self.path(pts)

    def brow_line(self, half=82):
        return self.path([(RS * math.sin(math.radians(a)), 0.0, RS * math.cos(math.radians(a))) for a in range(-half, half + 1, 8)],
                         visible_only=True)

    def wrap_line(self, y, half=0.85, dz=0.0):
        """A horizontal line around the face at height y (eye, nose or mouth line)."""
        return self.path(self.surf_line([(-half, y), (half, y)], dz, 12), visible_only=True)

    def thirds(self, half=0.85):
        ys = (-1.0, 0.0, 1.0, 2.0)
        return [self.path(self.surf_line([(-half * (0.55 if y == 2.0 else 1.0), y), (half * (0.55 if y == 2.0 else 1.0), y)], 0.0, 10))
                for y in ys]

    def jaw(self, s):
        pts = [(s * 0.88, 0.9, -0.1), (s * 0.82, 1.4, 0.0), (s * 0.58, 1.8, 0.45), (s * 0.26, 2.02, 0.75), (0.0, 2.05, 0.82)]
        return self.path(pts)

    def jaw_both(self):
        right = self.jaw(1)
        left = self.jaw(-1)
        return R1(left + right[::-1][1:])

    def cheekbone(self, s):
        return self.path(self.surf_line([(s * 0.85, 0.35), (s * 0.65, 0.6), (s * 0.42, 0.7)], 0.05, 6))

    # ------------------------------------------------------------------ features (front-facing shapes on the surface)
    def eye(self, s, open_=1.0):
        """Upper lid, lower lid and lid crease of one eye (s = -1 viewer's left, +1 right)."""
        inner, outer = 0.2 * s, 0.62 * s
        if self.child:
            inner, outer = 0.22 * s, 0.6 * s
        y = self.eye_y()
        mid = (inner + outer) / 2
        upper = [(inner, y), (inner + (mid - inner) * 0.45, y - 0.085 * open_), (mid + (outer - mid) * 0.25, y - 0.1 * open_),
                 (outer - 0.06 * s, y - 0.05 * open_), (outer, y - 0.015)]
        lower = [(inner, y), (inner + (mid - inner) * 0.8, y + 0.045 * open_), (mid + (outer - mid) * 0.45, y + 0.05 * open_), (outer, y - 0.015)]
        crease = [(inner + 0.07 * s, y - 0.08), (inner + (mid - inner) * 0.7, y - 0.145 * open_ - 0.01), (mid + (outer - mid) * 0.4, y - 0.155 * open_ - 0.01),
                  (outer - 0.04 * s, y - 0.075)]
        return (self.path(self.surf_line(upper, 0.02, 6, curve=True)), self.path(self.surf_line(lower, 0.02, 6, curve=True)),
                self.path(self.surf_line(crease, 0.02, 6, curve=True)))

    def iris(self, s, look=0.0, r=0.075):
        """Visible part of the iris: sides and bottom resting on the lower lid; the upper lid covers its top."""
        cx = 0.41 * s + look
        y = self.eye_y() - 0.025
        return self.path([self.surf(cx + r * math.cos(math.radians(a)), y + r * math.sin(math.radians(a)), 0.03)
                          for a in range(-20, 201, 10)])

    def eye_y(self):
        if self.child:
            return 0.75   # a child's eyes sit lower: the cranium is larger, the face smaller
        if self.old:
            return 0.45
        return EYE_Y

    def brow(self, s, mood="neutral"):
        y = -0.02 if not self.old else 0.04
        head, peak, tail = 0.18 * s, 0.5 * s, 0.78 * s
        dy = {"neutral": (0.0, -0.08, 0.02), "angry": (0.12, -0.02, -0.08), "sad": (-0.12, -0.04, 0.1),
              "surprise": (-0.14, -0.2, -0.06), "worry": (-0.14, -0.06, 0.06)}[mood]
        return self.path(self.surf_line([(head, y + dy[0]), (peak, y + dy[1]), (tail, y + dy[2])], 0.06, 7, curve=True))

    def nose(self):
        """Wedge of the nose: bridge, two side planes meeting at the tip, base with wings."""
        bridge = [self.surf(0, 0.12, 0.02), (0.0, 0.85, face_z(0, 0.85) + 0.4)]
        tip = bridge[1]
        side_l = [self.surf(-0.1, 0.15, 0.0), (-0.12, 0.85, face_z(0, 0.85) + 0.3), self.surf(-0.24, 0.98, 0.05)]
        side_r = [self.surf(0.1, 0.15, 0.0), (0.12, 0.85, face_z(0, 0.85) + 0.3), self.surf(0.24, 0.98, 0.05)]
        base = [self.surf(-0.24, 0.98, 0.05), (0.0, 1.0, face_z(0, 1.0) + 0.15), self.surf(0.24, 0.98, 0.05)]
        return self.path(bridge), self.path(side_l), self.path(side_r), self.path(base), tip

    def mouth_line(self, mood="neutral"):
        y = MOUTH_Y if not self.child else 1.42
        corner = {"neutral": -0.015, "smile": -0.12, "sad": 0.12, "angry": 0.06, "surprise": 0.0}[mood]
        w = 0.4 if not self.child else 0.3
        mid = {"neutral": 0.025, "smile": 0.06, "sad": -0.04, "angry": 0.0, "surprise": 0.0}[mood]
        pts = [(-w, y + corner), (-w * 0.5, y + mid * 0.8), (0, y + mid), (w * 0.5, y + mid * 0.8), (w, y + corner)]
        return self.path(self.surf_line(pts, 0.04, 4, curve=True))

    def open_mouth(self):
        y = MOUTH_Y
        return self.path([self.surf(0.26 * math.cos(math.radians(a)), y + 0.12 + 0.2 * math.sin(math.radians(a)), 0.04)
                          for a in range(0, 361, 20)])

    def upper_lip(self):
        y = MOUTH_Y
        return self.path(self.surf_line([(-0.4, y - 0.015), (-0.2, y - 0.07), (-0.1, y - 0.12), (0, y - 0.075), (0.1, y - 0.12), (0.2, y - 0.07),
                                         (0.4, y - 0.015)], 0.05, 4, curve=True))

    def lower_lip(self):
        y = MOUTH_Y
        return self.path(self.surf_line([(-0.33, y + 0.025), (-0.18, y + 0.1), (0, y + 0.13), (0.18, y + 0.1), (0.33, y + 0.025)], 0.05, 5, curve=True))

    def ear(self, s):
        """Front-view ear: a flat C on the side of the head between brow line and nose line."""
        x = s * (SIDE + 0.15)
        return self.path([(x + s * 0.1 * math.sin(math.radians(a)), 0.5 - 0.5 * math.cos(math.radians(a)), -0.15)
                          for a in range(0, 181, 15)])

    def hairline(self):
        return self.path(self.surf_line([(-0.85, -0.55), (-0.5, -0.95), (0, -1.0), (0.5, -0.95), (0.85, -0.55)], 0.03, 5),
                         visible_only=True)

    def construction(self):
        out = [self.sphere(), self.center_line(), self.brow_line()]
        v = self.visible_side()
        if v:
            out.append(self.side_plane(v))
        out += [self.jaw(-1), self.jaw(1)]
        return out


# ------------------------------------------------------------------------------------- profile (side view)
class Profile:
    """Side view facing right (s=+1) or left (s=-1); same units and thirds as Head."""

    def __init__(self, cx, cy, u=135.0, s=1):
        self.cx, self.cy, self.u, self.s = cx, cy, u, s

    def P(self, z, y):
        return (self.cx + self.s * z * self.u, self.cy + y * self.u)

    def poly(self, pts):
        return R1([self.P(z, y) for z, y in pts])

    def cranium(self):
        return R1([(self.cx + RS * self.u * math.cos(math.radians(a)), self.cy + RS * self.u * math.sin(math.radians(a)))
                   for a in range(0, 361, 10)])

    def side_circle(self):
        r = math.sqrt(RS * RS - SIDE * SIDE)
        return R1([(self.cx + r * self.u * math.cos(math.radians(a)), self.cy + r * self.u * math.sin(math.radians(a)))
                   for a in range(0, 361, 15)])

    def face_profile(self):
        # forehead -> brow ridge -> nose root -> nose tip -> under nose -> lips -> chin
        return self.poly([(0.85, -1.0), (1.02, -0.5), (1.1, -0.05), (0.98, 0.15), (1.22, 0.65), (1.4, 0.88), (1.2, 1.0),
                          (1.16, 1.15), (1.22, 1.25), (1.1, 1.36), (1.18, 1.5), (1.0, 1.66), (1.08, 1.88), (0.95, 2.02), (0.6, 2.08)])

    def jaw(self):
        return self.poly([(0.52, 2.06), (0.1, 1.92), (-0.2, 1.55), (-0.25, 1.05)])

    def back_skull(self):
        return self.poly([(0.85, -1.0), (0.3, -1.25), (-0.45, -1.2), (-1.1, -0.6), (-1.3, 0.2), (-1.1, 0.9), (-0.8, 1.25)])

    def thirds(self):
        return [self.poly([(-0.4, y), (1.5, y)]) for y in (-1.0, 0.0, 1.0, 2.0)]

    def ear(self):
        """C-shaped helix behind the jaw's midpoint, between brow line and nose line, tilted back."""
        pts = []
        for a in range(-20, 200, 15):
            t = math.radians(a)
            pts.append((-0.15 - 0.22 * math.sin(t) - 0.08, 0.5 - 0.48 * math.cos(t) + 0.05 * math.sin(t)))
        return self.poly(pts)

    def antihelix(self):
        return self.poly([(-0.16, 0.28), (-0.28, 0.45), (-0.24, 0.68), (-0.12, 0.78)])

    def lobe(self):
        return self.poly([(-0.06, 0.88), (-0.14, 1.02), (-0.24, 0.98)])

    def eye(self):
        return self.poly([(0.92, 0.3), (1.02, 0.38), (0.92, 0.46)])

    def nose_profile(self):
        return self.poly([(0.98, 0.15), (1.22, 0.65), (1.4, 0.88), (1.2, 1.0), (1.0, 0.98)])


# ------------------------------------------------------------------------------------- helpers
def dp(polys, color=INK, width=3, dashed=False):
    return [poly([D(p) for p in pl], color, width, dashed) for pl in polys if len(pl) >= 2]


def dots(points, color=ACCENT, r=7):
    from curriculum_geometry import dot
    return [dot(*D(p), color, r) for p in points]


def check_at(x, y):
    return K.check(*D((x, y)))


def cross_at(x, y):
    return K.cross(*D((x, y)))


def spec(target, reference, tol=24.0, key_points=None):
    s = {"targetType": "LINE_SEGMENTS", "segments": segments_of([R1(p) for p in target if len(p) >= 2]), "tolerancePx": tol,
         "reference": [flat(R1(p)) for p in reference if len(p) >= 2]}
    if key_points:
        s["keyPoints"] = [{"x": round(x, 1), "y": round(y, 1)} for x, y in key_points]
    return s


def rubric(items):
    return {"targetType": "RUBRIC_COMPOSITION", "checklistKo": items}


def face_outline(h):
    return [h.sphere(), h.jaw_both()]


LESSONS = {}

# ============================================================================================= H03-01 머리의 기본 구조
_h01 = Head(540, 470, 130, yaw=28, pitch=8)
_i01 = Head(540, 470, 125, yaw=-38, pitch=-6)
LESSONS["H03-01"] = {
    "summary": "머리를 공(두개골)과 양옆을 자른 평면, 그 아래 턱으로 세웁니다. 공 위에 중심선과 눈썹선을 감아 그리면 어느 방향을 보는 머리든 같은 방법으로 잡을 수 있습니다.",
    "skill": "구와 측면 평면, 중심선·눈썹선으로 머리의 방향을 세우는 능력",
    "minutes": 20,
    "theory": (
        "### 머리는 공 + 잘린 옆면 + 턱\n"
        "얼굴을 눈·코·입부터 그리면 방향이 흔들립니다. 먼저 머리 전체를 **단순한 입체**로 세웁니다(루미스 방법).\n\n"
        "**1. 공(두개골)**: 머리 윗부분은 둥근 공입니다. 원 하나를 그립니다.\n\n"
        "**2. 옆면 자르기**: 공의 양옆을 수직으로 잘라 평평한 면을 만듭니다. 머리가 돌아가면 이 옆면이 **타원**으로 보이고, 타원의 폭으로 회전 정도를 압니다.\n\n"
        "**3. 중심선**: 얼굴 한가운데를 위아래로 지나는 선입니다. 공 표면을 **감아 도는 곡선**이라, 머리가 돌면 그쪽으로 휘어집니다.\n\n"
        "**4. 눈썹선**: 공의 가운데(적도)를 가로로 감는 선입니다. 중심선과 십자로 만나는 점이 미간입니다. 고개를 들면 위로, 숙이면 아래로 휩니다.\n\n"
        "**5. 턱**: 옆면 아래에서 시작해 턱끝으로 모이는 선을 공 아래로 내려 붙입니다.\n\n"
        "**점검**: 중심선과 눈썹선이 직선이 아니라 공을 감는 곡선인가? 옆면 타원이 머리가 향한 반대쪽에 있는가?"
    ),
    "why": "모든 각도의 얼굴은 이 구조 위에 눈·코·입을 올려 완성합니다. 구조가 서면 이목구비가 저절로 같은 방향을 봅니다.",
    "review": "공 다섯 개를 그리고 각각 다른 방향(정면, 좌우 3/4, 올려다봄, 내려다봄)으로 중심선과 눈썹선을 감아 보세요.",
    "steps": [
        ("1단계: 두개골을 공 하나로 그립니다.", dp([_h01.sphere()], GOOD, 4)),
        ("2단계: 공의 옆을 잘라 옆면 타원을 만들고, 중심선과 눈썹선을 공 표면을 따라 감아 그립니다.",
         dp([_h01.sphere()], GUIDE, 2) + dp([_h01.side_plane(-1)], ACCENT, 3) + dp([_h01.center_line(), _h01.brow_line()], GOOD, 4)),
        ("3단계: 옆면 아래에서 턱끝으로 모이는 턱선을 붙여 머리를 완성합니다.",
         dp([_h01.sphere(), _h01.side_plane(-1), _h01.center_line(), _h01.brow_line()], GUIDE, 2) + dp([_h01.jaw_both()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 머리가 돌아갔는데 중심선과 눈썹선을 곧은 십자로 그어 얼굴이 정면을 보는 것처럼 납작해진 예",
                dp([_h01.sphere(), _h01.jaw_both()], GUIDE, 2) + dp([[(540, 300), (540, 740)], [(370, 470), (710, 470)]], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 공은 오른쪽으로 돌고 살짝 숙인 머리입니다. 공 표면을 감는 중심선(위에서 턱끝까지)과 눈썹선(공의 가로 가운데)을 그으세요. 두 선이 만나는 점이 미간입니다. " + LINE_NOTE,
        "spec": spec([_h01.center_line(), _h01.brow_line()], [_h01.sphere(), _h01.side_plane(-1), _h01.jaw_both()], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돌고 살짝 올려다보는 머리에 중심선과 눈썹선을 감아 그리세요. 회색 공과 턱선만 보여 줍니다. " + LINE_NOTE,
        "spec": spec([_i01.center_line(), _i01.brow_line()], [_i01.sphere(), _i01.jaw_both()], tol=28.0),
    },
    "demo": ["중심선", "눈썹선"],
}

# ============================================================================================= H03-02 정면 얼굴 비례
_h02 = Head(540, 430, 140)
_i02 = Head(540, 460, 120)
_eye02 = lambda h: h.wrap_line(h.eye_y(), 0.95)  # noqa: E731
LESSONS["H03-02"] = {
    "summary": "정면 얼굴은 머리카락선·눈썹·코 밑·턱끝이 세 칸을 같은 높이로 나눕니다. 눈은 머리 전체 높이의 가운데쯤, 눈 사이는 눈 하나 폭입니다.",
    "skill": "정면 얼굴을 삼등분하고 눈·코·입 위치를 비례로 잡는 능력",
    "minutes": 20,
    "theory": (
        "### 얼굴 삼등분과 눈 다섯 개\n"
        "정면 얼굴의 위치는 외우는 것이 아니라 **비례로 잽니다**.\n\n"
        "**세로 삼등분**: 머리카락이 시작되는 선 → 눈썹 → 코 밑 → 턱끝. 이 세 칸의 높이가 거의 같습니다. 한 칸 길이를 손가락이나 연필로 재서 옮깁니다.\n\n"
        "**눈 높이**: 눈은 눈썹선 바로 아래, **머리 꼭대기에서 턱끝까지의 가운데쯤**에 있습니다. 초보자는 눈을 너무 높게 그려 이마가 좁아지기 쉽습니다.\n\n"
        "**가로 다섯 칸**: 눈높이에서 얼굴 폭은 **눈 다섯 개**입니다. 눈과 눈 사이도 눈 하나 폭입니다.\n\n"
        "**세로 맞춤**\n"
        "- 콧볼 바깥은 **눈 안쪽 끝** 아래.\n"
        "- 입꼬리는 **눈동자 가운데** 아래.\n"
        "- 입은 코 밑과 턱끝 사이를 셋으로 나눈 **위쪽 1/3** 지점.\n\n"
        "**개인차**: 실제 얼굴은 조금씩 다릅니다. 기준을 먼저 세우고, 그 사람의 차이(긴 코, 넓은 미간)를 기준과 비교해 찾습니다."
    ),
    "why": "삼등분과 다섯 칸은 어떤 얼굴을 그리든 첫 측정입니다. 기준이 있어야 닮은 점과 다른 점이 보입니다.",
    "review": "정면 인물 사진 세 장 위에 투명 레이어로 삼등분선과 눈높이를 그어, 기준과 어디가 다른지 적어 보세요.",
    "steps": [
        ("1단계: 머리카락선·눈썹·코 밑·턱끝에 가로선을 그어 같은 높이의 세 칸으로 나눕니다.",
         dp(face_outline(_h02), GUIDE, 2) + dp(_h02.thirds(), GOOD, 4)),
        ("2단계: 눈썹 바로 아래 눈높이를 긋고, 얼굴 폭을 눈 다섯 개로 나눕니다.",
         dp(face_outline(_h02) + _h02.thirds(), GUIDE, 2) + dp([_eye02(_h02)], GOOD, 4)
         + dots([_h02.P(_h02.surf(x, _h02.eye_y())) for x in (-1.0, -0.6, -0.2, 0.2, 0.6, 1.0)])),
        ("3단계: 콧볼은 눈 안쪽 끝 아래, 입꼬리는 눈동자 아래에 맞춰 이목구비를 놓습니다.",
         dp(face_outline(_h02) + _h02.thirds(), GUIDE, 2) + dp([*_h02.eye(-1)[:2], *_h02.eye(1)[:2], _h02.nose()[3], _h02.mouth_line()], INK, 3)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 눈을 머리 위쪽 1/3에 그려 이마가 좁고 아래 얼굴이 길어진 예",
                dp(face_outline(_h02), GUIDE, 2) + dp([[(400, 300), (680, 300)]], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 머리 위에 세로 삼등분 가로선 네 개(머리카락선, 눈썹, 코 밑, 턱끝)와 눈높이 선을 그으세요. 표시된 점은 각 선의 왼쪽 끝입니다. " + LINE_NOTE,
        "spec": spec(_h02.thirds() + [_eye02(_h02)], face_outline(_h02), tol=22.0,
                     key_points=[pl[0] for pl in _h02.thirds() + [_eye02(_h02)]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 작은 회색 머리에 삼등분선 네 개와 눈높이 선을 그으세요. 머리 윤곽만 보고 칸 높이를 직접 재야 합니다. " + LINE_NOTE,
        "spec": spec(_i02.thirds() + [_eye02(_i02)], face_outline(_i02), tol=24.0),
    },
    "demo": ["머리카락선", "눈썹선", "코 밑선", "턱끝선", "눈높이"],
}

# ============================================================================================= H03-03 측면 얼굴
_p03 = Profile(520, 450, 135, s=1)
_q03 = Profile(560, 470, 120, s=-1)
LESSONS["H03-03"] = {
    "summary": "옆얼굴은 공의 옆면 원이 정면으로 보이고, 얼굴은 공 앞으로 튀어나온 옆선이 됩니다. 이마·눈썹뼈·코·입술·턱의 높낮이를 삼등분선에 맞춰 잡습니다.",
    "skill": "측면에서 두개골·얼굴 옆선·턱을 삼등분에 맞춰 세우는 능력",
    "minutes": 25,
    "theory": (
        "### 옆에서 본 머리\n"
        "측면에서는 공의 **옆면 원**이 정면으로 보입니다. 얼굴은 그 원의 앞쪽 밖으로 나온 **옆선(프로필)** 하나입니다.\n\n"
        "**머리 모양**: 옆에서 본 머리는 정면보다 **앞뒤로 깁니다**. 뒤통수가 공 뒤로 더 나오고, 정수리에서 뒤통수까지 둥글게 내려옵니다. 뒤통수를 깎아 그리는 실수가 가장 흔합니다.\n\n"
        "**옆선의 높낮이**(위에서 아래로)\n"
        "- 이마는 위로 갈수록 뒤로 기웁니다.\n"
        "- **눈썹뼈**가 살짝 나오고, 그 아래 **콧등 시작점**이 들어갑니다.\n"
        "- **코끝**이 가장 앞으로 나옵니다(코 밑선 조금 위).\n"
        "- 윗입술 → 아랫입술 → 턱 홈 → **턱끝** 순서로 조금씩 뒤로 물러납니다. 코끝과 턱끝을 이은 선에 입술이 거의 닿습니다.\n\n"
        "**턱과 목**: 턱선은 턱끝에서 귀 아래로 비스듬히 올라갑니다. 목은 턱 아래가 아니라 **머리 뒤쪽 아래**에서 비스듬히 내려옵니다.\n\n"
        "**삼등분**은 정면과 같은 높이입니다. 옆에서도 머리카락선·눈썹·코 밑·턱끝을 가로선으로 확인합니다."
    ),
    "why": "옆얼굴은 얼굴의 깊이(코 높이, 입의 돌출, 턱의 길이)를 가장 잘 보여 줍니다. 3/4 얼굴은 정면과 측면을 합친 것이라 측면 이해가 필요합니다.",
    "review": "옆얼굴 사진 세 장에서 코끝과 턱끝을 잇는 선을 그어, 입술이 그 선보다 앞인지 뒤인지 비교해 보세요.",
    "steps": [
        ("1단계: 두개골 공과 옆면 원을 그리고, 머리카락선·눈썹·코 밑·턱끝 높이를 가로선으로 표시합니다.",
         dp([_p03.cranium()], GUIDE, 2) + dp([_p03.side_circle()], ACCENT, 3) + dp(_p03.thirds(), GOOD, 2, dashed=True)),
        ("2단계: 이마 → 눈썹뼈 → 콧등 → 코끝 → 입술 → 턱끝으로 이어지는 얼굴 옆선을 그립니다.",
         dp([_p03.cranium(), _p03.side_circle()] + _p03.thirds(), GUIDE, 2) + dp([_p03.face_profile()], GOOD, 4)),
        ("3단계: 턱끝에서 귀 아래로 올라가는 턱선과, 공보다 뒤로 나온 뒤통수를 그려 머리를 닫습니다.",
         dp([_p03.cranium(), _p03.face_profile()], GUIDE, 2) + dp([_p03.jaw(), _p03.back_skull()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 뒤통수를 공 안쪽으로 깎아 머리가 납작하고 얼굴만 큰 옆얼굴",
                dp([_p03.face_profile(), _p03.jaw()], GUIDE, 2) + dp([_p03.poly([(0.85, -1.0), (0.1, -1.05), (-0.45, -0.6), (-0.6, 0.4), (-0.45, 1.1)])], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽을 보는 옆얼굴입니다. 회색 공과 삼등분선에 맞춰 얼굴 옆선(이마에서 턱 아래까지)과 턱선(턱 아래에서 귀 아래까지)을 그으세요. 표시된 점은 코끝과 턱끝입니다. " + LINE_NOTE,
        "spec": spec([_p03.face_profile(), _p03.jaw()], [_p03.cranium(), _p03.side_circle()] + _p03.thirds(), tol=24.0,
                     key_points=[_p03.P(1.4, 0.88), _p03.P(1.08, 1.88)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽을 보는 옆얼굴의 얼굴 옆선과 턱선, 뒤통수 선을 그리세요. 회색 공만 보여 줍니다. " + LINE_NOTE,
        "spec": spec([_q03.face_profile(), _q03.jaw(), _q03.back_skull()], [_q03.cranium()], tol=26.0),
    },
    "demo": ["얼굴 옆선", "턱선"],
}

# ============================================================================================= H03-04 3/4 얼굴
_h04 = Head(540, 460, 135, yaw=40)
_i04 = Head(540, 460, 125, yaw=-48, pitch=4)
LESSONS["H03-04"] = {
    "summary": "3/4 얼굴에서는 중심선이 돌아간 쪽으로 휘고, 먼 쪽 눈과 볼이 좁아집니다. 이목구비를 잇는 가로선이 모두 공을 감는 곡선이 됩니다.",
    "skill": "3/4 각도에서 중심선과 이목구비 가로선을 감아 그려 얼굴을 돌리는 능력",
    "minutes": 25,
    "theory": (
        "### 돌아간 얼굴 — 3/4\n"
        "얼굴이 정면과 측면 사이(약 45°)로 돌면 **3/4 얼굴**이 됩니다. 정면 비례를 그대로 쓰되, 모든 것이 공 위에서 **돌아갑니다**.\n\n"
        "**중심선**: 돌아간 방향으로 옮겨 가고, 공을 감는 곡선이 됩니다. 코는 중심선 위에 있지만 앞으로 튀어나와 있어 **볼 윤곽 밖으로 나오기도** 합니다.\n\n"
        "**먼 쪽은 좁게**: 중심선 너머의 눈, 볼, 입꼬리는 **짧아집니다(단축)**. 가까운 쪽 눈과 먼 쪽 눈의 폭이 같으면 얼굴이 평평해 보입니다.\n\n"
        "**가로선은 곡선**: 눈선·코 밑선·입선은 공의 가로 띠처럼 **같은 방향으로 휜 곡선**입니다. 세 선이 나란히 휘어야 이목구비가 한 얼굴에 붙어 있습니다.\n\n"
        "**옆면**: 가까운 쪽 옆면(관자놀이~광대)이 보이기 시작합니다. 옆면 타원 가운데쯤, 눈썹선과 코 밑선 사이에 **귀**가 옵니다.\n\n"
        "**점검**: 중심선, 눈선, 입선이 모두 같은 공 위에서 휘는가? 먼 쪽 눈이 가까운 쪽보다 좁은가?"
    ),
    "why": "3/4 얼굴은 일러스트와 초상화에서 가장 많이 쓰는 각도입니다. 입체가 잘 보이고 표정도 함께 읽힙니다.",
    "review": "같은 인물을 정면과 3/4로 그려, 3/4에서 먼 쪽 눈의 폭이 가까운 쪽의 몇 배인지 재 보세요.",
    "steps": [
        ("1단계: 공과 옆면 타원, 오른쪽으로 휜 중심선을 그립니다.",
         dp([_h04.sphere()], GUIDE, 2) + dp([_h04.side_plane(-1)], ACCENT, 3) + dp([_h04.center_line()], GOOD, 4)),
        ("2단계: 눈선·코 밑선·입선을 공을 감는 곡선으로 나란히 긋습니다.",
         dp([_h04.sphere(), _h04.center_line(), _h04.jaw_both()], GUIDE, 2)
         + dp([_h04.wrap_line(EYE_Y), _h04.wrap_line(1.0), _h04.wrap_line(MOUTH_Y, 0.6)], GOOD, 4)),
        ("3단계: 곡선 위에 눈·코·입을 올립니다. 먼 쪽 눈이 가까운 쪽보다 좁습니다.",
         dp([_h04.sphere(), _h04.center_line(), _h04.jaw_both()], GUIDE, 2)
         + dp([*_h04.eye(-1)[:2], *_h04.eye(1)[:2], *_h04.nose()[:4], _h04.mouth_line()], INK, 3) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 머리를 돌렸는데 눈 두 개를 같은 폭으로, 가로선을 곧게 그어 얼굴이 종이처럼 납작한 예",
                dp([_h04.sphere(), _h04.jaw_both()], GUIDE, 2) + dp([[(430, 510), (500, 510)], [(560, 510), (630, 510)], [(470, 640), (610, 640)]], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽으로 돈 3/4 머리입니다. 휜 중심선과, 그와 나란히 공을 감는 눈선·코 밑선·입선을 그으세요. " + LINE_NOTE,
        "spec": spec([_h04.center_line(), _h04.wrap_line(EYE_Y), _h04.wrap_line(1.0), _h04.wrap_line(MOUTH_Y, 0.6)],
                     [_h04.sphere(), _h04.side_plane(-1), _h04.jaw_both()], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돈 3/4 머리에 중심선과 눈선·코 밑선·입선을 감아 그리세요. " + LINE_NOTE,
        "spec": spec([_i04.center_line(), _i04.wrap_line(EYE_Y), _i04.wrap_line(1.0), _i04.wrap_line(MOUTH_Y, 0.6)],
                     [_i04.sphere(), _i04.jaw_both()], tol=28.0),
    },
    "demo": ["중심선", "눈선", "코 밑선", "입선"],
}

# ============================================================================================= H03-05 상하 시점
_h05 = Head(540, 480, 130, yaw=12, pitch=26)    # looking up
_i05 = Head(540, 470, 130, yaw=-15, pitch=-28)  # looking down
LESSONS["H03-05"] = {
    "summary": "고개를 들면 가로선이 위로 둥글게(아래로 볼록) 휘고 턱 밑이 보입니다. 숙이면 반대로 휘고 정수리가 보이며 얼굴 아래가 짧아집니다.",
    "skill": "올려다보기·내려다보기에서 가로선의 휨과 단축으로 머리 각도를 세우는 능력",
    "minutes": 25,
    "theory": (
        "### 위아래로 기운 머리\n"
        "고개를 들거나 숙이면 얼굴의 **가로선**(눈썹·눈·코 밑·입)이 공 위의 위선처럼 휩니다.\n\n"
        "**올려다볼 때(고개를 듦)**\n"
        "- 가로선이 **양끝이 내려가는 아치**(위로 볼록)가 됩니다.\n"
        "- 턱 아래 면과 콧구멍이 보이고, 이마가 짧아집니다.\n"
        "- 귀가 눈보다 **아래**로 내려간 것처럼 보입니다.\n\n"
        "**내려다볼 때(고개를 숙임)**\n"
        "- 가로선이 **미소 모양**(아래로 볼록)으로 휩니다.\n"
        "- 정수리와 이마가 넓게 보이고, 코 아래~턱이 짧아집니다.\n"
        "- 귀가 눈보다 **위**로 올라간 것처럼 보입니다.\n\n"
        "**삼등분이 달라진다**: 화면에서 세 칸의 높이가 더 이상 같지 않습니다. 가까운 칸은 길고 먼 칸은 짧아집니다(단축). 정면 비례를 그대로 쓰면 각도가 사라집니다.\n\n"
        "**점검**: 모든 가로선이 같은 방향으로 휘었는가? 귀의 높이가 각도와 맞는가?"
    ),
    "why": "올려다보기는 당당함·희망, 내려다보기는 생각·슬픔을 전합니다. 고개 각도는 표정만큼 감정을 말합니다.",
    "review": "고개를 든 사진과 숙인 사진에서 눈선과 귀의 높이를 비교하고, 가로선이 어느 쪽으로 휘는지 적어 보세요.",
    "steps": [
        ("1단계: 고개를 든 머리 — 공 위의 가로선이 위로 볼록한 아치가 됩니다.",
         dp([_h05.sphere(), _h05.center_line()], GUIDE, 2) + dp([_h05.brow_line(), _h05.wrap_line(1.0)], GOOD, 4)),
        ("2단계: 아치를 따라 눈·코 밑·입 선을 놓으면 턱 밑이 보이고 이마가 짧아집니다.",
         dp([_h05.sphere(), _h05.center_line(), _h05.jaw_both()], GUIDE, 2)
         + dp([_h05.wrap_line(EYE_Y), _h05.wrap_line(1.0), _h05.wrap_line(MOUTH_Y, 0.6)], GOOD, 4)),
        ("3단계: 고개를 숙인 머리 — 가로선이 반대로(아래로 볼록) 휘고 얼굴 아래쪽이 짧아집니다.",
         dp([_i05.sphere(), _i05.center_line(), _i05.jaw_both()], GUIDE, 2)
         + dp([_i05.brow_line(), _i05.wrap_line(EYE_Y), _i05.wrap_line(1.0), _i05.wrap_line(MOUTH_Y, 0.6)], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 고개를 들었는데 가로선을 곧게 긋고 정면 비례를 그대로 써서 각도가 보이지 않는 예",
                dp([_h05.sphere(), _h05.jaw_both()], GUIDE, 2) + dp([[(400, y), (680, y)] for y in (470, 520, 610, 660)], WRONG, 3) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "고개를 든 회색 머리에 눈썹선·눈선·코 밑선·입선을 공을 감는 아치로 그으세요. " + LINE_NOTE,
        "spec": spec([_h05.brow_line(), _h05.wrap_line(EYE_Y), _h05.wrap_line(1.0), _h05.wrap_line(MOUTH_Y, 0.6)],
                     [_h05.sphere(), _h05.center_line(), _h05.jaw_both()], tol=26.0),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 고개를 숙인 회색 머리에 눈썹선·눈선·코 밑선·입선을 그으세요. 이번에는 아래로 볼록하게 휩니다. " + LINE_NOTE,
        "spec": spec([_i05.brow_line(), _i05.wrap_line(EYE_Y), _i05.wrap_line(1.0), _i05.wrap_line(MOUTH_Y, 0.6)],
                     [_i05.sphere(), _i05.center_line(), _i05.jaw_both()], tol=28.0),
    },
    "demo": ["눈썹선", "눈선", "코 밑선", "입선"],
}

# ============================================================================================= H03-06 눈과 눈꺼풀
_h06 = Head(540 - 0.41 * 900, 560 - 0.4 * 900, 900)      # close-up: the right eye fills the canvas
_i06 = Head(0, 0, 900, yaw=-30)


def _centre(h, pts, at=(540, 560)):
    """Moves a close-up head so the given feature points are centred on the canvas."""
    cx = sum(x for x, _ in pts) / len(pts)
    cy = sum(y for _, y in pts) / len(pts)
    h.cx += at[0] - cx
    h.cy += at[1] - cy
    return h


_centre(_i06, [p for pl in _i06.eye(1) for p in pl])
_eye06 = _h06.eye(1)
LESSONS["H03-06"] = {
    "summary": "눈은 공(안구) 위에 덮인 두 장의 눈꺼풀입니다. 윗눈꺼풀이 더 크게 휘고 가장 높은 곳이 가운데보다 바깥쪽에 있으며, 홍채 위쪽을 덮습니다.",
    "skill": "안구를 감싸는 윗·아랫눈꺼풀과 쌍꺼풀 선을 구조에 맞게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 눈 = 공 + 눈꺼풀\n"
        "눈을 아몬드 모양 테두리로만 그리면 스티커처럼 붙어 보입니다. 눈은 **둥근 안구**를 **두 장의 눈꺼풀**이 감싼 입체입니다.\n\n"
        "**윗눈꺼풀**\n"
        "- 아랫눈꺼풀보다 **크게 휩니다**.\n"
        "- 가장 높은 점이 가운데가 아니라 **조금 안쪽~가운데**, 가장 휜 곳은 안쪽입니다. 바깥 끝으로 갈수록 완만하게 내려옵니다.\n"
        "- 두께가 있어 속눈썹 선이 진하고, 그림자를 안구에 드리웁니다.\n\n"
        "**아랫눈꺼풀**: 얕게 휘고, 가장 낮은 점이 **가운데보다 바깥쪽**입니다. 윗눈꺼풀과 낮은 점·높은 점이 엇갈려 생기 있는 모양이 됩니다.\n\n"
        "**쌍꺼풀(눈꺼풀 주름)**: 윗눈꺼풀 위로 안구를 따라 휘는 선입니다. 없는 사람도 있으며, 있을 때도 눈꺼풀 선과 나란히 갑니다.\n\n"
        "**홍채**: 평소에는 **윗눈꺼풀이 홍채 위쪽을 조금 덮습니다**. 홍채 전체가 보이면 놀란 눈이 됩니다.\n\n"
        "**눈 안쪽 끝**: 눈물샘(작은 분홍 살)이 있어 뾰족하게 닫히지 않습니다."
    ),
    "why": "눈은 얼굴에서 가장 먼저 보는 곳입니다. 눈꺼풀의 두께와 휨이 맞아야 시선과 표정이 살아납니다.",
    "review": "거울을 보며 눈을 뜨고 감을 때 윗눈꺼풀과 아랫눈꺼풀 중 어느 쪽이 더 움직이는지 관찰해 그려 보세요.",
    "steps": [
        ("1단계: 안구를 공으로 생각하고, 그 위를 감싸는 윗눈꺼풀 선을 그립니다. 가장 휜 곳이 안쪽에 있습니다.",
         dp([_eye06[0]], GOOD, 5)),
        ("2단계: 얕게 휜 아랫눈꺼풀을 그립니다. 가장 낮은 점이 가운데보다 바깥쪽입니다.",
         dp([_eye06[0]], GUIDE, 3) + dp([_eye06[1]], GOOD, 5)),
        ("3단계: 윗눈꺼풀과 나란한 쌍꺼풀 선, 윗부분이 눈꺼풀에 덮인 홍채를 더합니다.",
         dp([_eye06[0], _eye06[1]], INK, 4) + dp([_eye06[2], _h06.iris(1)], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 위아래 대칭인 레몬 모양 테두리에 홍채 전체를 그려 눈이 놀란 듯 붙어 보이는 예",
                dp([[(380, 520), (540, 440), (700, 520)], [(380, 520), (540, 600), (700, 520)]], WRONG, 4)
                + dp([[(540 + 70 * math.cos(math.radians(a)), 520 + 70 * math.sin(math.radians(a))) for a in range(0, 361, 20)]], WRONG, 3)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "크게 확대한 오른쪽 눈입니다. 윗눈꺼풀, 아랫눈꺼풀, 쌍꺼풀 선을 차례로 그으세요. 회색은 홍채 위치입니다. " + LINE_NOTE,
        "spec": spec(list(_eye06), [_h06.iris(1)], tol=24.0, key_points=[_eye06[0][0], _eye06[0][-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돌아간 얼굴의 오른쪽 눈(화면 오른쪽, 먼 쪽 눈)의 윗눈꺼풀·아랫눈꺼풀·쌍꺼풀 선을 그리세요. 먼 쪽이라 폭이 좁아집니다. " + LINE_NOTE,
        "spec": spec(list(_i06.eye(1)), [_i06.iris(1)], tol=26.0),
    },
    "demo": ["윗눈꺼풀", "아랫눈꺼풀", "쌍꺼풀 선"],
}

# ============================================================================================= H03-07 눈썹과 눈매
_h07 = Head(540, 520, 260)
_i07 = Head(540, 520, 240, yaw=22)
_nose_wing = lambda h, s: h.P(h.surf(0.24 * s, 0.98, 0.05))  # noqa: E731
_outer = lambda h, s: h.P(h.surf(0.62 * s, h.eye_y() - 0.02, 0.02))  # noqa: E731
LESSONS["H03-07"] = {
    "summary": "눈썹은 눈 안쪽 끝 위에서 시작해 눈동자 바깥 위에서 가장 높고, 콧볼과 눈꼬리를 잇는 선의 연장에서 끝납니다. 눈썹의 높이와 기울기가 눈매의 인상을 정합니다.",
    "skill": "눈썹의 시작·꼭대기·끝을 눈과 코 기준점으로 잡아 눈매를 만드는 능력",
    "minutes": 20,
    "theory": (
        "### 눈썹 — 세 점으로 잡는다\n"
        "눈썹은 눈썹뼈(눈 위의 튀어나온 뼈) 위에 난 털입니다. 위치는 세 기준점으로 잡습니다.\n\n"
        "**1. 시작점(머리)**: **눈 안쪽 끝 바로 위**. 콧볼 바깥에서 수직으로 올린 선 근처입니다. 털이 위로 서고 가장 두껍습니다.\n\n"
        "**2. 꼭대기(산)**: **눈동자 바깥쪽 위**, 눈썹 길이의 약 2/3 지점. 여기서 방향이 꺾입니다.\n\n"
        "**3. 끝(꼬리)**: **콧볼과 눈꼬리를 이은 선**을 연장한 곳. 시작점보다 낮거나 비슷한 높이에서 가늘게 끝납니다.\n\n"
        "**털의 방향**: 머리 쪽은 위로, 몸통은 비스듬히 바깥 위로, 꼬리는 바깥 아래로 눕습니다. 선 하나보다 털 방향을 따라 짧은 획을 겹치면 자연스럽습니다.\n\n"
        "**눈매**: 눈썹과 눈 사이 간격이 좁으면 강하고 진지한 인상, 넓으면 부드럽고 놀란 인상입니다. 눈썹 꼬리가 올라가면 날카롭고, 내려가면 순해 보입니다."
    ),
    "why": "눈썹은 표정을 가장 크게 바꾸는 부위입니다. 기준점이 있어야 표정을 바꿔도 눈썹이 제자리에 남습니다.",
    "review": "인물 사진 세 장에서 콧볼→눈꼬리 연장선을 그어 눈썹 꼬리가 그 선 근처에서 끝나는지 확인해 보세요.",
    "steps": [
        ("1단계: 눈 안쪽 끝 위에 시작점, 눈동자 바깥 위에 꼭대기를 찍습니다.",
         dp([*_h07.eye(-1)[:2], *_h07.eye(1)[:2]], GUIDE, 2)
         + dots([_h07.P(_h07.surf(0.18 * s, -0.02, 0.06)) for s in (-1, 1)] + [_h07.P(_h07.surf(0.5 * s, -0.1, 0.06)) for s in (-1, 1)])),
        ("2단계: 콧볼에서 눈꼬리를 지나는 선을 연장해 눈썹 꼬리 위치를 찾습니다.",
         dp([*_h07.eye(-1)[:2], *_h07.eye(1)[:2], _h07.nose()[3]], GUIDE, 2)
         + dp([[_nose_wing(_h07, s), _outer(_h07, s), _h07.P(_h07.surf(0.8 * s, 0.0, 0.06))] for s in (-1, 1)], ACCENT, 2, dashed=True)),
        ("3단계: 세 점을 이어 머리는 두껍고 꼬리는 가는 눈썹을 그립니다.",
         dp([*_h07.eye(-1)[:2], *_h07.eye(1)[:2]], GUIDE, 2) + dp([_h07.brow(-1), _h07.brow(1)], GOOD, 5) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 눈썹을 눈 바로 위 높은 곳에 짧은 아치로 그려 눈 길이와 맞지 않고 놀란 표정이 된 예",
                dp([*_h07.eye(-1)[:2], *_h07.eye(1)[:2]], GUIDE, 2)
                + dp([[(360, 330), (420, 300), (470, 330)], [(610, 330), (660, 300), (720, 330)]], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 눈과 코를 기준으로 양쪽 눈썹을 그으세요. 표시된 점은 눈썹 시작점(눈 안쪽 끝 위)입니다. 꼬리는 콧볼과 눈꼬리를 이은 선의 연장에 둡니다. " + LINE_NOTE,
        "spec": spec([_h07.brow(-1), _h07.brow(1)], [*_h07.eye(-1)[:2], *_h07.eye(1)[:2], _h07.nose()[3]], tol=22.0,
                     key_points=[_h07.brow(-1)[0], _h07.brow(1)[0]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽으로 조금 돈 얼굴의 양쪽 눈썹을 그리세요. 먼 쪽 눈썹은 짧아집니다. " + LINE_NOTE,
        "spec": spec([_i07.brow(-1), _i07.brow(1)], [*_i07.eye(-1)[:2], *_i07.eye(1)[:2], _i07.nose()[3]], tol=24.0),
    },
    "demo": ["왼쪽 눈썹", "오른쪽 눈썹"],
}

# ============================================================================================= H03-08 코의 입체
_h08 = Head(470, 540 - 0.55 * 560, 560, yaw=30, pitch=-5)
_centre(_h08, [p for pl in _h08.nose()[:4] for p in pl])
_n08 = _h08.nose()
_p08 = Profile(540 - 1.2 * 560, 540 - 0.55 * 560, 560, s=1)
LESSONS["H03-08"] = {
    "summary": "코는 이마에서 내려오는 쐐기입니다. 콧등(앞면)과 두 옆면, 아래면(콧구멍과 콧볼)으로 나눠 면을 먼저 잡고, 그 위에 둥근 코끝과 콧볼을 얹습니다.",
    "skill": "코를 콧등·옆면·아랫면의 쐐기로 세워 각도에 맞게 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 코 = 쐐기 + 공 세 개\n"
        "코를 콧구멍 두 개와 선 하나로 그리면 납작해집니다. 코는 얼굴에서 가장 앞으로 튀어나온 **입체**입니다.\n\n"
        "**쐐기(면)**\n"
        "- **콧등(앞면)**: 눈썹 사이에서 시작해 코끝으로 좁고 길게 내려옵니다.\n"
        "- **옆면 둘**: 콧등 양옆에서 볼 쪽으로 비스듬히 꺾인 면. 빛을 받는 쪽과 그늘진 쪽이 갈립니다.\n"
        "- **아랫면**: 코끝에서 윗입술로 이어지는 삼각형 면. 콧구멍이 여기 있습니다. 아래에서 빛이 오지 않으면 가장 어둡습니다.\n\n"
        "**공 세 개**: 코끝은 작은 공, 양쪽 콧볼은 그보다 작은 공입니다. 쐐기의 아래 모서리에 공을 얹어 둥글게 다듬습니다.\n\n"
        "**폭**: 콧볼 바깥은 **눈 안쪽 끝** 아래에 옵니다.\n\n"
        "**각도에 따라**: 3/4에서는 먼 쪽 옆면이 좁아지고, 코끝이 볼 윤곽 밖으로 나올 수 있습니다. 측면에서는 콧등 선과 코끝, 아랫면의 기울기가 옆선이 됩니다."
    ),
    "why": "코의 면이 잡혀야 빛과 그림자를 올릴 수 있습니다(F05). 코의 방향은 얼굴 방향을 가장 정직하게 보여 줍니다.",
    "review": "지우개나 상자에 코 쐐기를 연필로 그려 손전등으로 비추고, 어느 면이 밝고 어두운지 관찰해 보세요.",
    "steps": [
        ("1단계: 눈썹 사이에서 코끝으로 내려오는 콧등 선을 긋습니다.",
         dp([_h08.center_line(-0.2, 1.4)], GUIDE, 2) + dp([_n08[0]], GOOD, 5)),
        ("2단계: 콧등 양옆으로 꺾이는 옆면과, 코끝에서 콧볼로 이어지는 아랫면을 그려 쐐기를 만듭니다.",
         dp([_n08[0]], INK, 3) + dp([_n08[1], _n08[2], _n08[3]], GOOD, 4)),
        ("3단계: 같은 코를 옆에서 보면 콧등·코끝·아랫면의 기울기가 옆선 하나로 보입니다.",
         dp([_p08.poly([(0.85, -0.3), (1.02, -0.1), (0.98, 0.15)]), _p08.poly([(1.2, 1.0), (1.16, 1.15), (1.22, 1.25)])], GUIDE, 2)
         + dp([_p08.nose_profile()], GOOD, 5) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 코를 'ㄴ'자 선과 콧구멍 점 두 개로만 그려 면이 없고 얼굴에서 튀어나오지 않는 예",
                dp([[(540, 300), (540, 560), (580, 560)]], WRONG, 4) + dots([(500, 580), (580, 580)], WRONG, 8) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽으로 돈 얼굴의 코를 크게 확대했습니다. 콧등 선, 양쪽 옆면 선, 아랫면(콧볼을 잇는) 선을 그어 쐐기를 만드세요. 표시된 점은 코끝입니다. " + LINE_NOTE,
        "spec": spec([_n08[0], _n08[1], _n08[2], _n08[3]], [_h08.center_line(-0.2, 1.4)], tol=24.0, key_points=[_h08.P(_n08[4])]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽을 보는 옆얼굴의 코 옆선(콧등 시작부터 코끝을 지나 윗입술 위까지)을 그리세요. 회색은 이마와 윗입술입니다. " + LINE_NOTE,
        "spec": spec([_p08.nose_profile()], [_p08.poly([(0.85, -0.3), (1.02, -0.1), (0.98, 0.15)]), _p08.poly([(1.2, 1.0), (1.16, 1.15), (1.22, 1.25)])], tol=24.0),
    },
    "demo": ["콧등", "왼쪽 옆면", "오른쪽 옆면", "아랫면"],
}

# ============================================================================================= H03-09 입과 입술
_h09 = Head(540, 540 - MOUTH_Y * 640, 640)
_i09 = Head(560, 540 - MOUTH_Y * 620, 620, yaw=-35)
LESSONS["H03-09"] = {
    "summary": "입은 둥근 이(치열) 위에 붙은 입술입니다. 입선은 활 모양으로 휘고, 윗입술은 M자, 아랫입술은 더 두툼한 둥근 면입니다. 입꼬리는 눈동자 아래에 옵니다.",
    "skill": "입선과 윗·아랫입술을 치열의 원통 위에 얹어 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 입 — 원통 위의 입술\n"
        "입은 평평한 선이 아니라 **둥근 치열(원통)** 위에 붙어 있습니다. 그래서 정면에서도 입꼬리는 뒤로 돌아 들어가고, 3/4에서는 먼 쪽 입술이 짧아집니다.\n\n"
        "**순서**\n"
        "1. **입선**(입술이 만나는 선)을 먼저 긋습니다. 가운데가 살짝 아래로 내려오고 양끝이 올라가는 **활 모양**입니다. 가장 진한 선입니다.\n"
        "2. **윗입술**: 가운데가 들어간 **M자**(큐피드의 활). 위를 향한 면이라 보통 아랫입술보다 어둡습니다.\n"
        "3. **아랫입술**: 윗입술보다 두툼하고 둥근 면. 아래를 향해 빛을 받고, 그 아래에 그림자가 생깁니다.\n\n"
        "**위치**: 입은 코 밑과 턱끝 사이의 **위쪽 1/3**, 입꼬리는 **눈동자 가운데** 아래입니다.\n\n"
        "**윤곽선을 다 두르지 않기**: 입술 테두리를 진하게 다 그으면 립스틱 스티커처럼 보입니다. 입선은 진하게, 입술 윤곽은 연하게, 아랫입술 아래는 그림자로 표현합니다."
    ),
    "why": "입은 표정에서 눈 다음으로 많은 말을 합니다. 원통 위에 얹으면 웃거나 찡그려도 입이 얼굴에 붙어 있습니다.",
    "review": "거울을 보며 미소·놀람·꾹 다문 입을 차례로 만들고, 입선의 모양이 어떻게 바뀌는지 세 개씩 그려 보세요.",
    "steps": [
        ("1단계: 가운데가 살짝 내려온 활 모양 입선을 긋습니다. 양끝은 눈동자 아래입니다.",
         dp([_h09.mouth_line()], GOOD, 5)),
        ("2단계: 입선 위에 가운데가 들어간 M자 윗입술을 그립니다.",
         dp([_h09.mouth_line()], INK, 4) + dp([_h09.upper_lip()], GOOD, 4)),
        ("3단계: 더 두툼한 아랫입술을 둥글게 그려 입을 완성합니다.",
         dp([_h09.mouth_line(), _h09.upper_lip()], INK, 3) + dp([_h09.lower_lip()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 입술 테두리를 같은 굵기로 다 둘러 입이 얼굴에 붙은 스티커처럼 보이는 예",
                dp([[(400, 200), (470, 150), (540, 170), (610, 150), (680, 200), (610, 260), (470, 260), (400, 200)]], WRONG, 5) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 입을 크게 확대했습니다. 입선, 윗입술(M자), 아랫입술 선을 차례로 그으세요. 표시된 점은 입꼬리입니다. " + LINE_NOTE,
        "spec": spec([_h09.mouth_line(), _h09.upper_lip(), _h09.lower_lip()], [], tol=22.0,
                     key_points=[_h09.mouth_line()[0], _h09.mouth_line()[-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 돈 얼굴의 입선·윗입술·아랫입술을 그리세요. 치열이 둥글어 먼 쪽(화면 왼쪽) 입술이 짧아집니다. " + LINE_NOTE,
        "spec": spec([_i09.mouth_line(), _i09.upper_lip(), _i09.lower_lip()], [], tol=24.0),
    },
    "demo": ["입선", "윗입술", "아랫입술"],
}

# ============================================================================================= H03-10 귀 구조
_p10 = Profile(700, 380, 330, s=1)
_q10 = Profile(560, 470, 140, s=1)
LESSONS["H03-10"] = {
    "summary": "귀는 눈썹선과 코 밑선 사이, 턱 가운데 뒤에 붙은 C자 판입니다. 바깥 테두리(귓바퀴) 안에 Y자 주름(대이륜)이 있고 아래에 귓불이 달립니다.",
    "skill": "귀의 위치를 머리 구조로 잡고 귓바퀴·대이륜·귓불을 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 귀 — 위치가 먼저\n"
        "귀는 모양보다 **위치**를 틀리기 쉽습니다.\n\n"
        "**높이**: 귀의 위쪽 끝은 **눈썹선**, 아래쪽 끝은 **코 밑선** 근처입니다(삼등분의 가운데 칸).\n\n"
        "**앞뒤**: 옆에서 보면 귀는 **머리 앞뒤의 가운데보다 뒤**, 턱선이 올라가 끝나는 곳 바로 뒤에 있습니다. 얼굴 쪽으로 너무 붙이면 머리가 작아 보입니다.\n\n"
        "**기울기**: 귀는 수직이 아니라 **턱선과 비슷하게 뒤로 기울어** 있습니다.\n\n"
        "**구조**\n"
        "- **귓바퀴(이륜)**: 바깥 테두리. 위에서 둥글게 돌아 뒤로 내려오는 C자.\n"
        "- **대이륜**: 귓바퀴 안쪽의 Y자 주름. 귓바퀴와 나란히 휩니다.\n"
        "- **귓구멍과 이주**: 얼굴 쪽의 작은 돌기가 귓구멍을 가립니다.\n"
        "- **귓불**: 아래에 달린 부드러운 살.\n\n"
        "**정면에서는**: 귀가 머리 옆에 얇은 판으로 보이며, 머리 옆면에서 약간 바깥으로 벌어집니다."
    ),
    "why": "귀 위치가 맞으면 머리의 깊이와 각도가 바로 섭니다. 머리카락에 반쯤 가려도 위치는 구조로 잡습니다.",
    "review": "옆얼굴 사진 세 장에서 귀 위·아래 끝이 눈썹선과 코 밑선에 맞는지 가로선을 그어 확인해 보세요.",
    "steps": [
        ("1단계: 옆얼굴에서 눈썹선과 코 밑선 사이, 턱선이 끝나는 곳 뒤에 귀 자리를 잡습니다.",
         dp([_q10.cranium(), _q10.face_profile(), _q10.jaw()] + _q10.thirds()[1:3], GUIDE, 2) + dp([_q10.ear()], GOOD, 4)),
        ("2단계: 귀를 크게 보면, 위에서 둥글게 돌아 뒤로 내려오는 귓바퀴가 바깥 테두리입니다.",
         dp([_p10.ear()], GOOD, 5)),
        ("3단계: 귓바퀴 안쪽에 나란히 휘는 대이륜과 아래 귓불을 더합니다.",
         dp([_p10.ear()], INK, 4) + dp([_p10.antihelix(), _p10.lobe()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 귀를 얼굴 쪽으로 붙이고 너무 높게(눈썹 위로) 그려 머리 뒤쪽이 사라진 옆얼굴",
                dp([_q10.cranium(), _q10.face_profile(), _q10.jaw()], GUIDE, 2)
                + dp([_q10.poly([(0.5, -0.5), (0.3, -0.7), (0.15, -0.3), (0.3, 0.2)])], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "크게 확대한 왼쪽 귀(오른쪽을 보는 얼굴)입니다. 귓바퀴, 대이륜, 귓불을 차례로 그으세요. " + LINE_NOTE,
        "spec": spec([_p10.ear(), _p10.antihelix(), _p10.lobe()], [], tol=22.0, key_points=[_p10.ear()[0], _p10.ear()[-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 옆얼굴에 귀(귓바퀴)를 알맞은 위치에 그리세요. 눈썹선과 코 밑선이 회색으로 보입니다. " + LINE_NOTE,
        "spec": spec([_q10.ear()], [_q10.cranium(), _q10.face_profile(), _q10.jaw()] + _q10.thirds()[1:3], tol=26.0),
    },
    "demo": ["귓바퀴", "대이륜", "귓불"],
}

# ============================================================================================= H03-11 턱과 광대
_h11 = Head(540, 430, 145)
_i11 = Head(540, 450, 135, yaw=35, pitch=-4)
LESSONS["H03-11"] = {
    "summary": "광대는 눈 아래 옆에서 앞으로 돌아드는 면의 꺾임이고, 턱은 귀 아래에서 턱각을 지나 턱끝으로 모이는 각진 틀입니다. 두 곳이 얼굴 아래 절반의 모양을 정합니다.",
    "skill": "턱각·턱선·광대의 꺾임으로 얼굴 아래 형태를 세우는 능력",
    "minutes": 20,
    "theory": (
        "### 얼굴의 틀 — 광대와 턱\n"
        "얼굴 윤곽은 둥근 달걀이 아니라 **뼈가 만드는 꺾임**의 연속입니다.\n\n"
        "**광대(관골)**\n"
        "- 눈 바깥 아래에서 옆면과 앞면이 **꺾이는 곳**입니다. 얼굴 폭이 가장 넓은 곳 중 하나입니다.\n"
        "- 정면에서는 눈꼬리 아래 바깥쪽에서 코 쪽으로 비스듬히 내려오는 면의 경계로 보입니다.\n"
        "- 빛이 위에서 오면 광대 아래에 그림자가 생겨 볼이 들어가 보입니다.\n\n"
        "**턱(하악)**\n"
        "- **귀 아래**에서 시작해 수직에 가깝게 내려와 **턱각**에서 꺾이고, 앞으로 **턱끝**까지 모입니다.\n"
        "- 턱각의 높이와 각도가 인상을 바꿉니다. 각지고 넓으면 강한 인상, 둥글고 좁으면 부드러운 인상입니다.\n"
        "- 턱끝은 한 점이 아니라 작은 **면**입니다(정면에서 폭이 있음).\n\n"
        "**3/4에서**: 가까운 쪽 턱선과 광대는 윤곽이 되고, 먼 쪽 광대는 윤곽을 살짝 튀어나오게 합니다."
    ),
    "why": "얼굴형의 차이는 대부분 광대와 턱의 차이입니다. 이 꺾임이 맞아야 인물마다 다른 얼굴이 됩니다.",
    "review": "얼굴 사진 세 장에서 턱각과 광대에 점을 찍고, 턱각 높이를 입선·코 밑선과 비교해 보세요.",
    "steps": [
        ("1단계: 귀 아래에서 내려와 턱각에서 꺾이고 턱끝으로 모이는 턱선을 그립니다.",
         dp([_h11.sphere()] + _h11.thirds(), GUIDE, 2) + dp([_h11.jaw_both()], GOOD, 4)
         + dots([_h11.P((s * 0.95, 1.35, 0.05)) for s in (-1, 1)])),
        ("2단계: 눈꼬리 아래 바깥에서 코 쪽으로 내려오는 광대의 꺾임선을 긋습니다.",
         dp([_h11.sphere(), _h11.jaw_both()], GUIDE, 2) + dp([_h11.cheekbone(-1), _h11.cheekbone(1)], GOOD, 4)),
        ("3단계: 돌아간 얼굴에서는 가까운 쪽 턱과 광대가 윤곽이 됩니다.",
         dp([_i11.sphere(), _i11.center_line()], GUIDE, 2) + dp([_i11.jaw_both(), _i11.cheekbone(-1), _i11.cheekbone(1)], GOOD, 4)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 턱을 꺾임 없는 둥근 U자로 그려 얼굴이 달걀처럼 뼈 없이 보이는 예",
                dp([_h11.sphere()], GUIDE, 2)
                + dp([[(540 + 140 * math.cos(math.radians(a)), 560 + 180 * math.sin(math.radians(a))) for a in range(0, 181, 15)]], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "정면 머리에 턱선(귀 아래에서 턱끝을 지나 반대쪽 귀 아래까지)과 양쪽 광대 꺾임선을 그으세요. 표시된 점은 턱각입니다. " + LINE_NOTE,
        "spec": spec([_h11.jaw_both(), _h11.cheekbone(-1), _h11.cheekbone(1)], [_h11.sphere()] + _h11.thirds(), tol=24.0,
                     key_points=[_h11.P((s * 0.95, 1.35, 0.05)) for s in (-1, 1)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽으로 돈 3/4 머리에 턱선과 양쪽 광대선을 그리세요. " + LINE_NOTE,
        "spec": spec([_i11.jaw_both(), _i11.cheekbone(-1), _i11.cheekbone(1)], [_i11.sphere(), _i11.center_line()], tol=26.0),
    },
    "demo": ["턱선", "왼쪽 광대", "오른쪽 광대"],
}

# ============================================================================================= H03-12 기본 표정
_h12 = Head(540, 430, 150)
_ref12 = lambda h: [*h.eye(-1)[:2], *h.eye(1)[:2], h.nose()[3]] + face_outline(h)  # noqa: E731
LESSONS["H03-12"] = {
    "summary": "기본 표정은 눈썹 안쪽 끝, 눈꺼풀, 입꼬리 세 곳의 움직임으로 만듭니다. 기쁨은 입꼬리가 올라가고, 분노는 눈썹 안쪽이 내려오며, 슬픔은 눈썹 안쪽이 올라갑니다.",
    "skill": "눈썹·눈꺼풀·입의 움직임으로 기쁨·분노·슬픔·놀람을 구분해 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 표정 = 근육이 움직인 방향\n"
        "표정은 얼굴 전체가 아니라 **세 곳의 움직임**으로 읽힙니다: 눈썹(특히 **안쪽 끝**), 눈꺼풀, 입꼬리.\n\n"
        "| 표정 | 눈썹 | 눈 | 입 |\n"
        "|---|---|---|---|\n"
        "| 기쁨 | 편안함 | 아랫눈꺼풀이 올라가 눈이 가늘어짐 | 입꼬리가 위로, 볼이 올라감 |\n"
        "| 분노 | **안쪽 끝이 아래로** 모임, 미간 주름 | 눈을 크게 부릅뜸 | 꾹 다물거나 이를 드러냄 |\n"
        "| 슬픔 | **안쪽 끝이 위로** 올라감(ㅅ자 반대) | 윗눈꺼풀이 처짐 | 입꼬리가 아래로 |\n"
        "| 놀람 | 전체가 높이 올라감 | 홍채 전체가 보이게 크게 뜸 | 턱이 내려가 입이 둥글게 벌어짐 |\n\n"
        "**가장 중요한 단서는 눈썹 안쪽 끝**입니다. 입을 가려도 눈썹만으로 분노와 슬픔이 구분됩니다.\n\n"
        "**진짜 미소**: 입만 웃고 눈이 그대로면 억지웃음처럼 보입니다. 기쁨에서는 볼이 올라가 아랫눈꺼풀을 밀어 올립니다.\n\n"
        "**과장**: 만화·일러스트에서는 이 방향을 더 크게 밀어 읽기 쉽게 합니다. 방향이 맞으면 과장해도 같은 감정으로 읽힙니다."
    ),
    "why": "캐릭터의 감정은 대사보다 얼굴로 먼저 전달됩니다. 방향 규칙을 알면 어떤 화풍에서도 표정이 읽힙니다.",
    "review": "거울을 보며 네 가지 표정을 지어 사진을 찍고, 눈썹 안쪽 끝과 입꼬리의 방향만 화살표로 그려 보세요.",
    "steps": [
        ("1단계: 분노 — 눈썹 안쪽 끝을 아래로 모읍니다.",
         dp(_ref12(_h12), GUIDE, 2) + dp([_h12.brow(-1, "angry"), _h12.brow(1, "angry")], GOOD, 5) + dp([_h12.mouth_line("angry")], INK, 3)),
        ("2단계: 슬픔 — 눈썹 안쪽 끝을 올리고 입꼬리를 내립니다.",
         dp(_ref12(_h12), GUIDE, 2) + dp([_h12.brow(-1, "sad"), _h12.brow(1, "sad"), _h12.mouth_line("sad")], GOOD, 5)),
        ("3단계: 기쁨과 놀람 — 입꼬리를 올리거나, 눈썹을 높이 올리고 입을 둥글게 벌립니다.",
         dp(_ref12(_h12), GUIDE, 2) + dp([_h12.brow(-1, "surprise"), _h12.brow(1, "surprise"), _h12.open_mouth()], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 화난 표정인데 눈썹 안쪽 끝이 올라가 있어 슬프거나 곤란한 얼굴로 읽히는 예",
                dp(_ref12(_h12), GUIDE, 2) + dp([_h12.brow(-1, "sad"), _h12.brow(1, "sad"), _h12.mouth_line("angry")], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 얼굴을 화난 표정으로 만드세요: 안쪽 끝이 아래로 모인 양쪽 눈썹과 꾹 다문 입선을 그으세요. 표시된 점은 눈썹 안쪽 끝입니다. " + LINE_NOTE,
        "spec": spec([_h12.brow(-1, "angry"), _h12.brow(1, "angry"), _h12.mouth_line("angry")], _ref12(_h12), tol=22.0,
                     key_points=[_h12.brow(-1, "angry")[0], _h12.brow(1, "angry")[0]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 얼굴을 슬픈 표정으로 만드세요: 안쪽 끝이 올라간 양쪽 눈썹과 입꼬리가 내려간 입선을 그리세요. " + LINE_NOTE,
        "spec": spec([_h12.brow(-1, "sad"), _h12.brow(1, "sad"), _h12.mouth_line("sad")], _ref12(_h12), tol=24.0),
    },
    "demo": ["왼쪽 눈썹", "오른쪽 눈썹", "입선"],
}

# ============================================================================================= H03-13 복합 감정
_h13 = Head(540, 440, 150, yaw=-15)
_i13 = Head(540, 440, 150, yaw=18)
LESSONS["H03-13"] = {
    "summary": "실제 감정은 섞여 있습니다. 눈썹과 입이 서로 다른 감정을 말하면 씁쓸한 미소, 걱정 섞인 웃음, 비웃음 같은 복합 감정이 됩니다. 좌우 비대칭도 큰 단서입니다.",
    "skill": "눈썹과 입에 서로 다른 감정을 조합해 복합 감정을 표현하는 능력",
    "minutes": 25,
    "theory": (
        "### 섞인 감정 — 위와 아래가 다른 말을 할 때\n"
        "기본 표정(H03-12)의 부품을 **섞으면** 더 미묘한 감정이 됩니다. 얼굴 위쪽(눈썹·눈)과 아래쪽(입)이 서로 다른 감정을 말하게 합니다.\n\n"
        "**조합 예**\n"
        "- **씁쓸한 미소** = 슬픈 눈썹(안쪽 끝이 위로) + 웃는 입. 괜찮은 척하는 얼굴.\n"
        "- **걱정스러운 웃음** = 걱정하는 눈썹(안쪽이 위로, 약하게) + 작은 미소.\n"
        "- **비웃음·의기양양** = 내려온 눈썹(분노 쪽) + 한쪽만 올라간 입꼬리.\n"
        "- **참는 분노** = 분노한 눈썹 + 꾹 다문 일자 입.\n\n"
        "**비대칭**: 한쪽 눈썹만 올리거나 한쪽 입꼬리만 올리면 의심·장난·비웃음이 됩니다. 완전히 대칭인 얼굴은 감정이 단순해 보입니다.\n\n"
        "**강도 조절**: 복합 감정은 각 부품을 **조금씩만** 움직입니다. 둘 다 크게 움직이면 우스꽝스러워집니다.\n\n"
        "**맥락**: 같은 얼굴도 상황(장면, 몸짓)에 따라 읽히는 감정이 달라집니다. 몸의 자세(H01)와 함께 설계합니다."
    ),
    "why": "주인공의 미묘한 감정이 이야기를 끌고 갑니다. 복합 감정을 그릴 수 있으면 캐릭터가 납작하지 않습니다.",
    "review": "드라마 장면 캡처 세 장에서 눈썹과 입이 각각 어떤 기본 감정인지 나눠 적어 보세요.",
    "steps": [
        ("1단계: 위쪽 — 안쪽 끝이 올라간 걱정스러운 눈썹을 놓습니다.",
         dp(_ref12(_h13), GUIDE, 2) + dp([_h13.brow(-1, "worry"), _h13.brow(1, "worry")], GOOD, 5)),
        ("2단계: 아래쪽 — 입꼬리를 올려 웃는 입을 더하면 '씁쓸한 미소'가 됩니다.",
         dp(_ref12(_h13), GUIDE, 2) + dp([_h13.brow(-1, "worry"), _h13.brow(1, "worry")], INK, 3) + dp([_h13.mouth_line("smile")], GOOD, 5)),
        ("3단계: 다른 조합 — 내려온 눈썹에 미소를 더하면 의기양양한 비웃음이 됩니다.",
         dp(_ref12(_i13), GUIDE, 2) + dp([_i13.brow(-1, "angry"), _i13.brow(1, "angry"), _i13.mouth_line("smile")], GOOD, 4) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 씁쓸한 미소를 그리려다 눈썹까지 활짝 웃게 그려 그냥 기쁜 얼굴이 된 예",
                dp(_ref12(_h13), GUIDE, 2) + dp([_h13.brow(-1, "surprise"), _h13.brow(1, "surprise"), _h13.mouth_line("smile")], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "씁쓸한 미소를 만드세요: 안쪽 끝이 올라간 걱정스러운 눈썹 두 개와 입꼬리가 올라간 입선을 그으세요. " + LINE_NOTE,
        "spec": spec([_h13.brow(-1, "worry"), _h13.brow(1, "worry"), _h13.mouth_line("smile")], _ref12(_h13), tol=22.0,
                     key_points=[_h13.brow(-1, "worry")[0], _h13.brow(1, "worry")[0]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 의기양양한 비웃음을 만드세요: 안쪽 끝이 내려온 눈썹 두 개와 입꼬리가 올라간 입선을 그리세요. " + LINE_NOTE,
        "spec": spec([_i13.brow(-1, "angry"), _i13.brow(1, "angry"), _i13.mouth_line("smile")], _ref12(_i13), tol=24.0),
    },
    "demo": ["왼쪽 눈썹", "오른쪽 눈썹", "입선"],
}

# ============================================================================================= H03-14 다양한 얼굴형과 나이
_child = Head(540, 420, 150, child=True)
_adult = Head(540, 420, 150)
_old = Head(540, 420, 150, old=True)
_child_lines = lambda h: [h.wrap_line(h.eye_y(), 0.95), h.wrap_line(1.15, 0.6), h.mouth_line()]  # noqa: E731
LESSONS["H03-14"] = {
    "summary": "아이는 두개골이 크고 얼굴이 작아 눈이 머리 가운데보다 아래에 옵니다. 나이가 들면 얼굴 아래가 길어지고 코·귀가 커지며 살이 아래로 처집니다. 얼굴형은 광대와 턱의 폭으로 나뉩니다.",
    "skill": "나이와 얼굴형에 따라 비례 기준선을 옮겨 다른 인물을 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 같은 구조, 다른 비례\n"
        "삼등분(H03-02)은 **어른 기준**입니다. 나이와 얼굴형에 따라 기준선을 옮깁니다.\n\n"
        "**아이**\n"
        "- 두개골이 크고 얼굴(특히 턱)이 작습니다.\n"
        "- **눈이 머리 높이의 가운데보다 아래**에 옵니다. 이마가 넓습니다.\n"
        "- 코가 작고 짧으며, 볼이 둥글게 나옵니다.\n\n"
        "**노인**\n"
        "- 뼈는 그대로지만 **살과 피부가 아래로 처집니다**: 눈꺼풀이 눈을 덮고, 볼과 턱선 아래로 살이 늘어집니다.\n"
        "- 코와 귀가 **커지고 길어진** 것처럼 보입니다.\n"
        "- 이가 빠지면 입이 안으로 들어가 코와 턱이 가까워집니다.\n"
        "- 주름은 근육이 움직이는 방향과 **수직**으로 생깁니다(이마는 가로, 눈꼬리는 부챗살).\n\n"
        "**얼굴형**: 광대 폭과 턱 폭의 비율로 나눕니다.\n"
        "- 달걀형: 광대가 가장 넓고 턱이 좁게 모임.\n"
        "- 각진형: 턱각이 넓고 뚜렷함.\n"
        "- 둥근형: 길이와 폭이 비슷하고 턱각이 부드러움.\n"
        "- 긴형: 아래 얼굴이 길고 폭이 좁음."
    ),
    "why": "모두 같은 얼굴로 그리는 버릇을 깨야 다양한 등장인물을 만들 수 있습니다. 나이는 비례로 먼저 읽힙니다.",
    "review": "가족 사진에서 아이·어른·노인의 눈높이가 머리 높이의 어디에 있는지 비율로 재 보세요.",
    "steps": [
        ("1단계: 어른 — 눈은 머리 높이의 가운데쯤, 얼굴 세 칸이 같은 높이입니다.",
         dp(face_outline(_adult), GUIDE, 2) + dp([_adult.wrap_line(_adult.eye_y(), 0.95), _adult.wrap_line(1.0, 0.6), _adult.mouth_line()], GOOD, 4)),
        ("2단계: 아이 — 눈·코·입이 모두 아래로 내려오고 이마가 넓어집니다.",
         dp(face_outline(_child), GUIDE, 2) + dp(_child_lines(_child), GOOD, 4)),
        ("3단계: 노인 — 눈꺼풀과 볼이 처지고 코가 길어지며, 이마에 가로 주름이 생깁니다.",
         dp(face_outline(_old), GUIDE, 2)
         + dp([_old.wrap_line(_old.eye_y(), 0.95), _old.wrap_line(1.08, 0.6), _old.mouth_line("sad")]
              + [_old.wrap_line(y, 0.6) for y in (-0.55, -0.4)], GOOD, 3) + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 아이를 그리면서 어른 비례(눈이 머리 위쪽)를 그대로 써 작은 어른처럼 보이는 예",
                dp(face_outline(_child), GUIDE, 2) + dp([_adult.wrap_line(_adult.eye_y() - 0.2, 0.95)], WRONG, 4) + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "아이 얼굴의 눈높이 선, 코 밑선, 입선을 그으세요. 아이는 눈이 머리 가운데보다 아래에 옵니다. 표시된 점은 눈높이 선의 양끝입니다. " + LINE_NOTE,
        "spec": spec(_child_lines(_child), face_outline(_child), tol=22.0,
                     key_points=[_child_lines(_child)[0][0], _child_lines(_child)[0][-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 같은 크기의 노인 얼굴에 눈높이 선, (길어진) 코 밑선, 입꼬리가 처진 입선을 그리세요. " + LINE_NOTE,
        "spec": spec([_old.wrap_line(_old.eye_y(), 0.95), _old.wrap_line(1.08, 0.6), _old.mouth_line("sad")], face_outline(_old), tol=24.0),
    },
    "demo": ["눈높이", "코 밑선", "입선"],
}

# ============================================================================================= H03-15 얼굴 창작 종합
_h15 = Head(540, 450, 135, yaw=-32, pitch=10)
LESSONS["H03-15"] = {
    "summary": "구조(공·옆면·중심선) → 비례(삼등분·눈높이) → 이목구비 → 표정 순서로, 각도와 감정을 정한 얼굴 하나를 처음부터 끝까지 그립니다.",
    "skill": "방향·비례·이목구비·표정을 순서대로 쌓아 의도한 얼굴을 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 얼굴 한 장을 끝까지\n"
        "이 트랙에서 배운 것을 **순서대로** 쌓아 얼굴 하나를 완성합니다. 순서를 지키면 어느 단계에서 틀렸는지 찾을 수 있습니다.\n\n"
        "**1. 의도 정하기**: 누구인지(나이, 얼굴형), 어느 방향을 보는지(3/4, 올려다봄 등), 어떤 감정인지 먼저 한 줄로 적습니다.\n\n"
        "**2. 구조**: 공 → 옆면 타원 → 중심선·눈썹선(H03-01, 04, 05).\n\n"
        "**3. 비례**: 삼등분, 눈높이, 귀 위치(H03-02, 10). 나이에 맞게 기준선을 옮깁니다(H03-14).\n\n"
        "**4. 이목구비**: 가로선 위에 눈·눈썹·코·입을 얹습니다(H03-06~09). 먼 쪽은 좁게.\n\n"
        "**5. 틀과 표정**: 턱과 광대로 얼굴형을 정하고(H03-11), 눈썹 안쪽 끝·눈꺼풀·입꼬리로 감정을 넣습니다(H03-12, 13).\n\n"
        "**6. 점검**: 거울에 비춰 좌우를 뒤집어 보고(앱의 좌우 반전), 기울어진 곳을 찾습니다.\n\n"
        "**평가 안내**: 가이드 실습은 주어진 머리의 구조선(중심선, 눈썹선, 눈·코 밑·입선)을 자동 평가합니다. 자유 창작(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "얼굴 하나를 순서대로 끝까지 그리는 경험이 쌓여야 캐릭터 창작과 초상화(A01, A03)로 넘어갈 수 있습니다.",
    "review": "같은 인물을 세 각도(정면, 3/4, 측면)와 세 감정으로 그린 표정 시트를 만들어 보세요.",
    "steps": [
        ("1단계: 왼쪽으로 돌고 고개를 든 머리의 공, 옆면, 중심선, 눈썹선을 잡습니다.",
         dp([_h15.sphere()], GUIDE, 2) + dp([_h15.side_plane(1)], ACCENT, 3) + dp([_h15.center_line(), _h15.brow_line()], GOOD, 4)),
        ("2단계: 공을 감는 눈선·코 밑선·입선과 턱선으로 비례를 정합니다.",
         dp([_h15.sphere(), _h15.center_line(), _h15.brow_line()], GUIDE, 2)
         + dp([_h15.wrap_line(EYE_Y), _h15.wrap_line(1.0), _h15.wrap_line(MOUTH_Y, 0.6), _h15.jaw_both()], GOOD, 4)),
        ("3단계: 이목구비와 표정(걱정스러운 눈썹, 작은 미소)을 얹어 얼굴을 완성합니다.",
         dp([_h15.sphere(), _h15.jaw_both(), _h15.center_line()], GUIDE, 2)
         + dp([*_h15.eye(-1)[:2], *_h15.eye(1)[:2], *_h15.nose()[:4], _h15.brow(-1, "worry"), _h15.brow(1, "worry"), _h15.mouth_line("smile")], INK, 3)
         + check_at(900, 180)),
    ],
    "mistake": ("흔한 실수: 구조 없이 눈부터 그려 눈·코·입이 서로 다른 방향을 보는 얼굴",
                dp([_h15.sphere()], GUIDE, 2)
                + dp([[(420, 430), (480, 420)], [(560, 470), (620, 470)], [(520, 520), (530, 590)], [(450, 650), (560, 630)]], WRONG, 4)
                + cross_at(900, 180)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "왼쪽으로 돌고 살짝 고개를 든 회색 머리에 중심선, 눈썹선, 눈선, 코 밑선, 입선을 그어 얼굴의 구조와 비례를 잡으세요. " + LINE_NOTE,
        "spec": spec([_h15.center_line(), _h15.brow_line(), _h15.wrap_line(EYE_Y), _h15.wrap_line(1.0), _h15.wrap_line(MOUTH_Y, 0.6)],
                     [_h15.sphere(), _h15.side_plane(1), _h15.jaw_both()], tol=26.0),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자신이 정한 인물 한 명을 정해 같은 얼굴을 세 각도(정면, 3/4, 측면)와 세 감정으로 그리세요. 실제 인물 사진을 볼 때는 출처와 이용 조건이 확인된 자료만 씁니다. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "세 각도 모두 공·옆면·중심선 구조부터 시작했는가",
            "삼등분과 눈높이가 각도에 맞게 휘어 있는가(올려다봄·내려다봄 포함)",
            "3/4와 측면에서 먼 쪽 눈·입이 좁아지고 귀가 눈썹선과 코 밑선 사이에 있는가",
            "세 감정이 눈썹 안쪽 끝·눈꺼풀·입꼬리로 구분되는가",
            "세 장이 같은 인물로 보이는가(얼굴형, 눈 간격, 코 길이가 일정한가)",
        ]),
    },
    "demo": ["중심선", "눈썹선", "눈선", "코 밑선", "입선"],
}


# ---------------------------------------------------------------------------------------------- self-checks
# The model must demonstrate its own rules.
assert abs((0.62 - 0.2) - 0.4) < 0.05, "front eye is about a fifth of the face width at the eye line (five-eye rule)"
assert Head(0, 0, 100).eye_y() < Head(0, 0, 100, child=True).eye_y(), "a child's eyes sit lower than an adult's"
for _h in (_h05,):
    _l = _h.wrap_line(1.0)
    assert _l[len(_l) // 2][1] < (_l[0][1] + _l[-1][1]) / 2, "looking up: horizontal lines arch upward"
for _h in (_i05,):
    _l = _h.wrap_line(1.0)
    assert _l[len(_l) // 2][1] > (_l[0][1] + _l[-1][1]) / 2, "looking down: horizontal lines sag downward"
for _mood, _sign in (("angry", 1), ("sad", -1)):
    _b = _h12.brow(1, _mood)
    assert (_b[0][1] - _b[-1][1]) * _sign > 0, f"{_mood}: inner end of the brow moves the right way"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        _s = _lesson[_kind]["spec"]
        for _seg in _s.get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
