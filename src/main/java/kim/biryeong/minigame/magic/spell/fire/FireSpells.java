package kim.biryeong.minigame.magic.spell.fire;

import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Projectile;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.Targeting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The fire school after Ignis: few, slow, heavy shots. Every one of them is a projectile that can be
 * dodged, which is what pays for the damage.
 */
public final class FireSpells {
    private static final SpellElement FIRE = SpellElement.FIRE;
    public static final float FLAMMA_DAMAGE = 14;
    public static final float PHOENIX_CENTRE = 18;
    public static final float PHOENIX_EDGE = 9;
    public static final float PHOENIX_RADIUS = 3;
    public static final float SOL_DIRECT = 32;
    public static final float SOL_SPLASH = 12;
    public static final float SOL_RADIUS = 4;

    private FireSpells() {
    }

    public static void flamma(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        new Lance(level, caster, circle.muzzle(), Spells.aimFrom(level, caster, circle, 44)).start();
        Targeting.sound(level, circle.muzzle(), SoundEvents.BLAZE_SHOOT, 1.0f, 1.3f);
        Targeting.sound(level, circle.muzzle(), SoundEvents.TRIDENT_THROW.value(), 1.0f, 0.6f);
    }

    public static void phoenix(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        new Phoenix(level, caster, circle.muzzle(), Spells.aimFrom(level, caster, circle, 42)).start();
        Targeting.sound(level, circle.muzzle(), SoundEvents.BLAZE_SHOOT, 1.2f, 0.6f);
        Targeting.sound(level, circle.muzzle(), SoundEvents.PHANTOM_FLAP, 1.4f, 0.7f);
    }

    public static void sol(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        new Sun(level, caster, circle.muzzle(), Spells.aimFrom(level, caster, circle, 38)).start();
        Targeting.sound(level, circle.muzzle(), SoundEvents.BLAZE_SHOOT, 1.5f, 0.4f);
        Targeting.sound(level, circle.muzzle(), SoundEvents.BEACON_POWER_SELECT, 1.4f, 0.5f);
    }

    private static @Nullable LivingEntity struck(HitResult hit) {
        return hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity living ? living : null;
    }

    private static Vec3 lifted(HitResult hit, double lift) {
        Vec3 surface = Targeting.surfaceNormal(hit);
        return surface != null ? hit.getLocation().add(surface.scale(lift)) : hit.getLocation();
    }

    private static Frame ringPlane(HitResult hit) {
        Vec3 surface = Targeting.surfaceNormal(hit);
        return Frame.facing(surface != null ? surface : new Vec3(0, 1, 0));
    }

    /** Flamma: a fast spear of fire, one target, no splash. */
    static final class Lance extends Projectile {
        private final Frame frame;
        private final SpriteLayer sheath;
        private final SpriteLayer sheathCross;
        private final SpriteLayer core;
        private final SpriteLayer coreCross;
        private final SpriteLayer head;
        private final SpriteLayer glow;

        Lance(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
            super(level, caster, from, direction, 1.8, 26, 0.3);
            this.frame = Frame.along(direction);
            this.sheath = plane("beam", FIRE.mid, 1);
            this.sheathCross = plane("beam", FIRE.mid, 1);
            this.core = plane("beam", FIRE.core, 1);
            this.coreCross = plane("beam", FIRE.core, 1);
            this.head = camera("flare", FIRE.core, 1);
            this.glow = camera("glow", FIRE.mid, 1);
        }

        @Override
        protected void pose() {
            float grow = Math.min(1, (age + 1) / 3f);
            float length = 2.6f * grow;
            Vec3 middle = offset(position.subtract(velocity.normalize().scale(length * 0.5)));
            sheath.pose(middle, frame.orientation(), 0, 0.6f, length, 1);
            sheathCross.pose(middle, frame.turned(Math.PI / 2).orientation(), 0, 0.6f, length, 1);
            core.pose(middle, frame.turned(Math.PI / 4).orientation(), 0, 0.22f, length * 0.9f, 1);
            coreCross.pose(middle, frame.turned(3 * Math.PI / 4).orientation(), 0, 0.22f, length * 0.9f, 1);
            head.pose(offset(position), age * 0.8f, 0.9f, 0.1f, 1);
            glow.pose(offset(position), 0, 1.4f, 0, 1);
        }

        @Override
        protected void trail(Vec3 from, Vec3 to) {
            Particles.line(level, ParticleTypes.FLAME, from, to, 0.45, 0.04);
        }

        @Override
        protected void impact(HitResult hit) {
            Vec3 at = lifted(hit, 0.2);
            LivingEntity target = struck(hit);
            if (target != null) {
                Targeting.damage(level, caster, target, FLAMMA_DAMAGE, false, School.FIRE);
                Statuses.ignite(caster, target, 3);
                Targeting.push(target, velocity.normalize().scale(0.45).add(0, 0.15, 0));
            }
            Burst.spawn(level, at, FIRE, 1.6f, ringPlane(hit));
            Particles.sphere(level, ParticleTypes.FLAME, at, 18, 0.25);
            Targeting.sound(level, at, SoundEvents.FIRECHARGE_USE, 1.2f, 0.9f);
            Targeting.sound(level, at, SoundEvents.TRIDENT_HIT, 1.0f, 0.6f);
        }
    }

    /** Phoenix: a slow firebird with beating wings that explodes in a wide blast. */
    static final class Phoenix extends Projectile {
        private final Frame frame;
        private final SpriteLayer glow;
        private final SpriteLayer body;
        private final SpriteLayer heart;
        private final SpriteLayer leftWing;
        private final SpriteLayer rightWing;

        Phoenix(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
            super(level, caster, from, direction, 0.85, 50, 0.6);
            this.frame = Frame.facing(direction);
            this.glow = camera("glow", FIRE.mid, 1);
            this.body = camera("orb", 0xFF8A2A, 1);
            this.heart = camera("orb", FIRE.core, 1);
            this.leftWing = plane("swirl", 0xFFB04A, 1);
            this.rightWing = plane("swirl", 0xFFB04A, 1);
        }

        @Override
        protected void pose() {
            float flap = 0.45f * Mth.sin(age * 0.9f);
            float open = Math.min(1, (age + 1) / 4f);
            glow.pose(offset(position), 0, 2.6f, 0, 1);
            body.pose(offset(position), age * 0.4f, 1.25f, 0.08f, 1);
            heart.pose(offset(position), 0, 0.65f, 0.16f, 1);
            // The swirl is a crescent on the right half of its sprite: turned upward it is a raised wing.
            rightWing.pose(offset(frame.point(position, 0.35, 0.1, -0.05)), frame.orientation(), Mth.HALF_PI * 0.6f + flap,
                    2.6f * open, 2.6f * open, 1);
            leftWing.pose(offset(frame.point(position, -0.35, 0.1, -0.05)), frame.orientation(), Mth.PI - Mth.HALF_PI * 0.6f - flap,
                    2.6f * open, 2.6f * open, 1);
        }

        @Override
        protected void trail(Vec3 from, Vec3 to) {
            Particles.line(level, ParticleTypes.FLAME, from, to, 0.25, 0.25);
            Particles.line(level, ParticleTypes.SMALL_FLAME, from, to, 0.3, 0.45);
            if (age % 3 == 0) {
                Particles.burst(level, ParticleTypes.LAVA, from, 1, 0.2, 0);
            }
        }

        @Override
        protected void impact(HitResult hit) {
            Vec3 at = lifted(hit, 0.3);
            for (LivingEntity near : Targeting.inSphere(level, caster, at, PHOENIX_RADIUS)) {
                Vec3 away = Targeting.center(near).subtract(at);
                double t = Mth.clamp(away.length() / PHOENIX_RADIUS, 0, 1);
                Targeting.damage(level, caster, near, (float) Mth.lerp(t, PHOENIX_CENTRE, PHOENIX_EDGE), true, School.FIRE);
                Statuses.ignite(caster, near, 4);
                Vec3 out = away.lengthSqr() < 1.0e-4 ? velocity.normalize() : away.normalize();
                Targeting.push(near, out.scale(1.0).add(0, 0.45, 0));
            }
            Burst.spawn(level, at, FIRE, PHOENIX_RADIUS, ringPlane(hit));
            Particles.sphere(level, ParticleTypes.FLAME, at, 40, 0.35);
            Particles.sphere(level, ParticleTypes.SMALL_FLAME, at, 24, 0.22);
            Particles.burst(level, ParticleTypes.LAVA, at, 8, 0.4, 0);
            Targeting.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 1.8f, 0.8f);
            Targeting.sound(level, at, SoundEvents.PHANTOM_DEATH, 1.0f, 1.4f);
        }
    }

    /** Sol: a small sun drifting towards the aim point. Whatever it touches takes the full heat. */
    static final class Sun extends Projectile {
        private final SpriteLayer halo;
        private final SpriteLayer corona;
        private final SpriteLayer body;
        private final SpriteLayer heart;
        private final SpriteLayer flare;

        Sun(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
            super(level, caster, from, direction, 0.55, 72, 0.9);
            this.halo = camera("glow", FIRE.mid, 1);
            this.corona = camera("ring", 0xFFC060, 1);
            this.body = camera("orb", 0xFFA030, 1);
            this.heart = camera("orb", FIRE.core, 1);
            this.flare = camera("flare", FIRE.core, 1);
        }

        @Override
        protected void pose() {
            float grow = Math.min(1, (age + 1) / 6f);
            float beat = 1 + 0.08f * Mth.sin(age * 0.6f);
            halo.pose(offset(position), 0, 4.2f * grow * beat, 0, 1);
            corona.pose(offset(position), age * 0.05f, 3.2f * grow * (1.05f - 0.05f * beat), 0.04f, 1);
            body.pose(offset(position), age * 0.2f, 2.0f * grow, 0.08f, 1);
            heart.pose(offset(position), 0, 1.1f * grow * beat, 0.16f, 1);
            flare.pose(offset(position), -age * 0.15f, 3.0f * grow, 0.2f, 1);
        }

        @Override
        protected void trail(Vec3 from, Vec3 to) {
            Particles.burst(level, ParticleTypes.FLAME, from, 6, 0.6, 0.02);
            if (age % 2 == 0) {
                Particles.burst(level, ParticleTypes.LAVA, from, 1, 0.5, 0);
            }
            if (age % 10 == 0) {
                Targeting.sound(level, from, SoundEvents.FIRE_AMBIENT, 2.0f, 0.6f);
            }
        }

        @Override
        protected void impact(HitResult hit) {
            Vec3 at = lifted(hit, 0.5);
            LivingEntity direct = struck(hit);
            if (direct != null) {
                Targeting.damage(level, caster, direct, SOL_DIRECT, false, School.FIRE);
                Statuses.ignite(caster, direct, 5);
            }
            for (LivingEntity near : Targeting.inSphere(level, caster, at, SOL_RADIUS)) {
                if (near != direct) {
                    Targeting.damage(level, caster, near, SOL_SPLASH, true, School.FIRE);
                }
                Statuses.ignite(caster, near, 5);
                Vec3 away = Targeting.center(near).subtract(at);
                Targeting.push(near, (away.lengthSqr() < 1.0e-4 ? new Vec3(0, 1, 0) : away.normalize()).scale(0.8).add(0, 0.35, 0));
            }
            Burst.spawn(level, at, FIRE, SOL_RADIUS, ringPlane(hit));
            Burst.spawn(level, at, FIRE, SOL_RADIUS * 0.55f, Frame.facing(new Vec3(0.3, 1, 0.2)));
            Particles.sphere(level, ParticleTypes.FLAME, at, 60, 0.45);
            Particles.sphere(level, ParticleTypes.SMALL_FLAME, at, 40, 0.28);
            Particles.burst(level, ParticleTypes.LAVA, at, 16, 0.8, 0);
            Particles.burst(level, ParticleTypes.LARGE_SMOKE, at, 14, SOL_RADIUS * 0.3, 0.04);
            Targeting.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 2.4f, 0.55f);
            Targeting.sound(level, at, SoundEvents.FIRECHARGE_USE, 2.0f, 0.4f);
        }
    }
}
