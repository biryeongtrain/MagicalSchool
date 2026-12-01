package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedCollection;
import java.util.random.RandomGenerator;
import kim.biryeong.minigame.pvp.PvpArena;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.TemplateRegion;

/**
 * The exam halls read from their template ({@code tools/maps/exam_halls.py}): the atrium, the room layouts of each
 * act and one boss hall per act. A run picks a layout for every room it enters ({@link #pick}), so an act of
 * {@link ExamRules#ROOMS_PER_ACT} rooms reuses a handful of layouts. Read-only, shared by every run.
 */
public record RunMap(MapTemplate template, String name, List<PvpArena.Spawn> atrium, Vec3 atriumLabel, AABB atriumArea,
                     Map<Key, Chamber> chambers, List<BossHall> halls, int killY) {
    public static final int ACTS = 3;
    /** Fight layouts an act needs at least, so two fights in a row never share a room. */
    public static final int MIN_FIGHT_LAYOUTS = 2;

    public record Key(int act, int variant) {
    }

    /**
     * A room layout: where the group arrives, where foes appear and the two doors out (left, right). Calm layouts
     * (rests, treasure) have no enemy points.
     */
    public record Chamber(Key key, String layout, boolean calm, AABB area, List<PvpArena.Spawn> spawns, List<Vec3> enemies,
                          List<AABB> doors, List<Vec3> doorLabels) {
    }

    public record BossHall(int act, AABB area, List<PvpArena.Spawn> spawns, Vec3 boss, List<Vec3> adds, List<Vec3> runes) {
    }

    public static RunMap parse(MapTemplate template) {
        BlockBounds bounds = Regions.bounds(template);
        var meta = template.getMetadata();
        List<PvpArena.Spawn> atrium = new ArrayList<>();
        meta.getRegions("atrium_spawn").forEach(region -> atrium.add(spawn(region, bounds)));
        TemplateRegion atriumArea = Regions.first(template, "atrium");
        Regions.inside(atriumArea, bounds);
        if (atrium.isEmpty()) {
            throw new IllegalArgumentException("no atrium spawns");
        }

        Map<Key, TemplateRegion> areas = new HashMap<>();
        Map<Key, List<PvpArena.Spawn>> spawns = new HashMap<>();
        Map<Key, List<Vec3>> enemies = new HashMap<>();
        Map<Key, AABB[]> doors = new HashMap<>();
        Map<Key, Vec3[]> labels = new HashMap<>();
        meta.getRegions("chamber").forEach(region -> {
            Regions.inside(region, bounds);
            areas.put(key(region), region);
        });
        meta.getRegions("chamber_spawn").forEach(region -> spawns.computeIfAbsent(key(region), k -> new ArrayList<>())
                .add(spawn(region, bounds)));
        meta.getRegions("enemy").forEach(region -> {
            Regions.inside(region, bounds);
            enemies.computeIfAbsent(key(region), k -> new ArrayList<>()).add(region.getBounds().centerBottom());
        });
        meta.getRegions("door").forEach(region -> {
            Regions.inside(region, bounds);
            doors.computeIfAbsent(key(region), k -> new AABB[2])[side(region)] = Regions.box(region);
        });
        meta.getRegions("door_label").forEach(region -> {
            Regions.inside(region, bounds);
            labels.computeIfAbsent(key(region), k -> new Vec3[2])[side(region)] = region.getBounds().center();
        });
        Map<Key, Chamber> chambers = new HashMap<>();
        for (var entry : areas.entrySet()) {
            Key key = entry.getKey();
            var data = entry.getValue().getData();
            boolean calm = data.getIntOr("calm", 0) != 0;
            AABB[] d = doors.get(key);
            Vec3[] l = labels.get(key);
            List<PvpArena.Spawn> s = spawns.get(key);
            List<Vec3> e = enemies.getOrDefault(key, List.of());
            if (d == null || d[0] == null || d[1] == null || l == null || l[0] == null || l[1] == null || s == null
                    || s.isEmpty() || !calm && e.isEmpty()) {
                throw new IllegalArgumentException("chamber " + key + " is missing doors, labels, spawns or enemy points");
            }
            chambers.put(key, new Chamber(key, data.getStringOr("layout", "시험실"), calm, Regions.box(entry.getValue()),
                    List.copyOf(s), List.copyOf(e), List.of(d), List.of(l)));
        }
        for (int act = 0; act < ACTS; act++) {
            final int a = act;
            long fights = chambers.values().stream().filter(c -> c.key().act() == a && !c.calm()).count();
            if (fights < MIN_FIGHT_LAYOUTS) {
                throw new IllegalArgumentException("act " + act + " has " + fights + " fight layouts, needs " + MIN_FIGHT_LAYOUTS);
            }
        }

        List<BossHall> halls = new ArrayList<>();
        for (int act = 0; act < ACTS; act++) {
            final int a = act;
            TemplateRegion area = null;
            for (TemplateRegion region : meta.getRegions("boss_hall").toList()) {
                if (region.getData().getIntOr("act", -1) == a) {
                    area = region;
                }
            }
            if (area == null) {
                throw new IllegalArgumentException("no boss_hall for act " + act);
            }
            Regions.inside(area, bounds);
            List<PvpArena.Spawn> hallSpawns = new ArrayList<>();
            List<Vec3> adds = new ArrayList<>();
            List<Vec3> runes = new ArrayList<>();
            Vec3[] boss = new Vec3[1];
            meta.getRegions("boss_spawn").filter(r -> r.getData().getIntOr("act", -1) == a).forEach(r -> hallSpawns.add(spawn(r, bounds)));
            meta.getRegions("boss_add").filter(r -> r.getData().getIntOr("act", -1) == a).forEach(r -> adds.add(r.getBounds().centerBottom()));
            meta.getRegions("rune").filter(r -> r.getData().getIntOr("act", -1) == a)
                    .sorted(java.util.Comparator.comparingInt(r -> r.getData().getIntOr("index", 0)))
                    .forEach(r -> runes.add(r.getBounds().centerBottom()));
            meta.getRegions("boss_point").filter(r -> r.getData().getIntOr("act", -1) == a).forEach(r -> boss[0] = r.getBounds().centerBottom());
            boolean missingMechanic = act == 2 ? runes.size() < 3 : runes.isEmpty() || adds.isEmpty();
            if (hallSpawns.isEmpty() || boss[0] == null || missingMechanic) {
                throw new IllegalArgumentException("boss hall " + act + " is missing encounter markers");
            }
            halls.add(new BossHall(act, Regions.box(area), List.copyOf(hallSpawns), boss[0], List.copyOf(adds), List.copyOf(runes)));
        }
        var data = meta.getData();
        return new RunMap(template, data.getStringOr("name", "시험장"), List.copyOf(atrium),
                Regions.first(template, "atrium_label").getBounds().center(), Regions.box(atriumArea), Map.copyOf(chambers), List.copyOf(halls),
                data.getIntOr("kill_y", bounds.min().getY()));
    }

    private static Key key(TemplateRegion region) {
        var d = region.getData();
        return new Key(d.getIntOr("act", -1), d.getIntOr("variant", -1));
    }

    private static int side(TemplateRegion region) {
        int side = region.getData().getIntOr("side", -1);
        if (side != 0 && side != 1) {
            throw new IllegalArgumentException("door without side 0 or 1: " + region.getData());
        }
        return side;
    }

    private static PvpArena.Spawn spawn(TemplateRegion region, BlockBounds bounds) {
        Regions.inside(region, bounds);
        return new PvpArena.Spawn(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0), 0);
    }

    public Chamber chamber(int act, int variant) {
        return chambers.get(new Key(act, variant));
    }

    /** The layouts of one act, in variant order. */
    public List<Chamber> chambers(int act) {
        return chambers.values().stream().filter(c -> c.key().act() == act)
                .sorted(java.util.Comparator.comparingInt(c -> c.key().variant())).toList();
    }

    /**
     * A layout for a {@code type} room of {@code act}. Prefer layouts the group has not seen this act.
     * Once the suitable layouts have all been seen, reuse the one visited longest ago.
     */
    public Chamber pick(int act, RoomType type, SequencedCollection<Key> recent, RandomGenerator random) {
        List<Chamber> fitting = chambers(act).stream().filter(c -> c.calm() == !type.fight).toList();
        if (fitting.isEmpty()) {
            fitting = chambers(act).stream().filter(c -> !c.calm()).toList();
        }
        List<Chamber> fresh = fitting.stream().filter(c -> !recent.contains(c.key())).toList();
        if (!fresh.isEmpty()) {
            return fresh.get(random.nextInt(fresh.size()));
        }
        for (Key key : recent) {
            Chamber previous = chambers.get(key);
            if (fitting.contains(previous)) {
                return previous;
            }
        }
        throw new IllegalArgumentException("no layout for act " + act + " and room type " + type);
    }

    public BlockBounds bounds() {
        return template.getBounds();
    }
}
