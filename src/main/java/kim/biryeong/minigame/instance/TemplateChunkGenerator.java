package kim.biryeong.minigame.instance;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import xyz.nucleoid.fantasy.util.VoidChunkGenerator;
import xyz.nucleoid.map_templates.BlockBounds;
import xyz.nucleoid.map_templates.MapChunk;
import xyz.nucleoid.map_templates.MapTemplate;

/**
 * Fills each chunk of a temporary level from a {@link MapTemplate} while the chunk is generated, so a session
 * never pastes blocks on the server thread. Outside the template the level is void. The template is shared
 * between sessions and only read here; block entities are not supported (the maps do not use any).
 * Structures, decoration and mob spawning stay off (inherited from {@link VoidChunkGenerator}).
 */
public final class TemplateChunkGenerator extends VoidChunkGenerator {
    private final MapTemplate template;
    private final BlockBounds bounds;

    public TemplateChunkGenerator(MinecraftServer server, MapTemplate template) {
        super(server, biome(template));
        this.template = template;
        this.bounds = template.getBounds();
    }

    private static ResourceKey<Biome> biome(MapTemplate template) {
        return template.getBiome() != null ? template.getBiome() : Biomes.THE_VOID;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random,
                                                       StructureManager structures, BiomeManager biomes,
                                                       WorldGenRegion region, Set<Holder<Biome>> set) {
        ChunkPos pos = chunk.getPos();
        if (pos.getMaxBlockX() < bounds.min().getX() || pos.getMinBlockX() > bounds.max().getX()
                || pos.getMaxBlockZ() < bounds.min().getZ() || pos.getMinBlockZ() > bounds.max().getZ()) {
            return CompletableFuture.completedFuture(chunk);
        }
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int minSection = SectionPos.blockToSectionCoord(Math.max(bounds.min().getY(), chunk.getMinY()));
        int maxSection = SectionPos.blockToSectionCoord(Math.min(bounds.max().getY(), chunk.getMaxY()));
        for (int sy = minSection; sy <= maxSection; sy++) {
            MapChunk source = template.getChunk(SectionPos.asLong(pos.x(), sy, pos.z()));
            if (source == null) {
                continue;
            }
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
            int baseY = SectionPos.sectionToBlockCoord(sy);
            section.acquire();
            try {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = source.get(x, y, z);
                            if (!state.isAir()) {
                                section.setBlockState(x, y, z, state, false);
                                ocean.update(x, baseY + y, z, state);
                                surface.update(x, baseY + y, z, state);
                            }
                        }
                    }
                }
            } finally {
                section.release();
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return bounds.contains(x, z) ? Math.max(level.getMinY(), template.getTopY(x, z, type)) : level.getMinY();
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        BlockState[] states = new BlockState[level.getHeight()];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        if (bounds.contains(x, z)) {
            for (int y = Math.max(bounds.min().getY(), level.getMinY()); y <= Math.min(bounds.max().getY(), level.getMaxY()); y++) {
                states[y - level.getMinY()] = template.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
            }
        }
        return new NoiseColumn(level.getMinY(), states);
    }
}
