package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.pvp.PvpArena;
import kim.biryeong.minigame.pvp.PvpLobbyMap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapTemplate;

/**
 * The magic school hub read from its template ({@code tools/maps/school_hub.py}): arrival points, the exam gate,
 * the student council president's spot, where the opening ceremony lines the examinees up in front of her
 * ({@code greet}, nearest first; the arrival points when the map has none), the practice dummies and the spell book
 * altar. Read-only, shared.
 */
public record HubMap(MapTemplate template, String name, List<PvpArena.Spawn> spawns, List<PvpArena.Spawn> greet, AABB gate, Vec3 gateLabel,
                     Vec3 npc, float npcYaw, Vec3 title, Vec3 hallLabel, List<PvpLobbyMap.Dummy> dummies, AABB book,
                     Vec3 bookLabel, Vec3 rangeLabel, int killY) {
    public static HubMap parse(MapTemplate template) {
        BlockBounds bounds = Regions.bounds(template);
        var meta = template.getMetadata();
        List<PvpArena.Spawn> spawns = new ArrayList<>();
        meta.getRegions("spawn").forEach(region -> {
            Regions.inside(region, bounds);
            spawns.add(new PvpArena.Spawn(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0), 0));
        });
        if (spawns.isEmpty()) {
            throw new IllegalArgumentException("no spawn region");
        }
        List<PvpArena.Spawn> greet = new ArrayList<>();
        meta.getRegions("greet").forEach(region -> {
            Regions.inside(region, bounds);
            greet.add(new PvpArena.Spawn(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0), 0));
        });
        List<PvpLobbyMap.Dummy> dummies = new ArrayList<>();
        meta.getRegions("dummy").forEach(region -> {
            Regions.inside(region, bounds);
            dummies.add(new PvpLobbyMap.Dummy(region.getBounds().centerBottom(), region.getData().getFloatOr("yaw", 0),
                    region.getData().getStringOr("name", "허수아비")));
        });
        var npc = Regions.first(template, "npc");
        var data = meta.getData();
        return new HubMap(template, data.getStringOr("name", "마법학교"), List.copyOf(spawns),
                greet.isEmpty() ? List.copyOf(spawns) : List.copyOf(greet),
                Regions.box(Regions.first(template, "gate")), Regions.first(template, "gate_label").getBounds().center(),
                npc.getBounds().centerBottom().subtract(0, 1, 0), npc.getData().getFloatOr("yaw", 0),
                Regions.first(template, "title").getBounds().center(), Regions.first(template, "hall_label").getBounds().center(),
                List.copyOf(dummies), Regions.box(Regions.first(template, "book")),
                Regions.first(template, "book_label").getBounds().center(),
                Regions.first(template, "range_label").getBounds().center(), data.getIntOr("kill_y", bounds.min().getY()));
    }

    public BlockBounds bounds() {
        return template.getBounds();
    }
}
