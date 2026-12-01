package kim.biryeong.minigame.magic.spell.light;

import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.GroundZone;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** The light school: healing, shields and cleansing for the caster and its team. */
public final class LightSpells {
    private static final SpellElement LIGHT = SpellElement.LIGHT;
    public static final double SANATIO_RANGE = 20;
    public static final float SANATIO_HEAL = 6;
    public static final float AEGIS_RADIUS = 6;
    public static final float AEGIS_SHIELD = 8;
    public static final int AEGIS_TICKS = 160;
    public static final float SANCTUARIUM_RADIUS = 5;
    public static final int SANCTUARIUM_TICKS = 120;
    public static final float SANCTUARIUM_HEAL = 1;

    private LightSpells() {
    }

    /** Sanatio: heals the ally under the crosshair, or the caster when there is none. */
    public static void sanatio(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        LivingEntity ally = Targeting.allyInSight(level, caster, SANATIO_RANGE);
        LivingEntity target = ally != null ? ally : caster;
        Targeting.lightHeal(caster, target, SANATIO_HEAL);
        new Pillar(level, target).start();
        Targeting.sound(level, target.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 1.6f);
        Targeting.sound(level, target.position(), SoundEvents.PLAYER_LEVELUP, 0.5f, 1.8f);
    }

    /** Aegis: a shield on the caster and every ally nearby. */
    public static void aegis(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        for (LivingEntity ally : Targeting.alliesInSphere(level, caster, caster.position().add(0, 1, 0), AEGIS_RADIUS)) {
            Statuses.shield(ally, AEGIS_TICKS, AEGIS_SHIELD);
            new Bubble(level, ally).start();
        }
        Targeting.sound(level, caster.position(), SoundEvents.BEACON_POWER_SELECT, 1.4f, 1.6f);
        Targeting.sound(level, caster.position(), SoundEvents.ARMOR_EQUIP_DIAMOND.value(), 1.4f, 1.2f);
    }

    /** Sanctuarium: holy ground under the caster that heals and cleanses allies inside. */
    public static void sanctuarium(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, caster.position(), 4);
        new Sanctuary(level, caster, at).start();
        Targeting.sound(level, at, SoundEvents.BEACON_ACTIVATE, 1.6f, 1.2f);
    }

    /** A shaft of light falling onto the healed creature. */
    static final class Pillar extends SpriteScene {
        private static final int TICKS = 14;
        private final LivingEntity target;
        private final SpriteLayer beam;
        private final SpriteLayer beamCross;
        private final SpriteLayer flare;
        private final SpriteLayer ring;

        private final boolean selfView;

        Pillar(ServerLevel level, LivingEntity target) {
            super(level, target.position());
            this.target = target;
            this.selfView = target instanceof net.minecraft.world.entity.player.Player;
            this.beam = plane("beam", LIGHT.mid, 1);
            this.beamCross = plane("beam", LIGHT.mid, 1);
            this.flare = camera("flare", LIGHT.core, 1);
            this.ring = plane("ring", LIGHT.core, 1);
        }

        @Override
        protected boolean update() {
            if (age >= TICKS) {
                return false;
            }
            Vec3 at = offset(target.position());
            float w = 1.0f * (1 - Ease.inQuad(age / (float) TICKS));
            Frame up = Frame.along(new Vec3(0, 1, 0));
            // A healed player looks out from inside the shaft: its planes would cut across their screen as
            // grey slabs. Everyone (the player included) still sees the ring and the sparks; others lose the shaft.
            float shaft = selfView ? 0 : 1;
            beam.pose(at.add(0, 4, 0), up.orientation(), 0, w, 8, shaft);
            beamCross.pose(at.add(0, 4, 0), up.turned(Math.PI / 2).orientation(), 0, w, 8, shaft);
            flare.pose(at.add(0, target.getBbHeight() * 0.6, 0), age * 0.4f, 2.2f - age * 0.12f, 0.2f, age < 8 && !selfView ? 1 : 0);
            float d = 1.2f + 2.2f * Ease.outExpo(age / (float) TICKS);
            ring.pose(at.add(0, 0.05, 0), Frame.facing(new Vec3(0, 1, 0)).orientation(), 0, d, d, 1 - age / (float) TICKS);
            if (age % 2 == 0) {
                // Around the feet, out of a first-person view's way.
                Particles.burst(level, ParticleTypes.END_ROD, target.position().add(0, 0.3, 0), 3, 0.45, 0.05);
            }
            return true;
        }
    }

    /** A sphere of light that closes around the shielded creature and settles. */
    static final class Bubble extends SpriteScene {
        private static final int TICKS = 16;
        private final LivingEntity target;
        private final SpriteLayer shell;
        private final SpriteLayer shellCross;
        private final SpriteLayer flash;

        Bubble(ServerLevel level, LivingEntity target) {
            super(level, target.position());
            this.target = target;
            this.shell = plane("orbit", LIGHT.mid, 1);
            this.shellCross = plane("orbit", LIGHT.core, 1);
            this.flash = camera("flare", LIGHT.core, 1);
        }

        @Override
        protected boolean update() {
            if (age >= TICKS) {
                return false;
            }
            Vec3 at = offset(Targeting.center(target));
            float size = (target.getBbHeight() + 0.8f) * Ease.backOut(Math.min(1, age / 4f));
            float fade = 1 - Ease.inQuad(Ease.window(age, 10, TICKS));
            Frame a = Frame.facing(new Vec3(Mth.cos(age * 0.3f), 0, Mth.sin(age * 0.3f)));
            shell.pose(at, a.orientation(), 0, size, size, fade);
            shellCross.pose(at, a.turned(Math.PI / 2).orientation(), 0, size, size, fade);
            flash.pose(at, age * 0.3f, 1.8f, 0.2f, age < 4 ? 1 : 0);
            return true;
        }
    }

    static final class Sanctuary extends GroundZone {
        private final SpriteLayer outer;
        private final SpriteLayer inner;
        private final SpriteLayer glow;

        Sanctuary(ServerLevel level, LivingEntity caster, Vec3 center) {
            super(level, caster, center, SANCTUARIUM_RADIUS, SANCTUARIUM_TICKS);
            this.outer = plane(LIGHT.circleSprite("outer"), 0xFFFFFF, SMOOTH);
            this.inner = plane(LIGHT.circleSprite("inner"), 0xFFFFFF, SMOOTH);
            this.glow = plane("ring", LIGHT.mid, SMOOTH);
        }

        @Override
        protected void pulse(int tick) {
            if (tick % 10 == 0) {
                for (LivingEntity ally : Targeting.alliesInSphere(level, caster, center.add(0, 1, 0), radius)) {
                    Targeting.lightHeal(caster, ally, SANCTUARIUM_HEAL);
                    Statuses.cleanse(caster, ally);
                    Particles.burst(level, ParticleTypes.END_ROD, Targeting.center(ally), 3, 0.3, 0.03);
                }
            }
            for (int i = 0; i < 4; i++) {
                Particles.shoot(level, ParticleTypes.END_ROD, randomPoint(radius).add(0, 0.1, 0), new Vec3(0, 0.08, 0));
            }
            if (tick % 30 == 0) {
                Targeting.sound(level, center, SoundEvents.BEACON_AMBIENT, 1.4f, 1.6f);
            }
        }

        @Override
        protected void pose(float open) {
            float d = radius * 2.15f * open;
            decal(outer, d, age * 0.02f, 0.05, 1);
            decal(inner, d * 0.6f, -age * 0.03f, 0.08, 1);
            decal(glow, d * (0.95f + 0.04f * Mth.sin(age * 0.2f)), 0, 0.11, open);
        }
    }
}
