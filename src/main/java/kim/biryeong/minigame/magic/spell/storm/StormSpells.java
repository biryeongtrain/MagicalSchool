package kim.biryeong.minigame.magic.spell.storm;

import kim.biryeong.minigame.magic.spell.School;
import java.util.List;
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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The storm school: quick casts, light hits, many targets. Every hit ignores the half second of hit protection. */
public final class StormSpells {
    private static final SpellElement STORM = SpellElement.STORM;
    public static final float SCINTILLA_DAMAGE = 3;
    public static final double SCINTILLA_RANGE = 16;
    public static final float TONITRUS_RADIUS = 7;
    public static final int TONITRUS_TICKS = 60;
    public static final float TONITRUS_DAMAGE = 3;
    public static final float VOLTURNA_ZAP = 2;
    public static final float VOLTURNA_BLAST = 5;

    private StormSpells() {
    }

    private static void strike(ServerLevel level, Vec3 from, Vec3 to) {
        new ChainLightning.Arc(level, from, to).start();
        Particles.sphere(level, ParticleTypes.ELECTRIC_SPARK, to, 10, 0.3 * SpellElement.ELECTRIC_SPARK_SPEED);
    }

    /** Scintilla: sparks jump to the two nearest targets in front of the caster. */
    public static void scintilla(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 from = circle.muzzle();
        List<LivingEntity> targets = Targeting.inCone(level, caster, from, caster.getViewVector(1), 15, SCINTILLA_RANGE);
        if (targets.isEmpty()) {
            strike(level, from, Targeting.aimPoint(level, caster, SCINTILLA_RANGE));
        }
        for (LivingEntity target : targets.subList(0, Math.min(2, targets.size()))) {
            strike(level, from, Targeting.center(target));
            Targeting.damage(level, caster, target, SCINTILLA_DAMAGE, true, School.STORM);
        }
        Targeting.sound(level, from, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.6f, 2.0f);
    }

    /** Tonitrus: a storm over the aimed ground; every quarter second a bolt hits someone inside. */
    public static void tonitrus(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, Targeting.aimPoint(level, caster, 30), 12);
        new Storm(level, caster, at).start();
        Targeting.sound(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, 1.4f);
    }

    /** Volturna: a ball of thunder that drifts ahead, zapping everything around it, and bursts at the end. */
    public static void volturna(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        new ThunderOrb(level, caster, circle.muzzle(), Targeting.forward(caster)).start();
        Targeting.sound(level, circle.muzzle(), SoundEvents.TRIDENT_THUNDER.value(), 1.0f, 1.2f);
        Targeting.sound(level, circle.muzzle(), SoundEvents.BEACON_ACTIVATE, 1.0f, 1.8f);
    }

    static final class Storm extends GroundZone {
        private final SpriteLayer circleLayer;
        private final SpriteLayer cloud;

        Storm(ServerLevel level, LivingEntity caster, Vec3 center) {
            super(level, caster, center, TONITRUS_RADIUS, TONITRUS_TICKS);
            this.circleLayer = plane(STORM.circleSprite("outer"), 0xFFFFFF, SMOOTH);
            this.cloud = plane("orbit", STORM.mid, SMOOTH);
        }

        @Override
        protected void pulse(int tick) {
            if (tick % 5 == 0) {
                List<LivingEntity> inside = Targeting.onGround(level, caster, center, radius, 6);
                if (!inside.isEmpty()) {
                    LivingEntity target = inside.get(level.getRandom().nextInt(inside.size()));
                    strike(level, target.position().add(0, 9, 0), Targeting.center(target));
                    Targeting.damage(level, caster, target, TONITRUS_DAMAGE, true, School.STORM);
                    Targeting.sound(level, target.position(), SoundEvents.LIGHTNING_BOLT_IMPACT, 0.9f, 1.6f);
                } else if (tick % 10 == 0) {
                    Vec3 p = randomPoint(radius);
                    strike(level, p.add(0, 9, 0), p);
                }
            }
            if (tick % 3 == 0) {
                Vec3 p = randomPoint(radius).add(0, 8.5, 0);
                Particles.burst(level, ParticleTypes.ELECTRIC_SPARK, p, 3, 0.6, 0.1);
            }
        }

        @Override
        protected void pose(float open) {
            float d = radius * 2.1f * open;
            decal(circleLayer, d, age * 0.04f, 0.05, 1);
            cloud.pose(offset(center.add(0, 9, 0)), FLAT.orientation(), -age * 0.08f, d * 0.8f, d * 0.8f, open);
        }
    }

    static final class ThunderOrb extends SpriteScene {
        private static final int TICKS = 80;
        private static final double SPEED = 0.35;
        private static final double ZAP_RANGE = 5;
        private final LivingEntity caster;
        private final Vec3 velocity;
        private final SpriteLayer glow;
        private final SpriteLayer body;
        private final SpriteLayer core;
        private final SpriteLayer orbitA;
        private final SpriteLayer orbitB;
        private final SpriteLayer flare;
        private Vec3 position;
        private boolean blocked;

        ThunderOrb(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
            super(level, from);
            this.caster = caster;
            this.position = from;
            this.velocity = direction.normalize().scale(SPEED);
            this.glow = camera("glow", STORM.mid, 1);
            this.body = camera("orb", 0xB8C4FF, 1);
            this.core = camera("orb", 0xFFFFFF, 1);
            this.orbitA = plane("orbit", STORM.core, 1);
            this.orbitB = plane("orbit", STORM.mid, 1);
            this.flare = camera("flare", STORM.core, 0);
        }

        @Override
        protected boolean update() {
            if (age > TICKS) {
                burst();
                return false;
            }
            if (age > 0) {
                move();
                if (age % 4 == 0) {
                    zap();
                }
                if (age % 2 == 1) {
                    double a = level.getRandom().nextDouble() * Mth.TWO_PI;
                    Vec3 stray = position.add(Math.cos(a) * 1.6, (level.getRandom().nextDouble() - 0.5) * 1.6, Math.sin(a) * 1.6);
                    new ChainLightning.Arc(level, position, stray).start();
                }
            }
            float beat = 1 + 0.1f * Mth.sin(age * 1.7f);
            glow.pose(offset(position), 0, 2.6f * beat, 0, 1);
            body.pose(offset(position), age * 0.3f, 1.2f, 0.08f, 1);
            core.pose(offset(position), 0, 0.6f * beat, 0.16f, 1);
            Frame a = Frame.facing(new Vec3(Mth.cos(age * 0.21f), 0.6, Mth.sin(age * 0.21f)));
            Frame b = Frame.facing(new Vec3(Mth.sin(age * 0.17f), -0.4, Mth.cos(age * 0.17f)));
            orbitA.pose(offset(position), a.orientation(), age * 0.4f, 2.0f, 2.0f, 1);
            orbitB.pose(offset(position), b.orientation(), -age * 0.3f, 1.7f, 1.7f, 1);
            flare.pose(offset(position), age * 1.3f, 1.8f, 0.2f, age % 3 == 0 ? 1 : 0);
            return true;
        }

        private void move() {
            if (blocked) {
                return;
            }
            Vec3 next = position.add(velocity);
            HitResult wall = level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (wall.getType() != HitResult.Type.MISS) {
                blocked = true;
                return;
            }
            position = next;
        }

        private void zap() {
            List<LivingEntity> near = Targeting.inSphere(level, caster, position, ZAP_RANGE).stream()
                    .filter(e -> Targeting.lineOfSight(level, caster, position, Targeting.center(e)))
                    .limit(4)
                    .toList();
            for (LivingEntity target : near) {
                strike(level, position, Targeting.center(target));
                Targeting.damage(level, caster, target, VOLTURNA_ZAP, true, School.STORM);
            }
            if (!near.isEmpty()) {
                Targeting.sound(level, position, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.5f, 1.9f);
            }
        }

        private void burst() {
            for (LivingEntity target : Targeting.inSphere(level, caster, position, 4)) {
                Targeting.damage(level, caster, target, VOLTURNA_BLAST, true, School.STORM);
                Targeting.push(target, Targeting.center(target).subtract(position).normalize().scale(0.5).add(0, 0.25, 0));
            }
            Burst.spawn(level, position, STORM, 4, Frame.facing(new Vec3(0, 1, 0)));
            for (int i = 0; i < 6; i++) {
                double a = Mth.TWO_PI * i / 6;
                new ChainLightning.Arc(level, position, position.add(Math.cos(a) * 3.5, (i % 2 - 0.5) * 2, Math.sin(a) * 3.5)).start();
            }
            Particles.sphere(level, ParticleTypes.ELECTRIC_SPARK, position, 40, 0.4 * SpellElement.ELECTRIC_SPARK_SPEED);
            Targeting.sound(level, position, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.4f, 1.3f);
        }
    }
}
