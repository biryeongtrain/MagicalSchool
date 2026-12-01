package kim.biryeong.minigame.magic.spell;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.hud.SpellHud;
import kim.biryeong.minigame.magic.spell.Spell.Cast;
import kim.biryeong.minigame.magic.spell.earth.EarthSpells;
import kim.biryeong.minigame.magic.spell.fire.FireSpells;
import kim.biryeong.minigame.magic.spell.fire.Fireball;
import kim.biryeong.minigame.magic.spell.frost.FrostLance;
import kim.biryeong.minigame.magic.spell.frost.FrostSpells;
import kim.biryeong.minigame.magic.spell.light.LightSpells;
import kim.biryeong.minigame.magic.spell.light.RadiantBeam;
import kim.biryeong.minigame.magic.spell.storm.ChainLightning;
import kim.biryeong.minigame.magic.spell.storm.StormSpells;
import kim.biryeong.minigame.magic.spell.voidmagic.Singularity;
import kim.biryeong.minigame.magic.spell.voidmagic.VoidSpells;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.zuttomae.sigil.api.skill.Skill;
import org.zuttomae.sigil.api.skill.SkillInstance;
import org.zuttomae.sigil.api.skill.SkillResponse;
import org.zuttomae.sigil.api.skill.condition.SkillCondition;
import org.zuttomae.sigil.api.skill.registry.SkillRegistries;
import org.zuttomae.sigil.api.skill.state.SkillStateFactory;

/**
 * The prototype spells and the sigil skill behind each of them.
 *
 * <p>Every spell is a cast-time skill with the same shape: a circle forms in front of the caster for
 * {@code castTicks}, the spell leaves it on the last of those ticks, and channelled spells keep the
 * caster busy for {@code channelTicks} more. sigil owns the timing, cooldown and interruption; the
 * projectile, zone or beam is handed to {@link kim.biryeong.minigame.magic.fx.FxRuntime} because a
 * caster can only have one skill instance at a time.
 */
public final class Spells {
    private static final Identifier CAST_SLOW = MagicalSchoolMagic.id("cast_slow");
    private static final Identifier CHANNEL_SLOW = MagicalSchoolMagic.id("channel_slow");
    /** Cooldown after a cast is broken by damage: short, the caster already lost the cast. */
    private static final int INTERRUPT_COOLDOWN_TICKS = 20;
    /** The caster can no longer back out of the cast after this share of the cast time. */
    public static final float COMMIT_AT = 0.8f;

    private static final List<Spell> ALL = new ArrayList<>();

    public static final Spell IGNIS = register(SpellSpec.IGNIS,
            (level, caster, circle, cast) -> Fireball.launch(level, caster, circle.muzzle(), aimFrom(level, caster, circle, 48)));
    public static final Spell FLAMMA = register(SpellSpec.FLAMMA, FireSpells::flamma);
    public static final Spell PHOENIX = register(SpellSpec.PHOENIX, FireSpells::phoenix);
    public static final Spell SOL = register(SpellSpec.SOL, FireSpells::sol);

    public static final Spell GLACIES = register(SpellSpec.GLACIES, (level, caster, circle, cast) -> FrostLance.volley(level, caster, circle));
    public static final Spell FRIGOR = register(SpellSpec.FRIGOR, FrostSpells::frigor);
    public static final Spell NIVIS = register(SpellSpec.NIVIS, FrostSpells::nivis);
    public static final Spell HIEMS = register(SpellSpec.HIEMS, FrostSpells::hiems);

    public static final Spell TERRA = register(SpellSpec.TERRA, EarthSpells::terra);
    public static final Spell SAXUM = register(SpellSpec.SAXUM, EarthSpells::saxum);
    public static final Spell MONS = register(SpellSpec.MONS, EarthSpells::mons);
    public static final Spell TERRA_MOTUS = register(SpellSpec.TERRA_MOTUS, EarthSpells::terraMotus);

    public static final Spell SCINTILLA = register(SpellSpec.SCINTILLA, StormSpells::scintilla);
    public static final Spell FULGUR = register(SpellSpec.FULGUR, (level, caster, circle, cast) -> ChainLightning.strike(level, caster, circle.muzzle()));
    public static final Spell TONITRUS = register(SpellSpec.TONITRUS, StormSpells::tonitrus);
    public static final Spell VOLTURNA = register(SpellSpec.VOLTURNA, StormSpells::volturna);

    public static final Spell UMBRA = register(SpellSpec.UMBRA, VoidSpells::umbra);
    public static final Spell NOX = register(SpellSpec.NOX,
            (level, caster, circle, cast) -> Singularity.launch(level, caster, circle.muzzle(), aimFrom(level, caster, circle, 16)));
    public static final Spell VINCULUM = register(SpellSpec.VINCULUM, VoidSpells::vinculum);
    public static final Spell ABYSSUS = register(SpellSpec.ABYSSUS, VoidSpells::abyssus);

    public static final Spell SANATIO = register(SpellSpec.SANATIO, LightSpells::sanatio);
    public static final Spell AEGIS = register(SpellSpec.AEGIS, LightSpells::aegis);
    public static final Spell SANCTUARIUM = register(SpellSpec.SANCTUARIUM, LightSpells::sanctuarium);
    public static final Spell LUX = register(SpellSpec.LUX, new Spell.Effect() {
        @Override
        public void release(ServerLevel level, LivingEntity caster, MagicCircle circle, Cast cast) {
            RadiantBeam beam = RadiantBeam.fire(level, caster, circle);
            cast.stopChannel = beam::stop;
        }

        @Override
        public void finish(Cast cast) {
            cast.stopChannel.run();
        }
    });

    public static final Spell CINERES = register(SpellSpec.CINERES, ExamSpells::cineres);
    public static final Spell FORNAX = register(SpellSpec.FORNAX, ExamSpells::fornax);
    public static final Spell GELU = register(SpellSpec.GELU, ExamSpells::gelu);
    public static final Spell SPECULUM = register(SpellSpec.SPECULUM, ExamSpells::speculum);
    public static final Spell VALLUM = register(SpellSpec.VALLUM, ExamSpells::vallum);
    public static final Spell PRAESIDIUM = register(SpellSpec.PRAESIDIUM, ExamSpells::praesidium);
    public static final Spell ARCUS = register(SpellSpec.ARCUS, ExamSpells::arcus);
    public static final Spell FULMEN = register(SpellSpec.FULMEN, ExamSpells::fulmen);
    public static final Spell LACUNA = register(SpellSpec.LACUNA, ExamSpells::lacuna);
    public static final Spell SILENTIUM = register(SpellSpec.SILENTIUM, ExamSpells::silentium);
    public static final Spell LUMEN = register(SpellSpec.LUMEN, ExamSpells::lumen);
    public static final Spell LUCERNA = register(SpellSpec.LUCERNA, ExamSpells::lucerna);

    private Spells() {
    }

    /** Loading this class registers the skills; call it from the mod initializer. */
    public static List<Spell> all() {
        return List.copyOf(ALL);
    }

    public static List<Spell> bySchool(School school) {
        return ALL.stream().filter(spell -> spell.school() == school).toList();
    }

    public static Spell of(SpellSpec spec) {
        for (Spell spell : ALL) {
            if (spell.spec() == spec) {
                return spell;
            }
        }
        throw new IllegalArgumentException(spec.name());
    }

    /** By full id ({@code magicalschool:ignis}) or path ({@code ignis}); null when unknown. */
    public static Spell byId(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        String prefix = MagicalSchoolMagic.NAMESPACE + ":";
        SpellSpec spec = SpellSpec.byPath(id.startsWith(prefix) ? id.substring(prefix.length()) : id);
        return spec == null ? null : of(spec);
    }

    /** Direction from the circle to what the caster is looking at, so shots land on the crosshair. */
    public static Vec3 aimFrom(ServerLevel level, LivingEntity caster, MagicCircle circle, double range) {
        return Targeting.aimPoint(level, caster, range).subtract(circle.muzzle());
    }

    private static Spell register(SpellSpec spec, Spell.Effect effect) {
        Identifier id = MagicalSchoolMagic.id(spec.path);
        // The behaviours need the Spell and the Spell needs the registered skill: resolve through a holder.
        Spell[] self = new Spell[1];
        var builder = Skill.<Cast>builder()
                .setStateFactory(SkillStateFactory.alwaysOk(_ -> new Cast()))
                .setDurationProvider(context -> SpellHooks.applyCastTime(context.getSource(), self[0], spec.castTicks)
                        + spec.channelTicks)
                .setStartBehavior(instance -> start(self[0], instance))
                .setTickBehavior(instance -> tick(self[0], instance))
                .setCompleteBehavior(instance -> complete(self[0], instance))
                .setCancelBehavior(instance -> stopEarly(self[0], instance, false))
                .setInterruptBehavior(instance -> stopEarly(self[0], instance, true))
                .setCancelPredicate(instance -> instance.getElapsedTicks() < instance.getState().castTicks * COMMIT_AT)
                .setEndBehavior(instance -> end(self[0], instance));
        if (spec.examAndPractice) {
            builder.setCondition(SkillCondition.defaultConditions().and(context -> {
                String reason = ExamSpells.castBlock(context.getSource(), self[0]);
                return reason == null ? SkillResponse.success() : SkillResponse.failure(Component.literal(reason));
            }));
        }
        Holder.Reference<Skill<Cast>> skill = Registry.registerForHolder(SkillRegistries.SKILL, id, builder.build());
        self[0] = new Spell(id, spec, effect, skill);
        ALL.add(self[0]);
        return self[0];
    }

    private static void start(Spell spell, SkillInstance<? extends Cast> instance) {
        LivingEntity caster = instance.getSource();
        Cast cast = instance.getState();
        cast.castTicks = instance.getDurationTicks() - spell.channelTicks();
        if (!(caster.level() instanceof ServerLevel level)) {
            return;
        }
        if (spell.spec().examAndPractice) {
            cast.examScope = ExamSpells.Scope.capture(caster, level);
        }
        // Casting roots the caster enough that a cast is a commitment, but not so much that it is a death sentence.
        instance.getAttributeModifierTracker().applyModifier(Attributes.MOVEMENT_SPEED, CAST_SLOW, -0.45,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        cast.circle = MagicCircle.open(level, caster, spell.element(), spell.circleSize(), spell.emblem(),
                spell.spec().halos(), spell.school() == School.EARTH);
        Targeting.sound(level, caster.getEyePosition(), chargeSound(spell.element()), 0.9f, chargePitch(spell));
        SpellHud.castStarted(caster, spell, cast.castTicks);
    }

    private static void tick(Spell spell, SkillInstance<? extends Cast> instance) {
        Cast cast = instance.getState();
        LivingEntity caster = instance.getSource();
        if (cast.circle == null || !(caster.level() instanceof ServerLevel level)) {
            return;
        }
        int elapsed = instance.getElapsedTicks();
        if (elapsed <= cast.castTicks) {
            cast.circle.setProgress((float) elapsed / cast.castTicks);
        }
        SpellHud.castProgress(caster, spell, elapsed);
        if (elapsed == cast.castTicks) {
            if (spell.spec().examAndPractice && (cast.examScope == null || !cast.examScope.active())) {
                return;
            }
            // Release on the tick the circle completes: flash, sound and the spell itself share one tick.
            cast.released = true;
            SpellHooks.ALL.forEach(hooks -> hooks.released(caster, spell));
            spell.effect().release(level, caster, cast.circle, cast);
            cast.circle.release(spell.channelTicks() > 0);
            SpellHud.released(caster, spell);
            if (spell.channelTicks() > 0) {
                instance.getAttributeModifierTracker().applyModifier(Attributes.MOVEMENT_SPEED, CHANNEL_SLOW, -0.5,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            }
        }
    }

    private static void complete(Spell spell, SkillInstance<? extends Cast> instance) {
        // sigil does not start cooldowns by itself.
        startCooldown(spell, instance, spell.cooldownTicks());
        Cast cast = instance.getState();
        finish(spell, cast);
        if (cast.circle != null) {
            cast.circle.close();
        }
        SpellHud.castEnded(instance.getSource(), spell, SpellHud.Outcome.COMPLETED);
    }

    private static void stopEarly(Spell spell, SkillInstance<? extends Cast> instance, boolean interrupted) {
        Cast cast = instance.getState();
        if (cast.released) {
            // A channel cut short still counts as a cast.
            startCooldown(spell, instance, spell.cooldownTicks());
        } else if (interrupted) {
            startCooldown(spell, instance, INTERRUPT_COOLDOWN_TICKS);
        }
        finish(spell, cast);
        SpellHud.castEnded(instance.getSource(), spell, cast.released ? SpellHud.Outcome.COMPLETED
                : interrupted ? SpellHud.Outcome.INTERRUPTED : SpellHud.Outcome.CANCELLED);
        if (cast.circle != null) {
            cast.circle.fizzle();
            if (instance.getSource().level() instanceof ServerLevel level) {
                Targeting.sound(level, cast.circle.center(), SoundEvents.FIRE_EXTINGUISH, 0.5f, 1.6f);
            }
        }
    }

    /** Runs for every way a cast can end, including ones that skip the behaviours above (death, logout). */
    private static void end(Spell spell, SkillInstance<? extends Cast> instance) {
        Cast cast = instance.getState();
        finish(spell, cast);
        if (cast.circle != null) {
            cast.circle.abandon();
        }
        SpellHud.castEnded(instance.getSource(), spell, SpellHud.Outcome.ABANDONED);
    }

    private static void finish(Spell spell, Cast cast) {
        if (cast.released && !cast.finished) {
            cast.finished = true;
            spell.effect().finish(cast);
        }
    }

    private static void startCooldown(Spell spell, SkillInstance<? extends Cast> instance, int ticks) {
        ticks = SpellHooks.applyCooldown(instance.getSource(), spell, ticks);
        instance.getSkillCooldownManager().setCooldown(instance.getSkill(), ticks);
        // No vanilla item cooldown: all four keys share one staff, and an item cooldown would also stop
        // the vanilla client from sending use-item for the other three.
        SpellHud.cooldownStarted(instance.getSource(), spell, ticks);
    }

    private static SoundEvent chargeSound(SpellElement element) {
        return switch (element) {
            case FIRE -> SoundEvents.FIRECHARGE_USE;
            case FROST -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            case STORM -> SoundEvents.EVOKER_PREPARE_ATTACK;
            case VOID -> SoundEvents.ILLUSIONER_PREPARE_BLINDNESS;
            case LIGHT -> SoundEvents.BEACON_ACTIVATE;
            case EARTH -> SoundEvents.ANVIL_LAND;
        };
    }

    /** Short casts sound higher: the pitch tells how long the wind-up will be. */
    private static float chargePitch(Spell spell) {
        return (switch (spell.element()) {
            case FIRE -> 1.5f;
            case FROST -> 1.3f;
            case STORM -> 1.7f;
            case VOID -> 0.6f;
            case LIGHT -> 1.4f;
            case EARTH -> 0.5f;
        }) * (spell.tier() >= 3 ? 0.85f : 1f);
    }
}
