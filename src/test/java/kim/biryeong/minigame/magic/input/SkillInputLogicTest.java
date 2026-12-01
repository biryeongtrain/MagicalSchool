package kim.biryeong.minigame.magic.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import kim.biryeong.gcbserver.player.Key;
import kim.biryeong.minigame.compat.gcb.GcbSkillKeys;
import org.junit.jupiter.api.Test;

/** Which source casts for which key, how held keys are told from presses, and loadout reassignment. */
class SkillInputLogicTest {
    @Test
    void vanillaCastsEverythingWithoutGcb() {
        for (SkillKey key : SkillKey.values()) {
            assertEquals(InputSource.VANILLA, InputSource.authority(key, false), key.name());
        }
    }

    @Test
    void gcbCastsTheKeysItReportsAndFStaysVanilla() {
        assertEquals(InputSource.GCB, InputSource.authority(SkillKey.PRIMARY, true));
        assertEquals(InputSource.GCB, InputSource.authority(SkillKey.SECONDARY, true));
        assertEquals(InputSource.GCB, InputSource.authority(SkillKey.DROP, true));
        assertEquals(InputSource.VANILLA, InputSource.authority(SkillKey.SWAP, true));
    }

    @Test
    void gcbKeysMapToSkillKeys() {
        assertEquals(SkillKey.PRIMARY, GcbSkillKeys.skillKey(Key.KEY_ATTACK));
        assertEquals(SkillKey.SECONDARY, GcbSkillKeys.skillKey(Key.KEY_USE));
        assertEquals(SkillKey.DROP, GcbSkillKeys.skillKey(Key.KEY_DROP));
        for (Key other : new Key[]{Key.KEY_Z, Key.KEY_X, Key.KEY_C, Key.KEY_V, Key.KEY_1, Key.KEY_0, Key.KEY_PICK_ITEM}) {
            assertNull(GcbSkillKeys.skillKey(other), other.name());
        }
        // Every key GCB can report is marked as such, and nothing else is.
        for (SkillKey key : SkillKey.values()) {
            boolean mapped = false;
            for (Key gcb : Key.values()) {
                mapped |= GcbSkillKeys.skillKey(gcb) == key;
            }
            assertEquals(key.gcbReported, mapped, key.name());
        }
    }

    @Test
    void heldVanillaKeyCastsOnce() {
        PressFilter filter = new PressFilter();
        // Left click held on a block: a punch every tick.
        assertTrue(filter.vanilla(SkillKey.PRIMARY, 100));
        for (long tick = 101; tick <= 140; tick++) {
            assertFalse(filter.vanilla(SkillKey.PRIMARY, tick), "tick " + tick);
        }
        // Released and pressed again.
        assertTrue(filter.vanilla(SkillKey.PRIMARY, 150));
        // Right click held: use item every 4 ticks; use-on-block and use-item of one press share a tick.
        assertTrue(filter.vanilla(SkillKey.SECONDARY, 200));
        assertFalse(filter.vanilla(SkillKey.SECONDARY, 200));
        assertFalse(filter.vanilla(SkillKey.SECONDARY, 204));
        assertFalse(filter.vanilla(SkillKey.SECONDARY, 208));
        assertTrue(filter.vanilla(SkillKey.SECONDARY, 220));
        // Keys do not hold each other.
        assertTrue(filter.vanilla(SkillKey.DROP, 221));
        assertTrue(filter.vanilla(SkillKey.SWAP, 221));
    }

    @Test
    void gcbEdgesCastOnPressOnly() {
        PressFilter filter = new PressFilter();
        assertTrue(filter.gcb(SkillKey.DROP, true));
        assertFalse(filter.gcb(SkillKey.DROP, true), "a repeated down edge is not a new press");
        assertFalse(filter.gcb(SkillKey.DROP, false));
        assertTrue(filter.gcb(SkillKey.DROP, true));
        assertFalse(filter.gcb(SkillKey.PRIMARY, false), "a release never casts");
        filter.releaseAll();
        assertTrue(filter.gcb(SkillKey.DROP, true));
    }

    @Test
    void assigningASpellThatIsOnAnotherKeySwapsTheKeys() {
        Map<SkillKey, String> loadout = new EnumMap<>(SkillKey.class);
        loadout.put(SkillKey.PRIMARY, "fulgur");
        loadout.put(SkillKey.SECONDARY, "ignis");
        loadout.put(SkillKey.DROP, "glacies");
        loadout.put(SkillKey.SWAP, "nox");

        Map<SkillKey, String> swapped = Loadout.assign(loadout, SkillKey.PRIMARY, "nox");
        assertEquals("nox", swapped.get(SkillKey.PRIMARY));
        assertEquals("fulgur", swapped.get(SkillKey.SWAP));

        Map<SkillKey, String> replaced = Loadout.assign(loadout, SkillKey.SWAP, "lux");
        assertEquals("lux", replaced.get(SkillKey.SWAP));
        assertFalse(replaced.containsValue("nox"));

        Map<SkillKey, String> cleared = Loadout.assign(loadout, SkillKey.DROP, null);
        assertNull(cleared.get(SkillKey.DROP));
        assertEquals(3, cleared.size());

        Map<SkillKey, String> moved = Loadout.assign(cleared, SkillKey.DROP, "ignis");
        assertEquals("ignis", moved.get(SkillKey.DROP));
        assertNull(moved.get(SkillKey.SECONDARY), "moving onto an empty key leaves the old key empty");
        assertEquals("fulgur", loadout.get(SkillKey.PRIMARY), "the input map is not modified");
    }

    @Test
    void keyIdsRoundTrip() {
        for (SkillKey key : SkillKey.values()) {
            assertEquals(key, SkillKey.byId(key.id));
        }
        assertNull(SkillKey.byId("e"));
    }
}
