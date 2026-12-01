#!/usr/bin/env python3
"""Generates the spell VFX sprite sheets and the font that exposes them to text displays.

Run from the repository root:
    python3 -m venv ~/.cache/magicalschool-vfx-venv
    ~/.cache/magicalschool-vfx-venv/bin/pip install pillow numpy
    ~/.cache/magicalschool-vfx-venv/bin/python tools/vfx/gen_sprites.py

Outputs (committed, the Gradle build does not run this script):
    src/main/resources/assets/magicalschool/textures/font/vfx/<sprite>.png
    src/main/resources/assets/magicalschool/font/vfx.json
    src/main/resources/data/magicalschool/vfx_sprites.json   (read by Sprite.java)

Each sprite is an N x N grid of 256 px glyphs. One text display shows the whole grid as N lines of N
glyphs, so a 2 x 2 sprite is 512 px across. Glyphs are 10 font units tall, which is exactly the text
display line pitch. A text display puts the top of its first line 10N - 1 units above the entity and a
glyph's top 7 - ascent units below the top of its line, so ascent 8 - 5N centres the grid on the entity.

Alpha is capped at 250: minigame-lib's text shader treats glyph alpha 251..253 as effect markers and
fully opaque pixel blocks as RGB map data.
"""
import json
import math
import os
import random
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hud_art  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
NAMESPACE = "magicalschool"
TEX_DIR = os.path.join(ROOT, "src/main/resources/assets", NAMESPACE, "textures/font/vfx")
FONT_PATH = os.path.join(ROOT, "src/main/resources/assets", NAMESPACE, "font/vfx.json")
INDEX_PATH = os.path.join(ROOT, "src/main/resources/data", NAMESPACE, "vfx_sprites.json")

TILE = 256
SS = 4
MAX_ALPHA = 250
SPACE_BACK = "\uf000"   # advance -1: removes the 1 unit gap after a glyph
SPACE_PAD = "\uf001"    # advance +1: makes the line width even so the grid is centred


def rgb(hex_value):
    return np.array([(hex_value >> 16) & 255, (hex_value >> 8) & 255, hex_value & 255], dtype=np.float32) / 255.0


PALETTES = {
    "fire": dict(core=0xFFF1D0, mid=0xFF6A1A, deep=0xA81E08),
    "frost": dict(core=0xF4FEFF, mid=0x6FDCFF, deep=0x1F6FB0),
    "storm": dict(core=0xFFFFFF, mid=0x7C8CFF, deep=0x3A2FD0),
    "void": dict(core=0xF3D9FF, mid=0xC04CFF, deep=0x3B0A5E),
    "light": dict(core=0xFFFFFF, mid=0xFFE08A, deep=0xC8902A),
    "earth": dict(core=0xFFF0D6, mid=0xD89A4A, deep=0x7A4A1E),
}

# Spell catalogue: (id, element, Korean name, tier). SpellCatalogTest checks it against SpellSpec.java.
SPELLS = [
    ("ignis", "fire", "이그니스", 1), ("flamma", "fire", "플람마", 2),
    ("phoenix", "fire", "포이닉스", 3), ("sol", "fire", "솔", 4),
    ("glacies", "frost", "글라시에스", 1), ("frigor", "frost", "프리고르", 2),
    ("nivis", "frost", "니비스", 3), ("hiems", "frost", "히엠스", 4),
    ("terra", "earth", "테라", 1), ("saxum", "earth", "사숨", 2),
    ("mons", "earth", "몬스", 3), ("terra_motus", "earth", "테라 모투스", 4),
    ("scintilla", "storm", "스킨틸라", 1), ("fulgur", "storm", "풀구르", 2),
    ("tonitrus", "storm", "토니트루스", 3), ("volturna", "storm", "볼투르나", 4),
    ("umbra", "void", "움브라", 1), ("nox", "void", "녹스", 2),
    ("vinculum", "void", "비쿨룸", 3), ("abyssus", "void", "아비수스", 4),
    ("sanatio", "light", "사나티오", 1), ("aegis", "light", "아에기스", 2),
    ("sanctuarium", "light", "상투아리움", 3), ("lux", "light", "룩스", 4),
    ("cineres", "fire", "키네레스", 2),
    ("fornax", "fire", "포르낙스", 3),
    ("gelu", "frost", "겔루", 2),
    ("speculum", "frost", "스페쿨룸", 3),
    ("vallum", "earth", "발룸", 2),
    ("praesidium", "earth", "프라이시디움", 3),
    ("arcus", "storm", "아르쿠스", 2),
    ("fulmen", "storm", "풀멘", 3),
    ("lacuna", "void", "라쿠나", 2),
    ("silentium", "void", "실렌티움", 3),
    ("lumen", "light", "루멘", 2),
    ("lucerna", "light", "루케르나", 3),
]
WHITE = dict(core=0xFFFFFF, mid=0xFFFFFF, deep=0xFFFFFF)


class Canvas:
    """Two supersampled masks: `wide` is the visible stroke, `core` its hot centre line."""

    def __init__(self, tiles):
        self.tiles = tiles
        self.size = tiles * TILE
        self.S = self.size * SS
        self.wide = Image.new("L", (self.S, self.S), 0)
        self.core = Image.new("L", (self.S, self.S), 0)
        self.dw = ImageDraw.Draw(self.wide)
        self.dc = ImageDraw.Draw(self.core)
        # Stroke widths are given in pixels of a 512 px sheet so designs keep their weight at any size.
        self.k = SS * self.size / 512.0

    def p(self, x, y):
        return ((x + 1) * 0.5 * self.S, (1 - y) * 0.5 * self.S)

    def line(self, pts, width, closed=False, core=0.42):
        pts = list(pts)
        if closed:
            pts = pts + [pts[0], pts[1]]
        px = [self.p(x, y) for x, y in pts]
        for draw, mul in ((self.dw, 1.0), (self.dc, core)):
            w = max(1, int(round(width * mul * self.k)))
            draw.line(px, fill=255, width=w, joint="curve")
            r = w / 2.0
            for cx, cy in (px[0], px[-1]):
                draw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)

    def arc(self, r, a0, a1, width, cx=0.0, cy=0.0, core=0.42):
        steps = max(8, int(abs(a1 - a0) / 1.5))
        pts = [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / steps)),
                cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / steps))) for i in range(steps + 1)]
        self.line(pts, width, core=core)

    def circle(self, r, width, cx=0.0, cy=0.0, core=0.42):
        steps = 240
        pts = [(cx + r * math.cos(2 * math.pi * i / steps), cy + r * math.sin(2 * math.pi * i / steps))
               for i in range(steps)]
        self.line(pts, width, closed=True, core=core)

    def dot(self, x, y, radius_px, core=0.55):
        cx, cy = self.p(x, y)
        for draw, mul in ((self.dw, 1.0), (self.dc, core)):
            r = radius_px * mul * self.k
            draw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)

    def fill(self, pts, core=False):
        px = [self.p(x, y) for x, y in pts]
        self.dw.polygon(px, fill=255)
        if core:
            self.dc.polygon(px, fill=255)

    def polar(self, r, deg):
        return (r * math.cos(math.radians(deg)), r * math.sin(math.radians(deg)))

    def star(self, n, skip, r, rot, width):
        """Star polygon {n/skip}: every vertex joined to the one `skip` steps away."""
        verts = [self.polar(r, rot + 360.0 * i / n) for i in range(n)]
        for i in range(n):
            self.line([verts[i], verts[(i + skip) % n]], width)
        return verts

    def polygon(self, n, r, rot, width):
        self.line([self.polar(r, rot + 360.0 * i / n) for i in range(n)], width, closed=True)

    def ticks(self, n, r0, r1, width, rot=0.0):
        for i in range(n):
            a = rot + 360.0 * i / n
            self.line([self.polar(r0, a), self.polar(r1, a)], width)

    def rune(self, strokes, r, deg, half_w_deg, half_h, width):
        """Draws a rune on the band: local u runs along the ring, v points outwards."""
        for stroke in strokes:
            if stroke[0] == "dot":
                _, u, v = stroke
                x, y = self.polar(r + v * half_h, deg + u * half_w_deg)
                self.dot(x, y, width * 0.9)
            else:
                self.line([self.polar(r + v * half_h, deg + u * half_w_deg) for u, v in stroke], width)


def make_runes(seed, count):
    """A small invented alphabet: straight strokes between points of a 3 x 4 grid."""
    rng = random.Random(seed)
    xs, ys = (-1.0, 0.0, 1.0), (-1.0, -0.33, 0.33, 1.0)
    runes = []
    for _ in range(count):
        strokes = []
        stem = rng.choice(xs)
        if rng.random() < 0.8:
            strokes.append([(stem, -1.0), (stem, 1.0)])
        for _ in range(rng.randint(2, 3)):
            a = (rng.choice(xs), rng.choice(ys))
            b = (rng.choice(xs), rng.choice(ys))
            if a != b:
                strokes.append([a, b])
        if rng.random() < 0.35:
            strokes.append(("dot", rng.choice((-1.0, 1.0)) * 0.9, rng.choice((-0.9, 0.9))))
        runes.append(strokes)
    return runes


def rune_band(c, seed, count, r, half_h, width, rot=0.0, fill=0.62):
    runes = make_runes(seed, 12)
    rng = random.Random(seed * 7 + 1)
    step = 360.0 / count
    for i in range(count):
        c.rune(rng.choice(runes), r, rot + step * i, step * fill * 0.5, half_h, width)


def compose(c, pal, glow=5.0, glow_gain=1.0, wide_glow=14.0):
    """Stroke masks -> RGBA: white-hot centre line, saturated stroke, soft coloured halo."""
    wide = np.asarray(c.wide.resize((c.size, c.size), Image.LANCZOS), dtype=np.float32) / 255.0
    core = np.asarray(c.core.resize((c.size, c.size), Image.LANCZOS), dtype=np.float32) / 255.0
    scale = c.size / 512.0
    mask = Image.fromarray(np.uint8(np.clip(wide, 0, 1) * 255))
    near = np.asarray(mask.filter(ImageFilter.GaussianBlur(glow * scale)), dtype=np.float32) / 255.0
    far = np.asarray(mask.filter(ImageFilter.GaussianBlur(wide_glow * scale)), dtype=np.float32) / 255.0
    halo = np.clip(near * 0.85 + far * 0.75, 0, 1) * glow_gain
    alpha = np.clip(wide + halo * (1 - wide), 0, 1)
    core_c, mid_c, deep_c = rgb(pal["core"]), rgb(pal["mid"]), rgb(pal["deep"])
    t_halo = np.clip(halo * 1.6, 0, 1)[..., None]
    colour = deep_c + (mid_c - deep_c) * t_halo
    colour = colour + (mid_c - colour) * np.clip(wide, 0, 1)[..., None]
    colour = colour + (core_c - colour) * (np.clip(core, 0, 1) ** 0.8)[..., None]
    return to_image(colour, alpha)


def to_image(colour, alpha):
    a = np.clip(alpha, 0, 1) * 255.0
    a = np.minimum(a, MAX_ALPHA)
    a[a < 10] = 0   # far below the shader's 0.1 cutoff: keep the PNGs small
    out = np.dstack([np.clip(colour, 0, 1) * 255.0, a]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def quantize_png(image, path, max_alpha=MAX_ALPHA):
    """Saves an RGBA image as an 8-bit palette PNG. Used for the many HUD slot frames, where it cuts the
    pack size by about 3.5x. Palette entries are the mean of the pixels they stand for, so alpha stays
    under the cap, and alpha 1 width pins keep an entry of their own."""
    a = np.asarray(image.convert("RGBA")).astype(np.float64)
    pin = a[..., 3] == 1
    idx = np.array(image.convert("RGBA").quantize(colors=254, method=Image.Quantize.FASTOCTREE))
    idx[pin] = 255
    idx[(a[..., 3] == 0) & ~pin] = 254
    pal = np.zeros((256, 4))
    for i in np.unique(idx):
        pal[i] = a[idx == i].mean(axis=0)
    pal[254] = (0, 0, 0, 0)
    pal[255] = (0, 0, 0, 1)
    pal[:, 3] = np.minimum(np.round(pal[:, 3]), max_alpha)
    pal[:254, 3][pal[:254, 3] < 2] = 0
    out = Image.fromarray(idx.astype(np.uint8), "P")
    out.putpalette([int(round(v)) for v in pal[:, :3].reshape(-1)])
    out.save(path, "PNG", optimize=True, transparency=bytes(int(v) for v in pal[:, 3]))


def pin_glyph_widths(image, tile_w=TILE, tile_h=None):
    """Gives every glyph one alpha-1 pixel in its last column.

    The client measures a bitmap glyph up to its last column that is not fully transparent and derives
    the advance from that, so a glyph with an empty right margin would be narrower than its neighbours
    and the rows of a sprite would no longer line up. Alpha 1 is far below the text shader's cutoff.
    """
    tile_h = tile_h or tile_w
    pixels = np.array(image)
    for top in range(0, pixels.shape[0], tile_h):
        for left in range(0, pixels.shape[1], tile_w):
            column = pixels[top:top + tile_h, left + tile_w - 1, 3]
            if not column.any():
                pixels[top, left + tile_w - 1] = (0, 0, 0, 1)
    return Image.fromarray(pixels, "RGBA")


def radial(size):
    ax = (np.arange(size, dtype=np.float32) + 0.5) / size * 2 - 1
    x, y = np.meshgrid(ax, -ax)
    return x, y, np.sqrt(x * x + y * y)


def white(size, alpha):
    return to_image(np.ones((size, size, 3), dtype=np.float32), alpha)


# --------------------------------------------------------------------------------------------------
# Magic circles. Three sprites per element with disjoint radii so translucent layers never overlap:
#   outer  r 0.70 .. 0.94   boundary rings + rune band
#   inner  r 0.00 .. 0.66   the element's figure
#   core   separate small emblem, drawn on its own sheet
# --------------------------------------------------------------------------------------------------

def outer_fire(c):
    c.circle(0.93, 4.5)
    c.circle(0.865, 2.2)
    c.circle(0.72, 3.0)
    rune_band(c, 11, 24, 0.793, 0.042, 2.4)
    for i in range(12):   # flame teeth pointing outwards between the two boundary rings
        a = 30.0 * i + 15
        c.line([c.polar(0.865, a - 5), c.polar(0.928, a), c.polar(0.865, a + 5)], 2.2)
    for i in range(12):
        c.dot(*c.polar(0.72, 30.0 * i), 4.2)


def inner_fire(c):
    c.star(8, 3, 0.64, 22.5, 3.0)
    c.polygon(3, 0.50, 90, 3.4)
    c.polygon(3, 0.50, -90, 2.4)
    c.circle(0.30, 2.6)
    c.ticks(16, 0.30, 0.37, 2.2, 11.25)
    for i in range(8):
        c.dot(*c.polar(0.64, 22.5 + 45.0 * i), 4.6)


def core_fire(c):
    c.polygon(3, 0.62, 90, 9.0)
    c.circle(0.80, 6.0)
    # a simple flame: two mirrored curves meeting at the tip
    left = [(-0.20 * math.sin(math.pi * t) - 0.04, -0.22 + 0.62 * t) for t in np.linspace(0, 1, 16)]
    right = [(0.20 * math.sin(math.pi * t) + 0.04, -0.22 + 0.62 * t) for t in np.linspace(0, 1, 16)]
    c.fill(left + right[::-1], core=True)


def outer_frost(c):
    c.circle(0.93, 3.6)
    c.polygon(6, 0.93, 0, 2.6)
    c.polygon(6, 0.93, 30, 2.6)
    c.circle(0.71, 3.0)
    rune_band(c, 23, 18, 0.775, 0.040, 2.4, rot=10)
    for i in range(6):   # crystal spikes on the hexagon corners
        a = 60.0 * i
        c.line([c.polar(0.80, a - 3.2), c.polar(0.925, a), c.polar(0.80, a + 3.2)], 2.2, closed=True)


def inner_frost(c):
    c.star(6, 2, 0.64, 30, 3.2)
    c.polygon(6, 0.37, 0, 2.6)
    for i in range(6):   # snowflake arms with two pairs of barbs
        a = 60.0 * i
        c.line([c.polar(0.06, a), c.polar(0.60, a)], 3.0)
        for r in (0.26, 0.42):
            tip = c.polar(r, a)
            for side in (-1, 1):
                d = math.radians(a + side * 55)
                c.line([tip, (tip[0] + 0.10 * math.cos(d), tip[1] + 0.10 * math.sin(d))], 2.4)
    c.circle(0.12, 2.4)


def core_frost(c):
    for i in range(6):
        a = 60.0 * i + 30
        c.line([(0, 0), c.polar(0.80, a)], 8.0)
        tip = c.polar(0.50, a)
        for side in (-1, 1):
            d = math.radians(a + side * 55)
            c.line([tip, (tip[0] + 0.26 * math.cos(d), tip[1] + 0.26 * math.sin(d))], 6.0)
    c.polygon(6, 0.26, 0, 6.0)


def outer_storm(c):
    for i in range(8):   # broken boundary: lightning never draws a closed ring
        c.arc(0.93, 45.0 * i + 5, 45.0 * i + 37, 4.4)
    for i in range(16):
        c.arc(0.865, 22.5 * i + 3, 22.5 * i + 14, 2.2)
    c.circle(0.71, 2.6)
    rune_band(c, 37, 20, 0.785, 0.042, 2.4, rot=4)
    rng = random.Random(5)
    for i in range(8):   # short zig-zag arcs jumping across the gaps
        a = 45.0 * i + 41
        pts = [c.polar(0.93 + rng.uniform(-0.035, 0.035), a + j * 2.2) for j in range(5)]
        c.line(pts, 2.2)


def inner_storm(c):
    c.star(5, 2, 0.64, 90, 3.2)
    c.polygon(5, 0.64, 90, 2.0)
    c.polygon(5, 0.245, -90, 2.6)
    rng = random.Random(9)
    for i in range(5):   # forked bolts from the centre to the star's inner corners
        a = 72.0 * i - 90
        pts = [(0, 0)]
        for j in range(1, 6):
            pts.append(c.polar(0.245 * j / 5, a + (rng.uniform(-22, 22) if j < 5 else 0)))
        c.line(pts, 2.4)
    for i in range(5):
        c.dot(*c.polar(0.64, 90 + 72.0 * i), 5.0)


def core_storm(c):
    bolt = [(0.18, 0.86), (-0.36, 0.06), (0.02, 0.06), (-0.20, -0.86), (0.40, 0.20), (0.02, 0.20)]
    c.fill(bolt, core=True)
    c.line(bolt, 4.0, closed=True)
    for i in range(4):
        c.arc(0.90, 90.0 * i + 12, 90.0 * i + 78, 6.0)


def outer_void(c):
    c.circle(0.93, 5.2)
    c.circle(0.885, 1.8)
    c.circle(0.705, 2.4)
    rune_band(c, 53, 22, 0.79, 0.046, 2.4, rot=7)
    for i in range(7):   # crescents hooked onto the boundary, all leaning the same way: reads as a swirl
        a = 360.0 * i / 7
        cx, cy = c.polar(0.93, a)
        c.arc(0.075, a + 60, a + 250, 2.4, cx=cx, cy=cy)


def inner_void(c):
    c.star(7, 3, 0.64, 90, 2.8)
    for i in range(7):   # spiral arms falling into the centre
        a0 = 360.0 * i / 7
        pts = [c.polar(0.62 * (1 - t) ** 1.25 + 0.17 * t, a0 + 150 * t) for t in np.linspace(0, 1, 28)]
        c.line(pts, 2.4)
    c.circle(0.17, 3.2)
    c.arc(0.20, 200, 430, 3.0, cx=0.045, cy=0.0)   # eclipse: an offset arc hugging the pupil
    c.dot(0, 0, 9.0)


def core_void(c):
    c.circle(0.80, 8.0)
    c.arc(0.66, 205, 425, 9.0, cx=0.16, cy=0.0)
    c.dot(0, 0, 44.0, core=0.4)


def outer_light(c):
    c.circle(0.935, 2.4)
    c.circle(0.895, 4.2)
    c.circle(0.855, 1.8)
    c.circle(0.71, 2.6)
    rune_band(c, 71, 26, 0.783, 0.038, 2.2, rot=2)
    c.ticks(52, 0.90, 0.93, 1.8)
    for i in range(4):   # cardinal beads: the circle has a clear up, a cross
        x, y = c.polar(0.895, 90.0 * i)
        c.circle(0.035, 2.4, cx=x, cy=y)


def inner_light(c):
    c.polygon(4, 0.64, 0, 3.0)
    c.polygon(4, 0.64, 45, 3.0)
    c.circle(0.45, 2.2)
    c.ticks(24, 0.33, 0.45, 2.0, 7.5)
    for i in range(4):   # long cross rays through the whole figure
        c.line([c.polar(0.10, 90.0 * i), c.polar(0.64, 90.0 * i)], 3.2)
    for i in range(4):
        c.line([c.polar(0.14, 45 + 90.0 * i), c.polar(0.33, 45 + 90.0 * i)], 2.2)
    c.circle(0.10, 2.6)
    c.circle(0.22, 2.0)


def core_light(c):
    def spike(length, half, rot):
        return [c.polar(length, rot), c.polar(half, rot + 90), c.polar(length, rot + 180), c.polar(half, rot - 90)]
    c.fill(spike(0.88, 0.11, 90), core=True)
    c.fill(spike(0.88, 0.11, 0), core=True)
    c.fill(spike(0.42, 0.07, 45), core=True)
    c.fill(spike(0.42, 0.07, -45), core=True)
    c.circle(0.56, 5.0)


def outer_earth(c):
    """Heavy and square: a thick boundary, a ring of stone tablets and a bound square of corner blocks."""
    c.circle(0.935, 6.0)
    c.circle(0.875, 2.0)
    c.circle(0.715, 3.4)
    rune_band(c, 97, 16, 0.795, 0.05, 3.0, rot=11.25, fill=0.5)
    for i in range(16):   # tablet edges between the runes, like courses of masonry
        a = 22.5 * i
        c.line([c.polar(0.735, a), c.polar(0.86, a)], 2.6)
    for i in range(4):    # corner keystones on the boundary
        a = 90.0 * i + 45
        x, y = c.polar(0.905, a)
        pts = [c.polar(0.07, a + d) for d in (45, 135, 225, 315)]
        c.line([(x + u, y + v) for u, v in pts], 3.0, closed=True)
        c.fill([(x + u * 0.5, y + v * 0.5) for u, v in pts], core=True)


def inner_earth(c):
    c.polygon(4, 0.64, 45, 3.6)
    c.polygon(4, 0.64, 0, 2.2)
    c.polygon(3, 0.52, 90, 3.0)       # the mountain
    c.polygon(3, 0.52, -90, 1.8)
    c.circle(0.27, 3.0)
    rng = random.Random(41)
    for i in range(6):                # cracks running out from the centre
        a = 60.0 * i + 30 + rng.uniform(-8, 8)
        pts = [c.polar(0.27, a)]
        for j in range(1, 4):
            pts.append(c.polar(0.27 + 0.12 * j, a + rng.uniform(-9, 9)))
        c.line(pts, 2.2)
    for i in range(4):
        c.dot(*c.polar(0.64, 45 + 90.0 * i), 6.0)


# ---- per-spell emblems: the centre of the circle and the picture on the skill bar ------------------------

def em_flamma(c):
    c.circle(0.84, 5.0)
    c.fill([(0, 0.9), (0.13, 0.25), (0.06, -0.62), (-0.06, -0.62), (-0.13, 0.25)], core=True)
    for side in (-1, 1):
        pts = [(side * (0.10 + 0.22 * math.sin(math.pi * t)), -0.70 + 0.55 * t) for t in np.linspace(0, 1, 12)]
        c.line(pts, 6.0)


def em_phoenix(c):
    c.fill([(0, 0.62), (0.12, 0.2), (0.05, -0.42), (0, -0.6), (-0.05, -0.42), (-0.12, 0.2)], core=True)
    c.dot(0, 0.7, 14.0)
    for side in (-1, 1):   # raised wings: a fan of three feathers per side
        for k, (tip, base) in enumerate((((0.92, 0.78), 0.32), ((0.86, 0.42), 0.2), ((0.7, 0.1), 0.08))):
            tx, ty = side * tip[0], tip[1]
            c.fill([(side * 0.08, base), (tx, ty), (side * (tip[0] - 0.2), ty - 0.2), (side * 0.08, base - 0.18)], core=k == 0)
    for dx in (-0.2, 0, 0.2):   # tail
        c.line([(0, -0.55), (dx, -0.92)], 5.0)


def em_sol(c):
    c.dot(0, 0, 70.0, core=0.6)
    c.circle(0.5, 5.0)
    for i in range(12):
        a = 30.0 * i
        w = 9 if i % 2 == 0 else 6
        c.fill([c.polar(0.58, a - w), c.polar(0.92 if i % 2 == 0 else 0.78, a), c.polar(0.58, a + w)], core=i % 2 == 0)


def em_frigor(c):
    c.polygon(6, 0.84, 0, 5.0)
    c.star(6, 2, 0.6, 30, 5.0)
    c.fill([(0, -0.62), (0.2, -0.2), (0.07, -0.2), (0.07, 0.4), (-0.07, 0.4), (-0.07, -0.2), (-0.2, -0.2)], core=True)


def em_nivis(c):
    for cx, cy, r in ((0, 0.34, 0.42), (-0.42, -0.36, 0.34), (0.42, -0.36, 0.34)):
        for i in range(6):
            a = 60.0 * i + 90
            c.line([(cx, cy), (cx + r * math.cos(math.radians(a)), cy + r * math.sin(math.radians(a)))], 5.0)
        c.dot(cx, cy, 7.0)


def em_hiems(c):
    c.circle(0.9, 5.0)
    c.star(6, 2, 0.82, 90, 5.0)
    c.fill([c.polar(0.36, 30 + 60 * i) for i in range(6)], core=True)
    c.polygon(6, 0.52, 30, 4.0)


def em_terra(c):
    pts = [(0.05, 0.9), (-0.12, 0.45), (0.1, 0.1), (-0.1, -0.3), (0.08, -0.62), (-0.03, -0.92)]
    c.line(pts, 9.0, core=0.6)
    for x0, h in ((-0.55, 0.55), (-0.32, 0.8), (0.32, 0.75), (0.56, 0.5)):
        c.fill([(x0 - 0.12, -0.75), (x0, -0.75 + h), (x0 + 0.12, -0.75)], core=True)


def em_saxum(c):
    for cx, cy, r, rot in ((0, 0.42, 0.34, 10), (-0.46, -0.36, 0.3, 40), (0.46, -0.36, 0.3, -20)):
        pts = [(cx + r * math.cos(math.radians(rot + 360 * i / 6)) * (1 if i % 2 else 0.8),
                cy + r * math.sin(math.radians(rot + 360 * i / 6)) * (1 if i % 2 else 0.8)) for i in range(6)]
        c.fill(pts)
        c.line(pts, 5.0, closed=True, core=0.7)


def em_mons(c):
    c.fill([(-0.85, -0.55), (-0.32, 0.55), (-0.05, 0.05), (0.25, 0.75), (0.85, -0.55)])
    c.line([(-0.32, 0.55), (-0.2, 0.32), (-0.42, 0.3)], 4.0)
    c.line([(0.25, 0.75), (0.38, 0.45), (0.12, 0.42)], 4.0)
    c.arc(0.95, 200, 340, 6.0)
    c.arc(0.78, 210, 330, 4.0)


def em_terra_motus(c):
    rng = random.Random(3)
    for r, w in ((0.9, 6.0), (0.62, 5.0), (0.34, 4.0)):
        for i in range(6):
            a0 = 60.0 * i + rng.uniform(4, 14)
            c.arc(r, a0, a0 + rng.uniform(32, 46), w)
    c.fill([(-0.16, -0.14), (0, 0.22), (0.16, -0.14)], core=True)


def em_scintilla(c):
    c.fill([(0, 0.62), (0.1, 0.1), (0.62, 0), (0.1, -0.1), (0, -0.62), (-0.1, -0.1), (-0.62, 0), (-0.1, 0.1)], core=True)
    for side in (-1, 1):
        c.line([(side * 0.5, 0.82), (side * 0.72, 0.6), (side * 0.6, 0.55), (side * 0.85, 0.3)], 4.0)


def em_tonitrus(c):
    for cx, r in ((-0.38, 0.28), (0.02, 0.38), (0.42, 0.26)):
        c.arc(r, 0, 180, 6.0, cx=cx, cy=0.32)
    c.line([(-0.68, 0.32), (0.7, 0.32)], 6.0)
    for x in (-0.4, 0.0, 0.4):
        c.line([(x, 0.18), (x - 0.14, -0.22), (x + 0.04, -0.22), (x - 0.1, -0.7)], 5.0, core=0.6)


def em_volturna(c):
    c.dot(0, 0, 40.0, core=0.6)
    for rot in (0, 60, 120):
        pts = [(0.86 * math.cos(t) * math.cos(math.radians(rot)) - 0.32 * math.sin(t) * math.sin(math.radians(rot)),
                0.86 * math.cos(t) * math.sin(math.radians(rot)) + 0.32 * math.sin(t) * math.cos(math.radians(rot)))
               for t in np.linspace(0, 2 * math.pi, 60)]
        c.line(pts, 3.6, closed=True)


def em_umbra(c):
    c.arc(0.7, 60, 300, 9.0)
    c.arc(0.52, 70, 290, 4.0, cx=0.22)
    c.fill([(0.18, 0.2), (0.82, 0), (0.18, -0.2)], core=True)


def em_vinculum(c):
    for i, (cx, cy) in enumerate(((-0.5, 0.5), (-0.17, 0.17), (0.17, -0.17), (0.5, -0.5))):
        rot = 45 if i % 2 == 0 else -45
        pts = [(cx + 0.26 * math.cos(t) * math.cos(math.radians(rot)) - 0.14 * math.sin(t) * math.sin(math.radians(rot)),
                cy + 0.26 * math.cos(t) * math.sin(math.radians(rot)) + 0.14 * math.sin(t) * math.cos(math.radians(rot)))
               for t in np.linspace(0, 2 * math.pi, 40)]
        c.line(pts, 6.0, closed=True)
    c.circle(0.92, 3.0)


def em_abyssus(c):
    pts = [c.polar(0.9 * (1 - t) ** 1.1 + 0.08 * t, 720 * t) for t in np.linspace(0, 1, 80)]
    c.line(pts, 6.0)
    c.dot(0, 0, 26.0, core=0.3)
    c.circle(0.94, 3.0)


def em_sanatio(c):
    w = 0.17
    c.fill([(-w, 0.7), (w, 0.7), (w, w), (0.7, w), (0.7, -w), (w, -w), (w, -0.7), (-w, -0.7), (-w, -w), (-0.7, -w), (-0.7, w), (-w, w)], core=True)
    c.circle(0.88, 5.0)


def em_aegis(c):
    shield = [(0, 0.88), (0.66, 0.62), (0.6, -0.1), (0, -0.9), (-0.6, -0.1), (-0.66, 0.62)]
    c.line(shield, 7.0, closed=True)
    c.line([(0, 0.6), (0, -0.55)], 6.0)
    c.line([(-0.35, 0.22), (0.35, 0.22)], 6.0)


def em_sanctuarium(c):
    c.arc(0.72, 0, 180, 6.0, cy=-0.3)
    for x in (-0.55, -0.18, 0.18, 0.55):
        c.line([(x, -0.62), (x, -0.3 + 0.72 * math.sqrt(max(0, 1 - (x / 0.72) ** 2)) * 0.9)], 4.0)
    c.line([(-0.86, -0.62), (0.86, -0.62)], 6.0)
    c.fill([(-0.07, 0.86), (0.07, 0.86), (0.07, 0.56), (-0.07, 0.56)], core=True)
    c.fill([(-0.2, 0.75), (0.2, 0.75), (0.2, 0.66), (-0.2, 0.66)], core=True)


def em_cineres(c):
    for i, x in enumerate((-0.52, 0, 0.52)):
        tip = 0.55 + 0.25 * (i == 1)
        c.fill([(x - 0.18, -0.47), (x - 0.21, -0.1), (x + 0.04, tip),
                (x + 0.15, 0.1), (x + 0.27, -0.18), (x + 0.11, -0.47)], core=True)
    c.arc(0.86, 205, 335, 5.0)


def em_fornax(c):
    c.star(8, 3, 0.78, 90, 4.0)
    c.polygon(4, 0.89, 0, 6.0)
    c.polygon(4, 0.25, 0, 12.0)
    c.dot(0, 0, 17.0)


def em_gelu(c):
    for i in range(5):
        angle = 50 + 20 * i
        tip = c.polar(0.84, angle)
        base = c.polar(0.36, angle)
        left, right = c.polar(0.57, angle - 6), c.polar(0.57, angle + 6)
        c.fill([tip, left, base, right], core=i % 2 == 0)
    c.arc(0.78, 205, 335, 4.0)
    c.dot(0, -0.16, 13.0)


def em_speculum(c):
    for center, turn in ((-0.36, -1), (0.36, 1)):
        c.line([(center, 0.81), (center + 0.32 * turn, 0.42), (center + 0.29 * turn, -0.43),
                (center, -0.81), (center - 0.19 * turn, 0)], 7.0, closed=True)
        c.line([(center, 0.44), (center + 0.12 * turn, 0), (center, -0.38)], 5.0)
    c.line([(0, -0.86), (0, 0.86)], 3.0)


def em_vallum(c):
    for i, (x, top) in enumerate(((-0.57, 0.28), (0, 0.73), (0.57, 0.41))):
        c.fill([(x - 0.24, -0.55), (x - 0.24, top - 0.15), (x, top),
                (x + 0.23, top - 0.16), (x + 0.23, -0.55)], core=i == 1)
    c.line([(-0.88, -0.65), (0.88, -0.65)], 6.5)


def em_praesidium(c):
    c.polygon(6, 0.88, 30, 6.0)
    c.polygon(6, 0.63, 30, 4.0)
    for i in range(6):
        p = c.polar(0.75, 30 + 60 * i)
        c.dot(*p, 18.0)
    c.line([(-0.33, 0.27), (0, 0.42), (0.33, 0.27), (0.31, -0.12),
            (0, -0.44), (-0.31, -0.12)], 7.0, closed=True)


def em_arcus(c):
    c.line([(-0.89, -0.2), (-0.16, -0.2), (-0.35, 0.18), (0.85, 0.18)], 8.5, core=0.65)
    c.line([(0.53, 0.42), (0.85, 0.18), (0.53, -0.06)], 6.0)
    c.arc(0.78, 46, 152, 3.5)
    c.arc(0.78, 224, 320, 3.5)


def em_fulmen(c):
    for x in (-0.37, 0.37):
        c.line([(x + 0.19, 0.75), (x - 0.18, 0.17), (x + 0.07, 0.17), (x - 0.12, -0.37)], 8.0)
        c.arc(0.26, 165, 355, 5.0, cx=x - 0.08, cy=-0.44)
    c.line([(-0.8, -0.74), (0.8, -0.74)], 4.0)


def em_lacuna(c):
    for i, (x, y) in enumerate(((-0.28, 0.1), (0.32, -0.15))):
        c.line([(x, y + 0.48), (x + 0.36, y), (x, y - 0.48), (x - 0.36, y)], 7.0, closed=True)
        c.dot(x, y, 18.0 - 5 * i)
    c.arc(0.89, 25, 155, 4.0)
    c.arc(0.89, 195, 325, 4.0)


def em_silentium(c):
    for y, r in ((0.28, 0.58), (0.12, 0.4), (-0.14, 0.4), (-0.31, 0.58)):
        c.line([(-r, y), (r, y)], 6.0)
    c.line([(-0.62, -0.63), (0.62, 0.63)], 11.0)
    c.circle(0.88, 4.0)


def em_lumen(c):
    c.fill([(0, 0.86), (0.25, 0.18), (0, -0.24), (-0.25, 0.18)], core=True)
    for x in (-0.48, 0.48):
        c.fill([(x, 0.28), (x + 0.14, 0.0), (x, -0.24), (x - 0.14, 0.0)])
    c.arc(0.66, 196, 344, 6.0)
    c.dot(0, -0.41, 13.0)


def em_lucerna(c):
    c.line([(-0.72, -0.69), (-0.27, 0.08), (-0.21, 0.53)], 7.0)
    c.line([(0.72, -0.69), (0.27, 0.08), (0.21, 0.53)], 7.0)
    c.line([(-0.48, -0.45), (0.48, -0.45)], 4.0)
    c.line([(-0.32, -0.14), (0.32, -0.14)], 4.0)
    c.fill([(0, 0.86), (0.16, 0.54), (0, 0.25), (-0.16, 0.54)], core=True)


CIRCLES = {
    "fire": (outer_fire, inner_fire),
    "frost": (outer_frost, inner_frost),
    "storm": (outer_storm, inner_storm),
    "void": (outer_void, inner_void),
    "light": (outer_light, inner_light),
    "earth": (outer_earth, inner_earth),
}

EMBLEMS = {
    "ignis": core_fire, "flamma": em_flamma, "phoenix": em_phoenix, "sol": em_sol,
    "glacies": core_frost, "frigor": em_frigor, "nivis": em_nivis, "hiems": em_hiems,
    "terra": em_terra, "saxum": em_saxum, "mons": em_mons, "terra_motus": em_terra_motus,
    "scintilla": em_scintilla, "fulgur": core_storm, "tonitrus": em_tonitrus, "volturna": em_volturna,
    "umbra": em_umbra, "nox": core_void, "vinculum": em_vinculum, "abyssus": em_abyssus,
    "sanatio": em_sanatio, "aegis": em_aegis, "sanctuarium": em_sanctuarium, "lux": core_light,
    "cineres": em_cineres, "fornax": em_fornax, "gelu": em_gelu, "speculum": em_speculum,
    "vallum": em_vallum, "praesidium": em_praesidium, "arcus": em_arcus, "fulmen": em_fulmen,
    "lacuna": em_lacuna, "silentium": em_silentium, "lumen": em_lumen, "lucerna": em_lucerna,
}


# --------------------------------------------------------------------------------------------------
# Third-party textures (Kenney Particle Pack, CC0). Converted to white stippled sprites like the rest.
# --------------------------------------------------------------------------------------------------

KENNEY_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "third_party", "kenney-particle-pack")
KENNEY = {"halo_nodes5": "magic_01", "halo_nodes8": "magic_02", "halo_star": "magic_03",
          "swirl": "twirl_02", "scorch": "scorch_01"}


def kenney_hashes():
    """SHA-256 per file from PROVENANCE.md."""
    out = {}
    with open(os.path.join(KENNEY_DIR, "PROVENANCE.md"), encoding="utf-8") as f:
        for line in f:
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if len(cells) == 3 and cells[0].endswith(".png"):
                out[cells[0]] = cells[1]
    return out


def kenney_sprite(file):
    import hashlib
    path = os.path.join(KENNEY_DIR, file + ".png")
    with open(path, "rb") as f:
        digest = hashlib.sha256(f.read()).hexdigest()
    expected = kenney_hashes().get(file + ".png")
    if digest != expected:
        raise SystemExit(f"{path}: SHA-256 {digest} does not match PROVENANCE.md ({expected})")
    src = Image.open(path).convert("RGBA").resize((TILE * 2, TILE * 2), Image.LANCZOS)
    arr = np.asarray(src, dtype=np.float32) / 255.0
    lum = arr[..., :3].max(axis=2)
    density = np.clip(arr[..., 3] * lum, 0, 1)
    density = density / max(density.max(), 1e-6)
    return white(TILE * 2, dither(TILE * 2, np.clip(density * 1.15, 0, 1) ** 1.25, density > 0.62))


# --------------------------------------------------------------------------------------------------
# Shared white sprites. Text colour tints them, so one sheet serves every element.
#
# Text displays write depth and the text shader discards alpha below 0.1, so a smooth alpha gradient
# does two bad things in game: it ends in a visible hard edge, and wherever it is still above 0.1 it
# hides every sprite behind it that happens to be drawn later. These sprites are therefore opaque or
# empty per texel, and softness is drawn as dither density: a stippled falloff that the depth buffer
# sorts correctly from every side.
# --------------------------------------------------------------------------------------------------

SOLID = 0.96


def dither(size, density, solid=None):
    """Alpha mask: `solid` texels are on, the rest are on where density beats an even threshold map."""
    ax = np.arange(size, dtype=np.float64)
    x, y = np.meshgrid(ax, ax)
    # R2 low-discrepancy sequence: evenly spread thresholds without the cross-hatch of a Bayer matrix.
    threshold = np.mod(x * 0.7548776662466927 + y * 0.5698402909980532, 1.0)
    on = density > threshold
    if solid is not None:
        on |= solid
    return on.astype(np.float32) * SOLID


def sprite_glow(strength=1.0):
    _, _, r = radial(TILE)
    return white(TILE, dither(TILE, np.clip(1 - r, 0, 1) ** 1.5 * 0.9 * strength))


def sprite_orb(fade=0.0):
    """A ball of light. `fade` 0..1 thins it out; the frames are swapped in game to dissolve it."""
    _, _, r = radial(TILE)
    core = 0.44 * (1 - fade) ** 1.5
    density = np.clip((0.97 - r) / (0.97 - core + 1e-6), 0, 1) ** 1.4 * (1 - fade) ** 1.2
    return white(TILE, dither(TILE, density, r < core))


def sprite_flare():
    x, y, r = radial(TILE)

    def spike(u, v, sharp):
        return np.clip(1 - np.abs(u), 0, 1) ** 1.8 * np.exp(-(v * sharp) ** 2)

    value = spike(x, y, 20) + spike(y, x, 20)
    d1, d2 = (x + y) / math.sqrt(2), (x - y) / math.sqrt(2)
    value += 0.6 * (spike(d1 / 0.6, d2, 26) + spike(d2 / 0.6, d1, 26))
    value += np.clip(1 - r / 0.34, 0, 1) ** 1.2 * 1.4
    return white(TILE, dither(TILE, np.clip(value / 0.6, 0, 1) ** 1.3, value > 0.6))


def sprite_ring(fade=0.0):
    """A shockwave front with a stippled wake. `fade` 0..1 breaks the front up into dots."""
    size = TILE * 2
    _, _, r = radial(size)
    front = np.abs(r - 0.90) < 0.02 * (1 - 0.4 * fade)
    wake = np.clip((r - 0.55) / 0.35, 0, 1) ** 2.5 * 0.55 * (r < 0.90)
    out = np.clip(1 - (r - 0.92) / 0.06, 0, 1) ** 2 * 0.5 * (r >= 0.90)
    density = (wake + out) * (1 - fade) ** 1.5 + front * (1 - fade)
    return white(size, dither(size, density, front if fade == 0 else None))


def sprite_orbit():
    """A thin unbroken circle with a faint stippled halo: the path of something in orbit."""
    size = TILE * 2
    _, _, r = radial(size)
    line = np.abs(r - 0.90) < 0.016
    halo = np.clip(1 - np.abs(r - 0.90) / 0.07, 0, 1) ** 2 * 0.5
    return white(size, dither(size, halo, line))


def sprite_beam():
    """Constant along its length (vertical), bright core across. Stretched non-uniformly in game."""
    x, _, _ = radial(TILE)
    ax = np.abs(x)
    density = np.clip(1 - (ax - 0.16) / 0.78, 0, 1) ** 2.2 * 0.8
    return white(TILE, dither(TILE, density, ax < 0.16))


def sprite_bolt(seed):
    """A jagged vertical lightning stroke that tiles top to bottom, with two short forks."""
    rng = random.Random(seed)
    c = Canvas(1)
    n = 8
    xs = [0.0] + [rng.uniform(-0.5, 0.5) for _ in range(n - 1)] + [0.0]
    pts = [(xs[i], -1.0 + 2.0 * i / n) for i in range(n + 1)]
    c.line(pts, 40.0, core=0.5)
    for _ in range(2):
        i = rng.randint(2, n - 2)
        x, y = pts[i]
        side = rng.choice((-1, 1))
        fork = [(x, y)]
        for j in range(1, 4):
            fork.append((x + side * 0.15 * j + rng.uniform(-0.05, 0.05), y + 0.12 * j + rng.uniform(-0.04, 0.04)))
        c.line(fork, 18.0, core=0.4)
    return compose(c, dict(core=0xFFFFFF, mid=0xFFFFFF, deep=0xC8D2FF), glow=5.0, glow_gain=0.8, wide_glow=10.0)


def sprite_shard():
    """An ice crystal pointing up: baked frost colours because it needs a light and a dark facet."""
    c = Canvas(1)
    outline = [(0.0, 0.96), (0.20, 0.30), (0.13, -0.80), (0.0, -0.96), (-0.13, -0.80), (-0.20, 0.30)]
    c.fill(outline)
    c.fill([(0.0, 0.96), (0.20, 0.30), (0.13, -0.80), (0.0, -0.96)], core=True)
    c.line(outline, 4.0, closed=True, core=0.6)
    c.line([(0.0, 0.96), (0.0, -0.96)], 3.0, core=1.0)
    return compose(c, PALETTES["frost"], glow=4.0, glow_gain=0.8, wide_glow=9.0)


def sprite_void_orb():
    """Black hole: an opaque dark disc, a thin bright photon ring and a stippled violet corona."""
    _, _, r = radial(TILE)
    disc = r < 0.54
    rim = np.abs(r - 0.57) < 0.035
    corona = np.clip(1 - (r - 0.60) / 0.38, 0, 1) ** 1.8 * 0.85 * (r >= 0.60)
    alpha = dither(TILE, corona, disc | rim)
    pal = PALETTES["void"]
    colour = np.broadcast_to(rgb(pal["mid"]), (TILE, TILE, 3)).copy()
    colour[r > 0.78] = rgb(pal["deep"]) * 1.6
    colour[rim] = rgb(pal["core"])
    colour[disc] = rgb(0x0B0212)
    return to_image(colour, alpha)


def andlist_warnings():
    rose = dict(core=0xFFD5DA, mid=0xF55C73, deep=0x6B183B)
    amber = dict(core=0xFFF2D1, mid=0xFFAD72, deep=0x783535)
    cyan = dict(core=0xDBFBFF, mid=0x59D2E6, deep=0x205470)

    locus = Canvas(2)
    locus.circle(.90, 4.8)
    locus.circle(.78, 1.8)
    locus.ticks(24, .87, .94, 2.6)
    rune_band(locus, 1184, 24, .833, .035, 2.5)
    for i in range(8):
        angle = 45 * i
        locus.line([locus.polar(.925, angle), locus.polar(.854, angle - 3),
                    locus.polar(.802, angle), locus.polar(.854, angle + 3)], 2.8, closed=True)
    locus.polygon(6, .38, 30, 2.6)
    yield "andlist_warning_locus", compose(locus, rose, glow=6, wide_glow=19), TILE

    band = Canvas(2)
    band.circle(.90, 3.4)
    band.circle(.863, 1.3)
    band.ticks(48, .887, .918, 2)
    for i in range(24):
        angle = i * 15
        band.line([band.polar(.887, angle - 3), band.polar(.846, angle), band.polar(.887, angle + 3)], 2.4)
        band.dot(*band.polar(.902, angle), 4.25)
    yield "andlist_warning_band", compose(band, rose, glow=5.6, wide_glow=18), TILE

    lane = Canvas(2)
    for sign in (-1, 1):
        lane.line([(sign * .90, -.95), (sign * .90, .91)], 8.5)
        lane.line([(sign * .79, -.91), (sign * .79, .79)], 3)
        for y in (-.81, -.59, -.37, -.15, .07, .29, .51, .73):
            lane.line([(sign * .90, y - .036), (sign * .61, y + .018)], 3.2)
    lane.line([(-.90, .80), (-.9, .9), (.9, .9), (.9, .8)], 7)
    for y in (-.69, -.33, .03, .39, .66):
        lane.line([(-.43, y - .064), (0, y + .055), (.43, y - .064)], 7.2)
        lane.line([(-.23, y - .087), (0, y - .018), (.23, y - .087)], 3.8)
    yield "andlist_warning_lane", compose(lane, rose, glow=6.5, wide_glow=21), TILE

    rail = Canvas(1)
    rail.line([(-.96, 0), (.96, 0)], 7.8)
    for x in (-.88, -.64, -.4, -.16, .08, .32, .56, .8):
        rail.line([(x - .045, -.42), (x + .045, .42)], 3.8)
        rail.dot(x, 0, 4.2)
    yield "andlist_warning_rail", compose(rail, rose, glow=6.5, wide_glow=22), TILE
    yield "andlist_warning_gap", compose(rail, cyan, glow=5, wide_glow=17), TILE

    outward, returning = Canvas(2), Canvas(2)
    for sign in (-1, 1):
        for begin, end, shape in ((0, 20, outward), (20, 40, returning)):
            def sample(step):
                t = step / 40
                f = 22 * math.sin(math.pi * t)
                s = sign * (11 * math.sin(math.pi * t) + 6 * math.sin(2 * math.pi * t))
                return s / 18, (f - 11) / 13
            shape.line([sample(i / 4) for i in range(4 * begin, 4 * end + 1)], 4.2 if shape is outward else 3)
            for i in range(begin + 4, end, 4):
                x, y = sample(i)
                dx, dy = sample(i + .3)
                angle = math.atan2(dy - y, dx - x)
                shape.line([(x - .045 * math.cos(angle + .63), y - .045 * math.sin(angle + .63)), (x, y),
                            (x - .045 * math.cos(angle - .63), y - .045 * math.sin(angle - .63))], 3.6)
    yield "andlist_warning_blades_out", compose(outward, rose, glow=5.7, wide_glow=18), TILE
    yield "andlist_warning_blades_back", compose(returning, amber, glow=5.7, wide_glow=18), TILE

    cross = Canvas(2)
    width = .9 * 3.25 / 35
    end = math.sqrt(.9 ** 2 - width ** 2)
    for swap in (False, True):
        def point(x, y):
            return (y, x) if swap else (x, y)

        cross.dw.polygon([cross.p(*point(x, y)) for x, y in ((-end, -width), (end, -width),
                         (end, width), (-end, width))], fill=31)
        for side in (-1, 1):
            cross.line([point(-end, side * width), point(end, side * width)], 3.2)
            cross.line([point(side * end, -width), point(side * end, width)], 4.1)
            for step in (.2, .33, .46, .59, .72, .84):
                x = step * side
                cross.line([point(x - .035, width * .59), point(x, 0), point(x - .035, -width * .59)], 2.8)
                cross.dot(*point(x, 0), 4)
    cross.polygon(4, .077, 0, 2.9)
    yield "andlist_warning_cross", compose(cross, rose, glow=6, wide_glow=19), TILE

    fractures = Canvas(2)
    inner = .9 * 4.5 / 35
    for start in (0, 90, 180, 270):
        # Zero is the sprite's top. This matches the local forward axis of the floor frame.
        def arc(radius, deg):
            return fractures.polar(radius, 90 - deg)

        edge = [arc(.9, start + i * 45 / 24) for i in range(25)]
        lip = [arc(inner, start + i * 45 / 24) for i in reversed(range(25))]
        fractures.dw.polygon([fractures.p(*p) for p in edge + lip], fill=48)
        fractures.line(edge + lip, 3.4, closed=True)
        for radius in (.28, .48, .68, .83):
            fractures.line([arc(radius - .038, start + 13), arc(radius, start + 22.5),
                            arc(radius - .038, start + 32)], 3.3)
            fractures.dot(*arc(radius, start + 22.5), 4.2)
        for i in range(1, 8):
            a = start + i * 45 / 8
            fractures.line([arc(.855, a), arc(.925, a)], 2.5)
    yield "andlist_warning_fracture", compose(fractures, rose, glow=5.4, wide_glow=16), TILE


def build():
    """[(name, image, tile)]: each image is a grid of square tile x tile px glyphs."""
    sprites = []
    emblems = {}
    for element, (outer, inner) in CIRCLES.items():
        pal = PALETTES[element]
        for part, draw in (("outer", outer), ("inner", inner)):
            c = Canvas(2)
            draw(c)
            sprites.append((f"circle_{element}_{part}", compose(c, pal), TILE))
    for spell, element, _, _ in SPELLS:
        c = Canvas(1)
        EMBLEMS[spell](c)
        image = compose(c, PALETTES[element], glow=6.0, wide_glow=20.0)
        sprites.append((f"emblem_{spell}", image, TILE))
        emblems[spell] = image
    for name, file in KENNEY.items():
        sprites.append((name, kenney_sprite(file), TILE))
    shared = [
        ("glow", sprite_glow()),
        ("orb", sprite_orb()),
        ("orb_fade1", sprite_orb(0.35)),
        ("orb_fade2", sprite_orb(0.62)),
        ("orb_fade3", sprite_orb(0.82)),
        ("flare", sprite_flare()),
        ("ring", sprite_ring()),
        ("ring_fade1", sprite_ring(0.45)),
        ("ring_fade2", sprite_ring(0.75)),
        ("orbit", sprite_orbit()),
        ("beam", sprite_beam()),
        ("bolt_a", sprite_bolt(3)),
        ("bolt_b", sprite_bolt(17)),
        ("bolt_c", sprite_bolt(29)),
        ("shard", sprite_shard()),
        ("void_orb", sprite_void_orb()),
    ]
    sprites += [(name, image, TILE) for name, image in shared]
    sprites += hud_art.build(PALETTES, emblems, SPELLS)
    sprites += list(andlist_warnings())
    return sprites


ITEM_TEX_DIR = os.path.join(ROOT, "src/main/resources/assets", NAMESPACE, "textures/item/skill")
ITEM_MODEL_DIR = os.path.join(ROOT, "src/main/resources/assets", NAMESPACE, "models/item/skill")
ITEM_DEF_DIR = os.path.join(ROOT, "src/main/resources/assets", NAMESPACE, "items/skill")


def write_item_icons(slot_icons):
    """Spell icons for the spell book GUI: item model magicalschool:skill/<spell>, drawn from the HUD slot."""
    for directory in (ITEM_TEX_DIR, ITEM_MODEL_DIR, ITEM_DEF_DIR):
        os.makedirs(directory, exist_ok=True)
        for old in os.listdir(directory):
            os.remove(os.path.join(directory, old))
    for spell, image in slot_icons.items():
        image.resize((64, 64), Image.LANCZOS).save(os.path.join(ITEM_TEX_DIR, f"{spell}.png"), optimize=True)
        with open(os.path.join(ITEM_MODEL_DIR, f"{spell}.json"), "w", encoding="utf-8") as f:
            json.dump({"parent": "minecraft:item/generated",
                       "textures": {"layer0": f"{NAMESPACE}:item/skill/{spell}"}}, f, indent=2)
            f.write("\n")
        with open(os.path.join(ITEM_DEF_DIR, f"{spell}.json"), "w", encoding="utf-8") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"{NAMESPACE}:item/skill/{spell}"}}, f, indent=2)
            f.write("\n")


def main():
    os.makedirs(TEX_DIR, exist_ok=True)
    os.makedirs(os.path.dirname(FONT_PATH), exist_ok=True)
    os.makedirs(os.path.dirname(INDEX_PATH), exist_ok=True)
    for old in os.listdir(TEX_DIR):
        if old.endswith(".png"):
            os.remove(os.path.join(TEX_DIR, old))

    providers = [{"type": "space", "advances": {SPACE_BACK: -1, SPACE_PAD: 1}}]
    index = {}
    codepoint = 0xE000
    slot_icons = {}
    for name, image, tile in build():
        if name.startswith("hud_slot_") and name.endswith("_0"):
            slot_icons[name[len("hud_slot_"):-2]] = image
        width, height = image.size
        assert width % tile == 0 and height % tile == 0, name
        cols, rows = width // tile, height // tile
        assert tile <= TILE, name   # the client packs glyphs into 256 px pages
        ink = image.info.get("ink")
        image = pin_glyph_widths(image, tile)
        alpha = np.asarray(image)[..., 3]
        assert alpha.max() <= MAX_ALPHA, name
        if name.startswith("hud_slot_"):
            quantize_png(image, os.path.join(TEX_DIR, f"{name}.png"))
        else:
            image.save(os.path.join(TEX_DIR, f"{name}.png"), optimize=True)
        chars, text_lines = [], []
        for _ in range(rows):
            row = "".join(chr(codepoint + i) for i in range(cols))
            codepoint += cols
            chars.append(row)
            text_lines.append(SPACE_BACK.join(row) + SPACE_PAD)
        providers.append({
            "type": "bitmap",
            "file": f"{NAMESPACE}:font/vfx/{name}.png",
            "ascent": 8 - 5 * rows,
            "height": 10,
            "chars": chars,
        })
        index[name] = {"cols": cols, "rows": rows, "tile": tile, "text": "\n".join(text_lines)}
        if ink is not None:
            # Labels are padded to whole glyphs; this is where their text ends.
            index[name]["ink"] = ink

    # Numbers for countdowns: one glyph per character, laid out by the text renderer.
    numerals = {}
    for set_name, (cell_height, glyphs) in hud_art.numerals().items():
        entry = {}
        for char, image in glyphs:
            file = f"num_{set_name}_{'point' if char == '.' else char}"
            image = pin_glyph_widths(image, image.size[0], cell_height)
            assert np.asarray(image)[..., 3].max() <= MAX_ALPHA, file
            image.save(os.path.join(TEX_DIR, f"{file}.png"), optimize=True)
            providers.append({
                "type": "bitmap",
                "file": f"{NAMESPACE}:font/vfx/{file}.png",
                "ascent": 3,
                "height": 10,
                "chars": [chr(codepoint)],
            })
            entry[char] = {"text": chr(codepoint), "width": image.size[0]}
            codepoint += 1
        numerals[set_name] = {"height": cell_height, "glyphs": entry}

    with open(FONT_PATH, "w", encoding="utf-8") as f:
        json.dump({"providers": providers}, f, ensure_ascii=True, indent=2)
        f.write("\n")
    assert codepoint < 0xF000, "glyphs ran into the space characters at U+F000"
    with open(INDEX_PATH, "w", encoding="utf-8") as f:
        json.dump({"font": f"{NAMESPACE}:vfx", "cooldownFrames": hud_art.COOLDOWN_FRAMES, "sprites": index,
                   "numerals": numerals}, f, ensure_ascii=True, indent=2)
        f.write("\n")
    write_item_icons(slot_icons)
    print(f"{len(index)} sprites, {codepoint - 0xE000} glyphs -> {os.path.relpath(TEX_DIR, ROOT)}")


if __name__ == "__main__":
    sys.exit(main())
