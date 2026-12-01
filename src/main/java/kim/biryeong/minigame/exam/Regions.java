package kim.biryeong.minigame.exam;

import net.minecraft.world.phys.AABB;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.TemplateRegion;

/** Small helpers for reading template regions; every lookup fails loudly with the marker's name. */
final class Regions {
    private Regions() {
    }

    static TemplateRegion first(MapTemplate template, String marker) {
        TemplateRegion region = template.getMetadata().getFirstRegion(marker);
        if (region == null) {
            throw new IllegalArgumentException("no " + marker + " region");
        }
        inside(region, template.getBounds());
        return region;
    }

    static void inside(TemplateRegion region, BlockBounds bounds) {
        BlockBounds b = region.getBounds();
        if (!bounds.contains(b.min()) || !bounds.contains(b.max())) {
            throw new IllegalArgumentException("region " + region.getMarker() + " " + b + " is outside the template " + bounds);
        }
    }

    static AABB box(TemplateRegion region) {
        return box(region.getBounds());
    }

    static AABB box(BlockBounds b) {
        return new AABB(b.min().getX(), b.min().getY(), b.min().getZ(), b.max().getX() + 1, b.max().getY() + 1, b.max().getZ() + 1);
    }

    static BlockBounds bounds(MapTemplate template) {
        BlockBounds bounds = template.getBounds();
        if (bounds == null) {
            throw new IllegalArgumentException("template has no bounds");
        }
        return bounds;
    }
}
