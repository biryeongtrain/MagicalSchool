package kim.biryeong.minigame.pvp;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The match HUD, drawn every tick with DisplayHud (unchanged nodes send nothing): the score plate at the top,
 * the kill feed at the top right, a banner while downed or between rounds, the spawn protection timer and the
 * zone the player stands in. Depths stay below 100, so the full-screen spell book covers it. Without the
 * resource pack the score goes to the action bar instead.
 */
final class PvpHud {
    static final String PREFIX = "magicalschool_pvp_";
    private static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782, OK = 0x8EE29A,
            WARN = 0xFFB86B, NO = 0xFF7A6E;
    private static final float PLATE_X = 960, PLATE_Y = 62;

    private PvpHud() {
    }

    static void clear(ServerPlayer player) {
        HudCanvas.clear(player, PREFIX);
    }

    static void render(PvpMatch match, PvpMatch.Member member) {
        ServerPlayer player = member.player;
        if (!PolymerResourcePackUtils.hasMainPack(player.connection) || HudScreens.style() == null) {
            if (match.now() % 20 == 0 && !member.downed()) {
                player.sendOverlayMessage(Component.empty()
                        .append(Component.literal(PvpTeam.RED.title + " " + match.score(PvpTeam.RED)).withColor(PvpTeam.RED.color))
                        .append(Component.literal("  :  ").withColor(MUTED))
                        .append(Component.literal(match.score(PvpTeam.BLUE) + " " + PvpTeam.BLUE.title).withColor(PvpTeam.BLUE.color))
                        .append(Component.literal("   " + clock(match)).withColor(IVORY)));
            }
            return;
        }
        HudCanvas c = new HudCanvas(player, PREFIX, HudScreens.style());
        score(c, match);
        c.label("you", "당신: " + member.team.title + " 팀  ·  " + member.kills + "킬 " + member.deaths + "데스", UiFont.SMALL,
                PLATE_X, 126, 1, member.team.color, Align.CENTER, 90);
        feed(c, match);
        banner(c, match, member);
        zone(c, match, member);
        c.finish();
    }

    private static String clock(PvpMatch match) {
        return switch (match.phase()) {
            case PLAYING -> PvpRules.clock(match.ticksLeft());
            case WAITING -> "대기";
            case ROUND_END -> "종료";
            default -> "--:--";
        };
    }

    private static void score(HudCanvas c, PvpMatch match) {
        c.image("plate", "book_pvp_score", PLATE_X, PLATE_Y, 704, 96, 80, 0xC9B68A);
        float redX = PLATE_X - 230, blueX = PLATE_X + 230;
        c.rect("red_strip", redX, PLATE_Y + 26, 196, 3, 82, PvpTeam.RED.color);
        c.rect("blue_strip", blueX, PLATE_Y + 26, 196, 3, 82, PvpTeam.BLUE.color);
        c.label("red_name", PvpTeam.RED.title, UiFont.SMALL, redX - 84, PLATE_Y - 2, 1, PvpTeam.RED.color, Align.LEFT, 90);
        c.label("red_score", Integer.toString(match.score(PvpTeam.RED)), UiFont.TITLE, redX + 82, PLATE_Y - 3, 1.15f,
                PvpTeam.RED.color, Align.RIGHT, 90);
        c.label("blue_name", PvpTeam.BLUE.title, UiFont.SMALL, blueX + 84, PLATE_Y - 2, 1, PvpTeam.BLUE.color, Align.RIGHT, 90);
        c.label("blue_score", Integer.toString(match.score(PvpTeam.BLUE)), UiFont.TITLE, blueX - 82, PLATE_Y - 3, 1.15f,
                PvpTeam.BLUE.color, Align.LEFT, 90);
        c.label("clock", clock(match), UiFont.TITLE, PLATE_X, PLATE_Y - 10, 1, IVORY, Align.CENTER, 90);
        String sub = match.phase() == PvpMatch.Phase.WAITING ? "상대 팀을 기다리는 중"
                : "목표 " + PvpRules.SCORE_LIMIT + "킬  ·  라운드 " + match.round();
        c.label("goal", sub, UiFont.SMALL, PLATE_X, PLATE_Y + 22, 1, MUTED, Align.CENTER, 90);
    }

    private static void feed(HudCanvas c, PvpMatch match) {
        var rows = match.feed();
        float right = 1880;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(rows.size() - 1 - i);
            float y = 40 + i * 46;
            c.image("feed" + i, "book_pvp_feed", right - 224, y, 448, 40, 80, 0xFFFFFF);
            float w = c.label("feed" + i + "_v", row.victim(), UiFont.BODY, right - 18, y, 1, row.victimTeam().color, Align.RIGHT, 90);
            float a = c.label("feed" + i + "_a", "▶", UiFont.SMALL, right - 18 - w - 12, y, 1, MUTED, Align.RIGHT, 90);
            c.label("feed" + i + "_k", row.killer(), UiFont.BODY, right - 18 - w - 24 - a, y, 1, row.killerTeam().color, Align.RIGHT, 90);
        }
    }

    private static void banner(HudCanvas c, PvpMatch match, PvpMatch.Member member) {
        String title = null, sub = null;
        int color = IVORY;
        if (match.phase() == PvpMatch.Phase.ROUND_END) {
            PvpTeam winner = match.lastWinner();
            title = winner == null ? "무승부" : winner.title + " 팀 승리";
            color = winner == null ? IVORY : winner.color;
            sub = match.score(PvpTeam.RED) + " : " + match.score(PvpTeam.BLUE) + "  ·  다음 라운드까지 "
                    + (match.phaseTicksLeft() + 19) / 20 + "초";
        } else if (member.downed()) {
            title = "쓰러졌습니다";
            color = NO;
            int left = Math.max(1, (member.downUntil - match.now() + 19) / 20);
            String killer = null;
            if (member.killer != null) {
                for (PvpMatch.Member other : match.members()) {
                    if (other.id.equals(member.killer)) {
                        killer = other.player.getScoreboardName();
                    }
                }
            }
            sub = (killer != null ? "처치: " + killer + "  ·  " : "") + "부활까지 " + left + "초";
        }
        if (title != null) {
            c.image("banner", "book_pvp_banner", 960, 400, 1024, 160, 80, 0xF4D58D);
            c.label("banner_title", title, UiFont.TITLE, 960, 382, 1.2f, color, Align.CENTER, 90);
            c.label("banner_sub", sub, UiFont.BODY, 960, 426, 1, IVORY, Align.CENTER, 90);
        }
    }

    private static void zone(HudCanvas c, PvpMatch match, PvpMatch.Member member) {
        if (member.downed()) {
            return;
        }
        int protectedTicks = member.protectedUntil - match.now();
        if (protectedTicks > 0) {
            c.label("protect", String.format("소환 보호  %.1f초", protectedTicks / 20f), UiFont.SMALL, 960, 610, 1, GOLD,
                    Align.CENTER, 90);
        }
        PvpTeam base = match.arena().baseAt(member.player.position());
        String text;
        int color;
        if (base == member.team) {
            text = "● 기지 안: 마법서 배치가 바로 적용됩니다";
            color = OK;
        } else if (base != null) {
            text = "● 적 기지 결계: 계속 피해를 받습니다";
            color = NO;
        } else {
            text = "기지 밖: 새로 낀 주문은 5초 뒤 사용 가능";
            color = DIM;
        }
        c.label("zone", text, UiFont.SMALL, 60, 1040, 1, color, Align.LEFT, 90);
        if (base == member.team.other()) {
            c.label("zone_warn", "적 기지 결계 안입니다. 물러나세요!", UiFont.BODY, 960, 660, 1, WARN, Align.CENTER, 90);
        }
    }
}
