package kim.biryeong.minigame.magic.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import org.junit.jupiter.api.Test;

/**
 * The spell book's fonts and tiles: every character the UI can print has a glyph, the measuring that aligns
 * and wraps text agrees with the kerning that is sent, and every tile the screen names exists at a size that
 * keeps the item atlas mip levels. Reads the files; it does not prove how they look in game.
 */
class UiFontTest {
    private static final Path SOURCES = Path.of("src/main/java/kim/biryeong/minigame/magic");
    private static final Path TILES = Path.of("src/main/resources/assets/magicalschool/textures/item/hud/book");
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");

    @Test
    void everyCharacterOfTheUiStringsIsInEveryUiFont() throws IOException {
        // The book prints its own strings, spell names and descriptions, school names and roles, key labels.
        TreeSet<Integer> missing = new TreeSet<>();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(SOURCES)) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        for (Path file : files) {
            Matcher m = LITERAL.matcher(Files.readString(file));
            while (m.find()) {
                m.group(1).codePoints().filter(cp -> cp > ' ' && cp != '\\').forEach(cp -> {
                    for (UiFont font : UiFont.values()) {
                        if (!font.has(cp)) {
                            missing.add(cp);
                        }
                    }
                });
            }
        }
        StringBuilder text = new StringBuilder();
        missing.forEach(text::appendCodePoint);
        assertTrue(missing.isEmpty(), "run tools/vfx/ui_font.py; no glyph for: " + text);
    }

    @Test
    void widthMatchesWhatIsSentWithItsKerning() {
        for (UiFont font : UiFont.values()) {
            String text = "화염 분파 · 적성 50";
            float sum = 0;
            int[] cps = text.codePoints().toArray();
            for (int cp : cps) {
                sum += font.advance(cp);
            }
            float width = font.width(text, 1);
            assertTrue(width < sum, font + ": kerning must tighten the text");
            // The encoded string has one negative-space glyph per kerned pair and nothing else.
            String encoded = font.encode(text);
            assertEquals(text, encoded.codePoints().filter(cp -> cp < 0xE000 || cp > 0xE0FF)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
            assertEquals(2 * font.width(text, 1), font.width(text, 2), 0.001);
        }
    }

    @Test
    void wrapAndFitStayWithinTheirWidth() {
        for (SpellSpec spec : SpellSpec.values()) {
            List<String> lines = UiFont.SMALL.wrap(spec.description, 1, 230, 3);
            assertTrue(!lines.isEmpty() && lines.size() <= 3, spec.path);
            for (String line : lines) {
                assertTrue(UiFont.SMALL.width(line, 1) <= 230, spec.path + ": " + line);
            }
            assertEquals(spec.description.replace(" ", ""), String.join("", lines).replace(" ", ""),
                    spec.path + " lost text when wrapping");
        }
        String fitted = UiFont.BODY.fit("아주 긴 주문 이름이 칸을 넘어가는 경우", 1, 120);
        assertTrue(fitted.endsWith("…") && UiFont.BODY.width(fitted, 1) <= 120, fitted);
    }

    @Test
    void everyTileTheBookDrawsExistsAtAnAtlasFriendlySize() throws IOException {
        List<String> names = new ArrayList<>(List.of("backdrop", "divider", "cursor", "slot_normal", "slot_hover",
                "slot_target", "button_normal", "button_hover"));
        for (String state : new String[]{"normal", "hover", "selected"}) {
            names.add("card_" + state);
            names.add("tab_" + state);
        }
        for (String school : new String[]{"fire", "frost", "earth", "storm", "void", "light"}) {
            names.add("sigil_" + school);
        }
        for (SpellSpec spec : SpellSpec.values()) {
            names.add("emblem_" + spec.path);
        }
        for (String name : names) {
            BufferedImage image = ImageIO.read(TILES.resolve(name + ".png").toFile());
            assertNotNull(image, name);
            assertEquals(0, image.getWidth() % 16, name + " width");
            assertEquals(0, image.getHeight() % 16, name + " height");
            assertTrue(Files.exists(Path.of("src/main/resources/assets/magicalschool/items/gui/hud/book_" + name + ".json")), name);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/magicalschool/models/gui/hud/book_" + name + ".json")), name);
        }
    }
}
