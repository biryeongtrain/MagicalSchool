package kim.biryeong.minigame.magic.spell;

import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something a spell throws: it moves a fixed distance every tick, sweeps that step for blocks and
 * targets, and calls {@link #impact} on the first thing it touches. Subclasses only draw it and decide
 * what the hit does. With a {@link #homing} target it turns towards it by {@link #turn} per tick.
 */
public abstract class Projectile extends SpriteScene {
    protected final LivingEntity caster;
    protected final double radius;
    private final int life;
    protected Vec3 position;
    protected Vec3 velocity;
    protected @Nullable LivingEntity homing;
    protected double turn;

    protected Projectile(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction, double speed, int life, double radius) {
        super(level, from);
        this.caster = caster;
        this.position = from;
        this.velocity = direction.normalize().scale(speed);
        this.life = life;
        this.radius = radius;
    }

    @Override
    protected final boolean update() {
        if (age > 0) {
            if (age > life) {
                expire();
                return false;
            }
            steer();
            Vec3 next = position.add(velocity);
            HitResult hit = age == 1 ? Targeting.launchSweep(level, caster, position, next, radius)
                    : Targeting.sweep(level, caster, position, next, radius);
            if (hit.getType() != HitResult.Type.MISS) {
                position = hit.getLocation();
                impact(hit);
                return false;
            }
            trail(position, next);
            position = next;
        }
        pose();
        return true;
    }

    private void steer() {
        if (homing == null || !homing.isAlive() || homing.level() != level) {
            return;
        }
        double speed = velocity.length();
        Vec3 want = Targeting.center(homing).subtract(position).normalize();
        Vec3 turned = velocity.normalize().lerp(want, turn);
        velocity = (turned.lengthSqr() < 1.0e-6 ? want : turned.normalize()).scale(speed);
    }

    /** Places the sprites at {@link #position}. Runs once per tick, after the move. */
    protected abstract void pose();

    /** The projectile touched a block or a target; it is removed afterwards. */
    protected abstract void impact(HitResult hit);

    /** Particles along one step of flight. */
    protected void trail(Vec3 from, Vec3 to) {
    }

    /** Reached the end of its life without touching anything. */
    protected void expire() {
    }
}
