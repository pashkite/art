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


# ---------- observation helpers (F02+) ----------

def transform(pts, dx=0.0, dy=0.0, s=1.0, ox=0.0, oy=0.0):
    """Scale about (ox, oy) then translate."""
    return [(ox + (x - ox) * s + dx, oy + (y - oy) * s + dy) for x, y in pts]


def mirror_x(pts, axis_x):
    return [(2 * axis_x - x, y) for x, y in pts]


def reflect(pts, a, b):
    """Reflect points across the line through a and b."""
    ax, ay = a
    dx, dy = b[0] - ax, b[1] - ay
    n = math.hypot(dx, dy)
    ux, uy = dx / n, dy / n
    out = []
    for x, y in pts:
        px, py = x - ax, y - ay
        d = px * ux + py * uy
        fx, fy = ax + d * ux, ay + d * uy
        out.append((2 * fx - x, 2 * fy - y))
    return out


def convex_hull(points):
    pts = sorted(set((round(x, 3), round(y, 3)) for x, y in points))
    if len(pts) <= 2:
        return pts

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lower, upper = [], []
    for p in pts:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], p) <= 0:
            lower.pop()
        lower.append(p)
    for p in reversed(pts):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], p) <= 0:
            upper.pop()
        upper.append(p)
    return lower[:-1] + upper[:-1]


def simplify(pts, tol):
    """Ramer-Douglas-Peucker on an open polyline."""
    if len(pts) < 3:
        return list(pts)
    a, b = pts[0], pts[-1]
    if math.hypot(b[0] - a[0], b[1] - a[1]) < 1e-6:
        # Closed loop: a chord-distance test is meaningless, so split at the farthest vertex.
        far = max(range(len(pts)), key=lambda i: math.hypot(pts[i][0] - a[0], pts[i][1] - a[1]))
        if far in (0, len(pts) - 1):
            return [a, b]
        return simplify(pts[: far + 1], tol)[:-1] + simplify(pts[far:], tol)
    dx, dy = b[0] - a[0], b[1] - a[1]
    n = math.hypot(dx, dy) or 1e-9
    best, idx = -1.0, 0
    for i in range(1, len(pts) - 1):
        d = abs(dy * pts[i][0] - dx * pts[i][1] + b[0] * a[1] - b[1] * a[0]) / n
        if d > best:
            best, idx = d, i
    if best <= tol:
        return [a, b]
    return simplify(pts[: idx + 1], tol)[:-1] + simplify(pts[idx:], tol)


def simplify_closed(pts, tol):
    """RDP on a closed loop: split at the vertex farthest from the first one, simplify both halves."""
    pts = list(pts)
    if len(pts) < 4:
        return pts
    far = max(range(len(pts)), key=lambda i: (pts[i][0] - pts[0][0]) ** 2 + (pts[i][1] - pts[0][1]) ** 2)
    a = simplify(pts[: far + 1], tol)
    b = simplify(pts[far:] + [pts[0]], tol)
    return a[:-1] + b[:-1]


def visible_runs(pts, occluders, closed=True):
    """Splits a sampled outline into the runs not inside any occluder.

    occluders: callables (x, y) -> True when the point is hidden behind that shape.
    """
    seq = list(pts) + ([pts[0]] if closed else [])
    runs, cur = [], []
    for p in seq:
        if any(o(*p) for o in occluders):
            if len(cur) >= 2:
                runs.append(cur)
            cur = []
        else:
            cur.append(p)
    if len(cur) >= 2:
        runs.append(cur)
    if closed and len(runs) >= 2 and runs[0][0] == seq[0] and runs[-1][-1] == seq[-1]:
        runs[0] = runs[-1][:-1] + runs[0]
        runs.pop()
    return runs


def in_circle(cx, cy, r):
    return lambda x, y: (x - cx) ** 2 + (y - cy) ** 2 < (r - 0.5) ** 2


def in_rect(x1, y1, x2, y2):
    return lambda x, y: x1 + 0.5 < x < x2 - 0.5 and y1 + 0.5 < y < y2 - 0.5


def rect_pts(x1, y1, x2, y2, per_side=12):
    out = []
    for a, b in (((x1, y1), (x2, y1)), ((x2, y1), (x2, y2)), ((x2, y2), (x1, y2)), ((x1, y2), (x1, y1))):
        out += lerp_pts(a, b, per_side)[:-1]
    return out


def flat(poly):
    return [_r(c) for p in poly for c in p]


def segments_of(polys, closed_flags=None):
    segs = []
    for i, p in enumerate(polys):
        closed = closed_flags[i] if closed_flags else False
        segs += polygon_segments(p, closed=closed)
    return segs


def fit_into(pts_list, box, pad=0.0):
    """Uniformly scales/translates a set of polylines into box=(x1,y1,x2,y2)."""
    xs = [x for p in pts_list for x, _ in p]
    ys = [y for p in pts_list for _, y in p]
    w, h = max(xs) - min(xs), max(ys) - min(ys)
    bw, bh = box[2] - box[0] - 2 * pad, box[3] - box[1] - 2 * pad
    s = min(bw / w if w > 1e-9 else float('inf'), bh / h if h > 1e-9 else float('inf'))
    if s == float('inf'):
        s = 1.0
    ox = box[0] + pad + (bw - w * s) / 2 - min(xs) * s
    oy = box[1] + pad + (bh - h * s) / 2 - min(ys) * s
    return [[(ox + x * s, oy + y * s) for x, y in p] for p in pts_list]
