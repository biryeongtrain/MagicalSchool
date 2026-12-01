"""Art for the screen HUD: skill bar slots, cast bar and their labels. Imported by gen_sprites.py.

Every image is drawn at its on-screen size in DisplayHud reference pixels (1920 x 1080), so one texel is
one reference pixel. Translucent HUD layers that overlap can hide each other depending on draw order, so
anything that changes over time and sits on top of something translucent (the cooldown sweep) is baked
into the image below it, and the layers drawn on top (fill, numbers, badges) are opaque.

Labels use Pretendard (SIL Open Font License 1.1). Set MAGICALSCHOOL_HUD_FONTS to the folder with
Pretendard-*.otf; the default is ~/Library/Fonts.
"""
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SS = 4
MAX_ALPHA = 250
COOLDOWN_FRAMES = int(os.environ.get("MAGICALSCHOOL_COOLDOWN_FRAMES", "32"))   # read by SkillBar from the index

SLOT = 96          # slot image, px
SLOT_HALF = 42     # half size of the visible plate
CHAMFER = 14
RING = 112

CAST_W, CAST_H = 640, 40
TRACK_X0, TRACK_X1 = 26, 614   # fill area, px inside the cast bar image
TRACK_Y0, TRACK_Y1 = 13, 27
COMMIT_AT = 0.8                # must match Spells.COMMIT_AT

FONT_DIR = os.environ.get("MAGICALSCHOOL_HUD_FONTS", os.path.expanduser("~/Library/Fonts"))


def font(weight, size):
    path = os.path.join(FONT_DIR, f"Pretendard-{weight}.otf")
    if not os.path.exists(path):
        raise SystemExit(f"Missing {path}: install Pretendard or set MAGICALSCHOOL_HUD_FONTS")
    return ImageFont.truetype(path, size * SS)


def rgbf(hex_value):
    return np.array([(hex_value >> 16) & 255, (hex_value >> 8) & 255, hex_value & 255], dtype=np.float32) / 255.0


# ---- canvas helpers ------------------------------------------------------------------------------------------

class Layer:
    """Premultiplied float RGBA canvas with simple 'over' compositing."""

    def __init__(self, w, h):
        self.w, self.h = w, h
        self.rgb = np.zeros((h, w, 3), dtype=np.float32)
        self.a = np.zeros((h, w), dtype=np.float32)

    def paint(self, colour, alpha):
        """colour: (3,) or (h, w, 3); alpha: (h, w) in 0..1."""
        alpha = np.clip(alpha, 0, 1)
        colour = np.broadcast_to(colour, (self.h, self.w, 3))
        self.rgb = colour * alpha[..., None] + self.rgb * (1 - alpha[..., None])
        self.a = alpha + self.a * (1 - alpha)

    def image(self, binary=False):
        a = self.a.copy()
        rgb = np.where(a[..., None] > 1e-4, self.rgb / np.maximum(a[..., None], 1e-4), 0)
        if binary:
            a = (a >= 0.5).astype(np.float32)
        out_a = np.minimum(a * 255.0, MAX_ALPHA)
        out_a[out_a < 10] = 0
        return Image.fromarray(np.dstack([np.clip(rgb, 0, 1) * 255.0, out_a]).astype(np.uint8), "RGBA")


def mask(w, h, draw_fn):
    """Antialiased coverage mask: draw_fn(draw, k) draws at k x supersampling with fill 255."""
    big = Image.new("L", (w * SS, h * SS), 0)
    draw_fn(ImageDraw.Draw(big), SS)
    return np.asarray(big.resize((w, h), Image.LANCZOS), dtype=np.float32) / 255.0


def octagon(cx, cy, half, cut, k):
    pts = [(-half + cut, -half), (half - cut, -half), (half, -half + cut), (half, half - cut),
           (half - cut, half), (-half + cut, half), (-half, half - cut), (-half, -half + cut)]
    return [((cx + x) * k, (cy + y) * k) for x, y in pts]


def oct_mask(size, half, cut):
    c = size / 2
    return mask(size, size, lambda d, k: d.polygon(octagon(c, c, half, cut, k), fill=255))


def blur(a, radius):
    img = Image.fromarray(np.uint8(np.clip(a, 0, 1) * 255))
    return np.asarray(img.filter(ImageFilter.GaussianBlur(radius)), dtype=np.float32) / 255.0


def grid(w, h):
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    return x + 0.5, y + 0.5


def dither(density, seed=0):
    h, w = density.shape
    x, y = grid(w, h)
    threshold = np.mod(x * 0.7548776662466927 + y * 0.5698402909980532 + seed * 0.13, 1.0)
    return (density > threshold).astype(np.float32)


def text_mask(text, weight, size, w, h, x, y_center, reference=None):
    """Coverage of `text` with its left edge at x, centred vertically on y_center.

    `reference` is the text whose box is centred instead, so a "." sits on the digits' baseline.
    """
    f = font(weight, size)
    big = Image.new("L", (w * SS, h * SS), 0)
    d = ImageDraw.Draw(big)
    box = d.textbbox((0, 0), text, font=f)
    ref = d.textbbox((0, 0), reference or text, font=f)
    ty = y_center * SS - (ref[1] + ref[3]) / 2
    d.text((x * SS - box[0], ty), text, font=f, fill=255)
    return np.asarray(big.resize((w, h), Image.LANCZOS), dtype=np.float32) / 255.0


def text_width(text, weight, size):
    f = font(weight, size)
    box = ImageDraw.Draw(Image.new("L", (1, 1))).textbbox((0, 0), text, font=f)
    return (box[2] - box[0]) / SS


def outlined_text(text, weight, size, top, bottom, height, outline=2.0, pad=6):
    """A label: vertical gradient fill, dark outline and a soft drop shadow. Width rounded up to `height`."""
    w = int(math.ceil((text_width(text, weight, size) + pad * 2 + outline * 2) / height) * height)
    fill = text_mask(text, weight, size, w, height, pad, height / 2)
    edge = np.clip(blur(fill, outline * 0.6) * 4, 0, 1)
    edge = np.maximum(edge, fill)
    shadow = blur(np.roll(edge, 2, axis=0), 2.0) * 0.7
    layer = Layer(w, height)
    layer.paint(rgbf(0x000000), shadow)
    layer.paint(rgbf(0x05070A), edge * 0.95)
    _, y = grid(w, height)
    t = np.clip((y - height * 0.25) / (height * 0.5), 0, 1)[..., None]
    layer.paint(rgbf(top) * (1 - t) + rgbf(bottom) * t, fill)
    image = layer.image()
    image.info["ink"] = int(math.ceil(text_width(text, weight, size) + pad + outline))
    return image


# ---- skill bar ---------------------------------------------------------------------------------------------------

def slot_layers(pal, emblem):
    """Returns (plate without overlay, interior mask, emblem-lit colour) pieces for one element."""
    size = SLOT
    outer = oct_mask(size, SLOT_HALF, CHAMFER)
    inner1 = oct_mask(size, SLOT_HALF - 3, CHAMFER - 1.2)
    inner2 = oct_mask(size, SLOT_HALF - 4, CHAMFER - 1.7)
    rim = np.clip(outer - inner1, 0, 1)
    accent = np.clip(inner1 - inner2, 0, 1)
    interior = inner2
    x, y = grid(size, size)
    c = size / 2
    r = np.sqrt((x - c) ** 2 + (y - c) ** 2) / (SLOT_HALF - 4)

    layer = Layer(size, size)
    layer.paint(rgbf(0x000000), blur(np.roll(outer, 2, axis=0), 3.0) * 0.65)

    centre = rgbf(pal["deep"]) * 0.55 + rgbf(pal["mid"]) * 0.12
    edge = rgbf(0x06080C)
    t = np.clip(r, 0, 1)[..., None] ** 1.3
    layer.paint(centre * (1 - t) + edge * t, interior * 0.94)

    glow = blur(np.asarray(emblem.split()[3], dtype=np.float32) / 255.0, 6) * 0.55
    em = np.asarray(emblem, dtype=np.float32) / 255.0
    layer.paint(rgbf(pal["mid"]), glow * interior)
    layer.paint(em[..., :3], em[..., 3] * interior)

    gloss = np.clip(1 - (y - (c - SLOT_HALF)) / (SLOT_HALF * 0.9), 0, 1) ** 2 * 0.10
    layer.paint(rgbf(0xFFFFFF), gloss * interior)

    layer.paint(rgbf(pal["mid"]) * 0.85, accent)
    ty = np.clip((y - (c - SLOT_HALF)) / (SLOT_HALF * 2), 0, 1)[..., None]
    metal = rgbf(0xE9E2CF) * (1 - ty) + rgbf(0x5E584B) * ty
    spec = np.clip(1 - np.abs((x - y) / size), 0, 1)[..., None] ** 6 * 0.25
    layer.paint(np.clip(metal + spec, 0, 1), rim)
    return layer, interior


def cooldown_frame(base, interior, pal, remaining):
    """The plate with the part of the cooldown still to run darkened, swept clockwise from 12 o'clock."""
    layer = Layer(base.w, base.h)
    layer.rgb, layer.a = base.rgb.copy(), base.a.copy()
    if remaining <= 0:
        return layer
    x, y = grid(base.w, base.h)
    c = base.w / 2
    dx, dy = x - c, y - c
    theta = np.mod(np.arctan2(dx, -dy), 2 * math.pi)
    elapsed = 1 - remaining
    dark = (theta >= elapsed * 2 * math.pi).astype(np.float32) * interior
    # Darken and desaturate under the sweep. Premultiplied colour: work on straight colour then re-multiply.
    straight = np.where(layer.a[..., None] > 1e-4, layer.rgb / np.maximum(layer.a[..., None], 1e-4), 0)
    lum = (straight @ np.array([0.30, 0.55, 0.15], dtype=np.float32))[..., None]
    dim = lum * 0.30 + straight * 0.10 + np.array([0.01, 0.015, 0.03], dtype=np.float32)
    straight = straight * (1 - dark[..., None]) + dim * dark[..., None]
    layer.rgb = straight * layer.a[..., None]
    if 0 < elapsed < 1:
        a = elapsed * 2 * math.pi
        ux, uy = math.sin(a), -math.cos(a)
        along = dx * ux + dy * uy
        across = np.abs(dx * uy - dy * ux)
        ray = ((along > 0) & (across < 1.1)).astype(np.float32) * interior
        layer.paint(rgbf(pal["mid"]), blur(ray, 1.6) * 0.8 * interior)
        layer.paint(rgbf(pal["core"]), ray)
    return layer


def lit_frame(base, pal):
    layer = Layer(base.w, base.h)
    straight = np.where(base.a[..., None] > 1e-4, base.rgb / np.maximum(base.a[..., None], 1e-4), 0)
    straight = np.clip(straight * 1.45 + rgbf(pal["mid"]) * 0.25, 0, 1)
    layer.rgb, layer.a = straight * base.a[..., None], base.a.copy()
    return layer


def ring_image(width, gaps=0, glow=True):
    """Highlight around a slot: a crisp outline just outside the plate and a soft outer glow."""
    size = RING
    outline = np.clip(oct_mask(size, SLOT_HALF + 5, CHAMFER + 1.5) - oct_mask(size, SLOT_HALF + 5 - width, CHAMFER + 1.5 - width * 0.4), 0, 1)
    if gaps:
        x, y = grid(size, size)
        theta = np.arctan2(x - size / 2, -(y - size / 2))
        outline = outline * (np.mod(theta * gaps / (2 * math.pi), 1.0) < 0.55)
    layer = Layer(size, size)
    if glow:
        outside = 1 - oct_mask(size, SLOT_HALF + 3, CHAMFER + 1)
        layer.paint(rgbf(0xFFFFFF), blur(outline, 3.5) * 0.85 * outside)
    layer.paint(rgbf(0xFFFFFF), outline)
    return layer.image()


KEY = 28           # skill key badge, px


def key_plate():
    """Badge background: a light metal frame around a dark face, like the slot rim."""
    size = KEY
    plate = mask(size, size, lambda d, k: d.rounded_rectangle((1 * k, 1 * k, 27 * k, 27 * k), radius=6 * k, fill=255))
    inner = mask(size, size, lambda d, k: d.rounded_rectangle((2.4 * k, 2.4 * k, 25.6 * k, 25.6 * k), radius=5 * k, fill=255))
    layer = Layer(size, size)
    layer.paint(rgbf(0x000000), blur(np.roll(plate, 1, axis=0), 1.5) * 0.7)
    _, y = grid(size, size)
    t = np.clip(y / size, 0, 1)[..., None]
    layer.paint(rgbf(0xE9E2CF) * (1 - t) + rgbf(0x7A7262) * t, plate)
    layer.paint(rgbf(0x0B0E14), inner)
    return layer


def key_badge(label):
    """A keyboard key: its letter on the badge."""
    layer = key_plate()
    layer.paint(rgbf(0xF4F0E6), text_mask(label, "Bold", 17, KEY, KEY, (KEY - text_width(label, "Bold", 17)) / 2, 14))
    return layer.image()


def mouse_badge(left):
    """A mouse with the pressed button lit, so left and right click read without text."""
    layer = key_plate()
    x0, y0, x1, y1 = 8.5, 5.0, 19.5, 23.5
    body = mask(KEY, KEY, lambda d, k: d.rounded_rectangle((x0 * k, y0 * k, x1 * k, y1 * k), radius=5.5 * k, fill=255))
    face = mask(KEY, KEY, lambda d, k: d.rounded_rectangle(((x0 + 1.3) * k, (y0 + 1.3) * k, (x1 - 1.3) * k, (y1 - 1.3) * k),
                                                          radius=4.3 * k, fill=255))
    mid = (x0 + x1) / 2
    split_y = 13.0
    x, y = grid(KEY, KEY)
    side = (x < mid) if left else (x >= mid)
    button = face * side * (y < split_y)
    seams = face * ((np.abs(x - mid) < 0.6) * (y < split_y) + (np.abs(y - split_y) < 0.6))
    layer.paint(rgbf(0xF4F0E6), np.clip(body - face, 0, 1))
    layer.paint(rgbf(0xF4D58D), blur(button, 1.2) * 0.6)
    layer.paint(rgbf(0xFFE7A8), button)
    layer.paint(rgbf(0x0B0E14), np.clip(seams, 0, 1) * 0.9)
    return layer.image()


def empty_slot():
    """A key with no spell on it: a bare, dim plate with a faint plus."""
    pal = {"deep": 0x1A1D24, "mid": 0x5C6372, "core": 0xB8BDC8}
    size = SLOT
    x, y = grid(size, size)
    c = size / 2
    plus = ((np.abs(x - c) < 1.6) & (np.abs(y - c) < 11) | (np.abs(y - c) < 1.6) & (np.abs(x - c) < 11)).astype(np.float32)
    emblem = np.zeros((size, size, 4), dtype=np.float32)
    emblem[..., :3] = 0.55
    emblem[..., 3] = plus * 0.55
    base, _ = slot_layers(pal, Image.fromarray((emblem * 255).astype(np.uint8), "RGBA"))
    return base.image()


# ---- cast bar ----------------------------------------------------------------------------------------------------

def cast_back():
    w, h = CAST_W, CAST_H
    layer = Layer(w, h)
    panel = mask(w, h, lambda d, k: d.rounded_rectangle((14 * k, 7 * k, 626 * k, 33 * k), radius=8 * k, fill=255))
    layer.paint(rgbf(0x03050A), blur(panel, 2.0) * 0.62)
    track = mask(w, h, lambda d, k: d.rectangle((24 * k, 11 * k, 616 * k, 29 * k), fill=255))
    hole = mask(w, h, lambda d, k: d.rectangle((TRACK_X0 * k, TRACK_Y0 * k, TRACK_X1 * k, TRACK_Y1 * k), fill=255))
    x, y = grid(w, h)
    ty = np.clip((y - 11) / 18, 0, 1)[..., None]
    layer.paint(rgbf(0xD7CFB9) * (1 - ty) + rgbf(0x544E41) * ty, np.clip(track - hole, 0, 1))
    shade = np.clip(1 - (y - TRACK_Y0) / 4, 0, 1) * 0.5
    layer.paint(rgbf(0x0A0D12), hole * 0.92)
    layer.paint(rgbf(0x000000), hole * shade)
    for cx in (12, 628):
        dia = mask(w, h, lambda d, k, cx=cx: d.polygon([((cx - 8) * k, 20 * k), (cx * k, 12 * k), ((cx + 8) * k, 20 * k), (cx * k, 28 * k)], fill=255))
        dia_in = mask(w, h, lambda d, k, cx=cx: d.polygon([((cx - 5) * k, 20 * k), (cx * k, 15 * k), ((cx + 5) * k, 20 * k), (cx * k, 25 * k)], fill=255))
        layer.paint(rgbf(0x2A2722), dia)
        layer.paint(rgbf(0xE6DDC6) * (1 - ty) + rgbf(0x7A725F) * ty, dia_in)
    notch = TRACK_X0 + COMMIT_AT * (TRACK_X1 - TRACK_X0)
    tick = mask(w, h, lambda d, k: d.rectangle(((notch - 1) * k, 8 * k, (notch + 1) * k, 32 * k), fill=255))
    tri = mask(w, h, lambda d, k: d.polygon([((notch - 5) * k, 1 * k), ((notch + 5) * k, 1 * k), (notch * k, 8 * k)], fill=255))
    layer.paint(rgbf(0x000000), blur(tick, 1.2) * 0.6)
    layer.paint(rgbf(0xF2E6C8), np.maximum(tick, tri))
    return layer.image()


def fill_tile(top, mid, bottom):
    """16 x 16 opaque gradient, stretched to the fill width in game."""
    rows = []
    for y in range(16):
        if y < 2:
            c = rgbf(top)
        elif y < 9:
            c = rgbf(mid)
        else:
            t = (y - 9) / 6
            c = rgbf(mid) * (1 - t) + rgbf(bottom) * t
        rows.append(np.broadcast_to(c, (16, 3)))
    colour = np.stack(rows)
    alpha = np.full((16, 16), MAX_ALPHA, dtype=np.float32)
    return Image.fromarray(np.dstack([colour * 255.0, alpha]).astype(np.uint8), "RGBA")


def spark():
    size = 48
    x, y = grid(size, size)
    c = size / 2
    dx, dy = np.abs(x - c), np.abs(y - c)
    r = np.sqrt(dx * dx + dy * dy)
    core = ((dx < 1.6) & (dy < 15)).astype(np.float32) + (r < 3.2)
    core += ((dy < 1.0) & (dx < 9)).astype(np.float32)
    halo = np.clip(1 - r / 20, 0, 1) ** 1.6 * 0.75
    layer = Layer(size, size)
    layer.paint(rgbf(0xFFFFFF), dither(halo, 3))
    layer.paint(rgbf(0xFFFFFF), np.clip(core, 0, 1))
    return layer.image(binary=True)


# ---- numbers -----------------------------------------------------------------------------------------------------

def numeral(ch, cell_w, cell_h, size):
    fill = text_mask(ch, "ExtraBold", size, cell_w, cell_h, (cell_w - text_width(ch, "ExtraBold", size)) / 2, cell_h / 2,
                     reference="0")
    edge = np.maximum(np.clip(blur(fill, 1.4) * 4, 0, 1), fill)
    layer = Layer(cell_w, cell_h)
    layer.paint(rgbf(0x000000), blur(np.roll(edge, 2, axis=0), 1.5) * 0.6)
    layer.paint(rgbf(0x05070A), edge * 0.95)
    _, y = grid(cell_w, cell_h)
    t = np.clip((y - cell_h * 0.3) / (cell_h * 0.4), 0, 1)[..., None]
    layer.paint(rgbf(0xFFFFFF) * (1 - t) + rgbf(0xE2DCCB) * t, fill)
    return layer.image()


NUMERAL_SETS = {
    # name: (cell height px, digit cell width px, point cell width px, font size px)
    "large": (40, 28, 12, 34),
    "small": (28, 16, 8, 22),
}


def numerals():
    """{set: (cell height, [(char, image)])}"""
    out = {}
    for name, (h, w, pw, size) in NUMERAL_SETS.items():
        glyphs = [(ch, numeral(ch, w, h, size)) for ch in "0123456789"]
        glyphs.append((".", numeral(".", pw, h, size)))
        out[name] = (h, glyphs)
    return out


# ---- everything --------------------------------------------------------------------------------------------------

def build(palettes, emblems, spells):
    """emblems: spell -> RGBA emblem; spells: [(id, element, name, tier)]. Returns [(name, image, tile)]."""
    sprites = []
    for spell, element, name, _ in spells:
        pal = palettes[element]
        emblem = emblems[spell].resize((64, 64), Image.LANCZOS)
        pad = Image.new("RGBA", (SLOT, SLOT), (0, 0, 0, 0))
        pad.paste(emblem, ((SLOT - 64) // 2, (SLOT - 64) // 2))
        base, interior = slot_layers(pal, pad)
        for k in range(COOLDOWN_FRAMES + 1):
            sprites.append((f"hud_slot_{spell}_{k}", cooldown_frame(base, interior, pal, k / COOLDOWN_FRAMES).image(), SLOT))
        sprites.append((f"hud_slot_{spell}_lit", lit_frame(base, pal).image(), SLOT))
        sprites.append((f"hud_name_{spell}", outlined_text(name, "Bold", 24, pal["core"], pal["mid"], 40), 40))
    sprites.append(("hud_ring", ring_image(2.5), RING))
    for i, (width, gaps) in enumerate(((2.5, 0), (2.0, 24), (1.6, 16), (1.2, 10))):
        sprites.append((f"hud_pulse_{i}", ring_image(width, gaps, glow=False), RING))
    sprites.append(("hud_slot_empty", empty_slot(), SLOT))
    sprites.append(("hud_key_lmb", mouse_badge(True), KEY))
    sprites.append(("hud_key_rmb", mouse_badge(False), KEY))
    sprites.append(("hud_key_q", key_badge("Q"), KEY))
    sprites.append(("hud_key_f", key_badge("F"), KEY))
    sprites.append(("hud_cast_back", cast_back(), CAST_H))
    for element, pal in palettes.items():
        sprites.append((f"hud_fill_{element}", fill_tile(pal["core"], pal["mid"], pal["deep"]), 16))
    sprites.append(("hud_fill_white", fill_tile(0xFFFFFF, 0xFFFBEF, 0xD9D2BE), 16))
    sprites.append(("hud_fill_red", fill_tile(0xFF9A8C, 0xE8382B, 0x7A140F), 16))
    sprites.append(("hud_fill_grey", fill_tile(0xD0D0D0, 0x8E8E8E, 0x4A4A4A), 16))
    sprites.append(("hud_spark", spark(), 48))
    sprites.append(("hud_state_interrupted", outlined_text("중단됨", "Bold", 22, 0xFFB0A6, 0xF0402F, 40), 40))
    sprites.append(("hud_state_cancelled", outlined_text("취소됨", "Bold", 22, 0xE6E6E6, 0x9A9A9A, 40), 40))
    sprites.append(("hud_state_channel", outlined_text("유지", "Bold", 22, 0xFFF6DA, 0xE8C66A, 40), 40))
    sprites.append(("hud_hint_cancel", outlined_text("웅크린 채 스킬 키: 취소", "Medium", 16, 0xE8E3D4, 0xB8B2A2, 32, outline=1.6), 32))
    return sprites
