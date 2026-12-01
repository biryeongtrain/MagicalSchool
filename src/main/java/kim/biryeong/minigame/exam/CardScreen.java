package kim.biryeong.minigame.exam;

import java.util.List;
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

/**
 * Cards for one {@link Offer}, in the spell book's style: three cards in a row (six in two rows for a major),
 * a countdown, and "건너뛰기" for offers that may be skipped. Clicking a card takes it and closes the screen.
 */
final class CardScreen extends HudScreen {
    static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782;
    private static final float CARD_W = 416, CARD_H = 288;
    private static final int SCHOOL_INPUT_SETTLE_TICKS = 4;

    private final Offer offer;
    private int selectableAt;

    CardScreen(ServerPlayer player, Offer offer) {
        super(player, "magicalschool_cards");
        this.offer = offer;
    }

    static boolean show(ServerPlayer player, Offer offer) {
        return HudScreens.open(player, new CardScreen(player, offer));
    }

    boolean presents(Offer offer) {
        return this.offer == offer;
    }

    @Override
    protected void onOpen() {
        selectableAt = now() + switch (offer.kind) {
            case MAJOR, MINOR -> SCHOOL_INPUT_SETTLE_TICKS;
            default -> 0;
        };
    }

    @Override
    protected int refreshInterval() {
        return 10;
    }

    @Override
    protected boolean stillValid() {
        return offer.open();
    }

    @Override
    protected void onBack() {
        // Right click does not throw a choice away; the countdown or a card ends the screen.
    }

    @Override
    protected void draw(Frame f) {
        HudCanvas c = f.canvas;
        c.image("backdrop", "book_backdrop", 960, 540, 1920, 1080, 100, 0xFFFFFF);
        float w = c.label("title", offer.kind.title, UiFont.TITLE, 110, 74, GOLD, Align.LEFT);
        String subtitle = offer.progress == null ? offer.kind.subtitle : offer.progress.label();
        c.label("subtitle", subtitle, UiFont.SMALL, 110 + w + 26, 80, MUTED, Align.LEFT);
        c.image("divider", "book_divider", 960, 130, 1728, 16, 104, 0xB89B5E);
        int left = Math.max(0, offer.deadline - now());
        c.label("timer", ExamRules.clock(left), UiFont.TITLE, 1810, 74, left < 100 ? 0xFF7A6E : IVORY, Align.RIGHT);
        List<Offer.Card> cards = offer.cards;
        int perRow = 3;
        int rows = (cards.size() + perRow - 1) / perRow;
        for (int i = 0; i < cards.size(); i++) {
            int row = i / perRow, col = i % perRow;
            int inRow = Math.min(perRow, cards.size() - row * perRow);
            float cx = 960 + (col - (inRow - 1) / 2f) * 470;
            float cy = rows == 1 ? 470 : 340 + row * 320;
            card(f, i, cards.get(i), cx, cy);
        }
        if (offer.skippable) {
            Box skip = new Box(960, rows > 1 ? 860 : 760, 220, 52);
            boolean hot = f.focused("skip");
            c.image("skip", hot ? "book_button_hover" : "book_button_normal", skip.x(), skip.y(), skip.width(), skip.height(), 108, GOLD);
            c.label("skip_label", "건너뛰기", UiFont.BODY, skip.x(), skip.y(), 1, hot ? IVORY : GOLD, Align.CENTER, 130);
            f.target("skip", skip, screen -> choose(-1));
        }
        c.label("hint", "좌클릭: 고르기", UiFont.SMALL, 110, 1040, DIM, Align.LEFT);
    }

    private void card(Frame f, int index, Offer.Card card, float cx, float cy) {
        HudCanvas c = f.canvas;
        String key = "card" + index;
        float x0 = cx - CARD_W / 2, y0 = cy - CARD_H / 2;
        boolean hot = f.focused(key);
        c.image(key, hot ? "book_card_selected" : "book_card_normal", cx, cy, CARD_W, CARD_H, 106, card.color());
        c.image(key + "_icon", card.icon(), x0 + 84, y0 + 108, 112, 112, 108, 0xFFFFFF);
        c.label(key + "_name", UiFont.TITLE.fit(card.title(), 1, 232), UiFont.TITLE, x0 + 158, y0 + 54, 1, IVORY, Align.LEFT, 130);
        c.label(key + "_tag", UiFont.SMALL.fit(card.tag(), 1, 232), UiFont.SMALL, x0 + 160, y0 + 90, 1, card.tagColor(), Align.LEFT, 130);
        List<String> lines = UiFont.SMALL.wrap(card.description(), 1, 230, 4);
        for (int i = 0; i < lines.size(); i++) {
            c.label(key + "_desc" + i, lines.get(i), UiFont.SMALL, x0 + 160, y0 + 126 + i * 26, 1, MUTED, Align.LEFT, 130);
        }
        c.label(key + "_extra", UiFont.SMALL.fit(card.extra(), 1, 360), UiFont.SMALL, x0 + 26, y0 + 257, 1,
                hot ? GOLD : DIM, Align.LEFT, 130);
        c.label(key + "_number", Integer.toString(index + 1), UiFont.BODY, x0 + 392, y0 + 257, 1, hot ? GOLD : DIM, Align.RIGHT, 130);
        f.target(key, new Box(cx, cy, CARD_W - 16, CARD_H - 16), screen -> choose(index));
    }

    /** Number keys 1..n pick a card. */
    @Override
    protected void onHotbar(int slot) {
        if (slot < offer.cards.size()) {
            choose(slot);
        }
    }

    private void choose(int index) {
        // One gesture can leave click and hotbar packets queued behind the screen change.
        if (!offer.open() || now() < selectableAt) {
            return;
        }
        sound(index >= 0 ? SoundEvents.ENCHANTMENT_TABLE_USE : SoundEvents.BOOK_PAGE_TURN, 0.6f, index >= 0 ? 1.3f : 1f);
        // The callback may open the next offer synchronously.
        HudScreens.close(player);
        offer.choose(index);
    }

    private void sound(SoundEvent event, float volume, float pitch) {
        if (!player.hasDisconnected()) {
            player.connection.send(new ClientboundSoundPacket(Holder.direct(event), SoundSource.MASTER, player.getX(),
                    player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
        }
    }
}
