package kim.biryeong.minigame.exam;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.BetterModelPlatform;
import kr.toxicity.model.api.animation.AnimationIterator;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.data.ModelAsset;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.event.ModelAssetsEvent;
import kr.toxicity.model.api.mod.platform.ModAdapter;
import kr.toxicity.model.api.mod.platform.ModEntity;
import kr.toxicity.model.api.mod.platform.ModLocation;
import kr.toxicity.model.api.mod.platform.ModPlayer;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.ModelRotation;
import kr.toxicity.model.api.tracker.ModelScaler;
import kr.toxicity.model.api.tracker.TrackerModifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class FrostModels {
    static final String PENGUIN = "magicalschool_penguin";
    static final String SPIKE = "magicalschool_ice_spike";
    static final String SMALL_SPIKE = "magicalschool_ice_spike_small";
    static final String SHARD = "magicalschool_ice_shard";
    static final String ICEOLOGER = "magicalschool_iceologer";
    static final String CLUSTER = "magicalschool_ice_cluster";

    private FrostModels() {}

    static void loadAssets(BetterModelPlatform platform) {
        var assets = new ArrayList<ModelAsset>();
        for (String key : List.of(PENGUIN, SPIKE, SMALL_SPIKE, SHARD, ICEOLOGER, CLUSTER)) {
            try (var stream = FrostModels.class.getResourceAsStream("/magicalschool/models/" + key + ".bbmodel")) {
                if (stream == null) {
                    throw new IOException("Missing " + key);
                }
                assets.add(ModelAsset.of(key, stream.readAllBytes()));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read the bundled frost model " + key, e);
            }
        }
        platform.eventBus().subscribe(platform, ModelAssetsEvent.class, event -> {
            if (event.type() == ModelRenderer.Type.GENERAL) {
                assets.forEach(event::addAsset);
            }
        });
    }

    static @Nullable EntityTracker attachMob(String key, Mob mob) {
        var renderer = BetterModel.modelOrNull(key);
        if (renderer == null) {
            return null;
        }
        return renderer.create(ModEntity.of(mob), TrackerModifier.DEFAULT, tracker -> {
            tracker.spawnCondition(viewer -> viewer instanceof ModPlayer player
                    && AndlistModel.hasPack(player.source().getPlayer()));
            tracker.displays().forEach(display -> display.moveDuration(2));
        });
    }

    static @Nullable DummyTracker show(String key, ServerLevel level, Vec3 at, float scale, ModelRotation rotation,
                                       boolean erupt) {
        return show(key, level, at, scale, rotation, erupt ? "up" : null, key.equals(SMALL_SPIKE) ? 1 : 2.4f);
    }

    static @Nullable DummyTracker show(String key, ServerLevel level, Vec3 at, float scale, ModelRotation rotation,
                                       @Nullable String animation, float speed) {
        ModelRenderer renderer = BetterModel.modelOrNull(key);
        if (renderer == null) {
            return null;
        }
        var audience = level.players().stream()
                .filter(player -> player.distanceToSqr(at) < 88 * 88 && AndlistModel.hasPack(player)).toList();
        if (audience.isEmpty()) {
            return null;
        }
        var tracker = renderer.create(ModLocation.of(level, at));
        tracker.rotation(() -> rotation);
        tracker.scaler(ModelScaler.value(scale));
        tracker.displays().forEach(display -> {
            display.brightness(15, 15);
            display.moveDuration(2);
        });
        if (animation != null) {
            tracker.animate(animation, AnimationModifier.builder().speed(speed)
                    .type(AnimationIterator.Type.HOLD_ON_LAST).build());
        }
        for (var player : audience) {
            tracker.spawn(ModAdapter.adapt(player));
        }
        return tracker;
    }

    static void retract(DummyTracker tracker) {
        tracker.stopAnimation("up");
        tracker.animate("down", AnimationModifier.builder().speed(2)
                .type(AnimationIterator.Type.HOLD_ON_LAST).build());
    }

    static ModelRotation aim(Vec3 direction) {
        float pitch = (float) Math.toDegrees(Math.atan2(direction.horizontalDistance(), direction.y));
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        return new ModelRotation(pitch, yaw);
    }

    static void move(DummyTracker tracker, ServerLevel level, Vec3 position, Vec3 direction) {
        ModelRotation rotation = aim(direction);
        tracker.rotation(() -> rotation);
        tracker.location(ModLocation.of(level, position));
    }
}
