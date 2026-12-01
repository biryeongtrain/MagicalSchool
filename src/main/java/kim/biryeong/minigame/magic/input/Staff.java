package kim.biryeong.minigame.magic.input;

import java.util.List;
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
import net.minecraft.world.item.component.Tool;

/**
 * The spellcasting staff. Holding it in the main hand turns left click, right click, Q and F into the
 * four skill keys; without it every one of those keys keeps its vanilla meaning.
 *
 * <p>It is a plain vanilla item with data components, so a vanilla client predicts it correctly: a tool
 * with no rules and mining speed 0 can neither break blocks in survival nor in creative, and it has no
 * use animation of its own.
 */
public final class Staff {
    private static final String KEY = "magicalschool:staff";

    private Staff() {
    }

    public static ItemStack create() {
        ItemStack stack = new ItemStack(Items.BLAZE_ROD);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("마법학교 지팡이")
                .setStyle(Style.EMPTY.withColor(0xF4D58D).withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                plain("손에 들면 네 개의 스킬 키가 켜집니다", 0xBBBBBB),
                plain("좌클릭 · 우클릭 · Q · F: 스킬 1~4", 0xBBBBBB),
                plain("웅크린 채 스킬 키: 시전 취소", 0x888888),
                plain("/마법책: 마법서에서 분파 적성과 스킬 배치", 0x666666))));
        stack.set(DataComponents.TOOL, new Tool(List.of(), 0f, 0, false));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }

    public static boolean is(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr(KEY, false);
    }

    /** The skill keys are live: the staff is in the main hand. */
    public static boolean held(ServerPlayer player) {
        return is(player.getMainHandItem());
    }

    /** The player owns a staff somewhere, so the skill bar is worth showing. */
    public static boolean carried(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (is(inventory.getItem(i))) {
                return true;
            }
        }
        return false;
    }

    private static Component plain(String text, int rgb) {
        return Component.literal(text).setStyle(Style.EMPTY.withColor(rgb).withItalic(false));
    }
}
