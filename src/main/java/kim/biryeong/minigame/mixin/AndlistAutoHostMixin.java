package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.exam.AndlistModel;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "eu.pb4.polymer.autohost.impl.AutoHost", remap = false)
abstract class AndlistAutoHostMixin {
    @Redirect(method = "init(Lnet/minecraft/server/MinecraftServer;)V", at = @At(value = "INVOKE",
            target = "Leu/pb4/polymer/autohost/impl/AutoHost;startResourcePackGeneration(Lnet/minecraft/server/MinecraftServer;)V"),
            require = 2, allow = 2)
    private static void magicalschool$buildPackAfterAndlist(MinecraftServer server) {
        AndlistModel.requestStartupPack(server);
    }
}
