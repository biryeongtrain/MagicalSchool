package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.ui.UiFont;
import org.junit.jupiter.api.Test;

class PicksTest {
    @Test
    void newBoonsHaveThreeRanksAndCompleteCardText() {
        Map<Boon, float[]> expected = Map.ofEntries(
                Map.entry(Boon.LEAPING_EMBER, new float[]{3, 4, 5}),
                Map.entry(Boon.PREHEAT, new float[]{25, 30, 35}),
                Map.entry(Boon.SCALDING_MIST, new float[]{4, 4.5f, 5}),
                Map.entry(Boon.FIRST_FROST, new float[]{4, 3, 2}),
                Map.entry(Boon.SPREADING_RIME, new float[]{2, 3, 4}),
                Map.entry(Boon.ICE_SPLINTERS, new float[]{4, 5, 6}),
                Map.entry(Boon.STEADY_FOOTING, new float[]{12, 10, 8}),
                Map.entry(Boon.SPLIT_GROUND, new float[]{3, 4, 5}),
                Map.entry(Boon.BEDROCK, new float[]{15, 20, 25}),
                Map.entry(Boon.LIGHTNING_STEP, new float[]{10, 15, 20}),
                Map.entry(Boon.STRIKING_BOLT, new float[]{4, 6, 8}),
                Map.entry(Boon.RELAY, new float[]{1.5f, 2, 2.5f}),
                Map.entry(Boon.DARK_KNOT, new float[]{12, 16, 20}),
                Map.entry(Boon.TRAILING_SHADOW, new float[]{3, 4, 5}),
                Map.entry(Boon.EMPTY_CENTER, new float[]{2, 3, 4}),
                Map.entry(Boon.RETURNING_LIGHT, new float[]{25, 35, 45}),
                Map.entry(Boon.CLEAR_BREATH, new float[]{2, 2.5f, 3}),
                Map.entry(Boon.RADIANT_SPREAD, new float[]{3, 4, 5}),
                Map.entry(Boon.SPARE_UNIFORM, new float[]{2, 3, 4}),
                Map.entry(Boon.JOINT_PRACTICE, new float[]{2, 3, 4}));
        assertEquals(38, Boon.values().length);
        assertEquals(20, EnumSet.allOf(Boon.class).stream().filter(Boon::hasRankValues).count());
        assertEquals(7, expected.keySet().stream().filter(b -> b.rarity == Boon.Rarity.COMMON).count());
        assertEquals(7, expected.keySet().stream().filter(b -> b.rarity == Boon.Rarity.RARE).count());
        assertEquals(6, expected.keySet().stream().filter(b -> b.rarity == Boon.Rarity.EPIC).count());
        for (var entry : expected.entrySet()) {
            Boon boon = entry.getKey();
            assertArrayEquals(entry.getValue(), new float[]{boon.power(1), boon.power(2), boon.power(3)}, boon.name());
            assertTrue(boon.canUpgrade(2) && !boon.canUpgrade(3), boon.name());
            assertEquals(boon.rarity == Boon.Rarity.EPIC ? 1 : 2, boon.offerWeight(), boon.name());
            assertTrue(boon.title.codePoints().allMatch(UiFont.TITLE::has), boon.title);
            assertTrue(boon.description.codePoints().allMatch(UiFont.SMALL::has), boon.description);
            var lines = UiFont.SMALL.wrap(boon.description, 1, 230, 4);
            assertEquals(boon.description.replace(" ", ""), String.join("", lines).replace(" ", ""), boon.title);
            for (int rank = 1; rank <= 3; rank++) {
                String detail = "Lv" + (rank - 1) + " → Lv" + rank + " · " + boon.rankLabel(rank);
                assertTrue(UiFont.SMALL.width(detail, 1) <= 360 && detail.codePoints().allMatch(UiFont.SMALL::has), detail);
            }
        }
    }

    @Test
    void finalSlotCanFavorAnUpgradeAndRankThreeIsExcluded() {
        Set<School> equipped = EnumSet.of(School.FIRE);
        Map<Boon, Integer> owned = Map.of(Boon.SCALDING_MIST, 1, Boon.PREHEAT, 3);
        assertEquals(Boon.SCALDING_MIST, Picks.boons(atRoll(0.399), equipped, owned, Set.of(), false).getLast());
        assertFalse(Picks.boons(atRoll(0.4), equipped, owned, Set.of(), false).contains(Boon.SCALDING_MIST));
        Random random = new Random(41);
        for (int i = 0; i < 150; i++) {
            assertFalse(Picks.boons(random, equipped, owned, Set.of(), i % 2 == 0).contains(Boon.PREHEAT));
        }
    }

    private static Random atRoll(double roll) {
        return new Random(0) {
            @Override
            public double nextDouble() {
                return roll;
            }

            @Override
            public int nextInt(int bound) {
                return 0;
            }
        };
    }

    @Test
    void threeDifferentBoonsOneInsideTheBuildAndOneOutside() {
        Random random = new Random(3);
        Set<School> equipped = EnumSet.of(School.FIRE, School.FROST);
        for (int i = 0; i < 300; i++) {
            List<Boon> boons = Picks.boons(random, equipped, Map.of(), Set.of(), false);
            assertEquals(3, boons.size());
            assertEquals(3, new HashSet<>(boons).size(), "duplicates in " + boons);
            assertTrue(boons.stream().anyMatch(b -> b.school != null && equipped.contains(b.school)), "nothing for the build: " + boons);
            assertTrue(boons.stream().anyMatch(b -> b.school == null || !equipped.contains(b.school)), "nothing new: " + boons);
        }
    }

    @Test
    void eliteRoomsOfferNoCommonBoonsAndTheFeatherOnlyOnce() {
        Random random = new Random(5);
        Map<Boon, Integer> owned = new EnumMap<>(Boon.class);
        owned.put(Boon.PHOENIX_FEATHER, 1);
        for (int i = 0; i < 300; i++) {
            List<Boon> boons = Picks.boons(random, EnumSet.of(School.FIRE), owned, Set.of(), true);
            assertFalse(boons.isEmpty());
            assertTrue(boons.stream().noneMatch(b -> b.rarity == Boon.Rarity.COMMON), "common in an elite pick: " + boons);
            assertFalse(boons.contains(Boon.PHOENIX_FEATHER), "the feather was offered again");
        }
    }

    @Test
    void lastOffersAreAvoidedWhenPossible() {
        Random random = new Random(11);
        Set<Boon> last = EnumSet.of(Boon.EMBERS, Boon.KINDLING, Boon.FOCUS);
        for (int i = 0; i < 200; i++) {
            List<Boon> boons = Picks.boons(random, EnumSet.of(School.FIRE), Map.of(), last, false);
            assertTrue(boons.stream().noneMatch(last::contains), "repeated " + boons);
        }
    }

    @Test
    void trainingOffersTheMajorTheMinorAndOneOther() {
        Random random = new Random(2);
        for (int i = 0; i < 100; i++) {
            List<School> schools = Picks.training(random, School.STORM, School.LIGHT);
            assertEquals(3, new HashSet<>(schools).size());
            assertTrue(schools.contains(School.STORM) && schools.contains(School.LIGHT));
        }
    }

    @Test
    void aRunStartsWithFortyAndTwenty() {
        Map<School, Integer> start = Picks.startAptitude(School.EARTH, School.VOID);
        assertEquals(40, start.get(School.EARTH));
        assertEquals(20, start.get(School.VOID));
        assertEquals(0, start.get(School.FIRE));
        assertEquals(School.values().length, start.size());
    }

    @Test
    void everySchoolHasACommonAndARareBoon() {
        for (School school : School.values()) {
            assertTrue(EnumSet.allOf(Boon.class).stream().anyMatch(b -> b.school == school && b.rarity == Boon.Rarity.COMMON), school.name());
            assertTrue(EnumSet.allOf(Boon.class).stream().anyMatch(b -> b.school == school && b.rarity == Boon.Rarity.RARE), school.name());
        }
    }
}
