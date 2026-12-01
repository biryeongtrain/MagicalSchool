"""The entrance exam "입학 시험장" as a Nucleoid MapTemplate (.nbt).

    ~/.cache/magicalschool-vfx-venv/bin/python tools/maps/exam_halls.py [--json out.json] [--rooms DIR]

Writes the Nucleoid run template, optionally a local-coordinate block list for minecraft-structure MCP (--json) and
one block list per room layout (--rooms, for renders). Rooms are separate sets: the whole group moves between them
through door pads, and the run picks a layout for every room it enters, so one act of eight rooms reuses the layouts.

    atrium       52 x 52 briefing hall
    chambers     2 acts x 6 layouts of 40 x 40 rooms (five fight layouts and one calm room for rests and treasure)
                 act 1 "금서 서고" (bookshelves, a ceiling), act 2 "천문탑" (open to the night sky)
    boss halls   two circular halls with 36-block interior radius

Each footprint has two north door pads and a south spawn for the group. A walk from this spawn to each door
and enemy position checks that walls and cover leave the routes open.

Chamber regions (data act, variant, calm 0/1, layout): chamber (interior), chamber_spawn (yaw), enemy (fight rooms),
door (side 0 left, 1 right), door_label. Boss regions (data act): boss_hall, boss_spawn (yaw), boss_point, boss_add,
rune (index). Atrium: atrium_spawn (yaw), atrium_label. Data: kill_y, name.
"""
import json
import math
import os
import random
import sys
from collections import deque

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mapnbt import region, save_template  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "src/main/resources/data/magicalschool/map_template/exam/run.nbt")
X1, Z1 = 216, 431
Y0, Y1 = 56, 86
F = 64
ROOM_SIZE = 40
ROOM_PITCH = 46
ACT_PITCH = 148
COLUMNS = 3
DOOR_STARTS = (6, 26)
DOOR_WIDTH, DOOR_DEPTH = 8, 4
LIGHT_X, LIGHT_Z = (6, 15, 24, 33), (6, 15, 24, 33)
BOSS_RADIUS = 36
BOSS_COLUMN_RADIUS = 29
OX = 90                      # the boss halls and the atrium sit east of the room grid
AX0, AX1, AZ0, AZ1 = 62 + OX, 113 + OX, 122, 173
ACX, ACZ = 88 + OX, 148
# Room-relative boxes (x0, z0, x1, z1) that cover never fills: the two door approaches and the group spawn.
KEEP = ((5, 1, 14, 6), (25, 1, 34, 6), (13, 25, 27, 37))
FIGHT_POINTS = (29, 36, 36)  # ExamRules.waveSize(20, act, false)
NEIGHBORS = ((1, 0), (-1, 0), (0, 1), (0, -1))
SHAPES = ("직사각형", "T자", "십자", "ㄱ자", "U자", "좁은 연결부")

rng = random.Random(20261127)
B = {}
regions = []
CHAMBERS = []


def put(x, y, z, s):
    if 0 <= x <= X1 and 0 <= z <= Z1 and Y0 <= y <= Y1:
        if s is None:
            B.pop((x, y, z), None)
        else:
            B[(x, y, z)] = s() if callable(s) else s


def box(x0, y0, z0, x1, y1, z1, s):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, s)


def pick(*weighted):
    total = sum(w for _, w in weighted)

    def choose():
        r = rng.uniform(0, total)
        for s, w in weighted:
            r -= w
            if r <= 0:
                return s
        return weighted[-1][0]
    return choose


STYLE = [
    {   # act 1: the forbidden stacks
        "floor": pick(("dark_oak_planks", 5), ("spruce_planks", 3), ("stripped_dark_oak_log[axis=x]", 1)),
        "trim": "polished_deepslate",
        "wall": pick(("stone_bricks", 5), ("mossy_stone_bricks", 1), ("cracked_stone_bricks", 1)),
        "low": "bookshelf",
        "pillar": "polished_deepslate",
        "cap": "chiseled_stone_bricks",
        "ceiling": "dark_oak_planks",
        "light": "lantern[hanging=true]",
        "roof": True,
        "height": 9,
    },
    {   # act 2: the astronomy tower
        "floor": pick(("polished_blackstone", 4), ("purpur_block", 2), ("polished_blackstone_bricks", 2)),
        "trim": "amethyst_block",
        "wall": pick(("deepslate_tiles", 5), ("deepslate_bricks", 3), ("cracked_deepslate_tiles", 1)),
        "low": "purpur_block",
        "pillar": "purpur_pillar",
        "cap": "end_rod[facing=up]",
        "ceiling": None,
        "light": "pearlescent_froglight",
        "roof": False,
        "height": 6,
    },
    {
        "floor": pick(("polished_deepslate", 6), ("deepslate_tiles", 3), ("cyan_terracotta", 1)),
        "trim": "prismarine_bricks",
        "wall": pick(("deepslate_bricks", 4), ("tuff_bricks", 3), ("polished_deepslate", 2)),
        "low": "polished_deepslate",
        "pillar": "chiseled_tuff_bricks",
        "cap": "sea_lantern",
        "ceiling": None,
        "light": "verdant_froglight",
        "roof": False,
        "height": 7,
    },
]


def room_origin(act, variant):
    return ROOM_PITCH * (variant % COLUMNS), ACT_PITCH * act + ROOM_PITCH * (variant // COLUMNS)


def boss_center(act):
    return 88 + OX, (48, 246, 394)[act]


def footprint(act, variant, x, z):
    if act == 2 and variant == 0:
        return min(x, 39 - x) + min(z, 39 - z) >= 6
    if variant == 0:
        # Bevel the observatory's corners, leaving its two door frames on the north edge.
        return act == 0 or min(x, ROOM_SIZE - 1 - x) + min(z, ROOM_SIZE - 1 - z) >= 5
    if variant == 1:
        return z <= 17 or 8 <= x <= 31
    if variant == 2:
        return 10 <= z <= 27 or (4 <= x <= 35 if z < 10 else 8 <= x <= 31)
    if variant == 3:
        return z <= 19 or (x <= 28 if act == 0 else x >= 11)
    if variant == 4:
        return not (15 <= x <= 24 and z <= 12)
    return z <= 10 or z >= 25 or 7 <= x <= 32


def party_spawns(marker, cx, first_z, data):
    # Reserve twenty walkable slots. Fill the front row and its center first.
    for z in range(first_z, first_z + 12, 3):
        for dx in (0, -3, 3, -6, 6):
            x = cx + dx
            regions.append(region(marker, x, F + 1, z, x, F + 1, z, dict(data, yaw=180.0)))


class Room:
    """Draw within the room footprint, with y measured from the floor."""

    def __init__(self, act, variant, name, calm):
        self.act, self.variant, self.name, self.calm = act, variant, name, calm
        self.st = STYLE[act]
        self.x0, self.z0 = room_origin(act, variant)
        self.h = self.st["height"]
        self.data = {"act": act, "variant": variant, "calm": 1 if calm else 0, "layout": name}
        self.outline = {(x, z) for x in range(ROOM_SIZE) for z in range(ROOM_SIZE) if footprint(act, variant, x, z)}
        self.interior = {(x, z) for x, z in self.outline
                         if all((x + dx, z + dz) in self.outline for dx, dz in NEIGHBORS)}
        self.shape = ("모서리를 깎은 홀" if act == 1 else "중정") if act > 0 and variant == 0 else SHAPES[variant]

    @staticmethod
    def kept(rx, rz):
        return any(a <= rx <= c and b <= rz <= d for a, b, c, d in KEEP)

    def at(self, rx, y, rz, s, keep=True):
        if (rx, rz) not in self.interior:
            return
        if keep and 1 <= y <= 3 and self.kept(rx, rz):
            return
        put(self.x0 + rx, F + y, self.z0 + rz, s)

    def col(self, rx, rz, y0, y1, s):
        for y in range(y0, y1 + 1):
            self.at(rx, y, rz, s)

    def get(self, rx, y, rz):
        return B.get((self.x0 + rx, F + y, self.z0 + rz))

    def free(self, rx, y, rz):
        return (rx, rz) in self.interior and self.get(rx, y, rz) is None

    def ceiling(self, rx, rz, s):
        self.at(rx, self.h + 1, rz, s)


def shell(r):
    st = r.st
    x0, z0 = r.x0, r.z0
    x1, z1 = x0 + ROOM_SIZE - 1, z0 + ROOM_SIZE - 1
    top = F + r.h
    data = r.data
    for rx, rz in sorted(r.outline):
        x, z = x0 + rx, z0 + rz
        put(x, F - 1, z, "deepslate")
        edge = (rx, rz) not in r.interior
        put(x, F, z, st["trim"] if edge else st["floor"])
        if edge:
            for y in range(F + 1, top + 1):
                put(x, y, z, st["low"] if y <= F + 2 and rz != 0 else st["wall"])
            put(x, top + 1, z, st["trim"])
            if not st["roof"]:
                if (rx + rz) % 5 == 0:
                    put(x, top + 1, z, st["light"])
                for y in range(top + 2, top + 6):
                    put(x, y, z, "barrier")
        elif st["roof"]:
            put(x, top + 1, z, st["ceiling"])
    # doors in the north wall
    for side, dx in enumerate(DOOR_STARTS):
        for x in range(x0 + dx, x0 + dx + DOOR_WIDTH):
            for y in range(F + 1, F + 5):
                put(x, y, z0, "black_concrete")
            put(x, F + 5, z0, st["trim"])
            for z in range(z0 + 1, z0 + DOOR_DEPTH + 1):
                edge = z in (z0 + 1, z0 + DOOR_DEPTH) or x in (x0 + dx, x0 + dx + DOOR_WIDTH - 1)
                put(x, F, z, "gold_block" if edge or r.act == 0 else "amethyst_block")
        for x in (x0 + dx - 1, x0 + dx + DOOR_WIDTH):
            for y in range(F + 1, F + 6):
                put(x, y, z0, st["pillar"])
            put(x, F + 1, z0 + 1, "lantern")
        regions.append(region("door", x0 + dx, F + 1, z0 + 1, x0 + dx + DOOR_WIDTH - 1, F + 3, z0 + DOOR_DEPTH, dict(data, side=side)))
        regions.append(region("door_label", x0 + dx + 3, F + 7, z0 + 3, x0 + dx + 4, F + 7, z0 + 3, dict(data, side=side)))
    # lights
    for lx in LIGHT_X:
        for lz in LIGHT_Z:
            if st["roof"]:
                r.at(lx + 1, r.h, lz, st["light"])
            r.at(lx + 1, 4, lz, "light[level=12]")
    regions.append(region("chamber", x0 + 1, F + 1, z0 + 1, x1 - 1, top, z1 - 1, data))
    party_spawns("chamber_spawn", x0 + ROOM_SIZE // 2, z0 + 26, data)


def enemy_points(r):
    def clear(ex, ez):
        return all(r.free(ex + dx, y, ez + dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1) for y in (1, 2))

    need = FIGHT_POINTS[r.act]
    points = [(ex, ez) for ez in range(6, 23, 3) for ex in range(5, 36, 3) if clear(ex, ez)]
    if len(points) < need:
        # A narrow footprint can use its side aisles, away from the south spawn.
        points.extend((ex, ez) for ez in range(24, 34, 3) for ex in range(5, 36, 3)
                      if (ex <= 10 or ex >= 30) and clear(ex, ez))
    if len(points) < need:
        for ez in range(6, 25):
            for ex in range(3, 37):
                if clear(ex, ez) and all((ex - px) ** 2 + (ez - pz) ** 2 >= 6 for px, pz in points):
                    points.append((ex, ez))
    if len(points) < need:
        raise SystemExit(f"layout {r.name} (act {r.act}) has {len(points)} enemy points, needs {need}")
    for ex, ez in points:
        x, z = r.x0 + ex, r.z0 + ez
        regions.append(region("enemy", x, F + 1, z, x, F + 1, z, r.data))
    return len(points)


def ring(cx, cz, rx, rz):
    return math.hypot(rx + 0.5 - cx, rz + 0.5 - cz), math.degrees(math.atan2(rz + 0.5 - cz, rx + 0.5 - cx)) % 360


def near_angle(a, every, half):
    m = a % every
    return min(m, every - m) < half


def disc(cx, cz, radius):
    for rx in range(1, ROOM_SIZE - 1):
        for rz in range(1, ROOM_SIZE - 1):
            d, a = ring(cx, cz, rx, rz)
            if d <= radius:
                yield rx, rz, d, a


def line(a, b):
    (ax, az), (bx, bz) = a, b
    n = max(abs(bx - ax), abs(bz - az))
    for t in range(n + 1):
        yield round(ax + (bx - ax) * t / n), round(az + (bz - az) * t / n)


# ---- act 1 layouts: the forbidden stacks ------------------------------------------------------------------

def lib_gallery(r):
    """The original room: two pillars, two broken shelf walls and a shelf in the middle."""
    st = r.st
    for px, pz in ((10, 24), (28, 24)):
        for dx in (0, 1):
            for dz in (0, 1):
                r.col(px + dx, pz + dz, 1, r.h, st["pillar"])
        r.at(px, r.h, pz, st["cap"])
        r.at(px, 3, pz - 1, "wall_torch[facing=north]")
        r.at(px + 1, 3, pz + 2, "wall_torch[facing=south]")
    for wx in (7, 28):
        for x in range(wx, wx + 5):
            r.at(x, 1, 16, st["low"])
            if rng.random() < 0.5:
                r.at(x, 2, 16, st["low"])
            elif rng.random() < 0.6:
                r.at(x, 2, 16, rng.choice(("spruce_slab[type=bottom]", "dark_oak_trapdoor[facing=north,half=bottom]",
                                           "candle[candles=1,lit=true]")))
    for x in range(18, 22):
        r.at(x, 1, 11, st["low"])
        r.at(x, 2, 11, "dark_oak_stairs[facing=south,half=bottom]")


def lib_stacks(r):
    """Four long shelf banks running north to south, cut by cross aisles: fights down narrow lanes."""
    for x, gap in ((7, (16, 17)), (14, (13, 14)), (24, (13, 14)), (31, (16, 17))):
        for z in range(7, 22):
            if z in gap:
                continue
            end = z in (7, 21) or z + 1 in gap or z - 1 in gap
            for dx in (0, 1):
                for y in range(1, 5):
                    r.at(x + dx, y, z, "stripped_dark_oak_log[axis=y]" if end else ("bookshelf" if (z + y + dx) % 7 else "chiseled_bookshelf[facing=east]"))
                r.at(x + dx, 5, z, "dark_oak_slab[type=bottom]")
        for z in (9, 19):
            for y in range(1, 5):
                r.at(x - 1, y, z, "ladder[facing=west]")
        for z in (10, 18):
            r.at(x + rng.randint(0, 1), 6, z, rng.choice(("candle[candles=2,lit=true]", "candle[candles=3,lit=true]")))
    # book carts in the wide middle aisle
    for cx, cz in ((19, 9), (20, 19)):
        r.at(cx, 1, cz, "barrel[facing=up]")
        r.at(cx + 1, 1, cz, "spruce_slab[type=top]")
        r.at(cx + 1, 2, cz, "lectern[facing=south]")
    for z in range(8, 22, 4):
        r.at(19, r.h, z, "iron_chain[axis=y]")
        r.at(19, r.h - 1, z, "lantern[hanging=true]")


def lib_rotunda(r):
    """A round reading room: a broken ring of shelves around a raised dais with an enchanting table."""
    cx, cz = 20, 14.5
    for rx, rz, d, a in disc(cx, cz, 8.6):
        if d > 7.4 and not near_angle(a, 90, 13):
            r.at(rx, 1, rz, "bookshelf")
            r.at(rx, 2, rz, "bookshelf" if d < 8.2 else "dark_oak_slab[type=bottom]")
            if rng.random() < 0.15:
                r.at(rx, 3, rz, "candle[candles=1,lit=true]")
        elif d < 2.6:
            r.at(rx, 1, rz, "polished_deepslate")
        elif d < 3.6:
            r.at(rx, 1, rz, "dark_oak_slab[type=bottom]")
        elif 5.0 < d < 5.9 and near_angle(a, 45, 6) and not near_angle(a, 90, 13):
            r.at(rx, 1, rz, "dark_oak_slab[type=top]")
            r.at(rx, 2, rz, "candle[candles=3,lit=true]")
    r.at(20, 2, 14, "enchanting_table")
    for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2)):
        r.at(20 + dx, 2, 14 + dz, "candle[candles=4,lit=true]")
    for y in range(7, r.h + 1):
        r.at(20, y, 14, "iron_chain[axis=y]")
    r.at(20, 6, 14, "lantern[hanging=true]")
    for px, pz in ((6, 10), (33, 10), (6, 21), (33, 21)):
        r.col(px, pz, 1, 2, "dark_oak_fence")
        r.at(px, 3, pz, "lantern")


def lib_ruin(r):
    """The stacks half fallen in: rubble under broken skylights, toppled shelves and a fallen roof beam."""
    st = r.st
    for mx, mz in ((28, 11), (10, 19), (31, 21)):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                d = math.hypot(dx, dz)
                if d <= 0.8:
                    r.col(mx + dx, mz + dz, 1, 2, pick(("cobblestone", 2), ("mossy_cobblestone", 2), ("stone_bricks", 1)))
                    r.at(mx + dx, 3, mz + dz, "cobblestone_slab[type=bottom]")
                elif d <= 1.5:
                    r.at(mx + dx, 1, mz + dz, rng.choice(("cobblestone", "mossy_cobblestone", "cracked_stone_bricks")))
                    r.at(mx + dx, 2, mz + dz, rng.choice(("cobblestone_slab[type=bottom]", "mossy_cobblestone_slab[type=bottom]")))
                elif d <= 2.3 and rng.random() < 0.7:
                    r.at(mx + dx, 1, mz + dz, rng.choice(("cobblestone_slab[type=bottom]", "stone_brick_slab[type=bottom]",
                                                          "mossy_cobblestone_slab[type=bottom]")))
                if d <= 1.5:
                    r.ceiling(mx + dx, mz + dz, "glass" if d <= 1 else "light_blue_stained_glass")
        for y in (r.h - 1, r.h):
            r.at(mx + 2, y, mz - 1, "cobweb")
    # a fallen shelf across the west and a diagonal one in the middle
    for x in range(5, 13):
        r.at(x, 1, 12, "bookshelf")
        if x < 9:
            r.at(x, 2, 12, "bookshelf")
    for x, z in line((15, 21), (22, 15)):
        r.at(x, 1, z, "bookshelf")
    # the roof beam that came down, still leaning on a shelf
    for x in range(17, 26):
        r.at(x, 1, 9, "stripped_dark_oak_log[axis=x]")
    r.at(26, 1, 9, "stripped_dark_oak_log[axis=y]")
    r.at(26, 2, 9, "stripped_dark_oak_log[axis=y]")
    # one pillar still standing by the doors, one broken by the spawn
    for dx in (0, 1):
        for dz in (0, 1):
            r.col(19 + dx, 4 + dz, 1, r.h, st["pillar"])
            r.col(8 + dx, 27 + dz, 1, 3 - dx, st["pillar"])
    r.at(10, 1, 27, "polished_deepslate_slab[type=bottom]")
    r.at(7, 1, 28, "cobblestone_slab[type=bottom]")


def lib_scriptorium(r):
    """The copying room: rows of writing desks with chairs either side of a wide middle aisle."""
    for z in (9, 15, 21):
        for x0 in (5, 10, 27, 32):
            for x in range(x0, x0 + 3):
                r.at(x, 1, z, "spruce_slab[type=top]")
            r.at(x0 + 1, 2, z, "green_carpet")
            r.at(x0 + 1, 1, z + 1, "dark_oak_stairs[facing=south,half=bottom]")
            r.at(x0, 2, z, rng.choice(("candle[candles=1,lit=true]", "candle[candles=2,lit=true]", "white_candle[candles=1,lit=true]")))
            r.at(x0 + 2, 2, z, rng.choice(("lectern[facing=south]", "dark_oak_trapdoor[facing=north,half=bottom]", "flower_pot")))
    # the master's lectern on a low podium at the head of the aisle
    for x in (19, 20):
        r.at(x, 1, 8, "dark_oak_planks")
        r.at(x, 1, 9, "dark_oak_stairs[facing=north,half=bottom]")
    r.at(19, 2, 8, "lectern[facing=south]")
    r.at(20, 2, 8, "candle[candles=4,lit=true]")
    # scroll racks along the aisle
    for z in (12, 18):
        for x in (15, 24):
            r.col(x, z, 1, 2, "dark_oak_fence")
            r.at(x, 3, z, "lantern")
    for z in range(9, 22, 6):
        for y in range(6, r.h + 1):
            r.at(20, y, z, "iron_chain[axis=y]")
        r.at(20, 5, z, "lantern[hanging=true]")


def lib_sanctum(r):
    """The quiet room for rests and treasure: a hearth, benches and a little hoard by the doors."""
    cx, cz = 20, 15.5
    for rx, rz, d, a in disc(cx, cz, 6.5):
        if d <= 0.8:
            r.at(rx, 1, rz, "campfire[lit=true]")
        elif d <= 1.6:
            r.at(rx, 0, rz, "polished_deepslate", keep=False)
        elif d <= 5.8:
            r.at(rx, 1, rz, "red_carpet")
        else:
            r.at(rx, 1, rz, "yellow_carpet")
    for x in (19, 20, 21):
        r.at(x, 1, 12, "spruce_stairs[facing=north,half=bottom]")
        r.at(x, 1, 19, "spruce_stairs[facing=south,half=bottom]")
    for z in (14, 15, 16):
        r.at(16, 1, z, "spruce_stairs[facing=west,half=bottom]")
        r.at(24, 1, z, "spruce_stairs[facing=east,half=bottom]")
    # the hoard
    for x in range(15, 25):
        r.at(x, 1, 7, "gold_block" if x in (19, 20) else "barrel[facing=up]")
        if x in (18, 19, 20, 21):
            r.at(x, 2, 7, "raw_gold_block" if x in (19, 20) else "candle[candles=3,lit=true]")
    r.at(19, 3, 7, "lantern")
    # reading nooks and plants
    for px, pz in ((7, 10), (32, 10), (7, 20), (32, 20)):
        r.at(px, 1, pz, "spruce_slab[type=top]")
        r.at(px, 2, pz, "potted_azalea_bush" if px < 20 else "potted_flowering_azalea_bush")
        r.at(px + (1 if px < 20 else -1), 1, pz, "spruce_stairs[facing=" + ("east" if px < 20 else "west") + ",half=bottom]")
    for y in range(6, r.h + 1):
        r.at(20, y, 15, "iron_chain[axis=y]")


# ---- act 2 layouts: the astronomy tower -------------------------------------------------------------------

def tower_gallery(r):
    """The original room: two pillars with star globes, two low walls and a brass orrery in the middle."""
    st = r.st
    for px, pz in ((10, 24), (28, 24)):
        for dx in (0, 1):
            for dz in (0, 1):
                r.col(px + dx, pz + dz, 1, r.h, st["pillar"])
        r.at(px, r.h + 1, pz, st["cap"])
        r.at(px + 1, r.h + 1, pz + 1, "amethyst_block")
        r.at(px + 1, r.h + 2, pz + 1, "end_rod[facing=up]")
    for wx in (7, 28):
        for x in range(wx, wx + 5):
            r.at(x, 1, 16, st["low"])
            if rng.random() < 0.5:
                r.at(x, 2, 16, st["low"])
    for x in range(18, 22):
        r.at(x, 1, 11, st["low"])
    r.at(19, 2, 11, "waxed_copper_bulb[lit=true]")
    r.at(20, 2, 11, "lightning_rod[facing=up]")
    r.at(20, 3, 11, "amethyst_cluster[facing=up]")


def tower_dais(r):
    """An observation platform with a great telescope in the middle and four star posts around it."""
    cx, cz = 20, 14.5
    for rx, rz, d, a in disc(cx, cz, 5.6):
        r.at(rx, 1, rz, ("gilded_blackstone" if d < 1.6 else "purpur_block" if d > 3.6 else "polished_blackstone") if d < 4.6
             else "polished_blackstone_slab[type=bottom]")
        if 3.4 < d < 4.4 and near_angle(a, 45, 7):
            r.at(rx, 2, rz, "end_rod[facing=up]")
    r.at(20, 2, 14, "chiseled_polished_blackstone")
    r.at(20, 3, 14, "waxed_copper_block")
    r.at(20, 4, 13, "waxed_copper_block")
    r.at(20, 5, 12, "waxed_cut_copper")
    r.at(20, 6, 11, "waxed_cut_copper_slab[type=bottom]")
    r.at(20, 3, 15, "lightning_rod[facing=south]")
    r.at(19, 2, 15, "polished_blackstone_stairs[facing=west,half=bottom]")
    for px, pz in ((8, 8), (31, 8), (8, 21), (31, 21)):
        r.col(px, pz, 1, 4, "purpur_pillar")
        r.at(px, 5, pz, "end_rod[facing=up]")
        for dx, dz, face in ((1, 0, "east"), (-1, 0, "west"), (0, 1, "south"), (0, -1, "north")):
            r.at(px + dx, 1, pz + dz, "purpur_stairs[facing=" + {"east": "west", "west": "east", "south": "north", "north": "south"}[face] + ",half=bottom]")


def crystal(r, cx, cz, h):
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            d = math.hypot(dx, dz)
            x, z = cx + dx, cz + dz
            if d == 0:
                r.col(x, z, 1, h, "amethyst_block")
                r.at(x, h + 1, z, "amethyst_cluster[facing=up]")
            elif d == 1:
                r.col(x, z, 1, h - 1, "amethyst_block" if h > 2 else "budding_amethyst")
                r.at(x, h, z, "amethyst_cluster[facing=up]")
            elif d < 1.5:
                r.at(x, 1, z, "calcite")
            elif d == 2 and rng.random() < 0.75:
                face = "east" if dx > 0 else "west" if dx < 0 else "south" if dz > 0 else "north"
                r.at(x, 1, z, "smooth_basalt" if rng.random() < 0.5 else "calcite")
                r.at(x, 2, z, "medium_amethyst_bud[facing=up]" if h == 2 else "medium_amethyst_bud[facing=" + face + "]")
            elif d < 2.3 and rng.random() < 0.3:
                r.at(x, 1, z, "amethyst_cluster[facing=up]")


def tower_crystals(r):
    """A crystal garden: amethyst growths of different heights to hide behind."""
    for cx, cz, h in ((9, 9, 3), (28, 8, 4), (21, 12, 2), (15, 19, 4), (31, 18, 3), (8, 21, 2)):
        crystal(r, cx, cz, h)
    for _ in range(14):
        x, z = rng.choice((rng.randint(2, 3), rng.randint(36, 37), rng.randint(4, 35))), rng.choice((rng.randint(6, 23), 24, 2))
        if (x < 4 or x > 35 or z > 23 or z < 4) and r.free(x, 1, z):
            r.at(x, 1, z, rng.choice(("small_amethyst_bud[facing=up]", "amethyst_cluster[facing=up]")))


def tower_constellation(r):
    """Thin star pillars in the shape of the Great Bear, joined by quartz lines in the floor."""
    stars = [(7, 9, 3), (12, 7, 5), (17, 10, 4), (21, 13, 3), (22, 19, 4), (29, 21, 5), (31, 14, 3)]
    for a, b in zip(stars, stars[1:]):
        for x, z in line(a[:2], b[:2]):
            r.at(x, 0, z, "smooth_quartz", keep=False)
    r.at(31, 0, 14, "smooth_quartz", keep=False)
    for x, z in line((21, 13), (31, 14)):
        r.at(x, 0, z, "smooth_quartz", keep=False)
    for x, z, h in stars:
        r.col(x, z, 1, h - 1, "purpur_pillar")
        r.at(x, h, z, "pearlescent_froglight")
        r.at(x, h + 1, z, "end_rod[facing=up]")
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            r.at(x + dx, 1, z + dz, "polished_blackstone_slab[type=bottom]")
    # fallen star fragments: low obsidian lumps as cover
    for mx, mz in ((14, 15), (27, 10), (9, 16), (33, 7)):
        for dx, dz in ((0, 0), (1, 0), (0, 1), (1, 1)):
            r.at(mx + dx, 1, mz + dz, rng.choice(("obsidian", "crying_obsidian", "blackstone")))
        r.at(mx, 2, mz, "crying_obsidian")
        r.at(mx + 1, 2, mz + 1, "amethyst_cluster[facing=up]")


def tower_orrery(r):
    """A sky garden of arcs: a walled inner court around an orrery and a broken outer ring."""
    cx, cz = 20, 15.5
    for rx, rz, d, a in disc(cx, cz, 12.6):
        if 5.5 < d < 6.6 and not near_angle(a, 90, 17):
            r.at(rx, 1, rz, "polished_blackstone_bricks")
            r.at(rx, 2, rz, "polished_blackstone_bricks")
            r.at(rx, 3, rz, "polished_blackstone_brick_slab[type=bottom]")
        elif 11.4 < d < 12.6 and not near_angle(a + 22.5, 45, 10) and rz < 23:
            r.at(rx, 1, rz, "polished_blackstone_bricks")
            if rng.random() < 0.25:
                r.at(rx, 2, rz, "amethyst_cluster[facing=up]")
        elif d < 1.2:
            r.at(rx, 0, rz, "gilded_blackstone", keep=False)
    r.at(20, 1, 15, "gold_block")
    r.at(20, 2, 15, "chiseled_polished_blackstone")
    r.at(20, 3, 15, "waxed_copper_bulb[lit=true]")
    for k in range(24):
        a = math.radians(15 * k)
        r.at(int(round(20 + 3 * math.cos(a))), 4, int(round(15 + 3 * math.sin(a))), "gold_block" if k % 6 else "pearlescent_froglight")
    for k in range(8):
        a = math.radians(45 * k)
        r.at(int(round(20 + 1.5 * math.cos(a))), 4, int(round(15 + 1.5 * math.sin(a))), "waxed_cut_copper_slab[type=top]")


def tower_sanctum(r):
    """The quiet room for rests and treasure: a soul fire under the stars, benches and a hoard of star stones."""
    cx, cz = 20, 15.5
    for rx, rz, d, a in disc(cx, cz, 6.5):
        if d <= 0.8:
            r.at(rx, 1, rz, "soul_campfire[lit=true]")
        elif d <= 1.6:
            r.at(rx, 0, rz, "gilded_blackstone", keep=False)
        elif d <= 5.8:
            r.at(rx, 1, rz, "purple_carpet" if (int(d) % 2) else "magenta_carpet")
        else:
            r.at(rx, 1, rz, "light_blue_carpet")
    for x in (19, 20, 21):
        r.at(x, 1, 12, "purpur_stairs[facing=north,half=bottom]")
        r.at(x, 1, 19, "purpur_stairs[facing=south,half=bottom]")
    for z in (14, 15, 16):
        r.at(16, 1, z, "purpur_stairs[facing=west,half=bottom]")
        r.at(24, 1, z, "purpur_stairs[facing=east,half=bottom]")
    for x in range(15, 25):
        r.at(x, 1, 7, "amethyst_block" if x in (19, 20) else "barrel[facing=up]")
        if x in (18, 19, 20, 21):
            r.at(x, 2, 7, "amethyst_cluster[facing=up]" if x in (19, 20) else "pearlescent_froglight")
    for px, pz in ((7, 10), (32, 10), (7, 20), (32, 20)):
        r.at(px, 1, pz, "polished_blackstone_slab[type=top]")
        r.at(px, 2, pz, "potted_flowering_azalea_bush")
    # a ring of floating star lamps over the fire
    for k in range(12):
        a = math.radians(30 * k)
        r.at(int(round(20 + 4.5 * math.cos(a))), 5, int(round(15 + 4.5 * math.sin(a))), "end_rod[facing=down]" if k % 2 else "pearlescent_froglight")


def frost_garden(room):
    # Ice lines and raised planters sit outside the lanes connecting the doors and player spawns.
    for x, z in sorted(room.interior):
        d, _ = ring(20, 20, x, z)
        if int(d) in (7, 14) or x in (10, 29) and z % 3 == 0:
            room.at(x, 0, z, "oxidized_copper" if (x + z) % 5 else "sea_lantern")
    layouts = (
        ((6, 12), (33, 12), (6, 27), (33, 27)),
        ((5, 10), (34, 10), (10, 22), (29, 22)),
        ((7, 14), (32, 14), (7, 23), (32, 23)),
        ((5, 13), (34, 12), (13, 23), (34, 29)),
        ((10, 13), (29, 13), (4, 27), (35, 27)),
        ((5, 7), (34, 7), (10, 22), (29, 22)),
    )
    for x, z in layouts[room.variant]:
        for dx in (-1, 0, 1):
            room.at(x + dx, 1, z, "chiseled_tuff_bricks")
        room.at(x, 2, z, "packed_ice")
        room.at(x, 3, z, "light_blue_stained_glass")
        room.at(x, 4, z, "sea_lantern")
        room.at(x - 1, 2, z, "potted_fern")
        room.at(x + 1, 2, z, "potted_azalea_bush")
    for x, z in sorted(room.outline - room.interior):
        if (x + z) % 6 == 2 and z >= 2:
            for h in range(4, 7):
                put(room.x0 + x, F + h, room.z0 + z, "light_blue_stained_glass")
    if room.calm:
        for x in (12, 27):
            room.at(x, 0, 29, "sea_lantern")
            room.at(x, 1, 29, "cyan_carpet", keep=False)


LAYOUTS = [
    [("열람 회랑", lib_gallery, False), ("서가 미로", lib_stacks, False), ("원형 열람실", lib_rotunda, False),
     ("무너진 서고", lib_ruin, False), ("필사실", lib_scriptorium, False), ("고요한 열람실", lib_sanctum, True)],
    [("별빛 회랑", tower_gallery, False), ("관측 원판", tower_dais, False), ("수정 정원", tower_crystals, False),
     ("큰곰자리 기둥", tower_constellation, False), ("천구의 정원", tower_orrery, False), ("별빛 쉼터", tower_sanctum, True)],
    [("서리 중정", frost_garden, False), ("겨울 회랑", frost_garden, False), ("서리 정원 교차로", frost_garden, False),
     ("얼어붙은 온실", frost_garden, False), ("유리 화단", frost_garden, False), ("온실 쉼터", frost_garden, True)],
]

for act, layouts in enumerate(LAYOUTS):
    prior_random = rng.getstate() if act == 2 else None
    for variant, (name, build, calm) in enumerate(layouts):
        room = Room(act, variant, name, calm)
        shell(room)
        build(room)
        room.points = 0 if calm else enemy_points(room)
        CHAMBERS.append(room)
    if prior_random is not None:
        rng.setstate(prior_random)


# ---- boss halls ------------------------------------------------------------------------------------------

def boss_hall(act):
    st = STYLE[act]
    cx, cz = boss_center(act)
    R = BOSS_RADIUS
    top = F + (14 if act == 0 else 7)
    for x in range(cx - R - 1, cx + R + 1):
        for z in range(cz - R - 1, cz + R + 1):
            d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if d > R + 1:
                continue
            put(x, F - 1, z, "deepslate")
            if d > R:
                put(x, F, z, st["trim"])
                for y in range(F + 1, top + 1):
                    put(x, y, z, st["wall"])
                if act == 0:
                    put(x, top + 1, z, st["trim"])
                else:
                    for y in range(top + 1, top + 5):
                        put(x, y, z, "barrier")
                continue
            ring = int(d) % 8
            if act == 0:
                put(x, F, z, "polished_deepslate" if ring == 0 else st["floor"])
                put(x, top + 1, z, "dark_oak_planks")
            else:
                put(x, F, z, "end_stone_bricks" if ring == 0 else st["floor"])
            if R - 2.4 < d <= R and act == 0:
                for y in range(F + 1, F + 5):
                    put(x, y, z, "bookshelf")
    # columns
    for k in range(8):
        a = math.radians(22.5 + 45 * k)
        px, pz = int(cx + BOSS_COLUMN_RADIUS * math.cos(a)), int(cz + BOSS_COLUMN_RADIUS * math.sin(a))
        box(px, F + 1, pz, px + 1, top, pz + 1, st["pillar"])
        put(px, top - 1 if act == 0 else top + 1, pz, st["light"] if act == 0 else st["cap"])
    for k in range(12):
        a = math.radians(30 * k)
        put(int(cx + 12 * math.cos(a)), F + 4 if act else top, int(cz + 12 * math.sin(a)),
            "light[level=14]" if act else "lantern[hanging=true]")
        for radius in (20, 28, 33):
            x, z = int(cx + radius * math.cos(a)), int(cz + radius * math.sin(a))
            put(x, F + 5, z, "light[level=13]")
            if act == 0:
                put(x, top, z, "lantern[hanging=true]")
    data = {"act": act}
    regions.append(region("boss_hall", cx - R, F + 1, cz - R, cx + R - 1, top, cz + R - 1, data))
    party_spawns("boss_spawn", cx, cz + 16, data)
    regions.append(region("boss_point", int(cx), F + 1, int(cz) - 6, int(cx), F + 1, int(cz) - 6, data))
    for k in range(6):
        a = math.radians(60 * k - 90)
        rx, rz = int(cx + 17 * math.cos(a)), int(cz + 17 * math.sin(a))
        regions.append(region("rune", rx, F + 1, rz, rx, F + 1, rz, dict(data, index=k)))
        ax, az = int(cx + 22 * math.cos(a + 0.5)), int(cz + 22 * math.sin(a + 0.5))
        regions.append(region("boss_add", ax, F + 1, az, ax, F + 1, az, data))


boss_hall(0)
boss_hall(1)

# ---- atrium ----------------------------------------------------------------------------------------------

for x in range(AX0, AX1 + 1):
    for z in range(AZ0, AZ1 + 1):
        edge = x in (AX0, AX1) or z in (AZ0, AZ1)
        put(x, F - 1, z, "deepslate")
        put(x, F, z, "polished_deepslate" if edge else ("deepslate_tiles" if (x + z) % 2 else "polished_blackstone_bricks"))
        if edge:
            for y in range(F + 1, F + 11):
                put(x, y, z, pick(("stone_bricks", 5), ("mossy_stone_bricks", 1))())
        else:
            put(x, F + 11, z, "dark_oak_planks")
for x in range(AX0 + 1, AX1):
    for z in range(AZ0 + 1, AZ1):
        d = math.hypot(x + 0.5 - ACX, z + 0.5 - ACZ)
        if 11 < d < 12 or 6 < d < 7:
            put(x, F, z, "gold_block" if d > 10 else "amethyst_block")
for k in range(6):
    a = math.radians(60 * k)
    x, z = int(ACX + 18 * math.cos(a)), int(ACZ + 18 * math.sin(a))
    box(x, F + 1, z, x, F + 10, z, "polished_deepslate")
    put(x, F + 6, z, "pearlescent_froglight")
for x in range(AX0 + 4, AX1 - 2, 6):
    for z in range(AZ0 + 4, AZ1 - 2, 6):
        put(x, F + 10, z, "lantern[hanging=true]")
        put(x, F + 6, z, "light[level=12]")
regions.append(region("atrium", AX0 + 1, F + 1, AZ0 + 1, AX1 - 1, F + 10, AZ1 - 1))
party_spawns("atrium_spawn", ACX, ACZ + 9, {})
regions.append(region("atrium_label", ACX - 1, F + 7, ACZ - 10, ACX, F + 7, ACZ - 10))

# ---- detail pass (2026-11-27): library and observatory dressing, boss hall set pieces, atrium ----------------
# Decoration only goes into air and never onto a spawn, enemy, door, rune or add position, so every marker
# keeps its walkable 1 x 3 column.

PROTECT = set()
for r in regions:
    if r["marker"] in ("chamber_spawn", "enemy", "door", "boss_spawn", "boss_point", "rune", "boss_add", "atrium_spawn"):
        (ax, _, az), (bx, _, bz) = r["min"], r["max"]
        for x in range(ax - (1 if r["marker"] == "enemy" else 0), bx + 1 + (1 if r["marker"] == "enemy" else 0)):
            for z in range(az - (1 if r["marker"] == "enemy" else 0), bz + 1 + (1 if r["marker"] == "enemy" else 0)):
                PROTECT.add((x, z))


def deco(x, y, z, s, over=False):
    if F + 1 <= y <= F + 3 and (x, z) in PROTECT:
        return
    if over or (x, y, z) not in B:
        put(x, y, z, s)


def library_room(r):
    st = STYLE[0]
    x0, z0 = r.x0, r.z0
    x1, z1 = x0 + ROOM_SIZE - 1, z0 + ROOM_SIZE - 1
    top = F + st["height"]
    # red runner from the doors to the group spawn, with gold edging
    for z in range(z0 + 3, z1 - 1) if not r.calm else ():
        deco(x0 + 19, F, z, "red_wool", over=True)
        deco(x0 + 20, F, z, "red_wool", over=True)
        deco(x0 + 18, F, z, "gold_block" if z % 4 == 0 else "spruce_planks", over=True)
        deco(x0 + 21, F, z, "gold_block" if z % 4 == 0 else "spruce_planks", over=True)
    # roof beams and ceiling panels
    for bz in range(3, ROOM_SIZE - 1, 6):
        for x in range(x0 + 1, x1):
            deco(x, top, z0 + bz, "stripped_dark_oak_log[axis=x]")
    for bx in (10, 20, 29):
        for z in range(z0 + 1, z1):
            deco(x0 + bx, top, z, "stripped_dark_oak_log[axis=z]")
    # lanterns hang on chains now
    for lx in LIGHT_X:
        for lz in LIGHT_Z:
            put(x0 + lx + 1, top, z0 + lz, "iron_chain[axis=y]")
            put(x0 + lx + 1, top - 1, z0 + lz, "lantern[hanging=true]")
    # tall shelf banks on the side walls with a reading niche and a window above each
    for wx, inward in ((x0 + 1, 1), (x1 - 1, -1)):
        for z in range(z0 + 2, z1 - 1):
            niche = (z - z0) % 6 == 0
            for y in range(F + 1, F + 6):
                if niche and y <= F + 3:
                    continue
                deco(wx, y, z, "bookshelf" if (z + y) % 5 else "chiseled_stone_bricks")
            if niche:
                deco(wx, F + 1, z, "dark_oak_slab[type=top]")
                deco(wx, F + 2, z, "candle[candles=3,lit=true]" if z % 12 == 0 else "candle[candles=1,lit=true]")
            deco(wx, F + 6, z, "dark_oak_slab[type=bottom]")
        for wz in range(6, ROOM_SIZE - 2, 6):
            wall_x = x0 if inward == 1 else x1
            for y in range(F + 6, F + 9):
                put(wall_x, y, z0 + wz, "light_blue_stained_glass" if y < F + 8 else "purple_stained_glass")
                put(wall_x, y, z0 + wz + 1, "light_blue_stained_glass" if y < F + 8 else "purple_stained_glass")
    # reading desks at the back corners, either side of the spawn
    for dx in (3, ROOM_SIZE - 6):
        for x in range(x0 + dx, x0 + dx + 3):
            deco(x, F + 1, z1 - 7, "dark_oak_slab[type=top]")
            deco(x, F + 1, z1 - 6, "spruce_stairs[facing=north,half=bottom]" if x == x0 + dx + 1 else "air")
        deco(x0 + dx, F + 2, z1 - 7, "candle[candles=2,lit=true]")
        deco(x0 + dx + 2, F + 2, z1 - 7, "red_candle[candles=1,lit=true]")
    # fallen books on the floor, cobwebs high in the corners
    for _ in range(18):
        x, z = rng.randint(x0 + 2, x1 - 2), rng.randint(z0 + 3, z1 - 3)
        if abs(x - (x0 + ROOM_SIZE / 2)) > 2:
            deco(x, F + 1, z, rng.choice(("spruce_trapdoor[facing=east,half=bottom]", "dark_oak_trapdoor[facing=south,half=bottom]",
                                          "red_carpet", "brown_carpet")))
    for cx_, cz_ in ((x0 + 1, z0 + 1), (x1 - 1, z0 + 1), (x0 + 1, z1 - 1), (x1 - 1, z1 - 1)):
        for y in (top - 1, top - 2):
            deco(cx_, y, cz_, "cobweb")


def tower_room(r):
    st = STYLE[1]
    x0, z0 = r.x0, r.z0
    x1, z1 = x0 + ROOM_SIZE - 1, z0 + ROOM_SIZE - 1
    top = F + st["height"]
    # star chart inlaid in the floor: two rings and a scatter of stars
    cxr, czr = x0 + ROOM_SIZE / 2, z0 + ROOM_SIZE / 2
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            d = math.hypot(x + 0.5 - cxr, z + 0.5 - czr)
            if 14.6 < d < 15.7:
                deco(x, F, z, "chiseled_polished_blackstone", over=True)
            elif 7.5 < d < 8.4:
                deco(x, F, z, "gilded_blackstone", over=True)
    for _ in range(26):
        x, z = rng.randint(x0 + 2, x1 - 2), rng.randint(z0 + 2, z1 - 2)
        deco(x, F, z, rng.choice(("ochre_froglight", "verdant_froglight", "sea_lantern", "end_stone_bricks")), over=True)
    # telescopes in the back corners, beside the group spawn
    for tx, face in ((x0 + 3, "west"), (x1 - 3, "east")):
        tz = z1 - 6
        deco(tx, F + 1, tz, "chiseled_polished_blackstone")
        deco(tx, F + 2, tz, "lightning_rod[facing=up]")
        deco(tx, F + 3, tz, "waxed_cut_copper")
        deco(tx, F + 3, tz - 1, "lightning_rod[facing=north]")
        deco(tx, F + 4, tz - 1, "waxed_cut_copper_slab[type=bottom]")
        deco(tx, F + 3, tz + 1, "end_rod[facing=south]")
        deco(tx + (1 if face == "east" else -1), F + 1, tz, "polished_blackstone_stairs[facing=" + face + ",half=bottom]")
    # crystal growth along the wall feet and on the wall tops
    for x in range(x0 + 1, x1):
        for z in (z0 + 1, z1 - 1):
            if rng.random() < 0.18:
                deco(x, F + 1, z, "amethyst_cluster[facing=up]")
            if rng.random() < 0.2:
                deco(x, top + 2, z if z == z1 - 1 else z0, "large_amethyst_bud[facing=up]")
    for z in range(z0 + 2, z1 - 1):
        for x in (x0 + 1, x1 - 1):
            if rng.random() < 0.18:
                deco(x, F + 1, z, "amethyst_cluster[facing=up]")
    # banner-like hangings on the inner wall faces
    for wz in (7, 20, 32):
        for wx, wall in ((x0 + 1, "west"), (x1 - 1, "east")):
            for y in (F + 3, F + 4, F + 5):
                deco(wx, y, z0 + wz, "purple_wool" if y > F + 3 else "magenta_carpet")


for room in CHAMBERS:
    if room.act < 2:
        (library_room if room.act == 0 else tower_room)(room)
    # Clip the shared trim and accents, which are drawn on the enclosing square.
    for rx in range(ROOM_SIZE):
        for rz in range(ROOM_SIZE):
            if (rx, rz) not in room.outline:
                for y in range(Y0, Y1 + 1):
                    B.pop((room.x0 + rx, y, room.z0 + rz), None)


def boss_detail(act):
    cx, cz = boss_center(act)
    R = BOSS_RADIUS
    top = F + (14 if act == 0 else 7)
    if act == 0:
        # tall stained windows in the wall above the shelf ring
        for k in range(16):
            a = math.radians(22.5 * k + 11.25)
            wx, wz = int(cx + (R + 0.7) * math.cos(a)), int(cz + (R + 0.7) * math.sin(a))
            for y in range(F + 6, top - 1):
                put(wx, y, wz, "orange_stained_glass" if y < top - 3 else "red_stained_glass")
        # a reading gallery ledge with railings of shelves above the floor shelves
        for x in range(cx - R - 1, cx + R + 1):
            for z in range(cz - R - 1, cz + R + 1):
                d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
                if R - 2.4 < d <= R:
                    deco(x, F + 5, z, "dark_oak_slab[type=top]")
                    if d < R - 1.5:
                        deco(x, F + 6, z, "spruce_slab[type=bottom]")
        # the great chandelier
        for y in range(F + 10, top + 1):
            put(int(cx), y, int(cz), "iron_chain[axis=y]")
        for k in range(16):
            a = math.radians(22.5 * k)
            x, z = int(cx + 4.5 * math.cos(a)), int(cz + 4.5 * math.sin(a))
            put(x, F + 10, z, "gold_block" if k % 2 else "dark_oak_planks")
            if k % 2 == 0:
                put(x, F + 9, z, "lantern[hanging=true]")
        for k in range(4):
            a = math.radians(90 * k + 45)
            for t in range(1, 5):
                deco(int(cx + t * 1.1 * math.cos(a)), F + 10, int(cz + t * 1.1 * math.sin(a)), "iron_chain[axis=x]" if k % 2 else "iron_chain[axis=z]")
        # piles of exam papers (white carpet) and stacked tomes around the column feet
        for k in range(8):
            a = math.radians(22.5 + 45 * k)
            px, pz = int(cx + BOSS_COLUMN_RADIUS * math.cos(a)), int(cz + BOSS_COLUMN_RADIUS * math.sin(a))
            for dx, dz in ((-1, 0), (2, 1), (0, 2), (1, -1)):
                deco(px + dx, F + 1, pz + dz, rng.choice(("white_carpet", "bookshelf", "spruce_slab[type=bottom]")))
            deco(px, F + 4, pz - 1, "wall_torch[facing=north]")
    else:
        # an armillary sphere floating over the hall: two crossing rings and a core
        ay = F + 12
        for k in range(48):
            a = math.radians(7.5 * k)
            put(int(cx + 5.5 * math.cos(a)), ay + int(round(5.5 * math.sin(a))), int(cz), "gold_block")
            put(int(cx), ay + int(round(5.5 * math.sin(a))), int(cz + 5.5 * math.cos(a)), "amethyst_block")
            put(int(cx + 7 * math.cos(a)), ay, int(cz + 7 * math.sin(a)), "waxed_cut_copper")
        put(int(cx), ay, int(cz), "pearlescent_froglight")
        put(int(cx), ay + 1, int(cz), "end_rod[facing=up]")
        put(int(cx), ay - 1, int(cz), "end_rod[facing=down]")
        # a great telescope on the north rim aiming at the sky
        tx, tz = cx, cz - R + 4
        box(tx - 1, F + 1, tz, tx + 1, F + 2, tz + 1, "polished_blackstone_bricks")
        for t in range(0, 7):
            deco(tx, F + 3 + t, tz - (t // 2), "waxed_copper_block" if t % 3 else "waxed_cut_copper")
        deco(tx, F + 10, tz - 3, "glass")
        # star chart spokes in the floor
        for k in range(12):
            a = math.radians(30 * k + 15)
            for t in range(3, R - 2, 2):
                deco(int(cx + t * math.cos(a)), F, int(cz + t * math.sin(a)), "end_stone_bricks", over=True)
        for x in range(cx - R - 1, cx + R + 1):
            for z in range(cz - R - 1, cz + R + 1):
                d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
                if R - 1 < d <= R and rng.random() < 0.25:
                    deco(x, F + 1, z, "amethyst_cluster[facing=up]")
                if R < d <= R + 1 and rng.random() < 0.15:
                    deco(x, top + 1, z, "large_amethyst_bud[facing=up]", over=True)


boss_detail(0)
boss_detail(1)


def frost_hall():
    cx, cz = boss_center(2)
    radius = BOSS_RADIUS
    for x in range(cx - radius - 1, cx + radius + 1):
        for z in range(cz - radius - 1, cz + radius + 1):
            d, a = ring(cx, cz, x, z)
            if d > radius + 1:
                continue
            put(x, F - 1, z, "deepslate")
            if d <= radius:
                sigil = int(d) in (3, 15, 30) or d < 28 and near_angle(a, 45, 1.1)
                put(x, F, z, "prismarine_bricks" if sigil else "polished_deepslate" if (x + z) % 7 else "deepslate_tiles")
                if (x - cx) % 9 == 0 and (z - cz) % 9 == 0:
                    put(x, F + 4, z, "light[level=15]")
                continue
            rib = near_angle(a, 22.5, 2.7)
            for y in range(F, F + 12):
                if y <= F + 2 or rib:
                    put(x, y, z, "chiseled_tuff_bricks" if rib and y % 5 == 0 else "deepslate_bricks")
                elif y <= F + 9:
                    put(x, y, z, "cyan_stained_glass" if y % 3 else "light_blue_stained_glass")
                else:
                    put(x, y, z, "prismarine_bricks")
            for y in range(F + 12, F + 17):
                put(x, y, z, "barrier")
    for k in range(16):
        a = math.radians(k * 22.5)
        x, z = round(cx + 33 * math.cos(a)), round(cz + 33 * math.sin(a))
        for h in range(1, 6 + k % 3):
            put(x, F + h, z, "packed_ice" if h < 3 else "blue_ice" if k % 2 else "light_blue_stained_glass")
        put(x, F + 6 + k % 3, z, "sea_lantern")
    data = {"act": 2}
    regions.append(region("boss_hall", cx - radius, F + 1, cz - radius,
                          cx + radius - 1, F + 13, cz + radius - 1, data))
    party_spawns("boss_spawn", cx, cz + 16, data)
    regions.append(region("boss_point", cx, F + 1, cz, cx, F + 1, cz, data))
    for i, (dx, dz) in enumerate(((0, 12), (-12, 2), (12, 2))):
        x, z = cx + dx, cz + dz
        regions.append(region("rune", x, F + 1, z, x, F + 1, z, dict(data, index=i)))
        put(x, F, z, "sea_lantern")


frost_hall()

# atrium: shelves and windows on the walls, a waiting-room look, an entrance banner over the label
for x in range(AX0 + 1, AX1):
    for z in (AZ0 + 1, AZ1 - 1):
        if (x - AX0) % 5 != 0:
            for y in range(F + 1, F + 4):
                deco(x, y, z, "bookshelf")
        else:
            deco(x, F + 1, z, "spruce_slab[type=bottom]")
for z in range(AZ0 + 2, AZ1 - 1):
    for x in (AX0 + 1, AX1 - 1):
        if (z - AZ0) % 6 == 3:
            for y in range(F + 5, F + 9):
                put(x - (1 if x == AX0 + 1 else -1), y, z, "light_blue_stained_glass")
        elif (z - AZ0) % 6 == 0:
            deco(x, F + 1, z, "potted_azalea_bush")
            deco(x, F + 5, z, "wall_torch[facing=" + ("east" if x == AX0 + 1 else "west") + "]")
for x in range(ACX - 4, ACX + 4):
    for y in range(F + 8, F + 10):
        put(x, y, AZ0 + 1, "red_wool" if y == F + 9 else "yellow_wool")
for x in range(int(ACX) - 1, int(ACX) + 2):
    for z in range(AZ0 + 2, int(ACZ) + 8):
        deco(x, F + 1, z, "red_carpet")

# ---- checks: every fight layout can be walked from the spawn to both doors and to every enemy point -------------

def passable(s):
    if s is None:
        return True
    name = s.split("[")[0]
    return (name.endswith("carpet") or name.startswith("light") and name == "light" or name.endswith("candle")
            or name == "cobweb" or ("trapdoor" in name and "half=bottom" in s) or ("slab" in name and "type=bottom" in s))


def walkable(x, z):
    return (x, F, z) in B and passable(B.get((x, F + 1, z))) and passable(B.get((x, F + 2, z)))


cx, cz = boss_center(2)
for x in range(cx - 30, cx + 31):
    for z in range(cz - 30, cz + 31):
        if math.hypot(x - cx, z - cz) <= 30 and not walkable(x, z):
            raise SystemExit(f"Frost hall: blocked dodge lane at {x}, {z}")


for room in CHAMBERS:
    marks = [r for r in regions if r["data"].get("act") == room.act and r["data"].get("variant") == room.variant]
    start = next(r["min"] for r in marks if r["marker"] == "chamber_spawn")
    seen = {(start[0], start[2])}
    todo = deque(seen)
    while todo:
        x, z = todo.popleft()
        for nx, nz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if (nx, nz) not in seen and room.x0 < nx < room.x0 + ROOM_SIZE - 1 and room.z0 < nz < room.z0 + ROOM_SIZE - 1 and walkable(nx, nz):
                seen.add((nx, nz))
                todo.append((nx, nz))
    for r in marks:
        if r["marker"] in ("chamber_spawn", "enemy") and (r["min"][0], r["min"][2]) not in seen:
            raise SystemExit(f"{room.name}: {r['marker']} at {r['min']} cannot be reached from the spawn")
        if r["marker"] == "door" and not any((x, z) in seen for x in range(r["min"][0], r["max"][0] + 1)
                                             for z in range(r["min"][2], r["max"][2] + 1)):
            raise SystemExit(f"{room.name}: door {r['data']['side']} cannot be reached from the spawn")
    print(f"  act {room.act + 1} #{room.variant} {room.name}: {'calm' if room.calm else str(room.points) + ' enemy points'}, "
          f"{len(seen)} walkable tiles")

if "--rooms" in sys.argv:
    folder = sys.argv[sys.argv.index("--rooms") + 1]
    os.makedirs(folder, exist_ok=True)
    for room in CHAMBERS:
        blocks = []
        for x in range(room.x0, room.x0 + ROOM_SIZE):
            for z in range(room.z0, room.z0 + ROOM_SIZE):
                for y in range(F - 1, F + 16):
                    s = B.get((x, y, z))
                    if s and s != "barrier" and not s.startswith("light["):
                        blocks.append({"x": x - room.x0, "y": y - F + 1, "z": z - room.z0, "state": s})
        with open(os.path.join(folder, f"act{room.act + 1}_{room.variant}.json"), "w") as out:
            json.dump({"size": [ROOM_SIZE, 17, ROOM_SIZE], "name": room.name, "shape": room.shape,
                       "roof": room.h + 2 if room.act == 0 else None,
                       "blocks": blocks}, out, ensure_ascii=False)


n = save_template(OUT, B, ((0, Y0, 0), (X1, Y1, Z1)), regions, {"kill_y": 58, "name": "입학 시험장"})
print(f"exam: {len(B)} blocks, {n} sections, {len(regions)} regions, {os.path.getsize(OUT)} bytes -> {os.path.relpath(OUT, ROOT)}")

if "--json" in sys.argv:
    path = sys.argv[sys.argv.index("--json") + 1]
    json.dump({"size": [X1 + 1, Y1 - Y0 + 1, Z1 + 1],
               "blocks": [{"x": x, "y": y - Y0, "z": z, "state": s} for (x, y, z), s in B.items()]}, open(path, "w"))

if "--frost-json" in sys.argv:
    path = sys.argv[sys.argv.index("--frost-json") + 1]
    z0 = ACT_PITCH * 2
    with open(path, "w") as out:
        json.dump({"size": [X1 + 1, Y1 - F + 2, Z1 - z0 + 1],
                   "blocks": [{"x": x, "y": y - F + 1, "z": z - z0, "state": s}
                              for (x, y, z), s in B.items() if z >= z0]}, out)
