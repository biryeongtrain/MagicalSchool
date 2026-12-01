package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The path of the group through one act: {@link ExamRules#ROOMS_PER_ACT} rooms, then the boss. Like a Slay the
 * Spire floor without the map: the doors are rolled only when the group enters a room, so the two doors ahead are
 * all anyone knows about the rest of the act.
 *
 * <p>Rules (design doc 4.2): the first room is a fight. The two doors always lead to different rooms, drawn from a
 * pool that deepens with the act: no elites behind the first room, no rest before the third. Never two rests or two
 * elites in a row. The last room before the boss always offers a rest unless the group just rested. Every act
 * offers at least one treasure or library before its last two rooms. When the ward is low ({@link #LOW_WARD} or
 * less) a rest is offered from the third room on.
 */
public final class LanePlan {
    public static final int LOW_WARD = 10;
    private static final RoomType[] REWARDS = {RoomType.TREASURE, RoomType.LIBRARY};

    private final int rooms;
    private final List<RoomType> path = new ArrayList<>();
    private RoomType[] doors = {RoomType.BOSS, RoomType.BOSS};
    private boolean rewardOffered;

    public LanePlan(int rooms) {
        if (rooms < 3) {
            throw new IllegalArgumentException("an act needs at least three rooms");
        }
        this.rooms = rooms;
    }

    public LanePlan() {
        this(ExamRules.ROOMS_PER_ACT);
    }

    /** Rooms in the act before the boss. */
    public int rooms() {
        return rooms;
    }

    /** The room the group is in (0 for the first), -1 before the act starts. */
    public int row() {
        return path.size() - 1;
    }

    public List<RoomType> path() {
        return List.copyOf(path);
    }

    /** The two rooms behind the doors of the current room (both {@link RoomType#BOSS} in the last one). */
    public RoomType[] doors() {
        return doors.clone();
    }

    public boolean lastRoom() {
        return row() >= rooms - 1;
    }

    /** The group walks into {@code type} (the first call: the first room) and the doors out of it are rolled. */
    public void enter(RoomType type, boolean lowWard, RandomGenerator random) {
        if (lastRoom()) {
            throw new IllegalStateException("the act has no room after " + row());
        }
        path.add(type);
        doors = lastRoom() ? new RoomType[]{RoomType.BOSS, RoomType.BOSS} : roll(row() + 1, lowWard, random);
        if (has(doors, RoomType.TREASURE) || has(doors, RoomType.LIBRARY)) {
            rewardOffered = true;
        }
    }

    private RoomType[] roll(int next, boolean lowWard, RandomGenerator random) {
        RoomType last = path.getLast();
        boolean restAllowed = next >= 2 && last != RoomType.REST;
        RoomType forced = null;
        if (next == rooms - 1 && restAllowed || lowWard && restAllowed) {
            forced = RoomType.REST;
        } else if (next == rooms - 2 && !rewardOffered) {
            forced = REWARDS[random.nextInt(REWARDS.length)];
        }
        List<RoomType> pool = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        add(pool, weights, RoomType.COMBAT, 4);
        add(pool, weights, RoomType.LIBRARY, 2);
        add(pool, weights, RoomType.TRAINING, next < rooms - 1 ? 2 : 0);
        add(pool, weights, RoomType.TREASURE, 1);
        add(pool, weights, RoomType.ELITE, next >= 2 && last != RoomType.ELITE ? (next == rooms - 1 ? 3 : 2) : 0);
        add(pool, weights, RoomType.REST, restAllowed && next >= 3 ? 1 : 0);
        if (forced == RoomType.REST && next == rooms - 2 && !rewardOffered) {
            // The low ward takes one door; the reward the act still owes takes the other.
            RoomType reward = REWARDS[random.nextInt(REWARDS.length)];
            return order(RoomType.REST, reward, random);
        }
        RoomType a = forced != null ? forced : draw(pool, weights, null, random);
        RoomType b = draw(pool, weights, a, random);
        return order(a, b, random);
    }

    private static void add(List<RoomType> pool, List<Integer> weights, RoomType type, int weight) {
        if (weight > 0) {
            pool.add(type);
            weights.add(weight);
        }
    }

    private static RoomType draw(List<RoomType> pool, List<Integer> weights, RoomType not, RandomGenerator random) {
        int total = 0;
        for (int i = 0; i < pool.size(); i++) {
            total += pool.get(i) == not ? 0 : weights.get(i);
        }
        int roll = random.nextInt(total);
        for (int i = 0; i < pool.size(); i++) {
            if (pool.get(i) == not) {
                continue;
            }
            roll -= weights.get(i);
            if (roll < 0) {
                return pool.get(i);
            }
        }
        throw new IllegalStateException("empty room pool");
    }

    private static RoomType[] order(RoomType a, RoomType b, RandomGenerator random) {
        return random.nextBoolean() ? new RoomType[]{a, b} : new RoomType[]{b, a};
    }

    static boolean has(RoomType[] pair, RoomType type) {
        return pair[0] == type || pair[1] == type;
    }
}
