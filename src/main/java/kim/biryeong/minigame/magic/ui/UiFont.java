package kim.biryeong.minigame.magic.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/**
 * The bitmap fonts of the full-screen UI ({@code tools/vfx/ui_font.py}, Pretendard). One font unit is one texel,
 * so at {@link #NATIVE_SCALE} one texel is one DisplayHud reference pixel and the advances below are pixels.
 * Measuring with the same advances as the client is what lets labels be left/right aligned and wrapped.
 */
public enum UiFont {
    TITLE("title"), BODY("body"), SMALL("small");

    /** DisplayHud scale at which one font unit is one reference pixel (a text display draws a unit as 1/40 block). */
    public static final float NATIVE_SCALE = 40f;
    private static final String INDEX_PATH = "/data/magicalschool/ui_fonts.json";
    private static final Map<String, Loaded> FONTS = load();

    /**
     * @param kernBase code point of the first negative-space glyph: kernBase + n moves the pen back n units
     * @param kerns    n per character, put after it when another glyph follows (see ui_font.py)
     */
    private record Loaded(FontDescription font, int cell, int kernBase, Map<Integer, Integer> advances,
                          Map<Integer, Integer> kerns) { }

    private final String key;

    UiFont(String key) {
        this.key = key;
    }

    private Loaded loaded() {
        return FONTS.get(key);
    }

    public FontDescription font() {
        return loaded().font;
    }

    /** Glyph cell height in pixels at scale 1. */
    public int cell() {
        return loaded().cell;
    }

    public boolean has(int codePoint) {
        return loaded().advances.containsKey(codePoint);
    }

    public int advance(int codePoint) {
        Integer advance = loaded().advances.get(codePoint);
        return advance == null ? cell() / 2 : advance;
    }

    /** Width in reference pixels at {@code scale} (1 = native size), including the kerning {@link #encode} adds. */
    public float width(String text, float scale) {
        int[] cps = text.codePoints().toArray();
        int units = 0;
        for (int i = 0; i < cps.length; i++) {
            units += advance(cps[i]) - (i + 1 < cps.length ? kern(cps[i]) : 0);
        }
        return units * scale;
    }

    private int kern(int codePoint) {
        return loaded().kerns.getOrDefault(codePoint, 0);
    }

    /** The string to send: {@code text} with the kerning glyph between every two glyphs. */
    public String encode(String text) {
        int[] cps = text.codePoints().toArray();
        StringBuilder out = new StringBuilder(text.length() * 2);
        for (int i = 0; i < cps.length; i++) {
            out.appendCodePoint(cps[i]);
            int kern = kern(cps[i]);
            if (kern > 0 && i + 1 < cps.length) {
                out.appendCodePoint(loaded().kernBase + kern);
            }
        }
        return out.toString();
    }

    /** {@code text} cut with an ellipsis so it is at most {@code maxWidth} wide. */
    public String fit(String text, float scale, float maxWidth) {
        if (width(text, scale) <= maxWidth) {
            return text;
        }
        float budget = maxWidth / scale - advance('…');
        StringBuilder out = new StringBuilder();
        for (int cp : text.codePoints().toArray()) {
            int a = advance(cp) - kern(cp);
            if (a > budget) {
                break;
            }
            out.appendCodePoint(cp);
            budget -= a;
        }
        return out.toString().stripTrailing() + "…";
    }

    /**
     * Word-wraps {@code text} to lines at most {@code maxWidth} wide; a word longer than a line is broken
     * between characters. At most {@code maxLines} lines, the last one ellipsized when text remains.
     */
    public List<String> wrap(String text, float scale, float maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.strip().split(" +")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width(candidate, scale) <= maxWidth) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            for (int cp : word.codePoints().toArray()) {
                if (!line.isEmpty() && width(line + Character.toString(cp), scale) > maxWidth) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                line.appendCodePoint(cp);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        if (lines.size() > maxLines) {
            List<String> kept = new ArrayList<>(lines.subList(0, maxLines));
            kept.set(maxLines - 1, fit(kept.get(maxLines - 1) + " " + lines.get(maxLines), scale, maxWidth));
            return kept;
        }
        return lines;
    }

    private static Map<String, Loaded> load() {
        try (var stream = UiFont.class.getResourceAsStream(INDEX_PATH)) {
            if (stream == null) {
                throw new IllegalStateException("Missing " + INDEX_PATH + "; run tools/vfx/ui_font.py");
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, Loaded> fonts = new HashMap<>();
            for (var entry : root.getAsJsonObject("fonts").entrySet()) {
                JsonObject font = entry.getValue().getAsJsonObject();
                Map<Integer, Integer> advances = new HashMap<>();
                for (var glyph : font.getAsJsonObject("advances").entrySet()) {
                    advances.put(glyph.getKey().codePointAt(0), glyph.getValue().getAsInt());
                }
                Map<Integer, Integer> kerns = new HashMap<>();
                if (font.has("kerns")) {
                    for (var glyph : font.getAsJsonObject("kerns").entrySet()) {
                        kerns.put(glyph.getKey().codePointAt(0), glyph.getValue().getAsInt());
                    }
                }
                fonts.put(entry.getKey(), new Loaded(new FontDescription.Resource(Identifier.parse(font.get("font").getAsString())),
                        font.get("cell").getAsInt(), font.has("kernBase") ? font.get("kernBase").getAsInt() : 0xE000,
                        Map.copyOf(advances), Map.copyOf(kerns)));
            }
            return Map.copyOf(fonts);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
