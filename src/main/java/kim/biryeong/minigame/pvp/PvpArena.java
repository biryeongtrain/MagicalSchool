package kim.biryeong.minigame.pvp;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.TemplateRegion;

/**
 * The arena read from its template's regions ({@code tools/maps/pvp_arena.py}): spawn points and base of each
 * team, the playable box, the overview point for downed players and the height below which a player is out.
 * Built once when the template loads and shared, read-only, by every match.
 */
public record PvpArena(MapTemplate template, String name, Map<PvpTeam, List<Spawn>> spawns, Map<PvpTeam, AABB> bases,
                       AABB area, Spawn overview, int killY) {
    public record Spawn(Vec3 pos, float yaw, float pitch) {
    }

    /** @throws IllegalArgumentException when a region is missing, out of the template or the bases overlap */
    public static PvpArena parse(MapTemplate template) {
        BlockBounds bounds = template.getBounds();
        if (bounds == null) {
            throw new IllegalArgumentException("template has no bounds");
        }
        Map<PvpTeam, List<Spawn>> spawns = new EnumMap<>(PvpTeam.class);
        Map<PvpTeam, AABB> bases = new EnumMap<>(PvpTeam.class);
        for (PvpTeam team : PvpTeam.values()) {
            List<Spawn> points = new ArrayList<>();
            template.getMetadata().getRegions("spawn_" + team.id).forEach(region -> points.add(spawn(region, bounds)));
            if (points.isEmpty()) {
                throw new IllegalArgumentException("no spawn_" + team.id + " region");
            }
            spawns.put(team, List.copyOf(points));
            TemplateRegion base = template.getMetadata().getFirstRegion("base_" + team.id);
            if (base == null) {
                throw new IllegalArgumentException("no base_" + team.id + " region");
            }
            inside(base, bounds);
            bases.put(team, box(base.getBounds()));
            for (Spawn spawn : points) {
                if (!bases.get(team).contains(spawn.pos())) {
                    throw new IllegalArgumentException("a " + team.id + " spawn is outside its base");
                }
            }
        }
        if (bases.get(PvpTeam.RED).intersects(bases.get(PvpTeam.BLUE))) {
            throw new IllegalArgumentException("the bases overlap");
        }
        TemplateRegion arena = template.getMetadata().getFirstRegion("arena");
        TemplateRegion overview = template.getMetadata().getFirstRegion("overview");
        if (arena == null || overview == null) {
            throw new IllegalArgumentException("no arena or overview region");
        }
        inside(arena, bounds);
        var data = template.getMetadata().getData();
        int killY = data.getIntOr("kill_y", bounds.min().getY());
        String name = data.getStringOr("name", "arena");
        Vec3 view = overview.getBounds().centerBottom();
        return new PvpArena(template, name, spawns, bases, box(arena.getBounds()),
                new Spawn(view, overview.getData().getFloatOr("yaw", 0), overview.getData().getFloatOr("pitch", 45)), killY);
    }

    private static Spawn spawn(TemplateRegion region, BlockBounds bounds) {
        inside(region, bounds);
        Vec3 pos = region.getBounds().centerBottom();
        float yaw = region.getData().getFloatOr("yaw", 0);
        if (!Double.isFinite(pos.x + pos.y + pos.z) || !Float.isFinite(yaw)) {
            throw new IllegalArgumentException("spawn " + region.getMarker() + " is not finite");
        }
        return new Spawn(pos, yaw, 0);
    }

    private static void inside(TemplateRegion region, BlockBounds bounds) {
        BlockBounds b = region.getBounds();
        boolean overviewAbove = region.getMarker().equals("overview");
        if (!overviewAbove && (!bounds.contains(b.min()) || !bounds.contains(b.max()))) {
            throw new IllegalArgumentException("region " + region.getMarker() + " " + b + " is outside the template " + bounds);
        }
    }

    private static AABB box(BlockBounds b) {
        return new AABB(b.min().getX(), b.min().getY(), b.min().getZ(), b.max().getX() + 1, b.max().getY() + 1, b.max().getZ() + 1);
    }

    public BlockBounds bounds() {
        return template.getBounds();
    }

    /** The team whose base contains {@code pos}, or null. */
    public PvpTeam baseAt(Vec3 pos) {
        for (var entry : bases.entrySet()) {
            if (entry.getValue().contains(pos)) {
                return entry.getKey();
            }
        }
        return null;
    }
}
