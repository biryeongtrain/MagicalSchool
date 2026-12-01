package kim.biryeong.minigame.pvp;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import kim.biryeong.minigame.MinigameTemplate;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.MapTemplateSerializer;

/**
 * Loads the arena and lobby templates once per server start, off the server thread, validates them and publishes
 * each in one step. Before that, or when loading failed, matches refuse to start with {@link #notReady()} and the
 * lobby with {@link #lobbyNotReady()}; without a lobby, players join the match directly.
 */
public final class PvpMaps {
    public static final String RESOURCE = "/data/magicalschool/map_template/pvp/arena.nbt";
    public static final String LOBBY_RESOURCE = "/data/magicalschool/map_template/pvp/lobby.nbt";

    private static volatile @Nullable PvpArena arena;
    private static volatile @Nullable String failure;
    private static volatile boolean loading;
    private static volatile @Nullable PvpLobbyMap lobby;
    private static volatile @Nullable String lobbyFailure;

    private PvpMaps() {
    }

    static void load(MinecraftServer server) {
        arena = null;
        failure = null;
        lobby = null;
        lobbyFailure = null;
        loading = true;
        CompletableFuture.supplyAsync(() -> PvpLobbyMap.parse(template(server, LOBBY_RESOURCE, "pvp_lobby.py")))
                .whenComplete((result, error) -> server.execute(() -> {
                    if (error != null) {
                        lobbyFailure = String.valueOf(error.getCause() != null ? error.getCause().getMessage() : error.getMessage());
                        MinigameTemplate.LOGGER.error("PvP lobby failed to load", error);
                    } else {
                        lobby = result;
                        MinigameTemplate.LOGGER.info("PvP lobby '{}' loaded: {} dummies", result.name(), result.dummies().size());
                    }
                }));
        CompletableFuture.supplyAsync(() -> read(server)).whenComplete((result, error) -> server.execute(() -> {
            loading = false;
            if (error != null) {
                failure = String.valueOf(error.getCause() != null ? error.getCause().getMessage() : error.getMessage());
                MinigameTemplate.LOGGER.error("PvP arena failed to load", error);
            } else {
                arena = result;
                MinigameTemplate.LOGGER.info("PvP arena '{}' loaded: bounds {}", result.name(), result.bounds());
            }
        }));
    }

    static PvpArena read(MinecraftServer server) {
        return PvpArena.parse(template(server, RESOURCE, "pvp_arena.py"));
    }

    private static MapTemplate template(MinecraftServer server, String resource, String generator) {
        try (InputStream stream = PvpMaps.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("missing " + resource + "; run tools/maps/" + generator);
            }
            return MapTemplateSerializer.loadFrom(stream, server.registryAccess());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void unload() {
        arena = null;
        failure = null;
        lobby = null;
        lobbyFailure = null;
        loading = false;
    }

    public static @Nullable PvpLobbyMap lobby() {
        return lobby;
    }

    /** True when the lobby template could not be loaded: players then join the match directly. */
    public static boolean lobbyFailed() {
        return lobby == null && lobbyFailure != null;
    }

    /** Why the lobby cannot open yet, or null when its map is ready. */
    public static @Nullable String lobbyNotReady() {
        if (lobby != null) {
            return null;
        }
        if (lobbyFailure != null) {
            return "대기실 맵을 불러오지 못했습니다: " + lobbyFailure;
        }
        return "대기실 맵을 준비하는 중입니다. 잠시 후 다시 시도하세요.";
    }

    public static @Nullable PvpArena arena() {
        return arena;
    }

    /** Why a match cannot start yet, or null when the arena is ready. */
    public static @Nullable String notReady() {
        if (arena != null) {
            return null;
        }
        if (failure != null) {
            return "경기장 맵을 불러오지 못했습니다: " + failure;
        }
        return "경기장 맵을 준비하는 중입니다. 잠시 후 다시 시도하세요.";
    }
}
