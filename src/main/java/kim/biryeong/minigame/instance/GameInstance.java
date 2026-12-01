package kim.biryeong.minigame.instance;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.minigame.MinigameTemplate;
import net.minecraft.server.level.ServerLevel;
import xyz.nucleoid.fantasy.RuntimeLevelHandle;

/**
 * One temporary game level and the resources a session hangs on it. Created and closed only by its
 * {@link InstanceManager}.
 *
 * <pre>
 * PREPARING --chunks ready--> READY --started--> RUNNING --stop--> DRAINING --level empty--> CLOSED
 *     \_____________________________________________________________/
 * </pre>
 */
public final class GameInstance {
    public enum State { PREPARING, READY, RUNNING, DRAINING, CLOSED }

    final InstanceManager manager;
    private final UUID id;
    private final RuntimeLevelHandle handle;
    private final ChunkPreparer preparer;
    private final Deque<Runnable> cleanups = new ArrayDeque<>();
    private State state = State.PREPARING;

    GameInstance(InstanceManager manager, UUID id, RuntimeLevelHandle handle, ChunkPreparer preparer) {
        this.manager = manager;
        this.id = id;
        this.handle = handle;
        this.preparer = preparer;
    }

    public UUID id() {
        return id;
    }

    public ServerLevel level() {
        return handle.asLevel();
    }

    public State state() {
        return state;
    }

    public ChunkPreparer preparer() {
        return preparer;
    }

    void move(State to, Set<State> from) {
        if (!from.contains(state)) {
            throw new IllegalStateException("instance " + id + ": " + state + " -> " + to);
        }
        state = to;
    }

    /** PREPARING -> READY once the chunks are loaded. */
    public void ready() {
        move(State.READY, EnumSet.of(State.PREPARING));
        handle.setTickWhenEmpty(false);
    }

    public void running() {
        move(State.RUNNING, EnumSet.of(State.READY));
    }

    public boolean accepting() {
        return state == State.READY || state == State.RUNNING;
    }

    /** Registers a cleanup run (last registered first) when the instance closes. Refused once draining. */
    public void own(Runnable cleanup) {
        if (state == State.DRAINING || state == State.CLOSED) {
            throw new IllegalStateException("instance " + id + " is " + state);
        }
        cleanups.push(cleanup);
    }

    /** New progress stops; players are sent away by the session, then {@link InstanceManager#close} deletes it. */
    public void drain() {
        if (state != State.DRAINING && state != State.CLOSED) {
            state = State.DRAINING;
        }
    }

    /** Runs the cleanups in reverse order. A failing cleanup stays queued for the next attempt. */
    boolean runCleanups() {
        Deque<Runnable> failed = new ArrayDeque<>();
        while (!cleanups.isEmpty()) {
            Runnable cleanup = cleanups.pop();
            try {
                cleanup.run();
            } catch (RuntimeException e) {
                MinigameTemplate.LOGGER.error("Cleanup of instance {} failed", id, e);
                failed.addLast(cleanup);
            }
        }
        cleanups.addAll(failed);
        return failed.isEmpty();
    }

    void delete() {
        preparer.cancel();
        handle.delete();
        state = State.CLOSED;
    }
}
