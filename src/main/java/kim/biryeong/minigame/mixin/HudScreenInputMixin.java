package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.magic.ui.HudScreens;

import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes player packets to the open {@link HudScreen}. Every hook runs right AFTER vanilla's thread check, so no
 * Netty-thread inventory/HUD writes happen. Register this class in your mixin config's "mixins" array.
 * A mixin package may contain ONLY mixin classes (Mixin throws IllegalClassLoadError otherwise), hence the
 * dedicated {@code .mixin} package.
 */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 1500)
public abstract class HudScreenInputMixin {
    @Shadow public ServerPlayer player;
    @Shadow public abstract void ackBlockChangesUpTo(int sequence);

    private static final String THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$move(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (HudScreens.move(player, packet)) ci.cancel();
    }

    @Inject(method = "handlePlayerInput", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$input(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
        if (HudScreens.input(player, packet.input())) ci.cancel();
    }

    @Inject(method = "handleUseItem", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$use(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (HudScreens.click(player, true)) { ackBlockChangesUpTo(packet.sequence()); ci.cancel(); }
    }

    @Inject(method = "handleUseItemOn", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$useBlock(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (HudScreens.click(player, true)) { ackBlockChangesUpTo(packet.sequence()); ci.cancel(); }
    }

    @Inject(method = {"handlePunch", "handleAttack"}, at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$attack(CallbackInfo ci) {
        if (HudScreens.click(player, false)) ci.cancel();
    }

    @Inject(method = "handleInteract", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$interact(CallbackInfo ci) {
        if (HudScreens.click(player, true)) ci.cancel();
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$action(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (!HudScreens.active(player)) return;
        ackBlockChangesUpTo(packet.getSequence());
        switch (packet.getAction()) {
            case START_DESTROY_BLOCK -> HudScreens.click(player, false);
            // The client already removed the item locally; resend the real inventory.
            case DROP_ITEM, DROP_ALL_ITEMS -> player.inventoryMenu.broadcastFullState();
            default -> { }
        }
        ci.cancel();
    }

    @Inject(method = "handleSetCarriedItem", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$slot(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (HudScreens.active(player)) {
            HudScreens.hotbar(player, packet.getSlot());
            player.connection.send(new ClientboundSetHeldSlotPacket(player.getInventory().getSelectedSlot()));
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerCommand", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$command(CallbackInfo ci) {
        if (HudScreens.active(player)) ci.cancel();
    }

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hudui$container(CallbackInfo ci) {
        // The client-local inventory screen (E) was opened over our menu: retire ours and cancel its edits.
        if (HudScreens.active(player)) {
            HudScreens.close(player); player.containerMenu.broadcastFullState(); ci.cancel();
        }
    }
}
