package kim.biryeong.minigame.exam;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The exam HUD (DisplayHud, redrawn each tick; unchanged nodes send nothing): the ward, the clock and where the
 * run is at the top; what to do now under it; damage leaders on the left; events on the right; a banner while down;
 * the results at the end. Boss encounters share one plate for health and the exam counters. Without the resource
 * pack, the native boss bar and action bar provide the same live state.
 */
final class RunHud {
    static final String PREFIX = "magicalschool_exam_";
    private static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782, OK = 0x8EE29A,
            WARN = 0xFFB86B, NO = 0xFF7A6E;
    private static final int HEALTH_WIDTH = 780;
    private static final int HEALTH_LEFT = 960 - HEALTH_WIDTH / 2;
    private static final int HEALTH_Y = 84;

    record DamageLeader(RunPlayer member, float damage, String value) {
    }

    static List<DamageLeader> damageLeaders(Collection<RunPlayer> members) {
        return members.stream()
                .filter(member -> member.stat(RunPlayer.Stat.DAMAGE) > 0)
                .sorted(Comparator.comparingDouble((RunPlayer member) -> member.stat(RunPlayer.Stat.DAMAGE)).reversed())
                .limit(5)
                .map(member -> {
                    float damage = member.stat(RunPlayer.Stat.DAMAGE);
                    return new DamageLeader(member, damage, String.format(Locale.ROOT, "%,.1f", damage));
                })
                .toList();
    }

    private RunHud() {
    }

    static void clear(ServerPlayer player) {
        HudCanvas.clear(player, PREFIX);
    }

    static boolean available(ServerPlayer player) {
        return HudScreens.style() != null && PolymerResourcePackUtils.hasMainPack(player.connection);
    }

    static void render(ExamRun run, RunPlayer member, List<DamageLeader> damageLeaders) {
        ServerPlayer player = member.player;
        Boss boss = run.phase() == ExamRun.Phase.BOSS ? run.boss() : null;
        boolean packed = available(player);
        boolean covered = HudScreens.active(player) || ExamScenes.watching(player);
        if (boss != null) {
            if (!packed && !covered) {
                boss.bar().addPlayer(player);
            } else {
                boss.bar().removePlayer(player);
            }
        }
        // The same owner clears the custom bar and all other exam nodes when a scene or menu takes over.
        if (!packed || covered) {
            clear(player);
        }
        if (covered) {
            return;
        }
        if (!packed) {
            if (run.phase() != ExamRun.Phase.RESULTS && run.now() % 20 == 0) {
                String objective = objective(run, member);
                String status = "결계 " + run.ward() + "  ·  " + ExamRules.clock(run.elapsed());
                player.sendOverlayMessage(Component.literal(objective.isEmpty() ? status : status + "  ·  " + objective).withColor(IVORY));
            }
            return;
        }
        HudCanvas c = new HudCanvas(player, PREFIX, HudScreens.style());
        if (run.phase() == ExamRun.Phase.RESULTS && run.results() != null) {
            results(c, run, member, run.results());
            c.finish();
            return;
        }
        if (boss != null) {
            bossPlate(c, run, boss);
        } else {
            plate(c, run);
        }
        String objective = objective(run, member);
        if (!objective.isEmpty()) {
            c.label("objective", objective, UiFont.BODY, 960, 134, 1, member.alive() ? IVORY : MUTED, Align.CENTER, 90);
        }
        if (run.phase() != ExamRun.Phase.BRIEFING) {
            damageChart(c, member, damageLeaders);
        }
        feed(c, run);
        build(c, member);
        if (member.life() == RunPlayer.Life.DOWNED) {
            int left = Math.max(0, (member.downUntil - run.now() + 19) / 20);
            banner(c, "쓰러졌습니다", NO, member.selfRise
                    ? left + "초 뒤 스스로 일어납니다 · 결계 -1"
                    : left + "초 뒤 영혼이 됩니다 · 결계 -1");
        } else if (member.life() == RunPlayer.Life.GHOST) {
            banner(c, "영혼", MUTED, "다음 방에 들어가면 되살아납니다");
        }
        c.finish();
    }

    private static int wardColor(ExamRun run) {
        float wardRatio = run.wardStart() <= 0 ? 0 : run.ward() / (float) run.wardStart();
        return wardRatio > 0.5f ? OK : wardRatio > 0.25f ? WARN : NO;
    }

    private static void plate(HudCanvas c, ExamRun run) {
        c.image("plate", "book_pvp_score", 960, 62, 704, 96, 80, 0xC9B68A);
        c.label("ward_name", "결계", UiFont.SMALL, 960 - 314, 60, 1, MUTED, Align.LEFT, 90);
        c.label("ward", "◆ " + run.ward(), UiFont.TITLE, 960 - 150, 58, 1.1f, wardColor(run), Align.RIGHT, 90);
        c.label("clock", ExamRules.clock(run.elapsed()), UiFont.TITLE, 960, 52, 1, IVORY, Align.CENTER, 90);
        c.label("target", "목표 " + ExamRules.clock(ExamRules.TARGET_TICKS) + " · 종 " + ExamRules.clock(ExamRules.TIME_LIMIT_TICKS), UiFont.SMALL, 960, 84, 1, DIM, Align.CENTER, 90);
        String where = switch (run.phase()) {
            case BRIEFING -> "출발 준비";
            case ROOMS -> (run.act() + 1) + "막 · " + ExamRules.actName(run.act());
            case INTERMISSION -> "막간 휴식";
            default -> "";
        };
        c.label("where", where, UiFont.SMALL, 960 + 314, 60, 1, GOLD, Align.RIGHT, 90);
    }

    private static void bossPlate(HudCanvas c, ExamRun run, Boss boss) {
        c.image("boss_plate", "book_boss_plate", 960, 80, 864, 144, 80, 0xD5B78D);
        c.label("boss_name", boss.title(), UiFont.TITLE, 960, 45, 1.05f, IVORY, Align.CENTER, 90);
        String status = boss.statusText();
        if (!status.isEmpty()) {
            c.label("boss_status", status, UiFont.BODY, 960, 122, 1, boss.stunned() ? OK : GOLD, Align.CENTER, 90);
        }
        c.label("ward_name", "결계", UiFont.SMALL, HEALTH_LEFT + 10, 122, 1, MUTED, Align.LEFT, 90);
        c.label("ward", "◆ " + run.ward(), UiFont.BODY, HEALTH_LEFT + 76, 122, 1, wardColor(run), Align.LEFT, 90);
        c.label("clock", ExamRules.clock(run.elapsed()) + " / " + ExamRules.clock(ExamRules.TIME_LIMIT_TICKS),
                UiFont.BODY, HEALTH_LEFT + HEALTH_WIDTH - 10, 122, 1, IVORY, Align.RIGHT, 90);

        int current = Math.round(boss.healthRatio() * HEALTH_WIDTH);
        int trailing = Math.round(boss.trailHealth() * HEALTH_WIDTH);
        if (trailing > current) {
            float gap = trailing - current;
            c.image("boss_trail", "book_boss_fill", HEALTH_LEFT + current + gap / 2, HEALTH_Y, gap, 16, 83, 0xE5B079);
        }
        if (current > 0) {
            boolean protectedBoss = boss.damageBlocked() || boss.sealed();
            int tint = switch (boss.act) {
                case 0 -> protectedBoss ? 0xAD6769 : 0xF45F59;
                case 1 -> protectedBoss ? 0x8975AF : 0xBA7BEC;
                default -> protectedBoss ? 0x779AB4 : 0x81DDF4;
            };
            c.image("boss_health", "book_boss_fill", HEALTH_LEFT + current / 2f, HEALTH_Y, current, 16, 84, tint);
        }
        for (int i = 1; i < 4; i++) {
            c.rect("boss_tick_" + i, HEALTH_LEFT + i * HEALTH_WIDTH / 4f, HEALTH_Y, 2, 16, 85, 0x392B2F);
        }
    }

    static String objective(ExamRun run, RunPlayer member) {
        Squad squad = member.squad();
        int now = run.now();
        switch (run.phase()) {
            case PREPARING:
                return "시험장을 준비하는 중";
            case BRIEFING:
                return Math.max(0, (ExamRules.BRIEFING_TICKS - run.phaseTicks() + 19) / 20) + "초 뒤 출발";
            case INTERMISSION:
                return Math.max(0, (ExamRules.INTERMISSION_TICKS - run.phaseTicks() + 19) / 20)
                        + "초 뒤 " + ExamRules.actName(run.act() + 1);
            case BOSS:
            case RESULTS:
            case CLOSED:
                return "";
            default:
                break;
        }
        if (squad == null) {
            return "";
        }
        switch (squad.step()) {
            case ROOM: {
                Room fight = squad.fight();
                String room = "방 " + (squad.row() + 1) + "/" + squad.rooms() + " · " + squad.room().title;
                if (fight == null) {
                    return room;
                }
                int countdown = fight.countdown(now);
                if (countdown > 0) {
                    return room + " · " + (countdown + 19) / 20 + "초 뒤 적이 나타납니다";
                }
                return room + " · 처치 " + fight.killed() + "/" + fight.total()
                        + (fight.wavesLeft() > 0 ? " · 남은 무리 " + fight.wavesLeft() : "");
            }
            case REWARD: {
                int done = 0;
                for (RunPlayer other : squad.members()) {
                    if (ExamGame.offer(other.player) == null) {
                        done++;
                    }
                }
                return "보상 선택 · " + done + "/" + squad.size() + "명";
            }
            case VOTE: {
                RoomType[] behind = squad.behind();
                int[] count = new int[2];
                for (int side : squad.votes.values()) {
                    count[side]++;
                }
                int left = Math.max(0, (ExamRules.VOTE_TICKS - (now - squad.stepStart) + 19) / 20);
                if (squad.row() >= squad.rooms() - 1) {
                    return left + "초 뒤 보스방으로 이동";
                }
                return "◀ " + behind[0].title + " " + count[0] + "   ·   " + behind[1].title + " " + count[1] + " ▶   (" + left + "초)";
            }
            default:
                return "";
        }
    }

    private static void damageChart(HudCanvas c, RunPlayer viewer, List<DamageLeader> leaders) {
        float x = 40, y = 230, width = 270;
        c.label("damage_title", "누적 피해량", UiFont.BODY, x, y, 1, GOLD, Align.LEFT, 90);
        c.rect("damage_rule", x + width / 2, y + 17, width, 2, 88, 0x67553D);
        if (leaders.isEmpty()) {
            return;
        }
        float peak = leaders.getFirst().damage();
        for (int i = 0; i < leaders.size(); i++) {
            DamageLeader leader = leaders.get(i);
            String key = "damage_" + i;
            float rowY = y + 41 + i * 36;
            boolean own = leader.member() == viewer;
            int color = i == 0 ? GOLD : own ? 0xD7BC90 : 0xA68B65;
            int fill = Math.max(1, Math.round(width * leader.damage() / peak));
            c.label(key + "_rank", Integer.toString(i + 1), UiFont.SMALL, x, rowY, 1, color, Align.LEFT, 90);
            c.label(key + "_name", UiFont.SMALL.fit(leader.member().player.getScoreboardName(), 1, 150),
                    UiFont.SMALL, x + 22, rowY, 1, own ? GOLD : IVORY, Align.LEFT, 90);
            c.label(key + "_value", leader.value(), UiFont.SMALL, x + width, rowY, 1, own ? GOLD : IVORY, Align.RIGHT, 90);
            c.rect(key + "_track", x + width / 2, rowY + 14, width, 5, 88, 0x2A2F35);
            c.rect(key + "_fill", x + fill / 2f, rowY + 14, fill, 5, 89, color);
        }
    }

    private static void build(HudCanvas c, RunPlayer member) {
        StringBuilder text = new StringBuilder();
        for (var entry : member.boons().entrySet()) {
            if (!text.isEmpty()) {
                text.append(" · ");
            }
            text.append(entry.getKey().title).append(entry.getValue() > 1 ? " " + entry.getValue() : "");
        }
        c.label("build_title", "각인", UiFont.SMALL, 40, 440, 1, GOLD, Align.LEFT, 90);
        List<String> lines = UiFont.SMALL.wrap(text.isEmpty() ? "아직 없음" : text.toString(), 1, 300, 3);
        for (int i = 0; i < lines.size(); i++) {
            c.label("build_" + i, lines.get(i), UiFont.SMALL, 40, 470 + i * 26, 1, MUTED, Align.LEFT, 90);
        }
    }

    private static void feed(HudCanvas c, ExamRun run) {
        List<ExamRun.FeedLine> lines = run.feed();
        for (int i = 0; i < lines.size(); i++) {
            ExamRun.FeedLine line = lines.get(lines.size() - 1 - i);
            String text = line.text().getString();
            int color = line.text().getStyle().getColor() != null ? line.text().getStyle().getColor().getValue() : IVORY;
            c.label("feed" + i, UiFont.SMALL.fit(text, 1, 520), UiFont.SMALL, 1880, 200 + i * 30, 1, color, Align.RIGHT, 90);
        }
    }

    private static void banner(HudCanvas c, String title, int color, String sub) {
        c.image("banner", "book_pvp_banner", 960, 400, 1024, 160, 80, 0xF4D58D);
        c.label("banner_title", title, UiFont.TITLE, 960, 382, 1.2f, color, Align.CENTER, 90);
        c.label("banner_sub", sub, UiFont.BODY, 960, 426, 1, IVORY, Align.CENTER, 90);
    }

    private static void results(HudCanvas c, ExamRun run, RunPlayer member, ExamRun.Results results) {
        c.image("results_back", "book_pvp_banner", 960, 470, 1280, 640, 80, 0xF4D58D);
        c.label("results_title", results.passed() ? "입학 시험 합격" : "입학 시험 불합격", UiFont.TITLE, 960, 210, 1.4f,
                results.passed() ? OK : NO, Align.CENTER, 90);
        c.label("results_reason", results.reason(), UiFont.BODY, 960, 262, 1, IVORY, Align.CENTER, 90);
        c.label("results_grade_label", "성적", UiFont.SMALL, 520, 330, 1, MUTED, Align.CENTER, 90);
        c.label("results_grade", results.grade(), UiFont.TITLE, 520, 400, 2.6f, GOLD, Align.CENTER, 90);
        c.label("results_time", "걸린 시간 " + ExamRules.clock(results.ticks()), UiFont.BODY, 520, 480, 1, IVORY, Align.CENTER, 90);
        c.label("results_ward", "남은 결계 " + results.ward() + "/" + results.wardStart(), UiFont.BODY, 520, 516, 1, IVORY, Align.CENTER, 90);
        c.label("results_credits", "획득 점수 +" + run.earnedCredits(member, results.passed()), UiFont.BODY, 520, 552, 1, IVORY, Align.CENTER, 90);
        c.label("results_awards", "분야별 수석", UiFont.BODY, 820, 330, 1, GOLD, Align.LEFT, 90);
        int i = 0;
        if (results.awards().isEmpty()) {
            c.label("award_none", "기록 없음", UiFont.SMALL, 820, 372, 1, DIM, Align.LEFT, 90);
        }
        for (ExamRun.Award award : results.awards()) {
            c.label("award_" + i, award.stat().award + "  ·  " + award.name() + "  (" + Math.round(award.value()) + ")", UiFont.SMALL,
                    820, 372 + i * 32, 1, IVORY, Align.LEFT, 90);
            i++;
        }
        c.label("results_you", member.nickname(), UiFont.BODY, 960, 620, 1, GOLD, Align.CENTER, 90);
        StringBuilder mine = new StringBuilder();
        for (RunPlayer.Stat stat : RunPlayer.Stat.values()) {
            if (!mine.isEmpty()) {
                mine.append("  ·  ");
            }
            mine.append(stat.title).append(" ").append(Math.round(member.stat(stat)));
        }
        c.label("results_stats", mine.toString(), UiFont.SMALL, 960, 660, 1, MUTED, Align.CENTER, 90);
        int left = Math.max(0, (ExamRules.RESULTS_TICKS - run.phaseTicks() + 19) / 20);
        c.label("results_back_in", left + "초 뒤 마법학교로 돌아갑니다", UiFont.SMALL, 960, 720, 1, DIM, Align.CENTER, 90);
    }
}
