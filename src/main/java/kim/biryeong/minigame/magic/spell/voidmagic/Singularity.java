package kim.biryeong.minigame.magic.spell.voidmagic;

import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;

import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Nox: a slow dark sphere that stops where it lands, drags everything nearby towards itself for a few
 * seconds and then collapses. Unlike the other spells nothing flies outwards until the very end:
 * every particle and every ring moves inwards.
 */
public final class Singularity extends SpriteScene {
    private static final SpellElement ELEMENT = SpellElement.VOID;
    private static final double SPEED = 0.45;
    private static final int TRAVEL_TICKS = 28;
    private static final int PULL_TICKS = 50;
    private static final int COLLAPSE_TICKS = 4;
    public static final float PULL_RADIUS = 6;
    private static final float CRUSH_RADIUS = 2.2f;
    public static final float COLLAPSE_RADIUS = 3.5f;
    private static final float CRUSH_DAMAGE = 1.5f;
    private static final float COLLAPSE_DAMAGE = 9;

    private enum Phase { TRAVEL, PULL, COLLAPSE }

    private final LivingEntity caster;
    private final Vec3 velocity;
    private final RandomSource random;
    private final SpriteLayer halo;
    private final SpriteLayer sphere;
    private final SpriteLayer disk;
    private final SpriteLayer innerDisk;
    private Phase phase = Phase.TRAVEL;
    private int phaseTicks;
    private Vec3 position;

    private Singularity(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        super(level, from);
        this.caster = caster;
        this.position = from;
        this.velocity = direction.normalize().scale(SPEED);
        this.random = level.getRandom();
        this.halo = camera("glow", ELEMENT.mid, SMOOTH);
        this.sphere = camera("void_orb", 0xFFFFFF, SMOOTH);
        this.disk = plane("orbit", ELEMENT.mid, SMOOTH);
        this.innerDisk = plane("orbit", ELEMENT.core, SMOOTH);
    }

    public static void launch(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        new Singularity(level, caster, from, direction).start();
        Targeting.sound(level, from, SoundEvents.ILLUSIONER_PREPARE_MIRROR, 1.0f, 0.6f);
        Targeting.sound(level, from, SoundEvents.WARDEN_SONIC_CHARGE, 0.6f, 1.7f);
    }

    @Override
    protected boolean update() {
        if (age > 0) {
            phaseTicks++;
            boolean alive = switch (phase) {
                case TRAVEL -> travel();
                case PULL -> pull();
                case COLLAPSE -> collapse();
            };
            if (!alive) {
                return false;
            }
        }
        pose();
        return true;
    }

    private boolean travel() {
        Vec3 next = position.add(velocity);
        HitResult hit = age == 1 ? Targeting.launchSweep(level, caster, position, next, 0.3)
                : Targeting.sweep(level, caster, position, next, 0.3);
        if (hit.getType() != HitResult.Type.MISS || phaseTicks >= TRAVEL_TICKS) {
            // Stop just short of what was hit so the sphere does not sink into a wall.
            position = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation().subtract(velocity.normalize().scale(0.6));
            enter(Phase.PULL);
            Targeting.sound(level, position, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.2f, 0.5f);
            return true;
        }
        position = next;
        Particles.burst(level, ParticleTypes.REVERSE_PORTAL, position, 2, 0.12, 0.01);
        inflow(2, 1.6);
        return true;
    }

    private boolean pull() {
        if (phaseTicks >= PULL_TICKS) {
            enter(Phase.COLLAPSE);
            Targeting.sound(level, position, SoundEvents.WARDEN_SONIC_CHARGE, 1.0f, 2.0f);
            return true;
        }
        for (LivingEntity near : Targeting.inSphere(level, caster, position, PULL_RADIUS)) {
            Vec3 inward = position.subtract(Targeting.center(near));
            double distance = inward.length();
            if (distance > 0.4) {
                // Stronger close to the centre; never enough on its own to pin a walking player.
                Targeting.push(near, inward.normalize().scale(0.04 + 0.09 * (1 - distance / PULL_RADIUS)));
            }
            if (phaseTicks % 10 == 0 && distance <= CRUSH_RADIUS) {
                Targeting.damage(level, caster, near, CRUSH_DAMAGE, true, School.VOID);
            }
        }
        inflow(5, PULL_RADIUS * 0.6);
        if (phaseTicks % 3 == 0) {
            // Marks how far the pull reaches.
            Particles.ring(level, ELEMENT.spark, position, new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                    PULL_RADIUS, 8, phaseTicks * 0.3, -0.02);
        }
        if (phaseTicks % 20 == 1) {
            Targeting.sound(level, position, SoundEvents.PORTAL_AMBIENT, 0.5f, 0.6f);
        }
        return true;
    }

    private boolean collapse() {
        if (phaseTicks < COLLAPSE_TICKS) {
            inflow(10, COLLAPSE_RADIUS);
            return true;
        }
        for (LivingEntity near : Targeting.inSphere(level, caster, position, COLLAPSE_RADIUS)) {
            Vec3 away = Targeting.center(near).subtract(position);
            Targeting.damage(level, caster, near, COLLAPSE_DAMAGE, true, School.VOID);
            Targeting.push(near, away.normalize().scale(0.9).add(0, 0.3, 0));
        }
        Burst.spawn(level, position, ELEMENT, COLLAPSE_RADIUS, Frame.facing(new Vec3(0, 1, 0)));
        Particles.sphere(level, ParticleTypes.REVERSE_PORTAL, position, 40, 0.5);
        Targeting.sound(level, position, SoundEvents.WARDEN_SONIC_BOOM, 1.2f, 1.3f);
        Targeting.sound(level, position, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 1.2f, 0.6f);
        return false;
    }

    /** Portal particles are born at an offset and fall into the point they are sent to. */
    private void inflow(int count, double fromDistance) {
        for (int i = 0; i < count; i++) {
            Vec3 direction = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian()).normalize();
            Particles.shoot(level, ParticleTypes.PORTAL, position, direction.scale(fromDistance));
        }
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void pose() {
        float size = switch (phase) {
            case TRAVEL -> 1.1f * Ease.backOut(Math.min(1, (age + 1) / 4f));
            // Swells while it feeds, so the collapse is expected.
            case PULL -> Ease.lerp(1.1f, 1.8f, (float) phaseTicks / PULL_TICKS) * (1 + 0.06f * Mth.sin(age * 0.5f));
            case COLLAPSE -> 1.8f * (1 - Ease.inQuad((float) phaseTicks / COLLAPSE_TICKS)) + 0.15f;
        };
        Vec3 at = offset(position);
        halo.pose(at, 0, size * 2.4f, -0.1f, 1);
        sphere.pose(at, -age * 0.08f, size, 0, 1);
        // Two tilted rings whose axes circle the vertical in opposite directions, like a gyroscope.
        disk.pose(at, tilted(1.15, age * 0.21).orientation(), 0, size * 2.3f, size * 2.3f, 1);
        innerDisk.pose(at, tilted(0.7, -age * 0.33).orientation(), 0, size * 1.7f, size * 1.7f, 1);
    }

    private static Frame tilted(double tilt, double around) {
        return Frame.facing(new Vec3(Math.sin(tilt) * Math.cos(around), Math.cos(tilt), Math.sin(tilt) * Math.sin(around)));
    }
}
