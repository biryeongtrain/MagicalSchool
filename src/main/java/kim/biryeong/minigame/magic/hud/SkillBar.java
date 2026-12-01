package kim.biryeong.minigame.magic.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.input.Staff;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigamelib.displayhud.DisplayHud.HudAlignment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/**
 * The four skill keys in the bottom right corner: left click, right click, Q and F.
 *
 * <p>A key shows the emblem of the spell on it, its key badge and, while the spell recharges, a clockwise
 * sweep with the seconds left; a key without a spell shows an empty plate. The bar is shown while the
 * player carries a staff; with the staff in hand the keys are live, so they are full size and badged,
 * otherwise they sit smaller and without badges. The spell being cast is outlined and pulses, a spell
 * that becomes ready flashes and sends out a ring, and pressing a spell that is not ready (or an empty
 * key) shakes it.
 */
final class SkillBar {
    private static final float Y = 1080 - 40 - 48;
    private static final float LAST_X = 1920 - 40 - 48;
    private static final float STEP = 92;
    /** Key badge centre below the plate's bottom edge. */
    private static final float BADGE_DY = 42;
    private static final float IDLE_SCALE = 0.86f;
    private static final int[] SHAKE = {7, -6, 5, -3, 2, 0};
    private static final String[] PULSE = {"hud_pulse_0", "hud_pulse_1", "hud_pulse_2", "hud_pulse_3"};
    private static final int PULSE_TICKS = 8;

    /**
     * Per key: the plate of the spell on it (or the empty plate), its badge, and the cooldown and flash
     * state of that spell. When the key gets a different spell, the state starts over for the new spell;
     * its cooldown itself lives in sigil, so moving a recharging spell keeps the remaining time.
     */
    private static final class Key {
        final SkillKey key;
        final HudSprite empty = new HudSprite(HudAlignment.RIGHT);
        final HudSprite badge = new HudSprite(HudAlignment.RIGHT);
        final HudSprite base = new HudSprite(HudAlignment.RIGHT);
        final HudSprite ring = new HudSprite(HudAlignment.RIGHT);
        final HudSprite pulse = new HudSprite(HudAlignment.RIGHT);
        final HudSprite digits = new HudSprite(HudAlignment.RIGHT);
        Spell spell;
        int total;
        int lastRemaining;
        int readyAge = -1;
        int denyAge = -1;
        boolean shown;
        boolean emptyShown;
        boolean badgeShown;

        Key(SkillKey key) {
            this.key = key;
        }

        /** The key now holds {@code next} (or nothing): forget everything about the previous spell. */
        void hold(Spell next) {
            if (next == spell) {
                return;
            }
            if (shown) {
                for (HudSprite sprite : List.of(base, ring, pulse, digits)) {
                    sprite.hide(3);
                }
            }
            spell = next;
            shown = false;
            total = next == null ? 0 : next.cooldownTicks();
            lastRemaining = 0;
            readyAge = -1;
            denyAge = -1;
        }

        String path() {
            return spell.id().getPath();
        }
    }

    private final List<Key> keys = new ArrayList<>();
    private int age;

    SkillBar() {
        for (SkillKey key : SkillKey.values()) {
            keys.add(new Key(key));
        }
    }

    /** Back to front, so badges and numbers are drawn over the plates. Six sprites per key. */
    List<HudSprite> sprites() {
        List<HudSprite> out = new ArrayList<>();
        for (Key key : keys) {
            out.add(key.empty);
            out.add(key.base);
        }
        for (Key key : keys) {
            out.add(key.ring);
            out.add(key.pulse);
        }
        for (Key key : keys) {
            out.add(key.badge);
        }
        for (Key key : keys) {
            out.add(key.digits);
        }
        return out;
    }

    void cooldownStarted(Spell spell, int ticks) {
        Key key = keyOf(spell);
        if (key != null && ticks > 0) {
            key.total = ticks;
        }
    }

    void deny(Spell spell) {
        Key key = keyOf(spell);
        if (key != null) {
            key.denyAge = 0;
        }
    }

    void denyEmpty(SkillKey key) {
        keys.get(key.ordinal()).denyAge = 0;
    }

    private Key keyOf(Spell spell) {
        for (Key key : keys) {
            if (key.spell == spell) {
                return key;
            }
        }
        return null;
    }

    /** X of a key's centre: left click leftmost, F at the right edge. */
    static float keyX(SkillKey key) {
        return LAST_X - (SkillKey.values().length - 1 - key.ordinal()) * STEP;
    }

    void render(ServerPlayer player, Spell casting) {
        // Hidden under a full-screen menu, which draws its own picture of the keys.
        boolean visible = Staff.carried(player) && !HudScreens.active(player);
        boolean live = visible && Staff.held(player);
        Map<SkillKey, Spell> loadout = visible ? Loadout.all(player) : Map.of();
        int frames = Sprite.cooldownFrames();
        for (Key key : keys) {
            key.hold(loadout.get(key.key));
            float x = keyX(key.key);
            float scale = live ? 1f : IDLE_SCALE;
            float shake = key.denyAge >= 0 && key.denyAge < SHAKE.length ? SHAKE[key.denyAge] : 0;
            if (visible && key.spell == null) {
                key.empty.show(Sprite.get("hud_slot_empty"), 0xFFFFFF);
                key.empty.place(x + shake, Y, 9, scale, scale, key.emptyShown && key.denyAge < 0 ? 3 : key.emptyShown ? 1 : 0);
                key.emptyShown = true;
            } else if (key.emptyShown) {
                key.empty.hide(3);
                key.emptyShown = false;
            }
            int denyAge = key.denyAge;
            if (key.spell != null) {
                drawSlot(player, key, x, live, key.spell == casting, frames);
            } else if (key.denyAge >= 0 && ++key.denyAge > SHAKE.length) {
                key.denyAge = -1;
            }
            if (live) {
                key.badge.show(Sprite.get("hud_key_" + key.key.badge), 0xFFFFFF);
                key.badge.place(x + shake, Y + BADGE_DY, 13, 1, 1, !key.badgeShown ? 0 : denyAge >= 0 ? 1 : 3);
                key.badgeShown = true;
            } else if (key.badgeShown) {
                key.badge.hide(3);
                key.badgeShown = false;
            }
        }
        age++;
    }

    private void drawSlot(ServerPlayer player, Key slot, float x, boolean live, boolean casting, int frames) {
        boolean appearing = !slot.shown;
        slot.shown = true;
        int move = appearing ? 0 : 3;

        int remaining = player.getSkillCooldownManager().getCooldown(slot.spell.skill());
        if (remaining > slot.total) {
            slot.total = remaining;
        }
        if (slot.lastRemaining > 0 && remaining == 0) {
            slot.readyAge = 0;
        }
        slot.lastRemaining = remaining;

        float dx = slot.denyAge >= 0 && slot.denyAge < SHAKE.length ? SHAKE[slot.denyAge] : 0;
        float scale = live ? (casting ? 1.06f : 1f) : IDLE_SCALE;
        int time = move;
        if (slot.readyAge == 0) {
            scale = 1.16f;
            time = 1;
        } else if (slot.readyAge == 1) {
            time = 3;
        }
        if (casting) {
            scale *= 1 + 0.03f * Mth.sin(age * 0.8f);
            time = Math.max(time, 1);
        }

        boolean lit = slot.readyAge >= 0 && slot.readyAge < 3;
        int frame = remaining <= 0 ? 0 : Mth.clamp(Mth.ceil(remaining * (float) frames / slot.total), 1, frames);
        slot.base.show(Sprite.get("hud_slot_" + slot.path() + "_" + (lit ? "lit" : Integer.toString(frame))), 0xFFFFFF);
        slot.base.place(x + dx, Y, 10, scale, scale, slot.denyAge >= 0 ? 1 : time);

        boolean denied = slot.denyAge >= 0 && slot.denyAge < SHAKE.length;
        if (casting || denied) {
            int tint = denied ? CastBar.red() : slot.spell.element().core;
            slot.ring.show(Sprite.get("hud_ring"), tint);
            slot.ring.place(x + dx, Y, 11, scale, scale, appearing ? 0 : Math.max(1, time));
        } else {
            slot.ring.place(x, Y, 11, 0, 0, 2);
        }

        if (slot.readyAge >= 0 && slot.readyAge < PULSE_TICKS) {
            float grow = 1 + 0.075f * slot.readyAge;
            slot.pulse.show(Sprite.get(PULSE[Math.min(PULSE.length - 1, slot.readyAge / 2)]), slot.spell.element().core);
            slot.pulse.place(x, Y, 12, grow, grow, slot.readyAge == 0 ? 0 : 1);
        } else {
            slot.pulse.place(x, Y, 12, 0, 0, 0);
        }

        if (remaining > 0) {
            slot.digits.numbers(Sprite.numerals("large"), seconds(remaining), 0xFFFFFF);
            float pop = slot.denyAge == 0 ? 1.3f : 1f;
            slot.digits.place(x + dx, Y + 2, 14, pop, pop, slot.denyAge == 0 ? 0 : slot.denyAge == 1 ? 3 : time);
        } else {
            slot.digits.place(x, Y, 14, 0, 0, 0);
        }

        if (slot.readyAge >= 0 && ++slot.readyAge > PULSE_TICKS) {
            slot.readyAge = -1;
        }
        if (slot.denyAge >= 0 && ++slot.denyAge > SHAKE.length) {
            slot.denyAge = -1;
        }
    }

    /** Whole seconds from ten up, tenths below, always rounded up so 0 is never shown while waiting. */
    static String seconds(int ticks) {
        if (ticks >= 200) {
            return Integer.toString(Mth.ceil(ticks / 20f));
        }
        return String.format(Locale.ROOT, "%.1f", Math.ceil(ticks / 2.0) / 10.0);
    }
}
