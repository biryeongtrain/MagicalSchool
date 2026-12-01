package kim.biryeong.minigame.magic.spell.frost;

import kim.biryeong.minigame.magic.spell.School;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.GroundZone;
import kim.biryeong.minigame.magic.spell.Projectile;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The frost school: little damage up front, then chill, frostbite and freezing do the work. */
public final class FrostSpells {
    private static final SpellElement FROST = SpellElement.FROST;
    public static final int FRIGOR_FROSTBITE_TICKS = 120;
    public static final float FRIGOR_FROSTBITE_DAMAGE = 2;
    public static final float NIVIS_RADIUS = 4;
    public static final int NIVIS_TICKS = 100;
    public static final float HIEMS_RADIUS = 5;
    public static final int HIEMS_FREEZE_TICKS = 60;
    public static final float HIEMS_SHATTER = 10;

    private FrostSpells() {
    }

    /** Frigor: a seeking orb of frost locked on the target nearest the crosshair when it is cast. */
    public static void frigor(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 from = circle.muzzle();
        List<LivingEntity> seen = Targeting.inCone(level, caster, from, caster.getViewVector(1), 25, 30);
        LivingEntity target = seen.stream()
                .min((a, b) -> Double.compare(angle(caster, from, a), angle(caster, from, b)))
                .orElse(null);
        var orb = new Seeker(level, caster, from, caster.getViewVector(1), target);
        orb.start();
        Targeting.sound(level, from, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f, 1.8f);
        Targeting.sound(level, from, SoundEvents.SNOW_GOLEM_SHOOT, 1.0f, 0.7f);
    }

    private static double angle(LivingEntity caster, Vec3 from, LivingEntity target) {
        return Targeting.center(target).subtract(from).normalize().dot(caster.getViewVector(1)) * -1;
    }

    /** Nivis: a blizzard on the ground where the caster aims. */
    public static void nivis(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, Targeting.aimPoint(level, caster, 30), 12);
        new Blizzard(level, caster, at).start();
        Targeting.sound(level, at, SoundEvents.POWDER_SNOW_BREAK, 2.0f, 0.6f);
        Targeting.sound(level, at, SoundEvents.ELYTRA_FLYING, 0.6f, 1.6f);
    }

    /** Hiems: everything around the caster freezes at once and shatters when it thaws. */
    public static void hiems(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, caster.position(), 4);
        for (LivingEntity target : Targeting.inSphere(level, caster, at.add(0, 1, 0), HIEMS_RADIUS)) {
            Statuses.freeze(caster, target, HIEMS_FREEZE_TICKS, true, HIEMS_SHATTER);
            Particles.burst(level, FROST.spark, Targeting.center(target), 10, 0.4, 0.05);
        }
        new Nova(level, at).start();
        Burst.shockwave(level, at.add(0, 0.2, 0), FROST, HIEMS_RADIUS, Frame.facing(new Vec3(0, 1, 0)));
        for (int i = 0; i < 8; i++) {
            double a = Mth.TWO_PI * i / 8;
            new FrostLance.Shatter(level, Targeting.floor(level, at.add(Math.cos(a) * 3.2, 0.5, Math.sin(a) * 3.2), 3),
                    new Vec3(0, 1, 0)).start();
        }
        Particles.ring(level, FROST.spark, at.add(0, 0.3, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), 1.0, 48, 0,
                0.6 * FROST.sparkSpeed);
        Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 2.0f, 0.5f);
        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 2.0f, 0.5f);
        Targeting.sound(level, at, SoundEvents.PLAYER_HURT_FREEZE, 1.5f, 0.6f);
    }

    static final class Seeker extends Projectile {
        private final SpriteLayer glow;
        private final SpriteLayer body;
        private final SpriteLayer star;
        private final SpriteLayer orbit;
        private final SpriteLayer orbitCross;

        Seeker(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction, LivingEntity target) {
            super(level, caster, from, direction, 0.75, 70, 0.35);
            this.homing = target;
            this.turn = 0.22;
            this.glow = camera("glow", FROST.mid, 1);
            this.body = camera("orb", FROST.core, 1);
            this.star = camera("flare", FROST.core, 1);
            this.orbit = plane("orbit", FROST.mid, 1);
            this.orbitCross = plane("orbit", FROST.mid, 1);
        }

        @Override
        protected void pose() {
            glow.pose(offset(position), 0, 1.3f, 0, 1);
            body.pose(offset(position), 0, 0.5f, 0.1f, 1);
            star.pose(offset(position), age * 0.5f, 0.9f, 0.14f, 1);
            Frame f = Frame.along(velocity);
            orbit.pose(offset(position), f.turned(age * 0.35).orientation(), 0, 1.1f, 1.1f, 1);
            orbitCross.pose(offset(position), f.turned(age * 0.35 + Math.PI / 2).orientation(), 0, 1.1f, 1.1f, 1);
        }

        @Override
        protected void trail(Vec3 from, Vec3 to) {
            Particles.line(level, FROST.spark, from, to, 0.5, 0.06);
            Particles.line(level, ParticleTypes.END_ROD, from, to, 1.2, 0.05);
        }

        @Override
        protected void impact(HitResult hit) {
            Vec3 at = hit.getLocation();
            if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity target) {
                Targeting.damage(level, caster, target, 2, true, School.FROST);
                Statuses.frostbite(caster, target, FRIGOR_FROSTBITE_TICKS, FRIGOR_FROSTBITE_DAMAGE);
                Statuses.chill(caster, target, 2);
            }
            new FrostLance.Shatter(level, at, velocity.normalize().scale(-1)).start();
            Particles.sphere(level, FROST.spark, at, 16, 0.22 * FROST.sparkSpeed);
            Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 1.0f, 1.5f);
            Targeting.sound(level, at, SoundEvents.PLAYER_HURT_FREEZE, 1.0f, 1.0f);
        }
    }

    /** Snow driving down over a frost circle on the ground. */
    static final class Blizzard extends GroundZone {
        private final SpriteLayer outer;
        private final SpriteLayer inner;
        private final SpriteLayer mist;

        Blizzard(ServerLevel level, LivingEntity caster, Vec3 center) {
            super(level, caster, center, NIVIS_RADIUS, NIVIS_TICKS);
            this.outer = plane(FROST.circleSprite("outer"), 0xFFFFFF, SMOOTH);
            this.inner = plane(FROST.circleSprite("inner"), 0xFFFFFF, SMOOTH);
            this.mist = plane("ring", FROST.mid, SMOOTH);
        }

        @Override
        protected void pulse(int tick) {
            if (tick % 10 == 0) {
                for (LivingEntity target : Targeting.onGround(level, caster, center, radius, 4)) {
                    Targeting.damage(level, caster, target, 1, true, School.FROST);
                    if (tick % 20 == 0) {
                        Statuses.chill(caster, target, 1);
                    }
                }
            }
            for (int i = 0; i < 7; i++) {
                Vec3 p = randomPoint(radius).add(0, 3.5 + level.getRandom().nextDouble() * 1.5, 0);
                Vec3 wind = new Vec3(Mth.cos(tick * 0.08f) * 0.12, -0.35, Mth.sin(tick * 0.08f) * 0.12);
                Particles.shoot(level, ParticleTypes.END_ROD, p, wind);
            }
            Vec3 swirl = center.add(Mth.cos(tick * 0.5f) * radius * 0.7, 0.4, Mth.sin(tick * 0.5f) * radius * 0.7);
            Particles.burst(level, FROST.spark, swirl, 3, 0.3, 0.02);
            if (tick % 20 == 0) {
                Targeting.sound(level, center, SoundEvents.POWDER_SNOW_STEP, 1.6f, 0.7f);
            }
        }

        @Override
        protected void pose(float open) {
            float d = radius * 2.15f * open;
            decal(outer, d, age * 0.03f, 0.05, 1);
            decal(inner, d * 0.62f, -age * 0.06f, 0.08, 1);
            decal(mist, d * (0.9f + 0.05f * Mth.sin(age * 0.3f)), age * 0.1f, 0.12, open);
        }
    }

    /** A frost circle that bursts outward over the ground and freezes in place before it melts. */
    static final class Nova extends SpriteScene {
        private static final int TICKS = 30;
        private final SpriteLayer outer;
        private final SpriteLayer inner;

        Nova(ServerLevel level, Vec3 at) {
            super(level, at);
            this.outer = plane(FROST.circleSprite("outer"), 0xFFFFFF, 1);
            this.inner = plane(FROST.circleSprite("inner"), 0xFFFFFF, 1);
        }

        @Override
        protected boolean update() {
            if (age >= TICKS) {
                return false;
            }
            float out = Ease.outExpo(age / 6f);
            float melt = 1 - Ease.inQuad(Ease.window(age, 18, TICKS));
            float d = HIEMS_RADIUS * 2.1f * out * melt;
            Frame flat = Frame.facing(new Vec3(0, 1, 0));
            outer.pose(new Vec3(0, 0.05, 0), flat.orientation(), 0, d, d, melt);
            inner.pose(new Vec3(0, 0.08, 0), flat.orientation(), 0.4f, d * 0.6f, d * 0.6f, melt);
            return true;
        }
    }
}
