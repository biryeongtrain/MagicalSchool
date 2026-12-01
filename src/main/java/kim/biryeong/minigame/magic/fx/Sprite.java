package kim.biryeong.minigame.magic.fx;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * An image from the VFX font. {@code tools/vfx/gen_sprites.py} cuts every image into a grid of square
 * glyphs of {@code tile} px and writes the text that shows them as one picture; a text display with that
 * text is a sprite.
 *
 * @param cols glyphs per line
 * @param rows lines
 * @param tile edge length of one glyph in texels
 * @param ink  for labels, texels from the left edge to the end of the text; otherwise the full width
 */
public record Sprite(String name, int cols, int rows, int tile, int ink, String text) {
    public static final String INDEX_PATH = "/data/magicalschool/vfx_sprites.json";
    /** Advance -1: placed between characters so they touch. */
    static final String SPACE_BACK = "\uf000";
    /** Advance +1: closes a line so its glyphs are centred, like the sprite lines. */
    static final String SPACE_PAD = "\uf001";

    private static final Index INDEX = load();

    private record Index(FontDescription font, Map<String, Sprite> sprites, Map<String, Numerals> numerals, int cooldownFrames) {
    }

    /** Frames of the cooldown sweep baked per spell ({@code hud_slot_<spell>_1..N}); 0 is the ready plate. */
    public static int cooldownFrames() {
        return INDEX.cooldownFrames;
    }

    public static Sprite get(String name) {
        Sprite sprite = INDEX.sprites.get(name);
        if (sprite == null) {
            throw new IllegalArgumentException("Unknown VFX sprite: " + name);
        }
        return sprite;
    }

    public static Map<String, Sprite> all() {
        return INDEX.sprites;
    }

    /** Width in blocks of this sprite in a text display with scale 1. One glyph is a quarter block. */
    public float width() {
        return 0.25f * cols;
    }

    /** Height in blocks in a text display with scale 1. */
    public float height() {
        return 0.25f * rows;
    }

    /** Edge length of a square sprite, see {@link #width()}. */
    public float unitSize() {
        return width();
    }

    public int pixelWidth() {
        return cols * tile;
    }

    public int pixelHeight() {
        return rows * tile;
    }

    /** White keeps the colours painted in the texture; any other colour multiplies them. */
    public Component component(int rgb) {
        return Component.literal(text).setStyle(Style.EMPTY.withFont(INDEX.font).withColor(rgb));
    }

    public static Numerals numerals(String set) {
        Numerals numerals = INDEX.numerals.get(set);
        if (numerals == null) {
            throw new IllegalArgumentException("Unknown numeral set: " + set);
        }
        return numerals;
    }

    /**
     * Digits and a decimal point drawn in the VFX font. One line of {@code height} texels; every glyph is
     * centred on the text display like a one-line sprite.
     */
    public record Numerals(int height, Map<Character, String> glyphs, Map<Character, Integer> widths) {
        /** Width in texels of {@code text} as the client lays it out. */
        public int pixelWidth(String text) {
            int width = 0;
            for (int i = 0; i < text.length(); i++) {
                width += widths.getOrDefault(text.charAt(i), 0);
            }
            return width;
        }

        public Component component(String text, int rgb) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                String glyph = glyphs.get(text.charAt(i));
                if (glyph == null) {
                    throw new IllegalArgumentException("No numeral glyph for '" + text.charAt(i) + "'");
                }
                if (i > 0) {
                    out.append(SPACE_BACK);
                }
                out.append(glyph);
            }
            out.append(SPACE_PAD);
            return Component.literal(out.toString()).setStyle(Style.EMPTY.withFont(INDEX.font).withColor(rgb));
        }
    }

    private static Index load() {
        try (var stream = Sprite.class.getResourceAsStream(INDEX_PATH)) {
            if (stream == null) {
                throw new IllegalStateException("Missing " + INDEX_PATH + "; run tools/vfx/gen_sprites.py");
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var font = new FontDescription.Resource(Identifier.parse(root.get("font").getAsString()));
            Map<String, Sprite> sprites = new HashMap<>();
            for (var entry : root.getAsJsonObject("sprites").entrySet()) {
                JsonObject value = entry.getValue().getAsJsonObject();
                int cols = value.get("cols").getAsInt();
                int tile = value.get("tile").getAsInt();
                int ink = value.has("ink") ? value.get("ink").getAsInt() : cols * tile;
                sprites.put(entry.getKey(), new Sprite(entry.getKey(), cols, value.get("rows").getAsInt(), tile, ink,
                        value.get("text").getAsString()));
            }
            Map<String, Numerals> numerals = new HashMap<>();
            if (root.has("numerals")) {
                for (var entry : root.getAsJsonObject("numerals").entrySet()) {
                    JsonObject set = entry.getValue().getAsJsonObject();
                    Map<Character, String> glyphs = new HashMap<>();
                    Map<Character, Integer> widths = new HashMap<>();
                    for (var glyph : set.getAsJsonObject("glyphs").entrySet()) {
                        char c = glyph.getKey().charAt(0);
                        glyphs.put(c, glyph.getValue().getAsJsonObject().get("text").getAsString());
                        widths.put(c, glyph.getValue().getAsJsonObject().get("width").getAsInt());
                    }
                    numerals.put(entry.getKey(), new Numerals(set.get("height").getAsInt(), Map.copyOf(glyphs), Map.copyOf(widths)));
                }
            }
            int frames = root.has("cooldownFrames") ? root.get("cooldownFrames").getAsInt() : 32;
            return new Index(font, Map.copyOf(sprites), Map.copyOf(numerals), frames);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
