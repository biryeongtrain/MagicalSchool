"""The PvP lobby "별빛 테라스" as a Nucleoid MapTemplate (.nbt), plus a top-down preview.

    python3 tools/maps/pvp_lobby.py [--preview out.png] [--json out.json]

Writes src/main/resources/data/magicalschool/map_template/pvp/lobby.nbt (writer: mapnbt.py). --json also
dumps {"size", "blocks"} for the minecraft-structure MCP renders (y shifted so the template bottom is 0).

A floating island at dusk, x/z 0..83, centred on the block corner (42, 42), floor blocks at y 64 (players stand
at y 65), the rock underneath tapering down to y 42. Rooms by compass direction:

    centre   plaza with a floor magic circle (six school-coloured spokes, a glowing ring) and a crystal
             monument; the spawn points stand north of it, facing the portal across the plaza
    north    two terraces and a stair up to the arena gate, an arch whose opening is the "portal" region:
             walking into it joins the match
    east     training range: a casting line and dummies at 6, 10 and 14 blocks, a group of three for area
             spells and one behind a wall to show cover (the server spawns the dummies at the "dummy" regions)
    west     hall of the six schools: a shrine per school around the spell book altar ("book" region)
    south    fountain garden

The rim is a 1.5-block parapet (blocks + bottom slab) with invisible barrier above it, so nobody falls off.
Only blocks without block entities and without connection states are used, because the generator copies
states into chunks without creating block entities or updating neighbours.

Regions: spawn (data yaw), portal, portal_label, title, circle, dummy (data name, yaw), shrine (data school),
book, book_label, range_label, rules, lobby. Data: kill_y, name.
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
OUT = os.path.join(ROOT, "src/main/resources/data/magicalschool/map_template/pvp/lobby.nbt")
X1 = Z1 = 83
Y0, Y1 = 40, 92
FLOOR = 64
C = 42.0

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


def dist(x, z, cx=C, cz=C):
    return math.hypot(x + 0.5 - cx, z + 0.5 - cz)


def angle(x, z, cx=C, cz=C):
    return math.atan2(z + 0.5 - cz, x + 0.5 - cx)


STONE = pick(("stone_bricks", 6), ("cracked_stone_bricks", 1), ("mossy_stone_bricks", 2), ("polished_andesite", 1))
ROCK = pick(("deepslate", 5), ("tuff", 3), ("stone", 2), ("andesite", 1), ("calcite", 0.4))
GRASS = pick(("grass_block", 7), ("moss_block", 2), ("rooted_dirt", 0.5), ("coarse_dirt", 0.5))
DEEP = pick(("deepslate_tiles", 4), ("polished_deepslate", 3), ("cracked_deepslate_tiles", 1))
FLOWER = pick(("azure_bluet", 3), ("cornflower", 2), ("lily_of_the_valley", 2), ("allium", 1), ("oxeye_daisy", 2),
              ("short_grass", 6), ("fern", 2), ("pink_petals[facing=north,flower_amount=3]", 2))

# School colours, in the order of the spokes (clockwise from north-east) and the shrines.
SCHOOLS = [
    # id,   floor accent,          pillar,                   light on top
    ("fire", "orange_concrete", "orange_glazed_terracotta[facing=north]", "shroomlight"),
    ("frost", "light_blue_concrete", "packed_ice", "sea_lantern"),
    ("earth", "yellow_terracotta", "raw_copper_block", "ochre_froglight[axis=y]"),
    ("storm", "blue_concrete", "lapis_block", "pearlescent_froglight[axis=y]"),
    ("void", "purple_concrete", "crying_obsidian", "verdant_froglight[axis=y]"),
    ("light", "yellow_concrete", "gold_block", "glowstone"),
]


def r_edge(a):
    return 31.5 + 0.7 * math.sin(6 * a + 0.3) + 0.4 * math.sin(13 * a)


# ---- height of the walking floor (top block) ------------------------------------------------------------

def floor_top(x, z):
    if 32 <= x <= 51 and 11 <= z <= 17:
        return FLOOR + 2          # upper terrace (arch)
    if 28 <= x <= 55 and 11 <= z <= 22:
        return FLOOR + 1          # lower terrace
    return FLOOR


# ---- island rock and floor --------------------------------------------------------------------------------

island = {}
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        d, a = dist(x, z), angle(x, z)
        e = r_edge(a)
        if d > e:
            continue
        island[(x, z)] = d > e - 1.3   # True: rim
        depth = (e - d) * 0.75 + 2 + 2.5 * math.sin(x * 0.7) * math.cos(z * 0.6) + rng.random() * 1.5
        bottom = max(42, int(FLOOR - 1 - depth))
        box(x, bottom, z, x, FLOOR - 2, z, ROCK)
        put(x, FLOOR - 1, z, "stone" if rng.random() < 0.7 else "dirt")
        # Things hanging under the rim.
        if d > e - 4 and rng.random() < 0.035:
            put(x, bottom - 1, z, "amethyst_cluster[facing=down,waterlogged=false]")
        elif d > e - 5 and rng.random() < 0.012:
            put(x, bottom - 1, z, "iron_chain[axis=y,waterlogged=false]")
            put(x, bottom - 2, z, "lantern[hanging=true,waterlogged=false]")
        elif rng.random() < 0.01:
            put(x, bottom - 1, z, "pointed_dripstone[thickness=tip,vertical_direction=down,waterlogged=false]")

for (x, z), rim in island.items():
    top = floor_top(x, z)
    box(x, FLOOR, z, x, top, z, STONE)

# ---- zones of the floor -----------------------------------------------------------------------------------

# Garden ring outside the plaza and the paths: grass by default between the stone areas.
for (x, z), rim in island.items():
    if rim:
        continue
    d = dist(x, z)
    if floor_top(x, z) == FLOOR and d > 12.5 and not (36 <= x <= 47) and not (36 <= z <= 47):
        put(x, FLOOR, z, GRASS)

# Paths: cross-shaped avenues from the plaza.
for (x, z), rim in island.items():
    if rim or floor_top(x, z) != FLOOR:
        continue
    if 38 <= x <= 45 or 38 <= z <= 45:
        edge = x in (38, 45) or z in (38, 45)
        put(x, FLOOR, z, "chiseled_stone_bricks" if edge and (x + z) % 4 == 0 else
            ("polished_andesite" if not edge else "stone_bricks"))

# Plaza and its floor circle.
for (x, z), rim in island.items():
    d = dist(x, z)
    if d > 11.5 or rim:
        continue
    a = (math.degrees(angle(x, z)) + 360) % 360
    s = "polished_deepslate" if int(d) % 2 == 0 else "deepslate_tiles"
    if 10.4 < d <= 11.5:
        s = "chiseled_quartz_block" if int(a) % 15 < 3 else "quartz_bricks"
    elif 7.1 < d <= 7.9:
        s = "sea_lantern"
    elif 3.0 < d <= 7.1 or 7.9 < d <= 10.4:
        for k, school in enumerate(SCHOOLS):
            spoke = (30 + 60 * k) % 360       # north-east first, clockwise
            off = abs((a - (spoke - 90)) % 360)
            off = min(off, 360 - off)
            if off < (14 if d > 7.9 else 9):
                s = school[1]
        if 9.0 < d <= 9.6 and int(a) % 20 < 10:
            s = "polished_blackstone_bricks"
    elif d <= 3.0:
        s = "chiseled_polished_blackstone" if (x + z) % 2 else "polished_blackstone"
    put(x, FLOOR, z, s)

# Monument in the middle: blackstone plinth, an amethyst crystal with calcite trim.
box(39, FLOOR + 1, 39, 44, FLOOR + 1, 44, "polished_blackstone_bricks")
for x, z in ((39, 39), (44, 39), (39, 44), (44, 44)):
    put(x, FLOOR + 1, z, "chiseled_polished_blackstone")
    put(x, FLOOR + 2, z, "end_rod[facing=up]")
box(40, FLOOR + 2, 40, 43, FLOOR + 2, 43, "polished_blackstone")
box(41, FLOOR + 3, 41, 42, FLOOR + 6, 42, "amethyst_block")
for x, z in ((40, 41), (40, 42), (43, 41), (43, 42), (41, 40), (42, 40), (41, 43), (42, 43)):
    put(x, FLOOR + 3, z, "calcite")
    put(x, FLOOR + 4, z, "amethyst_cluster[facing=up,waterlogged=false]" if (x + z) % 2 else "large_amethyst_bud[facing=up,waterlogged=false]")
box(41, FLOOR + 7, 41, 42, FLOOR + 7, 42, "calcite")
for x, z in ((41, 41), (42, 42)):
    put(x, FLOOR + 8, z, "amethyst_cluster[facing=up,waterlogged=false]")

# ---- north: terraces, stairs and the arena gate -------------------------------------------------------------

for x in range(28, 56):
    if (x, 23) in island and not island[(x, 23)]:
        put(x, FLOOR + 1, 23, "stone_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
for x in range(32, 52):
    if (x, 18) in island:
        put(x, FLOOR + 2, 18, "polished_deepslate_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
for (x, z), rim in island.items():
    top = floor_top(x, z)
    if rim:
        continue
    if top == FLOOR + 1:
        put(x, top, z, "polished_andesite" if 38 <= x <= 45 else STONE)
    elif top == FLOOR + 2:
        put(x, top, z, "polished_deepslate" if (x + z) % 2 else "deepslate_tiles")
# A carpet of light up to the gate.
for z in range(11, 18):
    for x in (39, 44):
        put(x, FLOOR + 2, z, "polished_blackstone_bricks")
    for x in range(40, 44):
        put(x, FLOOR + 2, z, "crying_obsidian" if z % 3 == 0 else "polished_blackstone")

# The arch: opening x 39..44, y 67..72 at z 13..14.
GATE = pick(("polished_blackstone_bricks", 6), ("cracked_polished_blackstone_bricks", 1), ("gilded_blackstone", 0.6))
for z in (13, 14):
    box(35, FLOOR + 3, z, 38, FLOOR + 11, z, GATE)
    box(45, FLOOR + 3, z, 48, FLOOR + 11, z, GATE)
    box(35, FLOOR + 9, z, 48, FLOOR + 11, z, GATE)
    box(39, FLOOR + 3, z, 44, FLOOR + 8, z, None)
# Inner trim of the opening and the crown.
for y in range(FLOOR + 3, FLOOR + 9):
    put(38, y, 12, "chiseled_polished_blackstone" if y % 2 else "crying_obsidian")
    put(45, y, 12, "chiseled_polished_blackstone" if y % 2 else "crying_obsidian")
for x in range(38, 46):
    put(x, FLOOR + 9, 12, "chiseled_polished_blackstone" if x % 2 else "crying_obsidian")
box(37, FLOOR + 12, 13, 46, FLOOR + 12, 14, "polished_blackstone_brick_slab[type=bottom,waterlogged=false]")
box(39, FLOOR + 12, 13, 44, FLOOR + 13, 14, "polished_blackstone_bricks")
box(40, FLOOR + 14, 13, 43, FLOOR + 14, 14, "amethyst_block")
put(41, FLOOR + 15, 13, "amethyst_cluster[facing=up,waterlogged=false]")
put(42, FLOOR + 15, 14, "amethyst_cluster[facing=up,waterlogged=false]")
for x in (36, 47):
    for z in (12, 15):
        put(x, FLOOR + 3, z, "chiseled_polished_blackstone")
        put(x, FLOOR + 4, z, "soul_lantern[hanging=false,waterlogged=false]")
# Braziers of light on the terrace corners and statues of the arch: pillars with froglights.
for x, z in ((33, 16), (50, 16), (29, 21), (54, 21)):
    top = floor_top(x, z)
    box(x, top + 1, z, x, top + 3, z, "quartz_pillar[axis=y]")
    put(x, top + 4, z, "pearlescent_froglight[axis=y]")
    put(x, top + 5, z, "amethyst_cluster[facing=up,waterlogged=false]")

# ---- east: training range -------------------------------------------------------------------------------

RANGE = (55, 72, 30, 55)     # x0, x1, z0, z1
for (x, z), rim in island.items():
    if rim or not (RANGE[0] <= x <= RANGE[1] and RANGE[2] <= z <= RANGE[3]):
        continue
    s = "smooth_stone"
    if x == RANGE[0]:
        s = "white_concrete"                   # casting line
    elif (x - RANGE[0]) % 4 == 0:
        s = "polished_andesite"                # a mark every 4 blocks
    if z in (RANGE[2], RANGE[3]):
        s = "polished_blackstone_bricks"
    put(x, FLOOR, z, s)
# Dummy pads: a ring of red concrete around each dummy's block.
DUMMIES = [
    ("근거리 6m", 61, 35), ("중거리 10m", 65, 42), ("원거리 14m", 69, 48),
    ("광역 A", 62, 51), ("광역 B", 64, 52), ("광역 C", 62, 53),
    ("엄폐 뒤", 68, 33),
]
for _, x, z in DUMMIES:
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(x + dx, FLOOR, z + dz, "red_concrete" if (dx, dz) != (0, 0) else "target")
# Cover test wall in front of the "엄폐 뒤" dummy.
box(66, FLOOR + 1, 31, 66, FLOOR + 3, 35, pick(("stone_bricks", 4), ("cracked_stone_bricks", 2), ("mossy_stone_bricks", 2)))
box(66, FLOOR + 4, 31, 66, FLOOR + 4, 35, "stone_brick_slab[type=bottom,waterlogged=false]")
# A low cover (1.5) in the middle of the range, like the arena's.
box(60, FLOOR + 1, 44, 60, FLOOR + 1, 46, "stone_bricks")
box(60, FLOOR + 2, 44, 60, FLOOR + 2, 46, "stone_brick_slab[type=bottom,waterlogged=false]")
# Weapon-rack style posts along the casting line.
for z in (32, 38, 47, 53):
    box(55, FLOOR + 1, z, 55, FLOOR + 2, z, "stripped_dark_oak_log[axis=y]")
    put(55, FLOOR + 3, z, "lantern[hanging=false,waterlogged=false]")

# ---- west: hall of the six schools ---------------------------------------------------------------------

HX, HZ = 21.0, 42.0
for (x, z), rim in island.items():
    d = dist(x, z, HX, HZ)
    if rim or d > 9.5:
        continue
    s = "deepslate_tiles" if (x + z) % 2 else "polished_deepslate"
    if 8.6 < d <= 9.5:
        s = "quartz_bricks"
    elif d <= 2.6:
        s = "chiseled_deepslate"
    put(x, FLOOR, z, s)
SHRINES = []
for k, (school, accent, pillar, light) in enumerate(SCHOOLS):
    th = math.radians(115 + k * 26)             # an arc on the west side, facing the altar
    sx = int(math.floor(HX + 6.3 * math.cos(th)))
    sz = int(math.floor(HZ + 6.3 * math.sin(th)))
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(sx + dx, FLOOR, sz + dz, accent)
    put(sx, FLOOR + 1, sz, "polished_blackstone_bricks")
    box(sx, FLOOR + 2, sz, sx, FLOOR + 3, sz, pillar)
    put(sx, FLOOR + 4, sz, light)
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        put(sx + dx, FLOOR + 1, sz + dz, "polished_blackstone_brick_slab[type=bottom,waterlogged=false]")
    SHRINES.append((school, sx, sz))
# The spell book altar.
box(20, FLOOR + 1, 41, 22, FLOOR + 1, 43, "polished_deepslate_slab[type=bottom,waterlogged=false]")
put(21, FLOOR + 1, 42, "chiseled_deepslate")
put(21, FLOOR + 2, 42, "bookshelf")
put(21, FLOOR + 3, 42, "amethyst_cluster[facing=up,waterlogged=false]")
for x, z in ((20, 41), (22, 41), (20, 43), (22, 43)):
    put(x, FLOOR + 2, z, "candle[candles=3,lit=true,waterlogged=false]" if False else "end_rod[facing=up]")

# ---- south: fountain garden ----------------------------------------------------------------------------

FX, FZ = 42.0, 62.0
for x in range(34, 51):
    for z in range(54, 71):
        d = dist(x, z, FX, FZ)
        if (x, z) not in island or island[(x, z)]:
            continue
        if d <= 3.2:
            put(x, FLOOR - 1, z, "prismarine_bricks")
            put(x, FLOOR, z, "water")
        elif d <= 4.2:
            put(x, FLOOR, z, "chiseled_stone_bricks" if (x + z) % 3 == 0 else "stone_bricks")
            put(x, FLOOR + 1, z, "stone_brick_slab[type=bottom,waterlogged=false]")
        elif d <= 6.5:
            put(x, FLOOR, z, "polished_andesite")
box(42, FLOOR, 62, 42, FLOOR + 3, 62, "calcite")
put(41, FLOOR, 62, "calcite")
put(42, FLOOR + 4, 62, "sea_lantern")
put(42, FLOOR + 5, 62, "amethyst_cluster[facing=up,waterlogged=false]")
# Benches around the fountain.
for x, z, facing in ((35, 61, "west"), (35, 63, "west"), (49, 61, "east"), (49, 63, "east"),
                     (41, 69, "south"), (43, 69, "south")):
    put(x, FLOOR + 1, z, f"dark_oak_stairs[facing={facing},half=bottom,shape=straight,waterlogged=false]")


def tree(x, z, h=4, flowering=True):
    box(x, FLOOR + 1, z, x, FLOOR + h, z, "oak_log[axis=y]")
    leaves = lambda: ("flowering_azalea_leaves" if flowering and rng.random() < 0.5 else "azalea_leaves") \
        + "[distance=1,persistent=true,waterlogged=false]"
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(h - 1, h + 2):
                r = abs(dx) + abs(dz) + max(0, dy - h)
                if r <= 3 and not (dx == 0 and dz == 0 and dy <= h) and rng.random() < 0.9:
                    if (x + dx, FLOOR + dy + 1, z + dz) not in B:
                        put(x + dx, FLOOR + dy + 1, z + dz, leaves)


for x, z in ((30, 58), (54, 58), (31, 70), (53, 70), (24, 25), (60, 24), (18, 56), (27, 64), (57, 64)):
    if (x, z) in island and not island[(x, z)] and floor_top(x, z) == FLOOR:
        put(x, FLOOR, z, "grass_block")
        tree(x, z, 4 + rng.randrange(2))

# Flowers and grass tufts on the grass.
for (x, z), rim in island.items():
    if not rim and B.get((x, FLOOR, z)) in ("grass_block", "moss_block") and (x, FLOOR + 1, z) not in B \
            and rng.random() < 0.28:
        put(x, FLOOR + 1, z, FLOWER)

# ---- lantern posts --------------------------------------------------------------------------------------


def post(x, z, light="lantern[hanging=false,waterlogged=false]"):
    top = floor_top(x, z)
    put(x, top + 1, z, "chiseled_stone_bricks")
    put(x, top + 2, z, "stone_brick_slab[type=bottom,waterlogged=false]" if False else "polished_andesite")
    put(x, top + 3, z, light)


for k in range(8):
    a = math.radians(22.5 + 45 * k)
    x = int(math.floor(C + 12.8 * math.cos(a)))
    z = int(math.floor(C + 12.8 * math.sin(a)))
    post(x, z)
for z in (26, 30, 34):
    post(37, z)
    post(46, z)
for x in (26, 30, 34):
    post(x, 37)
    post(x, 46)

# ---- rim: parapet, posts and the invisible wall ------------------------------------------------------------

for (x, z), rim in island.items():
    if not rim:
        continue
    top = floor_top(x, z)
    put(x, top, z, STONE)
    put(x, top + 1, z, STONE)
    put(x, top + 2, z, "stone_brick_slab[type=bottom,waterlogged=false]")
    a = (math.degrees(angle(x, z)) + 360) % 360
    if int(a) % 15 == 0 and dist(x, z) < r_edge(angle(x, z)) - 0.4:
        put(x, top + 2, z, "chiseled_stone_bricks")
        put(x, top + 3, z, "lantern[hanging=false,waterlogged=false]")
    for y in range(top + 3, top + 7):
        if (x, y, z) not in B:
            put(x, y, z, "barrier")
# The gap between the rim and the edge of the barrier ring: close it one block outside too.
for x in range(X1 + 1):
    for z in range(Z1 + 1):
        if (x, z) in island:
            continue
        if any(island.get((x + dx, z + dz)) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            for y in range(FLOOR + 1, FLOOR + 9):
                put(x, y, z, "barrier")

# ---- small floating rocks around the island ------------------------------------------------------------

for cx, cy, cz, r in ((6, 74, 10, 3.4), (77, 70, 8, 2.6), (8, 66, 76, 2.8), (76, 78, 74, 3.6), (72, 58, 40, 2.2)):
    for x in range(int(cx - r) - 1, int(cx + r) + 2):
        for z in range(int(cz - r) - 1, int(cz + r) + 2):
            d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if d > r:
                continue
            depth = int((r - d) * 1.6) + 1
            for y in range(cy - depth, cy):
                put(x, y, z, ROCK)
            put(x, cy, z, GRASS if rng.random() < 0.8 else "moss_block")
            if rng.random() < 0.25:
                put(x, cy + 1, z, FLOWER)
            if d > r - 1.2 and rng.random() < 0.2:
                put(x, cy - depth - 1, z, "amethyst_cluster[facing=down,waterlogged=false]")
    if r > 3:
        tree(int(cx), int(cz), 3, True) if False else None
        put(int(cx), cy + 1, int(cz), "chiseled_stone_bricks")
        put(int(cx), cy + 2, int(cz), "lantern[hanging=false,waterlogged=false]")

# ---- regions ------------------------------------------------------------------------------------------

regions = []
# North of the monument, so the first view is the portal and the stair up to it, not the monument's wall.
for x, z in ((39, 35), (41, 36), (43, 36), (45, 35)):
    regions.append(region("spawn", x, FLOOR + 1, z, x, FLOOR + 1, z, {"yaw": 180.0}))
regions.append(region("portal", 39, FLOOR + 3, 13, 44, FLOOR + 8, 14))
regions.append(region("portal_label", 41, FLOOR + 10, 16, 42, FLOOR + 10, 16))  # in front of the lintel
regions.append(region("title", 41, FLOOR + 11, 41, 42, FLOOR + 11, 42))
regions.append(region("circle", 41, FLOOR + 1, 41, 42, FLOOR + 1, 42))
for name, x, z in DUMMIES:
    regions.append(region("dummy", x, FLOOR + 1, z, x, FLOOR + 1, z, {"name": name, "yaw": 90.0}))
for school, sx, sz in SHRINES:
    regions.append(region("shrine", sx, FLOOR + 5, sz, sx, FLOOR + 5, sz, {"school": school}))
regions.append(region("book", 20, FLOOR + 1, 41, 22, FLOOR + 3, 43))
regions.append(region("book_label", 21, FLOOR + 5, 42, 21, FLOOR + 5, 42))
regions.append(region("range_label", 56, FLOOR + 5, 42, 56, FLOOR + 5, 42))
regions.append(region("rules", 34, FLOOR + 3, 33, 35, FLOOR + 3, 33))
regions.append(region("lobby", 0, Y0, 0, X1, Y1, Z1))

n_sections = save_template(OUT, B, ((0, Y0, 0), (X1, Y1, Z1)), regions, {"kill_y": 52, "name": "별빛 테라스"})
print(f"lobby: {len(B)} blocks, {n_sections} sections, {os.path.getsize(OUT)} bytes -> {os.path.relpath(OUT, ROOT)}")

if "--json" in sys.argv:
    path = sys.argv[sys.argv.index("--json") + 1]
    json.dump({"size": [X1 + 1, Y1 - Y0 + 1, Z1 + 1],
               "blocks": [{"x": x, "y": y - Y0, "z": z, "state": s} for (x, y, z), s in B.items()]}, open(path, "w"))
    json.dump([{"marker": r["marker"], "min": list(r["min"]), "max": list(r["max"]), "data": r["data"]} for r in regions],
              open(path.replace(".json", "_regions.json"), "w"), ensure_ascii=False)
