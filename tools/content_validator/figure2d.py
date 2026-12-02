"""A self-made 2D mannequin for the figure tracks (H01+): poses by forward kinematics from joint angles.

Everything is built from segment lengths in head units (H) and absolute segment angles, so a pose
cannot stretch a limb, and `Pose.validate` rejects joints bent past simple anatomical limits (no
"random but impossible" poses, PRODUCT_SPEC §65). This is a drawing aid, not an anatomy claim:
lengths follow a common ~7.5-8 head construction canon.

Angles: 0 = straight down (screen +y), 90 = toward +x (right), -90 = left, 180 = up.
"""

import math

L = dict(lumbar=0.9, thorax=1.0, upper_chest=0.55, neck=0.45, head=1.0,
         shoulder=0.95, shoulder_drop=0.12, upper_arm=1.45, forearm=1.25, hand=0.6,
         hip=0.62, thigh=1.95, shin=1.9, foot=0.85)


def d(a):
    r = math.radians(a)
    return math.sin(r), math.cos(r)


def add(p, a, length):
    v = d(a)
    return (p[0] + v[0] * length, p[1] + v[1] * length)


def rot(p, c, deg):
    r = math.radians(deg)
    x, y = p[0] - c[0], p[1] - c[1]
    return (c[0] + x * math.cos(r) - y * math.sin(r), c[1] + x * math.sin(r) + y * math.cos(r))


def ellipse(c, rx, ry, tilt=0.0, n=36):
    return [rot((c[0] + rx * math.cos(2 * math.pi * i / n), c[1] + ry * math.sin(2 * math.pi * i / n)), c, tilt) for i in range(n + 1)]


def rel(a, b):
    """Signed difference b - a folded into (-180, 180]."""
    x = (b - a) % 360
    return x - 360 if x > 180 else x


class Pose:
    def __init__(self, origin, H, pelvis_tilt=0.0, spine=(180, 180, 180), shoulder_tilt=0.0, neck=180,
                 l_arm=(10, 10), r_arm=(-10, -10), l_leg=(3, 0, 90), r_leg=(-3, 0, -90), view="front", facing=1):
        self.H, self.view, self.facing = H, view, facing
        self.ang = dict(pelvis_tilt=pelvis_tilt, spine=spine, shoulder_tilt=shoulder_tilt, neck=neck,
                        l_arm=l_arm, r_arm=r_arm, l_leg=l_leg, r_leg=r_leg)
        self.validate()
        h = H
        j = {"pelvis": origin}
        hip_w = L["hip"] * h * (1.0 if view == "front" else 0.25)
        j["l_hip"] = rot((origin[0] + hip_w, origin[1]), origin, pelvis_tilt)
        j["r_hip"] = rot((origin[0] - hip_w, origin[1]), origin, pelvis_tilt)
        j["waist"] = add(origin, spine[0], L["lumbar"] * h)
        j["chest"] = add(j["waist"], spine[1], L["thorax"] * h * 0.6)
        j["thorax_top"] = add(j["waist"], spine[1], L["thorax"] * h)
        j["neck"] = add(j["thorax_top"], spine[2], L["upper_chest"] * h)
        sh_w = L["shoulder"] * h * (1.0 if view == "front" else 0.2)
        base = add(j["neck"], spine[2] + 180, L["shoulder_drop"] * h)
        j["l_shoulder"] = rot((base[0] + sh_w, base[1]), base, shoulder_tilt)
        j["r_shoulder"] = rot((base[0] - sh_w, base[1]), base, shoulder_tilt)
        j["chin"] = add(j["neck"], neck, L["neck"] * h)
        j["head"] = add(j["chin"], neck, 0.5 * h)
        j["head_top"] = add(j["chin"], neck, h)
        for side, arm in (("l", l_arm), ("r", r_arm)):
            j[f"{side}_elbow"] = add(j[f"{side}_shoulder"], arm[0], L["upper_arm"] * h)
            j[f"{side}_wrist"] = add(j[f"{side}_elbow"], arm[1], L["forearm"] * h)
            j[f"{side}_hand"] = add(j[f"{side}_wrist"], arm[1], L["hand"] * h)
        for side, leg in (("l", l_leg), ("r", r_leg)):
            j[f"{side}_knee"] = add(j[f"{side}_hip"], leg[0], L["thigh"] * h)
            j[f"{side}_ankle"] = add(j[f"{side}_knee"], leg[1], L["shin"] * h)
            j[f"{side}_toe"] = add(j[f"{side}_ankle"], leg[2], L["foot"] * h * (0.45 if view == "front" else 1.0))
        self.j = j

    def validate(self):
        a = self.ang
        for side in ("l", "r"):
            up, fore = a[f"{side}_arm"]
            th, sh, ft = a[f"{side}_leg"]
            assert abs(rel(up, fore)) <= 150, f"{side} elbow bent past 150°"
            assert abs(rel(th, sh)) <= 150, f"{side} knee bent past 150°"
            if self.view == "side":
                # Facing +x (facing=1) the knee only folds the shin backward (toward -x).
                assert rel(th, sh) * self.facing <= 8, f"{side} knee bends the wrong way"
        lean = [rel(180, s) for s in a["spine"]]
        assert all(abs(x) <= 60 for x in lean), "spine segment leans more than 60°"
        assert all(abs(rel(p, q)) <= 35 for p, q in zip(a["spine"], a["spine"][1:])), "spine bends more than 35° between segments"
        assert abs(rel(a["spine"][2], a["neck"])) <= 50, "neck bent more than 50° from the upper spine"
        assert abs(a["pelvis_tilt"]) <= 25 and abs(a["shoulder_tilt"]) <= 25, "shoulder/pelvis tilt beyond 25°"

    # -- masses ------------------------------------------------------------------------------
    def head_mass(self):
        h = self.H
        return ellipse(self.j["head"], 0.38 * h, 0.52 * h, -self.ang["neck"] + 180)

    def rib_mass(self):
        h = self.H
        rx = 0.78 * h if self.view == "front" else 0.62 * h
        return ellipse(self.j["chest"], rx, 0.9 * h, -self.ang["spine"][1] + 180)

    def pelvis_mass(self):
        h, o, t = self.H, self.j["pelvis"], self.ang["pelvis_tilt"]
        w = 0.78 * h if self.view == "front" else 0.6 * h
        pts = [(o[0] - w, o[1] - 0.4 * h), (o[0] + w, o[1] - 0.4 * h), (o[0] + w * 0.75, o[1] + 0.45 * h), (o[0] - w * 0.75, o[1] + 0.45 * h)]
        pts = [rot(p, o, t) for p in pts]
        return pts + [pts[0]]

    def masses(self):
        return [self.head_mass(), self.rib_mass(), self.pelvis_mass()]

    def limbs(self):
        j = self.j
        out = [[j["neck"], j["chin"]], [j["l_shoulder"], j["r_shoulder"]] if self.view == "front" else [j["neck"], j["l_shoulder"]],
               [j["l_hip"], j["r_hip"]] if self.view == "front" else [j["pelvis"], j["l_hip"]]]
        for s in ("l", "r"):
            out.append([j[f"{s}_shoulder"], j[f"{s}_elbow"], j[f"{s}_wrist"], j[f"{s}_hand"]])
            out.append([j[f"{s}_hip"], j[f"{s}_knee"], j[f"{s}_ankle"], j[f"{s}_toe"]])
        return out

    def mannequin(self):
        return self.masses() + self.limbs()

    def joint_points(self, names=("head", "neck", "chest", "pelvis", "l_elbow", "r_elbow", "l_wrist", "r_wrist", "l_knee", "r_knee", "l_ankle", "r_ankle")):
        return [self.j[n] for n in names]

    def gesture(self, support="l", start="head_top"):
        """Line of action: one cubic Bezier from the top of the head to the support ankle, least-squares fitted
        through the head, neck, chest, pelvis and support knee (chord-length parameters, fixed ends)."""
        j = self.j
        pts = [j[start], j["head"], j["neck"], j["chest"], j["waist"], j["pelvis"], j[f"{support}_knee"], j[f"{support}_ankle"]]
        return fit_cubic(pts)


def fit_cubic(pts):
    p0, p3 = pts[0], pts[-1]
    dist = [0.0]
    for a, b in zip(pts, pts[1:]):
        dist.append(dist[-1] + math.dist(a, b))
    ts = [x / dist[-1] for x in dist]
    # Solve for P1, P2 minimising sum |B(t) - p|^2 (2x2 normal equations per axis).
    a11 = a12 = a22 = 0.0
    bx1 = bx2 = by1 = by2 = 0.0
    for t, p in zip(ts, pts):
        b0, b1, b2, b3 = (1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t * t, t ** 3
        rx = p[0] - b0 * p0[0] - b3 * p3[0]
        ry = p[1] - b0 * p0[1] - b3 * p3[1]
        a11 += b1 * b1
        a12 += b1 * b2
        a22 += b2 * b2
        bx1 += b1 * rx
        bx2 += b2 * rx
        by1 += b1 * ry
        by2 += b2 * ry
    det = a11 * a22 - a12 * a12
    p1 = ((bx1 * a22 - bx2 * a12) / det, (by1 * a22 - by2 * a12) / det)
    p2 = ((a11 * bx2 - a12 * bx1) / det, (a11 * by2 - a12 * by1) / det)
    return [p0, p1, p2, p3]


def bezier(cps, n=40):
    out = []
    for i in range(n + 1):
        t = i / n
        if len(cps) == 4:
            b = [(1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t * t, t ** 3]
        else:
            b = [(1 - t) ** 2, 2 * (1 - t) * t, t * t]
        out.append((sum(w * c[0] for w, c in zip(b, cps)), sum(w * c[1] for w, c in zip(b, cps))))
    return out
