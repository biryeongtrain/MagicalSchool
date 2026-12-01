package kim.biryeong.minigame.magic.input;

import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * A player's aptitude per school, {@link School#MIN_APTITUDE}..{@link School#MAX_APTITUDE}, default
 * {@link School#DEFAULT_APTITUDE}. Saved with the player and kept on death.
 *
 * <p>This is the API a future aptitude test (or any other system) uses: {@link #set} and {@link #setAll}.
 * Lowering an aptitude unequips spells that no longer fit and tells the player which.
 */
public final class Aptitude {
    private Aptitude() {
    }

    private static final class Stored {
        static final AttachmentType<Map<String, Integer>> TYPE = AttachmentRegistry.create(MagicalSchoolMagic.id("aptitude"),
                builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
    }

    public static void register() {
        Objects.requireNonNull(Stored.TYPE);
    }

    /** The attachment, for tests that check it is saved and kept on death. */
    public static AttachmentType<Map<String, Integer>> attachment() {
        return Stored.TYPE;
    }

    /**
     * A game may replace a player's aptitude for a while (an exam run gives every player its own run aptitude). The
     * first override that returns a map wins; schools missing from it count as 0. {@link #setAll} still writes the
     * stored aptitude, which shows again once no override answers.
     */
    public static void addOverride(java.util.function.Function<ServerPlayer, @Nullable Map<School, Integer>> override) {
        OVERRIDES.add(override);
    }

    private static final List<java.util.function.Function<ServerPlayer, @Nullable Map<School, Integer>>> OVERRIDES =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The aptitude saved with the player, ignoring overrides. */
    public static int stored(ServerPlayer player, School school) {
        Map<String, Integer> stored = player.getAttached(Stored.TYPE);
        Integer value = stored == null ? null : stored.get(school.id);
        return value == null ? School.DEFAULT_APTITUDE : Mth.clamp(value, School.MIN_APTITUDE, School.MAX_APTITUDE);
    }

    public static int get(ServerPlayer player, School school) {
        for (var override : OVERRIDES) {
            Map<School, Integer> values = override.apply(player);
            if (values != null) {
                return Mth.clamp(values.getOrDefault(school, 0), School.MIN_APTITUDE, School.MAX_APTITUDE);
            }
        }
        Map<String, Integer> stored = player.getAttached(Stored.TYPE);
        Integer value = stored == null ? null : stored.get(school.id);
        return value == null ? School.DEFAULT_APTITUDE : Mth.clamp(value, School.MIN_APTITUDE, School.MAX_APTITUDE);
    }

    public static Map<School, Integer> all(ServerPlayer player) {
        Map<School, Integer> out = new EnumMap<>(School.class);
        for (School school : School.values()) {
            out.put(school, get(player, school));
        }
        return out;
    }

    /** Sets one school's aptitude. Returns the spells that were unequipped because they no longer fit. */
    public static List<Spell> set(ServerPlayer player, School school, int value) {
        Map<School, Integer> next = all(player);
        next.put(school, value);
        return setAll(player, next);
    }

    /** Sets several schools at once; schools missing from {@code values} keep their aptitude. */
    public static List<Spell> setAll(ServerPlayer player, Map<School, Integer> values) {
        Map<String, Integer> stored = new HashMap<>();
        Map<School, Integer> merged = new java.util.EnumMap<>(School.class);
        for (School school : School.values()) {
            merged.put(school, stored(player, school));
        }
        merged.putAll(values);
        for (var entry : merged.entrySet()) {
            stored.put(entry.getKey().id, Mth.clamp(entry.getValue(), School.MIN_APTITUDE, School.MAX_APTITUDE));
        }
        player.setAttached(Stored.TYPE, stored);
        List<Spell> removed = Loadout.enforce(player);
        if (!removed.isEmpty()) {
            MutableComponent text = Component.literal("적성이 바뀌어 장착이 해제된 스킬: ").withColor(0xFFB070);
            for (int i = 0; i < removed.size(); i++) {
                text.append(i == 0 ? Component.empty() : Component.literal(", ")).append(removed.get(i).title());
            }
            player.sendSystemMessage(text);
        }
        return removed;
    }
}
