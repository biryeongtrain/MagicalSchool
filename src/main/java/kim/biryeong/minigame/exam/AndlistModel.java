package kim.biryeong.minigame.exam;

import eu.pb4.polymer.autohost.impl.AutoHost;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.io.IOException;
import java.io.InputStream;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigamelib.cinematic.CameraViewSession;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.BetterModelPlatform;
import kr.toxicity.model.api.animation.AnimationIterator;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.data.ModelAsset;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.event.ModelAssetsEvent;
import kr.toxicity.model.api.mod.platform.ModAdapter;
import kr.toxicity.model.api.mod.platform.ModLocation;
import kr.toxicity.model.api.nms.ModelDisplay;
import kr.toxicity.model.api.platform.PlatformPlayer;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.ModelRotation;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class AndlistModel implements AutoCloseable {
    private static final String MODEL = "magicalschool_andlist";
    private static final Map<ServerPlayer, Set<Integer>> CINEMATIC_DISPLAYS = new ConcurrentHashMap<>();
    private static final Set<Integer> MOTION_DISPLAYS = ConcurrentHashMap.newKeySet();
    private static @Nullable MinecraftServer pendingPack;
    private static @Nullable MinecraftServer started;
    private static boolean registeredAssets;
    private static volatile boolean reloadReady;
    private static volatile boolean loadedModel;

    private final ExamEntities.@Nullable Andlist mob;
    private final Supplier<ModLocation> location;
    private final Map<ServerPlayer, Viewer> viewers = new IdentityHashMap<>();
    private @Nullable DummyTracker tracker;
    private @Nullable String action;
    private Set<Integer> displays = Set.of();
    private volatile float yaw;

    private record Viewer(PlatformPlayer adapter, @Nullable CameraViewSession camera) {}

    static void register() {
        var afterModels = MagicalSchoolMagic.id("after_andlist_model");
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (!registeredAssets) {
                byte[] bytes;
                try (InputStream source = modelResource(MODEL + ".bbmodel")) {
                    bytes = source.readAllBytes();
                } catch (IOException e) {
                    throw new IllegalStateException("Cannot read the bundled Andlist player rig", e);
                }
                var platform = BetterModel.platform();
                FrostModels.loadAssets(platform);
                platform.eventBus().subscribe(platform, ModelAssetsEvent.class, event -> {
                    if (event.type() == ModelRenderer.Type.PLAYER) {
                        event.addAsset(ModelAsset.of(MODEL, bytes));
                    }
                });
                platform.addReloadEndHandler(result -> {
                    reloadReady = result instanceof BetterModelPlatform.ReloadResult.Success;
                    loadedModel = reloadReady && BetterModel.limb(MODEL).isPresent();
                });
                registeredAssets = true;
            }
        });

        // Polymer may ask for its first pack during AutoHost.init, before BetterModel's synchronous startup reload.
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, afterModels);
        ServerLifecycleEvents.SERVER_STARTED.register(afterModels, server -> {
            started = server;
            if (loadedModel) {
                MinigameTemplate.LOGGER.info("Andlist's BetterModel player rig is ready");
            } else {
                MinigameTemplate.LOGGER.warn("BetterModel did not load Andlist's player rig");
            }
            if (pendingPack == server) {
                pendingPack = null;
                if (reloadReady) {
                    AutoHost.startResourcePackGeneration(server);
                } else {
                    MinigameTemplate.LOGGER.error("BetterModel startup reload failed; initial pack generation was withheld");
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (pendingPack == server) {
                pendingPack = null;
            }
            if (started == server) {
                started = null;
            }
            loadedModel = false;
            reloadReady = false;
        });
    }

    public static void requestStartupPack(MinecraftServer server) {
        if (started == server) {
            if (reloadReady) {
                AutoHost.startResourcePackGeneration(server);
            }
        } else {
            pendingPack = server;
        }
    }

    private static InputStream modelResource(String file) throws IOException {
        var stream = AndlistModel.class.getResourceAsStream("/magicalschool/skins/" + file);
        if (stream == null) {
            throw new IOException("Missing bundled resource " + file);
        }
        return stream;
    }

    static boolean ready() {
        return loadedModel;
    }

    static boolean hasPack(ServerPlayer player) {
        return PolymerResourcePackUtils.hasMainPack(player.connection);
    }

    AndlistModel(ExamEntities.Andlist mob) {
        this.mob = mob;
        this.location = () -> ModLocation.of(mob);
    }

    AndlistModel(ServerLevel level, Vec3 feet, float yaw) {
        this.mob = null;
        this.location = () -> ModLocation.of(level, feet);
        this.yaw = yaw;
    }

    void face(float yaw) {
        this.yaw = yaw;
        if (mob != null) {
            mob.setYRot(yaw);
            mob.setYHeadRot(yaw);
            mob.yBodyRot = yaw;
        }
    }

    void track(List<ServerPlayer> players) {
        var at = location.get();
        if (tracker == null) {
            ModelRenderer model = loadedModel ? BetterModel.limbOrNull(MODEL) : null;
            if (model == null || players.stream().noneMatch(AndlistModel::hasPack)) {
                return;
            }
            tracker = model.create(at);
            tracker.rotation(() -> new ModelRotation(0, yaw));
            tracker.displays().forEach(display -> display.moveDuration(3));
            displays = tracker.displays().mapToInt(ModelDisplay::id).boxed().collect(Collectors.toUnmodifiableSet());
            MOTION_DISPLAYS.addAll(displays);
            tracker.animate("idle", AnimationModifier.builder().type(AnimationIterator.Type.LOOP).build());
            if (mob != null) {
                play("intro");
            }
        }
        var model = tracker;
        var chunk = ChunkPos.containing(BlockPos.containing(at.x(), at.y(), at.z()));
        viewers.entrySet().removeIf(entry -> {
            var player = entry.getKey();
            if (players.contains(player) && !player.hasDisconnected() && hasPack(player)) {
                return false;
            }
            model.remove(entry.getValue().adapter());
            CINEMATIC_DISPLAYS.remove(player);
            return true;
        });
        for (ServerPlayer player : players) {
            if (player.hasDisconnected() || !hasPack(player)) {
                continue;
            }
            CameraViewSession camera = CameraViews.get(player);
            if (camera != null && (!camera.ready() || !camera.tracks(chunk))) {
                continue;
            }
            Viewer old = viewers.get(player);
            if (old != null && old.camera() == camera) {
                continue;
            }
            if (old != null) {
                model.remove(old.adapter());
            }
            if (camera != null) {
                CINEMATIC_DISPLAYS.put(player, displays);
            } else {
                CINEMATIC_DISPLAYS.remove(player);
            }
            var adapter = ModAdapter.adapt(player);
            model.spawn(adapter);
            viewers.put(player, new Viewer(adapter, camera));
        }
    }

    boolean play(String clip) {
        stopCast();
        if (tracker == null) {
            return false;
        }
        var type = clip.endsWith("_raise") || clip.equals("defeat") || clip.equals("shield")
                ? AnimationIterator.Type.HOLD_ON_LAST : AnimationIterator.Type.PLAY_ONCE;
        boolean played = tracker.animate(clip, AnimationModifier.builder().priority(5).start(0).end(3).type(type).build());
        action = played ? clip : null;
        return played;
    }

    void stopCast() {
        if (tracker != null && action != null) {
            tracker.stopAnimation(action);
            action = null;
        }
    }

    public static boolean cinematicPacket(ServerPlayer player, Packet<?> packet) {
        Set<Integer> ids = CINEMATIC_DISPLAYS.get(player);
        if (ids == null) {
            return false;
        }
        return switch (packet) {
            case ClientboundAddEntityPacket add -> ids.contains(add.getId());
            case ClientboundSetEntityDataPacket data -> ids.contains(data.id());
            case ClientboundEntityPositionSyncPacket pos -> ids.contains(pos.id());
            case ClientboundTeleportEntityPacket pos -> ids.contains(pos.id());
            case ClientboundRemoveEntitiesPacket remove -> remove.entityIds().intStream().allMatch(ids::contains);
            default -> false;
        };
    }

    public static int poseInterpolation(int display, int ticks) {
        // A zero-duration pose resets a display on spawn. Preserve that snap for fresh views.
        return ticks > 0 && MOTION_DISPLAYS.contains(display) ? Math.max(2, ticks) : ticks;
    }

    @Override
    public void close() {
        if (tracker != null) {
            tracker.close();
            tracker = null;
        }
        MOTION_DISPLAYS.removeAll(displays);
        viewers.keySet().forEach(CINEMATIC_DISPLAYS::remove);
        viewers.clear();
    }
}
