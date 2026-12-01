package kim.biryeong.minigame.magic.input;

/**
 * The four skill keys, in the order they are laid out on the skill bar (left to right).
 *
 * <p>Each key is reported by a vanilla client through a different packet, and three of them are also
 * reported by GCB-mod as key edges. {@link #gcbReported} tells which: GCB has no key for swap-offhand,
 * so F always arrives as the vanilla swap packet.
 */
public enum SkillKey {
    PRIMARY("primary", "좌클릭", "lmb", true, 2),
    SECONDARY("secondary", "우클릭", "rmb", true, 5),
    DROP("q", "Q", "q", true, 5),
    SWAP("f", "F", "f", false, 5);

    /** Name used by commands and the stored loadout. */
    public final String id;
    /** How the key is shown to players. */
    public final String label;
    /** Suffix of the {@code hud_key_*} badge sprite. */
    public final String badge;
    /** GCB-mod reports this key as {@code KEYINPUT}; otherwise only the vanilla packet exists. */
    public final boolean gcbReported;
    /**
     * A vanilla client repeats the packet while the key is held: punches every tick while the crosshair
     * rests on a block, item use every 4 ticks, Q and F with the OS key repeat. A packet that follows the
     * previous one of the same key within this many ticks is the key being held, not a new press.
     */
    public final int holdTicks;

    SkillKey(String id, String label, String badge, boolean gcbReported, int holdTicks) {
        this.id = id;
        this.label = label;
        this.badge = badge;
        this.gcbReported = gcbReported;
        this.holdTicks = holdTicks;
    }

    public static SkillKey byId(String id) {
        for (SkillKey key : values()) {
            // The badge name (lmb, rmb) is accepted as a shorter way to type the mouse keys.
            if (key.id.equals(id) || key.badge.equals(id)) {
                return key;
            }
        }
        return null;
    }
}
