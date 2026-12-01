"""Small geometry helpers for authoring curriculum diagrams, guide specs and demos.

Diagram space is 800 x 640 (see LearningScreen.VectorDiagramCard).
Exercise/guide space and demo space are 1080 x 1080 (practice canvas).
"""

import math

GUIDE = "#94A3B8"   # light reference / construction lines
INK = "#1E293B"     # final line
GOOD = "#2563EB"    # the line being taught
ACCENT = "#10B981"  # points / emphasis
WRONG = "#EF4444"   # mistake diagrams


def _r(v):
    return round(float(v), 1)


# ---------- diagram primitives (800 x 640) ----------

def line(x1, y1, x2, y2, color=GOOD, width=3, dashed=False):
    p = {"shape": "LINE", "x1": _r(x1), "y1": _r(y1), "x2": _r(x2), "y2": _r(y2), "color": color}
    if width != 3:
        p["width"] = width
    if dashed:
        p["dashed"] = True
    return p


def arrow(x1, y1, x2, y2, color=ACCENT, width=3):
    p = line(x1, y1, x2, y2, color, width)
    p["shape"] = "ARROW"
    return p


def dot(x, y, color=ACCENT, radius=7):
    return {"shape": "DOT", "x1": _r(x), "y1": _r(y), "x2": _r(radius), "y2": 0.0, "color": color}


def rect(x1, y1, x2, y2, color=GUIDE, width=3, dashed=False):
    p = line(x1, y1, x2, y2, color, width, dashed)
    p["shape"] = "RECT"
    return p


def oval(x1, y1, x2, y2, color=GOOD, width=3, dashed=False):
    p = line(x1, y1, x2, y2, color, width, dashed)
    p["shape"] = "OVAL"
    return p


def poly(points, color=GOOD, width=3, dashed=False, closed=False):
    pts = list(points)
    if closed:
        pts = pts + [pts[0]]
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    p = {
        "shape": "POLYLINE",
        "x1": _r(min(xs)), "y1": _r(min(ys)), "x2": _r(max(xs)), "y2": _r(max(ys)),
        "points": [_r(c) for pt in pts for c in pt],
        "color": color,
    }
    if width != 3:
        p["width"] = width
    if dashed:
        p["dashed"] = True
    return p


# ---------- curve sampling ----------

def quad(p0, p1, p2, n=24):
    out = []
    for i in range(n + 1):
        t = i / n
        u = 1 - t
        out.append((u * u * p0[0] + 2 * u * t * p1[0] + t * t * p2[0],
                    u * u * p0[1] + 2 * u * t * p1[1] + t * t * p2[1]))
    return out


def cubic(p0, p1, p2, p3, n=32):
    out = []
    for i in range(n + 1):
        t = i / n
        u = 1 - t
        out.append((u ** 3 * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t ** 3 * p3[0],
                    u ** 3 * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t ** 3 * p3[1]))
    return out


def ellipse_pts(cx, cy, rx, ry, rot_deg=0.0, n=48, start_deg=0.0, sweep_deg=360.0):
    rot = math.radians(rot_deg)
    out = []
    for i in range(n + 1):
        a = math.radians(start_deg + sweep_deg * i / n)
        x, y = rx * math.cos(a), ry * math.sin(a)
        out.append((cx + x * math.cos(rot) - y * math.sin(rot), cy + x * math.sin(rot) + y * math.cos(rot)))
    return out


def polygon_segments(points, closed=True):
    pts = list(points)
    pairs = list(zip(pts, pts[1:] + ([pts[0]] if closed else [])))
    return [{"x1": _r(a[0]), "y1": _r(a[1]), "x2": _r(b[0]), "y2": _r(b[1])} for a, b in pairs]


def regular_polygon(cx, cy, r, n, start_deg=-90.0):
    return [(cx + r * math.cos(math.radians(start_deg + 360.0 * i / n)),
             cy + r * math.sin(math.radians(start_deg + 360.0 * i / n))) for i in range(n)]


def hatch_in_box(x1, y1, x2, y2, angle_deg, spacing):
    """Parallel hatch segments clipped to an axis-aligned box (Liang-Barsky style clip)."""
    a = math.radians(angle_deg)
    dx, dy = math.cos(a), math.sin(a)
    nx, ny = -dy, dx
    cx, cy = (x1 + x2) / 2, (y1 + y2) / 2
    half = math.hypot(x2 - x1, y2 - y1) / 2
    segs = []
    k = -half
    while k <= half + 1e-6:
        px, py = cx + nx * k, cy + ny * k
        t0, t1 = -1e9, 1e9
        ok = True
        for p, d, lo, hi in ((px, dx, x1, x2), (py, dy, y1, y2)):
            if abs(d) < 1e-9:
                if p < lo or p > hi:
                    ok = False
                continue
            ta, tb = (lo - p) / d, (hi - p) / d
            t0, t1 = max(t0, min(ta, tb)), min(t1, max(ta, tb))
        if ok and t1 - t0 > 20:
            segs.append({"x1": _r(px + dx * t0), "y1": _r(py + dy * t0), "x2": _r(px + dx * t1), "y2": _r(py + dy * t1)})
        k += spacing
    return segs


def cps(*pts):
    return [{"x": _r(x), "y": _r(y)} for x, y in pts]


# ---------- demos (1080 x 1080) ----------

def demo_points(pts, t0=0, dt=28):
    return [{"x": _r(x), "y": _r(y), "t": t0 + i * dt} for i, (x, y) in enumerate(pts)]


def lerp_pts(a, b, n=12):
    return [(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(n + 1)]
