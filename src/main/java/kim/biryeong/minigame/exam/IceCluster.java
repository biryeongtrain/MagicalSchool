package kim.biryeong.minigame.exam;

import kim.biryeong.minigame.magic.fx.RockLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kr.toxicity.model.api.mod.platform.ModLocation;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.ModelRotation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

final class IceCluster extends SpriteScene {
    static final int WINDUP = 34;
    private static final int FALL_TICKS = 9;
    private static final float SCALE = .9f;

    private final double lift;
    private final @Nullable DummyTracker model;
    private final RockLayer fallback;
    private final float yaw;

    static IceCluster summon(ServerLevel level, Mob caster, Vec3 floor) {
        Vec3 top = floor.add(0, 7, 0);
        HitResult ceiling = level.clip(new ClipContext(floor.add(0, .15, 0), top,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double lift = ceiling.getType() == HitResult.Type.MISS ? 5.4 : Math.max(.55, ceiling.getLocation().y - floor.y - 1.6);
        float yaw = caster.getYRot();
        var model = FrostModels.show(FrostModels.CLUSTER, level, floor.add(0, lift, 0), SCALE,
                new ModelRotation(0, yaw), "spawn", 1);
        var cluster = new IceCluster(level, floor, lift, yaw, model);
        cluster.start();
        return cluster;
    }

    private IceCluster(ServerLevel level, Vec3 floor, double lift, float yaw, @Nullable DummyTracker model) {
        super(level, floor, player -> model == null || !AndlistModel.hasPack(player));
        this.lift = lift;
        this.model = model;
        this.yaw = yaw;
        fallback = rock(Blocks.BLUE_ICE.defaultBlockState(), SMOOTH);
    }

    @Override
    protected boolean update() {
        if (age > WINDUP + 4) {
            return false;
        }
        double fall = Math.clamp((age - (WINDUP - FALL_TICKS)) / (double) FALL_TICKS, 0, 1);
        double y = lift * (1 - fall * fall);
        if (model != null) {
            model.location(ModLocation.of(level, origin.add(0, y, 0)));
        }
        float size = (float) Math.clamp(age / 10d, .05, 1);
        fallback.pose(new Vec3(0, y + .56 * size, 0), new Quaternionf().rotateY((float) Math.toRadians(yaw)),
                1.35f * size, 1.12f * size, 1.35f * size);
        return true;
    }

    @Override
    public void discard() {
        if (!isDiscarded() && model != null) {
            model.close();
        }
        super.discard();
    }
}
