package kim.biryeong.minigame.pvp;

/**
 * What a training dummy measures: the damage of one burst of attacks. A burst starts with the first hit and ends
 * after {@link #IDLE_TICKS} without a hit; the finished burst stays readable until the next hit starts a new one.
 * DPS is the burst's damage over its length from the first to the last hit, at least one second. Pure logic.
 */
public final class DamageMeter {
    public static final int IDLE_TICKS = 100;

    private float last;
    private float total;
    private float best;
    private int hits;
    private int firstAt;
    private int lastAt;

    public void hit(float amount, int now) {
        if (amount <= 0) {
            return;
        }
        if (hits == 0 || finished(now)) {
            total = 0;
            best = 0;
            hits = 0;
            firstAt = now;
        }
        last = amount;
        total += amount;
        best = Math.max(best, amount);
        hits++;
        lastAt = now;
    }

    public boolean empty() {
        return hits == 0;
    }

    /** True once the burst has had no hit for {@link #IDLE_TICKS}; the next hit starts a new burst. */
    public boolean finished(int now) {
        return hits > 0 && now - lastAt >= IDLE_TICKS;
    }

    public float last() {
        return last;
    }

    public float total() {
        return total;
    }

    public float best() {
        return best;
    }

    public int hits() {
        return hits;
    }

    /** Burst length in seconds, at least one. */
    public float seconds() {
        return Math.max(20, lastAt - firstAt) / 20f;
    }

    public float dps() {
        return hits == 0 ? 0 : total / seconds();
    }

    public void reset() {
        last = total = best = 0;
        hits = 0;
    }

    /** One decimal, as damage is shown everywhere (2 is one heart). */
    public static String format(float value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
