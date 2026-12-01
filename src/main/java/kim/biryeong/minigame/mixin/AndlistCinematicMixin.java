package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.exam.AndlistModel;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CameraViews.class, remap = false)
abstract class AndlistCinematicMixin {
    @Inject(method = "allow", at = @At("HEAD"), cancellable = true)
    private static void magicalschool$allowAndlistModel(ServerPlayer player, Packet<?> packet,
                                                        CallbackInfoReturnable<Boolean> ci) {
        if (AndlistModel.cinematicPacket(player, packet)) {
            ci.setReturnValue(true);
        }
    }
}
