"""Tiny 3D helper for authoring form/space content (F03+).

Solids are meshes with outward faces. A camera rotates the world (yaw about Y, then pitch about X)
and projects orthographically to screen space (y down). The drawn lines of a solid are:
  * feature edges (box corners, cylinder rims) with at least one adjacent face facing the viewer,
  * silhouette edges of smooth regions (one adjacent face front-facing, the other back-facing).
Hidden feature edges can be requested separately (transparent box). Occlusion between solids is
resolved by clipping against the projected outline (convex hull) of nearer solids.
"""

import math

from curriculum_geometry import convex_hull, visible_runs


def _sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def _cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def _norm(v):
    n = math.sqrt(v[0] ** 2 + v[1] ** 2 + v[2] ** 2) or 1e-12
    return (v[0] / n, v[1] / n, v[2] / n)


class Camera:
    def __init__(self, yaw=35.0, pitch=25.0, scale=200.0, cx=540.0, cy=540.0):
        self.cy_, self.sy_ = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        self.cp_, self.sp_ = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
        self.scale, self.cx, self.cy = scale, cx, cy

    def rot(self, v):
        x, y, z = v
        x, z = x * self.cy_ + z * self.sy_, -x * self.sy_ + z * self.cy_
        y, z = y * self.cp_ - z * self.sp_, y * self.sp_ + z * self.cp_
        return (x, y, z)

    def project(self, p):
        x, y, _ = self.rot(p)
        return (self.cx + x * self.scale, self.cy - y * self.scale)

    def depth(self, p):
        return self.rot(p)[2]

    def facing(self, normal):
        return self.rot(normal)[2] > 1e-9

    def facing_at(self, normal, point):
        return self.facing(normal)

    def nearness(self, p):
        return self.depth(p)


class PerspectiveCamera:
    """Pinhole camera at `eye`, turned by yaw (about Y) and tilted by pitch (up > 0).

    Screen y grows downward. With pitch 0 the horizon (eye level) is the line y = cy.
    """

    def __init__(self, eye=(0.0, 1.6, -6.0), yaw=0.0, pitch=0.0, focal=900.0, cx=540.0, cy=540.0):
        self.eye = eye
        y, p = math.radians(yaw), math.radians(pitch)
        fwd = (math.sin(y), 0.0, math.cos(y))
        up = (0.0, 1.0, 0.0)
        self.right = (math.cos(y), 0.0, -math.sin(y))
        self.fwd = tuple(fwd[i] * math.cos(p) + up[i] * math.sin(p) for i in range(3))
        self.up = tuple(up[i] * math.cos(p) - fwd[i] * math.sin(p) for i in range(3))
        self.focal, self.cx, self.cy = focal, cx, cy

    def rot(self, v):
        return (sum(v[i] * self.right[i] for i in range(3)), sum(v[i] * self.up[i] for i in range(3)),
                sum(v[i] * self.fwd[i] for i in range(3)))

    def project(self, p):
        x, y, z = self.rot(_sub(p, self.eye))
        z = max(z, 1e-3)
        return (self.cx + self.focal * x / z, self.cy - self.focal * y / z)

    def depth(self, p):
        return self.rot(_sub(p, self.eye))[2]

    def nearness(self, p):
        return -self.depth(p)

    def facing_at(self, normal, point):
        to_eye = _sub(self.eye, point)
        return sum(normal[i] * to_eye[i] for i in range(3)) > 1e-9

    def facing(self, normal):  # direction-only fallback (not exact under perspective)
        return self.rot(normal)[2] < -1e-9

    def vanishing_point(self, direction):
        x, y, z = self.rot(direction)
        if abs(z) < 1e-9:
            return None
        if z < 0:
            x, y, z = -x, -y, -z
        return (self.cx + self.focal * x / z, self.cy - self.focal * y / z)

    def horizon_y(self):
        """Screen y of the horizon at the screen centre column (exact for pitch-only tilt)."""
        vp = self.vanishing_point(self.fwd[0:1] + (0.0,) + self.fwd[2:3]) if abs(self.fwd[1]) < 0.999 else None
        return vp[1] if vp else self.cy


class Solid:
    def __init__(self, verts, faces, smooth=False, smooth_edges=None):
        self.verts = list(verts)
        self.faces = [list(f) for f in faces]
        self.smooth_all = smooth
        self.smooth_edges = set(smooth_edges or ())

    def normal(self, face):
        a, b, c = (self.verts[i] for i in face[:3])
        return _norm(_cross(_sub(b, a), _sub(c, a)))

    def edges(self):
        out = {}
        for fi, f in enumerate(self.faces):
            for i in range(len(f)):
                a, b = f[i], f[(i + 1) % len(f)]
                out.setdefault((min(a, b), max(a, b)), []).append(fi)
        return out

    def transformed(self, fn):
        return Solid([fn(v) for v in self.verts], self.faces, self.smooth_all, self.smooth_edges)

    def moved(self, dx=0.0, dy=0.0, dz=0.0):
        return self.transformed(lambda v: (v[0] + dx, v[1] + dy, v[2] + dz))

    def rotated_y(self, deg):
        c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
        return self.transformed(lambda v: (v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c))

    def rotated_z(self, deg):
        c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
        return self.transformed(lambda v: (v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]))

    def rotated_x(self, deg):
        c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
        return self.transformed(lambda v: (v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c))

    def center(self):
        n = len(self.verts)
        return tuple(sum(v[i] for v in self.verts) / n for i in range(3))


# ---------------------------------------------------------------- builders

def box(w=1.0, h=1.0, d=1.0):
    x, y, z = w / 2, h / 2, d / 2
    v = [(-x, -y, -z), (x, -y, -z), (x, y, -z), (-x, y, -z), (-x, -y, z), (x, -y, z), (x, y, z), (-x, y, z)]
    f = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 4, 7, 3], [1, 2, 6, 5], [3, 7, 6, 2], [0, 1, 5, 4]]
    return Solid(v, f)


def prism(polygon_xz, h=1.0, smooth_sides=False):
    """Extrudes a CCW (seen from +Y) polygon in the XZ plane from y=-h/2 to y=+h/2."""
    # Side faces get outward normals from the winding (works for concave outlines such as stairs);
    # that needs a negative shoelace area in (x, z).
    area = sum(polygon_xz[i][0] * polygon_xz[(i + 1) % len(polygon_xz)][1] - polygon_xz[(i + 1) % len(polygon_xz)][0] * polygon_xz[i][1]
               for i in range(len(polygon_xz)))
    if area > 0:
        polygon_xz = list(reversed(polygon_xz))
    n = len(polygon_xz)
    bottom = [(x, -h / 2, z) for x, z in polygon_xz]
    top = [(x, h / 2, z) for x, z in polygon_xz]
    v = bottom + top
    faces = [list(range(n - 1, -1, -1)) if False else list(range(n))[::-1], [n + i for i in range(n)]]
    smooth = set()
    for i in range(n):
        j = (i + 1) % n
        faces.append([i, j, n + j, n + i])
        if smooth_sides:
            smooth.add((min(i, n + i), max(i, n + i)))
    s = Solid(v, faces, smooth_edges=smooth)
    # make sure caps point outward (top +Y, bottom -Y)
    if s.normal(s.faces[1])[1] < 0:
        s.faces[1] = s.faces[1][::-1]
    if s.normal(s.faces[0])[1] > 0:
        s.faces[0] = s.faces[0][::-1]
    return s


def regular_poly_xz(r, n, start_deg=90.0):
    return [(r * math.cos(math.radians(start_deg + 360 * i / n)), -r * math.sin(math.radians(start_deg + 360 * i / n))) for i in range(n)]


def cylinder(r=0.5, h=1.0, n=64):
    return prism(regular_poly_xz(r, n), h, smooth_sides=True)


def revolve(profile, n=64, close_top=True, close_bottom=True):
    """Surface of revolution about Y. profile: [(radius, y), ...] from bottom to top."""
    rings = []
    verts = []
    for r, y in profile:
        ring = []
        for i in range(n):
            a = 2 * math.pi * i / n
            ring.append(len(verts))
            verts.append((r * math.cos(a), y, -r * math.sin(a)))
        rings.append(ring)
    faces, smooth = [], set()
    for k in range(len(rings) - 1):
        for i in range(n):
            j = (i + 1) % n
            faces.append([rings[k][i], rings[k][j], rings[k + 1][j], rings[k + 1][i]])
            smooth.add((min(rings[k][i], rings[k + 1][i]), max(rings[k][i], rings[k + 1][i])))
            if 0 < k:
                smooth.add((min(rings[k][i], rings[k][j]), max(rings[k][i], rings[k][j])))
    if close_bottom:
        faces.append(rings[0][::-1])
    if close_top:
        faces.append(rings[-1])
    s = Solid(verts, faces, smooth_edges=smooth)
    c = s.center()
    for k, f in enumerate(s.faces):
        mid = tuple(sum(s.verts[i][a] for i in f) / len(f) for a in range(3))
        if sum(s.normal(f)[a] * (mid[a] - c[a]) for a in range(3)) < 0:
            s.faces[k] = f[::-1]
    return s


def cone(r=0.5, h=1.0, n=64):
    v = [(r * math.cos(2 * math.pi * i / n), -h / 2, -r * math.sin(2 * math.pi * i / n)) for i in range(n)] + [(0.0, h / 2, 0.0)]
    apex = n
    faces = [list(range(n))[::-1]]
    smooth = set()
    for i in range(n):
        j = (i + 1) % n
        faces.append([i, j, apex])
        smooth.add((min(i, apex), max(i, apex)))
    s = Solid(v, faces, smooth_edges=smooth)
    if s.normal(s.faces[0])[1] > 0:
        s.faces[0] = s.faces[0][::-1]
    c = s.center()
    for k in range(1, len(s.faces)):
        f = s.faces[k]
        mid = tuple(sum(s.verts[i][a] for i in f) / len(f) for a in range(3))
        if sum(s.normal(f)[a] * (mid[a] - c[a]) for a in range(3)) < 0:
            s.faces[k] = f[::-1]
    return s


def sphere(r=0.5, n=48, m=24):
    s = revolve([(r * math.sin(math.pi * k / m) + 1e-6, -r * math.cos(math.pi * k / m)) for k in range(m + 1)], n, False, False)
    s.smooth_all = True
    return s


# ---------------------------------------------------------------- line extraction

def _is_smooth(s, key):
    return s.smooth_all or key in s.smooth_edges


def _face_centroid(solid, f):
    return tuple(sum(solid.verts[i][a] for i in f) / len(f) for a in range(3))


def drawn_edges(solid, cam, hidden=False):
    """Visible drawn edges (or, with hidden=True, the hidden feature edges) as 2D segments."""
    facing = [cam.facing_at(solid.normal(f), _face_centroid(solid, f)) for f in solid.faces]
    segs = []
    for (a, b), fs in solid.edges().items():
        fr = [facing[f] for f in fs]
        if _is_smooth(solid, (a, b)):
            show = (not hidden) and len(fr) == 2 and fr[0] != fr[1]
        else:
            show = (not any(fr)) if hidden else any(fr)
        if show:
            segs.append((cam.project(solid.verts[a]), cam.project(solid.verts[b])))
    return chain(segs)


def outline(solid, cam):
    return convex_hull([cam.project(v) for v in solid.verts])


def chain(segs, tol=0.6):
    """Greedily joins 2D segments that share endpoints into polylines."""
    segs = [list(s) for s in segs]
    out = []

    def close(p, q):
        return abs(p[0] - q[0]) < tol and abs(p[1] - q[1]) < tol

    while segs:
        line = segs.pop()
        grew = True
        while grew:
            grew = False
            for i, (a, b) in enumerate(segs):
                if close(line[-1], a):
                    line.append(b)
                elif close(line[-1], b):
                    line.append(a)
                elif close(line[0], b):
                    line.insert(0, a)
                elif close(line[0], a):
                    line.insert(0, b)
                else:
                    continue
                segs.pop(i)
                grew = True
                break
        out.append(line)
    return out


def _in_poly(poly):
    def inside(x, y):
        n = len(poly)
        sign = 0
        for i in range(n):
            ax, ay = poly[i]
            bx, by = poly[(i + 1) % n]
            c = (bx - ax) * (y - ay) - (by - ay) * (x - ax)
            if abs(c) < 1e-6:
                return False
            s = 1 if c > 0 else -1
            if sign == 0:
                sign = s
            elif s != sign:
                return False
        return True
    return inside


def _densify(line, step=6.0):
    out = [line[0]]
    for a, b in zip(line, line[1:]):
        n = max(1, int(math.hypot(b[0] - a[0], b[1] - a[1]) / step))
        out += [(a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n) for k in range(1, n + 1)]
    return out


def scene_lines(solids, cam):
    """Visible lines of several separate solids, nearer solids hiding farther ones."""
    order = sorted(solids, key=lambda s: cam.nearness(s.center()), reverse=True)  # nearest first
    lines = []
    for i, s in enumerate(order):
        occluders = [_in_poly(outline(o, cam)) for o in order[:i]]
        for line in drawn_edges(s, cam):
            pts = _densify(line)
            lines += visible_runs(pts, occluders, closed=False) if occluders else [pts]
    return [simplify_line(l) for l in lines if len(l) >= 2]


def scene_lines_of(subjects, solids, cam, always_occluders=()):
    """Visible lines of `subjects` only, hidden by any nearer solid in `solids` (subjects included) and
    always by `always_occluders` (e.g. real objects in front of their own water reflections)."""
    order = sorted(solids, key=lambda s: cam.nearness(s.center()), reverse=True)
    fixed = [_in_poly(outline(o, cam)) for o in always_occluders]
    lines = []
    for i, s in enumerate(order):
        if not any(s is t for t in subjects):
            continue
        occluders = fixed + [_in_poly(outline(o, cam)) for o in order[:i] if not any(o is a for a in always_occluders)]
        for line in drawn_edges(s, cam):
            pts = _densify(line)
            lines += visible_runs(pts, occluders, closed=False) if occluders else [pts]
    return [simplify_line(l) for l in lines if len(l) >= 2]


def simplify_line(line, tol=0.8):
    from curriculum_geometry import simplify
    return simplify(line, tol) if len(line) > 2 else line


def contour(points3d, normals3d, cam, occluders=()):
    """Visible runs of a 3D curve on a surface (point visible when its surface normal faces the viewer)."""
    pts2 = [cam.project(p) for p in points3d]
    runs, cur = [], []
    for p3, p2, n in zip(points3d, pts2, normals3d):
        if cam.facing_at(n, p3) and not any(o(*p2) for o in occluders):
            cur.append(p2)
        else:
            if len(cur) >= 2:
                runs.append(cur)
            cur = []
    if len(cur) >= 2:
        runs.append(cur)
    return [simplify_line(r) for r in runs]


def circle3d(center, radius, axis="y", n=96):
    cx, cy, cz = center
    pts, nrm = [], []
    for i in range(n + 1):
        a = 2 * math.pi * i / n
        c, s = math.cos(a) * radius, math.sin(a) * radius
        if axis == "y":
            p, d = (cx + c, cy, cz + s), (c, 0, s)
        elif axis == "x":
            p, d = (cx, cy + c, cz + s), (0, c, s)
        else:
            p, d = (cx + c, cy + s, cz), (c, s, 0)
        pts.append(p)
        nrm.append(d)
    return pts, nrm


def full_curve(points3d, cam):
    return [cam.project(p) for p in points3d]
