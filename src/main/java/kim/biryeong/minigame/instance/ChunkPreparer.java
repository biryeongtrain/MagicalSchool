package kim.biryeong.minigame.instance;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import xyz.nucleoid.map_templates.BlockBounds;

/**
 * Gets every chunk of an area generated and keeps it loaded for the session: a few chunks are force-loaded
 * per tick, and the area is ready when every one of them is loaded. Only the chunks this preparer forced are
 * released by {@link #cancel()}. Server thread only.
 */
public final class ChunkPreparer {
    private static final int PER_TICK = 6;

    private final ServerLevel level;
    private final List<ChunkPos> chunks = new ArrayList<>();
    private final List<ChunkPos> forced = new ArrayList<>();
    private final int deadline;
    private int next;
    private boolean cancelled;

    public ChunkPreparer(ServerLevel level, BlockBounds area, int timeoutTicks) {
        this.level = level;
        for (long packed : area.asChunks()) {
            chunks.add(ChunkPos.unpack(packed));
        }
        this.deadline = level.getServer().getTickCount() + timeoutTicks;
    }

    /** Requests more chunks. @return true once every chunk is loaded */
    public boolean tick() {
        if (cancelled) {
            return false;
        }
        for (int i = 0; i < PER_TICK && next < chunks.size(); i++, next++) {
            ChunkPos pos = chunks.get(next);
            if (level.setChunkForced(pos.x(), pos.z(), true)) {
                forced.add(pos);
            }
        }
        return ready();
    }

    public boolean ready() {
        if (cancelled || next < chunks.size()) {
            return false;
        }
        for (ChunkPos pos : chunks) {
            if (!level.getChunkSource().hasChunk(pos.x(), pos.z())) {
                return false;
            }
        }
        return true;
    }

    public boolean timedOut() {
        return level.getServer().getTickCount() > deadline;
    }

    public float progress() {
        if (chunks.isEmpty()) {
            return 1;
        }
        int loaded = 0;
        for (ChunkPos pos : chunks.subList(0, next)) {
            if (level.getChunkSource().hasChunk(pos.x(), pos.z())) {
                loaded++;
            }
        }
        return loaded / (float) chunks.size();
    }

    public void cancel() {
        if (cancelled) {
            return;
        }
        cancelled = true;
        for (ChunkPos pos : forced) {
            level.setChunkForced(pos.x(), pos.z(), false);
        }
        forced.clear();
    }
}
