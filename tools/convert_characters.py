#!/usr/bin/env python3
"""Convert Kenney Animated Characters (Protagonists, CC0) GLBs into REDGOV
skinned-character assets: app/src/main/assets/characters/<body>.b64
(zlib + base64 text, same shipping style as the .rgm.b64 models).

Bodies: character-{small,medium,large,feminine}.glb. Each output file is
self-contained: one body + all 5 skin color sets + all 10 animation clips
(clips are duplicated per body on purpose: ~50 KB, keeps the runtime API to
a single load call).

Source facts this converter relies on (verified by inspection, asserted):
  * 45 skin joints, but only joints 0..32 deform vertices. 33..44 are IK
    control joints (FootCtrl/KneeCtrl/...), separate branches under Root,
    not ancestors of any deform joint -> dropped. HipsCtrl (0) is kept:
    it is the animated root and parent of Hips.
  * No embedded texture; COLOR_0/COLOR_1 are all white. Color comes from
    the Skins/*.png atlas via TEXCOORD_0.
  * Animation files embed the medium mesh and a slightly different rest
    pose. Clips are therefore stored as DELTAS from the animation file's
    rest pose (rotation: q_rest^-1 * q(t); HipsCtrl translation:
    T(t) - T_rest), and the runtime composes them onto each body's own
    rest pose: q = q_body_rest * q_delta, T = T_body_rest + delta.
    That retargets one clip set onto all 4 bodies (rest rotations differ
    by up to ~16 degrees between bodies, proportions differ a lot).
  * Only HipsCtrl translation varies; every other joint translation is a
    constant bone offset and scale never varies -> not stored.
  * Character faces +Z (toes point +Z, left hand at +X), feet at y~=0.
    No yaw correction needed for Mat4.trs yaw (yaw 0 faces +Z).

Normalization: each body scaled so bind-pose height is exactly 1.75 m,
feet shifted to y=0. HipsCtrl translation deltas are stored in
medium-normalized meters; each body carries hipsDeltaScale (its normalized
HipsCtrl rest height / medium's) so crouch/death root motion scales with
leg length on the other bodies.

Mesh is de-indexed (vertexCount == indexCount, sequential indices) with a
flat per-triangle color: the dominant atlas color over the triangle's UV
footprint. Per-vertex sampling smears ~25% of triangles badly (face/clothes
detail in the atlas); flat color matches the Kenney look. Smooth source
normals are kept.

RGC1 binary format (little-endian, sections in order, no padding):
  header:  'RGC1' | u16 version=1 | u16 jointCount | u32 vertexCount
           u32 indexCount | u8 skinCount | u8 clipCount | u16 reserved=0
           f32 height | f32 hipsDeltaScale | 6 x f32 bounds (min,max)
  joint names:  jointCount * (u8 len + utf8)
  parents:      i8[jointCount]            (-1 = root; parent index < child)
  rest TRS:     f32[jointCount*10]        (t3, quat xyzw, s3)
  inverseBind:  f32[jointCount*16]        (column-major)
  positions:    i16[vertexCount*3]        (quantized onto bounds:
                    min + (q+32768)/65535 * (max-min) per axis)
  normals:      i8[vertexCount*3]         (value/127)
  joints:       u8[vertexCount*4]
  weights:      u8[vertexCount*4]         (sums to 255; runtime renormalizes)
  skin names:   skinCount * (u8 len + utf8)
  skin colors:  u8[skinCount*vertexCount*3]
  indices:      u16[indexCount]
  clips:        clipCount * (
                  u8 nameLen + name | f32 durationSec | u16 trackCount
                  trackCount * (
                    u8 joint | u8 kind (0=rotation delta, 1=translation delta)
                    u16 keyCount
                    keyCount * (u16 timeMs + 4 x i16 quat*32767
                                             | 3 x i16 millimeters) ) )

Usage: python3 tools/convert_characters.py [--src DIR] [--out DIR]
Defaults resolve relative to this repo / the known asset pack location.
Validation (decode + CPU skinning sanity) runs after writing; a failure
exits non-zero.
"""

import argparse
import base64
import json
import os
import struct
import sys
import zlib
from collections import Counter

import numpy as np
from PIL import Image

TARGET_HEIGHT = 1.75
BODIES = ["small", "medium", "large", "feminine"]
SKINS = ["adventurer", "criminal-masculine", "cyborg-feminine",
         "skater-feminine", "skater-masculine"]
CLIPS = ["idle", "walk", "run", "jump", "crouch",
         "shoot", "death", "punch", "kick", "attack"]
KEPT_JOINTS = 33          # skin joints 0..32 deform; 33..44 are IK controls
ROT_DECIMATE_DEG = 0.4    # max slerp error allowed when dropping a key
TRANS_DECIMATE_MM = 1.5
ROT_TRACK_MIN_DEG = 0.05  # drop tracks that never leave identity by more
TRANS_TRACK_MIN_MM = 0.5

# ---------------------------------------------------------------- GLB input

def load_glb(path):
    data = open(path, "rb").read()
    assert data[:4] == b"glTF", path
    jlen = struct.unpack("<I", data[12:16])[0]
    gltf = json.loads(data[20:20 + jlen])
    off = 20 + jlen
    blen = struct.unpack("<I", data[off:off + 4])[0]
    return gltf, data[off + 8:off + 8 + blen]


def accessor(gltf, bin_, idx):
    a = gltf["accessors"][idx]
    bv = gltf["bufferViews"][a["bufferView"]]
    ct = {5120: "b", 5121: "B", 5122: "h", 5123: "H", 5125: "I", 5126: "f"}[a["componentType"]]
    n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}[a["type"]]
    off = bv.get("byteOffset", 0) + a.get("byteOffset", 0)
    stride = bv.get("byteStride")
    if stride and stride != np.dtype(ct).itemsize * n:
        arr = np.lib.stride_tricks.as_strided(
            np.frombuffer(bin_, dtype=np.uint8, offset=off),
            shape=(a["count"], n),
            strides=(stride, np.dtype(ct).itemsize)).view(ct).reshape(a["count"], n).copy()
    else:
        arr = np.frombuffer(bin_, dtype=ct, count=a["count"] * n,
                            offset=off).reshape(a["count"], n).copy()
    if a.get("normalized"):
        mx = {"B": 255, "H": 65535, "b": 127, "h": 32767}[ct]
        arr = np.maximum(arr.astype(np.float64) / mx, -1.0)
    return arr


def node_trs(node):
    return (np.array(node.get("translation", [0, 0, 0]), float),
            np.array(node.get("rotation", [0, 0, 0, 1]), float),
            np.array(node.get("scale", [1, 1, 1]), float))

# ---------------------------------------------------------------- math

def q_norm(q):
    return q / np.linalg.norm(q)


def q_mul(a, b):
    """Hamilton product; R(a*b) = R(a) @ R(b)."""
    x1, y1, z1, w1 = a
    x2, y2, z2, w2 = b
    return np.array([
        w1 * x2 + x1 * w2 + y1 * z2 - z1 * y2,
        w1 * y2 - x1 * z2 + y1 * w2 + z1 * x2,
        w1 * z2 + x1 * y2 - y1 * x2 + z1 * w2,
        w1 * w2 - x1 * x2 - y1 * y2 - z1 * z2])


def q_inv(q):
    return np.array([-q[0], -q[1], -q[2], q[3]]) / np.dot(q, q)


def q_angle_deg(a, b):
    d = abs(np.dot(q_norm(a), q_norm(b)))
    return float(np.degrees(2 * np.arccos(min(1.0, d))))


def q_slerp(a, b, t):
    a, b = q_norm(a), q_norm(b)
    d = np.dot(a, b)
    if d < 0:
        b, d = -b, -d
    if d > 0.9995:
        return q_norm(a + t * (b - a))
    th = np.arccos(min(1.0, d))
    s = np.sin(th)
    return (np.sin((1 - t) * th) * a + np.sin(t * th) * b) / s


def quat_mat3(q):
    x, y, z, w = q_norm(q)
    return np.array([
        [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
        [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
        [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def trs_mat(t, r, s):
    m = np.eye(4)
    m[:3, :3] = quat_mat3(r) * np.asarray(s, float)
    m[:3, 3] = t
    return m

# ---------------------------------------------------------------- bodies

def load_body(src, name, skin_images):
    gltf, bin_ = load_glb(os.path.join(src, "Models", "GLB format",
                                       f"character-{name}.glb"))
    prim = gltf["meshes"][0]["primitives"][0]
    at = prim["attributes"]
    pos = accessor(gltf, bin_, at["POSITION"]).astype(np.float64)
    nrm = accessor(gltf, bin_, at["NORMAL"]).astype(np.float64)
    uv = accessor(gltf, bin_, at["TEXCOORD_0"]).astype(np.float64)
    joints = accessor(gltf, bin_, at["JOINTS_0"]).astype(np.int64)
    weights = accessor(gltf, bin_, at["WEIGHTS_0"]).astype(np.float64)
    idx = accessor(gltf, bin_, prim["indices"]).ravel().astype(np.int64)

    skin = gltf["skins"][0]
    joint_nodes = skin["joints"]
    assert len(joint_nodes) == 45, (name, len(joint_nodes))
    used = np.unique(joints[weights > 1e-4])
    assert used.max() < KEPT_JOINTS, (name, "deforming joint beyond kept set", used)
    joint_nodes = joint_nodes[:KEPT_JOINTS]
    names = [gltf["nodes"][n]["name"] for n in joint_nodes]

    parent_node = {}
    for i, node in enumerate(gltf["nodes"]):
        for ch in node.get("children", []):
            parent_node[ch] = i
    node_to_joint = {n: i for i, n in enumerate(joint_nodes)}
    parents = []
    for i, n in enumerate(joint_nodes):
        p = parent_node.get(n)
        pj = node_to_joint.get(p, -1)
        assert pj < i, (name, names[i], "parent not before child")
        parents.append(pj)

    # Normalize: height 1.75, feet y=0.
    min_y, max_y = pos[:, 1].min(), pos[:, 1].max()
    scale = TARGET_HEIGHT / (max_y - min_y)
    pos = pos * scale
    pos[:, 1] -= min_y * scale
    bounds = np.concatenate([pos.min(0), pos.max(0)])

    rest = []
    for i, n in enumerate(joint_nodes):
        t, r, s = node_trs(gltf["nodes"][n])
        t = t * scale
        if parents[i] == -1:
            t = t.copy()
            t[1] -= min_y * scale
        rest.append((t, q_norm(r), s))

    globals_ = []
    for i, (t, r, s) in enumerate(rest):
        m = trs_mat(t, r, s)
        if parents[i] >= 0:
            m = globals_[parents[i]] @ m
        globals_.append(m)
    ibm = [np.linalg.inv(g) for g in globals_]

    # Sanity vs source IBM: rotation part must match (scale/offset only
    # change translation), and bind skinning must be identity.
    src_ibm = accessor(gltf, bin_, skin["inverseBindMatrices"])[:KEPT_JOINTS]
    src_ibm = src_ibm.reshape(-1, 4, 4).transpose(0, 2, 1)  # column-major
    for i in range(KEPT_JOINTS):
        assert np.abs(ibm[i][:3, :3] - src_ibm[i][:3, :3]).max() < 1e-4, (name, names[i])

    # De-index; flat dominant atlas color per triangle per skin.
    tris = idx.reshape(-1, 3)
    d_pos = pos[idx]
    d_nrm = nrm[idx]
    d_joints = joints[idx]
    d_weights = weights[idx]
    tri_uv = uv[tris]                                    # T,3,2
    # Barycentric sample grid (subdiv 4 -> 15 points) over each UV triangle.
    bary = []
    for a in range(5):
        for b in range(5 - a):
            bary.append((a / 4, b / 4, 1 - a / 4 - b / 4))
    bary = np.array(bary)                                # S,3
    sample_uv = np.einsum("sk,tkc->tsc", bary, tri_uv)   # T,S,2
    colors = []
    for img in skin_images:
        h, w = img.shape[:2]
        px = np.clip((sample_uv[..., 0] * (w - 1)).astype(int), 0, w - 1)
        py = np.clip((sample_uv[..., 1] * (h - 1)).astype(int), 0, h - 1)
        sampled = img[py, px]                            # T,S,3
        flat = np.empty((len(tris), 3), np.uint8)
        for ti in range(len(tris)):
            counts = Counter(map(tuple, sampled[ti].tolist()))
            flat[ti] = counts.most_common(1)[0][0]
        colors.append(np.repeat(flat, 3, axis=0))        # per de-indexed vert

    return {
        "name": name, "scale": scale, "names": names, "parents": parents,
        "rest": rest, "ibm": ibm, "bounds": bounds,
        "pos": d_pos, "nrm": d_nrm, "joints": d_joints, "weights": d_weights,
        "colors": colors, "src_verts": len(pos), "tris": len(tris),
        "hips_ctrl_rest_y": float(rest[0][0][1]),
    }

# ---------------------------------------------------------------- clips

def decimate(times, values, error_fn, threshold):
    """Greedily drop interior keys whose interpolation error is smallest,
    while that error stays under threshold. First/last always kept."""
    keep = list(range(len(times)))
    while len(keep) > 2:
        best_i, best_err = None, None
        for k in range(1, len(keep) - 1):
            i0, i1, i2 = keep[k - 1], keep[k], keep[k + 1]
            t = (times[i1] - times[i0]) / max(1e-9, times[i2] - times[i0])
            err = error_fn(values[i0], values[i2], t, values[i1])
            if best_err is None or err < best_err:
                best_i, best_err = k, err
        if best_err is None or best_err >= threshold:
            break
        del keep[best_i]
    return [times[i] for i in keep], [values[i] for i in keep]


def load_clip(src, clip, joint_names, medium_scale):
    gltf, bin_ = load_glb(os.path.join(src, "Animations", "GLB format",
                                       f"{clip}.glb"))
    anim = [a for a in gltf["animations"] if "Targeting" not in a["name"]]
    assert len(anim) == 1, clip
    anim = anim[0]
    joint_nodes = gltf["skins"][0]["joints"][:KEPT_JOINTS]
    node_to_joint = {n: i for i, n in enumerate(joint_nodes)}
    assert [gltf["nodes"][n]["name"] for n in joint_nodes] == joint_names, clip

    duration = 0.0
    tracks = []  # (joint, kind, times, values)
    for ch in anim["channels"]:
        node = ch["target"]["node"]
        if node not in node_to_joint:
            continue  # IK control joint, dropped with the joint
        joint = node_to_joint[node]
        path = ch["target"]["path"]
        sampler = anim["samplers"][ch["sampler"]]
        times = accessor(gltf, bin_, sampler["input"]).ravel().astype(np.float64)
        values = accessor(gltf, bin_, sampler["output"]).astype(np.float64)
        duration = max(duration, float(times.max()))
        rest_t, rest_r, _ = node_trs(gltf["nodes"][node])

        if path == "rotation":
            deltas = [q_norm(q_mul(q_inv(rest_r), q_norm(v))) for v in values]
            for i in range(1, len(deltas)):  # hemisphere continuity
                if np.dot(deltas[i], deltas[i - 1]) < 0:
                    deltas[i] = -deltas[i]
            if max(q_angle_deg(d, [0, 0, 0, 1]) for d in deltas) < ROT_TRACK_MIN_DEG:
                continue
            t2, v2 = decimate(
                list(times), deltas,
                lambda a, b, t, mid: q_angle_deg(q_slerp(a, b, t), mid),
                ROT_DECIMATE_DEG)
            tracks.append((joint, 0, t2, v2))
        elif path == "translation":
            delta = (values - rest_t) * medium_scale  # normalized meters
            spread = np.abs(delta - delta[0]).max()
            if joint != 0:
                assert spread < 1e-4, (clip, joint_names[joint],
                                       "non-root translation varies", spread)
                continue
            if np.abs(delta).max() * 1000 < TRANS_TRACK_MIN_MM:
                continue
            t2, v2 = decimate(
                list(times), [d for d in delta],
                lambda a, b, t, mid: float(np.linalg.norm(a + t * (b - a) - mid)) * 1000,
                TRANS_DECIMATE_MM)
            tracks.append((joint, 1, t2, v2))
        elif path == "scale":
            assert np.abs(values - values[0]).max() < 1e-4, (clip, "scale varies")
    tracks.sort(key=lambda tr: (tr[0], tr[1]))
    return {"name": clip, "duration": duration, "tracks": tracks}

# ---------------------------------------------------------------- writing

def quantize_weights(w):
    w = np.clip(w, 0, None)
    w = w / np.maximum(w.sum(1, keepdims=True), 1e-9)
    q = np.floor(w * 255).astype(np.int64)
    remainder = 255 - q.sum(1)
    order = np.argsort(-(w * 255 - q), axis=1)
    for i in range(len(w)):
        for k in range(int(remainder[i])):
            q[i, order[i, k % 4]] += 1
    return q.astype(np.uint8)


def pack_body(body, clips, hips_delta_scale):
    out = bytearray()
    vc = len(body["pos"])
    bounds = body["bounds"]
    out += b"RGC1"
    out += struct.pack("<HHIIBBH", 1, KEPT_JOINTS, vc, vc,
                       len(SKINS), len(clips), 0)
    out += struct.pack("<ff", TARGET_HEIGHT, hips_delta_scale)
    out += struct.pack("<6f", *bounds)
    for n in body["names"]:
        b = n.encode()
        out += struct.pack("<B", len(b)) + b
    out += struct.pack(f"<{KEPT_JOINTS}b", *body["parents"])
    for t, r, s in body["rest"]:
        out += struct.pack("<10f", *t, *r, *s)
    for m in body["ibm"]:
        out += struct.pack("<16f", *m.T.ravel())  # column-major
    span = np.maximum(bounds[3:] - bounds[:3], 1e-9)
    qpos = np.round((body["pos"] - bounds[:3]) / span * 65535 - 32768)
    out += np.clip(qpos, -32768, 32767).astype("<i2").tobytes()
    nrm = body["nrm"] / np.maximum(np.linalg.norm(body["nrm"], axis=1, keepdims=True), 1e-9)
    out += np.round(np.clip(nrm, -1, 1) * 127).astype(np.int8).tobytes()
    out += body["joints"].astype(np.uint8).tobytes()
    out += quantize_weights(body["weights"]).tobytes()
    for s in SKINS:
        b = s.encode()
        out += struct.pack("<B", len(b)) + b
    for c in body["colors"]:
        out += c.astype(np.uint8).tobytes()
    out += np.arange(vc, dtype="<u2").tobytes()  # sequential indices
    for clip in clips:
        b = clip["name"].encode()
        out += struct.pack("<B", len(b)) + b
        out += struct.pack("<fH", clip["duration"], len(clip["tracks"]))
        for joint, kind, times, values in clip["tracks"]:
            out += struct.pack("<BBH", joint, kind, len(times))
            for t, v in zip(times, values):
                out += struct.pack("<H", int(round(t * 1000)))
                if kind == 0:
                    out += struct.pack("<4h", *np.round(
                        np.clip(v, -1, 1) * 32767).astype(int))
                else:
                    out += struct.pack("<3h", *np.round(v * 1000).astype(int))
    return bytes(out)

# ---------------------------------------------------------------- validation
# Independent reader + CPU skinning, mirroring the Kotlin runtime math.

class Reader:
    def __init__(self, data):
        self.d, self.o = data, 0

    def take(self, fmt):
        size = struct.calcsize(fmt)
        vals = struct.unpack_from(fmt, self.d, self.o)
        self.o += size
        return vals

    def bytes(self, n):
        b = self.d[self.o:self.o + n]
        self.o += n
        return b

    def name(self):
        return self.bytes(self.take("<B")[0]).decode()


def parse_asset(data):
    r = Reader(data)
    assert r.bytes(4) == b"RGC1"
    version, jc, vc, ic, skin_count, clip_count, _ = r.take("<HHIIBBH")
    assert version == 1
    height, hips_scale = r.take("<ff")
    bounds = np.array(r.take("<6f"))
    names = [r.name() for _ in range(jc)]
    parents = list(r.take(f"<{jc}b"))
    rest = []
    for _ in range(jc):
        v = r.take("<10f")
        rest.append((np.array(v[:3]), np.array(v[3:7]), np.array(v[7:10])))
    ibm = [np.array(r.take("<16f")).reshape(4, 4).T for _ in range(jc)]
    qpos = np.frombuffer(r.bytes(vc * 3 * 2), dtype="<i2").reshape(vc, 3)
    pos = bounds[:3] + (qpos.astype(float) + 32768) / 65535 * (bounds[3:] - bounds[:3])
    r.bytes(vc * 3)  # normals
    joints = np.frombuffer(r.bytes(vc * 4), dtype=np.uint8).reshape(vc, 4)
    weights = np.frombuffer(r.bytes(vc * 4), dtype=np.uint8).reshape(vc, 4)
    skin_names = [r.name() for _ in range(skin_count)]
    r.bytes(skin_count * vc * 3)
    indices = np.frombuffer(r.bytes(ic * 2), dtype="<u2")
    clips = {}
    for _ in range(clip_count):
        cname = r.name()
        duration, track_count = r.take("<fH")
        tracks = []
        for _ in range(track_count):
            joint, kind, key_count = r.take("<BBH")
            times, values = [], []
            for _ in range(key_count):
                times.append(r.take("<H")[0] / 1000)
                if kind == 0:
                    values.append(np.array(r.take("<4h"), float) / 32767)
                else:
                    values.append(np.array(r.take("<3h"), float) / 1000)
            tracks.append((joint, kind, times, values))
        clips[cname] = (duration, tracks)
    assert r.o == len(data), (r.o, len(data))
    return dict(jc=jc, vc=vc, ic=ic, height=height, hips_scale=hips_scale,
                bounds=bounds, names=names, parents=parents, rest=rest,
                ibm=ibm, pos=pos, joints=joints, weights=weights,
                skin_names=skin_names, indices=indices, clips=clips)


def sample_track(times, values, t, kind):
    if t <= times[0] or len(times) == 1:
        return values[0]
    if t >= times[-1]:
        return values[-1]
    i = int(np.searchsorted(times, t)) - 1
    f = (t - times[i]) / (times[i + 1] - times[i])
    if kind == 0:
        return q_slerp(values[i], values[i + 1], f)
    return values[i] + f * (values[i + 1] - values[i])


def skin_pose(asset, clip_name, t):
    """Returns skinned positions (vc,3) and joint global matrices."""
    local_t = [r[0].copy() for r in asset["rest"]]
    local_r = [r[1].copy() for r in asset["rest"]]
    if clip_name is not None:
        duration, tracks = asset["clips"][clip_name]
        for joint, kind, times, values in tracks:
            v = sample_track(times, values, t, kind)
            if kind == 0:
                local_r[joint] = q_norm(q_mul(asset["rest"][joint][1], v))
            else:
                local_t[joint] = asset["rest"][joint][0] + v * asset["hips_scale"]
    globals_ = []
    for i in range(asset["jc"]):
        m = trs_mat(local_t[i], local_r[i], asset["rest"][i][2])
        if asset["parents"][i] >= 0:
            m = globals_[asset["parents"][i]] @ m
        globals_.append(m)
    skin_mats = np.array([globals_[i] @ asset["ibm"][i]
                          for i in range(asset["jc"])])
    w = asset["weights"].astype(float)
    w /= np.maximum(w.sum(1, keepdims=True), 1e-9)
    pos_h = np.concatenate([asset["pos"], np.ones((asset["vc"], 1))], axis=1)
    out = np.zeros((asset["vc"], 3))
    for k in range(4):
        m = skin_mats[asset["joints"][:, k]]            # vc,4,4
        out += w[:, k:k + 1] * np.einsum("vij,vj->vi", m, pos_h)[:, :3]
    return out, globals_


def validate(body_name, data):
    a = parse_asset(data)
    checks = []
    bind, _ = skin_pose(a, None, 0)
    bind_err = np.abs(bind - a["pos"]).max()
    checks.append(("bind pose == stored verts", bind_err < 0.002, f"{bind_err*1000:.2f}mm"))
    height = a["bounds"][4] - a["bounds"][1]
    checks.append(("height 1.75", abs(height - TARGET_HEIGHT) < 0.01, f"{height:.3f}m"))
    checks.append(("feet at y=0", abs(a["bounds"][1]) < 0.002, f"minY={a['bounds'][1]:.4f}"))

    idle, _ = skin_pose(a, "idle", 0.5)
    checks.append(("idle grounded", -0.06 < idle[:, 1].min() < 0.09,
                   f"minY={idle[:, 1].min():.3f} maxY={idle[:, 1].max():.3f}"))
    walk_min_y, foot_z = [], []
    lf = a["names"].index("LeftFoot")
    dur = a["clips"]["walk"][0]
    for f in np.linspace(0, 1, 9):
        p, g = skin_pose(a, "walk", f * dur)
        walk_min_y.append(p[:, 1].min())
        foot_z.append(g[lf][2, 3])
    checks.append(("walk grounded", min(walk_min_y) > -0.09 and max(walk_min_y) < 0.12,
                   f"minY range {min(walk_min_y):.3f}..{max(walk_min_y):.3f}"))
    checks.append(("walk foot swings in Z", max(foot_z) - min(foot_z) > 0.15,
                   f"LeftFoot z {min(foot_z):.3f}..{max(foot_z):.3f}"))
    death, _ = skin_pose(a, "death", a["clips"]["death"][0])
    checks.append(("death ends lying", death[:, 1].max() < 0.65,
                   f"maxY={death[:, 1].max():.3f} minY={death[:, 1].min():.3f}"))
    rh = a["names"].index("RightHand")
    _, g = skin_pose(a, "shoot", a["clips"]["shoot"][0] * 0.5)
    checks.append(("shoot right hand forward (+Z)", g[rh][2, 3] > 0.2,
                   f"RightHand pos {np.round(g[rh][:3, 3], 3)}"))
    crouch, _ = skin_pose(a, "crouch", a["clips"]["crouch"][0])
    checks.append(("crouch lowers head", crouch[:, 1].max() < height - 0.25,
                   f"maxY={crouch[:, 1].max():.3f}"))
    ok = True
    for label, passed, detail in checks:
        print(f"  [{'OK' if passed else 'FAIL'}] {body_name}: {label} ({detail})")
        ok = ok and passed
    return ok, a

# ---------------------------------------------------------------- main

def main():
    repo = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default=os.path.expanduser(
        "~/workspace/gamezin/assets-src/kenney-animated-characters-protagonists"))
    ap.add_argument("--out", default=os.path.join(
        repo, "app", "src", "main", "assets", "characters"))
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    skin_images = [np.array(Image.open(
        os.path.join(args.src, "Skins", f"{s}.png")).convert("RGB"))
        for s in SKINS]

    bodies = {name: load_body(args.src, name, skin_images) for name in BODIES}
    medium = bodies["medium"]
    clips = [load_clip(args.src, c, medium["names"], medium["scale"])
             for c in CLIPS]
    for clip in clips:
        keys = sum(len(t[2]) for t in clip["tracks"])
        print(f"clip {clip['name']:7s} dur={clip['duration']:.3f}s "
              f"tracks={len(clip['tracks'])} keys={keys}")

    all_ok = True
    total = 0
    for name in BODIES:
        body = bodies[name]
        hips_scale = body["hips_ctrl_rest_y"] / medium["hips_ctrl_rest_y"]
        raw = pack_body(body, clips, hips_scale)
        encoded = base64.b64encode(zlib.compress(raw, 9))
        # Wrap like the .rgm.b64 assets do not require, but keep lines sane.
        text = b"\n".join(encoded[i:i + 100]
                           for i in range(0, len(encoded), 100)) + b"\n"
        path = os.path.join(args.out, f"{name}.b64")
        with open(path, "wb") as f:
            f.write(text)
        total += len(text)
        print(f"{name}: srcVerts={body['src_verts']} tris={body['tris']} "
              f"verts={len(body['pos'])} scale={body['scale']:.4f} "
              f"hipsDeltaScale={hips_scale:.3f} raw={len(raw)} "
              f"b64={len(text)} -> {path}")
        # Roundtrip through the shipped text form, then validate.
        decoded = zlib.decompress(base64.b64decode(text))
        assert decoded == raw
        ok, _ = validate(name, decoded)
        all_ok = all_ok and ok
    print(f"total b64: {total} bytes ({total / 1024:.0f} KiB)")
    if not all_ok:
        print("VALIDATION FAILED", file=sys.stderr)
        sys.exit(1)
    print("validation: all checks passed")


if __name__ == "__main__":
    main()
