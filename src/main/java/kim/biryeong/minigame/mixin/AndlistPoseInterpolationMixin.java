package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.exam.AndlistModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** BetterModel's position duration does not control interpolation of the limbs' transforms. */
@Pseudo
@Mixin(targets = "kr.toxicity.model.impl.fabric.entity.DisplayTransformerImpl", remap = false)
abstract class AndlistPoseInterpolationMixin {
    @Shadow @Final private int id;

    @ModifyVariable(method = "transform(ILorg/joml/Vector3f;Lorg/joml/Vector3f;Lorg/joml/Quaternionf;Lkr/toxicity/model/api/nms/AnimationBundler;)V",
            at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private int magicalschool$interpolateAndlistPose(int ticks) {
        return AndlistModel.poseInterpolation(id, ticks);
    }
}
