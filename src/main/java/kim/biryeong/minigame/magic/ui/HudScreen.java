package kim.biryeong.minigame.magic.ui;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One interactive full-screen menu for one player. Subclass it, implement {@link #draw(Frame)}, and open it with
 * {@link HudScreens#open}. A screen keeps its own state in its fields; the manager owns input, freezing and cleanup.
 * All methods run on the server thread.
 */
public abstract class HudScreen {
    // ---- palette helpers (override by drawing your own colours) ----
    public static final int WHITE = 0xF2F2EE, MUTED = 0x9AA3AA, LINE = 0x3A434B, PANEL = 0x161B20, BACK = 0x0E1318,
            ACCENT = 0x7FB2E5, GOOD = 0x6FD08A, BAD = 0xE0645A, HOVER = 0x2E3740;

    /** A clickable region of the last frame. */
    public record Target(String key, Box box, Consumer<HudScreen> action) { }

    protected final ServerPlayer player;
    protected final ServerLevel level;
    final Object connection;
    final PointerControls controls = new PointerControls();
    final String prefix;
    Vec3 anchor;
    List<Target> targets = List.of();
    String focus = "";
    int lastClick = Integer.MIN_VALUE / 2, lastActive, repeatAt;
    Input input = Input.EMPTY;
    private String message = ""; private boolean messageGood; private int messageUntil;

    protected HudScreen(ServerPlayer player, String id) {
        this.player = player; this.level = player.level(); this.connection = player.connection;
        this.anchor = player.position();
        this.prefix = id + "_";
        controls.baseline(player.getYRot(), player.getXRot());
        controls.point(960, 540);
        lastActive = player.level().getServer().getTickCount();
    }

    // ---- to implement / override --------------------------------------------------------------------------------

    /** Draw the whole screen. Register every clickable region with {@link Frame#target} while drawing it. */
    protected abstract void draw(Frame f);

    /** Right click / back. Default closes the screen. Override to go up one page first. */
    protected void onBack() { HudScreens.close(player); }

    /** Non-null refuses to open (checked in addition to the manager's generic gate). */
    protected String blockedReason() { return null; }

    protected void onOpen() { }
    protected void onClose() { }

    /** Hotbar number key {@code slot} (0..8) pressed while the screen is open. */
    protected void onHotbar(int slot) { }

    /** Re-draw every N ticks (data that changes without input). 0 = only on input. */
    protected int refreshInterval() { return 0; }
    /** Close after this many ticks without input. */
    protected int idleLimitTicks() { return 20 * 120; }
    /** Extra validity check each tick (e.g. the activity ended). False retires the screen. */
    protected boolean stillValid() { return true; }

    // ---- helpers for subclasses ---------------------------------------------------------------------------------

    protected final void redraw() { HudScreens.render(this); }
    protected final int now() { return level.getServer().getTickCount(); }
    public final String focusedKey() { return focus; }

    protected final void notice(String text, boolean good) {
        message = text; messageGood = good; messageUntil = now() + 80; // 4 seconds
    }

    // ---- frame --------------------------------------------------------------------------------------------------

    /** Draw state for one frame; targets are registered as they are drawn so hit-testing matches the picture. */
    public static final class Frame {
        public final HudScreen screen;
        public final HudCanvas canvas;
        final List<Target> targets = new ArrayList<>();

        Frame(HudScreen screen, HudCanvas canvas) { this.screen = screen; this.canvas = canvas; }

        public boolean focused(String key) { return key.equals(screen.focus); }

        /** Register a clickable region. Later registrations win where boxes overlap. */
        public void target(String key, Box box, Consumer<HudScreen> action) { targets.add(new Target(key, box, action)); }

        /** Standard button: draws, and registers the target only when enabled. */
        public void button(String key, Box b, String label, boolean enabled, Consumer<HudScreen> action) {
            boolean hot = enabled && focused(key);
            canvas.rect("btn_" + key, b.x(), b.y(), b.width(), b.height(), 108, !enabled ? 0x171C21 : hot ? 0x3A4650 : 0x232B32);
            canvas.frame("btn_" + key + "_edge", b, hot ? 2 : 1, 110, hot ? WHITE : LINE);
            canvas.textFit("btn_" + key + "_label", label, b.x(), b.y() - 12, 20, enabled ? WHITE : MUTED, b.width() - 16);
            if (enabled) target(key, b, action);
        }

        /** Footer message set by {@link HudScreen#notice}. */
        void message() {
            HudScreen s = screen;
            if (s.messageUntil > 0 && s.now() >= s.messageUntil) { s.message = ""; s.messageUntil = 0; }
            if (s.message.isBlank()) return;
            // Above the vanilla hotbar, which the client draws over the bottom centre.
            float width = canvas.label("message", s.message, UiFont.BODY, 960, 934, 1, s.messageGood ? GOOD : BAD,
                    HudCanvas.Align.CENTER, 131);
            canvas.rect("message_plate", 960, 934, width + 64, 44, 120, 0x07090D);
        }
    }

    boolean messageExpired() { return messageUntil > 0 && now() >= messageUntil; }
}
