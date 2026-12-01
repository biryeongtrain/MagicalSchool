package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LanePlanTest {
    /** Walks one act, taking a random door each time, and checks every pair of doors on the way. */
    private static List<RoomType> walk(Random random, boolean lowWard, Map<RoomType, Integer> offered) {
        LanePlan plan = new LanePlan();
        plan.enter(RoomType.COMBAT, lowWard, random);
        boolean reward = false;
        while (true) {
            RoomType[] doors = plan.doors();
            RoomType here = plan.path().getLast();
            int next = plan.row() + 1;
            if (plan.lastRoom()) {
                assertEquals(RoomType.BOSS, doors[0]);
                assertEquals(RoomType.BOSS, doors[1]);
                break;
            }
            assertNotEquals(doors[0], doors[1], "the doors offer the same room");
            for (RoomType type : doors) {
                offered.merge(type, 1, Integer::sum);
                assertNotEquals(RoomType.BOSS, type, "the boss before the last room");
                assertFalse(type == RoomType.ELITE && (next < 2 || here == RoomType.ELITE), "elite at " + next + " after " + here);
                assertFalse(type == RoomType.REST && (next < 2 || here == RoomType.REST), "rest at " + next + " after " + here);
                assertFalse(type == RoomType.TRAINING && next == plan.rooms() - 1, "training right before the boss");
            }
            reward |= LanePlan.has(doors, RoomType.TREASURE) || LanePlan.has(doors, RoomType.LIBRARY);
            if (next == plan.rooms() - 2) {
                assertTrue(reward, "no treasure or library before the last two rooms");
            }
            if (here != RoomType.REST && (next == plan.rooms() - 1 || lowWard && next >= 2)) {
                assertTrue(LanePlan.has(doors, RoomType.REST), "no rest offered at " + next + (lowWard ? " (low ward)" : ""));
            }
            plan.enter(doors[random.nextInt(2)], lowWard, random);
        }
        assertEquals(ExamRules.ROOMS_PER_ACT, plan.path().size());
        assertEquals(RoomType.COMBAT, plan.path().getFirst());
        assertThrows(IllegalStateException.class, () -> plan.enter(RoomType.COMBAT, false, random));
        return plan.path();
    }

    @Test
    void anActIsEightRoomsWhoseDoorsFollowTheRules() {
        assertEquals(8, new LanePlan().rooms());
        Random random = new Random(1);
        Map<RoomType, Integer> offered = new EnumMap<>(RoomType.class);
        for (int i = 0; i < 2000; i++) {
            walk(random, false, offered);
        }
        for (RoomType type : RoomType.values()) {
            if (type != RoomType.BOSS) {
                assertTrue(offered.getOrDefault(type, 0) > 200, type + " is almost never offered: " + offered);
            }
        }
        assertTrue(offered.get(RoomType.COMBAT) > offered.get(RoomType.TREASURE), "fights should be the common room: " + offered);
    }

    @Test
    void aLowWardOffersARestFromTheThirdRoomOn() {
        Random random = new Random(7);
        for (int i = 0; i < 500; i++) {
            walk(random, true, new EnumMap<>(RoomType.class));
        }
    }

    @Test
    void shortFightsAreTheSpellAndTrainingRooms() {
        for (RoomType type : RoomType.values()) {
            assertEquals(type == RoomType.LIBRARY || type == RoomType.TRAINING, type.shortFight(), type.name());
        }
        assertTrue(!RoomType.TREASURE.fight && !RoomType.REST.fight && RoomType.ELITE.fight);
    }
}
