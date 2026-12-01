package kim.biryeong.minigame.pvp;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.spell.School;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.TemplateRegion;

/**
 * The lobby read from its template's regions ({@code tools/maps/pvp_lobby.py}): spawn points, the portal into
 * the match, the training dummies, the six school shrines, the spell book altar and where the floating labels go.
 * Built once when the template loads and shared, read-only.
 */
public record PvpLobbyMap(MapTemplate template, String name, List<PvpArena.Spawn> spawns, AABB portal, AABB book,
                          List<Dummy> dummies, List<Shrine> shrines, Vec3 title, Vec3 portalLabel, Vec3 bookLabel,
                          Vec3 rangeLabel, Vec3 rules, Vec3 circle, int killY) {
    /** Where a training dummy stands, the way it faces and the name on its panel. */
    public record Dummy(Vec3 pos, float yaw, String name) {
    }

    public record Shrine(Vec3 pos, School school) {
    }

    /** @throws IllegalArgumentException when a region is missing or outside the template */
    public static PvpLobbyMap parse(MapTemplate template) {
        BlockBounds bounds = template.getBounds();
        if (bounds == null) {
            throw new IllegalArgumentException("template has no bounds");
        }
        var meta = template.getMetadata();
        List<PvpArena.Spawn> spawns = new ArrayList<>();
        meta.getRegions("spawn").forEach(region -> {
            inside(region, bounds);
            spawns.add(new PvpArena.Spawn(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0), 0));
        });
        if (spawns.isEmpty()) {
            throw new IllegalArgumentException("no spawn region");
        }
        List<Dummy> dummies = new ArrayList<>();
        meta.getRegions("dummy").forEach(region -> {
            inside(region, bounds);
            dummies.add(new Dummy(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0),
                    region.getData().getStringOr("name", "허수아비")));
        });
        List<Shrine> shrines = new ArrayList<>();
        meta.getRegions("shrine").forEach(region -> {
            inside(region, bounds);
            School school = School.byId(region.getData().getStringOr("school", ""));
            if (school == null) {
                throw new IllegalArgumentException("shrine without a known school: " + region.getData());
            }
            shrines.add(new Shrine(region.getBounds().center(), school));
        });
        var data = meta.getData();
        return new PvpLobbyMap(template, data.getStringOr("name", "lobby"), List.copyOf(spawns),
                box(first(template, "portal")), box(first(template, "book")), List.copyOf(dummies), List.copyOf(shrines),
                first(template, "title").getBounds().center(), first(template, "portal_label").getBounds().center(),
                first(template, "book_label").getBounds().center(), first(template, "range_label").getBounds().center(),
                first(template, "rules").getBounds().center(), first(template, "circle").getBounds().center(),
                data.getIntOr("kill_y", bounds.min().getY()));
    }

    private static TemplateRegion first(MapTemplate template, String marker) {
        TemplateRegion region = template.getMetadata().getFirstRegion(marker);
        if (region == null) {
            throw new IllegalArgumentException("no " + marker + " region");
        }
        inside(region, template.getBounds());
        return region;
    }

    private static void inside(TemplateRegion region, BlockBounds bounds) {
        BlockBounds b = region.getBounds();
        if (!bounds.contains(b.min()) || !bounds.contains(b.max())) {
            throw new IllegalArgumentException("region " + region.getMarker() + " " + b + " is outside the template " + bounds);
        }
    }

    private static AABB box(TemplateRegion region) {
        BlockBounds b = region.getBounds();
        return new AABB(b.min().getX(), b.min().getY(), b.min().getZ(), b.max().getX() + 1, b.max().getY() + 1, b.max().getZ() + 1);
    }

    public BlockBounds bounds() {
        return template.getBounds();
    }
}
