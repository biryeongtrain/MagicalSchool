package kim.biryeong.minigame.magic.fx;

import static kim.biryeong.minigame.magic.fx.Ease.backOut;
import static kim.biryeong.minigame.magic.fx.Ease.inQuad;
import static kim.biryeong.minigame.magic.fx.Ease.lerp;
import static kim.biryeong.minigame.magic.fx.Ease.outCubic;
import static kim.biryeong.minigame.magic.fx.Ease.outExpo;
import static kim.biryeong.minigame.magic.fx.Ease.pulse;
import static kim.biryeong.minigame.magic.fx.Ease.window;

/**
 * How a magic circle builds up over a cast and how it ends. Pure functions of the cast progress, so the
 * choreography can be tested without a server.
 *
 * <p>The circle assembles from the inside out: the emblem ignites, the figure unfolds around it, the rune
 * ring closes in from outside, and in the last fifth everything winds up for the release.
 */
public final class CircleTimeline {
    /** Ticks the circle stays visible after its spell is released. */
    public static final int RELEASE_TICKS = 10;
    /** Ticks a broken circle takes to fall apart. */
    public static final int FIZZLE_TICKS = 7;

    private static final float EMBLEM_END = 0.18f;
    private static final float FIGURE_START = 0.12f;
    private static final float FIGURE_END = 0.55f;
    private static final float RING_START = 0.38f;
    private static final float RING_END = 0.85f;
    private static final float WINDUP_START = 0.80f;

    private CircleTimeline() {
    }

    /** Size and opacity of one layer; size is a factor of the layer's resting size. */
    public record Layer(float size, float alpha) {
        static final Layer HIDDEN = new Layer(0, 0);
    }

    public static Layer emblem(float progress) {
        float appear = window(progress, 0, EMBLEM_END);
        float beat = pulse(window(progress, WINDUP_START, 1), 0.7f);
        return new Layer(backOut(appear) * (1 + 0.25f * beat), outCubic(window(progress, 0, 0.08f)));
    }

    public static Layer figure(float progress) {
        float unfold = outCubic(window(progress, FIGURE_START, FIGURE_END));
        return new Layer(lerp(0.5f, 1, unfold), outCubic(window(progress, FIGURE_START, 0.45f)));
    }

    public static Layer ring(float progress) {
        float close = outCubic(window(progress, RING_START, RING_END));
        return new Layer(lerp(1.35f, 1, close), outCubic(window(progress, RING_START, 0.75f)));
    }

    /** 0 until the last fifth of the cast, then rises to 1: drives glow, spin-up and gathering sparks. */
    public static float windup(float progress) {
        return inQuad(window(progress, WINDUP_START, 1));
    }

    /** Extra spin while a layer is still settling into place, 1 → 0. */
    public static float figureUnrest(float progress) {
        return 1 - outCubic(window(progress, FIGURE_START, FIGURE_END));
    }

    public static float ringUnrest(float progress) {
        return 1 - outCubic(window(progress, RING_START, RING_END));
    }

    /** True while the rune ring is being drawn: sparks trace its circumference. */
    public static boolean tracing(float progress) {
        return progress >= RING_START && progress < RING_END;
    }

    // After the release: the ring is thrown outwards, the figure recoils, the emblem bursts.

    public static Layer releasedRing(int ticks) {
        float t = (float) ticks / RELEASE_TICKS;
        return new Layer(1 + 0.4f * outExpo(t), 1 - inQuad(t));
    }

    public static Layer releasedFigure(int ticks) {
        float t = ticks / (RELEASE_TICKS * 0.7f);
        return t >= 1 ? Layer.HIDDEN : new Layer(1 - 0.22f * outCubic(t), 1 - inQuad(t));
    }

    /** The emblem swells behind the muzzle flash and is gone when the flash is; it does not fade. */
    public static Layer releasedEmblem(int ticks) {
        float t = ticks / 3f;
        return t >= 1 ? Layer.HIDDEN : new Layer(1.25f + 0.5f * outExpo(t), 1);
    }

    /** The shockwave that leaves the circle on release; size is in circle diameters. */
    public static Layer shockwave(int ticks) {
        float t = ticks / 6f;
        return t >= 1 ? Layer.HIDDEN : new Layer(lerp(0.35f, 1.9f, outExpo(t)), 1 - inQuad(t));
    }

    public static Layer fizzled(Layer atBreak, int ticks, float drift) {
        float t = (float) ticks / FIZZLE_TICKS;
        return new Layer(atBreak.size * (1 + drift * outCubic(t)), atBreak.alpha * (1 - outCubic(t)));
    }
}
