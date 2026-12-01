package kim.biryeong.minigame.instance;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.minigame.MinigameTemplate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;
import xyz.nucleoid.map_templates.BlockBounds;

/**
 * Opens and deletes the temporary levels of one game. One manager per game, so one game's limits and cleanup
 * never touch another's. Level ids are {@code <namespace>:<game>/<uuid>}, never reused. Server thread only.
 */
public final class InstanceManager {
    private static final int NOON = 6000;
    private final String namespace;
    private final String game;
    private final int maxInstances;
    private final Map<UUID, GameInstance> instances = new LinkedHashMap<>();

    public InstanceManager(String namespace, String game, int maxInstances) {
        this.namespace = namespace;
        this.game = game;
        this.maxInstances = maxInstances;
    }

    /**
     * Opens a level from {@code config} and starts loading {@code area}.
     * @return empty when the limit of concurrent instances is reached
     */
    public Optional<GameInstance> open(MinecraftServer server, RuntimeLevelConfig config, BlockBounds area, int timeoutTicks) {
        if (!server.isSameThread()) {
            throw new IllegalStateException("instances are opened on the server thread");
        }
        if (instances.size() >= maxInstances) {
            return Optional.empty();
        }
        UUID id = UUID.randomUUID();
        config.setShouldTickTime(false)
                .setClockTime(WorldClocks.OVERWORLD, NOON, true)
                .setGameRule(GameRules.ADVANCE_WEATHER, false);
        var handle = Fantasy.get(server).openTemporaryLevel(Identifier.fromNamespaceAndPath(namespace, game + "/" + id), config);
        handle.asLevel().resetWeatherCycle();
        handle.setTickWhenEmpty(true);
        GameInstance instance = new GameInstance(this, id, handle, new ChunkPreparer(handle.asLevel(), area, timeoutTicks));
        instances.put(id, instance);
        return Optional.of(instance);
    }

    /**
     * Deletes the instance once its level is empty. Returns false (and keeps it) while any player is still in
     * the level; the session keeps sending them away and calls this again next tick.
     */
    public boolean close(GameInstance instance) {
        if (instance.manager != this || instances.get(instance.id()) != instance) {
            return instance.state() == GameInstance.State.CLOSED;
        }
        instance.drain();
        if (!instance.level().players().isEmpty()) {
            return false;
        }
        if (!instance.runCleanups()) {
            return false;
        }
        instance.delete();
        instances.remove(instance.id());
        return true;
    }

    /** The instance whose level this is, if it is a live level of this game. */
    public Optional<GameInstance> byLevel(Level level) {
        for (GameInstance instance : instances.values()) {
            if (instance.state() != GameInstance.State.CLOSED && instance.level() == level) {
                return Optional.of(instance);
            }
        }
        return Optional.empty();
    }

    /** True for any level id this game ever used, live or deleted, so old return records can be recognised. */
    public boolean isGameLevel(net.minecraft.resources.ResourceKey<Level> key) {
        Identifier id = key.identifier();
        return id.getNamespace().equals(namespace) && id.getPath().startsWith(game + "/");
    }

    public Collection<GameInstance> all() {
        return List.copyOf(instances.values());
    }

    /** Forgets every instance without deleting it (server stopped: Fantasy drops temporary levels itself). */
    public void forget() {
        for (GameInstance instance : instances.values()) {
            try {
                instance.preparer().cancel();
            } catch (RuntimeException e) {
                MinigameTemplate.LOGGER.warn("Could not release chunks of {}", instance.id(), e);
            }
        }
        instances.clear();
    }
}
