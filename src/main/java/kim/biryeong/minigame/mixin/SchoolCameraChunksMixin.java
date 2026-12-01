package kim.biryeong.minigame.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Set;
import kim.biryeong.minigame.exam.ExamGame;
import kim.biryeong.minigamelib.cinematic.CameraViewSession;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CameraViewSession.class, remap = false)
abstract class SchoolCameraChunksMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"))
    private Iterator<Long> magicalschool$openingChunks(Set<Long> desired, Operation<Iterator<Long>> original) {
        var view = (CameraViewSession) (Object) this;
        if (view.ready() || !ExamGame.hubManager().isGameLevel(view.level().dimension())) {
            return original.call(desired);
        }
        // Vanilla sorts the send queue around the student's body in the hall. Admit just the opening view's
        // chunks until they have been acknowledged, so distant chunks cannot keep the loading curtain up.
        ChunkPos center = ChunkPos.containing(BlockPos.containing(view.position()));
        var opening = new ArrayList<Long>(9);
        for (int x = center.x() - 1; x <= center.x() + 1; x++) {
            for (int z = center.z() - 1; z <= center.z() + 1; z++) {
                long packed = ChunkPos.pack(x, z);
                if (desired.contains(packed)) {
                    opening.add(packed);
                }
            }
        }
        return opening.iterator();
    }
}
