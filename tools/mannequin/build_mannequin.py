"""Builds Artium's 3D drawing mannequin mesh with Blender (bpy) and writes the skinned binary the app loads.

Run (Blender 4.x/5.x as a Python module, `pip install bpy`):
    python tools/mannequin/build_mannequin.py

Inputs:  tools/mannequin/rest_skeleton.json  rest-pose joint positions dumped from Mannequin3DEngine
Output:  feature/practice/src/main/resources/mannequin/body.bin

The body is modelled from metaballs placed on the skeleton (skull, jaw, ribcage, pecs, abdomen, pelvis,
glutes, deltoids, biceps, forearm mass, thigh/calf muscles, knee caps, heel and foot), converted to a mesh,
voxel-remeshed so the masses blend into one smooth surface, then decimated. Fingers are separate rigid
phalanx capsules, like a wooden drawing mannequin. Every vertex gets up to four bone weights computed from
its distance to the bone segments, so the app can bend the surface at the joints (linear blend skinning).
All geometry is authored here; no third-party model is used.
"""
from __future__ import annotations

import json
import math
import os
import struct

import bpy
import numpy as np
from mathutils import Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
REST = os.path.join(HERE, "rest_skeleton.json")
OUT = os.path.join(ROOT, "feature", "practice", "src", "main", "resources", "mannequin", "body.bin")

K = 1 / 0.575  # metaball radius -> isolated surface radius (threshold 0.6, stiffness 2), measured in Blender
FINGERS = ("thumb", "index", "middle", "ring", "pinky")

joints = json.load(open(REST))
P = {j["id"]: Vector(j["p"]) for j in joints}
RADIUS = {j["id"]: j["r"] for j in joints}

# --------------------------------------------------------------------------------------------- body
bpy.ops.wm.read_factory_settings(use_empty=True)
mb = bpy.data.metaballs.new("body")
mb.resolution = 0.006
mb.render_resolution = 0.006
mb.threshold = 0.6


def _rot_x_to(d: Vector):
    return Vector((1, 0, 0)).rotation_difference(d.normalized())


def ell(c, rx, ry, rz, stiff=2.0, rot=None):
    e = mb.elements.new(type="ELLIPSOID")
    e.co = c
    m = max(rx, ry, rz)
    e.radius = m * K
    e.size_x, e.size_y, e.size_z = rx / m, ry / m, rz / m
    e.stiffness = stiff
    if rot is not None:
        e.rotation = rot


def cap(a, b, r, stiff=2.0):
    a, b = Vector(a), Vector(b)
    e = mb.elements.new(type="CAPSULE")
    e.co = (a + b) / 2
    e.radius = r * K
    e.size_x = max(1e-4, (b - a).length / 2)
    e.rotation = _rot_x_to(b - a)
    e.stiffness = stiff


def ball(c, r, stiff=2.0):
    e = mb.elements.new(type="BALL")
    e.co = c
    e.radius = r * K
    e.stiffness = stiff


def V(x, y, z):
    return Vector((x, y, z))


head = P["head"]
# Head: cranium, face/jaw, chin and a small nose so the facing direction reads at a glance.
ell(head + V(0, 0.10, -0.01), 0.095, 0.105, 0.108)
ell(head + V(0, 0.045, 0.025), 0.075, 0.085, 0.085)
ell(head + V(0, -0.01, 0.055), 0.04, 0.035, 0.04, stiff=1.5)
ell(head + V(0, 0.055, 0.112), 0.014, 0.025, 0.018, stiff=1.2)
# Neck and trapezius
cap(P["chest"] + V(0, 0.17, -0.01), head + V(0, 0.02, 0.0), 0.047)
for sx in (-1, 1):
    ell(P["chest"] + V(sx * 0.085, 0.16, -0.03), 0.085, 0.035, 0.05, stiff=1.6)
# Ribcage, shoulder girdle, pecs, abdomen, waist, pelvis and glutes
ell(P["chest"] + V(0, 0.06, 0.0), 0.145, 0.165, 0.1)
ell(P["chest"] + V(0, 0.15, -0.01), 0.17, 0.055, 0.08, stiff=1.6)
for sx in (-1, 1):
    ell(P["chest"] + V(sx * 0.07, 0.09, 0.065), 0.07, 0.05, 0.03, stiff=1.5)
ell(P["spine"] + V(0, 0.12, 0.012), 0.115, 0.13, 0.085)
ell(P["spine"] + V(0, 0.0, 0.0), 0.12, 0.1, 0.085, stiff=1.8)
ell(P["spine"] + V(0, -0.08, 0.005), 0.135, 0.08, 0.09, stiff=1.6)
ell(P["pelvis"] + V(0, 0.08, 0.0), 0.15, 0.1, 0.095)
for sx in (-1, 1):
    ell(P["pelvis"] + V(sx * 0.07, -0.03, -0.055), 0.08, 0.085, 0.065, stiff=1.6)

for s, sx in (("L", -1), ("R", 1)):
    sh, el, wr = P[f"shoulder_{s}"], P[f"elbow_{s}"], P[f"wrist_{s}"]
    # Arm: deltoid cap, upper arm, biceps/triceps mass, forearm with the muscle bulk near the elbow, wrist, palm
    ell(sh + V(sx * 0.005, -0.02, 0.0), 0.058, 0.07, 0.062)
    cap(sh, el, 0.046)
    ell(sh.lerp(el, 0.5) + V(0, 0, 0.01), 0.04, 0.085, 0.045, stiff=1.6)
    ball(el, 0.037)
    ell(el.lerp(wr, 0.28), 0.044, 0.08, 0.04, stiff=1.6)
    cap(el, wr, 0.033)
    ell(wr + V(0, -0.035, 0.003), 0.044, 0.042, 0.017)
    ell(P[f"thumb_1_{s}"] + V(sx * 0.008, 0.015, 0.006), 0.017, 0.028, 0.016, stiff=1.5)

    hp, kn, an, ft = P[f"hip_{s}"], P[f"knee_{s}"], P[f"ankle_{s}"], P[f"foot_{s}"]
    # Leg: thigh with quadriceps and inner-thigh mass, knee cap, calf, shin, ankle, heel and foot
    cap(hp, kn, 0.072)
    ell(hp.lerp(kn, 0.38) + V(sx * 0.005, 0, 0.012), 0.085, 0.17, 0.085, stiff=1.6)
    ell(hp.lerp(kn, 0.3) + V(-sx * 0.03, 0, 0), 0.05, 0.12, 0.06, stiff=1.4)
    ball(kn + V(0, 0, 0.015), 0.05)
    ell(kn.lerp(an, 0.28) + V(0, 0, -0.025), 0.054, 0.11, 0.055, stiff=1.6)
    cap(kn, an, 0.041)
    ball(an, 0.033)
    ell(an + V(0, -0.03, -0.012), 0.034, 0.03, 0.04)
    ell(an.lerp(ft, 0.6) + V(0, 0.005, 0.0), 0.042, 0.028, 0.095, stiff=1.8)
    ell(ft + V(0, -0.002, 0.03), 0.04, 0.02, 0.04, stiff=1.5)

ob = bpy.data.objects.new("body", mb)
bpy.context.scene.collection.objects.link(ob)
deps = bpy.context.evaluated_depsgraph_get()
raw = ob.evaluated_get(deps).to_mesh()
body = bpy.data.meshes.new("body_mesh")
body.from_pydata([v.co.copy() for v in raw.vertices], [], [tuple(p.vertices) for p in raw.polygons])
mo = bpy.data.objects.new("body_mesh", body)
bpy.context.scene.collection.objects.link(mo)
bpy.context.view_layer.objects.active = mo
mo.select_set(True)
rm = mo.modifiers.new("remesh", "REMESH")
rm.mode = "VOXEL"
rm.voxel_size = 0.009
sm = mo.modifiers.new("smooth", "CORRECTIVE_SMOOTH")
sm.iterations = 6
sm.smooth_type = "SIMPLE"
sm.use_only_smooth = True
dc = mo.modifiers.new("decimate", "DECIMATE")
dc.ratio = 1.0
deps = bpy.context.evaluated_depsgraph_get()
tris_before = sum(len(p.vertices) - 2 for p in mo.evaluated_get(deps).data.polygons)
dc.ratio = min(1.0, 11000 / max(1, tris_before))
for m in list(mo.modifiers):
    bpy.ops.object.modifier_apply(modifier=m.name)
bpy.ops.object.mode_set(mode="EDIT")
bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.mesh.quads_convert_to_tris()
bpy.ops.object.mode_set(mode="OBJECT")
for p in mo.data.polygons:
    p.use_smooth = True
mesh = mo.data
body_pos = np.array([v.co[:] for v in mesh.vertices], dtype=np.float32)
body_nrm = np.array([v.normal[:] for v in mesh.vertices], dtype=np.float32)
body_tri = np.array([p.vertices[:] for p in mesh.polygons], dtype=np.int64)

# --------------------------------------------------------------------------------------------- bones
# Each bone is driven by the rotation of the joint at its root (FK: a joint turns the segment below it).
segments: list[tuple[str, Vector, Vector]] = [
    ("pelvis", P["pelvis"], P["spine"]),
    ("pelvis", P["pelvis"], P["hip_L"]),
    ("pelvis", P["pelvis"], P["hip_R"]),
    ("spine", P["spine"], P["chest"]),
    ("chest", P["chest"], P["neck"]),
    ("chest", P["chest"], P["clavicle_L"]),
    ("chest", P["chest"], P["clavicle_R"]),
    ("neck", P["neck"], P["head"]),
    ("head", P["head"], P["head"] + V(0, 0.2, 0.03)),
]
for s in ("L", "R"):
    segments += [
        (f"clavicle_{s}", P[f"clavicle_{s}"], P[f"shoulder_{s}"]),
        (f"shoulder_{s}", P[f"shoulder_{s}"], P[f"elbow_{s}"]),
        (f"elbow_{s}", P[f"elbow_{s}"], P[f"wrist_{s}"]),
        (f"wrist_{s}", P[f"wrist_{s}"], P[f"middle_1_{s}"]),
        (f"hip_{s}", P[f"hip_{s}"], P[f"knee_{s}"]),
        (f"knee_{s}", P[f"knee_{s}"], P[f"ankle_{s}"]),
        (f"ankle_{s}", P[f"ankle_{s}"], P[f"foot_{s}"]),
        (f"foot_{s}", P[f"foot_{s}"], P[f"foot_{s}"] + V(0, 0, 0.06)),
    ]
bone_names = sorted({j["id"] for j in joints})
bone_index = {n: i for i, n in enumerate(bone_names)}


def seg_dist(pts, a, b):
    a, b = np.array(a[:]), np.array(b[:])
    ab = b - a
    t = np.clip(((pts - a) @ ab) / max(1e-9, ab @ ab), 0, 1)
    return np.linalg.norm(pts - (a + t[:, None] * ab), axis=1)


D = np.stack([seg_dist(body_pos, a, b) for _, a, b in segments], axis=1)
# Remove cross-talk between limbs: a vertex never takes weight from the opposite side's limb chain.
side = np.sign(body_pos[:, 0])
for k, (name, _, _) in enumerate(segments):
    if name.endswith("_L") or name.endswith("_R"):
        own = -1 if name.endswith("_L") else 1
        far = (side == -own) & (np.abs(body_pos[:, 0]) > 0.02)
        D[far, k] = np.inf
# Arms hang beside the torso: vertices in the arm column (outside the ribcage, below the deltoid, above
# the thigh) belong only to the arm chain, and torso/leg vertices never follow the arm.
ax, ay = np.abs(body_pos[:, 0]), body_pos[:, 1]
arm_column = (ax >= 0.188) & (ay > 0.03) & (ay < 0.5)
arm_ok = arm_column | ((ay >= 0.5) & (ax > 0.14))
for k, (name, _, _) in enumerate(segments):
    if name.startswith(("shoulder", "elbow", "wrist")):
        D[~arm_ok, k] = np.inf
    else:
        D[arm_column, k] = np.inf
SIGMA = 0.028
dmin = D.min(axis=1, keepdims=True)
Wseg = np.exp(-((D - dmin) / SIGMA) ** 2)
Wseg[Wseg < 0.04] = 0
Wb = np.zeros((len(body_pos), len(bone_names)), dtype=np.float64)
for k, (name, _, _) in enumerate(segments):
    Wb[:, bone_index[name]] += Wseg[:, k]

PART_OF = {}
for n in bone_names:
    if n in ("head", "neck"):
        PART_OF[n] = 1
    elif n in ("pelvis", "spine", "chest") or n.startswith("clavicle"):
        PART_OF[n] = 2
    elif n.startswith(("shoulder", "elbow")):
        PART_OF[n] = 3
    elif n.startswith(("hip", "knee", "ankle", "foot")):
        PART_OF[n] = 4
    else:
        PART_OF[n] = 5

# --------------------------------------------------------------------------------------------- fingers
f_pos, f_nrm, f_tri, f_bone = [], [], [], []


def capsule_mesh(a: Vector, ra: float, b: Vector, rb: float, bone: str, seg=10, cap_steps=3):
    d = (b - a).normalized()
    helper = Vector((0, 1, 0)) if abs(d.y) < 0.9 else Vector((1, 0, 0))
    u = d.cross(helper).normalized()
    v = d.cross(u).normalized()
    rings = []
    for center, r, rng in ((a, ra, [-1 + k / cap_steps for k in range(cap_steps + 1)]), (b, rb, [k / cap_steps for k in range(cap_steps + 1)])):
        for ax in rng:
            rf = math.sqrt(max(0.0, 1 - ax * ax))
            ring = []
            for i in range(seg):
                t = 2 * math.pi * i / seg
                radial = u * math.cos(t) + v * math.sin(t)
                ring.append((center + radial * (r * rf) + d * (r * ax), (radial * rf + d * ax).normalized()))
            rings.append(ring)
    base = len(f_pos)
    for ring in rings:
        for p, n in ring:
            f_pos.append(p[:])
            f_nrm.append(n[:])
            f_bone.append(bone)
    for k in range(len(rings) - 1):
        for i in range(seg):
            j = (i + 1) % seg
            p0, p1 = base + k * seg, base + (k + 1) * seg
            f_tri.append((p0 + i, p1 + i, p1 + j))
            f_tri.append((p0 + i, p1 + j, p0 + j))


for s in ("L", "R"):
    for f in FINGERS:
        ids = [f"{f}_1_{s}", f"{f}_2_{s}", f"{f}_3_{s}"]
        tip = P[ids[2]] + (P[ids[2]] - P[ids[1]]).normalized() * 0.02
        ends = [P[ids[1]], P[ids[2]], tip]
        for k, jid in enumerate(ids):
            r = RADIUS[jid] * (1.25 if f == "thumb" else 1.0)
            capsule_mesh(P[jid], r, ends[k], r * 0.92, jid)

# --------------------------------------------------------------------------------------------- export
n_body = len(body_pos)
all_pos = np.concatenate([body_pos, np.array(f_pos, dtype=np.float32)])
all_nrm = np.concatenate([body_nrm, np.array(f_nrm, dtype=np.float32)])
all_tri = np.concatenate([body_tri, np.array(f_tri, dtype=np.int64) + n_body])
assert len(all_pos) < 65536, len(all_pos)

idx = np.zeros((len(all_pos), 4), dtype=np.uint8)
wts = np.zeros((len(all_pos), 4), dtype=np.uint8)
part = np.zeros(len(all_pos), dtype=np.uint8)
for i in range(n_body):
    order = np.argsort(-Wb[i])[:4]
    w = Wb[i, order]
    w = w / w.sum()
    q = np.round(w * 255).astype(int)
    q[0] += 255 - q.sum()
    idx[i] = order
    wts[i] = np.clip(q, 0, 255)
    part[i] = PART_OF[bone_names[order[0]]]
for i, b in enumerate(f_bone):
    idx[n_body + i] = (bone_index[b], 0, 0, 0)
    wts[n_body + i] = (255, 0, 0, 0)
    part[n_body + i] = 5

os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, "wb") as fh:
    fh.write(b"ARTM")
    fh.write(struct.pack("<HH", 1, len(bone_names)))
    for n in bone_names:
        enc = n.encode()
        fh.write(struct.pack("<B", len(enc)) + enc)
        fh.write(struct.pack("<3f", *P[n][:]))
    fh.write(struct.pack("<I", len(all_pos)))
    for i in range(len(all_pos)):
        fh.write(struct.pack("<3f3fB4B4B", *all_pos[i], *all_nrm[i], part[i], *idx[i], *wts[i]))
    fh.write(struct.pack("<I", len(all_tri)))
    fh.write(all_tri.astype("<u2").tobytes())

print(f"body vertices {n_body}, total vertices {len(all_pos)}, triangles {len(all_tri)} -> {OUT} ({os.path.getsize(OUT)} bytes)")
