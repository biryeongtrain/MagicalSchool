package kim.biryeong.minigame.magic.book;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Budget;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.SpellInput;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.ui.HudScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The spell book: a chest screen where a player sees their aptitudes and puts spells on keys.
 *
 * <pre>
 *  col 0     cols 1..4             col 8
 *  [school] [T1][T2][T3][T4]  ...  [좌클릭]   row 0
 *  [school] [T1][T2][T3][T4]  ...  [우클릭]   row 1
 *  ...                             [Q] [F] [help] [reset]
 * </pre>
 *
 * Left click a spell to pick it, then left click a key to put it there; right click a key to empty it.
 * Number keys 1..4 over a spell put it straight on that key. Every change goes through {@link Loadout#set},
 * so the aptitude rule is the same as for {@code /magic loadout}.
 */
public final class SpellBook extends SimpleGui {
    private static final Map<UUID, SpellBook> OPEN = new HashMap<>();
    public static final int KEY_COLUMN = 8;
    private static final int HELP_SLOT = 4 * 9 + KEY_COLUMN;
    private static final int RESET_SLOT = 5 * 9 + KEY_COLUMN;

    private final boolean pack;
    private @Nullable Spell selected;
    private @Nullable Component notice;

    private SpellBook(ServerPlayer player) {
        super(MenuType.GENERIC_9x6, player, false);
        this.pack = PolymerResourcePackUtils.hasMainPack(player.connection);
        setTitle(Component.literal("마법서 · 분파와 스킬 배치"));
        draw();
    }

    public static SpellBook open(ServerPlayer player) {
        SpellBook book = new SpellBook(player);
        book.open();
        return book;
    }

    /**
     * Opens the spell book the player's client can show: the full-screen DisplayHud book with the resource
     * pack, otherwise this chest screen. {@code classic} forces the chest screen.
     */
    public static void show(ServerPlayer player, boolean classic) {
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            player.sendOverlayMessage(plain(locked, 0xFF7070));
            return;
        }
        if (!classic && PolymerResourcePackUtils.hasMainPack(player.connection)) {
            HudScreens.open(player, new SpellBookScreen(player));
            return;
        }
        open(player);
    }

    /** Shuts the chest book if this player has it open (a match shuts it when the player is hit). */
    public static void closeIfOpen(ServerPlayer player) {
        SpellBook book = OPEN.get(player.getUUID());
        if (book != null && book.isOpen()) {
            book.close();
        }
    }

    /** Redraws the book if the player has it open, e.g. after an operator changed their aptitude. */
    public static void refresh(ServerPlayer player) {
        if (HudScreens.current(player) instanceof SpellBookScreen screen) {
            screen.refresh();
        }
        SpellBook book = OPEN.get(player.getUUID());
        if (book != null && book.isOpen()) {
            book.draw();
        }
    }

    @Override
    public void onOpen() {
        OPEN.put(player.getUUID(), this);
    }

    @Override
    public void onRemoved() {
        OPEN.remove(player.getUUID(), this);
    }

    /** Slot of a spell in the book: its school's row, its tier's column. */
    public static int slotOf(Spell spell) {
        int column = spell.spec().examAndPractice ? spell.tier() + 3 : spell.tier();
        return spell.school().ordinal() * 9 + column;
    }

    public static int slotOf(SkillKey key) {
        return key.ordinal() * 9 + KEY_COLUMN;
    }

    private void draw() {
        Map<SkillKey, Spell> loadout = Loadout.all(player);
        for (School school : School.values()) {
            int row = school.ordinal();
            setSlot(row * 9, schoolHeader(school, loadout));
            for (Spell spell : Spells.bySchool(school)) {
                setSlot(slotOf(spell), spellIcon(spell, loadout));
            }
            setSlot(row * 9 + KEY_COLUMN - 1, filler());
        }
        for (SkillKey key : SkillKey.values()) {
            setSlot(slotOf(key), keySlot(key, loadout.get(key)));
        }
        setSlot(HELP_SLOT, help());
        setSlot(RESET_SLOT, new GuiElementBuilder(Items.WRITABLE_BOOK)
                .setName(plain("기본 배치로 되돌리기", 0xF4D58D))
                .addLoreLine(plain("좌클릭: 풀구르 · 이그니스 · 글라시에스 · 녹스", 0x999999))
                .setCallback((index, type, input, gui) -> {
                    if (type.isLeft && !busy()) {
                        Loadout.reset(player);
                        Loadout.enforce(player);
                        selected = null;
                        say(plain("기본 배치로 되돌렸습니다", 0x9FE870));
                        click();
                        draw();
                    }
                }));
    }

    private GuiElementBuilder schoolHeader(School school, Map<SkillKey, Spell> loadout) {
        int aptitude = Aptitude.get(player, school);
        int used = Loadout.used(loadout, school);
        GuiElementBuilder builder = new GuiElementBuilder(headerItem(school))
                .setName(plain(school.title + " 분파", school.color).withStyle(style -> style.withBold(true)))
                .addLoreLine(plain(school.role, 0xBBBBBB))
                .addLoreLine(Component.empty())
                .addLoreLine(plain("적성 ", 0x999999).append(plain(aptitude + " / " + School.MAX_APTITUDE, 0xFFFFFF)))
                .addLoreLine(plain("사용 ", 0x999999).append(plain(used + " / " + aptitude, used == aptitude ? 0xFFD36B : 0xFFFFFF)))
                .addLoreLine(plain(gauge(used, aptitude), school.color))
                .addLoreLine(Component.empty())
                .addLoreLine(plain("비용  T1 10 · T2 20 · T3 35 · T4 50", 0x777777))
                .setCount(Math.max(1, Math.min(99, aptitude)))
                .setMaxCount(99);
        if (used > 0) {
            builder.glow();
        }
        return builder;
    }

    private GuiElementBuilder spellIcon(Spell spell, Map<SkillKey, Spell> loadout) {
        SkillKey on = keyOf(loadout, spell);
        String blocked = on == null ? blockReason(player, spell, loadout) : null;
        GuiElementBuilder builder = new GuiElementBuilder(fallbackItem(spell.school()));
        if (pack) {
            builder.model(MagicalSchoolMagic.id("skill/" + spell.spec().path));
        }
        builder.setName(blocked != null
                ? plain(spell.name(), 0x777777)
                : spell.title().setStyle(Style.EMPTY.withColor(spell.element().mid).withItalic(false).withBold(true)));
        builder.addLoreLine(plain(spell.school().title + " · T" + spell.tier() + " · 적성 비용 " + spell.cost(), spell.school().color));
        builder.addLoreLine(plain(spell.description(), 0xCCCCCC));
        builder.addLoreLine(plain("시전 " + seconds(spell.castTicks())
                + (spell.channelTicks() > 0 ? " + 유지 " + seconds(spell.channelTicks()) : "")
                + "   재사용 " + seconds(spell.cooldownTicks()), 0x999999));
        builder.addLoreLine(Component.empty());
        if (on != null) {
            builder.addLoreLine(plain("장착됨: " + on.label, 0x9FE870));
            builder.glow();
        } else if (blocked != null) {
            builder.addLoreLine(plain("장착 불가: " + blocked, 0xFF7070));
        }
        if (spell.equals(selected)) {
            builder.addLoreLine(plain("▶ 선택됨: 오른쪽 키 칸을 누르세요", 0xF4D58D));
            builder.glow();
        } else {
            builder.addLoreLine(plain("좌클릭: 선택   숫자 1~4: 그 키에 바로 장착", 0x777777));
        }
        builder.setCallback((index, type, input, gui) -> {
            if (busy()) {
                return;
            }
            if (type.numKey && type.value >= 1 && type.value <= SkillKey.values().length) {
                equip(SkillKey.values()[type.value - 1], spell);
            } else if (type.isLeft) {
                selected = spell.equals(selected) ? null : spell;
                click();
                draw();
            }
        });
        return builder;
    }

    private GuiElementBuilder keySlot(SkillKey key, @Nullable Spell spell) {
        GuiElementBuilder builder;
        if (spell == null) {
            builder = new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray())
                    .setName(plain(key.label + "  (비어 있음)", 0xF4D58D));
        } else {
            builder = new GuiElementBuilder(fallbackItem(spell.school()));
            if (pack) {
                builder.model(MagicalSchoolMagic.id("skill/" + spell.spec().path));
            }
            builder.setName(plain(key.label + "  ", 0xF4D58D).append(spell.title()))
                    .addLoreLine(plain(spell.school().title + " · T" + spell.tier() + " · 비용 " + spell.cost(), spell.school().color));
        }
        builder.addLoreLine(selected != null
                ? plain("좌클릭: " + selected.name() + " 장착", 0x9FE870)
                : plain("왼쪽에서 스킬을 먼저 고르세요", 0x777777));
        if (spell != null) {
            builder.addLoreLine(plain("우클릭: 해제", 0x777777));
        }
        builder.setCallback((index, type, input, gui) -> {
            if (busy()) {
                return;
            }
            if (type.isRight && spell != null) {
                equip(key, null);
            } else if (type.isLeft && selected != null) {
                equip(key, selected);
            }
        });
        return builder;
    }

    private void equip(SkillKey key, @Nullable Spell spell) {
        var result = Loadout.set(player, key, spell);
        if (result instanceof Loadout.Result.OverBudget(Budget.Over over)) {
            say(plain(SpellInput.overBudget(over), 0xFF7070));
            uiSound(SoundEvents.VILLAGER_NO, 0.6f, 1.2f);
        } else if (result instanceof Loadout.Result.Unavailable(String reason)) {
            say(plain(reason, 0xFF7070));
            uiSound(SoundEvents.VILLAGER_NO, 0.6f, 1.2f);
        } else {
            say(spell == null ? plain(key.label + " 키를 비웠습니다", 0xBBBBBB)
                    : plain(key.label + " ← ", 0xF4D58D).append(spell.title()));
            uiSound(SoundEvents.ENCHANTMENT_TABLE_USE, 0.5f, 1.4f);
            selected = null;
        }
        draw();
    }

    private GuiElementBuilder help() {
        GuiElementBuilder builder = new GuiElementBuilder(Items.BOOK)
                .setName(plain("사용법", 0xF4D58D))
                .addLoreLine(plain("분파마다 적성이 있습니다 (0~100).", 0xBBBBBB))
                .addLoreLine(plain("한 분파에서 장착한 스킬의 비용 합이", 0xBBBBBB))
                .addLoreLine(plain("그 분파 적성을 넘지 않으면 몇 개든 낄 수 있습니다.", 0xBBBBBB))
                .addLoreLine(Component.empty())
                .addLoreLine(plain("스킬 좌클릭 → 키 칸 좌클릭: 장착", 0x999999))
                .addLoreLine(plain("키 칸 우클릭: 해제", 0x999999))
                .addLoreLine(plain("스킬 위에서 숫자 1~4: 바로 장착", 0x999999));
        if (notice != null) {
            builder.addLoreLine(Component.empty()).addLoreLine(notice.copy());
        }
        return builder;
    }

    private void say(Component message) {
        notice = message;
        player.sendOverlayMessage(message);
    }

    private boolean busy() {
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            say(plain(locked, 0xFF7070));
            close();
            return true;
        }
        if (player.getSkillManager().isCasting()) {
            say(plain("시전 중에는 배치를 바꿀 수 없습니다", 0xFF7070));
            return true;
        }
        return false;
    }

    private void click() {
        uiSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.6f);
    }

    /** A sound only this player hears, at their ears. */
    private void uiSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.Holder.direct(sound), SoundSource.MASTER, player.getX(), player.getEyeY(), player.getZ(),
                volume, pitch, player.getRandom().nextLong()));
    }

    /** Why {@code spell} cannot go on any key right now, or null if it can. */
    static @Nullable String blockReason(ServerPlayer player, Spell spell, Map<SkillKey, Spell> loadout) {
        String access = Loadout.accessReason(player, spell);
        if (access != null) {
            return access;
        }
        int cap = Aptitude.get(player, spell.school());
        if (spell.cost() > cap) {
            return spell.school().title + " 적성 " + cap + " < 비용 " + spell.cost();
        }
        // It fits if it can replace something: an empty key, or a key whose spell frees enough of this school.
        int used = Loadout.used(loadout, spell.school());
        int freed = 0;
        for (SkillKey key : SkillKey.values()) {
            Spell there = loadout.get(key);
            freed = Math.max(freed, there != null && there.school() == spell.school() ? there.cost() : 0);
        }
        if (used - freed + spell.cost() > cap) {
            return "사용 " + used + "/" + cap + ", 비용 " + spell.cost();
        }
        return null;
    }

    static @Nullable SkillKey keyOf(Map<SkillKey, Spell> loadout, Spell spell) {
        for (var entry : loadout.entrySet()) {
            if (entry.getValue().equals(spell)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static GuiElementBuilder filler() {
        return new GuiElementBuilder(Items.STAINED_GLASS_PANE.black()).hideTooltip();
    }

    private static Item headerItem(School school) {
        return switch (school) {
            case FIRE -> Items.BLAZE_POWDER;
            case FROST -> Items.BLUE_ICE;
            case EARTH -> Items.ROOTED_DIRT;
            case STORM -> Items.BREEZE_ROD;
            case VOID -> Items.ENDER_EYE;
            case LIGHT -> Items.GLOWSTONE_DUST;
        };
    }

    /** Spell icon without the resource pack. */
    private static Item fallbackItem(School school) {
        return switch (school) {
            case FIRE -> Items.FIRE_CHARGE;
            case FROST -> Items.SNOWBALL;
            case EARTH -> Items.FLINT;
            case STORM -> Items.AMETHYST_SHARD;
            case VOID -> Items.ENDER_PEARL;
            case LIGHT -> Items.GLOW_BERRIES;
        };
    }

    /** Share of the aptitude in use, one square per 10. */
    private static String gauge(int used, int cap) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            out.append(i * 10 < used ? '■' : i * 10 < cap ? '□' : '·');
        }
        return out.toString();
    }

    static String seconds(int ticks) {
        return ticks % 20 == 0 ? ticks / 20 + "초" : String.format("%.1f초", ticks / 20f);
    }

    private static MutableComponent plain(String text, int rgb) {
        return Component.literal(text).setStyle(Style.EMPTY.withColor(rgb).withItalic(false));
    }

    /** For tests: the callbacks above, driven without a client. */
    public void clickSlot(int slot, eu.pb4.sgui.api.ClickType type) {
        var element = getGuiElement(slot);
        if (element != null) {
            element.getGuiCallback().click(slot, type, net.minecraft.world.inventory.ContainerInput.PICKUP, this);
        }
    }

    public List<String> loreOf(int slot) {
        var element = getGuiElement(slot);
        if (element == null) {
            return List.of();
        }
        var lore = element.getItemStack().get(net.minecraft.core.component.DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(Component::getString).toList();
    }
}
