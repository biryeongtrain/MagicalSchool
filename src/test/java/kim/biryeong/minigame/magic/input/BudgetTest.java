package kim.biryeong.minigame.magic.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.ToIntFunction;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import org.junit.jupiter.api.Test;

/** The aptitude rule without a server: what fits, what a swap costs, and what lowering an aptitude removes. */
class BudgetTest {
    private static final ToIntFunction<School> DEFAULT = _ -> School.DEFAULT_APTITUDE;

    private static Map<SkillKey, SpellSpec> loadout(SpellSpec... specs) {
        Map<SkillKey, SpellSpec> out = new EnumMap<>(SkillKey.class);
        for (int i = 0; i < specs.length; i++) {
            if (specs[i] != null) {
                out.put(SkillKey.values()[i], specs[i]);
            }
        }
        return out;
    }

    @Test
    void defaultLoadoutFitsDefaultAptitude() {
        var defaults = loadout(SpellSpec.FULGUR, SpellSpec.IGNIS, SpellSpec.GLACIES, SpellSpec.NOX);
        assertTrue(Budget.check(defaults, DEFAULT).isEmpty());
        assertEquals(20, Budget.used(defaults, School.STORM));
        assertEquals(10, Budget.used(defaults, School.FIRE));
        assertEquals(0, Budget.used(defaults, School.EARTH));
    }

    @Test
    void manySpellsOfOneSchoolFitWhileTheSumFits() {
        // 10 + 20 = 30 <= 50: two fire spells; adding the T3 (35) makes 65 > 50.
        assertTrue(Budget.check(loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA), DEFAULT).isEmpty());
        var over = Budget.check(loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA, SpellSpec.PHOENIX), DEFAULT);
        assertTrue(over.isPresent());
        assertEquals(new Budget.Over(School.FIRE, 65, 50), over.get());
        // At aptitude 100 all four fire spells but the T4 fit: 10 + 20 + 35 = 65, + 50 = 115 > 100.
        assertTrue(Budget.check(loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA, SpellSpec.PHOENIX), _ -> 100).isEmpty());
        assertFalse(Budget.check(loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA, SpellSpec.PHOENIX, SpellSpec.SOL), _ -> 100).isEmpty());
    }

    @Test
    void schoolsAreBudgetedSeparately() {
        // T4 fire (50) and T4 frost (50) side by side: each school is exactly at its cap.
        assertTrue(Budget.check(loadout(SpellSpec.SOL, SpellSpec.HIEMS, SpellSpec.ABYSSUS, SpellSpec.LUX), DEFAULT).isEmpty());
        var over = Budget.check(loadout(SpellSpec.SOL, SpellSpec.HIEMS), school -> school == School.FROST ? 40 : 50);
        assertEquals(School.FROST, over.orElseThrow().school());
    }

    @Test
    void movingASpellToAnotherKeyIsCheckedAfterTheMove() {
        // Phoenix (35) on primary, Ignis (10) on Q. Putting Ignis on primary swaps them: still 45.
        Map<SkillKey, SpellSpec> before = loadout(SpellSpec.PHOENIX, null, SpellSpec.IGNIS);
        Map<SkillKey, SpellSpec> after = Loadout.assign(before, SkillKey.PRIMARY, SpellSpec.IGNIS);
        assertEquals(SpellSpec.IGNIS, after.get(SkillKey.PRIMARY));
        assertEquals(SpellSpec.PHOENIX, after.get(SkillKey.DROP));
        assertTrue(Budget.check(after, DEFAULT).isEmpty());
        // Replacing Ignis with Flamma frees 10 and costs 20: 55 > 50.
        assertFalse(Budget.check(Loadout.assign(before, SkillKey.DROP, SpellSpec.FLAMMA), DEFAULT).isEmpty());
        // Replacing Phoenix with Flamma: 20 + 10 = 30.
        assertTrue(Budget.check(Loadout.assign(before, SkillKey.PRIMARY, SpellSpec.FLAMMA), DEFAULT).isEmpty());
    }

    @Test
    void loweringAnAptitudeDropsTheMostExpensiveSpellFirstThenTheRightmost() {
        var full = loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA, SpellSpec.SCINTILLA, SpellSpec.PHOENIX);
        // Fire uses 65 of 100. At 40: drop Phoenix (35) -> 30 fits.
        var trimmed = Budget.trim(full, school -> school == School.FIRE ? 40 : 50);
        assertEquals(loadout(SpellSpec.IGNIS, SpellSpec.FLAMMA, SpellSpec.SCINTILLA), trimmed);
        // At 15: Phoenix then Flamma go, Ignis stays.
        assertEquals(loadout(SpellSpec.IGNIS, null, SpellSpec.SCINTILLA),
                Budget.trim(full, school -> school == School.FIRE ? 15 : 50));
        // At 0 every fire spell goes; storm is untouched.
        assertEquals(loadout(null, null, SpellSpec.SCINTILLA), Budget.trim(full, school -> school == School.FIRE ? 0 : 50));
    }

    @Test
    void onlyTheSchoolOverItsCapLosesSpells() {
        // Within one school every tier costs differently, so the rightmost-key tie-break of Budget.trim
        // cannot come up with the current catalogue; the cost order decides.
        var two = loadout(SpellSpec.FLAMMA, SpellSpec.FULGUR, SpellSpec.IGNIS, SpellSpec.SCINTILLA);
        // Storm 30 at cap 20: Fulgur (20) is the most expensive storm spell and goes, Scintilla (10) stays.
        assertEquals(loadout(SpellSpec.FLAMMA, null, SpellSpec.IGNIS, SpellSpec.SCINTILLA),
                Budget.trim(two, school -> school == School.STORM ? 20 : 50));
        // Fire 30 at cap 25 with Flamma (20) left and Ignis (10) right: Flamma goes, being dearer.
        assertEquals(loadout(null, SpellSpec.FULGUR, SpellSpec.IGNIS, SpellSpec.SCINTILLA),
                Budget.trim(two, school -> school == School.FIRE ? 25 : 50));
    }
}
