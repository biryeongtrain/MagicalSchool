package kim.biryeong.minigame.compat.gcb;

import kim.biryeong.gcbserver.events.PlayerCameraTypeChangedEvent;
import kim.biryeong.gcbserver.events.PlayerKeyStateChangedEvent;
import kim.biryeong.gcbserver.player.GCBPlayer;
import kim.biryeong.gcbserver.player.Key;
import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.input.SkillKey;

/**
 * The only class that touches GCB-server. It feeds GCB-mod's key edges into {@link SkillInput} and
 * tells it which clients have GCB-mod. Call {@link #register()} only when the gcb-server mod is loaded.
 */
public final class GcbSkillKeys {
    private GcbSkillKeys() {
    }

    public static void register() {
        SkillInput.setGcbDetector(player -> {
            GCBPlayer gcb = (GCBPlayer) player;
            String version = gcb.gcb$getModVersion();
            return gcb.gcb$hasMod() || version != null && !version.isBlank() && !version.equalsIgnoreCase("unknown");
        });
        PlayerKeyStateChangedEvent.EVENT.register((player, pushed, key) -> {
            SkillKey skillKey = skillKey(key);
            if (skillKey != null) {
                SkillInput.gcb(player, skillKey, pushed);
            } else {
                SkillInput.gcbSeen(player);
            }
        });
        PlayerCameraTypeChangedEvent.EVENT.register((player, camera) -> SkillInput.gcbSeen(player));
    }

    /** GCB key to skill key. F has no GCB key: swap-offhand stays a vanilla packet. */
    public static SkillKey skillKey(Key key) {
        return switch (key) {
            case KEY_ATTACK -> SkillKey.PRIMARY;
            case KEY_USE -> SkillKey.SECONDARY;
            case KEY_DROP -> SkillKey.DROP;
            default -> null;
        };
    }
}
