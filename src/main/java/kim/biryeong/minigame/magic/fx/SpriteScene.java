package kim.biryeong.minigame.magic.fx;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;

/**
 * An effect made of sprites around a fixed origin. Sprites are placed by their offset from the origin,
 * so the scene must stay within a few chunks of it: players watch it through the origin's chunk.
 */
public abstract class SpriteScene implements FxRuntime.Fx {
    /** Client interpolation length for scenes that are updated every tick. */
    protected static final int SMOOTH = 2;

    protected final ServerLevel level;
    protected final Vec3 origin;
    private final ElementHolder holder;
    private boolean started;
    private boolean discarded;
    /** Ticks since the scene started; 0 while {@link #start()} builds the first frame. */
    protected int age;

    protected SpriteScene(ServerLevel level, Vec3 origin) {
        this(level, origin, player -> true);
    }

    protected SpriteScene(ServerLevel level, Vec3 origin, Predicate<ServerPlayer> viewers) {
        this.level = level;
        this.origin = origin;
        this.holder = new ElementHolder() {
            @Override
            public boolean startWatching(ServerGamePacketListenerImpl listener) {
                return viewers.test(listener.getPlayer()) && super.startWatching(listener);
            }
        };
    }

    protected final SpriteLayer plane(String sprite, int rgb, int interpolationTicks) {
        return SpriteLayer.plane(Sprite.get(sprite), rgb, interpolationTicks).addTo(holder);
    }

    protected final SpriteLayer camera(String sprite, int rgb, int interpolationTicks) {
        return SpriteLayer.camera(Sprite.get(sprite), rgb, interpolationTicks).addTo(holder);
    }

    protected final RockLayer rock(net.minecraft.world.level.block.state.BlockState state, int interpolationTicks) {
        return new RockLayer(state, interpolationTicks).addTo(holder);
    }

    protected final Vec3 offset(Vec3 worldPosition) {
        return worldPosition.subtract(origin);
    }

    /**
     * Shows the scene; call once after construction. The first frame is posed before any player sees the
     * displays, so sprites appear in place instead of growing out of nothing.
     */
    public final void start() {
        if (started) {
            return;
        }
        started = true;
        if (update()) {
            ChunkAttachment.of(holder, level, origin);
            FxRuntime.add(this);
        }
    }

    /** Poses the sprites for the current {@link #age}. Returns false when the scene is over. */
    protected abstract boolean update();

    @Override
    public final boolean tick() {
        if (discarded) {
            return false;
        }
        age++;
        if (!update()) {
            discard();
            return false;
        }
        holder.tick();
        return true;
    }

    @Override
    public void discard() {
        if (!discarded) {
            discarded = true;
            holder.destroy();
        }
    }

    public final boolean isDiscarded() {
        return discarded;
    }
}
