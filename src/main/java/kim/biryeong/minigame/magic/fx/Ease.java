package kim.biryeong.minigame.magic.fx;

/** Animation curves. Input and output are 0..1 unless noted; every function clamps its input. */
public final class Ease {
    private Ease() {
    }

    public static float clamp01(float t) {
        return t < 0 ? 0 : (t > 1 ? 1 : t);
    }

    /** Progress of {@code t} through the window {@code [from, to]}: 0 before it, 1 after it. */
    public static float window(float t, float from, float to) {
        return clamp01((t - from) / (to - from));
    }

    public static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    public static float inQuad(float t) {
        t = clamp01(t);
        return t * t;
    }

    public static float outCubic(float t) {
        float u = 1 - clamp01(t);
        return 1 - u * u * u;
    }

    /** Most of the change happens in the first fifth: explosions and shockwaves. */
    public static float outExpo(float t) {
        t = clamp01(t);
        return t >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * t);
    }

    public static float inOutSine(float t) {
        return (float) (-(Math.cos(Math.PI * clamp01(t)) - 1) / 2);
    }

    /** Overshoots to about 1.1 before settling on 1: things that pop into existence. */
    public static float backOut(float t) {
        float u = clamp01(t) - 1;
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    /** 0 → 1 → 0 with the maximum at {@code peak}. */
    public static float pulse(float t, float peak) {
        t = clamp01(t);
        return t < peak ? outCubic(t / peak) : 1 - inQuad((t - peak) / (1 - peak));
    }
}
