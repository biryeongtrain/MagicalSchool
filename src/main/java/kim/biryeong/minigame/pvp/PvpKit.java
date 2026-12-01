package kim.biryeong.minigame.pvp;

import java.util.List;
import kim.biryeong.minigame.magic.input.Staff;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** What a player carries in a match: the staff in the first slot and the spell book in the last. */
public final class PvpKit {
    public static final int STAFF_SLOT = 0;
    public static final int BOOK_SLOT = 8;
    private static final String KEY = "magicalschool:pvp_book";

    private PvpKit() {
    }

    public static ItemStack book() {
        ItemStack stack = new ItemStack(Items.BOOK);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("마법서 (우클릭)").setStyle(Style.EMPTY.withColor(0xF4D58D).withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                plain("경기 중에도 주문 배치를 바꿀 수 있습니다", 0xBBBBBB),
                plain("기지 안: 바로 사용 가능", 0x8EE29A),
                plain("기지 밖: 새로 낀 주문은 5초 뒤 사용 가능", 0xFFB86B),
                plain("피해를 받은 뒤 3초 동안은 열 수 없습니다", 0x888888))));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }

    public static boolean isBook(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr(KEY, false);
    }

    /** Replaces the inventory with the kit. */
    public static void give(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(STAFF_SLOT, Staff.create());
        inventory.setItem(BOOK_SLOT, book());
        inventory.setSelectedSlot(STAFF_SLOT);
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(STAFF_SLOT));
        player.inventoryMenu.broadcastFullState();
    }

    /** True when the kit is where it belongs and nothing else is carried. */
    public static boolean intact(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            boolean ok = i == STAFF_SLOT ? Staff.is(stack) : i == BOOK_SLOT ? isBook(stack) : stack.isEmpty();
            if (!ok) {
                return false;
            }
        }
        return player.containerMenu.getCarried().isEmpty();
    }

    private static Component plain(String text, int rgb) {
        return Component.literal(text).setStyle(Style.EMPTY.withColor(rgb).withItalic(false));
    }
}
