package kim.biryeong.minigame.magic.input;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.hud.SpellHud;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.spell.SpellInput;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/**
 * Routes the four skill keys to spells while the staff is in the main hand.
 *
 * <ul>
 *   <li>Every client: left click is the punch packet (sent for every left click, on air, blocks and
 *       entities), right click is use item / use on block / use on entity, Q is drop, F is swap-offhand.
 *       While the staff is held these packets only cast; the vanilla action (hitting, breaking, using,
 *       dropping, swapping) is cancelled.</li>
 *   <li>GCB-mod clients also report left click, right click and Q as key edges. Once a client is known
 *       to have GCB, those edges cast and the matching vanilla packets are only swallowed, so one press
 *       never casts twice. GCB has no swap key, so F stays on the vanilla packet for everyone.</li>
 * </ul>
 *
 * <p>State lives per connection: respawning creates a new player object but keeps the connection, and a
 * reconnect must not inherit the previous connection's GCB flag.
 */
public final class SkillInput {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** Set by the GCB bridge: true when the client of this player has spoken the GCB protocol. */
    private static Predicate<ServerPlayer> gcbDetector = _ -> false;

    private SkillInput() {
    }

    private static final class Session {
        final ServerGamePacketListenerImpl connection;
        final PressFilter presses = new PressFilter();
        boolean gcb;

        Session(ServerPlayer player) {
            this.connection = player.connection;
        }
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) -> use(player, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> use(player, hand));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> use(player, hand));
        // Left click casts from the punch packet that always follows; these only stop the vanilla hit.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> swallow(player));
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> swallow(player));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                SESSIONS.put(handler.getPlayer().getUUID(), new Session(handler.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                SESSIONS.computeIfPresent(handler.getPlayer().getUUID(),
                        (id, session) -> session.connection == handler ? null : session));
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> SESSIONS.clear());
    }

    public static void setGcbDetector(Predicate<ServerPlayer> detector) {
        gcbDetector = detector;
    }

    /** True when this player's client reports skill keys through GCB. */
    public static boolean gcbClient(ServerPlayer player) {
        Session session = session(player);
        return session != null && session.gcb;
    }

    /**
     * A vanilla packet for {@code key} arrived. Returns true when the vanilla action must be cancelled,
     * which is whenever the staff is held, whether or not this packet is the one that casts.
     */
    public static boolean vanilla(ServerPlayer player, SkillKey key) {
        if (!Staff.held(player)) {
            return false;
        }
        Session session = session(player);
        if (session == null) {
            return true;
        }
        boolean press = session.presses.vanilla(key, player.level().getServer().getTickCount());
        if (press && InputSource.authority(key, session.gcb) == InputSource.VANILLA && ready(player)) {
            press(player, key, InputSource.VANILLA);
        }
        return true;
    }

    /** A GCB key edge. Called on the server thread by the GCB bridge. */
    public static void gcb(ServerPlayer player, SkillKey key, boolean pressed) {
        Session session = session(player);
        if (session == null) {
            return;
        }
        session.gcb = true;
        if (session.presses.gcb(key, pressed) && Staff.held(player) && ready(player)
                // GCB-mod reports key state without knowing about open screens.
                && player.containerMenu == player.inventoryMenu) {
            press(player, key, InputSource.GCB);
        }
    }

    /** The GCB client spoke for the first time (version, feature or camera report). */
    public static void gcbSeen(ServerPlayer player) {
        Session session = session(player);
        if (session != null) {
            session.gcb = true;
        }
    }

    /** Puts back the item a vanilla client already removed from its own slot when it predicted a drop. */
    public static void restoreDroppedSlot(ServerPlayer player) {
        var menu = player.inventoryMenu;
        var slot = menu.findSlot(player.getInventory(), player.getInventory().getSelectedSlot());
        if (slot.isEmpty()) {
            return;
        }
        player.connection.send(new ClientboundContainerSetSlotPacket(menu.containerId, menu.incrementStateId(),
                slot.getAsInt(), menu.getSlot(slot.getAsInt()).getItem().copy()));
    }

    private static InteractionResult use(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer) || !Staff.held(serverPlayer)) {
            return InteractionResult.PASS;
        }
        // A vanilla client tries the off hand when the main hand passes: keep it from eating or placing.
        if (hand == InteractionHand.MAIN_HAND) {
            vanilla(serverPlayer, SkillKey.SECONDARY);
        }
        return InteractionResult.FAIL;
    }

    private static InteractionResult swallow(Player player) {
        return player instanceof ServerPlayer serverPlayer && Staff.held(serverPlayer)
                ? InteractionResult.FAIL : InteractionResult.PASS;
    }

    private static boolean ready(ServerPlayer player) {
        // An open full-screen menu owns the clicks.
        // An open full-screen menu owns the clicks, and so does a cinematic (its clicks go on with the dialogue).
        return player.isAlive() && !player.isSpectator() && !player.hasDisconnected() && !HudScreens.active(player)
                && !kim.biryeong.minigamelib.MinigameLib.get(player.level().getServer()).cinematics().watching(player);
    }

    private static void press(ServerPlayer player, SkillKey key, InputSource source) {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            MinigameTemplate.LOGGER.info("Skill key {} from {} by {}", key, source, player.getScoreboardName());
        }
        Spell spell = Loadout.get(player, key);
        if (spell == null) {
            if (SpellHud.isShown(player)) {
                SpellHud.emptyKey(player, key);
            } else {
                player.sendOverlayMessage(Component.literal(key.label + " 키에 배치된 스킬이 없습니다 · /마법책")
                        .withColor(0xAAAAAA));
            }
            return;
        }
        SpellInput.cast(player, spell);
    }

    private static Session session(ServerPlayer player) {
        if (player.hasDisconnected()) {
            return null;
        }
        Session session = SESSIONS.compute(player.getUUID(), (id, previous) ->
                previous != null && previous.connection == player.connection ? previous : new Session(player));
        if (!session.gcb && gcbDetector.test(player)) {
            session.gcb = true;
        }
        return session;
    }
}
