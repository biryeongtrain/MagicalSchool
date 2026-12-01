package kim.biryeong.minigame.magic.input;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import kim.biryeong.minigame.exam.ExamGame;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.SpellSpec;
import kim.biryeong.minigame.magic.spell.Spells;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Which spell sits on which of the four skill keys, per player, within the player's {@link Aptitude}.
 *
 * <p>Stored as a player attachment so it survives death and logging out. The stored form is the spell id
 * per key in {@link SkillKey} order, empty for an empty key, so spells that are renamed or removed later
 * just leave their key empty.
 */
public final class Loadout {
    /** In a holder so the pure helpers below can be used without Fabric being bootstrapped (unit tests). */
    private static final class Stored {
        static final AttachmentType<List<String>> TYPE = AttachmentRegistry.create(MagicalSchoolMagic.id("loadout"),
                builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
        static final AttachmentType<List<String>> PRACTICE = AttachmentRegistry.create(MagicalSchoolMagic.id("practice_loadout"),
                builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
    }

    private Loadout() {
    }

    /** Loads the class so the attachment is registered during mod initialization. */
    public static void register() {
        Objects.requireNonNull(Stored.TYPE);
    }

    /** The attachment, for tests that check it is saved and kept on death. */
    public static AttachmentType<List<String>> attachment() {
        return Stored.TYPE;
    }

    /** The spells a new player starts with: one per key, from four schools, each well inside the default aptitude. */
    public static Map<SkillKey, Spell> defaults() {
        Map<SkillKey, Spell> out = new EnumMap<>(SkillKey.class);
        out.put(SkillKey.PRIMARY, Spells.FULGUR);
        out.put(SkillKey.SECONDARY, Spells.IGNIS);
        out.put(SkillKey.DROP, Spells.GLACIES);
        out.put(SkillKey.SWAP, Spells.NOX);
        return out;
    }

    public static @Nullable Spell get(ServerPlayer player, SkillKey key) {
        return all(player).get(key);
    }

    /** What {@link #set} did. */
    public sealed interface Result {
        record Ok() implements Result {
        }

        /** Nothing changed: the school would cost more than the player's aptitude for it. */
        record OverBudget(Budget.Over over) implements Result {
        }

        /** Nothing changed: a game does not let this player use the spell now ({@link #addAccess}). */
        record Unavailable(String reason) implements Result {
        }
    }

    /**
     * Key to spell for every key that has one. Always within the player's aptitude: spells that no
     * longer fit are left out here even before {@link #enforce} stores that.
     */
    public static Map<SkillKey, Spell> all(ServerPlayer player) {
        Map<SkillKey, Spell> out = withinBudget(player, stored(player));
        out.values().removeIf(spell -> spell.spec().examAndPractice && accessReason(player, spell) != null);
        return out;
    }

    private static AttachmentType<List<String>> activeAttachment(ServerPlayer player) {
        return ExamGame.inSchoolPractice(player) && player.getAttached(Stored.PRACTICE) != null
                ? Stored.PRACTICE : Stored.TYPE;
    }

    private static Map<SkillKey, Spell> stored(ServerPlayer player) {
        List<String> stored = player.getAttached(activeAttachment(player));
        return stored == null ? defaults() : decode(stored);
    }

    private static Map<SkillKey, Spell> withinBudget(ServerPlayer player, Map<SkillKey, Spell> layout) {
        return toSpells(Budget.trim(toSpecs(layout), school -> Aptitude.get(player, school)));
    }

    /**
     * Puts {@code spell} on {@code key}, or clears the key when it is null. A spell can only sit on one
     * key: if it was on another key, the two keys swap. Refused if the result does not fit the aptitude.
     */
    public static Result set(ServerPlayer player, SkillKey key, @Nullable Spell spell) {
        if (spell != null) {
            String refused = accessReason(player, spell);
            if (refused != null) {
                return new Result.Unavailable(refused);
            }
        }
        Map<SkillKey, Spell> before = all(player);
        Map<SkillKey, Spell> next = assign(before, key, spell);
        var over = Budget.check(toSpecs(next), school -> Aptitude.get(player, school));
        if (over.isPresent()) {
            return new Result.OverBudget(over.get());
        }
        var attachment = spell != null && spell.spec().examAndPractice && ExamGame.inSchoolPractice(player)
                ? Stored.PRACTICE : activeAttachment(player);
        player.setAttached(attachment, encode(next));
        changed(player, before);
        return new Result.Ok();
    }

    /** Told after every change made by {@link #set} or {@link #reset}, with the loadout before it. */
    @FunctionalInterface
    public interface Listener {
        void changed(ServerPlayer player, Map<SkillKey, Spell> before, Map<SkillKey, Spell> after);
    }

    private static final List<Listener> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final List<java.util.function.Function<ServerPlayer, @Nullable String>> LOCKS =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final List<java.util.function.BiFunction<ServerPlayer, Spell, @Nullable String>> ACCESS =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void listen(Listener listener) {
        LISTENERS.add(listener);
    }

    /**
     * A game may refuse loadout changes for a while (in combat, while downed). The spell book and
     * {@code /magic loadout} ask {@link #lockReason} first; {@link #set} itself does not, so tests and game code
     * can still change a loadout directly.
     */
    public static void addLock(java.util.function.Function<ServerPlayer, @Nullable String> reason) {
        LOCKS.add(reason);
    }

    /** Why this player may not change their loadout now, or null. */
    public static @Nullable String lockReason(ServerPlayer player) {
        for (var lock : LOCKS) {
            String reason = lock.apply(player);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    /**
     * A game may limit which spells a player can equip at all (a roguelike run only allows spells found in the
     * run). {@link #set} refuses those with {@link Result.Unavailable}; the spell book shows the reason.
     */
    public static void addAccess(java.util.function.BiFunction<ServerPlayer, Spell, @Nullable String> reason) {
        ACCESS.add(reason);
    }

    /** Why this player cannot equip {@code spell} at all right now, or null. */
    public static @Nullable String accessReason(ServerPlayer player, Spell spell) {
        if (spell.spec().examAndPractice && !ExamGame.inSchoolPractice(player)
                && (ExamGame.runOf(player) == null || ExamGame.member(player) == null)) {
            return "입학 시험과 학교 연습장에서 쓰는 주문입니다";
        }
        for (var access : ACCESS) {
            String reason = access.apply(player, spell);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    private static void changed(ServerPlayer player, Map<SkillKey, Spell> before) {
        Map<SkillKey, Spell> after = all(player);
        if (!after.equals(before)) {
            for (Listener listener : LISTENERS) {
                listener.changed(player, before, after);
            }
        }
    }

    /**
     * Stores the loadout trimmed to the current aptitudes. Returns the spells that were removed, most
     * expensive first per school (see {@link Budget#trim}).
     */
    public static List<Spell> enforce(ServerPlayer player) {
        Map<SkillKey, Spell> before = stored(player);
        Map<SkillKey, Spell> after = withinBudget(player, before);
        if (after.equals(before)) {
            return List.of();
        }
        player.setAttached(activeAttachment(player), encode(after));
        List<Spell> removed = new ArrayList<>();
        for (Spell spell : before.values()) {
            if (!after.containsValue(spell)) {
                removed.add(spell);
            }
        }
        return removed;
    }

    /** Aptitude used per school by a loadout. */
    public static int used(Map<SkillKey, Spell> loadout, School school) {
        return Budget.used(toSpecs(loadout), school);
    }

    public static Map<SkillKey, SpellSpec> toSpecs(Map<SkillKey, Spell> loadout) {
        Map<SkillKey, SpellSpec> out = new EnumMap<>(SkillKey.class);
        loadout.forEach((key, spell) -> out.put(key, spell.spec()));
        return out;
    }

    private static Map<SkillKey, Spell> toSpells(Map<SkillKey, SpellSpec> specs) {
        Map<SkillKey, Spell> out = new EnumMap<>(SkillKey.class);
        specs.forEach((key, spec) -> out.put(key, Spells.of(spec)));
        return out;
    }

    public static void reset(ServerPlayer player) {
        Map<SkillKey, Spell> before = all(player);
        var attachment = activeAttachment(player);
        if (attachment == Stored.PRACTICE) {
            player.setAttached(attachment, encode(defaults()));
        } else {
            player.removeAttached(attachment);
        }
        changed(player, before);
    }

    /** {@link #set} without the player, for tests. */
    public static <T> Map<SkillKey, T> assign(Map<SkillKey, T> current, SkillKey key, @Nullable T spell) {
        Map<SkillKey, T> next = new EnumMap<>(SkillKey.class);
        next.putAll(current);
        T previous = next.remove(key);
        if (spell != null) {
            for (SkillKey other : SkillKey.values()) {
                if (other != key && spell.equals(next.get(other))) {
                    if (previous != null) {
                        next.put(other, previous);
                    } else {
                        next.remove(other);
                    }
                }
            }
            next.put(key, spell);
        }
        return next;
    }

    public static List<String> encode(Map<SkillKey, Spell> loadout) {
        List<String> out = new ArrayList<>();
        for (SkillKey key : SkillKey.values()) {
            Spell spell = loadout.get(key);
            out.add(spell == null ? "" : spell.id().toString());
        }
        return out;
    }

    static Map<SkillKey, Spell> decode(List<String> stored) {
        Map<SkillKey, Spell> out = new EnumMap<>(SkillKey.class);
        for (SkillKey key : SkillKey.values()) {
            if (key.ordinal() >= stored.size()) {
                break;
            }
            Spell spell = Spells.byId(stored.get(key.ordinal()));
            if (spell != null && !out.containsValue(spell)) {
                out.put(key, spell);
            }
        }
        return out;
    }
}
