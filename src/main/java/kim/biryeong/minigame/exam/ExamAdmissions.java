package kim.biryeong.minigame.exam;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.ui.HudScreens;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/** The reward ledger and lobby selections for one run. Only admitted players are on the field. */
final class ExamAdmissions {
    static final int PICK_TICKS = 45 * 20;
    private static final int MAX_CATCH_UP = 6;

    enum Reward {
        BOON, ELITE_BOON, SPELL, TRAINING;

        static @Nullable Reward forRoom(RoomType room) {
            return switch (room) {
                case COMBAT, TREASURE -> BOON;
                case ELITE -> ELITE_BOON;
                case LIBRARY -> SPELL;
                case TRAINING -> TRAINING;
                default -> null;
            };
        }
    }

    private static final class Entry {
        final RunPlayer build;
        final BitSet accounted = new BitSet();
        final ArrayDeque<Reward> rewards = new ArrayDeque<>();
        @Nullable ServerPlayer requesting;
        Offer.@Nullable Selection current;
        @Nullable Offer displayed;
        int reserved;
        int total;
        int deadline;

        Entry(ServerPlayer player) {
            School major = ExamGame.major(player);
            this.build = new RunPlayer(player, major, ExamGame.minor(player, major));
        }
    }

    private final ExamRun run;
    private final Random random;
    private final List<Reward> history = new ArrayList<>();
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    ExamAdmissions(ExamRun run) {
        this.run = run;
        this.random = new Random(run.instance().id().getLeastSignificantBits());
    }

    RunPlayer build(ServerPlayer player) {
        Entry entry = entry(player);
        entry.build.player = player;
        return entry.build;
    }

    private Entry entry(ServerPlayer player) {
        return entries.computeIfAbsent(player.getUUID(), id -> new Entry(player));
    }

    void roomReward(@Nullable Reward reward, List<RunPlayer> players) {
        if (reward == null || players.isEmpty()) {
            return;
        }
        int event = history.size();
        history.add(reward);
        for (RunPlayer member : players) {
            entry(member.player).accounted.set(event);
        }
    }

    boolean pending(ServerPlayer player) {
        Entry entry = entries.get(player.getUUID());
        return entry != null && entry.requesting == player;
    }

    void request(ServerPlayer player) {
        Entry entry = entry(player);
        if (entry.requesting != null && entry.requesting != player) {
            pause(entry.requesting);
        }
        entry.requesting = player;
        entry.build.player = player;
        int now = run.now();
        if (now >= entry.deadline) {
            expire(entry);
        }
        if (entry.rewards.isEmpty()) {
            List<Reward> missed = new ArrayList<>();
            for (int i = entry.accounted.nextClearBit(0); i < history.size(); i = entry.accounted.nextClearBit(i + 1)) {
                missed.add(history.get(i));
            }
            entry.accounted.set(0, history.size());
            List<Reward> selected = sample(missed, MAX_CATCH_UP - entry.reserved);
            entry.rewards.addAll(selected);
            entry.total = selected.size();
            entry.reserved += selected.size();
            entry.deadline = now + PICK_TICKS;
        }
        SchoolHub school = ExamGame.hub();
        if (school != null && school.ready() && school.isMember(player) && player.level() == school.level()) {
            advance(entry, player, now);
        }
    }

    static List<Reward> sample(List<Reward> missed, int remaining) {
        int count = Math.min(Math.clamp(remaining, 0, MAX_CATCH_UP), (missed.size() * 3 + 3) / 4);
        List<Reward> selected = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            selected.add(missed.get((2 * i + 1) * missed.size() / (2 * count)));
        }
        return selected;
    }

    void tick(int now) {
        for (Entry entry : entries.values()) {
            ServerPlayer player = entry.requesting;
            if (player == null) {
                continue;
            }
            SchoolHub school = ExamGame.hub();
            if (player.hasDisconnected() || player.isRemoved() || school == null
                    || (school.ready() && (!school.isMember(player) || player.level() != school.level()))) {
                pause(player);
            } else if (school.ready()) {
                advance(entry, player, now);
            }
        }
    }

    private void advance(Entry entry, ServerPlayer player, int now) {
        if (!run.accepting()) {
            pause(player);
            return;
        }
        if (now >= entry.deadline) {
            discardScreen(entry, player);
            expire(entry);
        }
        if (entry.rewards.isEmpty()) {
            if (!run.inIntro() && run.enter(player)) {
                entry.requesting = null;
            }
            return;
        }
        if (entry.displayed != null && entry.displayed.open()) {
            return;
        }
        ExamScenes.stop(player);
        if (entry.current == null) {
            entry.current = run.rewardSelection(entry.build, entry.rewards.getFirst(), random, true);
        }
        Offer.Selection selection = entry.current;
        var progress = new Offer.Progress(entry.total - entry.rewards.size() + 1, entry.total);
        Offer offer = new Offer(selection.kind(), selection.cards(), entry.deadline, true, progress, index -> {
            if (entry.requesting != player || run.now() >= entry.deadline) {
                return;
            }
            if (index >= 0) {
                selection.apply().accept(index);
            }
            entry.rewards.removeFirst();
            entry.current = null;
        });
        entry.displayed = offer;
        ExamGame.offer(player, offer);
    }

    boolean pause(ServerPlayer player) {
        Entry entry = entries.get(player.getUUID());
        if (entry == null || entry.requesting != player) {
            return false;
        }
        entry.requesting = null;
        discardScreen(entry, player);
        return true;
    }

    private static void discardScreen(Entry entry, ServerPlayer player) {
        if (entry.displayed != null && ExamGame.offer(player) == entry.displayed) {
            ExamGame.clearOffer(player);
            if (HudScreens.current(player) instanceof CardScreen) {
                HudScreens.close(player);
            }
        }
        entry.displayed = null;
    }

    private static void expire(Entry entry) {
        entry.current = null;
        entry.rewards.clear();
    }

    void close() {
        for (Entry entry : entries.values()) {
            if (entry.requesting != null) {
                pause(entry.requesting);
            }
        }
    }
}
