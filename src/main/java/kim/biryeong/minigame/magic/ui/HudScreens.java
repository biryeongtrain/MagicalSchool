package kim.biryeong.minigame.magic.ui;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Screen manager: one open {@link HudScreen} per player, input routing, freezing and cleanup.
 * Call {@link #init} once from your ModInitializer, then route packets here from {@link HudScreenInputMixin}.
 *
 * Input convention (change in {@link #click}/{@link #input} if your game needs another):
 * rotation = pointer, left click / Space = select, right click = back, WASD = move focus between targets.
 */
public final class HudScreens {
    private static final Map<UUID, HudScreen> OPEN = new HashMap<>();
    private static Identifier freezeId;
    private static HudStyle style;
    private static String pointerIcon = "cursor";

    private HudScreens() { }

    /** @param freezeKey unique modifier id, e.g. {@code Identifier.fromNamespaceAndPath("mygame", "hud_screen")} */
    public static void init(HudStyle hudStyle, Identifier freezeKey, String pointerIconName) {
        style = hudStyle; freezeId = freezeKey; pointerIcon = pointerIconName;
        ServerTickEvents.END_SERVER_TICK.register(HudScreens::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> close(h.getPlayer()));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, a, b) -> close(p));
        ServerLivingEntityEvents.AFTER_DEATH.register((e, s) -> { if (e instanceof ServerPlayer p) close(p); });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var s : List.copyOf(OPEN.values())) if (s.level.getServer() == server) retire(s);
        });
    }

    public static boolean active(ServerPlayer p) { return current(p) != null; }

    /** The style given to {@link #init}, for other HUD painters of the same project. */
    public static HudStyle style() { return style; }

    public static HudScreen current(ServerPlayer p) {
        var s = OPEN.get(p.getUUID());
        // The connection check rejects a stale screen of a previous connection.
        return s != null && s.player == p && s.connection == p.connection ? s : null;
    }

    // ---- open / close -------------------------------------------------------------------------------------------

    /** Generic gate; null = may open. Add game rules (activity running, etc.) in {@link HudScreen#blockedReason}. */
    static String blocked(ServerPlayer p) {
        if (!p.level().getServer().isSameThread() || !p.isAlive() || p.isRemoved() || p.hasDisconnected() || p.isSpectator())
            return "지금은 열 수 없습니다.";
        if (p.isSleeping() || p.isPassenger() || p.getCamera() != p || p.containerMenu != p.inventoryMenu)
            return "현재 동작을 마친 뒤 여세요.";
        return null;
    }

    /** @return true when {@code screen} is now open for its player. */
    public static boolean open(ServerPlayer p, HudScreen screen) {
        if (screen.player != p) throw new IllegalArgumentException("screen belongs to another player");
        String reason = blocked(p);
        if (reason == null) reason = screen.blockedReason();
        if (reason != null) { p.sendOverlayMessage(Component.literal(reason)); return false; }
        var old = OPEN.get(p.getUUID());
        if (old != null) retire(old);
        p.stopUsingItem(); p.setSprinting(false); p.setShiftKeyDown(false); p.setLastClientInput(Input.EMPTY);
        p.setDeltaMovement(new Vec3(0, Math.min(0, p.getDeltaMovement().y), 0));
        freeze(p, Attributes.MOVEMENT_SPEED); freeze(p, Attributes.JUMP_STRENGTH);
        OPEN.put(p.getUUID(), screen);
        p.inventoryMenu.broadcastFullState();
        screen.onOpen();
        render(screen);
        return true;
    }

    public static void close(ServerPlayer p) { var s = current(p); if (s != null) retire(s); }

    private static void retire(HudScreen s) {
        if (!OPEN.remove(s.player.getUUID(), s)) return; // already retired
        HudCanvas.clear(s.player, s.prefix);
        for (var type : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            var attr = s.player.getAttribute(type); if (attr != null) attr.removeModifier(freezeId);
        }
        s.player.setLastClientInput(Input.EMPTY);
        if (!s.player.hasDisconnected()) s.player.inventoryMenu.broadcastFullState();
        s.onClose();
    }

    private static void freeze(ServerPlayer p, Holder<Attribute> type) {
        var attr = p.getAttribute(type);
        if (attr != null) {
            attr.removeModifier(freezeId);
            attr.addTransientModifier(new AttributeModifier(freezeId, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    // ---- rendering ----------------------------------------------------------------------------------------------

    static void render(HudScreen s) { render(s, false); }

    private static void render(HudScreen s, boolean again) {
        var canvas = new HudCanvas(s.player, s.prefix, style);
        var f = new HudScreen.Frame(s, canvas);
        s.draw(f);
        f.message();
        canvas.pointer("cursor", pointerIcon, s.controls.x(), s.controls.y(), 32, 152, s.controls.yaw(), s.controls.pitch());
        canvas.finish();
        s.targets = List.copyOf(f.targets);
        // The new frame may have moved a target under the pointer: redraw once with the corrected focus.
        if (hover(s) && !again) render(s, true);
    }

    /** Only the pointer moved: refresh it without rebuilding the frame (never call finish() here). */
    private static void cursor(HudScreen s) {
        new HudCanvas(s.player, s.prefix, style)
                .pointer("cursor", pointerIcon, s.controls.x(), s.controls.y(), 32, 152, s.controls.yaw(), s.controls.pitch());
    }

    /** Focus the topmost target under the pointer. @return true when the focus changed. */
    private static boolean hover(HudScreen s) {
        String before = s.focus;
        s.focus = "";
        for (int i = s.targets.size() - 1; i >= 0; i--) {
            var t = s.targets.get(i);
            if (t.box().contains(s.controls.x(), s.controls.y())) { s.focus = t.key(); break; }
        }
        return !s.focus.equals(before);
    }

    // ---- input (call from the mixin) ------------------------------------------------------------------------------

    /** @return true when the packet belongs to an open screen and must be cancelled. */
    public static boolean move(ServerPlayer p, ServerboundMovePlayerPacket packet) {
        var s = current(p); if (s == null) return false;
        if (packet.hasRotation()) {
            float yaw = packet.getYRot(p.getYRot()), pitch = packet.getXRot(p.getXRot());
            if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
                p.setYRot(yaw); p.setYHeadRot(yaw); p.setXRot(Math.clamp(pitch, -90, 90));
                float lastYaw = s.controls.yaw(), lastPitch = s.controls.pitch();
                if (s.controls.rotate(yaw, pitch)) { s.lastActive = s.now(); if (hover(s)) render(s); else cursor(s); }
                else if (lastYaw != s.controls.yaw() || lastPitch != s.controls.pitch()) cursor(s);
            }
        }
        if (packet.hasPosition()) {
            double x = packet.getX(s.anchor.x), y = packet.getY(p.getY()), z = packet.getZ(s.anchor.z);
            double dx = x - s.anchor.x, dz = z - s.anchor.z;
            if (!Double.isFinite(x + y + z) || dx * dx + dz * dz > .0001)
                pin(p, s.anchor.x, Double.isFinite(y) ? y : p.getY(), s.anchor.z);
            else { p.absSnapTo(s.anchor.x, y, s.anchor.z); p.setOnGround(packet.isOnGround()); }
            if (Double.isFinite(y)) s.anchor = new Vec3(s.anchor.x, y, s.anchor.z);
        }
        return true;
    }

    /** Correct a position claim without touching the view (the rotation is the pointer, so it stays relative 0). */
    private static void pin(ServerPlayer p, double x, double y, double z) {
        p.connection.teleport(new PositionMoveRotation(new Vec3(x, y, z), Vec3.ZERO, 0, 0),
                Set.of(Relative.Y_ROT, Relative.X_ROT));
    }

    /** Player input: Space selects, WASD moves the focus between targets (with key repeat). */
    public static boolean input(ServerPlayer p, Input next) {
        var s = current(p); if (s == null) return false;
        Input old = s.input; s.input = next; s.lastActive = s.now();
        if (next.jump() && !old.jump()) click(p, false);
        if (!next.equals(old)) { s.repeatAt = s.now() + 7; navigate(s); }
        return true;
    }

    /** Left click / Space activates the focused target; right click goes back. */
    public static boolean click(ServerPlayer p, boolean back) {
        var s = current(p); if (s == null) return false;
        int now = s.now(); if (now - s.lastClick < 3) return true; // the same click arrives as several packets
        s.lastClick = now; s.lastActive = now;
        if (back) { s.onBack(); if (current(p) == s) render(s); return true; }
        hover(s); // re-evaluate with the latest pointer
        for (var t : s.targets) if (t.key().equals(s.focus)) {
            sound(p, SoundEvents.UI_BUTTON_CLICK.value(), .3f, 1.4f);
            t.action().accept(s);
            if (current(p) == s) render(s); // the action may have closed or replaced the screen
            return true;
        }
        return true;
    }

    /** A hotbar number key (the slot-change packet); the held slot itself is restored by the mixin. */
    public static boolean hotbar(ServerPlayer p, int slot) {
        var s = current(p); if (s == null) return false;
        s.lastActive = s.now();
        hover(s);
        s.onHotbar(slot);
        if (current(p) == s) render(s);
        return true;
    }

    /** QA/test: activate the target registered under {@code key} in the last frame, as a click on it would. */
    public static boolean qaClick(ServerPlayer p, String key) {
        var s = current(p); if (s == null) return false;
        for (var t : s.targets) if (t.key().equals(key)) {
            s.controls.point(t.box().x(), t.box().y()); hover(s);
            t.action().accept(s);
            if (current(p) == s) render(s);
            return true;
        }
        return false;
    }

    /** QA/test: keys of the clickable regions of the last frame. */
    public static List<String> qaTargets(ServerPlayer p) {
        var s = current(p); return s == null ? List.of() : s.targets.stream().map(HudScreen.Target::key).toList();
    }

    /** QA/test: park the pointer at canvas coordinates and hover what is under it. */
    public static boolean qaPoint(ServerPlayer p, float x, float y) {
        var s = current(p); if (s == null) return false;
        s.controls.point(x, y); hover(s); render(s); return true;
    }

    /** Directional nearest-neighbour focus move between registered targets (dominant axis wins). */
    private static void navigate(HudScreen s) {
        int dx = (s.input.right() ? 1 : 0) - (s.input.left() ? 1 : 0);
        int dy = (s.input.backward() ? 1 : 0) - (s.input.forward() ? 1 : 0);
        if (dx == 0 && dy == 0 || s.targets.isEmpty()) return;
        HudScreen.Target origin = s.targets.stream().filter(t -> t.key().equals(s.focus)).findFirst().orElse(null);
        HudScreen.Target best = origin == null ? s.targets.getFirst() : origin;
        if (origin != null) {
            boolean horizontal = Math.abs(dx) >= Math.abs(dy);
            int direction = Integer.signum(horizontal ? dx : dy);
            double score = Double.POSITIVE_INFINITY;
            for (var t : s.targets) {
                if (t == origin) continue;
                double forward = (horizontal ? t.box().x() - origin.box().x() : t.box().y() - origin.box().y()) * direction;
                if (forward <= 0) continue;
                double side = horizontal ? t.box().y() - origin.box().y() : t.box().x() - origin.box().x();
                double d = forward * forward + 8 * side * side;
                if (d < score) { score = d; best = t; }
            }
        }
        s.controls.point(best.box().x(), best.box().y()); // keep pointer and focus on the same target
        hover(s); render(s);
    }

    static void sound(ServerPlayer p, SoundEvent event, float volume, float pitch) {
        if (p.hasDisconnected()) return;
        p.connection.send(new ClientboundSoundPacket(Holder.direct(event), SoundSource.MASTER,
                p.getX(), p.getY(), p.getZ(), volume, pitch, p.getRandom().nextLong()));
    }

    // ---- tick ---------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (var s : List.copyOf(OPEN.values())) {
            if (s.level.getServer() != server) continue;
            var p = s.player;
            double dx = p.getX() - s.anchor.x, dz = p.getZ() - s.anchor.z;
            if (p.hasDisconnected() || !p.isAlive() || p.isRemoved() || p.isSpectator() || p.level() != s.level
                    || p.isPassenger() || p.isSleeping() || p.getCamera() != p || !s.stillValid()
                    || dx * dx + dz * dz > .25 || s.now() - s.lastActive > s.idleLimitTicks()) { retire(s); continue; }
            var v = p.getDeltaMovement(); p.setDeltaMovement(0, v.y, 0);
            // Held direction key: repeat the focus move.
            if ((s.input.forward() || s.input.backward() || s.input.left() || s.input.right()) && s.now() >= s.repeatAt) {
                s.repeatAt = s.now() + 4; navigate(s);
            }
            int every = s.refreshInterval();
            if (every > 0 && s.now() % every == 0 || s.messageExpired()) render(s);
        }
    }
}
