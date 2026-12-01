package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.input.SkillKey;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The vanilla skill-key packets that Fabric has no event for: the punch every left click sends, drop (Q)
 * and swap-offhand (F). Both hooks sit right after the thread check, so they run on the server thread.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "handlePunch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
            shift = At.Shift.AFTER))
    private void magicalschool$punch(ServerboundPunchPacket packet, CallbackInfo ci) {
        // The arm swing itself is harmless; only the cast is added.
        SkillInput.vanilla(player, SkillKey.PRIMARY);
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
            shift = At.Shift.AFTER), cancellable = true)
    private void magicalschool$action(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        switch (packet.getAction()) {
            // Ctrl+Q sends DROP_ALL_ITEMS; with the staff it is the same skill key.
            case DROP_ITEM, DROP_ALL_ITEMS -> {
                if (SkillInput.vanilla(player, SkillKey.DROP)) {
                    SkillInput.restoreDroppedSlot(player);
                    ci.cancel();
                }
            }
            case SWAP_ITEM_WITH_OFFHAND -> {
                if (SkillInput.vanilla(player, SkillKey.SWAP)) {
                    ci.cancel();
                }
            }
            default -> {
            }
        }
    }
}
