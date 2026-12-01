package kim.biryeong.minigame.magic.spell.fire;

import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;

import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Ignis: a ball of fire that flies straight and explodes on the first thing it touches. */
public final class Fireball extends SpriteScene {
    private static final SpellElement ELEMENT = SpellElement.FIRE;
    private static final double SPEED = 1.1;
    private static final int LIFE_TICKS = 44;
    private static final float DIRECT_DAMAGE = 8;
    private static final float SPLASH_DAMAGE = 6;
    public static final float BLAST_RADIUS = 3.5f;

    private final LivingEntity caster;
    private final Vec3 velocity;
    private final SpriteLayer glow;
    private final SpriteLayer body;
    private final SpriteLayer heart;
    private Vec3 position;

    private Fireball(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        super(level, from);
        this.caster = caster;
        this.position = from;
        this.velocity = direction.normalize().scale(SPEED);
        this.glow = camera("glow", ELEMENT.mid, 1);
        this.body = camera("orb", 0xFF8A2A, 1);
        this.heart = camera("orb", ELEMENT.core, 1);
    }

    public static void launch(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        new Fireball(level, caster, from, direction).start();
        Targeting.sound(level, from, SoundEvents.BLAZE_SHOOT, 1.0f, 0.8f);
        Targeting.sound(level, from, SoundEvents.FIRECHARGE_USE, 0.9f, 0.7f);
    }

    @Override
    protected boolean update() {
        if (age > 0 && !fly()) {
            return false;
        }
        float throb = 1 + 0.12f * Mth.sin(age * 1.3f);
        glow.pose(offset(position), 0, 1.7f * throb, 0, 1);
        body.pose(offset(position), age * 0.5f, 0.95f * throb, 0.08f, 1);
        heart.pose(offset(position), 0, 0.5f * throb, 0.16f, 1);
        return true;
    }

    private boolean fly() {
        if (age > LIFE_TICKS) {
            Particles.burst(level, ParticleTypes.SMOKE, position, 10, 0.2, 0.03);
            return false;
        }
        Vec3 next = position.add(velocity);
        HitResult hit = age == 1 ? Targeting.launchSweep(level, caster, position, next, 0.35)
                : Targeting.sweep(level, caster, position, next, 0.35);
        if (hit.getType() != HitResult.Type.MISS) {
            explode(hit);
            return false;
        }
        // A tail of fire with a thread of smoke behind the ball.
        Particles.line(level, ParticleTypes.SMALL_FLAME, position, next, 0.3, 0.07);
        if (age % 2 == 0) {
            Particles.burst(level, ParticleTypes.SMOKE, position, 1, 0.08, 0.01);
        }
        position = next;
        return true;
    }

    private void explode(HitResult hit) {
        Vec3 at = hit.getLocation();
        Vec3 surface = Targeting.surfaceNormal(hit);
        // Lift the blast off the surface so its sprites are not cut in half by the block.
        Vec3 blast = surface != null ? at.add(surface.scale(0.25)) : at;
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity struck) {
            Targeting.damage(level, caster, struck, DIRECT_DAMAGE, false, School.FIRE);
            Statuses.ignite(caster, struck, 4);
        }
        for (LivingEntity near : Targeting.inSphere(level, caster, blast, BLAST_RADIUS)) {
            Vec3 away = Targeting.center(near).subtract(blast);
            double falloff = 1 - Mth.clamp(away.length() / BLAST_RADIUS, 0, 1) * 0.6;
            Targeting.damage(level, caster, near, (float) (SPLASH_DAMAGE * falloff), true, School.FIRE);
            Statuses.ignite(caster, near, 3);
            Targeting.push(near, away.normalize().scale(0.6 * falloff).add(0, 0.25, 0));
        }

        // Against a wall the shockwave spreads over the wall; around a creature it spreads level with the ground.
        Burst.spawn(level, blast, ELEMENT, BLAST_RADIUS, Frame.facing(surface != null ? surface : new Vec3(0, 1, 0)));
        Particles.sphere(level, ParticleTypes.FLAME, blast, 24, 0.3);
        Particles.sphere(level, ParticleTypes.SMALL_FLAME, blast, 16, 0.18);
        Particles.burst(level, ParticleTypes.LAVA, blast, 5, 0.3, 0);
        Particles.burst(level, ParticleTypes.LARGE_SMOKE, blast, 8, BLAST_RADIUS * 0.2, 0.03);
        Targeting.sound(level, blast, SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 0.75f);
        Targeting.sound(level, blast, SoundEvents.FIRECHARGE_USE, 1.2f, 0.5f);
    }
}
