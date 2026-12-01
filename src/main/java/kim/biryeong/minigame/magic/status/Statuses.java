package kim.biryeong.minigame.magic.status;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.SpellHooks;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.spell.frost.FrostLance;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.zuttomae.sigil.api.skill.SkillResponse;
import org.zuttomae.sigil.api.skill.event.SkillTestCallback;

/**
 * Spell statuses on creatures (see {@link StatusState}). Server only and never saved: they last seconds.
 * Movement limits are attribute modifiers, which the client of a player predicts correctly.
 */
public final class Statuses {
    private static final Identifier CHILL = MagicalSchoolMagic.id("chill");
    private static final Identifier HOLD = MagicalSchoolMagic.id("hold");
    private static final Identifier SHIELD = MagicalSchoolMagic.id("shield");
    private static final Map<LivingEntity, Entry> ENTRIES = new HashMap<>();

    private Statuses() {
    }

    private static final class Entry {
        final StatusState state = new StatusState();
        @Nullable LivingEntity frostbiteSource;
        @Nullable LivingEntity shatterSource;
        boolean naturalThaw;
        /** Who put each hold on this creature, for reactions that care whether an ally set them up. */
        final java.util.EnumMap<Applied, LivingEntity> appliedBy = new java.util.EnumMap<>(Applied.class);
        @Nullable ElementHolder shell;
        int appliedChill;
        boolean appliedHold;
        float appliedShield;
    }

    /** Statuses whose author is remembered ({@link #applier}). */
    public enum Applied { CHILL, FREEZE, ROOT, MARK, IGNITE, SILENCE }

    /** Who set a creature on fire with a spell, and until which game time that counts. */
    private static final Map<LivingEntity, Ignition> IGNITED = new java.util.WeakHashMap<>();

    private record Ignition(LivingEntity by, long until) {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(_ -> tick());
        SkillTestCallback.EVENT.register(context -> {
            Entry entry = ENTRIES.get(context.getSource());
            if (entry != null && entry.state.blocksCasting()) {
                return SkillResponse.failure(Component.literal(entry.state.silenced() ? "침묵 상태입니다" : "움직일 수 없습니다"));
            }
            return SkillResponse.success();
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> remove(entity));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> remove(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> clear());
    }

    public static @Nullable StatusState peek(LivingEntity entity) {
        Entry entry = ENTRIES.get(entity);
        return entry == null ? null : entry.state;
    }

    /** Adds chill stacks; the fifth freezes. Returns true if the target froze. */
    public static boolean chill(LivingEntity source, LivingEntity target, int stacks) {
        return chill(source, target, stacks, true);
    }

    /** Splash chill can still freeze, but that freeze does not start another boon. */
    public static void splashChill(LivingEntity source, LivingEntity target) {
        chill(source, target, 1, false);
    }

    private static boolean chill(LivingEntity source, LivingEntity target, int stacks, boolean triggersBoons) {
        Entry entry = entry(target);
        entry.appliedBy.put(Applied.CHILL, source);
        boolean froze = entry.state.chill(stacks);
        if (froze) {
            entry.appliedBy.put(Applied.FREEZE, source);
            entry.shatterSource = source;
            entry.naturalThaw = triggersBoons;
            onHeld(target);
        }
        apply(target, entry);
        if (froze && triggersBoons) {
            SpellHooks.ALL.forEach(hooks -> hooks.froze(source, target));
        }
        return froze;
    }

    /** Freezes; {@code shatter} damage is dealt by {@code source} when it thaws. */
    public static boolean freeze(@Nullable LivingEntity source, LivingEntity target, int ticks, boolean force, float shatter) {
        Entry entry = entry(target);
        boolean wasFrozen = entry.state.frozen();
        if (!entry.state.freeze(ticks, force, shatter)) {
            return false;
        }
        entry.shatterSource = source;
        entry.naturalThaw = source != null;
        if (source != null) {
            entry.appliedBy.put(Applied.FREEZE, source);
        }
        onHeld(target);
        apply(target, entry);
        if (!wasFrozen && source != null) {
            SpellHooks.ALL.forEach(hooks -> hooks.froze(source, target));
        }
        return true;
    }

    public static void root(LivingEntity target, int ticks) {
        root(null, target, ticks);
    }

    public static void root(@Nullable LivingEntity source, LivingEntity target, int ticks) {
        Entry entry = entry(target);
        if (source != null) {
            entry.appliedBy.put(Applied.ROOT, source);
        }
        entry.state.root(ticks);
        onHeld(target);
        apply(target, entry);
    }

    public static void silence(LivingEntity target, int ticks) {
        silence(null, target, ticks);
    }

    public static void silence(@Nullable LivingEntity source, LivingEntity target, int ticks) {
        Entry entry = entry(target);
        if (!entry.state.silenced()) {
            entry.appliedBy.remove(Applied.SILENCE);
        }
        if (source != null) {
            entry.appliedBy.put(Applied.SILENCE, source);
        }
        entry.state.silence(ticks);
        target.getSkillManager().interruptCasting();
    }

    public static void mark(LivingEntity target, int ticks) {
        mark(null, target, ticks);
    }

    public static void mark(@Nullable LivingEntity source, LivingEntity target, int ticks) {
        Entry entry = entry(target);
        entry.state.mark(ticks);
        if (source != null) {
            entry.appliedBy.put(Applied.MARK, source);
        }
    }

    /** Sets {@code target} on fire for {@code seconds} and remembers who did it. */
    public static void ignite(@Nullable LivingEntity source, LivingEntity target, float seconds) {
        target.igniteForSeconds(seconds);
        if (source != null) {
            IGNITED.put(target, new Ignition(source, target.level().getGameTime() + (long) (seconds * 20)));
        }
    }

    /** Who set the current {@code status} on {@code target}, or null when unknown or no longer set. */
    public static @Nullable LivingEntity applier(LivingEntity target, Applied status) {
        if (status == Applied.IGNITE) {
            Ignition ignition = IGNITED.get(target);
            return ignition != null && target.isOnFire() && ignition.until >= target.level().getGameTime() ? ignition.by : null;
        }
        Entry entry = ENTRIES.get(target);
        return entry == null || status == Applied.SILENCE && !entry.state.silenced()
                ? null : entry.appliedBy.get(status);
    }

    /** Ends a freeze without shatter damage. Returns false if it was not frozen. */
    public static boolean consumeFreeze(LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        if (entry == null || !entry.state.endFreeze()) {
            return false;
        }
        entry.naturalThaw = false;
        return true;
    }

    /**
     * Ends a freeze and a root now (a boss that cannot be held turns holds into its control gauge instead).
     * Returns true if the target was held.
     */
    public static boolean consumeHold(LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        if (entry == null || !entry.state.endHold()) {
            return false;
        }
        entry.naturalThaw = false;
        apply(target, entry);
        return true;
    }

    /** Removes the chill stacks; returns how many there were. */
    public static int consumeChill(LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        if (entry == null) {
            return 0;
        }
        int stacks = entry.state.takeChill();
        apply(target, entry);
        return stacks;
    }

    /** Removes the void mark; returns whether there was one. */
    public static boolean consumeMark(LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        return entry != null && entry.state.takeMark();
    }

    public static void frostbite(LivingEntity source, LivingEntity target, int ticks, float damagePerSecond) {
        Entry entry = entry(target);
        entry.state.frostbite(ticks, damagePerSecond);
        entry.frostbiteSource = source;
    }

    /** Absorption that disappears after {@code ticks}. A stronger shield replaces a weaker one. */
    public static void shield(LivingEntity target, int ticks, float amount) {
        Entry entry = entry(target);
        entry.state.shield(ticks, amount);
        apply(target, entry);
        target.setAbsorptionAmount(Math.max(target.getAbsorptionAmount(), entry.state.shieldAmount()));
    }

    /** Removes spell statuses (not shields) and every harmful vanilla effect, and puts out fire. */
    public static void cleanse(LivingEntity target) {
        cleanse(null, target);
    }

    public static boolean cleanse(@Nullable LivingEntity caster, LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        boolean changed = target.isOnFire() || target.getTicksFrozen() > 0;
        if (entry != null) {
            changed |= entry.state.hasDebuff();
            entry.state.cleanse();
            apply(target, entry);
        }
        for (var effect : new ArrayList<>(target.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                changed |= target.removeEffect(effect.getEffect());
            }
        }
        target.clearFire();
        target.setTicksFrozen(0);
        if (changed && caster != null) {
            SpellHooks.ALL.forEach(hooks -> hooks.cleansed(caster, target));
        }
        return changed;
    }

    /** Multiplier for magic damage taken. */
    public static float damageMultiplier(LivingEntity target) {
        Entry entry = ENTRIES.get(target);
        return entry != null && entry.state.marked() ? StatusState.MARK_MULTIPLIER : 1;
    }

    public static boolean blocksCasting(LivingEntity entity) {
        Entry entry = ENTRIES.get(entity);
        return entry != null && entry.state.blocksCasting();
    }

    public static int count() {
        return ENTRIES.size();
    }

    private static Entry entry(LivingEntity entity) {
        return ENTRIES.computeIfAbsent(entity, _ -> new Entry());
    }

    /** Held creatures lose their cast and their momentum. */
    private static void onHeld(LivingEntity target) {
        target.getSkillManager().interruptCasting();
        Vec3 v = target.getDeltaMovement();
        target.setDeltaMovement(0, Math.min(v.y, 0), 0);
        target.needsSync = true;
    }

    /**
     * Iterates over a copy: frostbite and shatter damage can kill or down the creature, and the death and downed
     * handlers remove entries ({@link #remove}, {@link #clear(LivingEntity)}) while this loop runs. An entry that was
     * removed or replaced during its own turn is left alone.
     */
    private static void tick() {
        for (var e : List.copyOf(ENTRIES.entrySet())) {
            LivingEntity entity = e.getKey();
            Entry entry = e.getValue();
            if (ENTRIES.get(entity) != entry) {
                continue;
            }
            if (entity.isRemoved() || !entity.isAlive()) {
                if (ENTRIES.remove(entity, entry)) {
                    cleanup(entity, entry);
                }
                continue;
            }
            EnumSet<StatusState.Event> events = entry.state.tick();
            if (entity.level() instanceof ServerLevel level) {
                if (events.contains(StatusState.Event.FROSTBITE)) {
                    Targeting.damage(level, entry.frostbiteSource, entity, entry.state.frostbiteDamage(), true, School.FROST);
                    Particles.burst(level, SpellElement.FROST.spark, Targeting.center(entity), 6, entity.getBbWidth() * 0.4, 0.02);
                }
                if (events.contains(StatusState.Event.THAWED) && ENTRIES.get(entity) == entry) {
                    thaw(level, entity, entry);
                }
                if (ENTRIES.get(entity) != entry) {
                    // The damage above killed or downed it, and its statuses were already cleaned up.
                    continue;
                }
                if (entry.state.frozen()) {
                    entity.setTicksFrozen(Math.max(entity.getTicksFrozen(), entity.getTicksRequiredToFreeze() - 1));
                }
            }
            apply(entity, entry);
            if (entry.state.isEmpty() && ENTRIES.remove(entity, entry)) {
                cleanup(entity, entry);
            }
        }
    }

    private static void thaw(ServerLevel level, LivingEntity entity, Entry entry) {
        float shatter = entry.state.takeShatter();
        Vec3 at = Targeting.center(entity);
        LivingEntity source = entry.shatterSource;
        if (entry.naturalThaw && source != null) {
            entry.naturalThaw = false;
            SpellHooks.ALL.forEach(hooks -> hooks.thawed(source, entity));
        }
        if (shatter > 0) {
            Targeting.damage(level, entry.shatterSource, entity, shatter, true, School.FROST);
            new FrostLance.Shatter(level, at, new Vec3(0, 1, 0)).start();
            Particles.sphere(level, SpellElement.FROST.spark, at, 18, 0.25 * SpellElement.FROST.sparkSpeed);
            Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 1.2f, 0.8f);
        } else {
            Particles.burst(level, ParticleTypes.ITEM_SNOWBALL, at, 6, 0.3, 0.05);
            Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 0.6f, 1.4f);
        }
        entry.shatterSource = null;
    }

    /** Brings attributes and the ice shell in line with the state; does nothing when nothing changed. */
    private static void apply(LivingEntity entity, Entry entry) {
        StatusState state = entry.state;
        if (state.chillStacks() != entry.appliedChill) {
            entry.appliedChill = state.chillStacks();
            modifier(entity, Attributes.MOVEMENT_SPEED, CHILL, entry.appliedChill == 0 ? 0 : -StatusState.CHILL_SLOW * entry.appliedChill,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        if (state.held() != entry.appliedHold) {
            entry.appliedHold = state.held();
            double hold = entry.appliedHold ? -1 : 0;
            modifier(entity, Attributes.MOVEMENT_SPEED, HOLD, hold, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            modifier(entity, Attributes.JUMP_STRENGTH, HOLD, hold, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        if (state.shieldAmount() != entry.appliedShield) {
            entry.appliedShield = state.shieldAmount();
            modifier(entity, Attributes.MAX_ABSORPTION, SHIELD, entry.appliedShield, AttributeModifier.Operation.ADD_VALUE);
            if (entity.getAbsorptionAmount() > entity.getMaxAbsorption()) {
                entity.setAbsorptionAmount(entity.getMaxAbsorption());
            }
        }
        boolean shell = state.frozen();
        if (shell && entry.shell == null) {
            entry.shell = iceShell(entity);
        } else if (!shell && entry.shell != null) {
            entry.shell.destroy();
            entry.shell = null;
        }
    }

    private static void modifier(LivingEntity entity, Holder<Attribute> attribute, Identifier id, double amount,
                                 AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    /** A block of ice around the frozen creature, attached to it. */
    private static ElementHolder iceShell(LivingEntity entity) {
        ElementHolder holder = new ElementHolder();
        float w = entity.getBbWidth() + 0.3f;
        float h = entity.getBbHeight() + 0.2f;
        var ice = new BlockDisplayElement(Blocks.ICE.defaultBlockState());
        ice.setTranslation(new Vector3f(-w / 2, -0.1f, -w / 2));
        ice.setScale(new Vector3f(w, h, w));
        holder.addElement(ice);
        EntityAttachment.of(holder, entity);
        if (entity.level() instanceof ServerLevel level) {
            Targeting.sound(level, entity.position(), SoundEvents.GLASS_PLACE, 1.0f, 0.7f);
        }
        return holder;
    }

    private static void remove(LivingEntity entity) {
        Entry entry = ENTRIES.remove(entity);
        if (entry != null) {
            cleanup(entity, entry);
        }
    }

    private static void cleanup(LivingEntity entity, Entry entry) {
        entry.state.cleanse();
        entry.state.shield(0, 0);
        modifier(entity, Attributes.MOVEMENT_SPEED, CHILL, 0, AttributeModifier.Operation.ADD_VALUE);
        modifier(entity, Attributes.MOVEMENT_SPEED, HOLD, 0, AttributeModifier.Operation.ADD_VALUE);
        modifier(entity, Attributes.JUMP_STRENGTH, HOLD, 0, AttributeModifier.Operation.ADD_VALUE);
        modifier(entity, Attributes.MAX_ABSORPTION, SHIELD, 0, AttributeModifier.Operation.ADD_VALUE);
        if (entry.shell != null) {
            entry.shell.destroy();
            entry.shell = null;
        }
    }

    /** Removes every spell status from one entity at once (a player leaving a match, a downed player). */
    public static void clear(LivingEntity entity) {
        Entry entry = ENTRIES.remove(entity);
        if (entry != null) {
            cleanup(entity, entry);
        }
        entity.clearFire();
        entity.setTicksFrozen(0);
    }

    public static void clear() {
        ENTRIES.forEach(Statuses::cleanup);
        ENTRIES.clear();
    }

}
