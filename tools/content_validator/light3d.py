"""Directional-light geometry for value/shadow content (F05+), built on solid3d.

Every function returns 2D polylines in screen space for a given camera:
  * terminators (where the surface normal is perpendicular to the light),
  * cast-shadow outlines on the ground plane y = 0 (hidden where the object stands in front),
  * shadow-side faces of polyhedra, reflected-light and contact-shadow boundaries, highlights.
`light` is the unit vector from the surface toward the light.
"""

import math

import solid3d as s3
from curriculum_geometry import convex_hull, visible_runs


def norm(v):
    n = math.sqrt(sum(c * c for c in v)) or 1e-12
    return tuple(c / n for c in v)


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def light_dir(azimuth_deg, elevation_deg):
    """Azimuth 0 = from +x (right), 90 = from +z (the viewer's side for the default cameras),
    180 = from -x (left), 270 = from -z (behind the objects); elevation above the ground."""
    a, e = math.radians(azimuth_deg), math.radians(elevation_deg)
    return (math.cos(e) * math.cos(a), math.sin(e), math.cos(e) * math.sin(a))


def _perp_basis(n):
    n = norm(n)
    helper = (0.0, 1.0, 0.0) if abs(n[1]) < 0.9 else (1.0, 0.0, 0.0)
    u = norm(s3._cross(n, helper))
    v = norm(s3._cross(n, u))
    return u, v


def view_dir(cam):
    """Unit vector from the scene toward an orthographic camera."""
    # Camera.rot maps world -> view; the viewer looks along -z, so +z in view space points at the viewer.
    # The camera rotation is orthonormal, so its inverse is the transpose: rot^T (0, 0, 1).
    return norm((-cam.sy_ * cam.cp_, cam.sp_, cam.cy_ * cam.cp_))


def shadow_polygon_ground(solid, light):
    """Convex outline (on y = 0) of the shadow of a convex solid resting on or above the ground."""
    pts = []
    for v in solid.verts:
        t = v[1] / light[1]
        pts.append((v[0] - light[0] * t, v[2] - light[2] * t))
    return convex_hull(pts)


def _footprint(solid, eps=1e-3):
    return convex_hull([(v[0], v[2]) for v in solid.verts if v[1] < eps]) or []


def _densify3(poly3, step=0.03):
    out = []
    for a, b in zip(poly3, poly3[1:]):
        n = max(1, int(math.dist(a, b) / step))
        out += [tuple(a[i] + (b[i] - a[i]) * k / n for i in range(3)) for k in range(n)]
    out.append(poly3[-1])
    return out


def cast_shadow(solid, light, cam, blockers=()):
    """Visible outline of `solid`'s ground shadow. Parts under the object's own footprint and parts
    hidden behind the object (or other blockers) from the camera are removed."""
    poly = shadow_polygon_ground(solid, light)
    loop3 = _densify3([(x, 0.0, z) for x, z in poly] + [(poly[0][0], 0.0, poly[0][1])])
    foot = _footprint(solid)
    occl_objs = [solid] + list(blockers)
    outlines = [(o, s3._in_poly(s3.outline(o, cam))) for o in occl_objs]
    in_foot = _in_poly_xz(foot, 0.02) if len(foot) >= 3 else (lambda x, z: False)
    pts2, keep = [], []
    for p in loop3:
        p2 = cam.project(p)
        hidden = in_foot(p[0], p[2])
        if not hidden:
            for o, inside in outlines:
                if inside(*p2) and cam.nearness(o.center()) > cam.nearness(p):
                    hidden = True
                    break
        pts2.append(p2)
        keep.append(not hidden)
    return _runs(pts2, keep)


def _in_poly_xz(poly, grow):
    cx = sum(p[0] for p in poly) / len(poly)
    cz = sum(p[1] for p in poly) / len(poly)
    big = [(cx + (x - cx) * (1 + grow) + math.copysign(grow, x - cx), cz + (z - cz) * (1 + grow) + math.copysign(grow, z - cz)) for x, z in poly]
    test = s3._in_poly(big)
    return lambda x, z: test(x, z)


def _runs(pts2, keep):
    runs, cur = [], []
    for p, k in zip(pts2, keep):
        if k:
            cur.append(p)
        else:
            if len(cur) >= 2:
                runs.append(cur)
            cur = []
    if len(cur) >= 2:
        runs.append(cur)
    if len(runs) >= 2 and keep[0] and keep[-1]:
        runs[0] = runs[-1][:-1] + runs[0]
        runs.pop()
    return [s3.simplify_line(r, 0.6) for r in runs]


def _curve_runs(points3d, normals3d, cam, extra=lambda p, n: True, occluders=()):
    pts2, keep = [], []
    for p, n in zip(points3d, normals3d):
        p2 = cam.project(p)
        ok = cam.facing_at(n, p) and extra(p, n) and not any(o(*p2) for o in occluders)
        pts2.append(p2)
        keep.append(ok)
    runs, cur = [], []
    for p, k in zip(pts2, keep):
        if k:
            cur.append(p)
        else:
            if len(cur) >= 2:
                runs.append(cur)
            cur = []
    if len(cur) >= 2:
        runs.append(cur)
    return [s3.simplify_line(r, 0.6) for r in runs]


def sphere_circle(center, radius, axis, cos_angle, n=160):
    """Points on a sphere where normal . axis = cos_angle (a circle), with their normals."""
    axis = norm(axis)
    u, v = _perp_basis(axis)
    s = math.sqrt(max(0.0, 1 - cos_angle * cos_angle))
    pts, nrm = [], []
    for i in range(n + 1):
        t = 2 * math.pi * i / n
        d = tuple(axis[k] * cos_angle + (u[k] * math.cos(t) + v[k] * math.sin(t)) * s for k in range(3))
        pts.append(tuple(center[k] + d[k] * radius for k in range(3)))
        nrm.append(d)
    return pts, nrm


def sphere_terminator(center, radius, light, cam, occluders=()):
    pts, nrm = sphere_circle(center, radius, light, 0.0)
    return _curve_runs(pts, nrm, cam, occluders=occluders)


def sphere_band(center, radius, axis, cos_angle, cam, keep=lambda p, n: True):
    pts, nrm = sphere_circle(center, radius, axis, cos_angle)
    return _curve_runs(pts, nrm, cam, extra=keep)


def cylinder_terminator(center, radius, height, light, cam, n=720):
    """Vertical terminator line(s) of an upright cylinder (radial normal perpendicular to light)."""
    lxz = norm((light[0], 0.0, light[2]))
    out = []
    for sign in (1, -1):
        d = (-lxz[2] * sign, 0.0, lxz[0] * sign)
        base = (center[0] + d[0] * radius, center[1] - height / 2, center[2] + d[2] * radius)
        top = (base[0], center[1] + height / 2, base[2])
        line = [tuple(base[i] + (top[i] - base[i]) * k / 20 for i in range(3)) for k in range(21)]
        out += _curve_runs(line, [d] * len(line), cam)
    return out


def cone_terminator(base_center, radius, height, light, cam, n=1440):
    """Terminator lines of an upright cone: side normal perpendicular to the light."""
    apex = (base_center[0], base_center[1] + height, base_center[2])
    out = []
    prev = None
    for i in range(n + 1):
        t = 2 * math.pi * i / n
        radial = (math.cos(t), 0.0, -math.sin(t))
        nrm = norm((radial[0] * height, radius, radial[2] * height))
        val = dot(nrm, light)
        if prev is not None and (val > 0) != (prev[1] > 0):
            base = (base_center[0] + radial[0] * radius, base_center[1], base_center[2] + radial[2] * radius)
            line = [tuple(base[k] + (apex[k] - base[k]) * j / 20 for k in range(3)) for j in range(21)]
            out += _curve_runs(line, [nrm] * len(line), cam)
        prev = (t, val)
    return out


def tube_terminator(rings, normals, light, cam):
    """Two terminator curves running along a swept tube (bean, worm)."""
    sides = ([], [])
    for pts, nrm in zip(rings, normals):
        found = []
        for i in range(len(pts) - 1):
            a, b = dot(nrm[i], light), dot(nrm[i + 1], light)
            if (a > 0) != (b > 0):
                t = a / (a - b)
                p = tuple(pts[i][k] + (pts[i + 1][k] - pts[i][k]) * t for k in range(3))
                n = norm(tuple(nrm[i][k] + (nrm[i + 1][k] - nrm[i][k]) * t for k in range(3)))
                found.append((p, n, a > 0))
        for p, n, going_dark in found[:2]:
            sides[0 if going_dark else 1].append((p, n))
    out = []
    for side in sides:
        if len(side) >= 2:
            out += _curve_runs([p for p, _ in side], [n for _, n in side], cam)
    return out


def shadow_faces(solid, light, cam):
    """Outlines of the faces that face the camera but turn away from the light (the shadow side)."""
    out = []
    for f in solid.faces:
        n = solid.normal(f)
        c = s3._face_centroid(solid, f)
        if cam.facing_at(n, c) and dot(n, light) < -1e-6:
            out.append([cam.project(solid.verts[i]) for i in f] + [cam.project(solid.verts[f[0]])])
    return out


def ground_ring(center_xz, radius, cam, blockers, n=120):
    """Visible part of a ground circle (contact-shadow edge) not hidden by the blockers."""
    pts = [(center_xz[0] + radius * math.cos(2 * math.pi * i / n), 0.0, center_xz[1] + radius * math.sin(2 * math.pi * i / n)) for i in range(n + 1)]
    outlines = [(o, s3._in_poly(s3.outline(o, cam))) for o in blockers]
    pts2, keep = [], []
    for p in pts:
        p2 = cam.project(p)
        hidden = any(inside(*p2) and cam.nearness(o.center()) > cam.nearness(p) for o, inside in outlines)
        pts2.append(p2)
        keep.append(not hidden)
    return _runs(pts2, keep)
