package kim.biryeong.minigame.pvp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import org.junit.jupiter.api.Test;

class PvpRulesTest {
    private static Map<PvpTeam, Integer> of(int red, int blue) {
        return Map.of(PvpTeam.RED, red, PvpTeam.BLUE, blue);
    }

    @Test
    void newPlayersGoToTheSmallerTeamThenTheTrailingTeam() {
        assertEquals(PvpTeam.RED, PvpRules.pickTeam(of(0, 0), of(0, 0), null));
        assertEquals(PvpTeam.BLUE, PvpRules.pickTeam(of(1, 0), of(0, 0), null));
        assertEquals(PvpTeam.RED, PvpRules.pickTeam(of(2, 3), of(9, 0), null));
        // Equal sizes: the team that is behind gets the help.
        assertEquals(PvpTeam.BLUE, PvpRules.pickTeam(of(2, 2), of(5, 3), null));
        assertEquals(PvpTeam.RED, PvpRules.pickTeam(of(2, 2), of(3, 5), null));
    }

    @Test
    void aQuickRejoinKeepsTheTeamUnlessThatTeamIsLarger() {
        assertEquals(PvpTeam.BLUE, PvpRules.pickTeam(of(1, 1), of(0, 9), PvpTeam.BLUE));
        assertEquals(PvpTeam.BLUE, PvpRules.pickTeam(of(2, 1), of(0, 0), PvpTeam.BLUE));
        assertEquals(PvpTeam.RED, PvpRules.pickTeam(of(1, 2), of(0, 0), PvpTeam.BLUE));
    }

    @Test
    void aRoundStartMovesPlayersOnlyWhenTeamsDifferByTwo() {
        assertNull(PvpRules.overfull(of(3, 2)));
        assertEquals(PvpTeam.RED, PvpRules.overfull(of(4, 2)));
        assertEquals(PvpTeam.BLUE, PvpRules.overfull(of(0, 2)));
    }

    @Test
    void theRoundEndsAtTheScoreLimitOrWhenTheClockRunsOut() {
        int limit = PvpRules.SCORE_LIMIT;
        assertNull(PvpRules.winner(of(limit - 1, 3), 100));
        assertEquals(PvpTeam.RED, PvpRules.winner(of(limit, 3), 100));
        assertEquals(PvpTeam.BLUE, PvpRules.winner(of(2, 5), 0));
        assertNull(PvpRules.winner(of(4, 4), 0));
        assertEquals(true, PvpRules.roundOver(of(4, 4), 0));
        assertEquals(false, PvpRules.roundOver(of(4, 4), 1));
    }

    @Test
    void theClockShowsMinutesAndSecondsRoundedUp() {
        assertEquals("8:00", PvpRules.clock(PvpRules.ROUND_TICKS));
        assertEquals("0:01", PvpRules.clock(1));
        assertEquals("1:05", PvpRules.clock(65 * 20));
        assertEquals("0:00", PvpRules.clock(0));
    }
}
