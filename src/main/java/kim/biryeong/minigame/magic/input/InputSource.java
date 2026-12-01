package kim.biryeong.minigame.magic.input;

/** Where a skill key press came from. */
public enum InputSource {
    /** A vanilla packet: punch, use item, drop or swap-offhand. Every client sends these. */
    VANILLA,
    /** A GCB-mod {@code KEYINPUT} edge. Only clients with GCB-mod send these. */
    GCB;

    /**
     * Which source casts for {@code key}. A GCB client sends both its key edge and the vanilla packet for
     * the same press, so exactly one of them may cast; the other is only swallowed. GCB is authoritative
     * for the keys it reports once the client is known to have it, vanilla for everything else.
     */
    public static InputSource authority(SkillKey key, boolean gcbClient) {
        return gcbClient && key.gcbReported ? GCB : VANILLA;
    }
}
