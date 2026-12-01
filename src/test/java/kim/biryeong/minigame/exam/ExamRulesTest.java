package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExamRulesTest {
    @Test
    void theWardIsPlayersPlusFive() {
        assertEquals(25, ExamRules.startWard(20));
        assertEquals(6, ExamRules.startWard(1));
    }

    @Test
    void onlySmallGroupsGetResistance() {
        assertEquals(1, ExamRules.smallSquadResistance(1));
        assertEquals(0, ExamRules.smallSquadResistance(2));
        for (int size = 3; size <= 100; size++) {
            assertEquals(-1, ExamRules.smallSquadResistance(size));
        }
    }

    @Test
    void foesAndBossesGrowWithPlayers() {
        for (int act = 0; act < RunMap.ACTS; act++) {
            for (int size = 2; size <= 100; size++) {
                assertTrue(ExamRules.foeHealth(size, act) > ExamRules.foeHealth(size - 1, act));
                assertTrue(ExamRules.foeAttack(size) > ExamRules.foeAttack(size - 1));
                assertTrue(ExamRules.bossAttack(size) > ExamRules.bossAttack(size - 1));
                assertTrue(ExamRules.bossHealth(size, act) > ExamRules.bossHealth(size - 1, act));
                assertTrue(ExamRules.waveSize(size, act, false) >= ExamRules.waveSize(size - 1, act, false));
            }
            assertEquals(1.42f, ExamRules.foeHealth(20, act) / ExamRules.foeHealth(1, act), .00001f);
            assertTrue(ExamRules.waveSize(34, act, false) > ExamRules.waveSize(20, act, false));
            assertTrue(ExamRules.waveSize(20, act, false) > ExamRules.waveSize(5, act, false));
            assertTrue(ExamRules.waveSize(5, act, false) > ExamRules.waveSize(1, act, false));
            assertTrue(ExamRules.waveSize(5, act, true) < ExamRules.waveSize(5, act, false));
            assertTrue(ExamRules.bossHealth(20, act) > ExamRules.bossHealth(8, act) * 2);
        }
        assertTrue(ExamRules.bossHealth(10, 1) > ExamRules.bossHealth(10, 0), "the final boss is the tougher one");
        assertTrue(ExamRules.waveSize(1, 0, true) >= 3);
        assertEquals(1.24f, ExamRules.foeAttack(20), .00001f);
        assertEquals(1.18f, ExamRules.bossAttack(20), .00001f);
        assertEquals(2, ExamRules.waveCount(1, false));
        assertEquals(3, ExamRules.waveCount(7, false));
        assertEquals(5, ExamRules.waveCount(20, false));
        assertEquals(1, ExamRules.waveCount(1, true));
        assertEquals(2, ExamRules.waveCount(10, true));
        assertEquals(3, ExamRules.waveCount(20, true));
        assertEquals(18, ExamRules.waveSize(20, 2, false));
        assertEquals(7, ExamRules.waveCount(34, false));
        assertEquals(4, ExamRules.waveCount(34, true));
        assertEquals(24, ExamRules.waveSize(34, 2, false));
        assertTrue(ExamRules.foeAttack(100) - ExamRules.foeAttack(99) < ExamRules.foeAttack(20) - ExamRules.foeAttack(19));
    }

    @Test
    void gradesFollowTheWardAndTheClock() {
        assertEquals("A+", ExamRules.grade(true, 20, 25, ExamRules.TARGET_TICKS));
        assertEquals("A", ExamRules.grade(true, 20, 25, ExamRules.TARGET_TICKS + 1));
        assertEquals("B", ExamRules.grade(true, 10, 25, 100));
        assertEquals("C", ExamRules.grade(true, 2, 25, 100));
        assertEquals("F", ExamRules.grade(false, 0, 25, 100));
        assertEquals("D", ExamRules.grade(false, 9, 25, ExamRules.TIME_LIMIT_TICKS));
        assertEquals("1:05", ExamRules.clock(65 * 20));
        assertEquals("0:00", ExamRules.clock(-5));
    }

    @Test
    void theBellRingsAfterTheTargetLength() {
        assertEquals(20 * 60 * 40, ExamRules.TARGET_TICKS);
        assertEquals(20 * 60 * 48, ExamRules.TIME_LIMIT_TICKS);
        assertTrue(ExamRules.TIME_LIMIT_TICKS > ExamRules.TARGET_TICKS);
    }
}
