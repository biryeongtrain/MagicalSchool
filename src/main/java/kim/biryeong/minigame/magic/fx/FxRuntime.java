package kim.biryeong.minigame.magic.fx;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.MinigameTemplate;

/**
 * Everything a spell leaves in the world after its cast: circles, projectiles, zones, impacts.
 * A caster has one cast at a time, so these outlive the skill instance and are ticked here.
 */
public final class FxRuntime {
    /** A running effect. Server thread only. */
    public interface Fx {
        /** Advances one server tick. Returns false once the effect has finished and cleaned up. */
        boolean tick();

        /** Removes everything the effect created, without playing an ending. */
        void discard();
    }

    private static final List<Fx> ACTIVE = new ArrayList<>();
    private static final List<Fx> ADDED = new ArrayList<>();
    private static final int MAX_PASSES = 4;

    private FxRuntime() {
    }

    /** The effect gets its first tick at the end of the current server tick. */
    public static <T extends Fx> T add(T fx) {
        ADDED.add(fx);
        return fx;
    }

    public static int activeCount() {
        return ACTIVE.size() + ADDED.size();
    }

    public static void tick() {
        List<Fx> batch = new ArrayList<>(ACTIVE);
        ACTIVE.clear();
        // Effects started by an effect in this tick (an impact from a projectile) run in the same tick,
        // so the flash appears on the tick the hit was decided.
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            batch.addAll(ADDED);
            ADDED.clear();
            if (batch.isEmpty()) {
                return;
            }
            run(batch);
            batch = new ArrayList<>();
        }
    }

    private static void run(List<Fx> batch) {
        for (Fx fx : batch) {
            boolean alive;
            try {
                alive = fx.tick();
            } catch (RuntimeException e) {
                // A broken effect must not take the server tick down with it.
                MinigameTemplate.LOGGER.error("Spell effect {} failed and was removed", fx.getClass().getSimpleName(), e);
                safeDiscard(fx);
                alive = false;
            }
            if (alive) {
                ACTIVE.add(fx);
            }
        }
    }

    public static void clear() {
        List<Fx> all = new ArrayList<>(ACTIVE);
        all.addAll(ADDED);
        ACTIVE.clear();
        ADDED.clear();
        all.forEach(FxRuntime::safeDiscard);
    }

    private static void safeDiscard(Fx fx) {
        try {
            fx.discard();
        } catch (RuntimeException e) {
            MinigameTemplate.LOGGER.error("Spell effect {} failed to clean up", fx.getClass().getSimpleName(), e);
        }
    }
}
