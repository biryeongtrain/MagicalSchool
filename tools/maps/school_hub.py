"""The magic school hub "아스트랄 마법학교" as a Nucleoid MapTemplate (.nbt).

    ~/.cache/magicalschool-vfx-venv/bin/python tools/maps/school_hub.py [--json out.json]

Writes src/main/resources/data/magicalschool/map_template/exam/hub.nbt (writer: mapnbt.py). A castle on a floating
plateau, x/z 0..111, floor blocks at y 64 (players stand at y 65). North is -z.

    north    the great hall: four long tables under floating candles, the high table on a dais and behind it, in
             the north wall, the exam gate ("시험의 문", region "gate"). The student council president waits on the
             dais ("npc"). The astronomy tower rises behind the gate.
    centre   the courtyard: fountain, lawns, a cloister around it; players arrive here ("spawn"), facing the hall
    east     the practice yard: a casting line and training dummies at 6, 10 and 14 blocks ("dummy")
    west     the library: bookshelf stacks around the spell book altar ("book")
    south    the gatehouse with its two towers

Round towers with blue cone roofs stand at the courtyard corners and beside the hall. Only blocks without block
entities and without neighbour-dependent shapes (no fences, panes, walls) are used: the chunk generator copies
states without updating neighbours. Stairs are given an explicit straight shape.

Regions: spawn (yaw), greet (yaw; the opening ceremony's audience), gate, gate_label, npc (yaw), title, dummy (name, yaw), book, book_label, range_label,
hall_label, hub. Data: name, kill_y.
"""
import json
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mapnbt import region, save_template  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "src/main/resources/data/magicalschool/map_template/exam/hub.nbt")
X1 = Z1 = 111
Y0, Y1 = 40, 126
F = 64  # floor block y

rng = random.Random(20261126)
B = {}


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


def hollow(x0, y0, z0, x1, y1, z1, s):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x in (x0, x1) or z in (z0, z1):
                for y in range(y0, y1 + 1):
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


WALL = pick(("stone_bricks", 7), ("cracked_stone_bricks", 1), ("mossy_stone_bricks", 1.5), ("andesite", 0.4))
TRIM = "polished_deepslate"
DEEP = pick(("deepslate_tiles", 4), ("deepslate_bricks", 3), ("cracked_deepslate_tiles", 0.6))
ROOF = pick(("blue_terracotta", 6), ("cyan_terracotta", 1.2), ("light_blue_terracotta", 0.4))
ROCK = pick(("deepslate", 5), ("tuff", 3), ("stone", 2), ("andesite", 1), ("calcite", 0.3))
GRASS = pick(("grass_block", 9), ("moss_block", 1.2))
PATH = pick(("stone_bricks", 4), ("polished_andesite", 2), ("cracked_stone_bricks", 0.6), ("chiseled_stone_bricks", 0.2))
FLOWER = pick(("azure_bluet", 3), ("cornflower", 2), ("lily_of_the_valley", 2), ("allium", 1), ("oxeye_daisy", 2),
              ("short_grass", 6))
HALL_FLOOR = pick(("polished_deepslate", 3), ("deepslate_tiles", 2))
WOOD = "dark_oak_planks"
LEAVES = pick(("oak_leaves[persistent=true]", 5), ("azalea_leaves[persistent=true]", 2),
              ("flowering_azalea_leaves[persistent=true]", 1))
GLASS = pick(("light_blue_stained_glass", 3), ("blue_stained_glass", 1), ("purple_stained_glass", 0.6))
WARM = pick(("yellow_stained_glass", 3), ("orange_stained_glass", 1))


def stair(block, facing, half="bottom"):
    return f"{block}_stairs[facing={facing},half={half},shape=straight]"


def slab(block, kind="bottom"):
    return f"{block}_slab[type={kind}]"


# ---- plateau ----------------------------------------------------------------------------------------------

CX = CZ = 56.0
island = set()
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        a = math.atan2(z + 0.5 - CZ, x + 0.5 - CX)
        r = 53.5 + 1.6 * math.sin(a * 5 + 0.7) + 1.1 * math.sin(a * 9)
        d = math.hypot(x + 0.5 - CX, z + 0.5 - CZ)
        if d <= r:
            island.add((x, z))
            depth = int(6 + (r - d) * 0.55 + rng.random() * 2)
            for y in range(max(Y0, F - depth), F):
                put(x, y, z, ROCK)
            put(x, F, z, GRASS)
            if d > r - 1.1:
                put(x, F + 1, z, WALL)
                put(x, F + 2, z, slab("stone_brick"))
                for y in range(F + 3, F + 8):
                    put(x, y, z, "barrier")
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        if (x, z) not in island and any((x + dx, z + dz) in island for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            for y in range(F + 1, F + 9):
                put(x, y, z, "barrier")


# ---- round towers -----------------------------------------------------------------------------------------

def tower(cx, cz, r, top, roof_h, warm=True):
    for x in range(int(cx - r) - 1, int(cx + r) + 2):
        for z in range(int(cz - r) - 1, int(cz + r) + 2):
            d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if d > r:
                continue
            put(x, F, z, TRIM)
            edge = d > r - 1.2
            for y in range(F + 1, top + 1):
                if edge:
                    window = (y - F) % 7 in (3, 4) and (int(math.degrees(math.atan2(z - cz, x - cx))) // 30) % 3 == 0
                    put(x, y, z, (WARM if warm else GLASS) if window else WALL)
                else:
                    put(x, y, z, None)
            put(x, top, z, DEEP)
            if edge:
                put(x, top + 1, z, "chiseled_stone_bricks" if (x + z) % 2 == 0 else WALL)
    # light inside the windows
    for y in range(F + 4, top, 7):
        put(int(cx), y, int(cz), "light[level=13]")
    # cone roof
    for h in range(roof_h):
        rr = (r + 0.8) * (1 - h / roof_h)
        y = top + 1 + h
        for x in range(int(cx - rr) - 1, int(cx + rr) + 2):
            for z in range(int(cz - rr) - 1, int(cz + rr) + 2):
                d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
                if rr - 1.3 < d <= rr:
                    put(x, y, z, ROOF)
    put(int(cx), top + roof_h, int(cz), "gold_block")
    put(int(cx), top + roof_h + 1, int(cz), "lightning_rod[facing=up]")


# ---- great hall -------------------------------------------------------------------------------------------

HX0, HX1, HZ0, HZ1 = 38, 73, 10, 42
HALL_TOP = F + 15
box(HX0, F, HZ0, HX1, F, HZ1, HALL_FLOOR)
for x in range(HX0, HX1 + 1):
    for z in range(HZ0, HZ1 + 1):
        if x in (HX0, HX1) or z in (HZ0, HZ1):
            for y in range(F + 1, HALL_TOP + 1):
                put(x, y, z, WALL)
# buttress columns and tall windows along the long walls
for z in range(HZ0 + 3, HZ1 - 1, 4):
    for x in (HX0, HX1):
        for y in range(F + 1, HALL_TOP + 1):
            put(x, y, z, TRIM)
        out = x - 1 if x == HX0 else x + 1
        for y in range(F + 1, F + 11):
            put(out, y, z, DEEP)
    for x in (HX0, HX1):
        for zz in (z + 1, z + 2):
            if zz < HZ1:
                for y in range(F + 4, F + 13):
                    put(x, y, zz, GLASS)
                put(x, F + 13, zz, "chiseled_stone_bricks")
# pitched roof
for k in range(0, 10):
    y = HALL_TOP + 1 + k
    for z in range(HZ0 - 1, HZ1 + 2):
        put(HX0 + k, y, z, stair("deepslate_tile", "east"))
        put(HX1 - k, y, z, stair("deepslate_tile", "west"))
        for x in range(HX0 + k + 1, HX1 - k):
            if k == 9 or z in (HZ0 - 1, HZ1 + 1):
                put(x, y, z, DEEP)
    for z in (HZ0, HZ1):
        for x in range(HX0 + k + 1, HX1 - k):
            put(x, y, z, WALL)
for z in range(HZ0 - 1, HZ1 + 2):
    for x in range(HX0 + 10, HX1 - 9):
        put(x, HALL_TOP + 10, z, DEEP)
# roof beams
for z in range(HZ0 + 3, HZ1, 4):
    for x in range(HX0 + 1, HX1):
        put(x, HALL_TOP, z, "dark_oak_log[axis=x]")
# the south door: a tall arch into the courtyard
for x in range(52, 60):
    for y in range(F + 1, F + 8):
        put(x, y, HZ1, None)
for x in (51, 60):
    for y in range(F + 1, F + 9):
        put(x, y, HZ1, "chiseled_stone_bricks")
for x in range(52, 60):
    put(x, F + 8, HZ1, TRIM)
put(55, F + 9, HZ1, "gold_block")
put(56, F + 9, HZ1, "gold_block")
# carpet runner and tables
for z in range(HZ0 + 10, HZ1):
    for x in (55, 56):
        put(x, F + 1, z, "red_carpet")
for tx in (43, 49, 62, 68):
    for z in range(17, 39):
        put(tx, F + 1, z, slab("dark_oak", "top"))
        put(tx - 1, F + 1, z, slab("spruce"))
        put(tx + 1, F + 1, z, slab("spruce"))
        if z % 3 == 0:
            put(tx, F + 2, z, "candle[candles=3,lit=true]")
# high table on the dais
box(41, F + 1, 11, 70, F + 1, 15, "polished_deepslate")
for x in range(41, 71):
    put(x, F + 1, 16, stair("polished_deepslate", "north"))
for x in range(45, 51):
    put(x, F + 2, 13, slab("dark_oak", "top"))
for x in range(61, 67):
    put(x, F + 2, 13, slab("dark_oak", "top"))
# floating candles (light blocks keep the hall readable)
for _ in range(150):
    x = rng.randint(HX0 + 2, HX1 - 2)
    z = rng.randint(HZ0 + 3, HZ1 - 2)
    y = rng.randint(F + 8, F + 12)
    put(x, y, z, "candle[candles=1,lit=true]")
for x in range(HX0 + 4, HX1 - 2, 6):
    for z in range(HZ0 + 5, HZ1 - 2, 6):
        put(x, F + 10, z, "light[level=13]")
        put(x, HALL_TOP - 1, z, "lantern[hanging=true]")
for x in range(HX0 + 3, HX1 - 1, 5):
    for z in range(HZ0 + 3, HZ1 - 1, 5):
        if (x, F + 3, z) not in B:
            put(x, F + 3, z, "light[level=11]")
# the exam gate in the north wall (after the towers, which would wall up its alcove)
tower(56, 4.5, 4.6, F + 44, 14)        # astronomy tower behind the gate
tower(HX0, HZ0, 3.6, F + 30, 10)
tower(HX1 + 1, HZ0, 3.6, F + 30, 10)
GX0, GX1 = 52, 59
for x in range(GX0 - 2, GX1 + 3):
    for y in range(F + 1, F + 13):
        put(x, y, HZ0, None)
        put(x, y, HZ0 - 1, None)
for x in range(GX0 - 2, GX1 + 3):
    for y in range(F + 1, F + 13):
        if x in (GX0 - 2, GX0 - 1, GX1 + 1, GX1 + 2) or y >= F + 10:
            put(x, y, HZ0, "amethyst_block" if (x + y) % 3 == 0 else "crying_obsidian")
        put(x, y, HZ0 - 2, "black_concrete")
for x in range(GX0, GX1 + 1):
    put(x, F + 1, HZ0, "polished_blackstone")
    put(x, F + 1, HZ0 - 1, "polished_blackstone")
put(GX0 - 3, F + 2, HZ0 + 1, "amethyst_cluster[facing=up]")
put(GX1 + 3, F + 2, HZ0 + 1, "amethyst_cluster[facing=up]")

# ---- courtyard -------------------------------------------------------------------------------------------

CX0, CX1, CZ0, CZ1 = 30, 81, 43, 85
for x in range(CX0, CX1 + 1):
    for z in range(CZ0, CZ1 + 1):
        put(x, F, z, GRASS)
for x in range(CX0, CX1 + 1):
    for z in range(CZ0, CZ1 + 1):
        if 54 <= x <= 57 or 62 <= z <= 65:
            put(x, F, z, PATH)
# cloister: a covered arcade along every side
for side in range(4):
    for t in range(0, 52):
        if side == 0:
            x, z, inner = CX0 + t, CZ0, (0, 1)
        elif side == 1:
            x, z, inner = CX0 + t, CZ1, (0, -1)
        elif side == 2:
            x, z, inner = CX0, CZ0 + t, (1, 0)
        else:
            x, z, inner = CX1, CZ0 + t, (-1, 0)
        if (side < 2 and x > CX1) or (side >= 2 and z > CZ1):
            continue
        for k in range(3):
            put(x + inner[0] * k, F, z + inner[1] * k, PATH)
        for y in range(F + 1, F + 7):
            put(x, y, z, WALL)
        if t % 4 == 0:
            for y in range(F + 1, F + 6):
                put(x + inner[0] * 3, y, z + inner[1] * 3, TRIM)
        put(x + inner[0] * 3, F + 6, z + inner[1] * 3, slab("stone_brick", "top"))
        for k in range(1, 3):
            put(x + inner[0] * k, F + 6, z + inner[1] * k, slab("deepslate_tile", "top"))
        put(x, F + 7, z, slab("stone_brick"))
        if t % 8 == 4:
            put(x + inner[0] * 2, F + 5, z + inner[1] * 2, "lantern[hanging=true]")
# openings: hall (north), library (west), practice yard (east), gatehouse (south)
for x in range(52, 60):
    for y in range(F + 1, F + 7):
        put(x, y, CZ0, None)
for z in range(61, 67):
    for y in range(F + 1, F + 6):
        put(CX0, y, z, None)
        put(CX1, y, z, None)
for x in range(53, 59):
    for y in range(F + 1, F + 6):
        put(x, y, CZ1, None)
# fountain
FX, FZ = 55.5, 63.5
for x in range(46, 66):
    for z in range(54, 74):
        d = math.hypot(x + 0.5 - FX, z + 0.5 - FZ)
        if d <= 7.5:
            put(x, F, z, "polished_andesite" if d > 6.6 else "water")
            if 6.6 < d <= 7.5:
                put(x, F + 1, z, slab("smooth_stone"))
            if d <= 6.6:
                put(x, F - 1, z, "prismarine")
        elif d <= 9.5:
            put(x, F, z, PATH)
# a low tiered fountain: a 2 x 2 plinth, a ring of slabs, one slim crystal spire
for x, z in ((55, 63), (56, 63), (55, 64), (56, 64)):
    put(x, F, z, "chiseled_stone_bricks")
    put(x, F + 1, z, slab("polished_andesite", "top"))
for x, z in ((54, 63), (57, 63), (54, 64), (57, 64), (55, 62), (56, 62), (55, 65), (56, 65)):
    put(x, F + 1, z, slab("smooth_stone"))
put(55, F + 2, 63, "end_rod[facing=up]")
put(56, F + 2, 64, "end_rod[facing=up]")
put(55, F + 2, 64, "amethyst_cluster[facing=up]")
put(56, F + 2, 63, "amethyst_cluster[facing=up]")
for x, z in ((55, 63), (56, 64)):
    put(x, F - 1, z, "sea_lantern")


def tree(x, z, h):
    for y in range(F + 1, F + 1 + h):
        put(x, y, z, "oak_log[axis=y]")
    top = F + h
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for dy in range(-1, 3):
                if dx * dx + dz * dz + dy * dy * 2 <= 10 + rng.random() * 3 and (x + dx, top + dy, z + dz) not in B:
                    put(x + dx, top + dy, z + dz, LEAVES)


for x, z in ((38, 52), (73, 52), (38, 76), (73, 76), (44, 80), (67, 80)):
    tree(x, z, 5 + rng.randint(0, 1))
for x in range(CX0 + 4, CX1 - 3):
    for z in range(CZ0 + 4, CZ1 - 3):
        if B.get((x, F, z)) == "grass_block" and (x, F + 1, z) not in B and rng.random() < 0.18:
            put(x, F + 1, z, FLOWER)
for x, z in ((48, 52), (63, 52), (48, 76), (63, 76)):
    put(x, F + 1, z, "chiseled_stone_bricks")
    put(x, F + 2, z, "chiseled_stone_bricks")
    put(x, F + 3, z, "lantern")
for x, z in ((CX0, CZ0), (CX1, CZ0), (CX0, CZ1), (CX1, CZ1)):
    tower(x + 0.5, z + 0.5, 4.6, F + 24, 12)

# ---- east: practice yard ----------------------------------------------------------------------------------

EX0, EX1, EZ0, EZ1 = 82, 104, 48, 80
for x in range(EX0, EX1 + 1):
    for z in range(EZ0, EZ1 + 1):
        put(x, F, z, pick(("smooth_sandstone", 3), ("sandstone", 1), ("cut_sandstone", 1))())
hollow(EX0, F + 1, EZ0, EX1, F + 4, EZ1, WALL)
for x in range(EX0, EX1 + 1, 4):
    put(x, F + 5, EZ0, "lantern")
    put(x, F + 5, EZ1, "lantern")
for z in range(61, 67):
    for y in range(F + 1, F + 5):
        put(EX0, y, z, None)
for z in range(EZ0 + 2, EZ1 - 1):
    put(86, F, z, "gold_block" if z % 2 else "yellow_concrete")
# a cover wall in front of the last dummy
box(97, F + 1, 72, 97, F + 2, 74, "mossy_stone_bricks")
DUMMIES = [("6블록", 92, 56), ("10블록", 96, 56), ("14블록", 100, 56),
           ("무리 1", 98, 63), ("무리 2", 99, 65), ("무리 3", 98, 67), ("엄폐물 뒤", 99, 73)]
for _, x, z in DUMMIES:
    put(x, F, z, "chiseled_stone_bricks")

# ---- west: library ---------------------------------------------------------------------------------------

LX0, LX1, LZ0, LZ1 = 7, 29, 47, 81
box(LX0, F, LZ0, LX1, F, LZ1, "spruce_planks")
for x in range(LX0, LX1 + 1):
    for z in range(LZ0, LZ1 + 1):
        if x in (LX0, LX1) or z in (LZ0, LZ1):
            for y in range(F + 1, F + 12):
                put(x, y, z, WALL)
        elif (x + z) % 7 == 0:
            put(x, F, z, "dark_oak_planks")
for z in range(LZ0 + 3, LZ1 - 2, 4):
    for y in range(F + 5, F + 10):
        put(LX0, y, z, GLASS)
        put(LX0, y, z + 1, GLASS)
for x in range(LX0, LX1 + 1):
    for z in range(LZ0, LZ1 + 1):
        put(x, F + 12, z, "dark_oak_planks")
for k in range(7):
    for z in range(LZ0 - 1, LZ1 + 2):
        put(LX0 - 1 + k, F + 13 + k, z, stair("deepslate_tile", "east"))
        put(LX1 + 1 - k, F + 13 + k, z, stair("deepslate_tile", "west"))
        for x in range(LX0 + k, LX1 + 1 - k):
            if z in (LZ0 - 1, LZ1 + 1):
                put(x, F + 13 + k, z, DEEP)
for z in range(LZ0 - 1, LZ1 + 2):
    for x in range(LX0 + 7, LX1 - 6):
        put(x, F + 19, z, DEEP)
# bookshelf stacks with aisles, leaving the middle for the altar
for z in range(LZ0 + 2, LZ1 - 1):
    for x in range(LX0 + 2, LX1 - 1):
        if abs(z - 64) <= 4 and abs(x - 18) <= 5:
            continue
        if (x - LX0) % 4 == 2 and z % 6 != 0:
            for y in range(F + 1, F + 5 + (x % 3 == 0)):
                put(x, y, z, "bookshelf")
for z in range(61, 67):
    for y in range(F + 1, F + 6):
        put(LX1, y, z, None)
box(14, F + 1, 60, 22, F + 1, 68, "polished_deepslate")
put(18, F + 2, 64, "bookshelf")
put(18, F + 3, 64, "end_portal_frame[eye=true,facing=east]")
for x, z in ((15, 61), (21, 61), (15, 67), (21, 67)):
    for y in range(F + 2, F + 6):
        put(x, y, z, "purpur_pillar")
    put(x, F + 6, z, "end_rod[facing=up]")
for x in range(LX0 + 3, LX1 - 1, 5):
    for z in range(LZ0 + 3, LZ1 - 1, 5):
        put(x, F + 11, z, "lantern[hanging=true]")
        put(x, F + 8, z, "light[level=11]")

# ---- south: gatehouse ------------------------------------------------------------------------------------

box(46, F, 86, 65, F, 96, PATH)
for x in range(46, 66):
    for z in (86, 96):
        for y in range(F + 1, F + 12):
            put(x, y, z, WALL)
for z in range(86, 97):
    for x in (46, 65):
        for y in range(F + 1, F + 12):
            put(x, y, z, WALL)
for x in range(46, 66):
    for z in range(86, 97):
        put(x, F + 12, z, DEEP)
        if (x + z) % 2 == 0 and z in (86, 96):
            put(x, F + 13, z, WALL)
for x in range(53, 59):
    for y in range(F + 1, F + 7):
        put(x, y, 86, None)
        put(x, y, 96, WOOD if y < F + 6 else TRIM)
for x in range(47, 65):
    for z in range(87, 96):
        for y in range(F + 1, F + 12):
            if (x, y, z) in B and B[(x, y, z)] != WOOD:
                put(x, y, z, None)
for x, z in ((49, 89), (62, 89), (49, 93), (62, 93)):
    put(x, F + 11, z, "lantern[hanging=true]")
tower(44.5, 91.5, 4.6, F + 22, 11)
tower(67.5, 91.5, 4.6, F + 22, 11)

# ---- outer lawn lights -----------------------------------------------------------------------------------

for x, z in ((20, 30), (90, 30), (20, 95), (90, 95), (30, 100), (80, 100), (12, 56), (104, 40)):
    if (x, z) in island:
        put(x, F + 1, z, "chiseled_stone_bricks")
        put(x, F + 2, z, "lantern")
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        if (x, z) in island and B.get((x, F, z)) in ("grass_block", "moss_block") and (x, F + 1, z) not in B \
                and rng.random() < 0.06:
            put(x, F + 1, z, FLOWER)

# ---- detail pass (2026-11-27): banners, benches, hedges, the south garden -------------------------------------

def free(x, y, z):
    return (x, y, z) not in B


SCHOOL_COLORS = ("orange", "light_blue", "brown", "purple", "magenta", "yellow")
# Great hall: one hanging banner per table and school colour, under the roof beams at both ends of the tables.
for i, tx in enumerate((43, 49, 62, 68)):
    for bz, color in ((21, SCHOOL_COLORS[i]), (33, SCHOOL_COLORS[(i + 2) % 6])):
        put(tx, HALL_TOP - 1, bz, "gold_block")
        for y in range(HALL_TOP - 5, HALL_TOP - 1):
            put(tx, y, bz, f"{color}_wool")
        put(tx, HALL_TOP - 6, bz, f"{color}_carpet")
# gold borders along the red runner, and a rug in front of the dais
for z in range(HZ0 + 10, HZ1):
    put(54, F + 1, z, "yellow_carpet")
    put(57, F + 1, z, "yellow_carpet")
for x in range(50, 62):
    for z in (19, 20):     # z 18 is where the NPC stands; leave it clear
        if free(x, F + 1, z):
            put(x, F + 1, z, "purple_carpet" if 52 <= x <= 59 else "yellow_carpet")
# a rose window over the south door, seen from the whole hall
RX, RY = 55.5, F + 12.5
for x in range(51, 61):
    for y in range(F + 10, F + 16):
        d = math.hypot(x + 0.5 - RX, y + 0.5 - RY)
        if d <= 2.9:
            ring = "yellow_stained_glass" if d < 0.9 else ("purple_stained_glass" if d < 1.9 else "light_blue_stained_glass")
            if d > 2.3 and (x + y) % 2 == 0:
                ring = "magenta_stained_glass"
            put(x, y, HZ1, ring)
        elif d <= 3.6:
            put(x, y, HZ1, "chiseled_stone_bricks")
# braziers on the dais and soul lanterns on the buttress columns
for x in (42, 69):
    put(x, F + 2, 12, "chiseled_stone_bricks")
    put(x, F + 3, 12, "soul_lantern")
for z in range(HZ0 + 3, HZ1 - 1, 4):
    put(HX0 + 1, F + 7, z, "wall_torch[facing=east]")
    put(HX1 - 1, F + 7, z, "wall_torch[facing=west]")

# Courtyard: hedges around the lawns, benches facing the paths, more lanterns.
# spawn points, the NPC and the dummies must stay standable (air at the feet and head)
SPAWNS = ((53, 77), (55, 78), (57, 78), (59, 77), (54, 80), (58, 80))
KEEP_CLEAR = list(SPAWNS) + [(55, 18)]
LAWNS = ((34, 53, 47, 61), (58, 77, 47, 61), (34, 53, 66, 81), (58, 77, 66, 81))
for x0, x1, z0, z1 in LAWNS:
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if not (x in (x0, x1) or z in (z0, z1)):
                continue
            if math.hypot(x + 0.5 - FX, z + 0.5 - FZ) <= 10.5:
                continue
            # gaps in the middle of each side
            if abs(x - (x0 + x1) / 2) < 1.6 or abs(z - (z0 + z1) / 2) < 1.6:
                continue
            if any(abs(x - sx) <= 1 and abs(z - sz) <= 1 for sx, sz in KEEP_CLEAR):
                continue
            if B.get((x, F, z)) in ("grass_block", "moss_block"):
                put(x, F + 1, z, pick(("azalea_leaves[persistent=true]", 3), ("flowering_azalea_leaves[persistent=true]", 1),
                                      ("oak_leaves[persistent=true]", 2))())
for z in (49, 52, 75, 78):
    put(53, F + 1, z, "spruce_stairs[facing=west,half=bottom,shape=straight]")
    put(58, F + 1, z, "spruce_stairs[facing=east,half=bottom,shape=straight]")
for x in (38, 42, 69, 73):
    put(x, F + 1, 61, "spruce_stairs[facing=north,half=bottom,shape=straight]")
    put(x, F + 1, 66, "spruce_stairs[facing=south,half=bottom,shape=straight]")
for x, z in ((53, 47), (58, 47), (53, 81), (58, 81)):
    put(x, F + 1, z, "polished_deepslate_wall[up=true,north=none,south=none,east=none,west=none]")
    put(x, F + 2, z, "polished_deepslate_wall[up=true,north=none,south=none,east=none,west=none]")
    put(x, F + 3, z, "lantern")

# Library: candles on the stacks, a reading rug around the altar, a ladder of light down the aisles.
for z in range(LZ0 + 2, LZ1 - 1):
    for x in range(LX0 + 2, LX1 - 1):
        if B.get((x, F + 4, z)) == "bookshelf" and free(x, F + 5, z) and rng.random() < 0.08:
            put(x, F + 5, z, "candle[candles=%d,lit=true]" % rng.randint(1, 3))
for x in range(13, 24):
    for z in range(59, 70):
        if free(x, F + 1, z) and (x in (13, 23) or z in (59, 69)):
            put(x, F + 1, z, "red_carpet")

# Practice yard: hay bale targets, bleachers along the south wall, school-colour pennants on the walls.
for x, z in ((101, 51), (102, 51), (101, 52), (103, 77), (102, 77)):
    put(x, F + 1, z, "hay_block[axis=y]")
put(101, F + 2, 51, "hay_block[axis=x]")
for x in range(84, 103):
    put(x, F + 1, 79, "polished_deepslate")
    put(x, F + 1, 78, "spruce_stairs[facing=south,half=bottom,shape=straight]")
    put(x, F + 2, 79, "spruce_stairs[facing=south,half=bottom,shape=straight]")
for i, x in enumerate(range(85, 104, 3)):
    color = SCHOOL_COLORS[i % 6]
    put(x, F + 3, EZ0, f"{color}_wool")
    put(x, F + 2, EZ0, f"{color}_wool")

# The south garden: the gatehouse opens onto a terrace with a pond, a pavilion and flower beds.
for x in range(53, 59):
    for y in range(F + 1, F + 6):
        put(x, y, 96, None)
SX0, SX1, SZ0, SZ1 = 22, 90, 97, 108


def inside(x, z, margin):
    a = math.atan2(z + 0.5 - CZ, x + 0.5 - CX)
    r = 53.5 + 1.6 * math.sin(a * 5 + 0.7) + 1.1 * math.sin(a * 9)
    return math.hypot(x + 0.5 - CX, z + 0.5 - CZ) <= r - margin


for x in range(SX0, SX1 + 1):
    for z in range(SZ0, SZ1 + 1):
        if not inside(x, z, 2.2):
            continue
        if 53 <= x <= 58 or (z == 100 and 30 <= x <= 82):
            put(x, F, z, PATH)
# pond with a little dock (west)
PX, PZ = 37.5, 102.5
for x in range(28, 48):
    for z in range(SZ0, SZ1 + 1):
        if not inside(x, z, 2.4):
            continue
        d = math.hypot((x + 0.5 - PX) / 1.4, z + 0.5 - PZ)
        if d <= 3.6:
            put(x, F, z, "water")
            put(x, F - 1, z, pick(("clay", 2), ("gravel", 1), ("mud", 1))())
            if rng.random() < 0.2:
                put(x, F + 1, z, "lily_pad")
        elif d <= 4.4:
            put(x, F, z, "mossy_cobblestone" if rng.random() < 0.4 else "cobblestone")
for z in range(101, 105):
    put(43, F, z, "spruce_slab[type=top]")
    put(44, F, z, "spruce_slab[type=top]")
put(44, F + 1, 104, "lantern")
# pavilion (east): a ring of pillars under a copper cupola
GX, GZ = 74.5, 103.0
for x in range(68, 82):
    for z in range(98, 109):
        d = math.hypot(x + 0.5 - GX, z + 0.5 - GZ)
        if d <= 4.2 and inside(x, z, 1.8):
            put(x, F, z, "polished_andesite" if d > 3.3 else "chiseled_stone_bricks" if (x + z) % 2 else "polished_diorite")
for k in range(6):
    a = math.radians(60 * k + 30)
    x, z = int(GX + 3.6 * math.cos(a)), int(GZ + 3.6 * math.sin(a))
    if inside(x, z, 1.8):
        for y in range(F + 1, F + 5):
            put(x, y, z, "quartz_pillar[axis=y]")
for h in range(3):
    rr = 4.4 - h * 1.4
    for x in range(68, 82):
        for z in range(98, 109):
            d = math.hypot(x + 0.5 - GX, z + 0.5 - GZ)
            if rr - 1.2 < d <= rr and inside(x, z, 1.5):
                put(x, F + 5 + h, z, "waxed_oxidized_cut_copper")
put(int(GX), F + 8, int(GZ), "waxed_oxidized_copper")
put(int(GX), F + 9, int(GZ), "lightning_rod[facing=up]")
put(int(GX), F + 4, int(GZ), "lantern[hanging=true]")
# flower beds and lamp posts along the terrace path
for x in range(30, 83, 6):
    if 50 <= x <= 61 or not inside(x, 98, 2):
        continue
    for dz in (98, 99):
        if B.get((x, F, dz)) in ("grass_block", "moss_block"):
            put(x, F + 1, dz, FLOWER)
            put(x + 1, F + 1, dz, FLOWER)
for x in (32, 47, 64, 82):
    if inside(x, 101, 2):
        put(x, F + 1, 101, "polished_deepslate_wall[up=true,north=none,south=none,east=none,west=none]")
        put(x, F + 2, 101, "polished_deepslate_wall[up=true,north=none,south=none,east=none,west=none]")
        put(x, F + 3, 101, "lantern")
for x in (40, 50, 61, 71):
    if inside(x, 98, 2):
        put(x, F + 1, 98, "spruce_stairs[facing=north,half=bottom,shape=straight]")

# The outer wall: merlons and lantern posts.
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        if B.get((x, F + 2, z)) == slab("stone_brick") and (x + z) % 3 == 0:
            put(x, F + 2, z, WALL)
for k in range(24):
    a = math.radians(15 * k)
    best = None
    for rr in [r / 2 for r in range(90, 112)]:
        x, z = int(CX + rr * math.cos(a)), int(CZ + rr * math.sin(a))
        if B.get((x, F + 1, z)) not in (None,) and B.get((x, F + 2, z)) in (slab("stone_brick"), "stone_bricks",
                                                                             "cracked_stone_bricks", "mossy_stone_bricks", "andesite"):
            best = (x, z)
    if best:
        put(best[0], F + 2, best[1], "chiseled_stone_bricks")
        put(best[0], F + 3, best[1], "soul_lantern")

# ---- regions ---------------------------------------------------------------------------------------------

regions = []
for x, z in SPAWNS:
    regions.append(region("spawn", x, F + 1, z, x, F + 1, z, {"yaw": 180.0}))
regions.append(region("gate", GX0, F + 2, HZ0 - 1, GX1, F + 9, HZ0))
regions.append(region("gate_label", 55, F + 12, HZ0 + 2, 56, F + 12, HZ0 + 2))
regions.append(region("npc", 55, F + 2, 18, 55, F + 2, 18, {"yaw": 0.0}))
# Where the opening ceremony puts the examinees: rows in the hall's aisle facing the president (north), nearest first.
GREET = sorted(((x if r % 2 == 0 else x + 1, 22 + 2 * r) for r in range(5) for x in (51, 53, 55, 57, 59)),
               key=lambda p: (p[1], abs(p[0] + 0.5 - 56)))
for x, z in GREET:
    regions.append(region("greet", x, F + 1, z, x, F + 1, z, {"yaw": 180.0}))
regions.append(region("title", 55, F + 10, 63, 56, F + 10, 64))
regions.append(region("hall_label", 55, F + 9, 45, 56, F + 9, 45))
for name, x, z in DUMMIES:
    regions.append(region("dummy", x, F + 1, z, x, F + 1, z, {"name": name, "yaw": 90.0}))
regions.append(region("book", 17, F + 2, 63, 19, F + 4, 65))
regions.append(region("book_label", 18, F + 6, 64, 18, F + 6, 64))
regions.append(region("range_label", 88, F + 5, 64, 88, F + 5, 64))
regions.append(region("hub", 0, Y0, 0, X1, Y1, Z1))

n = save_template(OUT, B, ((0, Y0, 0), (X1, Y1, Z1)), regions, {"kill_y": 50, "name": "아스트랄 마법학교"})
print(f"hub: {len(B)} blocks, {n} sections, {os.path.getsize(OUT)} bytes -> {os.path.relpath(OUT, ROOT)}")

if "--json" in sys.argv:
    path = sys.argv[sys.argv.index("--json") + 1]
    json.dump({"size": [X1 + 1, Y1 - Y0 + 1, Z1 + 1],
               "blocks": [{"x": x, "y": y - Y0, "z": z, "state": s} for (x, y, z), s in B.items()]}, open(path, "w"))
