package kim.biryeong.minigame.magic.hud;

import java.util.List;
import java.util.Locale;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigamelib.displayhud.DisplayHud.HudAlignment;
import net.minecraft.util.Mth;

/**
 * The bar under the crosshair while a spell is cast.
 *
 * <p>It rises in over three ticks, fills with the spell's colours, and shows where the cast can no longer
 * be backed out of. How it ends tells what happened: a completed cast flashes white and folds away, a
 * channel drains, an interrupted cast turns red and shakes, a cancelled one greys out.
 */
final class CastBar {
    static final float CX = 960;
    /** Above the vanilla held-item name, which appears at about y 835 after switching wands. */
    static final float CY = 765;
    private static final float HALF = 320;
    private static final float TRACK_LEFT = CX - HALF + 26;
    private static final float TRACK_WIDTH = 588;
    private static final float FILL_HEIGHT = 14;
    private static final float LABEL_Y = CY - 33;
    private static final int[] SHAKE = {12, -10, 8, -6, 4, -2, 0};
    private static final int RISE = 3;
    private static final int FOLD = 4;
    private static final int RED = 0xFF5A4A;

    enum Result { COMPLETED, INTERRUPTED, CANCELLED }

    private enum Phase { HIDDEN, CASTING, CHANNEL, RESOLVED }

    private final HudSprite back;
    private final HudSprite fill;
    private final HudSprite spark;
    private final HudSprite name;
    private final HudSprite state;
    private final HudSprite timer;
    private final HudSprite hint;

    private Phase phase = Phase.HIDDEN;
    private boolean channelled;
    private float nameInk;
    private Spell spell;
    private Result result;
    private int age;
    private int elapsed;
    private int castTicks;
    private float shownFill;
    private int shake = SHAKE.length;

    CastBar() {
        back = new HudSprite(HudAlignment.CENTER);
        fill = new HudSprite(HudAlignment.CENTER);
        spark = new HudSprite(HudAlignment.CENTER);
        name = new HudSprite(HudAlignment.CENTER);
        state = new HudSprite(HudAlignment.CENTER);
        timer = new HudSprite(HudAlignment.CENTER);
        hint = new HudSprite(HudAlignment.CENTER);
        back.show(Sprite.get("hud_cast_back"), 0xFFFFFF);
        spark.show(Sprite.get("hud_spark"), 0xFFFFFF);
        hint.show(Sprite.get("hud_hint_cancel"), 0xFFFFFF);
    }

    /** Back to front: later sprites are drawn over earlier ones. */
    List<HudSprite> sprites() {
        return List.of(back, fill, spark, name, state, timer, hint);
    }

    void start(Spell spell, int castTicks) {
        this.spell = spell;
        this.castTicks = castTicks;
        phase = Phase.CASTING;
        result = null;
        age = 0;
        elapsed = 0;
        shownFill = 0;
        shake = SHAKE.length;
        channelled = false;
        Sprite label = Sprite.get("hud_name_" + spell.id().getPath());
        name.show(label, 0xFFFFFF);
        nameInk = label.ink();
    }

    void progress(Spell spell, int elapsed) {
        if (this.spell == spell && (phase == Phase.CASTING || phase == Phase.CHANNEL)) {
            this.elapsed = elapsed;
        }
    }

    /** The spell left the circle. */
    void release(Spell spell) {
        if (this.spell != spell || phase != Phase.CASTING) {
            return;
        }
        if (spell.channelTicks() > 0) {
            phase = Phase.CHANNEL;
            channelled = true;
            age = 0;
        } else {
            resolve(Result.COMPLETED);
        }
    }

    void end(Spell spell, Result result) {
        if (this.spell != spell || phase == Phase.HIDDEN || phase == Phase.RESOLVED) {
            return;
        }
        resolve(result);
    }

    /** The caster tried something the bar cannot do now, such as backing out after the commit point. */
    void refuse() {
        if (phase == Phase.CASTING || phase == Phase.CHANNEL) {
            shake = 2;
        }
    }

    /** The spell being cast or channelled, or null. */
    Spell active() {
        return phase == Phase.CASTING || phase == Phase.CHANNEL ? spell : null;
    }

    private void resolve(Result result) {
        this.result = result;
        phase = Phase.RESOLVED;
        age = 0;
        if (result == Result.INTERRUPTED) {
            shake = 0;
        }
    }

    void render() {
        if (phase == Phase.HIDDEN) {
            return;
        }
        float dx = shake < SHAKE.length ? SHAKE[shake++] : 0;
        switch (phase) {
            case CASTING -> casting(dx);
            case CHANNEL -> channel(dx);
            case RESOLVED -> resolved(dx);
            default -> { }
        }
        age++;
    }

    private void casting(float dx) {
        // Aim at where the cast will be next tick, so the bar arrives with the circle instead of a tick late.
        float progress = Mth.clamp((elapsed + 1f) / castTicks, 0, 1);
        Frame f = rise();
        fill.show(Sprite.get("hud_fill_" + spell.element().id()), 0xFFFFFF);
        drawFill(progress, dx, f, 1);
        drawSpark(progress, dx, f, 0.9f + 0.15f * Mth.sin(age * 0.9f), 1);
        drawLabels(dx, f, null);
        drawTimer(castTicks - elapsed, dx, f);
        if (progress < Spells.COMMIT_AT) {
            hint.place(CX + dx, CY + 31 + f.dy, 23, 1, f.sy, f.time);
        } else {
            hint.place(CX, CY + 31, 23, 1, 0, 2);
        }
    }

    private void channel(float dx) {
        int left = castTicks + spell.channelTicks() - elapsed;
        float remaining = Mth.clamp((left - 1f) / spell.channelTicks(), 0, 1);
        Frame f = new Frame(1, 0, 1);
        boolean flash = age < 2;
        fill.show(Sprite.get(flash ? "hud_fill_white" : "hud_fill_" + spell.element().id()), 0xFFFFFF);
        drawFill(flash ? 1 : remaining, dx, f, flash ? 0 : 1);
        drawSpark(flash ? 1 : remaining, dx, f, flash ? 1.8f : 0.9f + 0.15f * Mth.sin(age * 0.9f), 1);
        drawLabels(dx, f, "hud_state_channel");
        drawTimer(left, dx, f);
        hint.place(CX, CY + 31, 23, 1, 0, 2);
    }

    private void resolved(float dx) {
        int hold = switch (result) {
            // A drained channel has nothing left to flash; it folds away at once.
            case COMPLETED -> channelled ? 1 : 3;
            case INTERRUPTED -> 12;
            case CANCELLED -> 8;
        };
        if (age >= hold + FOLD + 1) {
            for (HudSprite sprite : sprites()) {
                sprite.hide(0);
            }
            phase = Phase.HIDDEN;
            return;
        }
        Frame f = age < hold ? new Frame(1, 0, age == 0 ? 0 : 1) : new Frame(0, 8, FOLD);
        float width = shownFill;
        switch (result) {
            case COMPLETED -> {
                fill.show(Sprite.get("hud_fill_white"), 0xFFFFFF);
                width = channelled ? shownFill : 1;
                drawSpark(width, dx, f, age < hold && !channelled ? 2.2f : 0, 2);
            }
            case INTERRUPTED -> {
                fill.show(Sprite.get("hud_fill_red"), 0xFFFFFF);
                spark.place(spark(width) + dx, CY, 22, 0, 0, 0);
            }
            case CANCELLED -> {
                fill.show(Sprite.get("hud_fill_grey"), 0xFFFFFF);
                spark.place(spark(width) + dx, CY, 22, 0, 0, 0);
            }
        }
        drawFill(width, dx, f, f.time);
        drawLabels(dx, f, switch (result) {
            case COMPLETED -> null;
            case INTERRUPTED -> "hud_state_interrupted";
            case CANCELLED -> "hud_state_cancelled";
        });
        timer.hide(0);
        hint.place(CX, CY + 31, 23, 1, 0, 2);
    }

    /** Vertical scale and offset of the whole bar while it rises in. */
    private Frame rise() {
        if (age == 0) {
            return new Frame(0, 14, 0);
        }
        return new Frame(1, 0, age == 1 ? RISE : 1);
    }

    private record Frame(float sy, float dy, int time) {
    }

    private void drawFill(float amount, float dx, Frame f, int time) {
        shownFill = amount;
        back.place(CX + dx, CY + f.dy, 20, 1, f.sy, f.time);
        float width = TRACK_WIDTH * amount;
        if (width < 0.5f) {
            fill.place(TRACK_LEFT + dx, CY + f.dy, 21, 0, 0, 0);
            return;
        }
        fill.place(TRACK_LEFT + width / 2 + dx, CY + f.dy, 21, width / 16, FILL_HEIGHT / 16 * f.sy, Math.max(time, f.time));
    }

    private static float spark(float amount) {
        return TRACK_LEFT + TRACK_WIDTH * amount;
    }

    private void drawSpark(float amount, float dx, Frame f, float size, int time) {
        spark.show(Sprite.get("hud_spark"), spell.element().core);
        spark.place(spark(amount) + dx, CY + f.dy, 22, size, size * f.sy, Math.max(time, f.time));
    }

    private void drawLabels(float dx, Frame f, String stateSprite) {
        float left = CX - HALF + 10;
        name.place(left + name.width() / 2 + dx, LABEL_Y + f.dy, 23, 1, f.sy, f.time);
        if (stateSprite == null) {
            state.place(left + nameInk + dx, LABEL_Y, 23, 1, 0, 0);
            return;
        }
        state.show(Sprite.get(stateSprite), 0xFFFFFF);
        // Labels are padded to whole glyphs: line the status up with where the name's text ends.
        state.place(left + nameInk + state.width() / 2 + dx, LABEL_Y + f.dy, 23, 1, f.sy, f.time);
    }

    private void drawTimer(int ticksLeft, float dx, Frame f) {
        String text = String.format(Locale.ROOT, "%.1f", Math.ceil(Math.max(0, ticksLeft) / 2.0) / 10.0);
        timer.numbers(Sprite.numerals("small"), text, 0xFFFFFF);
        timer.place(CX + HALF - 12 - timer.width() / 2 + dx, LABEL_Y + 2 + f.dy, 23, 1, f.sy, f.time);
    }

    static int red() {
        return RED;
    }
}
