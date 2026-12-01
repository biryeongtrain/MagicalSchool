"""Panel art for the full-screen spell book (DisplayHud item tiles).

Writes, for every image NAME below,
    assets/magicalschool/textures/item/hud/book/NAME.png
    assets/magicalschool/models/gui/hud/book_NAME.json      flat quad, tint index 0
    assets/magicalschool/items/gui/hud/book_NAME.json       tint = custom_model_data colour 0

Most images are drawn at their displayed size on the 1920 x 1080 DisplayHud canvas. The backdrop and
boss health fill stretch to fit. Sizes are multiples of 16 so the item atlas keeps its mip levels.

Frames are grey: the game tints a tile with a school colour, which multiplies the whole image, so the
white lines take the school colour and the dark grey fill turns into a dark glass of that colour. Sigils,
emblems and the backdrop are already coloured and are drawn with a white tint.

Sigils and emblems are reduced from this project's own VFX sprites (gen_sprites.py output), not from
third-party art.
"""
import json
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from gen_sprites import SPELLS

SS = 4
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
NS = "magicalschool"
ASSETS = os.path.join(ROOT, "src/main/resources/assets", NS)
TEX = os.path.join(ASSETS, "textures/item/hud/book")
VFX = os.path.join(ASSETS, "textures/font/vfx")
SCHOOLS = ["fire", "frost", "earth", "storm", "void", "light"]


# ---- drawing helpers (work at SS x, return float RGBA layers 0..1) ------------------------------------------

class Canvas:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.rgb = np.zeros((h * SS, w * SS, 3))
        self.a = np.zeros((h * SS, w * SS))

    def over(self, value, alpha):
        """Composite a layer: value (grey or RGB, scalar or array) with per-pixel alpha array."""
        alpha = np.clip(alpha, 0, 1)
        value = np.asarray(value, dtype=float)
        if value.ndim < 3:
            value = np.broadcast_to(value[..., None] if value.ndim == 2 else value, self.rgb.shape)
        out_a = alpha + self.a * (1 - alpha)
        safe = np.maximum(out_a, 1e-6)[..., None]
        self.rgb = (value * alpha[..., None] + self.rgb * (self.a * (1 - alpha))[..., None]) / safe
        self.a = out_a

    def image(self):
        big = np.dstack([self.rgb * self.a[..., None], self.a]) * 255
        img = Image.fromarray(np.clip(big, 0, 255).astype(np.uint8), "RGBA")
        small = img.resize((self.w, self.h), Image.BOX)
        arr = np.asarray(small).astype(float)
        a = arr[..., 3:4] / 255
        rgb = np.where(a > 0, arr[..., :3] / np.maximum(a, 1e-6), 0)
        out = np.dstack([rgb, np.minimum(arr[..., 3:4], 250)])
        out[out[..., 3] < 3] = 0
        return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBA")


def mask(w, h, draw):
    m = Image.new("L", (w * SS, h * SS), 0)
    draw(ImageDraw.Draw(m))
    return np.asarray(m, dtype=float) / 255


def chamfer(x0, y0, x1, y1, c, corners="1111"):
    """Polygon of a rectangle with cut corners (tl, tr, br, bl), in 1x units, scaled to SS."""
    tl, tr, br, bl = (c if f == "1" else 0 for f in corners)
    pts = [(x0 + tl, y0), (x1 - tr, y0), (x1, y0 + tr), (x1, y1 - br), (x1 - br, y1), (x0 + bl, y1), (x0, y1 - bl),
           (x0, y0 + tl)]
    return [(x * SS, y * SS) for x, y in pts]


def poly_mask(w, h, pts):
    return mask(w, h, lambda d: d.polygon(pts, fill=255))


def stroke_mask(w, h, pts, width):
    return mask(w, h, lambda d: d.line(pts + [pts[0]], fill=255, width=max(1, int(width * SS)), joint="curve"))


def glow(m, radius, strength):
    img = Image.fromarray((m * 255).astype(np.uint8))
    blurred = np.asarray(img.filter(ImageFilter.GaussianBlur(radius * SS)), dtype=float) / 255
    return np.clip(blurred * strength, 0, 1)


def vgrad(w, h, top, bottom):
    t = np.linspace(0, 1, h * SS)[:, None]
    return np.broadcast_to(top + (bottom - top) * t, (h * SS, w * SS))


def hgrad(w, h, left, right):
    t = np.linspace(0, 1, w * SS)[None, :]
    return np.broadcast_to(left + (right - left) * t, (h * SS, w * SS))


def radial(w, h, cx, cy, r):
    y, x = np.mgrid[0:h * SS, 0:w * SS] / SS
    d = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / r
    return np.clip(1 - d, 0, 1) ** 1.6


def diamond(cx, cy, r):
    return [((cx) * SS, (cy - r) * SS), ((cx + r) * SS, cy * SS), (cx * SS, (cy + r) * SS), ((cx - r) * SS, cy * SS)]


def brackets(w, h, x0, y0, x1, y1, length, width):
    """L-shaped corner brackets just inside a rectangle."""
    def draw(d):
        lw = max(1, int(width * SS))
        for (x, y, sx, sy) in ((x0, y0, 1, 1), (x1, y0, -1, 1), (x1, y1, -1, -1), (x0, y1, 1, -1)):
            d.line([(x * SS, (y + sy * length) * SS), (x * SS, y * SS), ((x + sx * length) * SS, y * SS)],
                   fill=255, width=lw, joint="curve")
    return mask(w, h, draw)


# ---- panels -------------------------------------------------------------------------------------------------

def card(state):
    W, H, M, C = 416, 288, 8, 18
    cv = Canvas(W, H)
    body = chamfer(M, M, W - M, H - M, C)
    inside = poly_mask(W, H, body)
    edge = stroke_mask(W, H, body, 2)
    if state != "normal":
        cv.over(1.0, glow(inside, 5 if state == "hover" else 7, 0.55 if state == "hover" else 0.95) * (1 - inside))
    cv.over(vgrad(W, H, 0.24, 0.12), inside * 0.93)
    cv.over(1.0, radial(W, H, M + 76, M + 100, 96) * inside * 0.12)           # light behind the emblem
    foot = mask(W, H, lambda d: d.rectangle([0, (H - M - 46) * SS, W * SS, H * SS], fill=255)) * inside
    cv.over(0.05, foot * 0.55)
    cv.over(0.42, stroke_mask(W, H, chamfer(M + 6, M + 6, W - M - 6, H - M - 6, C - 4), 1) * 0.8)
    cv.over(0.55, mask(W, H, lambda d: d.line([((M + 16) * SS, (H - M - 46) * SS), ((W - M - 16) * SS, (H - M - 46) * SS)],
                                              fill=255, width=SS)) * 0.8)
    cv.over(0.85, poly_mask(W, H, diamond(W / 2, H - M - 46, 4)))
    level = {"normal": 0.62, "hover": 0.92, "selected": 1.0}[state]
    cv.over(level, edge)
    cv.over(1.0 if state != "normal" else 0.85, brackets(W, H, M + 3, M + 3, W - M - 3, H - M - 3, 30, 3) * inside)
    cv.over(1.0, poly_mask(W, H, diamond(W / 2, M + 1, 6)))
    if state == "selected":
        cv.over(1.0, stroke_mask(W, H, chamfer(M - 4, M - 4, W - M + 4, H - M + 4, C + 2), 1.4) * 0.9)
    return cv.image()


def tab(state):
    W, H, M, C = 368, 112, 6, 14
    cv = Canvas(W, H)
    body = chamfer(M, M, W - M, H - M, C, "1010")
    inside = poly_mask(W, H, body)
    if state != "normal":
        cv.over(1.0, glow(inside, 4, 0.5 if state == "hover" else 0.85) * (1 - inside))
    cv.over(hgrad(W, H, 0.24, 0.10), inside * 0.92)
    if state == "selected":
        cv.over(1.0, radial(W, H, 60, 56, 90) * inside * 0.25)
    bar = mask(W, H, lambda d: d.rectangle([M * SS, (M + C) * SS, (M + 5) * SS, (H - M) * SS], fill=255))
    cv.over(1.0 if state == "selected" else 0.45, bar)
    groove = mask(W, H, lambda d: d.rectangle([112 * SS, 78 * SS, 344 * SS, 88 * SS], fill=255))
    cv.over(0.03, groove * 0.95)
    cv.over(0.38, mask(W, H, lambda d: d.rectangle([112 * SS, 78 * SS, 344 * SS, 88 * SS], outline=255, width=SS)))
    for i in range(1, 10):           # tick every 10 aptitude
        x = 113 + 230 * i / 10
        cv.over(0.30, mask(W, H, lambda d, x=x: d.line([(x * SS, 79 * SS), (x * SS, 87 * SS)], fill=255, width=SS)))
    cv.over({"normal": 0.5, "hover": 0.85, "selected": 1.0}[state], stroke_mask(W, H, body, 1.5))
    return cv.image()


def slot(state):
    W, H, M, C = 400, 128, 6, 14
    cv = Canvas(W, H)
    body = chamfer(M, M, W - M, H - M, C, "0101")
    inside = poly_mask(W, H, body)
    if state != "normal":
        cv.over(1.0, glow(inside, 4.5, 0.5 if state == "hover" else 0.8) * (1 - inside))
    cv.over(hgrad(W, H, 0.20, 0.10), inside * 0.92)
    cap = [(18 * SS, 22 * SS), (102 * SS, 106 * SS)]
    cv.over(0.05, mask(W, H, lambda d: d.rounded_rectangle(cap, radius=10 * SS, fill=255)) * 0.95)
    cv.over(0.16, mask(W, H, lambda d: d.rounded_rectangle([(22 * SS, 24 * SS), (98 * SS, 60 * SS)], radius=8 * SS, fill=255)) * 0.5)
    cv.over(0.60, mask(W, H, lambda d: d.rounded_rectangle(cap, radius=10 * SS, outline=255, width=int(1.5 * SS))))
    cv.over(0.30, mask(W, H, lambda d: d.line([(112 * SS, 30 * SS), (112 * SS, 98 * SS)], fill=255, width=SS)))
    level = {"normal": 0.55, "hover": 0.9, "target": 1.0}[state]
    cv.over(level, stroke_mask(W, H, body, 1.5 if state != "target" else 2.5))
    if state == "target":
        cv.over(1.0, brackets(W, H, M + 3, M + 3, W - M - 3, H - M - 3, 22, 3) * inside)
    return cv.image()


def button(state):
    W, H, M, C = 176, 48, 4, 10
    cv = Canvas(W, H)
    body = chamfer(M, M, W - M, H - M, C, "1010")
    inside = poly_mask(W, H, body)
    if state == "hover":
        cv.over(1.0, glow(inside, 3, 0.6) * (1 - inside))
    cv.over(vgrad(W, H, 0.26 if state == "hover" else 0.20, 0.10), inside * 0.94)
    cv.over(0.95 if state == "hover" else 0.6, stroke_mask(W, H, body, 1.5))
    return cv.image()


def score():
    """Match score plate: a red well, the clock in the middle, a blue well. Grey; tinted gold in game."""
    W, H, M = 704, 96, 6
    cv = Canvas(W, H)
    body = [(M * SS, M * SS), ((W - M) * SS, M * SS), ((W - M) * SS, (H - 30) * SS), ((W - M - 26) * SS, (H - M) * SS),
            ((M + 26) * SS, (H - M) * SS), (M * SS, (H - 30) * SS)]
    inside = poly_mask(W, H, body)
    cv.over(vgrad(W, H, 0.20, 0.07), inside * 0.9)
    for x0 in (24, W - 24 - 196):
        well = mask(W, H, lambda d, x0=x0: d.rectangle([x0 * SS, 16 * SS, (x0 + 196) * SS, (H - 20) * SS], fill=255))
        cv.over(0.03, well * 0.75)
        cv.over(0.40, mask(W, H, lambda d, x0=x0: d.rectangle([x0 * SS, 16 * SS, (x0 + 196) * SS, (H - 20) * SS],
                                                               outline=255, width=SS)) * 0.8)
    cv.over(0.85, stroke_mask(W, H, body, 1.5))
    cv.over(1.0, poly_mask(W, H, diamond(W / 2, M + 1, 6)))
    for dx in (-110, 110):
        cv.over(0.6, poly_mask(W, H, diamond(W / 2 + dx, H / 2 - 4, 3)))
    return cv.image()


def boss_plate():
    W, H = 864, 144
    cv = Canvas(W, H)
    body = chamfer(6, 5, W - 6, H - 5, 21, "0011")
    inside = poly_mask(W, H, body)
    cv.over(0.04, glow(inside, 5, 0.8))
    cv.over(vgrad(W, H, 0.22, 0.07), inside * 0.95)
    cv.over(0.48, radial(W, H, W / 2, 34, 245) * inside * 0.45)
    cv.over(0.82, stroke_mask(W, H, body, 1.5))
    cv.over(0.35, stroke_mask(W, H, chamfer(12, 11, W - 12, H - 11, 16, "0011"), 1))
    cv.over(0.9, poly_mask(W, H, diamond(W / 2, 5, 5)))

    slot = chamfer(36, 63, W - 36, 89, 7)
    cv.over(0.025, poly_mask(W, H, slot) * 0.96)
    cv.over(0.62, stroke_mask(W, H, slot, 1.5))
    for x in (42 + 195, W / 2, W - 42 - 195):
        cv.over(0.65, poly_mask(W, H, diamond(x, 94, 2.5)))
    return cv.image()


def boss_fill():
    W, H = 64, 16
    cv = Canvas(W, H)
    cv.over(vgrad(W, H, 0.95, 0.48), np.ones((H * SS, W * SS)))
    shine = mask(W, H, lambda d: d.rectangle([0, 0, W * SS, 2 * SS], fill=255))
    cv.over(1.0, shine)
    return cv.image()


def feed():
    """Kill feed row: fades in from the left, a bright edge on the right."""
    W, H = 448, 40
    cv = Canvas(W, H)
    x = np.linspace(0, 1, W * SS)[None, :]
    fade = np.broadcast_to(np.clip(x * 1.6, 0, 1) ** 1.4, (H * SS, W * SS))
    cv.over(0.05, fade * 0.82)
    cv.over(1.0, mask(W, H, lambda d: d.rectangle([(W - 4) * SS, 4 * SS, W * SS, (H - 4) * SS], fill=255)) * 0.9)
    line = mask(W, H, lambda d: d.line([(0, (H - 1) * SS), (W * SS, (H - 1) * SS)], fill=255, width=SS))
    cv.over(1.0, line * fade * 0.35)
    return cv.image()


def banner():
    """Centre banner for round results and respawn countdowns: a dark band fading out at both ends."""
    W, H = 1024, 160
    cv = Canvas(W, H)
    x = np.linspace(-1, 1, W * SS)[None, :]
    fade = np.broadcast_to(np.clip(1 - np.abs(x), 0, 1) ** 0.6, (H * SS, W * SS))
    band = mask(W, H, lambda d: d.rectangle([0, 24 * SS, W * SS, (H - 24) * SS], fill=255))
    cv.over(0.04, band * fade * 0.85)
    for y in (24, H - 25):
        line = mask(W, H, lambda d, y=y: d.line([(0, y * SS), (W * SS, y * SS)], fill=255, width=int(1.5 * SS)))
        cv.over(1.0, line * fade * 0.9)
    cv.over(1.0, poly_mask(W, H, diamond(W / 2, 24, 7)))
    cv.over(1.0, poly_mask(W, H, diamond(W / 2, H - 25, 5)))
    return cv.image()


def divider():
    W, H = 864, 16
    cv = Canvas(W, H)
    x = np.linspace(-1, 1, W * SS)[None, :]
    fade = np.clip(1 - np.abs(x), 0, 1) ** 0.7
    line = mask(W, H, lambda d: d.line([(0, 8 * SS), (W * SS, 8 * SS)], fill=255, width=SS))
    cv.over(1.0, line * fade * 0.85)
    cv.over(1.0, poly_mask(W, H, diamond(W / 2, 8, 6)))
    cv.over(0.0, poly_mask(W, H, diamond(W / 2, 8, 3)) * 0.8)
    for dx in (-24, 24):
        cv.over(1.0, poly_mask(W, H, diamond(W / 2 + dx, 8, 2.5)) * 0.8)
    return cv.image()


def backdrop():
    W, H = 480, 272
    cv = Canvas(W, H)
    y, x = np.mgrid[0:H * SS, 0:W * SS] / SS
    d = np.sqrt(((x - W / 2) / (W / 2)) ** 2 + ((y - H / 2) / (H / 2)) ** 2)
    alpha = 0.80 + 0.14 * np.clip(d, 0, 1.2) ** 1.5
    top = np.clip(1 - y / 34, 0, 1) * 0.05
    rgb = np.dstack([np.full_like(d, 0.030), np.full_like(d, 0.038), np.full_like(d, 0.062)])
    rgb[..., 2] += 0.02 * np.clip(1 - d, 0, 1)
    cv.over(rgb, np.clip(alpha + top, 0, 0.97))
    return cv.image()


def cursor():
    W = H = 32
    cv = Canvas(W, H)
    shape = poly_mask(W, H, diamond(16, 16, 9))
    hole = poly_mask(W, H, diamond(16, 16, 6))
    ring = np.clip(shape - hole, 0, 1)
    cv.over(0.0, glow(np.clip(ring + poly_mask(W, H, diamond(16, 16, 2)), 0, 1), 1.2, 1.6) * 0.75)
    cv.over(1.0, ring)
    cv.over(1.0, poly_mask(W, H, diamond(16, 16, 2.2)))
    for (x0, y0, x1, y1) in ((16, 1, 16, 5), (16, 27, 16, 31), (1, 16, 5, 16), (27, 16, 31, 16)):
        cv.over(1.0, mask(W, H, lambda d, p=(x0, y0, x1, y1): d.line([(p[0] * SS, p[1] * SS), (p[2] * SS, p[3] * SS)], fill=255, width=int(1.5 * SS))))
    return cv.image()


def reduce(src, size, thicken):
    img = Image.open(src).convert("RGBA")
    arr = np.asarray(img).astype(float)
    a = arr[..., 3:4] / 255
    if thicken > 1:
        grown = np.asarray(img.split()[3].filter(ImageFilter.MaxFilter(thicken)), dtype=float)[..., None] / 255
        # Spread the colour of the line into the grown edge, at a lower alpha so it reads as a soft rim.
        colour = np.asarray(img.convert("RGB").filter(ImageFilter.MaxFilter(thicken)), dtype=float)
        rgb = np.where(a > 0.05, arr[..., :3], colour)
        a = np.maximum(a, grown * 0.85)
        arr = np.dstack([rgb, a * 255])
    pre = np.dstack([arr[..., :3] * arr[..., 3:4] / 255, arr[..., 3:4]])
    small = Image.fromarray(np.clip(pre, 0, 255).astype(np.uint8), "RGBA").resize((size, size), Image.LANCZOS)
    s = np.asarray(small).astype(float)
    sa = s[..., 3:4] / 255
    rgb = np.where(sa > 0, s[..., :3] / np.maximum(sa, 1e-6), 0)
    alpha = np.clip(s[..., 3:4] * 1.15, 0, 250)
    out = np.dstack([np.clip(rgb, 0, 255), alpha])
    out[out[..., 3] < 4] = 0
    return Image.fromarray(out.astype(np.uint8), "RGBA")


def sigil(school):
    outer = Image.open(os.path.join(VFX, f"circle_{school}_outer.png")).convert("RGBA")
    inner = Image.open(os.path.join(VFX, f"circle_{school}_inner.png")).convert("RGBA")
    both = outer.copy()
    both.alpha_composite(inner)
    path = f"/tmp/ui_sigil_{school}.png"
    both.save(path)
    return reduce(path, 80, 9)


# ---- output ---------------------------------------------------------------------------------------------------

def save(image, name, palette=True):
    path = os.path.join(TEX, f"{name}.png")
    if palette:
        a = np.asarray(image)
        q = image.quantize(colors=255, method=Image.Quantize.FASTOCTREE)
        idx = np.array(q)
        idx[a[..., 3] == 0] = 255
        pal = np.zeros((256, 4))
        for i in np.unique(idx):
            pal[i] = a[idx == i].mean(axis=0)
        pal[255] = 0
        out = Image.fromarray(idx.astype(np.uint8), "P")
        out.putpalette([int(round(v)) for v in pal[:, :3].reshape(-1)])
        out.save(path, "PNG", optimize=True, transparency=bytes(int(round(v)) for v in pal[:, 3]))
    else:
        image.save(path, "PNG", optimize=True)
    model = {"textures": {"layer0": f"{NS}:item/hud/book/{name}"},
             "elements": [{"from": [0, 0, 8], "to": [16, 16, 8], "faces": {
                 f: {"texture": "#layer0", "uv": [0, 0, 16, 16], "tintindex": 0} for f in ("north", "south")}}]}
    item = {"model": {"type": "minecraft:model", "model": f"{NS}:gui/hud/book_{name}",
                      "tints": [{"type": "minecraft:custom_model_data", "index": 0, "default": 16777215}]}}
    for kind, data in (("models", model), ("items", item)):
        out_dir = os.path.join(ASSETS, kind, "gui/hud")
        os.makedirs(out_dir, exist_ok=True)
        with open(os.path.join(out_dir, f"book_{name}.json"), "w") as f:
            json.dump(data, f, indent=1)
            f.write("\n")
    return os.path.getsize(path)


def main():
    os.makedirs(TEX, exist_ok=True)
    total = 0
    # Panels keep smooth gradients, which a 256-colour palette would band: full RGBA.
    for state in ("normal", "hover", "selected"):
        total += save(card(state), f"card_{state}", palette=False)
        total += save(tab(state), f"tab_{state}", palette=False)
    for state in ("normal", "hover", "target"):
        total += save(slot(state), f"slot_{state}", palette=False)
    for state in ("normal", "hover"):
        total += save(button(state), f"button_{state}", palette=False)
    total += save(divider(), "divider")
    total += save(score(), "pvp_score", palette=False)
    total += save(boss_plate(), "boss_plate", palette=False)
    total += save(boss_fill(), "boss_fill", palette=False)
    total += save(feed(), "pvp_feed", palette=False)
    total += save(banner(), "pvp_banner", palette=False)
    total += save(backdrop(), "backdrop", palette=False)
    total += save(cursor(), "cursor")
    for school in SCHOOLS:
        total += save(sigil(school), f"sigil_{school}")
    for spell, _, _, _ in SPELLS:
        total += save(reduce(os.path.join(VFX, f"emblem_{spell}.png"), 112, 3), f"emblem_{spell}")
    print(f"ui art: {total // 1024} KiB")


if __name__ == "__main__":
    main()
