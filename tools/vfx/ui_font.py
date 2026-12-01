"""Bitmap text fonts for the full-screen UI (spell book), rasterised from Pretendard (SIL OFL 1.1).

Run by hand (~/.cache/magicalschool-vfx-venv/bin/python tools/vfx/ui_font.py) after changing UI strings. Writes
    assets/magicalschool/font/ui_<name>.json           bitmap providers
    assets/magicalschool/textures/font/ui/<name>_<page>.png
    data/magicalschool/ui_fonts.json                    advances, read by UiFont.java

Each glyph cell is `cell` texels tall and the provider height is the same number of font units, so one
font unit is one texel. A text display at scale 40 (DisplayHud reference px per block / 0.025) then
draws one texel as one reference pixel. ascent = cell / 2 - 2 centres the one-line text on the node,
the same rule the VFX sprites use (8 - 5N for N = 1 at height 10).

The client measures a bitmap glyph up to its last column with any alpha and adds one unit. To keep the
font's own spacing, every glyph gets an alpha-1 pixel at the column where its design advance ends.
Glyphs are white with a dark outline baked in: the text colour multiplies the white fill and leaves the
outline dark, so coloured text stays readable on any background. Alpha is capped at 250 like every
other glyph (minigame-lib's text shader reserves 251..255).

Only characters the Java sources use (plus ASCII and a few symbols) are rasterised; UiFontTest checks
that every character of the UI strings is in the font.
"""
import json
import os
import re

import numpy as np
from fontTools.ttLib import TTFont
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SS = 4
MAX_ALPHA = 250
PAD = 2          # texels left of the glyph origin, room for the outline
COLS, ROWS = 16, 16
EXTRA = "·…—→←▶◀▲▼★☆◆◇■□●○×÷±%°∞❖"
# The client advances a bitmap glyph by its last inked column + 2, and the baked outline reaches past the
# design advance, so plain text runs several texels per glyph looser than the font intends. UiFont.java puts a
# negative space after each glyph: KERN_BASE + n is a space of -n units, n = client advance - design advance
# - 1, so glyph origins step by the design advance plus one texel. "kerns" in the index holds n per character.
KERN_BASE, KERN_MAX = 0xE000, 24

# name: (weight, px size, cell height, outline px)
FONTS = {
    "title": ("Bold", 36, 52, 2.2),
    "body": ("Medium", 22, 34, 1.6),
    "small": ("SemiBold", 17, 28, 1.4),
}


def save_palette(image, path):
    """8-bit palette PNG (decoded as RGBA by the client, like the HUD slot frames). Grey levels x alpha
    fit easily in 254 entries; alpha-1 width pins keep an entry of their own."""
    a = np.asarray(image).astype(np.float64)
    pin = a[..., 3] == 1
    idx = np.array(image.quantize(colors=254, method=Image.Quantize.FASTOCTREE))
    idx[pin] = 255
    idx[(a[..., 3] == 0) & ~pin] = 254
    pal = np.zeros((256, 4))
    for i in np.unique(idx):
        pal[i] = a[idx == i].mean(axis=0)
    pal[254] = (0, 0, 0, 0)
    pal[255] = (0, 0, 0, 1)
    pal[:, 3] = np.minimum(np.round(pal[:, 3]), MAX_ALPHA)
    pal[:254, 3][pal[:254, 3] < 2] = 0
    out = Image.fromarray(idx.astype(np.uint8), "P")
    out.putpalette([int(round(v)) for v in pal[:, :3].reshape(-1)])
    out.save(path, "PNG", optimize=True, transparency=bytes(int(v) for v in pal[:, 3]))


def used_chars(java_root):
    """Every non-ASCII character in a Java string literal, plus printable ASCII and EXTRA."""
    chars = set(chr(c) for c in range(0x21, 0x7F)) | set(EXTRA)
    literal = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
    for base, _, files in os.walk(java_root):
        for name in files:
            if name.endswith(".java"):
                with open(os.path.join(base, name), encoding="utf-8") as f:
                    for match in literal.finditer(f.read()):
                        chars |= {c for c in match.group(1) if ord(c) > 0x7F}
    return chars


def render(font_dir, weight, size, cell, outline, chars):
    path = os.path.join(font_dir, f"Pretendard-{weight}.otf")
    cmap = TTFont(path).getBestCmap()
    font = ImageFont.truetype(path, size * SS)
    chars = sorted(c for c in chars if ord(c) in cmap and not c.isspace())
    # Baseline: centre the Hangul body (bounding box of 한) in the cell.
    _, top, _, bottom = font.getbbox("한", anchor="ls")
    baseline = cell * SS / 2 - (top + bottom) / 2
    widths = {}
    kerns = {}
    cells = []
    max_w = 0
    for c in chars:
        advance = font.getlength(c) / SS
        ink = font.getbbox(c)
        w = int(np.ceil(PAD + max(advance, ink[2] / SS) + outline + 1))
        max_w = max(max_w, w)
        cells.append((c, advance, ink))
    cell_w = max_w
    glyphs = []
    for c, advance, _ in cells:
        big = Image.new("L", (cell_w * SS, cell * SS), 0)
        ImageDraw.Draw(big).text((PAD * SS, baseline), c, font=font, fill=255, anchor="ls")
        fill = np.asarray(big.resize((cell_w, cell), Image.LANCZOS), dtype=np.float32) / 255.0
        grown = big.filter(ImageFilter.MaxFilter(int(outline * SS) * 2 + 1)).filter(ImageFilter.GaussianBlur(SS * 0.6))
        ring = np.asarray(grown.resize((cell_w, cell), Image.LANCZOS), dtype=np.float32) / 255.0
        alpha = np.clip(fill + ring * 0.78 * (1 - fill), 0, 1)
        lum = np.where(alpha > 1e-4, fill / np.maximum(alpha, 1e-4), 0)
        a = np.minimum(alpha * 255, MAX_ALPHA)
        a[a < 6] = 0
        rgba = np.dstack([lum * 255, lum * 255, lum * 255, a]).astype(np.uint8)
        # Design advance: the pixel at column PAD + advance - 1 makes the client's advance PAD + advance.
        pin = int(round(PAD + advance)) - 1
        if not rgba[:, pin:, 3].any():
            rgba[0, pin] = (0, 0, 0, 1)
        last = max(np.nonzero(rgba[..., 3].any(axis=0))[0])
        widths[c] = int(last) + 2   # (int)(0.5 + width) + 1, width = last + 1
        kerns[c] = max(0, min(KERN_MAX, widths[c] - int(round(advance)) - 1))
        glyphs.append((c, Image.fromarray(rgba, "RGBA")))
    space = int(round(font.getlength(" ") / SS))
    return glyphs, widths, kerns, cell_w, space


def build(root, namespace, font_dir):
    java_root = os.path.join(root, "src/main/java")
    tex_dir = os.path.join(root, "src/main/resources/assets", namespace, "textures/font/ui")
    font_json_dir = os.path.join(root, "src/main/resources/assets", namespace, "font")
    index_path = os.path.join(root, "src/main/resources/data", namespace, "ui_fonts.json")
    os.makedirs(tex_dir, exist_ok=True)
    for old in os.listdir(tex_dir):
        os.remove(os.path.join(tex_dir, old))
    chars = used_chars(java_root)
    index = {}
    total = 0
    for name, (weight, size, cell, outline) in FONTS.items():
        glyphs, widths, kerns, cell_w, space = render(font_dir, weight, size, cell, outline, chars)
        gaps = {chr(KERN_BASE + n): -n for n in range(1, KERN_MAX + 1)}
        providers = [{"type": "space", "advances": {" ": space, **gaps}}]
        per_page = COLS * ROWS
        for page in range(0, len(glyphs), per_page):
            chunk = glyphs[page:page + per_page]
            rows = (len(chunk) + COLS - 1) // COLS
            sheet = Image.new("RGBA", (COLS * cell_w, rows * cell), (0, 0, 0, 0))
            lines = []
            for i, (c, image) in enumerate(chunk):
                sheet.paste(image, ((i % COLS) * cell_w, (i // COLS) * cell))
            for r in range(rows):
                row = "".join(c for c, _ in chunk[r * COLS:(r + 1) * COLS])
                lines.append(row + "\u0000" * (COLS - len(row)))
            file = f"{name}_{page // per_page}"
            path = os.path.join(tex_dir, f"{file}.png")
            save_palette(sheet, path)
            total += os.path.getsize(path)
            providers.append({"type": "bitmap", "file": f"{namespace}:font/ui/{file}.png",
                              "height": cell, "ascent": cell // 2 - 2, "chars": lines})
        with open(os.path.join(font_json_dir, f"ui_{name}.json"), "w", encoding="utf-8") as f:
            json.dump({"providers": providers}, f, ensure_ascii=True, indent=1)
            f.write("\n")
        widths[" "] = space
        index[name] = {"font": f"{namespace}:ui_{name}", "cell": cell, "kernBase": KERN_BASE,
                       "advances": widths, "kerns": {c: k for c, k in kerns.items() if k}}
    with open(index_path, "w", encoding="utf-8") as f:
        json.dump({"fonts": index}, f, ensure_ascii=True, separators=(",", ":"))
        f.write("\n")
    print(f"ui fonts: {len(chars)} characters, {total // 1024} KiB of glyph sheets")


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    build(os.path.abspath(os.path.join(here, "..", "..")), "magicalschool",
          os.environ.get("MAGICALSCHOOL_HUD_FONTS", os.path.expanduser("~/Library/Fonts")))
