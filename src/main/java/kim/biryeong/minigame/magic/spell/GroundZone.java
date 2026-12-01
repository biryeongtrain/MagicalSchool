package kim.biryeong.minigame.magic.spell;

import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * An effect that holds an area of ground for a while: blizzards, storms, quakes, sanctuaries. It opens
 * over a few ticks, calls {@link #pulse} on each tick of its {@link #duration} and closes again.
 * Decals lie flat on the ground, a few hundredths of a block above it so they do not flicker.
 */
public abstract class GroundZone extends SpriteScene {
    private static final int OPEN_TICKS = 6;
    private static final int CLOSE_TICKS = 8;
    protected static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));

    protected final LivingEntity caster;
    protected final Vec3 center;
    protected final float radius;
    protected final int duration;

    protected GroundZone(ServerLevel level, LivingEntity caster, Vec3 center, float radius, int duration) {
        super(level, center);
        this.caster = caster;
        this.center = center;
        this.radius = radius;
        this.duration = duration;
    }

    @Override
    protected final boolean update() {
        if (age > duration + CLOSE_TICKS) {
            return false;
        }
        float open;
        if (age < OPEN_TICKS) {
            open = Ease.outCubic((age + 1) / (float) OPEN_TICKS);
        } else if (age > duration) {
            open = 1 - Ease.inQuad((age - duration) / (float) CLOSE_TICKS);
        } else {
            open = 1;
        }
        if (age > 0 && age <= duration) {
            pulse(age);
        }
        pose(open);
        return true;
    }

    /** One tick of the zone's work, 1..duration. */
    protected abstract void pulse(int tick);

    /** Places the sprites; {@code open} rises 0..1 at the start and falls back at the end. */
    protected abstract void pose(float open);

    protected final void decal(SpriteLayer layer, float diameter, float spin, double lift, float alpha) {
        layer.pose(offset(center.add(0, lift, 0)), FLAT.orientation(), spin, diameter, diameter, alpha);
    }

    /** A random point on the ground inside the zone. */
    protected final Vec3 randomPoint(double within) {
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        double r = Math.sqrt(level.getRandom().nextDouble()) * within;
        return center.add(Math.cos(a) * r, 0, Math.sin(a) * r);
    }
}
