package kim.biryeong.minigame.magic.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StatusStateTest {
    private static int tick(StatusState state, int ticks, StatusState.Event count) {
        int seen = 0;
        for (int i = 0; i < ticks; i++) {
            if (state.tick().contains(count)) {
                seen++;
            }
        }
        return seen;
    }

    @Test
    void fiveChillStacksFreezeThenThawGrantsImmunity() {
        StatusState state = new StatusState();
        for (int i = 1; i < StatusState.CHILL_MAX; i++) {
            assertFalse(state.chill(1));
            assertEquals(i, state.chillStacks());
        }
        assertTrue(state.chill(1), "fifth stack freezes");
        assertTrue(state.frozen());
        assertTrue(state.blocksCasting());
        assertEquals(0, state.chillStacks(), "freezing consumes the stacks");
        assertFalse(state.chill(3), "no stacks while frozen");

        assertEquals(1, tick(state, StatusState.FREEZE_TICKS, StatusState.Event.THAWED));
        assertFalse(state.frozen());
        assertTrue(state.freezeImmune());
        // Immune: five more stacks only slow.
        assertFalse(state.chill(5));
        assertEquals(StatusState.CHILL_MAX, state.chillStacks());
        assertFalse(state.frozen());
        // A forced freeze (an ultimate) ignores the immunity, a normal one does not.
        assertFalse(state.freeze(20, false, 0));
        assertTrue(state.freeze(20, true, 10));
        assertTrue(state.frozen());
        tick(state, 20, StatusState.Event.THAWED);
        assertEquals(10f, state.takeShatter());
        assertEquals(0f, state.takeShatter(), "shatter is paid once");
    }

    @Test
    void immunityEndsAndChillExpires() {
        StatusState state = new StatusState();
        state.chill(5);
        tick(state, StatusState.FREEZE_TICKS + StatusState.FREEZE_IMMUNE_TICKS, StatusState.Event.THAWED);
        assertFalse(state.freezeImmune());
        state.chill(2);
        tick(state, StatusState.CHILL_TICKS - 1, StatusState.Event.THAWED);
        assertEquals(2, state.chillStacks());
        state.chill(1);
        tick(state, StatusState.CHILL_TICKS - 1, StatusState.Event.THAWED);
        assertEquals(3, state.chillStacks(), "a new stack refreshes the timer");
        tick(state, 1, StatusState.Event.THAWED);
        assertEquals(0, state.chillStacks());
        assertTrue(state.isEmpty());
    }

    @Test
    void frostbiteHitsOncePerSecond() {
        StatusState state = new StatusState();
        state.frostbite(120, 2);
        assertEquals(6, tick(state, 200, StatusState.Event.FROSTBITE));
        assertEquals(0f, state.frostbiteDamage());
        // A weaker frostbite does not lower a stronger one.
        state.frostbite(40, 3);
        state.frostbite(20, 1);
        assertEquals(3f, state.frostbiteDamage());
        assertEquals(2, tick(state, 60, StatusState.Event.FROSTBITE));
    }

    @Test
    void silenceAndRootBlockCastingAndCleanseRemovesThem() {
        StatusState state = new StatusState();
        state.silence(10);
        assertTrue(state.blocksCasting());
        assertFalse(state.held());
        state.root(10);
        assertTrue(state.held());
        state.mark(10);
        state.shield(40, 8);
        assertTrue(state.marked());
        state.cleanse();
        assertFalse(state.blocksCasting());
        assertFalse(state.marked());
        assertTrue(state.shielded(), "cleansing keeps the shield");
        assertEquals(1, tick(state, 40, StatusState.Event.SHIELD_EXPIRED));
        assertTrue(state.isEmpty());
    }
}
