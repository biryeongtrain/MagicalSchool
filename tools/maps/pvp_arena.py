"""The PvP arena "부서진 학원 안뜰" as a Nucleoid MapTemplate (.nbt), plus a top-down preview.

    python3 tools/maps/pvp_arena.py [--preview out.png]

Writes src/main/resources/data/magicalschool/map_template/pvp/arena.nbt. No dependencies: the NBT writer
below covers what map-templates 0.3.2 reads (chunks/pos/block_states, bounds, regions, data, biome).
Palette entries use the 26.x block-state form {id, properties}; map-templates drops a section it cannot
decode (logging "Failed to read field") and the template is silently air there.

Layout. World coordinates, x 0..95, z 0..55, floor blocks at y 64 (players stand at y 65), foundation down to
y 60. Red base is at the west end (low x), blue at the east end. Only the west half (x <= 47) is authored;
the east half is the same half turned 180 degrees about (47.5, 27.5), with red and blue blocks swapped, so
both teams get the same map. That also makes the north flank of one team the south flank of the other:

    z 0..13   north flank  red side: cloister (pillars, a roofed walk)      blue side: overgrown garden
    z 14..41  centre lane  low cover (1.5 high: crouch to hide, stand to cast), broken wall line,
                           a raised terrace, the central altar ringed by four tall pillars
    z 42..55  south flank  red side: overgrown garden (hedges, boulders, pond)  blue side: cloister

Cover heights. Low cover is a full block with a bottom slab on it: 1.5 blocks. A standing player's eye
(1.62) sees and casts over it; a crouching player (eye 1.27) is hidden, and crouching cancels casts, so
cover means choosing between hiding and casting. Tall cover (walls, pillars) is 3+ blocks.

Bases: a deepslate keep raised one block, closed by a facade with two gates and glass windows. Behind
each gate stands a 3-high baffle wall (passable on both sides), so nobody outside can see the spawn point. Glass is
solid, so spells cannot be cast out of or into a base through its windows. Regions in the template:
    spawn_red / spawn_blue      1-block spawn points (data: yaw)
    base_red / base_blue        the keep: free loadout changes, enemies take damage inside
    arena                       the playable box; below kill_y (template data) a player is out
Only blocks without connection states are used (no walls, fences, panes), because the generator copies
states without neighbour updates.
"""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mapnbt import IntArray, parse, region as make_region, save_template  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "src/main/resources/data/magicalschool/map_template/pvp/arena.nbt")
X1, Z1 = 95, 55              # inclusive
FLOOR = 64                   # top of the floor
Y0, Y1 = 60, 80
CX, CZ = 47.5, 27.5

# ---- block states -------------------------------------------------------------------------------------

TURN = {"north": "south", "south": "north", "east": "west", "west": "east"}
SWAP = {}
for kind in ("concrete", "stained_glass", "wool", "glazed_terracotta", "terracotta", "candle", "carpet"):
    SWAP["red_" + kind] = "blue_" + kind
    SWAP["blue_" + kind] = "red_" + kind


def turned(state):
    """The state turned 180 degrees, red and blue swapped."""
    name, props = parse(state)
    short = name.split(":")[1]
    short = SWAP.get(short, short)
    props = {k: TURN.get(v, v) if k == "facing" else v for k, v in props.items()}
    return short + ("[" + ",".join(f"{k}={v}" for k, v in props.items()) + "]" if props else "")

# ---- authoring ----------------------------------------------------------------------------------------

rng = random.Random(20261125)
B = {}       # (x, y, z) -> state, west half only (x <= 47)


def put(x, y, z, s):
    if 0 <= x <= 47 and 0 <= z <= Z1 and Y0 <= y <= Y1:
        if s is None:
            B.pop((x, y, z), None)
        else:
            B[(x, y, z)] = s


def box(x0, y0, z0, x1, y1, z1, s):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, s() if callable(s) else s)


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


STONE = pick(("stone_bricks", 6), ("cracked_stone_bricks", 2), ("mossy_stone_bricks", 2), ("andesite", 1))
WALL = pick(("stone_bricks", 7), ("cracked_stone_bricks", 2), ("mossy_stone_bricks", 3))
DEEP = pick(("deepslate_tiles", 4), ("polished_deepslate", 3), ("cracked_deepslate_tiles", 1))
GARDEN = pick(("grass_block", 6), ("moss_block", 3), ("coarse_dirt", 1), ("rooted_dirt", 1))
PATH = pick(("polished_andesite", 5), ("smooth_stone", 1))

# Foundation and floor.
for x in range(0, 48):
    for z in range(0, Z1 + 1):
        box(x, Y0, z, x, FLOOR - 2, z, "deepslate" if rng.random() < 0.7 else "tuff")
        put(x, FLOOR - 1, z, "stone")
        if z >= 42 or z <= 1:
            put(x, FLOOR, z, GARDEN() if z >= 42 else STONE())
        else:
            put(x, FLOOR, z, STONE())
# The path from the base gates to the altar.
for x in range(14, 48):
    for z in (27, 28):
        put(x, FLOOR, z, PATH())
for x in range(14, 30):
    for z in (21, 34):
        put(x, FLOOR, z, PATH())

# Outer wall: 5 high, a pillar with a lantern every 8 blocks, barrier above.
for x in range(0, 48):
    for z in (0, Z1):
        box(x, FLOOR + 1, z, x, FLOOR + 5, z, WALL)
for z in range(0, Z1 + 1):
    box(0, FLOOR + 1, z, 0, FLOOR + 5, z, WALL)
for x in range(0, 48, 8):
    for z in (0, Z1):
        box(x, FLOOR + 1, z, x, FLOOR + 6, z, "chiseled_stone_bricks" if x % 16 == 0 else "stone_bricks")
        put(x, FLOOR + 7, z, "lantern")
for z in range(8, Z1, 8):
    box(0, FLOOR + 1, z, 0, FLOOR + 6, z, "chiseled_stone_bricks")
    put(0, FLOOR + 7, z, "lantern")
for x in range(0, 48):
    for z in (0, Z1):
        if (x, FLOOR + 6, z) not in B:
            box(x, FLOOR + 6, z, x, Y1, z, "barrier")
        else:
            box(x, FLOOR + 8, z, x, Y1, z, "barrier")
for z in range(0, Z1 + 1):
    top = FLOOR + 8 if (0, FLOOR + 6, z) in B else FLOOR + 6
    box(0, top, z, 0, Y1, z, "barrier")

# ---- red keep (x 1..13, z 16..39) ---------------------------------------------------------------------
box(1, FLOOR + 1, 16, 12, FLOOR + 1, 39, DEEP)                       # raised floor, stand at 66
for x in range(2, 12):
    for z in range(18, 38):
        if (x + z) % 4 == 0:
            put(x, FLOOR + 1, z, "polished_blackstone_bricks")
box(1, FLOOR + 2, 16, 13, FLOOR + 5, 16, "deepslate_bricks")         # side walls
box(1, FLOOR + 2, 39, 13, FLOOR + 5, 39, "deepslate_bricks")
box(13, FLOOR + 1, 16, 13, FLOOR + 6, 39, "deepslate_bricks")        # facade
box(13, FLOOR + 6, 16, 13, FLOOR + 6, 39, "deepslate_tiles")
box(1, FLOOR + 6, 16, 13, FLOOR + 6, 16, "deepslate_tiles")
box(1, FLOOR + 6, 39, 13, FLOOR + 6, 39, "deepslate_tiles")
box(13, FLOOR + 5, 17, 13, FLOOR + 5, 38, "red_concrete")             # team band
for zg in (20, 33):                                                   # gates, 3 wide, 3 high
    box(13, FLOOR + 2, zg, 13, FLOOR + 4, zg + 2, None)
    box(13, FLOOR + 1, zg, 13, FLOOR + 1, zg + 2, "polished_deepslate")
    box(14, FLOOR + 1, zg - 1, 14, FLOOR + 1, zg + 3, "deepslate_tile_stairs[facing=west,half=bottom,shape=straight]")
    put(13, FLOOR + 5, zg - 1, "chiseled_deepslate")
    put(13, FLOOR + 5, zg + 3, "chiseled_deepslate")
    put(14, FLOOR + 5, zg - 1, "lantern")
    put(14, FLOOR + 5, zg + 3, "lantern")
for zw in (25, 26, 29, 30):                                           # windows: see out, no spells through
    box(13, FLOOR + 3, zw, 13, FLOOR + 4, zw, "red_stained_glass")
# Spawn shrine at the back: three pads, a lit altar, banners of glass.
for zs in (22, 27, 33):
    box(2, FLOOR + 1, zs - 1, 4, FLOOR + 1, zs + 1, "polished_blackstone")
    put(3, FLOOR + 1, zs, "red_glazed_terracotta")
box(1, FLOOR + 2, 26, 1, FLOOR + 5, 29, "red_stained_glass")
put(2, FLOOR + 2, 25, "lantern")
put(2, FLOOR + 2, 30, "lantern")
for x in (4, 8, 11):
    for z in (17, 38):
        put(x, FLOOR + 2, z, "lantern")
box(7, FLOOR + 2, 27, 8, FLOOR + 2, 28, "enchanting_table")           # loadout altar (decoration)
for x, z in ((6, 26), (9, 26), (6, 29), (9, 29)):
    put(x, FLOOR + 2, z, "amethyst_cluster[facing=up]")
# Baffles inside the gates: from outside, a line through a gate used to reach the spawns (two of them sit
# in line with the gates). A 3-high screen two blocks in leaves a 2-wide way round on each side.
for zg in (20, 33):
    box(9, FLOOR + 2, zg - 1, 10, FLOOR + 4, zg + 3, "deepslate_bricks")
    box(9, FLOOR + 4, zg - 1, 10, FLOOR + 4, zg + 3, "polished_deepslate")
    box(10, FLOOR + 3, zg, 10, FLOOR + 3, zg + 2, "red_concrete")
    put(10, FLOOR + 5, zg - 1, "lantern")
    put(10, FLOOR + 5, zg + 3, "lantern")
# Roof beams over the keep, open in the middle so spells from above stay visible.
for x in (1, 13):
    box(x, FLOOR + 6, 17, x, FLOOR + 6, 38, "deepslate_tiles")
for z in range(17, 39, 4):
    box(1, FLOOR + 6, z, 13, FLOOR + 6, z, "dark_oak_planks")

# ---- forecourt and centre lane (x 14..47, z 14..41) --------------------------------------------------

def low(x0, z0, x1, z1, top="stone_brick_slab[type=bottom]"):
    """Low cover: a block with a bottom slab, 1.5 high."""
    box(x0, FLOOR + 1, z0, x1, FLOOR + 1, z1, WALL)
    box(x0, FLOOR + 2, z0, x1, FLOOR + 2, z1, top)


def tall(x0, z0, x1, z1, h=3, mat=WALL):
    box(x0, FLOOR + 1, z0, x1, FLOOR + h, z1, mat)


# Forecourt: two planters beside each gate path.
low(17, 17, 18, 18, "moss_carpet")
low(17, 37, 18, 38, "moss_carpet")
for x, z in ((17, 17), (18, 38)):
    put(x, FLOOR + 2, z, "flowering_azalea")
# First cover line.
low(20, 23, 20, 25)
low(20, 30, 20, 32)
# Broken wall line at x 26..27, gaps at z 22..25 and 30..33.
tall(26, 15, 27, 21)
tall(26, 26, 27, 29, 2)
tall(26, 34, 27, 40)
for z in (16, 19, 36, 39):
    put(26, FLOOR + 4, z, "stone_brick_slab[type=bottom]")
put(27, FLOOR + 4, 17, "lantern")
put(27, FLOOR + 4, 38, "lantern")
box(26, FLOOR + 3, 26, 27, FLOOR + 3, 29, "stone_brick_slab[type=bottom]")
# Fallen column across the lane, a long low cover.
box(31, FLOOR + 1, 23, 31, FLOOR + 1, 26, "quartz_pillar[axis=z]")
box(33, FLOOR + 1, 33, 35, FLOOR + 1, 33, "quartz_pillar[axis=x]")
put(33, FLOOR + 2, 33, "quartz_slab[type=bottom]")
# Raised terrace along the north edge of the lane: 2 high, stairs at both ends.
box(30, FLOOR + 1, 14, 38, FLOOR + 2, 17, "polished_andesite")
box(30, FLOOR + 3, 14, 38, FLOOR + 3, 14, "stone_brick_slab[type=bottom]")
box(29, FLOOR + 1, 15, 29, FLOOR + 1, 17, "stone_brick_stairs[facing=east,half=bottom,shape=straight]")
box(30, FLOOR + 2, 15, 30, FLOOR + 2, 17, "stone_brick_stairs[facing=east,half=bottom,shape=straight]")
box(39, FLOOR + 1, 15, 39, FLOOR + 1, 17, "stone_brick_stairs[facing=west,half=bottom,shape=straight]")
box(38, FLOOR + 2, 15, 38, FLOOR + 2, 17, "stone_brick_stairs[facing=west,half=bottom,shape=straight]")
put(34, FLOOR + 3, 17, "lantern")
low(36, 36, 37, 37)
low(37, 25, 37, 30)
low(22, 27, 22, 28)                                                   # breaks the gate-to-altar sightline
low(23, 18, 24, 18)
low(23, 37, 24, 37)
low(34, 29, 34, 31)

# Central plaza: a sea-lantern ring in the floor, the altar raised two blocks, four tall pillars.
for x in range(38, 48):
    for z in range(18, 38):
        d = math.hypot(x + 0.5 - CX, z + 0.5 - CZ)
        if 9.0 <= d < 10.0:
            put(x, FLOOR, z, "sea_lantern")
        elif d < 9.0:
            put(x, FLOOR, z, "polished_deepslate" if (x + z) % 2 else "deepslate_tiles")
box(44, FLOOR + 1, 24, 47, FLOOR + 2, 31, "polished_deepslate")
box(44, FLOOR + 2, 24, 47, FLOOR + 2, 31, "deepslate_tiles")
box(45, FLOOR + 2, 26, 47, FLOOR + 2, 29, "chiseled_deepslate")
box(43, FLOOR + 1, 25, 43, FLOOR + 1, 30, "deepslate_tile_stairs[facing=east,half=bottom,shape=straight]")
box(44, FLOOR + 2, 25, 44, FLOOR + 2, 30, "deepslate_tile_stairs[facing=east,half=bottom,shape=straight]")
for z in (24, 31):
    put(44, FLOOR + 3, z, "amethyst_cluster[facing=up]")
box(47, FLOOR + 3, 27, 47, FLOOR + 3, 28, "amethyst_block")
put(47, FLOOR + 4, 27, "amethyst_cluster[facing=up]")
# Cover on top of the altar (it was the most exposed spot on the field): a block and a slab, 1.5 high.
for zc in (24, 30):
    box(45, FLOOR + 3, zc, 46, FLOOR + 3, zc + 1, "deepslate_tiles")
    box(45, FLOOR + 4, zc, 46, FLOOR + 4, zc + 1, "deepslate_tile_slab[type=bottom]")
for (px, pz) in ((40, 21), (40, 33)):
    tall(px, pz, px + 2, pz + 2, 4, "polished_andesite")
    box(px, FLOOR + 2, pz, px + 2, FLOOR + 3, pz + 2, WALL)
    box(px, FLOOR + 5, pz, px + 2, FLOOR + 5, pz + 2, "chiseled_stone_bricks")
    put(px + 1, FLOOR + 6, pz + 1, "lantern")

# ---- north flank of the red side: cloister (x 14..47, z 1..13) ----------------------------------------
# Wall to the centre lane, 4 high: at 3 it was one jump up from the terrace parapet, and its top was a
# long, open walkway along the whole lane.
tall(18, 13, 47, 13, 4)
for x in (22, 23, 32, 33, 42, 43):                                    # windows and a doorway
    box(x, FLOOR + 2, 13, x, FLOOR + 3, 13, None)
box(32, FLOOR + 1, 13, 33, FLOOR + 1, 13, None)
put(17, FLOOR + 1, 13, "stone_brick_stairs[facing=east,half=bottom,shape=straight]")
for x in range(20, 47, 6):                                             # colonnade
    tall(x, 7, x, 7, 3, "quartz_pillar[axis=y]")
    put(x, FLOOR + 4, 7, "chiseled_quartz_block")
    put(x, FLOOR + 5, 7, "lantern")
box(20, FLOOR + 4, 1, 32, FLOOR + 4, 6, "dark_oak_slab[type=bottom]")  # roofed walk
for x in (20, 26, 32):
    tall(x, 1, x, 1, 3, "dark_oak_log[axis=y]")
for x in range(20, 33, 2):
    put(x, FLOOR + 3, 6, "dark_oak_trapdoor[facing=south,half=top,open=false]")
for x in range(14, 47):
    for z in range(2, 7):
        if (x * 7 + z * 3) % 11 == 0:
            put(x, FLOOR, z, "cracked_stone_bricks")
low(37, 3, 38, 4)
low(44, 9, 45, 10)
# A ruin in the corner above the keep and cover along the cloister wall: a line ran the whole length of
# the map just inside the wall.
tall(7, 4, 7, 6, 3)
tall(7, 9, 7, 12, 3)
tall(4, 9, 6, 9, 2)
put(7, FLOOR + 4, 4, "stone_brick_slab[type=bottom]")
put(7, FLOOR + 4, 11, "lantern")
low(27, 11, 28, 12)
low(38, 11, 39, 12)
low(15, 9, 15, 11)

# ---- south flank of the red side: garden (x 14..47, z 42..54) -----------------------------------------
for x in range(14, 48):                                                # broken hedge to the centre lane
    if x % 9 not in (3, 4):
        box(x, FLOOR + 1, 42, x, FLOOR + 2, 42, "azalea_leaves[persistent=true,distance=1,waterlogged=false]")
# Hedge islands and a ruin in the corner below the keep: they cut the long diagonal along the garden.
for (hx0, hz0, hx1, hz1) in ((35, 48, 38, 48), (22, 48, 23, 49), (42, 52, 44, 52), (28, 53, 29, 54)):
    box(hx0, FLOOR + 1, hz0, hx1, FLOOR + 2, hz1, "azalea_leaves[persistent=true,distance=1,waterlogged=false]")
tall(7, 44, 7, 47, 3)
tall(7, 50, 7, 52, 3)
tall(4, 47, 6, 47, 2)
for z in (44, 52):
    put(7, FLOOR + 4, z, "stone_brick_slab[type=bottom]")
put(7, FLOOR + 4, 46, "lantern")
for (bx, bz) in ((18, 47), (31, 51), (40, 46), (24, 44)):             # boulders
    box(bx, FLOOR + 1, bz, bx + 1, FLOOR + 2, bz + 1, pick(("mossy_cobblestone", 2), ("cobblestone", 1)))
    put(bx, FLOOR + 3, bz, "moss_carpet")
for x in range(26, 34):                                                # pond, one deep
    for z in range(46, 51):
        if math.hypot((x - 29.5) / 4.2, (z - 48) / 2.6) < 1:
            put(x, FLOOR, z, "water")
for x in range(14, 48):
    for z in range(43, 55):
        if (x, FLOOR + 1, z) not in B and B.get((x, FLOOR, z)) in ("grass_block", "moss_block") and rng.random() < 0.18:
            put(x, FLOOR + 1, z, rng.choice(["short_grass", "short_grass", "fern", "azure_bluet", "cornflower", "lily_of_the_valley"]))
for (tx, tz) in ((21, 51), (36, 52), (45, 50)):                       # small trees, trunk is tall cover
    tall(tx, tz, tx, tz, 3, "oak_log[axis=y]")
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in (4, 5):
                if abs(dx) + abs(dz) <= (3 if dy == 4 else 1):
                    put(tx + dx, FLOOR + dy, tz + dz, "flowering_azalea_leaves[persistent=true,distance=1,waterlogged=false]")
    put(tx, FLOOR + 4, tz, "oak_log[axis=y]")
for x in range(14, 48, 7):
    put(x, FLOOR + 1, 54, "lantern")

# ---- the other half and the regions -------------------------------------------------------------------
blocks = dict(B)
for (x, y, z), s in B.items():
    blocks[(X1 - x, y, Z1 - z)] = turned(s)

regions = []


def region(marker, x0, y0, z0, x1, y1, z1, data=None):
    regions.append(make_region(marker, x0, y0, z0, x1, y1, z1, data))


for zs in (22, 27, 33):
    region("spawn_red", 3, FLOOR + 2, zs, 3, FLOOR + 2, zs, {"yaw": -90.0})
    region("spawn_blue", X1 - 3, FLOOR + 2, Z1 - zs, X1 - 3, FLOOR + 2, Z1 - zs, {"yaw": 90.0})
region("base_red", 1, FLOOR, 16, 13, FLOOR + 8, 39)
region("base_blue", X1 - 13, FLOOR, Z1 - 39, X1 - 1, FLOOR + 8, Z1 - 16)
region("arena", 1, FLOOR, 1, X1 - 1, Y1, Z1 - 1)
region("overview", 47, FLOOR + 16, -6, 48, FLOOR + 16, -5, {"yaw": 0.0, "pitch": 50.0})

# ---- serialise ------------------------------------------------------------------------------------------

n_sections = save_template(OUT, blocks, ((0, Y0, 0), (X1, Y1, Z1)), regions,
                           {"kill_y": FLOOR - 6, "name": "부서진 학원 안뜰"})
print(f"arena: {len(blocks)} blocks, {n_sections} sections, {os.path.getsize(OUT)} bytes -> {os.path.relpath(OUT, ROOT)}")

if "--preview" in sys.argv:
    from PIL import Image
    colours = {"stone": (120, 120, 120), "deep": (60, 60, 70), "grass": (90, 140, 70), "moss": (80, 120, 60),
               "water": (60, 100, 200), "red": (200, 60, 60), "blue": (60, 90, 210), "glass": (180, 200, 220),
               "leaves": (110, 170, 90), "quartz": (230, 225, 215), "lantern": (255, 220, 120), "sea": (180, 240, 230),
               "amethyst": (170, 110, 220), "andesite": (150, 150, 145), "oak": (130, 100, 60), "barrier": (0, 0, 0)}
    img = Image.new("RGB", ((X1 + 1) * 8, (Z1 + 1) * 8))
    px = img.load()
    for x in range(X1 + 1):
        for z in range(Z1 + 1):
            top = max((y for y in range(Y0, Y1 + 1) if (x, y, z) in blocks and blocks[(x, y, z)] != "barrier"), default=Y0)
            s = parse(blocks[(x, top, z)])[0]
            c = next((v for k, v in colours.items() if k in s), (140, 130, 120))
            shade = 0.55 + 0.09 * (top - FLOOR)
            for i in range(8):
                for j in range(8):
                    px[x * 8 + i, z * 8 + j] = tuple(min(255, int(v * shade)) for v in c)
    for r in regions:
        if r["marker"].startswith("spawn"):
            x, _, z = r["min"]
            for i in range(2, 6):
                for j in range(2, 6):
                    px[x * 8 + i, z * 8 + j] = (255, 255, 0)
    img.save(sys.argv[sys.argv.index("--preview") + 1])
