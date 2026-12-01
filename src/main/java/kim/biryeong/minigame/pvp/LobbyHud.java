package kim.biryeong.minigame.pvp;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The lobby HUD, drawn with DisplayHud like the match HUD: a name plate at the top with the live match status
 * under it, a hint for the spot the player stands on (portal, altar, range) and the way around the island at the
 * bottom left. Without the resource pack the status goes to the action bar every two seconds.
 */
final class LobbyHud {
    static final String PREFIX = "magicalschool_lobby_";
    static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782, OK = 0x8EE29A;
    private static final float PLATE_X = 960, PLATE_Y = 62;

    private LobbyHud() {
    }

    static void clear(ServerPlayer player) {
        HudCanvas.clear(player, PREFIX);
    }

    static void render(ServerPlayer player, String name, String status, @Nullable String hint, int hintColor, int now) {
        if (!PolymerResourcePackUtils.hasMainPack(player.connection) || HudScreens.style() == null) {
            if (now % 40 == 0) {
                player.sendOverlayMessage(Component.empty()
                        .append(Component.literal(name + " · 무적  ").withColor(GOLD))
                        .append(Component.literal("마법 대전: " + status).withColor(IVORY)));
            }
            return;
        }
        if (HudScreens.active(player)) {
            // The spell book covers the screen; its backdrop is translucent, so the lobby HUD would show through.
            clear(player);
            return;
        }
        HudCanvas c = new HudCanvas(player, PREFIX, HudScreens.style());
        c.image("plate", "book_pvp_score", PLATE_X, PLATE_Y, 704, 96, 80, 0xC9B68A);
        c.label("title", name, UiFont.TITLE, PLATE_X, PLATE_Y - 10, 1, GOLD, Align.CENTER, 90);
        c.label("sub", "대기실  ·  무적  ·  주문 연습 가능", UiFont.SMALL, PLATE_X, PLATE_Y + 22, 1, MUTED, Align.CENTER, 90);
        c.label("status", "마법 대전: " + status, UiFont.SMALL, PLATE_X, 126, 1, IVORY, Align.CENTER, 90);

        if (hint != null) {
            c.label("hint", hint, UiFont.BODY, 960, 640, 1, hintColor, Align.CENTER, 90);
        }
        // A tracker at the top left, like a quest list: where things are on the island.
        c.label("way_title", "길잡이", UiFont.BODY, 60, 44, 1, GOLD, Align.LEFT, 90);
        c.rect("way_rule", 150, 66, 180, 2, 82, 0x6E5A3A);
        String[][] rows = {{"북쪽", "경기 포털"}, {"동쪽", "훈련장 · 허수아비"}, {"서쪽", "마법서 제단 · 분파 성소"},
                {"/나가기", "원래 있던 곳으로"}};
        for (int i = 0; i < rows.length; i++) {
            float y = 92 + i * 30;
            c.label("way_k" + i, rows[i][0], UiFont.SMALL, 60, y, 1, IVORY, Align.LEFT, 90);
            c.label("way_v" + i, rows[i][1], UiFont.SMALL, 170, y, 1, MUTED, Align.LEFT, 90);
        }
        c.finish();
    }
}
