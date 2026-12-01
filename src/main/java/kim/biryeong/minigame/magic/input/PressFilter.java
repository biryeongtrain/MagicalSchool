package kim.biryeong.minigame.magic.input;

import java.util.EnumMap;
import java.util.Map;

/**
 * Turns repeated vanilla packets into presses. A held key keeps sending its packet (see
 * {@link SkillKey#holdTicks}); only the first packet after a gap counts. GCB reports edges, so its
 * presses only need the down/up state.
 *
 * <p>One filter belongs to one connection. Pure logic, so it is unit tested.
 */
public final class PressFilter {
    private final Map<SkillKey, Long> lastPacket = new EnumMap<>(SkillKey.class);
    private final Map<SkillKey, Boolean> gcbDown = new EnumMap<>(SkillKey.class);

    /** A vanilla packet for {@code key} arrived on server tick {@code tick}. True when it is a new press. */
    public boolean vanilla(SkillKey key, long tick) {
        Long last = lastPacket.put(key, tick);
        return last == null || tick - last > key.holdTicks;
    }

    /** A GCB key edge. True only for a press that was not already down. */
    public boolean gcb(SkillKey key, boolean pressed) {
        Boolean was = gcbDown.put(key, pressed);
        return pressed && !Boolean.TRUE.equals(was);
    }

    /** Forget held GCB keys, e.g. when the client may have released them without telling us. */
    public void releaseAll() {
        gcbDown.clear();
    }
}
