package kim.biryeong.minigame.magic.spell;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Lets a game change what spells do without the spells knowing about it: damage and healing amounts, what
 * happens after a hit, cooldowns. The spell code stays rule-free; a game mode (the exam's boons and elemental
 * reactions) registers one of these. Every method has a neutral default. Server thread only.
 *
 * <p>{@code school} is the school of the spell that dealt the damage, or null for damage that must not trigger
 * anything further (a reaction's own blast, a boon's echo), which also keeps hooks from feeding each other.
 */
public interface SpellHooks {
    /** Outgoing magic damage before it is applied. */
    default float damage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount, @Nullable School school) {
        return amount;
    }

    /** After magic damage was applied ({@code hurt}: the target actually took it). */
    default void damaged(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount,
                         @Nullable School school, boolean hurt) {
    }

    /** Healing from a spell before it is applied. */
    default float heal(@Nullable LivingEntity caster, LivingEntity target, float amount) {
        return amount;
    }

    /** After healing was applied; {@code restored} is the health actually gained. */
    default void healed(@Nullable LivingEntity caster, LivingEntity target, float restored) {
    }

    default void lightHealed(LivingEntity caster, LivingEntity target, float before, float restored) {
    }

    default void cleansed(LivingEntity caster, LivingEntity target) {
    }

    default void froze(LivingEntity caster, LivingEntity target) {
    }

    default void thawed(LivingEntity caster, LivingEntity target) {
    }

    default int castTime(LivingEntity caster, Spell spell, int ticks) {
        return ticks;
    }

    default void released(LivingEntity caster, Spell spell) {
    }

    /** Whether a hit of {@code damage} on {@code entity} breaks the cast it is making. */
    default boolean interrupts(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float damage) {
        return true;
    }

    /** The cooldown a finished cast starts. */
    default int cooldown(LivingEntity caster, Spell spell, int ticks) {
        return ticks;
    }

    List<SpellHooks> ALL = new CopyOnWriteArrayList<>();

    static void register(SpellHooks hooks) {
        ALL.add(hooks);
    }

    static boolean anyInterrupts(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float damage) {
        for (SpellHooks hooks : ALL) {
            if (!hooks.interrupts(entity, source, damage)) {
                return false;
            }
        }
        return true;
    }

    static float applyDamage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount, @Nullable School school) {
        for (SpellHooks hooks : ALL) {
            amount = hooks.damage(level, caster, target, amount, school);
        }
        return amount;
    }

    static void afterDamage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount,
                            @Nullable School school, boolean hurt) {
        for (SpellHooks hooks : ALL) {
            hooks.damaged(level, caster, target, amount, school, hurt);
        }
    }

    static float applyHeal(@Nullable LivingEntity caster, LivingEntity target, float amount) {
        for (SpellHooks hooks : ALL) {
            amount = hooks.heal(caster, target, amount);
        }
        return amount;
    }

    static void afterHeal(@Nullable LivingEntity caster, LivingEntity target, float restored) {
        for (SpellHooks hooks : ALL) {
            hooks.healed(caster, target, restored);
        }
    }

    static int applyCooldown(LivingEntity caster, Spell spell, int ticks) {
        for (SpellHooks hooks : ALL) {
            ticks = hooks.cooldown(caster, spell, ticks);
        }
        return Math.max(0, ticks);
    }

    static int applyCastTime(LivingEntity caster, Spell spell, int ticks) {
        for (SpellHooks hooks : ALL) {
            ticks = hooks.castTime(caster, spell, ticks);
        }
        return Math.max(1, ticks);
    }
}
