"""Builds the figures of Artium's 3D mannequin: a female, a male and a plain body and a few hair shapes.

Run:  pip install numpy scipy scikit-image fast-simplification
      python tools/mannequin/build_figures.py [output folder]

Everything is authored here as signed distance fields: limbs, torso and head are lofts (cross sections along
an axis, with separate front, back, inner and outer radii), blended with ellipsoids for single muscles, then
turned into one closed surface by marching cubes and simplified. No third-party model is used.
Format of the files: see write_mesh (read by SkinnedMesh in feature/practice).
"""
from __future__ import annotations

import math
import os
import struct
import sys

import numpy as np
from scipy.interpolate import Akima1DInterpolator
from scipy.ndimage import gaussian_filter
from skimage.measure import marching_cubes
import fast_simplification

HERE = os.path.dirname(os.path.abspath(__file__))
FINGERS = ("thumb", "index", "middle", "ring", "pinky")


# ------------------------------------------------------------------------------------------ skeleton
def skeleton(male: bool) -> dict[str, np.ndarray]:
    """Rest positions. The male one must match Mannequin3DEngine.createDefaultSkeleton (a test compares them)."""
    shoulder, hip, carry = (0.135, 0.100, 0.035) if male else (0.092, 0.098, 0.058)
    p = {"pelvis": np.zeros(3)}

    def add(name, parent, *offset):
        p[name] = p[parent] + np.array(offset, float)

    add("spine", "pelvis", 0, 0.25, 0)
    add("chest", "spine", 0, 0.28, 0)
    add("neck", "chest", 0, 0.19, 0)
    add("head", "neck", 0, 0.155, 0)
    for s, k in (("L", -1), ("R", 1)):
        add(f"clavicle_{s}", "chest", k * 0.08, 0.14, 0)
        add(f"shoulder_{s}", f"clavicle_{s}", k * shoulder, 0, 0)
        add(f"elbow_{s}", f"shoulder_{s}", k * carry, -0.30, 0)
        add(f"wrist_{s}", f"elbow_{s}", k * 0.018, -0.27, 0)
        for f, (x, y, z, a, b) in HAND.items():
            add(f"{f}_1_{s}", f"wrist_{s}", k * x, y, z)
            add(f"{f}_2_{s}", f"{f}_1_{s}", 0, -a, 0)
            add(f"{f}_3_{s}", f"{f}_2_{s}", 0, -b, 0)
        add(f"hip_{s}", "pelvis", k * hip, -0.06, 0)
        add(f"knee_{s}", f"hip_{s}", 0, -0.45, 0)
        add(f"ankle_{s}", f"knee_{s}", 0, -0.42, 0)
        add(f"foot_{s}", f"ankle_{s}", 0, -0.05, 0.14)
    return p


# finger: knuckle offset from the wrist (x away from the body), length of the first and second bone
HAND = {
    "thumb": (-0.036, -0.040, -0.020, 0.036, 0.028),
    "index": (-0.034, -0.094, 0.002, 0.040, 0.026),
    "middle": (-0.011, -0.098, 0.004, 0.045, 0.029),
    "ring": (0.012, -0.095, 0.002, 0.041, 0.027),
    "pinky": (0.034, -0.086, -0.002, 0.032, 0.021),
}
TIP = {"thumb": 0.026, "index": 0.021, "middle": 0.022, "ring": 0.021, "pinky": 0.018}
FR = {"thumb": 0.0128, "index": 0.0102, "middle": 0.0105, "ring": 0.0100, "pinky": 0.0088}


# ------------------------------------------------------------------------------------------ fields
class Field:
    """A distance field sampled on a grid; shapes are blended in one after another."""

    def __init__(self, lo, hi, step):
        self.lo, self.step = np.array(lo, float), step
        self.n = np.ceil((np.array(hi) - self.lo) / step).astype(int) + 1
        self.d = np.full(self.n, 1.0, dtype=np.float32)

    def window(self, lo, hi, pad):
        a = np.maximum(0, np.floor((np.array(lo) - pad - self.lo) / self.step).astype(int))
        b = np.minimum(self.n, np.ceil((np.array(hi) + pad - self.lo) / self.step).astype(int) + 1)
        sl = tuple(slice(i, j) for i, j in zip(a, b))
        ax = [self.lo[i] + self.step * np.arange(a[i], b[i]) for i in range(3)]
        return sl, np.meshgrid(*ax, indexing="ij")

    def add(self, sl, d, k):
        cur = self.d[sl]
        if k <= 0:
            self.d[sl] = np.minimum(cur, d)
            return
        h = np.clip(0.5 + 0.5 * (cur - d) / k, 0, 1)
        self.d[sl] = cur * (1 - h) + d * h - k * h * (1 - h)

    def cut(self, sl, d, k):
        cur = self.d[sl]
        h = np.clip(0.5 - 0.5 * (cur + d) / k, 0, 1)
        self.d[sl] = cur * (1 - h) - d * h + k * h * (1 - h)

    def ellipsoid(self, c, r, k=0.03, rot=None, cut=False):
        c, r = np.array(c, float), np.array(r, float)
        m = r.max()
        sl, (x, y, z) = self.window(c - m, c + m, k + 2 * self.step)
        q = np.stack([x - c[0], y - c[1], z - c[2]], -1)
        if rot is not None:
            q = q @ rot
        a = np.linalg.norm(q / r, axis=-1)
        b = np.linalg.norm(q / (r * r), axis=-1)
        d = np.where(b > 1e-9, a * (a - 1) / np.maximum(b, 1e-9), -r.min())
        (self.cut if cut else self.add)(sl, d.astype(np.float32), k)

    def cone(self, a, b, ra, rb, k=0.02):
        a, b = np.array(a, float), np.array(b, float)
        r = max(ra, rb)
        sl, (x, y, z) = self.window(np.minimum(a, b) - r, np.maximum(a, b) + r, k + 2 * self.step)
        q = np.stack([x, y, z], -1) - a
        ab = b - a
        t = np.clip((q @ ab) / (ab @ ab), 0, 1)
        d = np.linalg.norm(q - t[..., None] * ab, axis=-1) - (ra + (rb - ra) * t)
        self.add(sl, d.astype(np.float32), k)

    def loft(self, a, b, sections, k=0.03, side=1.0, power=2.0, front=(0, 0, 1), cap=0.8):
        """Cross sections (t, inner, outer, front, back[, shift x, shift z]) from [a] to [b]; inner faces x = 0."""
        a, b = np.array(a, float), np.array(b, float)
        ab = b - a
        length = np.linalg.norm(ab)
        u = ab / length
        f = np.array(front, float)
        f -= u * (f @ u)
        f /= np.linalg.norm(f)
        o = np.cross(u, f)
        if o[0] * side < 0:
            o = -o
        s = np.array([tuple(q) + (0,) * (7 - len(q)) for q in sections], float)
        reach = s[:, 1:5].max() + np.abs(s[:, 5:]).max()
        ends = a + np.outer(s[:, 0], ab)
        sl, (x, y, z) = self.window(ends.min(0) - reach, ends.max(0) + reach, k + 2 * self.step)
        q = np.stack([x, y, z], -1) - a
        t = (q @ u) / length
        tc = np.clip(t, s[0, 0], s[-1, 0])
        curve = [Akima1DInterpolator(s[:, 0], s[:, i], method="makima")(tc) for i in range(1, 7)]
        px = q @ o - curve[4]
        pz = q @ f - curve[5]
        rx = np.where(px >= 0, curve[1], curve[0])
        rz = np.where(pz >= 0, curve[2], curve[3])
        e = (np.abs(px / rx) ** power + np.abs(pz / rz) ** power) ** (1 / power)
        r = np.hypot(px, pz)
        radial = np.where(e > 1e-4, r - r / np.maximum(e, 1e-4), -np.minimum(rx, rz))
        # Past the ends the section shrinks to a dome.
        over = np.abs(t - tc) * length
        dome = np.minimum(np.minimum(curve[0], curve[1]), np.minimum(curve[2], curve[3])) * cap
        big = np.sqrt(e * e + (over / dome) ** 2)
        radial = np.where(over > 0, (big - 1) * dome, radial)
        d = radial
        self.add(sl, d.astype(np.float32), k)

    def soften(self, amount, keep):
        """Rounds small edges between blended shapes; [keep] is where detail stays (0..1 of a grid point)."""
        soft = gaussian_filter(self.d, amount / self.step, mode="nearest")
        ax = [self.lo[i] + self.step * np.arange(self.n[i]) for i in range(3)]
        w = keep(*np.meshgrid(*ax, indexing="ij")).astype(np.float32)
        self.d = soft * (1 - w) + self.d * w

    def mesh(self, triangles):
        v, f, _, _ = marching_cubes(self.d, 0.0, spacing=(self.step,) * 3)
        v = v + self.lo
        if len(f) > triangles:
            v, f = fast_simplification.simplify(v.astype(np.float32), f.astype(np.int32), target_count=triangles, agg=4)
        return self.settle(v), f

    def gradient(self, v):
        from scipy.ndimage import map_coordinates
        c = ((v - self.lo) / self.step).T
        g = np.empty_like(v, dtype=float)
        for i in range(3):
            e = np.zeros((3, 1)); e[i] = 0.75
            g[:, i] = map_coordinates(self.d, c + e, order=1, mode="nearest") - map_coordinates(self.d, c - e, order=1, mode="nearest")
        return g / np.maximum(1e-9, np.linalg.norm(g, axis=1, keepdims=True))

    def value(self, v, d=None):
        from scipy.ndimage import map_coordinates
        return map_coordinates(self.d if d is None else d, ((v - self.lo) / self.step).T, order=1, mode="nearest")

    def settle(self, v):
        """Simplified vertices drift off the surface; put them back."""
        v = v.astype(float)
        for _ in range(3):
            v -= self.gradient(v) * np.clip(self.value(v), -0.004, 0.004)[:, None]
        return v


def turn(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return np.array({"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis], float)


# ------------------------------------------------------------------------------------------ bodies
def skull(f: Field, p, male: bool):
    """Drawn-character proportions: large round skull, short face, narrow jaw, small nose."""
    j = 1.12 if male else 1.0
    #        y      half width  front   back
    # Heights and depths from the head joint.
    rows = [
        (-0.066, 0.010 * j, 0.084, -0.062),
        (-0.058, 0.0205 * j, 0.0890, -0.050),
        (-0.043, 0.0365 * j, 0.0915, -0.028),
        (-0.022, 0.0525 * j, 0.0925, 0.002),
        (0.002, 0.0655 * (0.5 + 0.5 * j), 0.0925, 0.036),
        (0.030, 0.0750, 0.0915, 0.070),
        (0.058, 0.0838, 0.0922, 0.1010),
        (0.090, 0.0855, 0.0930, 0.1120),
    ]
    h = p["head"]
    a, b = h + (0, -0.07, 0), h + (0, 0.20, 0)
    sec = []
    for y, w, fr, bk in rows:
        # front/back are measured from a middle that keeps both radii positive near the chin
        sec.append(((y + 0.07) / 0.27, w, w, (fr + bk) / 2, (fr + bk) / 2, 0, (fr - bk) / 2))
    f.loft(a, b, sec, k=0.012, power=2.08, cap=0.40)
    f.ellipsoid(h + (0, 0.090, -0.010), (0.0855, 0.1080, 0.1025), k=0.003)


def face(f: Field, p):
    """Nose, eye hollows, lips and ears."""
    h = p["head"]
    f.cone(h + (0, 0.040, 0.0895), h + (0, 0.012, 0.1000), 0.0040, 0.0056, k=0.014)
    f.ellipsoid(h + (0, 0.0075, 0.0945), (0.0085, 0.0040, 0.0060), k=0.008)
    for k in (-1, 1):
        f.ellipsoid(h + (k * 0.036, 0.0480, 0.1010), (0.0240, 0.0190, 0.0135), k=0.014, cut=True)
        f.ellipsoid(h + (k * 0.0785, 0.028, -0.014), (0.0060, 0.0215, 0.0140), k=0.006, rot=turn("z", -k * 8) @ turn("y", -k * 24))
    f.ellipsoid(h + (0, -0.0170, 0.0905), (0.0135, 0.0032, 0.0040), k=0.006)
    f.ellipsoid(h + (0, -0.0235, 0.0895), (0.0105, 0.0036, 0.0040), k=0.006)


def body_field(p, male: bool, step: float, plain: bool = False) -> Field:
    """[plain]: no bust and flatter hips, for figures with young proportions."""
    f = Field((-0.36, -1.04, -0.20), (0.36, 1.10, 0.28), step)
    M = male
    # Torso: hips, waist, ribcage, shoulders. (y, half width, front, back, shift z)
    rows = [
        (-0.095, 0.120 if M else 0.130, 0.070, 0.080, -0.006),
        (-0.050, 0.152 if M else 0.168, 0.088, 0.100, -0.006),
        (0.010, 0.150 if M else 0.166, 0.088, 0.098, -0.004),
        (0.080, 0.138 if M else 0.143, 0.084, 0.080, 0.000),
        (0.160, 0.127 if M else 0.114, 0.078, 0.066, 0.004),
        (0.230, 0.126 if M else 0.107, 0.076, 0.064, 0.006),
        (0.320, 0.140 if M else 0.117, 0.084, 0.074, 0.004),
        (0.420, 0.158 if M else 0.133, 0.094 if M else 0.086, 0.092 if M else 0.082, 0.000),
        (0.510, 0.172 if M else 0.143, 0.094 if M else 0.082, 0.104 if M else 0.090, -0.006),
        (0.590, 0.172 if M else 0.144, 0.078 if M else 0.066, 0.098 if M else 0.084, -0.012),
        (0.650, 0.156 if M else 0.128, 0.058 if M else 0.049, 0.074 if M else 0.062, -0.018),
        (0.690, 0.100 if M else 0.085, 0.040 if M else 0.034, 0.050 if M else 0.044, -0.022),
    ]
    y0, y1 = rows[0][0], rows[-1][0]
    f.loft((0, y0, 0), (0, y1, 0), [((y - y0) / (y1 - y0), w, w, a, b, 0, z) for y, w, a, b, z in rows], k=0.0, power=2.25, cap=0.6)
    # Neck and trapezius
    n = 0.050 if M else 0.0385
    f.loft((0, 0.65, -0.026), (0, 0.865, 0.002), [(0, n * 1.25, n * 1.25, n * 1.05, n * 1.15), (0.35, n, n, n, n * 1.05), (0.8, n * 0.94, n * 0.94, n * 0.98, n), (1, n, n, n, n)], k=0.035)
    for k in (-1, 1):
        f.cone((k * 0.016, 0.770, -0.026), (k * (0.170 if M else 0.135), 0.678, -0.022), 0.026 if M else 0.017, 0.030 if M else 0.022, k=0.045)
        f.cone((k * 0.014, 0.678, 0.018), (k * (0.185 if M else 0.150), 0.694, -0.004), 0.0060, 0.0080, k=0.030)  # collarbone
        if M:
            f.ellipsoid((k * 0.078, 0.535, 0.066), (0.080, 0.054, 0.024), k=0.045, rot=turn("z", k * 10))
        elif not plain:
            f.ellipsoid((k * 0.062, 0.470, 0.064), (0.053, 0.052, 0.045), k=0.028, rot=turn("x", 10) @ turn("y", k * 14))
            f.ellipsoid((k * 0.072, 0.535, 0.044), (0.050, 0.070, 0.022), k=0.055)
        f.ellipsoid((k * 0.068, -0.070, -0.066), (0.078, 0.080, 0.062) if not (M or plain) else (0.074, 0.074, 0.054), k=0.030)  # glutes
    skull(f, p, M)
    # Arms are built apart: they hang close to the body and must join it at the shoulder only.
    g = Field(f.lo, f.lo + step * (f.n - 1), step)
    g.d = g.d[: f.n[0], : f.n[1], : f.n[2]]
    for s, k in (("L", -1), ("R", 1)):
        sh, el, wr = p[f"shoulder_{s}"], p[f"elbow_{s}"], p[f"wrist_{s}"]
        q = 1.0 if M else 0.80
        # Deltoid, upper arm, forearm (t, inner, outer, front, back)
        g.ellipsoid(sh + (k * 0.002, -0.028, -0.004), (0.056 if M else 0.041, 0.082, 0.058 if M else 0.044), k=0.035, rot=turn("z", k * 8))
        # One loft for the whole arm; the slight outward carry of the forearm is a shift.
        low = np.array([sh[0], wr[1], sh[2]])
        e = (sh[1] - el[1]) / (sh[1] - wr[1])
        carry = abs(el[0] - sh[0])
        def arm(t, *r):  # t: 0 shoulder, 1 elbow, 2 wrist
            u = t * e if t <= 1 else e + (t - 1) * (1 - e)
            return (u, *[x * q for x in r], carry * min(1.0, max(0.0, t)) + 0.018 * max(0.0, t - 1))
        g.loft(sh, low, [arm(0.0, .038, .046, .045, .045), arm(0.25, .043, .048, .049, .047), arm(0.5, .041, .042, .050, .046), arm(0.75, .036, .036, .042, .041), arm(0.95, .0345, .035, .036, .038),
                         arm(1.08, .037, .039, .038, .037), arm(1.25, .038, .043, .040, .037), arm(1.5, .032, .035, .033, .032), arm(1.8, .0265, .027, .0225, .0225), arm(1.95, .0265, .0265, .0190, .0200), arm(2.03, .028, .028, .0180, .0190)], k=0.035, side=k)
        hand(g, p, s, k, 1.06 if M else 0.92)
        hp, kn, an, ft = (p[f"{b}_{s}"] for b in ("hip", "knee", "ankle", "foot"))
        m = 0.97 if M else 1.00
        c = 1.06 if M else 0.96
        e = (hp[1] - kn[1]) / (hp[1] - an[1])
        def leg(t, *r):  # t: 0 hip, 1 knee, 2 ankle
            return (t * e if t <= 1 else e + (t - 1) * (1 - e), *[x * (m if t < 0.9 else c) for x in r])
        f.loft(hp, an, [leg(-0.02, .060, .050, .062, .060), leg(0.12, .078, .064, .080, .078), leg(0.3, .073, .067, .081, .075), leg(0.55, .062, .061, .070, .064), leg(0.8, .050, .048, .054, .051),
                        leg(0.93, .0465, .045, .050, .047), leg(1.02, .0445, .044, .048, .045), leg(1.12, .044, .044, .042, .052), leg(1.27, .046, .046, .038, .065), leg(1.42, .041, .042, .035, .060),
                        leg(1.65, .031, .032, .030, .042), leg(1.85, .0245, .0245, .0265, .031), leg(2.0, .026, .027, .027, .031)], k=0.030, side=k)
        f.ellipsoid(kn + (0, 0.004, 0.030), (0.027, 0.034, 0.020), k=0.028)
        foot(f, an, ft, k, 1.06 if M else 0.96)
    wrist, ankle = p["wrist_R"][1], p["ankle_R"][1]

    def keep(x, y, z):
        hands = (np.abs(x) > 0.17) * np.clip((wrist + 0.01 - y) / 0.04, 0, 1) * (y > -0.30)
        feet = 0.6 * np.clip((ankle - y) / 0.05, 0, 1)
        return np.maximum(hands, feet)

    f.soften(0.011, keep)
    g.soften(0.009, keep)
    y = f.lo[1] + step * np.arange(f.n[1])[None, :, None]
    k = 0.001 + 0.045 * np.clip((y - p["shoulder_R"][1] + 0.13) / 0.08, 0, 1)
    h = np.clip(0.5 + 0.5 * (f.d - g.d) / k, 0, 1)
    f.arm = f.d - g.d  # > 0 on the arms; tells the skinning what belongs to them
    f.d = (f.d * (1 - h) + g.d * h - k * h * (1 - h)).astype(np.float32)
    face(f, p)
    return f


def foot(f: Field, an, ft, k, g):
    # (z from the heel, inner, outer, top, bottom) around a line just above the sole
    sole = an[1] - 0.068
    a = np.array([an[0], sole + 0.022, an[2] - 0.060])
    b = np.array([an[0] + k * 0.012, sole + 0.018, an[2] + 0.212])
    f.loft(a, b, [(0.0, .017 * g, .017 * g, .018, .018), (0.06, .027 * g, .027 * g, .034, .022), (0.20, .031 * g, .031 * g, .054, .022), (0.38, .030 * g, .033 * g, .050, .019), (0.55, .036 * g, .038 * g, .036, .018),
                  (0.72, .044 * g, .042 * g, .025, .018), (0.86, .041 * g, .039 * g, .017, .017), (0.95, .031 * g, .028 * g, .013, .015), (1.0, .018 * g, .016 * g, .009, .010)],
           k=0.022, side=k, front=(0, 1, 0), power=2.4)


def hand(f: Field, p, s, k, g):
    w = p[f"wrist_{s}"]
    mid = p[f"middle_1_{s}"]
    end = np.array([w[0], mid[1] - 0.004, w[2]])
    f.loft(w + (0, 0.012, 0), end, [(0.0, .0235 * g, .0235 * g, .0150 * g, .0155 * g), (0.25, .0340 * g, .0315 * g, .0140 * g, .0185 * g), (0.6, .0455 * g, .0420 * g, .0130 * g, .0165 * g),
                                    (0.9, .0460 * g, .0440 * g, .0120 * g, .0125 * g), (1.0, .0440 * g, .0425 * g, .0095 * g, .0100 * g)], k=0.012, side=k, power=2.7)
    t = [p[f"thumb_{i}_{s}"] for i in (1, 2, 3)]
    tip = t[2] + (0, -TIP["thumb"], 0)
    f.cone(w + (-k * 0.016, -0.018, -0.008), t[0], 0.0150 * g, 0.0150 * g, k=0.012)
    for a, b, ra, rb in ((t[0], t[1], 1.10, 0.95), (t[1], t[2], 0.95, 0.92), (t[2], tip, 0.92, 0.66)):
        f.cone(a, b, FR["thumb"] * ra * g, FR["thumb"] * rb * g, k=0.004)
    for n in FINGERS[1:]:
        j = [p[f"{n}_{i}_{s}"] for i in (1, 2, 3)]
        tip = j[2] + (0, -TIP[n], 0)
        for a, b, ra, rb in ((j[0], j[1], 1.0, 0.93), (j[1], j[2], 0.96, 0.86), (j[2], tip, 0.88, 0.62)):
            f.cone(a, b, FR[n] * ra * g, FR[n] * rb * g, k=0.0025)


# ------------------------------------------------------------------------------------------ hair
HAIR = ("short", "bob", "long", "ponytail", "twin", "bun")


def hair_field(p, kind: str, step: float) -> Field:
    """Large simple masses, as they are blocked in when drawing. They hang on the head bone."""
    h = p["head"]
    f = Field(h + (-0.24, -0.52, -0.30), h + (0.24, 0.26, 0.17), step)
    f.ellipsoid(h + (0, 0.094, -0.012), (0.1020, 0.1200, 0.1180), k=0)
    if kind in ("bob", "long"):
        rows = {"bob": [(0.0, .102, .118, .118), (0.35, .108, .090, .122), (0.70, .110, .060, .116), (0.92, .100, .034, .096), (1.0, .090, .026, .082)],
                "long": [(0.0, .102, .118, .118), (0.18, .107, .090, .118), (0.40, .105, .050, .106), (0.62, .104, .022, .092), (0.85, .092, .012, .076), (1.0, .066, .006, .056)]}[kind]
        f.loft(h + (0, 0.094, -0.012), h + (0, -0.070 if kind == "bob" else -0.385, -0.026), [(t, w, w, a, b) for t, w, a, b in rows], k=0.003, power=2.08, cap=0.3)
    else:
        low = -0.020 if kind == "short" else -0.005
        f.loft(h + (0, 0.094, -0.012), h + (0, low, -0.034), [(0, .102, .102, .118, .118), (0.3, .101, .101, .100, .115), (0.65, .092, .092, .070, .098), (1, .070, .070, .040, .066)], k=0.003, cap=0.5)
    # Opening for the face: below the hair line, in front of the ears.
    o = Field(f.lo, f.lo + f.step * (f.n - 1), step)
    o.d = o.d[: f.n[0], : f.n[1], : f.n[2]]
    o.loft(h + (0, 0.095, 0.10), h + (0, -0.60, 0.10), [(0.0, .046, .046, .10, .044), (0.05, .064, .064, .10, .066), (0.12, .073, .073, .10, .082), (0.22, .072, .072, .10, .096), (1.0, .076, .076, .10, .104)], k=0, power=2.3, cap=0.7)
    f.cut((slice(None),) * 3, o.d, 0.014)
    f.d = gaussian_filter(f.d, 0.0070 / step)

    def lock(a, b, width, thick, bulge, k=0.010, side=(0.0, 0.0, 1.0), tip=0.12):
        """A leaf-shaped strand from [a] to the point [b], arched outwards by [bulge]."""
        ts = (0.0, 0.25, 0.5, 0.75, 0.92, 1.0)
        ws = (0.80, 1.0, 0.95, 0.66, 0.30, tip)
        f.loft(h + a, h + b, [(t, width * w, width * w, thick * min(1, w + 0.2), thick * min(1, w + 0.2), 0, bulge * 4 * t * (1 - t)) for t, w in zip(ts, ws)], k=k, front=side, cap=0.8)

    # Fringe, parted a little off the middle; the outer strands are longer.
    for x0, x1, low, z in ((-0.050, -0.074, 0.026, 0.062), (-0.034, -0.050, 0.042, 0.086), (-0.014, -0.021, 0.050, 0.099), (0.010, 0.008, 0.045, 0.101), (0.030, 0.040, 0.046, 0.092), (0.048, 0.070, 0.030, 0.066)):
        lock((x0, 0.160, 0.066 - abs(x0) * 0.3), (x1, low, z), 0.021, 0.0105, 0.026)
    for k in (-1, 1):  # strands in front of the ears
        low = {"short": -0.012, "bob": -0.070, "long": -0.190, "ponytail": -0.090, "twin": -0.080, "bun": -0.055}[kind]
        lock((k * 0.078, 0.110, 0.034), (k * 0.079, low, 0.046), 0.021, 0.0110, 0.012, side=(k * 1.0, 0, 0.35))
    if kind == "short":
        for x, z in ((-0.066, -0.052), (-0.036, -0.082), (0.0, -0.092), (0.036, -0.082), (0.066, -0.052)):
            lock((x * 0.95, 0.070, z * 1.12), (x * 0.95, -0.052, z * 0.92), 0.025, 0.013, 0.010, side=(x * 6, 0, z * 6))
    if kind in ("bob", "long"):
        y0, y1 = (-0.01, -0.088) if kind == "bob" else (-0.24, -0.455)
        for a in (-100, -60, -20, 20, 60, 100):
            u = np.array([math.sin(math.radians(a)), 0, -math.cos(math.radians(a))])
            ra, rb = ((0.098, 0.082) if kind == "bob" else (0.080, 0.058))
            lock((u[0] * ra, y0, u[2] * ra * 0.92 - 0.022), (u[0] * rb, y1 + 0.02 * abs(a) / 100, u[2] * rb * 0.92 - 0.022), 0.040 if kind == "bob" else 0.036, 0.013, 0.006, side=tuple(u))
    if kind == "ponytail":
        f.ellipsoid(h + (0, 0.142, -0.135), (0.024, 0.022, 0.020), k=0.008)
        tail(f, h, (0, 0.148, -0.150), [(0, 0.140, -0.195), (0, 0.050, -0.225), (0, -0.090, -0.215), (0, -0.230, -0.185), (0, -0.345, -0.150)], (0.022, 0.040, 0.052, 0.050, 0.032, 0.003))
    if kind == "twin":
        for k in (-1, 1):
            f.ellipsoid(h + (k * 0.104, 0.122, -0.046), (0.018, 0.022, 0.022), k=0.008)
            tail(f, h, (k * 0.112, 0.124, -0.048), [(k * 0.146, 0.112, -0.052), (k * 0.166, 0.020, -0.054), (k * 0.166, -0.110, -0.046), (k * 0.156, -0.240, -0.034), (k * 0.142, -0.350, -0.022)], (0.018, 0.033, 0.041, 0.039, 0.025, 0.003))
    if kind == "bun":
        f.ellipsoid(h + (0, 0.168, -0.118), (0.054, 0.052, 0.050), k=0.010)
    return f


def tail(f, h, root, points, radii):
    q = np.array([h + root] + [h + np.array(x) for x in points])
    t = np.arange(len(q))
    fine = np.linspace(0, t[-1], 24)
    line = Akima1DInterpolator(t, q, method="makima")(fine)
    size = Akima1DInterpolator(t, np.array(radii), method="makima")(fine)
    for i in range(len(fine) - 1):
        f.cone(line[i], line[i + 1], size[i], size[i + 1], k=0.004)


# ------------------------------------------------------------------------------------------ face lines
def face_lines(f: Field, p) -> list[tuple[int, np.ndarray]]:
    """Lines on the face: 0 = construction cross, 1 = eyes, brows and mouth, 2 = the fine line around the iris. Points lie just above the skin."""
    h = p["head"]

    def on_skin(points):
        q = np.array([h + (x, y, 0.13) for x, y in points], float)
        for _ in range(60):
            q[:, 2] -= np.clip(f.value(q), 0.0, 0.01) * 0.9
        return q + (0, 0, 0.0022)

    def arc(x0, y0, x1, y1, lift, n=9):
        t = np.linspace(0, 1, n)
        return [(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u + lift * 4 * u * (1 - u)) for u in t]

    out = [(0, on_skin([(0, y) for y in np.linspace(0.150, -0.060, 24)]))]
    out.append((0, on_skin([(x, 0.044) for x in np.linspace(-0.074, 0.074, 25)])))
    for k in (-1, 1):
        out.append((1, on_skin(arc(k * 0.0165, 0.0430, k * 0.0570, 0.0480, 0.0150))))  # upper lid
        out.append((1, on_skin(arc(k * 0.0240, 0.0300, k * 0.0500, 0.0320, -0.0035, 6))))  # lower lid
        out.append((2, on_skin([(k * 0.0355 + 0.0105 * math.cos(a), 0.0440 + 0.0140 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 15)])))  # iris
        out.append((1, on_skin([(k * 0.0355 + 0.0028 * math.cos(a), 0.0435 + 0.0045 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 11)])))  # pupil
        out.append((1, on_skin(arc(k * 0.0170, 0.0730, k * 0.0590, 0.0745, 0.0060, 7))))  # brow
    out.append((1, on_skin(arc(-0.0125, -0.0195, 0.0125, -0.0195, -0.0022, 7))))
    return out


# ------------------------------------------------------------------------------------------ skinning
def weights(v, p, names, f: Field):
    """Up to four bones per vertex, by distance to the bone segments, blended widely where the body bends widely."""
    def seg(a, b):
        ab = b - a
        t = np.clip(((v - a) @ ab) / max(1e-9, ab @ ab), 0, 1)
        return np.linalg.norm(v - (a + t[:, None] * ab), axis=1)

    index = {n: i for i, n in enumerate(names)}
    w = np.zeros((len(v), len(names)))
    x, y = v[:, 0], v[:, 1]
    apart = f.value(v, f.arm)

    def smooth(a, b, t):
        u = np.clip((t - a) / (b - a), 0, 1)
        return u * u * (3 - 2 * u)

    # Trunk: handed from bone to bone going up.
    levels = [("pelvis", 0.0), ("spine", p["spine"][1]), ("chest", p["chest"][1]), ("neck", p["neck"][1]), ("head", p["head"][1])]
    trunk = np.zeros_like(w)
    left = np.ones(len(v))
    for (n, _), (m, top), soft in zip(levels[::-1], levels[::-1], (0.028, 0.035, 0.085, 0.085, 1)):
        share = smooth(top - soft, top + soft, y) if n != "pelvis" else 1.0
        if n == "head":  # jaw and chin hang below the head joint, in front of the neck
            share = np.maximum(share, smooth(0.030, 0.062, v[:, 2]) * (y > p["neck"][1] + 0.055) * (np.abs(x) < 0.09))
        trunk[:, index[n]] = left * share
        left = left * (1 - share)
    w += trunk
    for s, k in (("L", -1), ("R", 1)):
        sx = x * k
        sh, el, wr = p[f"shoulder_{s}"], p[f"elbow_{s}"], p[f"wrist_{s}"]
        high = smooth(sh[1] - 0.17, sh[1] - 0.09, y)
        arm = (smooth(-0.004, 0.004, apart) * (1 - high) + smooth(-0.012, 0.050, apart) * high) * (sx > 0.05)
        collar = smooth(0.030, abs(sh[0]) - 0.02, sx) * smooth(sh[1] - 0.12, sh[1] - 0.01, y) * (y < p["neck"][1] + 0.06) * (1 - arm) * 0.8
        fore = smooth(el[1] + 0.040, el[1] - 0.040, y)
        palm = smooth(wr[1] + 0.022, wr[1] - 0.022, y)
        w *= (1 - arm - collar)[:, None]
        w[:, index[f"clavicle_{s}"]] += collar
        w[:, index[f"shoulder_{s}"]] += arm * (1 - fore)
        w[:, index[f"elbow_{s}"]] += arm * fore * (1 - palm)
        own = arm * palm
        fingers = np.stack([np.minimum(np.minimum(seg(p[f"{n}_1_{s}"], p[f"{n}_2_{s}"]), seg(p[f"{n}_2_{s}"], p[f"{n}_3_{s}"])), seg(p[f"{n}_3_{s}"], p[f"{n}_3_{s}"] - (0, TIP[n], 0))) for n in FINGERS], 1)
        near = fingers.argmin(1)
        for i, n in enumerate(FINGERS):
            j = [p[f"{n}_{q}_{s}"][1] for q in (1, 2, 3)]
            mine = own * (near == i) * (fingers[:, i] < 0.020)
            soft = 0.009
            one = smooth(j[0] + soft, j[0] - soft, y)
            two = smooth(j[1] + 0.006, j[1] - 0.006, y)
            three = smooth(j[2] + 0.005, j[2] - 0.005, y)
            w[:, index[f"{n}_1_{s}"]] += mine * one * (1 - two)
            w[:, index[f"{n}_2_{s}"]] += mine * two * (1 - three)
            w[:, index[f"{n}_3_{s}"]] += mine * three
            own = own - mine * one
        w[:, index[f"wrist_{s}"]] += own
        # Leg
        hp, kn, an, ft = (p[f"{b}_{s}"] for b in ("hip", "knee", "ankle", "foot"))
        side = smooth(-0.012, 0.012, sx)
        # The crease runs from the hip bone in front down to the crotch.
        top = hp[1] - 0.005 + 0.75 * (sx - 0.055)
        leg = smooth(0.065, -0.065, y - top) * side * (1 - arm) * (y < 0.10)
        shin = smooth(kn[1] + 0.050, kn[1] - 0.050, y)
        heel = smooth(an[1] + 0.028, an[1] - 0.024, y)
        toe = smooth(ft[2] - 0.022, ft[2] + 0.022, v[:, 2]) * heel
        w *= (1 - leg)[:, None]
        w[:, index[f"hip_{s}"]] += leg * (1 - shin)
        w[:, index[f"knee_{s}"]] += leg * shin * (1 - heel)
        w[:, index[f"ankle_{s}"]] += leg * shin * heel * (1 - toe)
        w[:, index[f"foot_{s}"]] += leg * shin * heel * toe
    return w / np.maximum(1e-9, w.sum(1, keepdims=True))


def part_of(n):
    if n in ("head", "neck"):
        return 1
    if n in ("pelvis", "spine", "chest") or n.startswith("clavicle"):
        return 2
    if n.startswith(("shoulder", "elbow")):
        return 3
    if n.startswith(("hip", "knee", "ankle", "foot")):
        return 4
    return 5


def orient(v, n, tri):
    c = np.cross(v[tri[:, 1]] - v[tri[:, 0]], v[tri[:, 2]] - v[tri[:, 0]])
    flip = (c * n[tri[:, 0]]).sum(1) < 0
    tri[flip] = tri[flip][:, ::-1]
    return tri


def write_mesh(path, p, names, v, n, tri, w, lines):
    assert len(v) < 65536
    with open(path, "wb") as fh:
        fh.write(b"ARTM" + struct.pack("<HH", 2, len(names)))
        for name in names:
            fh.write(struct.pack("<B", len(name)) + name.encode() + struct.pack("<3f", *p[name]))
        order = np.argsort(-w, 1)[:, :4]
        top = np.take_along_axis(w, order, 1)
        q = np.round(top / top.sum(1, keepdims=True) * 255).astype(int)
        q[:, 0] += 255 - q.sum(1)
        fh.write(struct.pack("<I", len(v)))
        for i in range(len(v)):
            fh.write(struct.pack("<3f3fB4B4B", *v[i], *n[i], part_of(names[order[i, 0]]), *order[i], *q[i]))
        fh.write(struct.pack("<I", len(tri)) + tri.astype("<u2").tobytes())
        # Lines drawn on the surface; they move with the head.
        fh.write(struct.pack("<H", len(lines)))
        for kind, points in lines:
            fh.write(struct.pack("<BB", kind, len(points)) + points.astype("<f4").tobytes())


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "..", "feature", "practice", "src", "main", "resources", "mannequin")
    os.makedirs(out, exist_ok=True)
    for name, male, plain in (("female", False, False), ("male", True, False), ("plain", False, True)):
        p = skeleton(male)
        names = sorted(p)
        f = body_field(p, male, 0.0040, plain)
        v, tri = f.mesh(17000)
        n = f.gradient(v)
        write_mesh(os.path.join(out, f"{name}.bin"), p, names, v, n, orient(v, n, tri), weights(v, p, names, f), face_lines(f, p))
        print(name, len(v), len(tri))
    p = skeleton(False)
    names = sorted(p)
    for kind in HAIR:
        f = hair_field(p, kind, 0.0040)
        v, tri = f.mesh(3600)
        n = f.gradient(v)
        w = np.zeros((len(v), len(names)))
        w[:, names.index("head")] = 1
        write_mesh(os.path.join(out, f"hair_{kind}.bin"), p, names, v, n, orient(v, n, tri), w, [])
        print("hair", kind, len(v), len(tri))


if __name__ == "__main__":
    main()
