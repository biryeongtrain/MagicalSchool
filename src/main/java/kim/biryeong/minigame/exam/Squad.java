package kim.biryeong.minigame.exam;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The shared room, rewards and door vote for everyone in one run. */
public final class Squad {
    public enum Step { ROOM, REWARD, VOTE }

    final List<RunPlayer> members = new ArrayList<>();
    LanePlan plan = new LanePlan();
    /** The layout the group is in, and the layouts used this act, oldest use first. */
    RunMap.@Nullable Chamber chamber;
    final ArrayDeque<RunMap.Key> recent = new ArrayDeque<>();
    RoomType room = RoomType.COMBAT;
    @Nullable Room fight;
    Step step = Step.ROOM;
    int stepStart;
    /** Door side (0 left, 1 right) each member stands on during a vote. */
    final Map<UUID, Integer> votes = new HashMap<>();
    int wipes;
    int roomsCleared;

    public List<RunPlayer> members() {
        return List.copyOf(members);
    }

    public int size() {
        return members.size();
    }

    public Step step() {
        return step;
    }

    /** The room of the act the group is in (0 for the first). */
    public int row() {
        return plan.row();
    }

    public int rooms() {
        return plan.rooms();
    }

    public RunMap.@Nullable Chamber chamber() {
        return chamber;
    }

    public RoomType room() {
        return room;
    }

    public @Nullable Room fight() {
        return fight;
    }

    /** The two rooms behind this room's doors: the only part of the act anyone knows ahead of time. */
    public RoomType[] behind() {
        return plan.doors();
    }
}
