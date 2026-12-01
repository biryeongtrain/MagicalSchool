package kim.biryeong.minigame.compat;

import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;
import kim.biryeong.minigame.MinigameTemplate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * Lets a dedicated server's JVM exit after {@code /stop}.
 *
 * <p>avatar-renderer (bundled with the template, 1.0.8+26.1) renders every joining player's head on a static
 * {@code Executors.newFixedThreadPool(4)}. Those are non-daemon threads that the library never shuts down, so
 * once anyone has joined, the JVM outlives the server: the worlds are saved and unloaded, but the process does
 * not end. On a dedicated server the JVM is about to end anyway, so we shut the pool down once the server has
 * stopped. An integrated (single-player) server keeps it, since the next world in the same JVM needs it.
 */
public final class AvatarRendererShutdown {
    private static final String OWNER = "de.tomalbrc.avatarrenderer.AvatarRendererMod";

    private AvatarRendererShutdown() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (server.isDedicatedServer()) {
                shutdown();
            }
        });
    }

    /** @return true when the pool was found and asked to stop */
    public static boolean shutdown() {
        ExecutorService executor = executor();
        if (executor == null) {
            return false;
        }
        executor.shutdownNow();
        return true;
    }

    public static ExecutorService executor() {
        try {
            Field field = Class.forName(OWNER).getDeclaredField("EXECUTOR");
            field.setAccessible(true);
            return field.get(null) instanceof ExecutorService executor ? executor : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // Library absent or changed: nothing to do, but say so because the hang would come back.
            MinigameTemplate.LOGGER.warn("Could not reach avatar-renderer's thread pool; the JVM may not exit after /stop: {}", e.toString());
            return null;
        }
    }
}
