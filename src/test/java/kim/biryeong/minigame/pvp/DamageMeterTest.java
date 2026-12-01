package kim.biryeong.minigame.pvp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DamageMeterTest {
    @Test
    void aBurstAddsUpAndDpsUsesItsLength() {
        DamageMeter meter = new DamageMeter();
        assertTrue(meter.empty());
        meter.hit(6, 100);
        meter.hit(3, 120);
        meter.hit(9, 140);
        assertEquals(3, meter.hits());
        assertEquals(18, meter.total(), 1e-6);
        assertEquals(9, meter.best(), 1e-6);
        assertEquals(9, meter.last(), 1e-6);
        // 40 ticks from the first to the last hit: 18 over 2 seconds.
        assertEquals(9, meter.dps(), 1e-6);
    }

    @Test
    void aSingleHitCountsOverOneSecond() {
        DamageMeter meter = new DamageMeter();
        meter.hit(12, 0);
        assertEquals(1, meter.seconds(), 1e-6);
        assertEquals(12, meter.dps(), 1e-6);
    }

    @Test
    void aBurstEndsAfterTheIdleTimeAndTheNextHitStartsANewOne() {
        DamageMeter meter = new DamageMeter();
        meter.hit(5, 0);
        meter.hit(5, 10);
        assertFalse(meter.finished(10 + DamageMeter.IDLE_TICKS - 1));
        assertTrue(meter.finished(10 + DamageMeter.IDLE_TICKS));
        // The finished burst is still readable.
        assertEquals(10, meter.total(), 1e-6);
        meter.hit(7, 10 + DamageMeter.IDLE_TICKS);
        assertEquals(1, meter.hits());
        assertEquals(7, meter.total(), 1e-6);
        assertEquals(7, meter.best(), 1e-6);
    }

    @Test
    void nothingIsNotAHit() {
        DamageMeter meter = new DamageMeter();
        meter.hit(0, 5);
        meter.hit(-2, 6);
        assertTrue(meter.empty());
        assertEquals(0, meter.dps(), 1e-6);
    }

    @Test
    void numbersHaveOneDecimal() {
        assertEquals("12.0", DamageMeter.format(12));
        assertEquals("3.5", DamageMeter.format(3.46f));
    }
}
