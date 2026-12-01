package kim.biryeong.minigame.magic.status;

import java.util.EnumSet;

/**
 * The spell statuses of one creature and their timers. Pure logic: {@link Statuses} applies the
 * results to the game (speed, the ice shell, damage). One instance per affected creature.
 *
 * <ul>
 *   <li>Chill: stacks up to {@link #CHILL_MAX}, each slows by {@link #CHILL_SLOW}. Lasts
 *       {@link #CHILL_TICKS} and every new stack refreshes it. The fifth stack freezes.</li>
 *   <li>Freeze: cannot move, jump or cast. After it thaws the creature cannot be frozen by chill for
 *       {@link #FREEZE_IMMUNE_TICKS}; a forced freeze (an ultimate) ignores that.</li>
 *   <li>Root: cannot move, jump or cast, without the ice.</li>
 *   <li>Silence: cannot cast.</li>
 *   <li>Frostbite: damage every {@link #FROSTBITE_INTERVAL} ticks.</li>
 *   <li>Void mark: magic damage taken is multiplied by {@link #MARK_MULTIPLIER}.</li>
 *   <li>Shield: absorption granted by a spell, removed when it runs out.</li>
 * </ul>
 */
public final class StatusState {
    public static final int CHILL_MAX = 5;
    public static final int CHILL_TICKS = 80;
    public static final float CHILL_SLOW = 0.12f;
    public static final int FREEZE_TICKS = 30;
    public static final int FREEZE_IMMUNE_TICKS = 60;
    public static final int FROSTBITE_INTERVAL = 20;
    public static final float MARK_MULTIPLIER = 1.3f;

    public enum Event { FROSTBITE, THAWED, SHIELD_EXPIRED }

    int chill;
    int chillTicks;
    int freezeTicks;
    int freezeImmuneTicks;
    int rootTicks;
    int silenceTicks;
    int markTicks;
    int frostbiteTicks;
    float frostbiteDamage;
    int shieldTicks;
    float shieldAmount;
    /** Damage dealt when the current freeze thaws, 0 for none. */
    float shatterDamage;

    /**
     * Adds chill stacks. Returns true if this froze the creature: the stacks reached the maximum while it
     * was neither frozen nor immune. Freezing clears the stacks.
     */
    public boolean chill(int stacks) {
        if (frozen()) {
            return false;
        }
        chill = Math.min(CHILL_MAX, chill + stacks);
        chillTicks = CHILL_TICKS;
        if (chill >= CHILL_MAX && freezeImmuneTicks <= 0) {
            chill = 0;
            chillTicks = 0;
            freezeTicks = FREEZE_TICKS;
            shatterDamage = 0;
            return true;
        }
        return false;
    }

    /** Freezes for {@code ticks}. Returns false if immune and not forced. */
    public boolean freeze(int ticks, boolean force, float shatter) {
        if (freezeImmuneTicks > 0 && !force) {
            return false;
        }
        chill = 0;
        chillTicks = 0;
        freezeTicks = Math.max(freezeTicks, ticks);
        shatterDamage = Math.max(shatterDamage, shatter);
        return true;
    }

    public void root(int ticks) {
        rootTicks = Math.max(rootTicks, ticks);
    }

    public void silence(int ticks) {
        silenceTicks = Math.max(silenceTicks, ticks);
    }

    public void mark(int ticks) {
        markTicks = Math.max(markTicks, ticks);
    }

    /** Frostbite does not stack: a new one replaces a weaker or shorter one. */
    public void frostbite(int ticks, float damagePerHit) {
        frostbiteTicks = Math.max(frostbiteTicks, ticks);
        frostbiteDamage = Math.max(frostbiteDamage, damagePerHit);
    }

    public void shield(int ticks, float amount) {
        shieldTicks = Math.max(shieldTicks, ticks);
        shieldAmount = Math.max(shieldAmount, amount);
    }

    /** Removes every harmful status. The shield stays. */
    public void cleanse() {
        chill = 0;
        chillTicks = 0;
        freezeTicks = 0;
        rootTicks = 0;
        silenceTicks = 0;
        markTicks = 0;
        frostbiteTicks = 0;
        frostbiteDamage = 0;
        shatterDamage = 0;
    }

    /** Advances one tick. */
    public EnumSet<Event> tick() {
        EnumSet<Event> events = EnumSet.noneOf(Event.class);
        if (chillTicks > 0 && --chillTicks == 0) {
            chill = 0;
        }
        if (freezeTicks > 0 && --freezeTicks == 0) {
            freezeImmuneTicks = FREEZE_IMMUNE_TICKS;
            events.add(Event.THAWED);
        } else if (freezeImmuneTicks > 0 && freezeTicks == 0) {
            freezeImmuneTicks--;
        }
        if (rootTicks > 0) {
            rootTicks--;
        }
        if (silenceTicks > 0) {
            silenceTicks--;
        }
        if (markTicks > 0) {
            markTicks--;
        }
        if (frostbiteTicks > 0) {
            frostbiteTicks--;
            if (frostbiteTicks % FROSTBITE_INTERVAL == 0) {
                events.add(Event.FROSTBITE);
            }
            if (frostbiteTicks == 0) {
                frostbiteDamage = 0;
            }
        }
        if (shieldTicks > 0 && --shieldTicks == 0) {
            shieldAmount = 0;
            events.add(Event.SHIELD_EXPIRED);
        }
        return events;
    }

    /** Ends a freeze early without shatter damage (a reaction consumed it); thaws on the next tick. */
    public boolean endFreeze() {
        if (freezeTicks <= 0) {
            return false;
        }
        shatterDamage = 0;
        freezeTicks = 1;
        return true;
    }

    /** Ends a freeze (without shatter) and a root early; true if either was set. */
    public boolean endHold() {
        boolean was = held();
        if (freezeTicks > 0) {
            shatterDamage = 0;
            freezeTicks = 1;
        }
        rootTicks = 0;
        return was;
    }

    /** Removes the chill stacks; returns how many there were. */
    public int takeChill() {
        int stacks = chill;
        chill = 0;
        chillTicks = 0;
        return stacks;
    }

    /** Removes the void mark; returns whether there was one. */
    public boolean takeMark() {
        boolean was = markTicks > 0;
        markTicks = 0;
        return was;
    }

    /** The shatter damage owed by the thaw that just happened; reading it clears it. */
    public float takeShatter() {
        float damage = shatterDamage;
        shatterDamage = 0;
        return damage;
    }

    public int chillStacks() {
        return chill;
    }

    public boolean frozen() {
        return freezeTicks > 0;
    }

    public boolean freezeImmune() {
        return freezeImmuneTicks > 0;
    }

    public boolean rooted() {
        return rootTicks > 0;
    }

    /** Cannot move or jump. */
    public boolean held() {
        return frozen() || rooted();
    }

    /** Cannot cast. */
    public boolean blocksCasting() {
        return frozen() || rooted() || silenceTicks > 0;
    }

    public boolean silenced() {
        return silenceTicks > 0;
    }

    public boolean marked() {
        return markTicks > 0;
    }

    public float frostbiteDamage() {
        return frostbiteDamage;
    }

    public boolean shielded() {
        return shieldTicks > 0;
    }

    public float shieldAmount() {
        return shieldAmount;
    }

    boolean hasDebuff() {
        return chill > 0 || blocksCasting() || marked() || frostbiteTicks > 0;
    }

    /** Nothing left to track. */
    public boolean isEmpty() {
        return !hasDebuff() && freezeImmuneTicks == 0 && !shielded();
    }
}
