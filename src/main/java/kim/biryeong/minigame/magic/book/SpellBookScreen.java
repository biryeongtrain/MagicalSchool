package kim.biryeong.minigame.magic.book;

import java.util.List;
import java.util.Map;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Budget;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.SpellInput;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.ui.Box;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreen;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/**
 * The spell book as a full-screen DisplayHud menu, for clients with the resource pack.
 *
 * <pre>
 *  마법서  GRIMOIRE ───────────────────────────────────────────── [닫기]
 *  [화염 ■■■□□]   화염 분파  강한 한 방…            적성 50 · 사용 30   주문 배치
 *  [얼음 ■□□□□]   ┌ T1 card ┐ ┌ T2 card ┐                              [좌클릭 | 풀구르]
 *  [땅  ]         └─────────┘ └─────────┘                              [우클릭 | 이그니스]
 *  [번개]         ┌ T3 card ┐ ┌ T4 card ┐                              [Q | 글라시에스]
 *  [공허]         └─────────┘ └─────────┘                              [F | 녹스]
 *  [빛  ]                                                               [기본 배치]
 * </pre>
 *
 * Click a school, click a spell card to pick it, then click a key to put it there. Every change goes through
 * {@link Loadout#set}, so the aptitude rule is the one {@code /magic loadout} and the chest book use.
 * Panels are item tiles from {@code tools/vfx/ui_art.py}, text is the Pretendard UI font, emblems are the spells'
 * own circle centres. Under 120 nodes per frame.
 */
public final class SpellBookScreen extends HudScreen {
    static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED_TEXT = 0xA7AFB8, DIM = 0x6E7782, OK = 0x8EE29A,
            WARN = 0xFFB86B, NO = 0xFF7A6E, NEUTRAL = 0xC9B68A, LOCKED = 0x6A6F78;
    private static final String[] NUMERALS = {"I", "II", "III", "IV"};

    // Layout (reference pixels on the 1920 x 1080 canvas).
    private static final float TAB_X = 286, TAB_Y = 248, TAB_STEP = 124, TAB_W = 368, TAB_H = 112;
    private static final float GAUGE_LEFT = TAB_X - TAB_W / 2 + 113, GAUGE_WIDTH = 230;
    private static final float CARD_W = 416, CARD_H = 288;
    private static final float[] CARD_X = {734, 1168}, CARD_Y = {404, 710};
    private static final float SLOT_X = 1650, SLOT_Y = 316, SLOT_STEP = 140, SLOT_W = 400, SLOT_H = 128;

    private School school;
    private boolean secondPage;
    private @Nullable Spell selected;
    private @Nullable SkillKey flash;
    private int flashUntil;

    public SpellBookScreen(ServerPlayer player) {
        super(player, "magicalschool_book");
        Spell first = Loadout.get(player, SkillKey.PRIMARY);
        this.school = first != null ? first.school() : School.FIRE;
    }

    public School school() {
        return school;
    }

    public @Nullable Spell selected() {
        return selected;
    }

    /** Redraws after something outside the screen changed (an operator set an aptitude). */
    public void refresh() {
        redraw();
    }

    @Override
    protected int refreshInterval() {
        return flash != null ? 2 : 0;
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    @Override
    protected void draw(Frame f) {
        HudCanvas c = f.canvas;
        if (flash != null && now() >= flashUntil) {
            flash = null;
        }
        Map<SkillKey, Spell> loadout = Loadout.all(player);
        c.image("backdrop", "book_backdrop", 960, 540, 1920, 1080, 100, 0xFFFFFF);
        c.sprite("watermark", Sprite.get("circle_" + school.id + "_outer"), 951, 557, 1, shade(school.color, 0.26f), 101);
        header(f);
        for (School s : School.values()) {
            tab(f, s, loadout);
        }
        schoolTitle(c, loadout);
        List<Spell> spells = Spells.bySchool(school).stream()
                .filter(spell -> spell.spec().examAndPractice == secondPage).toList();
        for (int i = 0; i < spells.size(); i++) {
            card(f, spells.get(i), CARD_X[i % 2], CARD_Y[i / 2], loadout);
        }
        c.label("page_number", secondPage ? "2 / 2" : "1 / 2", UiFont.SMALL, 951, 902, IVORY, Align.CENTER);
        button(f, "turn_page", new Box(secondPage ? 793 : 1109, 902, 200, 48),
                secondPage ? "이전 페이지" : "다음 페이지", () -> {
                    secondPage = !secondPage;
                    sound(SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.2f);
                });
        c.label("slots_title", "주문 배치", UiFont.BODY, SLOT_X - SLOT_W / 2 + 4, 222, GOLD, Align.LEFT);
        c.label("slots_hint", selected != null ? "키를 눌러 장착" : "좌클릭·우클릭·Q·F", UiFont.SMALL,
                SLOT_X + SLOT_W / 2 - 4, 224, selected != null ? GOLD : DIM, Align.RIGHT);
        for (SkillKey key : SkillKey.values()) {
            slot(f, key, loadout.get(key));
        }
        button(f, "reset", new Box(SLOT_X - SLOT_W / 2 + 96, 902, 176, 48), "기본 배치", () -> {
            if (busy()) {
                return;
            }
            Loadout.reset(player);
            Loadout.enforce(player);
            selected = null;
            notice("기본 배치로 되돌렸습니다", true);
            sound(SoundEvents.BOOK_PAGE_TURN, 0.7f, 1f);
        });
        // The two corners: the vanilla hotbar covers the bottom centre.
        c.label("hint_left", "좌클릭 선택    우클릭 취소·닫기", UiFont.SMALL, 110, 1040, DIM, Align.LEFT);
        c.label("hint_right", "휠 분파 넘기기    WASD 이동", UiFont.SMALL, 1810, 1040, DIM, Align.RIGHT);
    }

    private void header(Frame f) {
        HudCanvas c = f.canvas;
        float w = c.label("title", "마법서", UiFont.TITLE, 110, 74, GOLD, Align.LEFT);
        c.label("subtitle", "GRIMOIRE  ·  분파 적성과 주문 배치", UiFont.SMALL, 110 + w + 26, 80, MUTED_TEXT, Align.LEFT);
        c.image("divider", "book_divider", 960, 130, 1728, 16, 104, 0xB89B5E);
        button(f, "close", new Box(1758, 74, 176, 48), "닫기", () -> HudScreens.close(player));
    }

    private void tab(Frame f, School s, Map<SkillKey, Spell> loadout) {
        HudCanvas c = f.canvas;
        String key = "tab_" + s.id;
        float y = TAB_Y + s.ordinal() * TAB_STEP;
        float left = TAB_X - TAB_W / 2;
        int cap = Aptitude.get(player, s);
        int used = Loadout.used(loadout, s);
        String state = s == school ? "selected" : f.focused(key) ? "hover" : "normal";
        c.image(key, "book_tab_" + state, TAB_X, y, TAB_W, TAB_H, 106, s.color);
        c.image(key + "_sigil", "book_sigil_" + s.id, left + 60, y, 80, 80, 108, s == school || f.focused(key) ? 0xFFFFFF : 0xB0B0B0);
        c.label(key + "_name", s.title, UiFont.BODY, left + 112, y - 26, 1, s == school ? s.color : IVORY, Align.LEFT, 130);
        c.label(key + "_cap", "적성 " + cap, UiFont.SMALL, left + 344, y - 24, 1, MUTED_TEXT, Align.RIGHT, 130);
        c.label(key + "_used", "사용 " + used + " / " + cap, UiFont.SMALL, left + 112, y + 2, 1,
                used >= cap && cap > 0 ? GOLD : IVORY, Align.LEFT, 130);
        bar(c, key + "_cap_bar", cap, y, shade(s.color, 0.38f), 109);
        bar(c, key + "_used_bar", used, y, s.color, 110);
        f.target(key, new Box(TAB_X, y, TAB_W, TAB_H - 8), screen -> {
            if (school != s) {
                school = s;
                secondPage = false;
                sound(SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.2f);
            }
        });
    }

    private void bar(HudCanvas c, String key, int value, float y, int color, float depth) {
        float width = GAUGE_WIDTH * Math.clamp(value, 0, School.MAX_APTITUDE) / School.MAX_APTITUDE;
        if (width >= 1) {
            c.rect(key, GAUGE_LEFT + 1 + width / 2, y + 27, width, 8, depth, color);
        }
    }

    private void schoolTitle(HudCanvas c, Map<SkillKey, Spell> loadout) {
        int cap = Aptitude.get(player, school);
        int used = Loadout.used(loadout, school);
        float left = CARD_X[0] - CARD_W / 2;
        float w = c.label("school_title", school.title + " 분파", UiFont.TITLE, left + 4, 214, school.color, Align.LEFT);
        c.label("school_role", school.role, UiFont.BODY, left + w + 26, 218, MUTED_TEXT, Align.LEFT);
        c.label("school_budget", "적성 " + cap + "  ·  사용 " + used + "  ·  여유 " + Math.max(0, cap - used), UiFont.SMALL,
                CARD_X[1] + CARD_W / 2 - 4, 220, IVORY, Align.RIGHT);
    }

    private void card(Frame f, Spell spell, float cx, float cy, Map<SkillKey, Spell> loadout) {
        HudCanvas c = f.canvas;
        String key = "card_" + spell.spec().path;
        float x0 = cx - CARD_W / 2, y0 = cy - CARD_H / 2;
        SkillKey on = SpellBook.keyOf(loadout, spell);
        int cap = Aptitude.get(player, spell.school());
        boolean locked = spell.cost() > cap;
        String unavailable = spell.spec().examAndPractice ? Loadout.accessReason(player, spell) : null;
        String budget = unavailable == null && on == null && !locked ? SpellBook.blockReason(player, spell, loadout) : null;
        boolean dimmed = locked || unavailable != null;
        boolean picked = spell.equals(selected);
        String state = picked ? "selected" : f.focused(key) ? "hover" : "normal";

        c.image(key, "book_card_" + state, cx, cy, CARD_W, CARD_H, 106, dimmed ? LOCKED : spell.school().color);
        c.image(key + "_emblem", "book_emblem_" + spell.spec().path, x0 + 84, y0 + 108, 112, 112, 108,
                dimmed ? 0x8C8C8C : 0xFFFFFF);
        c.label(key + "_name", UiFont.TITLE.fit(spell.name(), 1, 198), UiFont.TITLE, x0 + 158, y0 + 58, 1,
                dimmed ? MUTED_TEXT : IVORY, Align.LEFT, 130);
        c.label(key + "_tier", NUMERALS[spell.tier() - 1], UiFont.TITLE, x0 + 392, y0 + 58, 1,
                dimmed ? DIM : shade(spell.school().color, 0.8f), Align.RIGHT, 130);
        String info = "시전 " + SpellBook.seconds(spell.castTicks())
                + (spell.channelTicks() > 0 ? " + " + SpellBook.seconds(spell.channelTicks()) : "")
                + "  ·  재사용 " + SpellBook.seconds(spell.cooldownTicks());
        c.label(key + "_info", UiFont.SMALL.fit(info, 1, 232), UiFont.SMALL, x0 + 160, y0 + 100, 1,
                dimmed ? DIM : spell.school().color, Align.LEFT, 130);
        List<String> lines = UiFont.SMALL.wrap(spell.description(), 1, 230, 3);
        for (int i = 0; i < 3; i++) {
            if (i < lines.size()) {
                c.label(key + "_desc" + i, lines.get(i), UiFont.SMALL, x0 + 160, y0 + 136 + i * 26, 1,
                        dimmed ? DIM : MUTED_TEXT, Align.LEFT, 130);
            }
        }

        String status;
        int statusColor;
        if (unavailable != null) {
            status = unavailable;
            statusColor = NO;
        } else if (picked) {
            status = on != null ? "▶ 선택됨 · 옮길 키를 누르세요" : "▶ 선택됨 · 오른쪽 키 칸을 누르세요";
            statusColor = GOLD;
        } else if (on != null) {
            status = "● 장착됨 · " + on.label;
            statusColor = OK;
        } else if (locked) {
            status = "잠김 · 적성 " + spell.cost() + " 필요 (현재 " + cap + ")";
            statusColor = NO;
        } else if (budget != null) {
            status = "여유 부족 · " + budget;
            statusColor = WARN;
        } else {
            status = f.focused(key) ? "좌클릭으로 선택" : "장착 가능";
            statusColor = f.focused(key) ? IVORY : DIM;
        }
        c.label(key + "_status", UiFont.SMALL.fit(status, 1, 280), UiFont.SMALL, x0 + 26, y0 + 257, 1,
                statusColor, Align.LEFT, 130);
        c.label(key + "_cost", "비용 " + spell.cost(), UiFont.SMALL, x0 + 390, y0 + 257, 1, locked ? NO : IVORY,
                Align.RIGHT, 130);

        f.target(key, new Box(cx, cy, CARD_W - 16, CARD_H - 16), screen -> pick(spell, locked, unavailable));
    }

    private void slot(Frame f, SkillKey keyOf, @Nullable Spell spell) {
        HudCanvas c = f.canvas;
        String key = "slot_" + keyOf.id;
        float y = SLOT_Y + keyOf.ordinal() * SLOT_STEP;
        float x0 = SLOT_X - SLOT_W / 2, y0 = y - SLOT_H / 2;
        boolean flashing = keyOf == flash;
        String state = selected != null || flashing ? "target" : f.focused(key) ? "hover" : "normal";
        int tint = flashing ? OK : spell != null ? spell.school().color : selected != null ? GOLD : NEUTRAL;
        if (selected != null && f.focused(key)) {
            tint = 0xFFFFFF;
        }
        c.image(key, "book_slot_" + state, SLOT_X, y, SLOT_W, SLOT_H, 106, tint);
        c.label(key + "_key", keyOf.label, keyOf.label.length() > 1 ? UiFont.BODY : UiFont.TITLE, x0 + 60, y0 + 64, 1,
                GOLD, Align.CENTER, 130);
        if (spell != null) {
            c.image(key + "_icon", "book_emblem_" + spell.spec().path, x0 + 166, y0 + 64, 80, 80, 108, 0xFFFFFF);
            c.label(key + "_name", spell.name(), UiFont.BODY, x0 + 216, y0 + 48, 1, IVORY, Align.LEFT, 130);
            c.label(key + "_sub", UiFont.SMALL.fit(spell.school().title + " · " + NUMERALS[spell.tier() - 1] + " · 비용 "
                    + spell.cost(), 1, 160), UiFont.SMALL, x0 + 216, y0 + 82, 1, spell.school().color, Align.LEFT, 130);
            String clear = key + "_clear";
            c.label(clear, "×", UiFont.TITLE, x0 + 372, y0 + 32, 1, f.focused(clear) ? NO : DIM, Align.CENTER, 131);
        } else {
            c.label(key + "_name", "비어 있음", UiFont.BODY, x0 + 140, y0 + 48, 1, DIM, Align.LEFT, 130);
            c.label(key + "_sub", selected != null ? selected.name() + " 장착" : "주문을 골라 장착하세요", UiFont.SMALL,
                    x0 + 140, y0 + 82, 1, selected != null ? GOLD : DIM, Align.LEFT, 130);
        }
        f.target(key, new Box(SLOT_X, y, SLOT_W - 12, SLOT_H - 12), screen -> slotClicked(keyOf, spell));
        if (spell != null) {
            f.target(key + "_clear", new Box(x0 + 372, y0 + 32, 44, 44), screen -> equip(keyOf, null));
        }
    }

    private void button(Frame f, String key, Box box, String label, Runnable action) {
        boolean hot = f.focused(key);
        f.canvas.image(key, hot ? "book_button_hover" : "book_button_normal", box.x(), box.y(), box.width(), box.height(),
                108, GOLD);
        f.canvas.label(key + "_label", label, UiFont.BODY, box.x(), box.y(), 1, hot ? IVORY : GOLD, Align.CENTER, 130);
        f.target(key, box, screen -> action.run());
    }

    // ---- actions --------------------------------------------------------------------------------------------------

    private void pick(Spell spell, boolean locked, @Nullable String unavailable) {
        if (unavailable != null) {
            notice(unavailable, false);
            sound(SoundEvents.VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        if (locked) {
            notice(spell.name() + " · " + spell.school().title + " 적성 " + spell.cost() + " 필요 (현재 "
                    + Aptitude.get(player, spell.school()) + ")", false);
            sound(SoundEvents.VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        selected = spell.equals(selected) ? null : spell;
        sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, selected == null ? 1.2f : 1.7f);
    }

    private void slotClicked(SkillKey key, @Nullable Spell there) {
        if (selected != null) {
            equip(key, selected);
        } else if (there != null) {
            // Nothing picked: pick up the spell on this key to move it.
            selected = there;
            school = there.school();
            secondPage = there.spec().examAndPractice;
            sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.7f);
        } else {
            notice("먼저 가운데에서 주문을 고르세요", false);
        }
    }

    /** Puts {@code spell} on {@code key} (null empties it). Public for tests; same path as a click. */
    public void equip(SkillKey key, @Nullable Spell spell) {
        if (busy()) {
            return;
        }
        var result = Loadout.set(player, key, spell);
        if (result instanceof Loadout.Result.OverBudget(Budget.Over over)) {
            notice(SpellInput.overBudget(over), false);
            sound(SoundEvents.VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        if (result instanceof Loadout.Result.Unavailable(String reason)) {
            notice(reason, false);
            sound(SoundEvents.VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        if (spell == null) {
            notice(key.label + " 키를 비웠습니다", true);
            sound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, 0.6f, 1.1f);
        } else {
            notice(key.label + "  ←  " + spell.name(), true);
            sound(SoundEvents.ENCHANTMENT_TABLE_USE, 0.55f, 1.4f);
            flash = key;
            flashUntil = now() + 10;
        }
        selected = null;
    }

    @Override
    protected void onBack() {
        if (selected != null) {
            selected = null;
            sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.3f, 1.1f);
        } else {
            super.onBack();
        }
    }

    /** The scroll wheel (a hotbar slot change) turns to the previous or next school. */
    @Override
    protected void onHotbar(int slot) {
        int held = player.getInventory().getSelectedSlot();
        int delta = Math.floorMod(slot - held + 4, 9) - 4;
        if (delta == 0) {
            return;
        }
        School[] all = School.values();
        school = all[Math.floorMod(school.ordinal() + Integer.signum(delta), all.length)];
        secondPage = false;
        sound(SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.2f);
    }

    /** Select a school as its tab would (tests and commands). */
    public void showSchool(School next) {
        school = next;
        secondPage = false;
        redraw();
    }

    @Override
    protected String blockedReason() {
        return Loadout.lockReason(player);
    }

    /** A game lock (taking damage in a match) shuts the book. */
    @Override
    protected boolean stillValid() {
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(locked).withColor(NO));
            return false;
        }
        return true;
    }

    private boolean busy() {
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            notice(locked, false);
            return true;
        }
        if (player.getSkillManager().isCasting()) {
            notice("시전 중에는 배치를 바꿀 수 없습니다", false);
            return true;
        }
        return false;
    }

    private void sound(SoundEvent event, float volume, float pitch) {
        if (player.hasDisconnected()) {
            return;
        }
        player.connection.send(new ClientboundSoundPacket(Holder.direct(event), SoundSource.MASTER, player.getX(),
                player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
    }

    static int shade(int rgb, float k) {
        int r = Math.round(((rgb >> 16) & 255) * k), g = Math.round(((rgb >> 8) & 255) * k), b = Math.round((rgb & 255) * k);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }
}
