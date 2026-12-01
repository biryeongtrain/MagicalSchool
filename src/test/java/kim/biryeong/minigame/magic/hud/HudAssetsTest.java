package kim.biryeong.minigame.magic.hud;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import org.junit.jupiter.api.Test;

/** The HUD builds sprite names at run time; every name it can build must exist. */
class HudAssetsTest {
    @Test
    void everySpriteTheHudCanAskForExists() {
        assertTrue(Sprite.cooldownFrames() >= 24, "cooldown frames " + Sprite.cooldownFrames());
        for (SpellSpec spec : SpellSpec.values()) {
            String spell = spec.path;
            for (int frame = 0; frame <= Sprite.cooldownFrames(); frame++) {
                Sprite.get("hud_slot_" + spell + "_" + frame);
            }
            Sprite.get("hud_slot_" + spell + "_lit");
            Sprite.get("hud_name_" + spell);
            // The cast bar is filled in the colour of the school.
            Sprite.get("hud_fill_" + spec.school.id);
        }
        for (SkillKey key : SkillKey.values()) {
            Sprite.get("hud_key_" + key.badge);
        }
        Sprite.get("hud_slot_empty");
        for (int pulse = 0; pulse < 4; pulse++) {
            Sprite.get("hud_pulse_" + pulse);
        }
        for (String name : new String[]{"hud_ring", "hud_cast_back", "hud_spark", "hud_fill_white", "hud_fill_red",
                "hud_fill_grey", "hud_state_interrupted", "hud_state_cancelled", "hud_state_channel", "hud_hint_cancel"}) {
            Sprite.get(name);
        }
    }

    @Test
    void numeralsCoverEveryCountdownString() {
        for (String set : new String[]{"large", "small"}) {
            var numerals = Sprite.numerals(set);
            for (int ticks = 1; ticks <= 400; ticks++) {
                String text = SkillBar.seconds(ticks);
                assertDoesNotThrow(() -> numerals.component(text, 0xFFFFFF), set + " " + text);
                assertTrue(numerals.pixelWidth(text) > 0);
            }
        }
    }

    @Test
    void countdownNeverShowsZeroAndSwitchesToWholeSecondsAtTen() {
        assertEquals("0.1", SkillBar.seconds(1));
        assertEquals("0.1", SkillBar.seconds(2));
        assertEquals("0.2", SkillBar.seconds(3));
        assertEquals("3.0", SkillBar.seconds(60));
        assertEquals("9.9", SkillBar.seconds(198));
        assertEquals("10", SkillBar.seconds(200));
        assertEquals("11", SkillBar.seconds(201));
    }

    @Test
    void skillBarStaysRightOfTheVanillaHotbar() {
        // The vanilla hotbar is 182 GUI px wide; at the reference height it ends about 410 px right of centre.
        float firstSlotLeftEdge = SkillBar.keyX(SkillKey.PRIMARY) - 42;
        assertTrue(firstSlotLeftEdge > 960 + 410, "skill bar overlaps the hotbar: " + firstSlotLeftEdge);
        // Left click leftmost, F rightmost, one step apart, F flush with the right margin.
        assertEquals(1920 - 40 - 48, SkillBar.keyX(SkillKey.SWAP));
        assertEquals(92, SkillBar.keyX(SkillKey.SECONDARY) - SkillBar.keyX(SkillKey.PRIMARY));
    }
}
