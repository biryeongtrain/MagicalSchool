package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.Burst;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * An enemy attack warning drawn the way players' own spells are drawn (design doc 6.1): a magic circle on the
 * ground shows the area, a ring filling it from the centre shows the time left. When the ring reaches the edge the
 * attack lands ({@link #onFire}). One telegraph may cover several circles (a line is a row of them). Cancelling it
 * (the caster was frozen or silenced) fades it out without firing.
 *
 * <p>Enemy magic must never be mistaken for a friend's: the circle keeps the school's shape (so the attack is still
 * readable) but is tinted toward a hostile red, the filling ring and the landing burst are red, and a pulsing red
 * rim marks the edge of the danger zone. Player spells never use this red.
 */
public final class Telegraph extends SpriteScene {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final int FADE = 6;
    /** The hostile palette: near-white pink core, saturated red, dark blood edge. */
    public static final int HOSTILE_CORE = 0xFFD2C8, HOSTILE_MID = 0xFF2E24, HOSTILE_EDGE = 0x5A0808;
    /** How much of the circle's tint is the hostile red (the rest keeps a hint of the school). */
    private static final float RED_SHARE = 0.72f;

    private final List<Vec3> centers;
    private final float radius;
    private final int windup;
    private final BooleanSupplier canFire;
    private final Runnable onFire;
    private final List<SpriteLayer[]> layers = new ArrayList<>();
    private boolean cancelled;
    private int endedAt = -1;

    private Telegraph(ServerLevel level, List<Vec3> centers, float radius, int windup, SpellElement element, String circle,
                      BooleanSupplier canFire, Runnable onFire) {
        super(level, centers.getFirst());
        this.centers = List.copyOf(centers);
        this.radius = radius;
        this.windup = windup;
        this.canFire = canFire;
        this.onFire = onFire;
        for (int i = 0; i < centers.size(); i++) {
            layers.add(new SpriteLayer[]{
                    plane(circle, mix(element.mid, HOSTILE_MID, RED_SHARE), SMOOTH),
                    plane("ring", HOSTILE_MID, SMOOTH),
                    plane("glow", HOSTILE_MID, SMOOTH),
                    plane("ring", 0xFF4A3A, SMOOTH)});
        }
    }

    /** Starts a warning over {@code centers} (on the ground) that fires after {@code windup} ticks. */
    public static Telegraph show(ServerLevel level, List<Vec3> centers, float radius, int windup, SpellElement element,
                                 String circle, Runnable onFire) {
        return show(level, centers, radius, windup, element, circle, () -> true, onFire);
    }

    static Telegraph show(ServerLevel level, List<Vec3> centers, float radius, int windup, SpellElement element,
                          String circle, BooleanSupplier canFire, Runnable onFire) {
        Telegraph telegraph = new Telegraph(level, centers, radius, windup, element, circle, canFire, onFire);
        telegraph.start();
        return telegraph;
    }

    public List<Vec3> centers() {
        return centers;
    }

    public float radius() {
        return radius;
    }

    /** True if {@code point} is inside any of the circles (horizontally, within 2.5 blocks of height). */
    public boolean covers(Vec3 point) {
        for (Vec3 c : centers) {
            double dx = point.x - c.x, dz = point.z - c.z;
            if (dx * dx + dz * dz <= radius * radius && Math.abs(point.y - c.y) < 2.5) {
                return true;
            }
        }
        return false;
    }

    /** Stops the warning without the attack. */
    public void cancel() {
        if (!cancelled && endedAt < 0) {
            cancelled = true;
            endedAt = age;
        }
    }

    public boolean cancelled() {
        return cancelled;
    }

    boolean windingUp() {
        return endedAt < 0 && !isDiscarded();
    }

    @Override
    protected boolean update() {
        if (endedAt >= 0) {
            float fade = 1 - (age - endedAt) / (float) FADE;
            if (fade <= 0) {
                return false;
            }
            pose(cancelled ? 0.6f : 1, fade * (cancelled ? 0.5f : 1));
            return true;
        }
        float t = Math.min(1, age / (float) windup);
        pose(Ease.outCubic(t), Math.min(1, age / 4f));
        if (age >= windup) {
            if (!canFire.getAsBoolean()) {
                cancel();
                return true;
            }
            endedAt = age;
            for (Vec3 c : centers) {
                Burst.spawn(level, c.add(0, 0.15, 0), HOSTILE_CORE, HOSTILE_MID, radius, FLAT);
            }
            onFire.run();
        }
        return true;
    }

    private void pose(float fill, float alpha) {
        float d = radius * 2;
        for (int i = 0; i < centers.size(); i++) {
            SpriteLayer[] l = layers.get(i);
            Vec3 at = offset(centers.get(i));
            float spin = age * 0.03f;
            l[0].pose(at.add(0, 0.04, 0), FLAT.orientation(), spin, d, d, 0.85f * alpha);
            l[1].pose(at.add(0, 0.06, 0), FLAT.orientation(), 0, d * fill, d * fill, alpha);
            l[2].pose(at.add(0, 0.05, 0), FLAT.orientation(), 0, d * 0.9f, d * 0.9f, 0.45f * alpha * (0.4f + 0.6f * fill));
            // The danger rim: always at the full edge, pulsing faster as the attack nears.
            float pulse = 0.65f + 0.35f * (float) Math.sin(age * (0.35f + 0.5f * fill));
            l[3].pose(at.add(0, 0.07, 0), FLAT.orientation(), 0, d * 1.02f, d * 1.02f, alpha * pulse);
        }
    }

    /** {@code a} blended toward {@code b} by {@code t}, per channel. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return r << 16 | g << 8 | bl;
    }
}
