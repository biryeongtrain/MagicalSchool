package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.spell.Burst;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The fight in one squad room: waves of foes that come in as the last one thins out. Combat and elite rooms have
 * more waves than library and training rooms. An elite arrives with the final wave.
 */
public final class Room {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final int FIRST_WAVE_DELAY = 50;

    final RunMap.Chamber chamber;
    final RoomType type;
    final int act;
    private final List<Foe> foes = new ArrayList<>();
    private int wavesLeft;
    private int nextWaveAt;
    private final int waveSize;
    private final float foeHealth;
    private final float foeAttack;
    private int spawned;
    private int killed;
    private boolean started;

    Room(RunMap.Chamber chamber, RoomType type, int act, int squadSize, int now) {
        this.chamber = chamber;
        this.type = type;
        this.act = act;
        this.wavesLeft = ExamRules.waveCount(squadSize, type.shortFight());
        this.waveSize = Math.min(chamber.enemies().size(), ExamRules.waveSize(squadSize, act, type.shortFight()));
        this.foeHealth = ExamRules.foeHealth(squadSize, act);
        this.foeAttack = ExamRules.foeAttack(squadSize);
        this.nextWaveAt = now + FIRST_WAVE_DELAY;
    }

    public List<Foe> foes() {
        return foes;
    }

    public int alive() {
        int n = 0;
        for (Foe foe : foes) {
            if (foe.alive()) {
                n++;
            }
        }
        return n;
    }

    public int wavesLeft() {
        return wavesLeft;
    }

    public int killed() {
        return killed;
    }

    public int total() {
        return spawned + wavesLeft * waveSize + (type == RoomType.ELITE && wavesLeft > 0 ? 1 : 0);
    }

    public boolean started() {
        return started;
    }

    /** Ticks until the first wave, or 0 once it came. */
    public int countdown(int now) {
        return started ? 0 : Math.max(0, nextWaveAt - now);
    }

    public boolean cleared() {
        return started && wavesLeft == 0 && alive() == 0;
    }

    void tick(ServerLevel level, ExamRun run, Squad squad, int now) {
        List<ServerPlayer> targets = run.alivePlayers();
        int before = foes.size();
        foes.removeIf(foe -> {
            if (!foe.alive()) {
                foe.cancel();
                return true;
            }
            return false;
        });
        killed += before - foes.size();
        for (Foe foe : foes) {
            foe.tick(level, targets, now, run);
        }
        if (wavesLeft > 0 && now >= nextWaveAt && (!started || alive() <= (waveSize < 10 ? 1 : 2))) {
            spawnWave(level, run, squad, now);
        }
    }

    private void spawnWave(ServerLevel level, ExamRun run, Squad squad, int now) {
        started = true;
        boolean last = wavesLeft == 1;
        wavesLeft--;
        nextWaveAt = now + 60;
        List<Vec3> points = new ArrayList<>(chamber.enemies());
        java.util.Collections.shuffle(points, new java.util.Random(level.getRandom().nextLong()));
        List<Foe.Kind> pool = new ArrayList<>();
        for (Foe.Kind kind : Foe.Kind.values()) {
            if (kind.act <= act && !(act == 2 && kind == Foe.Kind.PROCTOR)) {
                pool.add(kind);
            }
        }
        for (int i = 0; i < waveSize; i++) {
            Vec3 at = points.get(i).add(level.getRandom().nextGaussian() * 0.4, 0, level.getRandom().nextGaussian() * 0.4);
            Foe.Kind kind = pick(level, pool, i);
            add(level, run, kind, at, null, now);
        }
        if (type == RoomType.ELITE && last) {
            Foe.Kind kind = switch (act) {
                case 0 -> Foe.Kind.INK_TURTLE;
                case 2 -> Foe.Kind.PENGUIN;
                default -> Foe.Kind.PROCTOR;
            };
            Foe.Mutation mutation = Foe.Mutation.values()[level.getRandom().nextInt(Foe.Mutation.values().length)];
            add(level, run, kind, points.getFirst(), mutation, now);
        }
        run.squadNotice(squad, last ? "마지막 무리입니다!" : "적이 몰려옵니다!", 0xFFB86B);
    }

    private Foe.Kind pick(ServerLevel level, List<Foe.Kind> pool, int i) {
        // Mostly the act's own foes; act 2 still sees act 1 foes now and then.
        List<Foe.Kind> own = new ArrayList<>();
        if (act == 2) {
            if (i == 0) {
                return Foe.Kind.PENGUIN;
            }
            if (i == 1) {
                return Foe.Kind.ICEOLOGER;
            }
            own.add(Foe.Kind.INK_TURTLE);
        }
        for (Foe.Kind kind : pool) {
            if (kind.act == act) {
                own.add(kind);
            }
        }
        List<Foe.Kind> from = own.isEmpty() || level.getRandom().nextFloat() < 0.25f ? pool : own;
        return from.get((i + level.getRandom().nextInt(from.size())) % from.size());
    }

    private void add(ServerLevel level, ExamRun run, Foe.Kind kind, Vec3 at, Foe.@Nullable Mutation mutation, int now) {
        Burst.spawn(level, at.add(0, 0.1, 0), Telegraph.HOSTILE_CORE, Telegraph.HOSTILE_MID, mutation != null ? 2.2f : 1.2f, FLAT);
        Foe foe = Foe.spawn(level, kind, at, foeHealth, foeAttack, mutation, chamber.area(), run.foeTeam(), now);
        if (foe != null) {
            foes.add(foe);
            spawned++;
        }
    }

    void discard() {
        for (Foe foe : foes) {
            foe.discard();
        }
        foes.clear();
        wavesLeft = 0;
    }
}
