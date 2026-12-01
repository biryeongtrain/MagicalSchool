package kim.biryeong.minigame.magic.ui;

import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/**
 * Per-project rendering configuration.
 *
 * @param namespace   resource namespace that owns {@code items/gui/hud/*.json} (see assets/resources)
 * @param font        font used by every text node
 * @param fontScale   display scale per reference pixel. 2.2 was calibrated for a Noto-based Hangul font whose
 *                    advance is 19 units; recalibrate with a client screenshot when you change the font
 * @param metrics     glyph advances used to clip/wrap text; must describe the same font
 */
public record HudStyle(String namespace, FontDescription font, float fontScale, float minTextPixels, TextMetrics metrics) {
    public static final float DEFAULT_FONT_SCALE = 2.2f;

    /** Advance of one code point in font units (same units as the font's glyph advance). */
    @FunctionalInterface
    public interface TextMetrics {
        int advance(int codePoint);

        /** Rough fallback: narrow Latin, wide everything else. Replace with measured advances for real layouts. */
        static TextMetrics approximate() {
            return cp -> (cp == ' ' ? 4 : cp < 128 || cp == 0x2026 ? 6 : 9) * 19 / 9;
        }
    }

    public static HudStyle of(String namespace, Identifier fontId) {
        return new HudStyle(namespace, new FontDescription.Resource(fontId), DEFAULT_FONT_SCALE, 18f, TextMetrics.approximate());
    }

    Identifier model(String name) { return Identifier.fromNamespaceAndPath(namespace, "gui/hud/" + name); }

    public float width(String text, float pixels) {
        float units = 0;
        for (int cp : text.codePoints().toArray()) units += metrics.advance(cp);
        return units * pixels * fontScale / 40f;
    }

    public String ellipsized(String value, float pixels, float maxWidth) {
        String clean = value == null ? "" : value.replaceAll("[\\p{Cntrl}]|§", " ").strip();
        if (width(clean, pixels) <= maxWidth) return clean;
        float budget = maxWidth / (pixels * fontScale / 40f) - metrics.advance(0x2026);
        StringBuilder out = new StringBuilder();
        for (int cp : clean.codePoints().toArray()) {
            int a = metrics.advance(cp);
            if (a > budget) break;
            out.appendCodePoint(cp); budget -= a;
        }
        return out.toString().stripTrailing() + "\u2026";
    }
}
