package kim.biryeong.minigame;

import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.input.Staff;
import kim.biryeong.minigame.magic.spell.Spell;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;

/**
 * The four skill keys on a real (mock-connected) server player: what the vanilla packets and GCB edges
 * cast, and what they leave alone. The packets themselves are not sent; the hooks they reach are called.
 */
public final class SkillKeysGameTest {
    private static ServerPlayer player(GameTestHelper helper, boolean staff) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Loadout.reset(player);
        player.setItemInHand(InteractionHand.MAIN_HAND, staff ? Staff.create() : ItemStack.EMPTY);
        return player;
    }

    private static boolean casting(ServerPlayer player, SkillKey key) {
        Spell spell = Loadout.get(player, key);
        return spell != null && player.getSkillManager().getCastingInstance(spell.skill()) != null;
    }

    private static void done(GameTestHelper helper, ServerPlayer player) {
        player.getSkillManager().terminateCasting();
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest
    public void withoutTheStaffEveryKeyKeepsItsVanillaMeaning(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        for (SkillKey key : SkillKey.values()) {
            helper.assertFalse(SkillInput.vanilla(player, key), key + " must not be swallowed without the staff");
        }
        helper.assertFalse(player.getSkillManager().isCasting(), "nothing may be cast without the staff");
        done(helper, player);
    }

    @GameTest
    public void eachVanillaKeyCastsItsLoadoutSpell(GameTestHelper helper) {
        for (SkillKey key : SkillKey.values()) {
            ServerPlayer player = player(helper, true);
            helper.assertTrue(SkillInput.vanilla(player, key), key + " must be swallowed with the staff");
            helper.assertTrue(casting(player, key), key + " did not cast " + Loadout.get(player, key));
            player.getSkillManager().terminateCasting();
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void aSecondKeyDuringACastDoesNotStartAnother(GameTestHelper helper) {
        ServerPlayer player = player(helper, true);
        SkillInput.vanilla(player, SkillKey.DROP);
        helper.assertTrue(SkillInput.vanilla(player, SkillKey.PRIMARY), "the key is still swallowed");
        helper.assertTrue(casting(player, SkillKey.DROP), "the first cast must keep running");
        helper.assertFalse(casting(player, SkillKey.PRIMARY), "a second spell must not start");
        done(helper, player);
    }

    @GameTest
    public void sneakingAndAnySkillKeyCancelsTheCast(GameTestHelper helper) {
        ServerPlayer player = player(helper, true);
        SkillInput.vanilla(player, SkillKey.DROP);
        helper.assertTrue(casting(player, SkillKey.DROP), "Q did not cast");
        player.setShiftKeyDown(true);
        SkillInput.vanilla(player, SkillKey.SWAP);
        helper.assertFalse(player.getSkillManager().isCasting(), "sneak + F did not cancel the cast");
        done(helper, player);
    }

    @GameTest
    public void anEmptyKeyCastsNothing(GameTestHelper helper) {
        ServerPlayer player = player(helper, true);
        Loadout.set(player, SkillKey.DROP, null);
        helper.assertTrue(Loadout.get(player, SkillKey.DROP) == null, "the key was not cleared");
        helper.assertTrue(SkillInput.vanilla(player, SkillKey.DROP), "an empty key still swallows Q, so the staff is not dropped");
        helper.assertFalse(player.getSkillManager().isCasting(), "an empty key cast something");
        done(helper, player);
    }

    @GameTest
    public void withGcbTheGcbEdgeCastsAndTheVanillaPacketIsOnlySwallowed(GameTestHelper helper) {
        ServerPlayer player = player(helper, true);
        SkillInput.gcbSeen(player);
        helper.assertTrue(SkillInput.gcbClient(player), "the client was not marked as GCB");
        helper.assertTrue(SkillInput.vanilla(player, SkillKey.DROP), "the vanilla drop must still be cancelled");
        helper.assertFalse(player.getSkillManager().isCasting(), "the vanilla packet cast for a GCB client");
        SkillInput.gcb(player, SkillKey.DROP, true);
        helper.assertTrue(casting(player, SkillKey.DROP), "the GCB edge did not cast");
        player.getSkillManager().terminateCasting();

        // F has no GCB key: the vanilla swap packet still casts for a GCB client.
        SkillInput.vanilla(player, SkillKey.SWAP);
        helper.assertTrue(casting(player, SkillKey.SWAP), "F did not cast for a GCB client");
        done(helper, player);
    }

    @GameTest
    public void aGcbEdgeWithoutTheStaffCastsNothing(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        SkillInput.gcb(player, SkillKey.PRIMARY, true);
        helper.assertFalse(player.getSkillManager().isCasting(), "a GCB edge cast without the staff");
        helper.assertTrue(SkillInput.gcbClient(player), "any GCB key marks the client as GCB");
        done(helper, player);
    }

    /** Through the real packet handlers, so the mixin hooks and Fabric callbacks are part of the test. */
    @GameTest
    public void vanillaPacketsReachTheSkillKeysAndTheStaffStaysInHand(GameTestHelper helper) {
        var packets = java.util.List.<java.util.function.Consumer<ServerPlayer>>of(
                p -> p.connection.handlePunch(ServerboundPunchPacket.INSTANCE),
                p -> p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, p.getYRot(), p.getXRot())),
                p -> p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN)),
                p -> p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN)));
        for (SkillKey key : SkillKey.values()) {
            ServerPlayer player = player(helper, true);
            player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            packets.get(key.ordinal()).accept(player);
            helper.assertTrue(casting(player, key), key + " packet did not cast " + Loadout.get(player, key));
            helper.assertTrue(Staff.held(player), key + " packet moved the staff out of the main hand");
            helper.assertTrue(player.getOffhandItem().isEmpty(), key + " packet put something in the off hand");
            player.getSkillManager().terminateCasting();
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        // Without the staff, Q drops and F swaps as usual.
        ServerPlayer player = player(helper, false);
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.STICK));
        packets.get(SkillKey.SWAP.ordinal()).accept(player);
        helper.assertTrue(player.getOffhandItem().is(net.minecraft.world.item.Items.STICK), "F no longer swaps without the staff");
        packets.get(SkillKey.DROP.ordinal()).accept(player);
        helper.assertFalse(player.getSkillManager().isCasting(), "a key cast without the staff");
        done(helper, player);
    }

    /** Through GCB-server's own event and player state, so the bridge registration is part of the test. */
    @GameTest
    public void gcbServerKeyEventsReachTheSkillKeys(GameTestHelper helper) {
        ServerPlayer player = player(helper, true);
        helper.assertFalse(SkillInput.gcbClient(player), "a fresh connection must not count as GCB");
        ((kim.biryeong.gcbserver.player.GCBPlayer) player).gcb$markHasMod();
        helper.assertTrue(SkillInput.gcbClient(player), "gcb$hasMod was not picked up");
        kim.biryeong.gcbserver.events.PlayerKeyStateChangedEvent.EVENT.invoker()
                .onKeyStateChanged(player, true, kim.biryeong.gcbserver.player.Key.KEY_USE);
        helper.assertTrue(casting(player, SkillKey.SECONDARY), "GCB KEY_USE did not cast the right-click spell");
        player.getSkillManager().terminateCasting();
        // The vanilla use packet of the same press is swallowed without a second cast.
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, player.getYRot(), player.getXRot()));
        helper.assertFalse(player.getSkillManager().isCasting(), "the vanilla use packet cast for a GCB client");
        done(helper, player);
    }

    @GameTest
    public void theStaffCannotBreakBlocks(GameTestHelper helper) {
        ItemStack staff = Staff.create();
        helper.assertTrue(Staff.is(staff), "the staff is not recognised");
        var tool = staff.get(net.minecraft.core.component.DataComponents.TOOL);
        helper.assertTrue(tool != null && !tool.canDestroyBlocksInCreative() && tool.defaultMiningSpeed() == 0f,
                "the staff must not mine in survival or creative");
        helper.assertFalse(Staff.is(new ItemStack(net.minecraft.world.item.Items.BLAZE_ROD)), "a plain blaze rod is not a staff");
        helper.succeed();
    }
}
