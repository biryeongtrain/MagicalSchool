package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import kim.biryeong.minigame.magic.ui.UiFont;
import org.junit.jupiter.api.Test;

/** The spell catalogue: schools, tiers, costs and the casting character of each school. */
class SpellCatalogTest {
    @Test
    void costsFollowTheTier() {
        assertEquals(10, School.cost(1));
        assertEquals(20, School.cost(2));
        assertEquals(35, School.cost(3));
        assertEquals(50, School.cost(4));
        for (SpellSpec spec : SpellSpec.values()) {
            assertEquals(School.cost(spec.tier), spec.cost(), spec.path);
        }
    }

    @Test
    void everySchoolKeepsItsFourOriginalTiersAndAddsTwoPracticeSpells() {
        assertEquals(36, SpellSpec.values().length);
        for (School school : School.values()) {
            var spells = Arrays.stream(SpellSpec.values()).filter(spec -> spec.school == school).toList();
            assertEquals(List.of(1, 2, 3, 4), spells.stream().filter(spec -> !spec.examAndPractice)
                    .map(spec -> spec.tier).toList(), school.id);
            assertEquals(List.of(2, 3), spells.stream().filter(spec -> spec.examAndPractice)
                    .map(spec -> spec.tier).toList(), school.id);
        }
    }

    @Test
    void schoolsCastAtTheirOwnPace() {
        for (SpellSpec spec : SpellSpec.values()) {
            if (spec.school == School.FIRE) {
                assertTrue(spec.castTicks >= 26, "fire casts slowly: " + spec.path);
            }
            if (spec.school == School.STORM) {
                assertTrue(spec.castTicks <= 16, "storm casts quickly: " + spec.path);
            }
        }
        // Higher tiers of a school never cast faster than lower ones within fire, the slow school.
        int last = 0;
        for (SpellSpec spec : SpellSpec.values()) {
            if (spec.school == School.FIRE && !spec.examAndPractice) {
                assertTrue(spec.castTicks > last, spec.path);
                last = spec.castTicks;
            }
        }
    }

    @Test
    void halosGrowWithTheTier() {
        assertEquals(0, SpellSpec.IGNIS.halos());
        assertEquals(0, SpellSpec.FLAMMA.halos());
        assertEquals(1, SpellSpec.PHOENIX.halos());
        assertEquals(2, SpellSpec.SOL.halos());
        for (SpellSpec spec : SpellSpec.values()) {
            for (SpellSpec other : SpellSpec.values()) {
                if (spec.school == other.school && spec.tier < other.tier) {
                    assertTrue(spec.circleSize < other.circleSize, spec.path + " < " + other.path);
                }
            }
        }
    }

    @Test
    void defaultAptitudeHoldsAtLeastTheTierFourSpell() {
        assertTrue(School.DEFAULT_APTITUDE >= School.cost(4));
        assertTrue(School.MAX_APTITUDE >= School.cost(1) + School.cost(2) + School.cost(3));
    }

    @Test
    void newDescriptionsAndNamesFitOnThePackedSpellBookCards() {
        for (SpellSpec spec : SpellSpec.values()) {
            if (spec.examAndPractice) {
                assertEquals(spec.description, String.join(" ", UiFont.SMALL.wrap(spec.description, 1, 230, 3)), spec.path);
                assertEquals(spec.title, UiFont.TITLE.fit(spec.title, 1, 198), spec.path);
            }
        }
    }

    /** gen_sprites.py keeps a copy of the catalogue to draw emblems and icons; they must agree. */
    @Test
    void spriteGeneratorKnowsEverySpell() throws Exception {
        String source = Files.readString(Path.of("tools", "vfx", "gen_sprites.py"));
        Matcher matcher = Pattern.compile("\\(\"([a-z_]+)\",\\s*\"([a-z]+)\",\\s*\"[^\"]+\",\\s*([1-4])\\)").matcher(source);
        List<String> generated = new ArrayList<>();
        while (matcher.find()) {
            generated.add(matcher.group(1) + "/" + matcher.group(2) + "/" + matcher.group(3));
        }
        List<String> expected = new ArrayList<>();
        for (SpellSpec spec : SpellSpec.values()) {
            expected.add(spec.path + "/" + spec.school.id + "/" + spec.tier);
        }
        assertEquals(expected.stream().sorted().toList(), generated.stream().sorted().toList());
    }
}
