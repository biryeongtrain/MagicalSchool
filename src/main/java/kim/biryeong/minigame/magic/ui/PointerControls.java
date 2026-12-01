package kim.biryeong.minigame.magic.ui;

/**
 * Screen-space pointer that integrates view-rotation deltas. The client shader adds
 * (live view - {@link #yaw()}/{@link #pitch()}) x {@link #PIXELS_PER_DEGREE} between server updates, so the
 * integration factor here MUST equal the shader's DISPLAYHUD_POINTER_PX (15).
 */
public final class PointerControls {
    public static final float PIXELS_PER_DEGREE = 15f;
    public static final float MIN_X = 24, MAX_X = 1896, MIN_Y = 24, MAX_Y = 1056;

    private float x = 960, y = 540, yaw, pitch;
    private boolean primed;

    public float x() { return x; }
    public float y() { return y; }
    /** The view rotation the current {@link #x()}/{@link #y()} belong to (pass to the pointer node). */
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    public void point(float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) return;
        this.x = Math.clamp(x, MIN_X, MAX_X);
        this.y = Math.clamp(y, MIN_Y, MAX_Y);
    }

    public void baseline(float yaw, float pitch) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        this.yaw = yaw; this.pitch = pitch; primed = true;
    }

    /** @return true when the pointer actually moved. The first call only records the baseline. */
    public boolean rotate(float yaw, float pitch) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
        if (!primed) { baseline(yaw, pitch); return false; }
        float dx = wrap(yaw - this.yaw), dy = pitch - this.pitch;
        baseline(yaw, pitch);
        float oldX = x, oldY = y;
        point(x + Math.clamp(dx, -90, 90) * PIXELS_PER_DEGREE, y + Math.clamp(dy, -90, 90) * PIXELS_PER_DEGREE);
        return Math.abs(x - oldX) + Math.abs(y - oldY) > .05;
    }

    private static float wrap(float value) { return ((value + 180) % 360 + 360) % 360 - 180; }
}
