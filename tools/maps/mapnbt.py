"""Writes Nucleoid MapTemplate .nbt files (what map-templates 0.3.2 reads) without dependencies.

Used by pvp_arena.py and pvp_lobby.py. Palette entries use the 26.x block-state form {id, properties};
map-templates drops a section it cannot decode (logging "Failed to read field") and the template is air there.
"""
import gzip
import io
import math
import os
import struct

DATA_VERSION = 5023          # Minecraft 26.3 world_version

# ---- NBT writer ---------------------------------------------------------------------------------------

class Int(int): pass
class Long(int): pass
class IntArray(list): pass
class LongArray(list): pass


def _payload(out, v):
    if isinstance(v, bool):
        out.write(struct.pack(">b", int(v)))
    elif isinstance(v, Long):
        out.write(struct.pack(">q", v))
    elif isinstance(v, int):
        out.write(struct.pack(">i", v))
    elif isinstance(v, float):
        out.write(struct.pack(">f", v))
    elif isinstance(v, str):
        b = v.encode("utf-8")
        out.write(struct.pack(">H", len(b)))
        out.write(b)
    elif isinstance(v, IntArray):
        out.write(struct.pack(">i", len(v)))
        out.write(struct.pack(">%di" % len(v), *v))
    elif isinstance(v, LongArray):
        out.write(struct.pack(">i", len(v)))
        out.write(struct.pack(">%dq" % len(v), *v))
    elif isinstance(v, list):
        tid = _tag(v[0]) if v else 0
        out.write(struct.pack(">bi", tid, len(v)))
        for e in v:
            _payload(out, e)
    elif isinstance(v, dict):
        for k, e in v.items():
            out.write(struct.pack(">b", _tag(e)))
            _payload(out, k)
            _payload(out, e)
        out.write(b"\x00")
    else:
        raise TypeError(type(v))


def _tag(v):
    if isinstance(v, bool): return 1
    if isinstance(v, Long): return 4
    if isinstance(v, int): return 3
    if isinstance(v, float): return 5
    if isinstance(v, str): return 8
    if isinstance(v, IntArray): return 11
    if isinstance(v, LongArray): return 12
    if isinstance(v, list): return 9
    if isinstance(v, dict): return 10
    raise TypeError(type(v))


def write_nbt(path, root):
    buf = io.BytesIO()
    buf.write(b"\x0a")
    _payload(buf, "")
    _payload(buf, root)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as f:
        f.write(buf.getvalue())

# ---- block states -------------------------------------------------------------------------------------

def parse(state):
    if "[" not in state:
        return ("minecraft:" + state if ":" not in state else state), {}
    name, props = state[:-1].split("[")
    out = dict(p.split("=") for p in props.split(","))
    return ("minecraft:" + name if ":" not in name else name), out



def region(marker, x0, y0, z0, x1, y1, z1, data=None):
    return {"marker": marker, "min": IntArray([x0, y0, z0]), "max": IntArray([x1, y1, z1]), "data": data or {}}


def pack(indices, bits):
    per = 64 // bits
    out = []
    for i in range(0, 4096, per):
        v = 0
        for j, idx in enumerate(indices[i:i + per]):
            v |= idx << (j * bits)
        out.append(v - (1 << 64) if v >= 1 << 63 else v)
    return out


def save_template(path, blocks, bounds, regions, data, biome="minecraft:plains"):
    """blocks: {(x, y, z): state}; bounds: ((x0, y0, z0), (x1, y1, z1)) inclusive."""
    sections = {}
    for (x, y, z), s in blocks.items():
        sections.setdefault((x >> 4, y >> 4, z >> 4), {})[(x & 15, y & 15, z & 15)] = s
    chunks = []
    for (sx, sy, sz), cells in sorted(sections.items()):
        palette = ["air"] + sorted(set(cells.values()))
        index = {s: i for i, s in enumerate(palette)}
        indices = [0] * 4096
        for (lx, ly, lz), s in cells.items():
            indices[ly * 256 + lz * 16 + lx] = index[s]
        entries = []
        for s in palette:
            name, props = parse(s)
            entry = {"id": name}
            if props:
                entry["properties"] = props
            entries.append(entry)
        states = {"palette": entries}
        if len(palette) > 1:
            bits = max(4, math.ceil(math.log2(len(palette))))
            states["data"] = LongArray(pack(indices, bits))
        chunks.append({"pos": IntArray([sx, sy, sz]), "block_states": states})
    root = {
        "data_version": DATA_VERSION,
        "chunks": chunks,
        "block_entities": [],
        "bounds": {"min": IntArray(list(bounds[0])), "max": IntArray(list(bounds[1]))},
        "biome": biome,
        "regions": regions,
        "data": data,
    }
    write_nbt(path, root)
    return len(chunks)
