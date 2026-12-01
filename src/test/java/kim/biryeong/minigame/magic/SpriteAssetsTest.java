package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import org.junit.jupiter.api.Test;

/**
 * Checks the generated sprite sheets against what the client and minigame-lib's text shader require.
 * Reads the files directly; it does not prove how they look in game.
 */
class SpriteAssetsTest {
    private static final String[] ELEMENTS = {"fire", "frost", "earth", "storm", "void", "light"};
    private static final String[] SHARED = {"glow", "orb", "orb_fade1", "orb_fade2", "orb_fade3", "flare", "ring", "ring_fade1", "ring_fade2", "orbit", "beam", "bolt_a", "bolt_b", "bolt_c", "shard", "void_orb"};

    private static JsonObject json(String path) throws Exception {
        try (var stream = SpriteAssetsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void everySpriteTheCodeUsesIsInTheIndex() throws Exception {
        JsonObject sprites = json("/data/magicalschool/vfx_sprites.json").getAsJsonObject("sprites");
        for (String element : ELEMENTS) {
            for (String part : new String[]{"outer", "inner"}) {
                assertTrue(sprites.has("circle_" + element + "_" + part), element + " " + part);
            }
        }
        // Every spell has its own emblem in the middle of the circle; tiers 3 and 4 add halos around it.
        for (SpellSpec spec : SpellSpec.values()) {
            assertTrue(sprites.has("emblem_" + spec.path), spec.path);
        }
        for (String halo : new String[]{"halo_nodes8", "halo_nodes5", "halo_star"}) {
            assertTrue(sprites.has(halo), halo);
        }
        for (String name : SHARED) {
            assertTrue(sprites.has(name), name);
        }
    }

    @Test
    void indexTextOnlyUsesGlyphsTheFontDefines() throws Exception {
        JsonObject index = json("/data/magicalschool/vfx_sprites.json");
        assertEquals("magicalschool:vfx", index.get("font").getAsString());
        JsonObject font = json("/assets/magicalschool/font/vfx.json");

        Set<Integer> defined = new HashSet<>();
        Map<String, Integer> gridByFile = new HashMap<>();
        for (var element : font.getAsJsonArray("providers")) {
            JsonObject provider = element.getAsJsonObject();
            if (provider.get("type").getAsString().equals("space")) {
                provider.getAsJsonObject("advances").keySet().forEach(key -> defined.add(key.codePointAt(0)));
                continue;
            }
            var rows = provider.getAsJsonArray("chars");
            int cols = rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
            for (var row : rows) {
                assertEquals(cols, row.getAsString().codePointCount(0, row.getAsString().length()), "rectangular grid");
                row.getAsString().codePoints().forEach(codePoint -> assertTrue(defined.add(codePoint), "glyph defined twice"));
            }
            // A glyph of height 10 is one text display line. The display's first line starts 10N - 1 units
            // above the entity and a glyph starts 7 - ascent below its line, so 8 - 5N centres the grid.
            assertEquals(10, provider.get("height").getAsInt());
            assertEquals(8 - 5 * rows.size(), provider.get("ascent").getAsInt());
            gridByFile.put(provider.get("file").getAsString(), rows.size());
        }

        for (var entry : index.getAsJsonObject("sprites").entrySet()) {
            JsonObject sprite = entry.getValue().getAsJsonObject();
            int rows = sprite.get("rows").getAsInt();
            String text = sprite.get("text").getAsString();
            assertEquals(rows, text.split("\n").length, entry.getKey());
            text.codePoints().filter(codePoint -> codePoint != '\n')
                    .forEach(codePoint -> assertTrue(defined.contains(codePoint), entry.getKey()));
            assertEquals(rows, gridByFile.get("magicalschool:font/vfx/" + entry.getKey() + ".png"), entry.getKey());
        }
    }

    @Test
    void texturesFitFontPagesAndStayClearOfShaderMarkers() throws Exception {
        for (var entry : json("/data/magicalschool/vfx_sprites.json").getAsJsonObject("sprites").entrySet()) {
            JsonObject sprite = entry.getValue().getAsJsonObject();
            int cols = sprite.get("cols").getAsInt();
            int rows = sprite.get("rows").getAsInt();
            int tile = sprite.get("tile").getAsInt();
            String path = "/assets/magicalschool/textures/font/vfx/" + entry.getKey() + ".png";
            try (var stream = getClass().getResourceAsStream(path)) {
                assertNotNull(stream, path);
                BufferedImage image = ImageIO.read(stream);
                // The client packs glyphs into 256 px pages; a larger glyph cannot be stitched.
                assertTrue(tile <= 256, path);
                assertEquals(cols * tile, image.getWidth(), path);
                assertEquals(rows * tile, image.getHeight(), path);
                int maxAlpha = 0;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        maxAlpha = Math.max(maxAlpha, image.getRGB(x, y) >>> 24);
                    }
                }
                // The client sizes a glyph by its last column with any alpha. Every glyph must reach its
                // right edge, or the rows of a sprite get different widths and shift against each other.
                for (int tileY = 0; tileY < rows; tileY++) {
                    for (int tileX = 0; tileX < cols; tileX++) {
                        boolean reachesEdge = false;
                        for (int y = 0; y < tile && !reachesEdge; y++) {
                            reachesEdge = image.getRGB(tileX * tile + tile - 1, tileY * tile + y) >>> 24 != 0;
                        }
                        assertTrue(reachesEdge, path + " glyph " + tileX + "," + tileY + " has an empty last column");
                    }
                }
                // minigame-lib's text shader reads alpha 251..253 as effect markers and 255 as map data.
                assertTrue(maxAlpha <= 250, path + " has alpha " + maxAlpha);
                assertTrue(maxAlpha >= 120, path + " is nearly invisible");
            }
        }
    }
}
