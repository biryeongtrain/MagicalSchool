package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class RunMapTest {
    private static RunMap map() {
        Map<RunMap.Key, RunMap.Chamber> chambers = new HashMap<>();
        for (int act = 0; act < RunMap.ACTS; act++) {
            for (int variant = 0; variant < 6; variant++) {
                RunMap.Key key = new RunMap.Key(act, variant);
                chambers.put(key, new RunMap.Chamber(key, "layout " + variant, variant == 5, new AABB(0, 0, 0, 1, 1, 1),
                        List.of(), List.of(), List.of(), List.of()));
            }
        }
        return new RunMap(null, "test", List.of(), null, null, Map.copyOf(chambers), List.of(), 0);
    }

    @Test
    void fightsGetFightLayoutsAndCalmRoomsTheCalmOne() {
        RunMap map = map();
        Random random = new Random(3);
        for (int i = 0; i < 200; i++) {
            for (RoomType type : RoomType.values()) {
                RunMap.Chamber chamber = map.pick(1, type, List.of(), random);
                assertEquals(1, chamber.key().act());
                assertEquals(!type.fight, chamber.calm(), type + " got " + chamber.layout());
            }
        }
    }

    @Test
    void theNextFightAvoidsTheRoomsJustSeen() {
        RunMap map = map();
        Random random = new Random(5);
        List<RunMap.Key> recent = List.of(new RunMap.Key(0, 0), new RunMap.Key(0, 1));
        boolean[] seen = new boolean[6];
        for (int i = 0; i < 300; i++) {
            RunMap.Chamber chamber = map.pick(0, RoomType.COMBAT, recent, random);
            assertFalse(recent.contains(chamber.key()), "picked a room just seen");
            seen[chamber.key().variant()] = true;
        }
        assertTrue(seen[2] && seen[3] && seen[4], "the other fight layouts should all come up");
        var used = List.of(new RunMap.Key(0, 3), new RunMap.Key(0, 0), new RunMap.Key(0, 2),
                new RunMap.Key(0, 4), new RunMap.Key(0, 1));
        assertEquals(used.getFirst(), map.pick(0, RoomType.COMBAT, used, random).key());
        // The only calm layout is still used for two calm rooms in a row.
        RunMap.Key calm = new RunMap.Key(0, 5);
        assertEquals(calm, map.pick(0, RoomType.REST, List.of(calm), random).key());
    }
}
