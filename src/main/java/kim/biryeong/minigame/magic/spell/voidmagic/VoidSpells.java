package kim.biryeong.minigame.magic.spell.voidmagic;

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
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The void school: control. Pulling, holding, silencing; the damage comes at the end. */
public final class VoidSpells {
    private static final SpellElement VOID = SpellElement.VOID;
    public static final double UMBRA_RANGE = 7;
    public static final float UMBRA_DAMAGE = 3;
    public static final double VINCULUM_RANGE = 20;
    public static final float VINCULUM_DAMAGE = 6;
    public static final int VINCULUM_ROOT = 30;
    public static final float ABYSSUS_RADIUS = 4;
    public static final int ABYSSUS_TICKS = 80;
    public static final float ABYSSUS_COLLAPSE = 16;

    private VoidSpells() {
    }

    /** Umbra: steps up to seven blocks along the gaze, leaving a burst of shadow behind. */
    public static void umbra(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 from = caster.position();
        Vec3 to = destination(level, caster);
        for (LivingEntity target : Targeting.inSphere(level, caster, from.add(0, 1, 0), 2)) {
            Targeting.damage(level, caster, target, UMBRA_DAMAGE, true, School.VOID);
        }
        Burst.shockwave(level, from.add(0, 0.2, 0), VOID, 2, Frame.facing(new Vec3(0, 1, 0)));
        Particles.line(level, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), to.add(0, 1, 0), 0.25, 0.3);
        Targeting.sound(level, from, SoundEvents.ENDERMAN_TELEPORT, 1.0f, 0.6f);
        if (to.distanceToSqr(from) > 0.25) {
            caster.teleportTo(to.x, to.y, to.z);
            caster.resetFallDistance();
            Burst.shockwave(level, to.add(0, 0.2, 0), VOID, 1.6f, Frame.facing(new Vec3(0, 1, 0)));
            Particles.sphere(level, ParticleTypes.REVERSE_PORTAL, to.add(0, 1, 0), 24, 0.15);
            Targeting.sound(level, to, SoundEvents.ENDERMAN_TELEPORT, 1.0f, 1.2f);
        }
    }

    /** The farthest free spot along the gaze, stepping back from walls until the caster fits there. */
    public static Vec3 destination(ServerLevel level, LivingEntity caster) {
        Vec3 look = caster.getViewVector(1);
        Vec3 flat = new Vec3(look.x, Math.max(look.y, -0.3), look.z);
        flat = flat.lengthSqr() < 1.0e-4 ? Targeting.forward(caster) : flat.normalize();
        Vec3 start = caster.position().add(0, 0.1, 0);
        HitResult wall = level.clip(new ClipContext(start.add(0, 0.9, 0), start.add(0, 0.9, 0).add(flat.scale(UMBRA_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double reach = wall.getType() == HitResult.Type.MISS ? UMBRA_RANGE : wall.getLocation().distanceTo(start.add(0, 0.9, 0)) - 0.6;
        for (double d = reach; d > 0.5; d -= 0.5) {
            Vec3 p = start.add(flat.scale(d));
            if (level.noCollision(caster, caster.getBoundingBox().move(p.subtract(caster.position())))) {
                return p;
            }
        }
        return caster.position();
    }

    /** Vinculum: a chain shoots out, hooks the nearest target in front and drags it to the caster. */
    public static void vinculum(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 from = circle.muzzle();
        List<LivingEntity> seen = Targeting.inCone(level, caster, from, caster.getViewVector(1), 10, VINCULUM_RANGE);
        LivingEntity target = seen.isEmpty() ? null : seen.getFirst();
        new Chain(level, caster, from, target, Targeting.aimPoint(level, caster, VINCULUM_RANGE)).start();
        Targeting.sound(level, from, SoundEvents.CHAIN_PLACE, 1.6f, 0.6f);
        Targeting.sound(level, from, SoundEvents.ILLUSIONER_CAST_SPELL, 1.0f, 0.7f);
    }

    /** Abyssus: a rift on the aimed ground that lifts, silences and marks, then collapses. */
    public static void abyssus(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, Targeting.aimPoint(level, caster, 24), 12);
        new Rift(level, caster, at).start();
        Targeting.sound(level, at, SoundEvents.WARDEN_SONIC_CHARGE, 1.6f, 0.5f);
        Targeting.sound(level, at, SoundEvents.END_PORTAL_SPAWN, 0.7f, 1.4f);
    }

    static final class Chain extends SpriteScene {
        private static final int REACH = 4;
        private static final int DRAG = 8;
        private final LivingEntity caster;
        private final @Nullable LivingEntity target;
        private final Vec3 miss;
        private final SpriteLayer link;
        private final SpriteLayer linkCross;
        private final SpriteLayer sheath;
        private final SpriteLayer hook;

        Chain(ServerLevel level, LivingEntity caster, Vec3 from, @Nullable LivingEntity target, Vec3 miss) {
            super(level, from);
            this.caster = caster;
            this.target = target;
            this.miss = miss;
            this.link = plane("beam", VOID.core, 1);
            this.linkCross = plane("beam", VOID.core, 1);
            this.sheath = plane("beam", VOID.mid, 1);
            this.hook = camera("flare", VOID.core, 1);
        }

        @Override
        protected boolean update() {
            int end = target == null ? REACH * 2 : REACH + DRAG;
            if (age > end || !caster.isAlive()) {
                return false;
            }
            Vec3 from = caster.getEyePosition().add(caster.getViewVector(1).scale(1.2)).subtract(0, 0.3, 0);
            Vec3 tip;
            if (age <= REACH) {
                Vec3 goal = target != null ? Targeting.center(target) : miss;
                tip = from.lerp(goal, Ease.outCubic(age / (float) REACH));
            } else if (target == null) {
                tip = from.lerp(miss, 1 - Ease.inQuad((age - REACH) / (float) REACH));
            } else {
                tip = Targeting.center(target);
            }
            if (age == REACH && target != null && target.isAlive()) {
                yank();
            }
            if (age == REACH + DRAG - 1 && target != null && target.isAlive()) {
                Statuses.root(caster, target, VINCULUM_ROOT);
            }
            Vec3 axis = tip.subtract(from);
            float length = (float) Math.max(axis.length(), 0.01);
            Frame f = Frame.along(axis.lengthSqr() < 1.0e-6 ? new Vec3(0, 1, 0) : axis);
            Vec3 middle = offset(from.lerp(tip, 0.5));
            link.pose(middle, f.orientation(), 0, 0.16f, length, 1);
            linkCross.pose(middle, f.turned(Math.PI / 2).orientation(), 0, 0.16f, length, 1);
            sheath.pose(middle, f.turned(Math.PI / 4).orientation(), 0, 0.45f, length, 1);
            hook.pose(offset(tip), age * 0.7f, 0.9f, 0.1f, 1);
            Particles.line(level, ParticleTypes.REVERSE_PORTAL, from, tip, 0.6, 0.05);
            return true;
        }

        private void yank() {
            Targeting.damage(level, caster, target, VINCULUM_DAMAGE, true, School.VOID);
            Vec3 toCaster = caster.position().subtract(target.position());
            double d = toCaster.horizontalDistance();
            Vec3 dir = d < 1.0e-3 ? Vec3.ZERO : new Vec3(toCaster.x, 0, toCaster.z).scale(1 / d);
            // Lands about a block and a half in front of the caster.
            target.setDeltaMovement(dir.scale(Math.min(Math.max(d - 1.5, 0) * 0.2, 2.4)).add(0, 0.32, 0));
            target.needsSync = true;
            Burst.spawn(level, Targeting.center(target), VOID, 1.2f, Frame.facing(dir.lengthSqr() > 0 ? dir : new Vec3(0, 1, 0)));
            Targeting.sound(level, target.position(), SoundEvents.CHAIN_BREAK, 1.6f, 0.7f);
        }
    }

    static final class Rift extends GroundZone {
        private final SpriteLayer swirl;
        private final SpriteLayer swirlBack;
        private final SpriteLayer circle;
        private final SpriteLayer eye;
        private final SpriteLayer halo;

        Rift(ServerLevel level, LivingEntity caster, Vec3 center) {
            super(level, caster, center, ABYSSUS_RADIUS, ABYSSUS_TICKS);
            this.circle = plane(VOID.circleSprite("outer"), 0xFFFFFF, SMOOTH);
            this.swirl = plane("swirl", VOID.mid, SMOOTH);
            this.swirlBack = plane("swirl", VOID.core, SMOOTH);
            this.halo = camera("glow", VOID.mid, SMOOTH);
            this.eye = camera("void_orb", 0xFFFFFF, SMOOTH);
        }

        @Override
        protected void pulse(int tick) {
            List<LivingEntity> inside = Targeting.inSphere(level, caster, center.add(0, 1.2, 0), radius + 0.5);
            double floorY = center.y;
            for (LivingEntity target : inside) {
                Statuses.silence(target, 10);
                Statuses.mark(caster, target, 20);
                Vec3 v = target.getDeltaMovement();
                double height = target.getY() - floorY;
                double lift = height < 1.6 ? 0.16 : height < 2.2 ? 0.08 : 0.02;
                Vec3 toward = center.subtract(target.position());
                target.setDeltaMovement(v.x * 0.6 + toward.x * 0.02, lift, v.z * 0.6 + toward.z * 0.02);
                target.resetFallDistance();
                target.needsSync = true;
            }
            Particles.ring(level, ParticleTypes.REVERSE_PORTAL, center.add(0, 0.2, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                    radius, 16, tick * 0.3, -0.15);
            if (tick % 20 == 0) {
                Targeting.sound(level, center, SoundEvents.PORTAL_AMBIENT, 1.4f, 0.5f);
            }
            if (tick == duration) {
                collapse(inside);
            }
        }

        private void collapse(List<LivingEntity> inside) {
            Vec3 heart = center.add(0, 1.5, 0);
            for (LivingEntity target : inside) {
                Targeting.damage(level, caster, target, ABYSSUS_COLLAPSE, true, School.VOID);
                Vec3 in = heart.subtract(Targeting.center(target));
                Targeting.push(target, in.lengthSqr() < 1.0e-4 ? Vec3.ZERO : in.normalize().scale(0.6));
            }
            Burst.spawn(level, heart, VOID, radius, Frame.facing(new Vec3(0, 1, 0)));
            Particles.sphere(level, ParticleTypes.REVERSE_PORTAL, heart, 60, 0.4);
            Targeting.sound(level, heart, SoundEvents.WARDEN_SONIC_BOOM, 1.4f, 0.8f);
            Targeting.sound(level, heart, SoundEvents.GENERIC_EXPLODE.value(), 1.4f, 0.5f);
        }

        @Override
        protected void pose(float open) {
            float d = radius * 2.2f * open;
            decal(circle, d, -age * 0.02f, 0.05, 1);
            decal(swirl, d * 1.05f, age * 0.25f, 0.09, 1);
            decal(swirlBack, d * 0.7f, age * 0.25f + Mth.PI, 0.12, 1);
            float beat = 1 + 0.08f * Mth.sin(age * 0.5f);
            halo.pose(offset(center.add(0, 1.5, 0)), 0, 3.2f * open * beat, 0, 1);
            eye.pose(offset(center.add(0, 1.5, 0)), age * 0.1f, 1.8f * open * beat, 0.1f, 1);
        }
    }
}
