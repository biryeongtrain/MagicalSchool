package kim.biryeong.minigame.exam;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import kim.biryeong.minigame.MinigameTemplate;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.MapTemplateSerializer;

/**
 * Loads the school hub and exam templates once per server start, off the server thread, and publishes each when it
 * parsed. Until then {@link #hubNotReady()} / {@link #runNotReady()} say why the hub or a run cannot open.
 */
public final class ExamMaps {
    public static final String HUB = "/data/magicalschool/map_template/exam/hub.nbt";
    public static final String RUN = "/data/magicalschool/map_template/exam/run.nbt";

    private static volatile @Nullable HubMap hub;
    private static volatile @Nullable RunMap run;
    private static volatile @Nullable String hubFailure;
    private static volatile @Nullable String runFailure;

    private ExamMaps() {
    }

    static void load(MinecraftServer server) {
        unload();
        load(server, HUB, "school_hub.py", HubMap::parse, map -> hub = map, error -> hubFailure = error);
        load(server, RUN, "exam_halls.py", RunMap::parse, map -> run = map, error -> runFailure = error);
    }

    private static <T> void load(MinecraftServer server, String resource, String generator, Function<MapTemplate, T> parse,
                                 java.util.function.Consumer<T> done, java.util.function.Consumer<String> failed) {
        CompletableFuture.supplyAsync(() -> parse.apply(template(server, resource, generator)))
                .whenComplete((result, error) -> server.execute(() -> {
                    if (error != null) {
                        Throwable cause = error.getCause() != null ? error.getCause() : error;
                        failed.accept(String.valueOf(cause.getMessage()));
                        MinigameTemplate.LOGGER.error("Map {} failed to load", resource, error);
                    } else {
                        done.accept(result);
                        MinigameTemplate.LOGGER.info("Map {} loaded", resource);
                    }
                }));
    }

    /** Parses a template now, on the calling thread (tests). */
    public static <T> T read(MinecraftServer server, String resource, Function<MapTemplate, T> parse) {
        return parse.apply(template(server, resource, resource));
    }

    private static MapTemplate template(MinecraftServer server, String resource, String generator) {
        try (InputStream stream = ExamMaps.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("missing " + resource + "; run tools/maps/" + generator);
            }
            return MapTemplateSerializer.loadFrom(stream, server.registryAccess());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void unload() {
        hub = null;
        run = null;
        hubFailure = null;
        runFailure = null;
    }

    public static @Nullable HubMap hub() {
        return hub;
    }

    public static @Nullable RunMap run() {
        return run;
    }

    public static boolean hubFailed() {
        return hub == null && hubFailure != null;
    }

    public static @Nullable String hubNotReady() {
        if (hub != null) {
            return null;
        }
        return hubFailure != null ? "마법학교 맵을 불러오지 못했습니다: " + hubFailure : "마법학교를 준비하는 중입니다. 잠시 후 다시 시도하세요.";
    }

    public static @Nullable String runNotReady() {
        if (run != null) {
            return null;
        }
        return runFailure != null ? "시험장 맵을 불러오지 못했습니다: " + runFailure : "시험장을 준비하는 중입니다. 잠시 후 다시 시도하세요.";
    }
}
