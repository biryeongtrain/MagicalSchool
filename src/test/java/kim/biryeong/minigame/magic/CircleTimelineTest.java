package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import kim.biryeong.minigame.magic.fx.CircleTimeline;
import kim.biryeong.minigame.magic.fx.CircleTimeline.Layer;
import kim.biryeong.minigame.magic.fx.Ease;
import org.junit.jupiter.api.Test;

class CircleTimelineTest {
    private static final float EPSILON = 1.0e-4f;

    @Test
    void curvesStartAtZeroAndEndAtOne() {
        assertEquals(0, Ease.inQuad(0), EPSILON);
        assertEquals(1, Ease.inQuad(1), EPSILON);
        assertEquals(0, Ease.outCubic(0), EPSILON);
        assertEquals(1, Ease.outCubic(1), EPSILON);
        assertEquals(0, Ease.outExpo(0), EPSILON);
        assertEquals(1, Ease.outExpo(1), EPSILON);
        assertEquals(0, Ease.backOut(0), EPSILON);
        assertEquals(1, Ease.backOut(1), EPSILON);
        assertEquals(0, Ease.inOutSine(0), EPSILON);
        assertEquals(1, Ease.inOutSine(1), EPSILON);
        assertEquals(1, Ease.pulse(0.7f, 0.7f), EPSILON);
        assertEquals(0, Ease.pulse(1, 0.7f), EPSILON);
    }

    @Test
    void curvesClampOutOfRangeInput() {
        assertEquals(0, Ease.outCubic(-3), EPSILON);
        assertEquals(1, Ease.outExpo(7), EPSILON);
        assertEquals(0, Ease.window(0.1f, 0.2f, 0.4f), EPSILON);
        assertEquals(0.5f, Ease.window(0.3f, 0.2f, 0.4f), EPSILON);
        assertEquals(1, Ease.window(0.9f, 0.2f, 0.4f), EPSILON);
    }

    @Test
    void backOutOvershootsBeforeSettling() {
        float peak = 0;
        for (int i = 0; i <= 100; i++) {
            peak = Math.max(peak, Ease.backOut(i / 100f));
        }
        assertTrue(peak > 1.05f && peak < 1.15f, "overshoot was " + peak);
    }

    @Test
    void circleAssemblesFromTheInsideOut() {
        // Nothing but the first hint of the emblem at the very start.
        assertEquals(0, CircleTimeline.figure(0).alpha(), EPSILON);
        assertEquals(0, CircleTimeline.ring(0).alpha(), EPSILON);

        // A quarter in: emblem is up, the figure is unfolding, the ring has not begun.
        assertEquals(1, CircleTimeline.emblem(0.25f).alpha(), EPSILON);
        assertTrue(CircleTimeline.figure(0.25f).alpha() > 0.3f);
        assertEquals(0, CircleTimeline.ring(0.25f).alpha(), EPSILON);

        // The ring arrives last and closes in from outside.
        assertTrue(CircleTimeline.ring(0.5f).size() > 1.05f);
        assertTrue(CircleTimeline.ring(0.5f).alpha() > 0.3f);
    }

    @Test
    void circleIsCompleteAndAtRestSizeWhenTheCastEnds() {
        for (Layer layer : new Layer[]{CircleTimeline.figure(1), CircleTimeline.ring(1)}) {
            assertEquals(1, layer.size(), EPSILON);
            assertEquals(1, layer.alpha(), EPSILON);
        }
        assertEquals(1, CircleTimeline.emblem(1).alpha(), EPSILON);
        assertEquals(1, CircleTimeline.windup(1), EPSILON);
        assertEquals(0, CircleTimeline.ringUnrest(1), EPSILON);
        assertEquals(0, CircleTimeline.figureUnrest(1), EPSILON);
    }

    @Test
    void layersNeverShrinkOrFadeWhileForming() {
        Layer previousFigure = CircleTimeline.figure(0);
        Layer previousRing = CircleTimeline.ring(0);
        for (int i = 1; i <= 100; i++) {
            Layer figure = CircleTimeline.figure(i / 100f);
            Layer ring = CircleTimeline.ring(i / 100f);
            assertTrue(figure.alpha() >= previousFigure.alpha() - EPSILON);
            assertTrue(figure.size() >= previousFigure.size() - EPSILON);
            assertTrue(ring.alpha() >= previousRing.alpha() - EPSILON);
            assertTrue(ring.size() <= previousRing.size() + EPSILON, "the ring only ever contracts");
            previousFigure = figure;
            previousRing = ring;
        }
    }

    @Test
    void windupOnlyHappensInTheLastFifth() {
        assertEquals(0, CircleTimeline.windup(0.8f), EPSILON);
        assertTrue(CircleTimeline.windup(0.9f) > 0);
        assertFalse(CircleTimeline.tracing(0.2f));
        assertTrue(CircleTimeline.tracing(0.6f));
        assertFalse(CircleTimeline.tracing(0.9f));
    }

    @Test
    void releaseThrowsTheRingOutwardsAndEverythingIsGoneAtTheEnd() {
        assertEquals(1, CircleTimeline.releasedRing(0).alpha(), EPSILON);
        assertTrue(CircleTimeline.releasedRing(3).size() > 1.2f);
        assertEquals(0, CircleTimeline.releasedRing(CircleTimeline.RELEASE_TICKS).alpha(), EPSILON);
        assertEquals(0, CircleTimeline.releasedFigure(CircleTimeline.RELEASE_TICKS).alpha(), EPSILON);
        assertEquals(0, CircleTimeline.releasedEmblem(CircleTimeline.RELEASE_TICKS).alpha(), EPSILON);
        assertEquals(0, CircleTimeline.shockwave(CircleTimeline.RELEASE_TICKS).alpha(), EPSILON);
    }

    @Test
    void fizzleFadesFromWhereTheCastBroke() {
        Layer atBreak = CircleTimeline.ring(0.6f);
        assertEquals(atBreak.alpha(), CircleTimeline.fizzled(atBreak, 0, 0.25f).alpha(), EPSILON);
        assertEquals(0, CircleTimeline.fizzled(atBreak, CircleTimeline.FIZZLE_TICKS, 0.25f).alpha(), EPSILON);
    }
}
