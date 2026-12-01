package kim.biryeong.minigame.magic.spell;

import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.SpellElement;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.zuttomae.sigil.api.skill.Skill;

/** One castable spell: its numbers ({@link SpellSpec}), what it does when the circle is complete, and its sigil skill. */
public record Spell(Identifier id, SpellSpec spec, Effect effect, Holder.Reference<Skill<Spell.Cast>> skill) {
    /** What a spell does to the world. Visuals and damage live in the effect, not in the skill. */
    public interface Effect {
        /** The circle is complete and the spell leaves it. */
        void release(ServerLevel level, LivingEntity caster, MagicCircle circle, Cast cast);

        /** The channel is over, for any reason. Called once, and only after {@link #release}. */
        default void finish(Cast cast) {
        }
    }

    /** State of one cast. A new one is created for every cast. */
    public static final class Cast {
        MagicCircle circle;
        int castTicks;
        boolean released;
        boolean finished;
        ExamSpells.@Nullable Scope examScope;
        /** Set by a channelled effect: stops whatever {@link Effect#release} started. */
        public Runnable stopChannel = () -> { };
    }

    public String name() {
        return spec.title;
    }

    public String description() {
        return spec.description;
    }

    public School school() {
        return spec.school;
    }

    public SpellElement element() {
        return spec.school.element();
    }

    public int tier() {
        return spec.tier;
    }

    public int cost() {
        return spec.cost();
    }

    public int castTicks() {
        return spec.castTicks;
    }

    public int channelTicks() {
        return spec.channelTicks;
    }

    public int cooldownTicks() {
        return spec.cooldownTicks;
    }

    public float circleSize() {
        return spec.circleSize;
    }

    public int totalTicks() {
        return spec.castTicks + spec.channelTicks;
    }

    /** Centre of this spell's circle, also its picture on the skill bar. */
    public String emblem() {
        return "emblem_" + spec.path;
    }

    public MutableComponent title() {
        return Component.literal(spec.title).withColor(element().mid);
    }
}
