"""Self-made geometry for anime-style (일본풍) character construction, used by authored_a01.py.

Everything is constructed from a few numbers (head circle centre and radius, heads-tall, style names),
never traced from an external picture. The same functions give the step diagrams, the grey references
of the exercises and the target lines the app scores, so a diagram always shows exactly what the
exercise asks for. Coordinates are in the 1080 x 1080 exercise space (y grows downward).

Front head (radius R, circle centre (cx, cy)):
  crown cy - R, eye line cy + 0.15R, brow line cy - 0.2R, nose cy + 0.62R, mouth cy + 0.9R,
  chin cy + 1.3R; the face sides drop straight from the circle's sides to cy + 0.1R, then the
  cheeks (cx ± 0.9R, cy + 0.5R) curve into a narrow chin. Eyes are about half a radius wide and sit
  one eye-width apart, with their lower edge near the eye line — larger and lower than in a realistic face.
"""

import math


def _r(pts):
    return [(round(x, 1), round(y, 1)) for x, y in pts]


def qbez(p0, p1, p2, n=12):
    out = []
    for i in range(n + 1):
        t = i / n
        u = 1 - t
        out.append((u * u * p0[0] + 2 * u * t * p1[0] + t * t * p2[0], u * u * p0[1] + 2 * u * t * p1[1] + t * t * p2[1]))
    return out


def chain(*parts):
    """Joins polylines that share end/start points into one."""
    out = list(parts[0])
    for p in parts[1:]:
        out += list(p[1:]) if out and p and out[-1] == p[0] else list(p)
    return out


def ellipse(cx, cy, rx, ry, n=36, a0=0.0, a1=360.0, tilt=0.0):
    t = math.radians(tilt)
    out = []
    for i in range(n + 1):
        a = math.radians(a0 + (a1 - a0) * i / n)
        x, y = rx * math.cos(a), ry * math.sin(a)
        out.append((cx + x * math.cos(t) - y * math.sin(t), cy + x * math.sin(t) + y * math.cos(t)))
    return out


def jitter(pl, amp, phase, waves=3.0):
    """A deterministic wobbly copy of a polyline — a rough sketch line around the clean one."""
    out = []
    n = len(pl)
    for i, (x, y) in enumerate(pl):
        a, b = pl[max(0, i - 1)], pl[min(n - 1, i + 1)]
        dx, dy = b[0] - a[0], b[1] - a[1]
        d = math.hypot(dx, dy) or 1.0
        k = amp * math.sin(phase + waves * 2 * math.pi * i / max(1, n - 1)) + 0.4 * amp * math.sin(phase * 2.3 + 7.0 * i / max(1, n - 1))
        out.append((x - dy / d * k, y + dx / d * k))
    return out


def resample(pl, step=14.0):
    out = [pl[0]]
    for a, b in zip(pl, pl[1:]):
        d = math.hypot(b[0] - a[0], b[1] - a[1])
        k = max(1, int(d // step))
        out += [(a[0] + (b[0] - a[0]) * i / k, a[1] + (b[1] - a[1]) * i / k) for i in range(1, k + 1)]
    return out


# ============================================================================================== head
class Head:
    def __init__(self, cx, cy, R):
        self.cx, self.cy, self.R = cx, cy, R
        self.crown = (cx, cy - R)
        self.chin_pt = (cx, cy + 1.3 * R)
        self.eye_y = cy + 0.15 * R
        self.brow_y = cy - 0.2 * R
        self.nose_y = cy + 0.62 * R
        self.mouth_y = cy + 0.9 * R
        self.hairline_y = cy - 0.35 * R

    def p(self, u, v):
        """Point at (cx + u R, cy + v R)."""
        return (self.cx + u * self.R, self.cy + v * self.R)

    # ---- construction
    def skull(self, n=40):
        return ellipse(self.cx, self.cy, self.R, self.R, n)

    def jaw_side(self, s):
        """One side of the face: circle side (cy) → down to cy + 0.1R → cheek → chin. s = -1 left, +1 right."""
        p = self.p
        return chain([p(s, 0.0), p(s, 0.1)], qbez(p(s, 0.1), p(s * 0.98, 0.38), p(s * 0.86, 0.6), 6),
                     qbez(p(s * 0.86, 0.6), p(s * 0.55, 1.12), self.chin_pt, 8))

    def jaw(self):
        left = self.jaw_side(-1)
        right = self.jaw_side(1)
        return left + right[::-1][1:]

    def jaw_y(self, x):
        """Lowest face-outline y at x (for regions under the jaw)."""
        pts = self.jaw()
        best = None
        for a, b in zip(pts, pts[1:]):
            if min(a[0], b[0]) <= x <= max(a[0], b[0]) and a[0] != b[0]:
                y = a[1] + (b[1] - a[1]) * (x - a[0]) / (b[0] - a[0])
                best = y if best is None else max(best, y)
        return best

    def center_line(self):
        return [self.crown, self.chin_pt]

    def eye_line(self):
        return [self.p(-1, 0.15), self.p(1, 0.15)]

    def mouth_mark(self):
        return [self.p(-0.16, 0.9), self.p(0.16, 0.9)]

    def nose_mark(self):
        return [self.p(0.03, 0.55), self.p(-0.03, 0.64)]

    def ears(self):
        out = []
        for s in (-1, 1):
            out.append(chain(qbez(self.p(s * 0.97, 0.12), self.p(s * 1.2, 0.2), self.p(s * 1.1, 0.42), 6),
                             qbez(self.p(s * 1.1, 0.42), self.p(s * 1.02, 0.55), self.p(s * 0.95, 0.5), 4)))
        return out

    def neck(self):
        return [[self.p(-0.34, 0.95), self.p(-0.36, 1.75)], [self.p(0.34, 0.95), self.p(0.36, 1.75)]]

    def shoulders(self):
        return [[self.p(-0.36, 1.6), self.p(-1.5, 1.95), self.p(-1.75, 2.5)], [self.p(0.36, 1.6), self.p(1.5, 1.95), self.p(1.75, 2.5)]]

    # ---- eyes: a box per eye; inner edge toward the centre line
    def eye_box(self, s):
        x_in, x_out = self.cx + s * 0.18 * self.R, self.cx + s * 0.7 * self.R
        return (x_in, self.eye_y - 0.36 * self.R, x_out, self.eye_y + 0.08 * self.R)

    def eye(self, s, style="round"):
        return eye_parts(self.eye_box(s), style)

    def brows(self, mood="neutral"):
        return [brow(self, s, mood) for s in (-1, 1)]

    def mouth(self, mood="neutral"):
        return mouth(self, mood)

    # ---- hair
    def hair_volume(self, k=1.13, a0=-12, a1=192):
        """The hair's outer silhouette: an arc a little outside the skull (hair has thickness)."""
        R = self.R * k
        return [(self.cx + R * math.cos(math.radians(a)), self.cy - 0.03 * self.R - R * math.sin(math.radians(a)))
                for a in [a0 + (a1 - a0) * i / 30 for i in range(31)]]

    def bangs(self, part=0.15):
        """Bangs as a zigzag of three pointed strands from temple to temple; the strands fan out from the parting."""
        p = self.p
        tips = [(-0.62, -0.26), (-0.12, -0.2), (0.42, -0.25)]
        valleys = [(-0.36, -0.5), (part, -0.58)]
        pts = [p(-1.0, -0.05)]
        pts += qbez(pts[-1], p(-0.86, -0.3), p(*tips[0]), 5)[1:]
        pts += qbez(pts[-1], p(-0.52, -0.42), p(*valleys[0]), 4)[1:]
        pts += qbez(pts[-1], p(-0.2, -0.45), p(*tips[1]), 5)[1:]
        pts += qbez(pts[-1], p(0.0, -0.48), p(*valleys[1]), 4)[1:]
        pts += qbez(pts[-1], p(0.32, -0.5), p(*tips[2]), 5)[1:]
        pts += qbez(pts[-1], p(0.85, -0.38), p(1.0, -0.05), 5)[1:]
        return pts

    def bang_tips(self):
        return [self.p(-0.62, -0.26), self.p(-0.12, -0.2), self.p(0.42, -0.25)]

    def side_locks(self, length=1.25):
        out = []
        for s in (-1, 1):
            out.append(chain(qbez(self.p(s * 1.08, 0.0), self.p(s * 1.16, 0.6), self.p(s * 0.98, length), 8)))
        return out

    def side_part_bangs(self):
        """Side-parted bangs: long strands sweep diagonally down-left from a parting high on the right."""
        p = self.p
        part = p(0.45, -0.9)
        pts = [p(-1.0, -0.05)]
        pts += qbez(pts[-1], p(-0.95, -0.3), p(-0.7, -0.22), 4)[1:]          # tip 1 (over the left temple)
        pts += qbez(pts[-1], p(-0.4, -0.55), p(0.15, -0.72), 6)[1:]          # back up toward the parting
        pts += qbez(pts[-1], p(-0.15, -0.45), p(-0.25, -0.2), 5)[1:]         # tip 2 (above the left eye)
        pts += qbez(pts[-1], p(0.1, -0.55), p(0.35, -0.78), 5)[1:]
        pts += qbez(pts[-1], p(0.2, -0.5), p(0.22, -0.32), 4)[1:]            # tip 3 (short, near the parting)
        pts += qbez(pts[-1], p(0.35, -0.6), part, 4)[1:]
        pts += qbez(pts[-1], p(0.85, -0.7), p(1.0, -0.25), 6)[1:]            # the short side of the parting
        return pts


# ============================================================================================== eyes
EYE_STYLES = {
    # inner corner v, outer corner v, lid peak (u from inner, v), iris centre v, iris ry (fractions of the box)
    "round": dict(inner=0.62, outer=0.55, peak=(0.45, 0.02), iris_v=0.6, iris_rx=0.3, iris_ry=0.4),
    "tsurime": dict(inner=0.72, outer=0.18, peak=(0.62, 0.0), iris_v=0.62, iris_rx=0.27, iris_ry=0.36),
    "tareme": dict(inner=0.42, outer=0.82, peak=(0.35, 0.05), iris_v=0.64, iris_rx=0.3, iris_ry=0.38),
    "narrow": dict(inner=0.62, outer=0.52, peak=(0.5, 0.36), iris_v=0.7, iris_rx=0.24, iris_ry=0.26),
}


def eye_parts(box, style="round"):
    """Returns (upper lid polyline, iris ellipse polyline, lower lash polyline, key points[inner, outer])."""
    x_in, y0, x_out, y1 = box
    w, h = x_out - x_in, y1 - y0
    st = EYE_STYLES[style]
    inner = (x_in, y0 + st["inner"] * h)
    outer = (x_out, y0 + st["outer"] * h)
    peak = (x_in + st["peak"][0] * w, y0 + st["peak"][1] * h)
    # A smooth lid: quadratic through the peak (control chosen so the curve passes the peak at t = 0.5).
    ctrl = (2 * peak[0] - (inner[0] + outer[0]) / 2, 2 * peak[1] - (inner[1] + outer[1]) / 2)
    lid = qbez(inner, ctrl, outer, 14)
    icx = x_in + 0.5 * w
    iris = ellipse(icx, y0 + st["iris_v"] * h, abs(st["iris_rx"] * w), st["iris_ry"] * h, 28)
    lash = [(x_in + 0.35 * w, y1), (x_in + 0.82 * w, y1 - 0.06 * h)]
    return lid, iris, lash, [inner, outer]


# ============================================================================================== brows and mouths
def brow(head, s, mood):
    p, by = head.p, -0.2
    if mood == "angry":
        return [p(s * 0.18, by + 0.14), p(s * 0.66, by - 0.1)]
    if mood == "sad":
        return [p(s * 0.18, by - 0.14), p(s * 0.66, by + 0.06)]
    if mood == "surprised":
        return qbez(p(s * 0.2, by - 0.12), p(s * 0.44, by - 0.36), p(s * 0.68, by - 0.1), 6)
    if mood == "joy":
        return qbez(p(s * 0.2, by - 0.02), p(s * 0.44, by - 0.2), p(s * 0.68, by + 0.02), 6)
    return qbez(p(s * 0.2, by), p(s * 0.44, by - 0.1), p(s * 0.68, by + 0.02), 6)


def mouth(head, mood):
    p, m = head.p, 0.9
    if mood == "joy":  # open smile: straight top, round bottom
        return [p(-0.24, m - 0.04)] + qbez(p(-0.24, m - 0.04), p(0.0, m + 0.42), p(0.24, m - 0.04), 10)[1:] + [p(-0.24, m - 0.04)]
    if mood == "angry":  # wide frown
        return qbez(p(-0.24, m + 0.08), p(0.0, m - 0.14), p(0.24, m + 0.08), 8)
    if mood == "sad":  # small wavering frown
        return qbez(p(-0.13, m + 0.06), p(0.0, m - 0.06), p(0.13, m + 0.06), 6)
    if mood == "surprised":
        return ellipse(head.cx, head.cy + m * head.R + 0.04 * head.R, 0.08 * head.R, 0.12 * head.R, 16)
    return [p(-0.12, m), p(0.12, m)]


# ============================================================================================== bodies (heads-tall charts)
BODY = {
    # heads tall: (crotch at, shoulder half-width, hip half-width, head half-width) in head units
    2: dict(crotch=1.55, sh=0.36, hip=0.33, head=0.5, neck=0.0),
    3: dict(crotch=2.0, sh=0.45, hip=0.36, head=0.48, neck=0.05),
    5: dict(crotch=2.6, sh=0.68, hip=0.5, head=0.42, neck=0.15),
    7: dict(crotch=3.5, sh=0.85, hip=0.6, head=0.4, neck=0.2),
}


def body_chart(cx, top, unit, heads):
    """A simple front-view figure `heads` heads tall: head oval, torso trapezoid, two legs, two arms.
    Returns dict of named polylines plus the unit tick ys."""
    b = BODY[heads]
    y = lambda k: top + k * unit  # noqa: E731
    head = ellipse(cx, y(0.5), b["head"] * unit, 0.5 * unit, 32)
    neck_y = y(1.0 + b["neck"])
    torso = [(cx - b["sh"] * unit, neck_y), (cx + b["sh"] * unit, neck_y), (cx + b["hip"] * unit, y(b["crotch"])),
             (cx - b["hip"] * unit, y(b["crotch"])), (cx - b["sh"] * unit, neck_y)]
    foot = y(heads)
    legs = [[(cx - 0.45 * b["hip"] * unit, y(b["crotch"])), (cx - 0.55 * b["hip"] * unit, foot)],
            [(cx + 0.45 * b["hip"] * unit, y(b["crotch"])), (cx + 0.55 * b["hip"] * unit, foot)]]
    arm_len = (b["crotch"] - 1.0 - b["neck"]) * 0.95 * unit
    arms = [[(cx - b["sh"] * unit, neck_y + 0.04 * unit), (cx - (b["sh"] + 0.12) * unit, neck_y + arm_len)],
            [(cx + b["sh"] * unit, neck_y + 0.04 * unit), (cx + (b["sh"] + 0.12) * unit, neck_y + arm_len)]]
    return dict(head=head, torso=torso, legs=legs, arms=arms, ticks=[y(k) for k in range(heads + 1)])


def ruler(x0, x1, ticks):
    return [[(x0, t), (x1, t)] for t in ticks]
