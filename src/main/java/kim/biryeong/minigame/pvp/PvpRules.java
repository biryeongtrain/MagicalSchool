package kim.biryeong.minigame.pvp;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The numbers and decisions of a match, without game objects, so they can be unit tested. */
public final class PvpRules {
    /** Kills a team needs to win a round. */
    public static final int SCORE_LIMIT = 15;
    /** Length of a round while both teams have players. */
    public static final int ROUND_TICKS = 8 * 60 * 20;
    /** Downed time before respawning. */
    public static final int RESPAWN_TICKS = 5 * 20;
    /** No damage taken right after a respawn. */
    public static final int SPAWN_PROTECTION_TICKS = 60;
    /** Pause with the result on screen between rounds. */
    public static final int ROUND_END_TICKS = 10 * 20;
    /** Out of combat this long before health comes back. */
    public static final int REGEN_DELAY_TICKS = 100;
    /** One health point every this many ticks out of combat. */
    public static final int REGEN_INTERVAL_TICKS = 10;
    /** The spell book stays shut this long after taking damage. */
    public static final int COMBAT_LOCK_TICKS = 60;
    /** A spell equipped outside the own base cannot be cast for this long. */
    public static final int ATTUNE_TICKS = 100;
    /** A kill is credited to the last enemy that hurt the victim within this time. */
    public static final int ASSIST_WINDOW_TICKS = 200;
    /** Damage per hit of the barrier of the enemy base, and its interval. */
    public static final float BASE_BARRIER_DAMAGE = 3f;
    public static final int BASE_BARRIER_INTERVAL = 10;
    /** A team assignment is remembered this long after leaving, so a quick rejoin keeps the team. */
    public static final int REJOIN_MEMORY_TICKS = 60 * 20;

    private PvpRules() {
    }

    /**
     * The team for a new player: the remembered team if it is not the larger one, otherwise the smaller team,
     * then the team that is behind, then red.
     */
    public static PvpTeam pickTeam(Map<PvpTeam, Integer> sizes, Map<PvpTeam, Integer> scores, @Nullable PvpTeam remembered) {
        int red = sizes.getOrDefault(PvpTeam.RED, 0);
        int blue = sizes.getOrDefault(PvpTeam.BLUE, 0);
        if (remembered != null && sizes.getOrDefault(remembered, 0) <= sizes.getOrDefault(remembered.other(), 0)) {
            return remembered;
        }
        if (red != blue) {
            return red < blue ? PvpTeam.RED : PvpTeam.BLUE;
        }
        int redScore = scores.getOrDefault(PvpTeam.RED, 0);
        int blueScore = scores.getOrDefault(PvpTeam.BLUE, 0);
        return blueScore < redScore ? PvpTeam.BLUE : PvpTeam.RED;
    }

    /** The team that should give a player to the other at a round start, or null when the sizes are fair. */
    public static @Nullable PvpTeam overfull(Map<PvpTeam, Integer> sizes) {
        int red = sizes.getOrDefault(PvpTeam.RED, 0);
        int blue = sizes.getOrDefault(PvpTeam.BLUE, 0);
        return red - blue >= 2 ? PvpTeam.RED : blue - red >= 2 ? PvpTeam.BLUE : null;
    }

    /** The round is over: a team reached the limit, or the clock ran out (then the leader wins; a tie is null). */
    public static @Nullable PvpTeam winner(Map<PvpTeam, Integer> scores, int ticksLeft) {
        int red = scores.getOrDefault(PvpTeam.RED, 0);
        int blue = scores.getOrDefault(PvpTeam.BLUE, 0);
        if (red >= SCORE_LIMIT) {
            return PvpTeam.RED;
        }
        if (blue >= SCORE_LIMIT) {
            return PvpTeam.BLUE;
        }
        if (ticksLeft <= 0) {
            return red == blue ? null : red > blue ? PvpTeam.RED : PvpTeam.BLUE;
        }
        return null;
    }

    public static boolean roundOver(Map<PvpTeam, Integer> scores, int ticksLeft) {
        return ticksLeft <= 0 || winner(scores, ticksLeft) != null;
    }

    /** "7:05" */
    public static String clock(int ticks) {
        int seconds = Math.max(0, (ticks + 19) / 20);
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
