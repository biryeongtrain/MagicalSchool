package kim.biryeong.minigame.pvp;

import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.instance.InstanceManager;
import kim.biryeong.minigame.instance.ReturnPoint;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.input.Loadout;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The PvP prototype. {@code /pvp join} takes the player to the lobby ({@link PvpLobby}); its portal (or
 * {@code /pvp play}) puts them into the one running match, opening it if needed. {@code /pvp leave} goes one step
 * back: from the match to the lobby, from the lobby home; {@code /pvp quit} goes straight home. Players may join
 * and leave at any time; the match closes when the last player leaves, the lobby stays until the server stops.
 * Owns the instance managers of the match and the lobby and the return records of their players.
 */
public final class PvpGame {
    public static final String GAME = "pvp";
    private static final InstanceManager MANAGER = new InstanceManager(MagicalSchoolMagic.NAMESPACE, GAME, 2);
    private static final InstanceManager LOBBY_MANAGER = new InstanceManager(MagicalSchoolMagic.NAMESPACE, GAME + "_lobby", 1);
    private static final ReturnPoint RETURNS = ReturnPoint.of(MagicalSchoolMagic.id("pvp_return"),
            key -> MANAGER.isGameLevel(key) || LOBBY_MANAGER.isGameLevel(key));
    /** Players who just logged in; checked on the next tick, once they are placed in a level. */
    private static final Deque<ServerPlayer> ARRIVALS = new ArrayDeque<>();
    private static @Nullable PvpMatch match;
    private static final List<PvpMatch> CLOSING = new java.util.ArrayList<>();
    private static @Nullable PvpLobby lobby;
    private static boolean stopping;
    /** Logged-in players waiting for the lobby map to finish loading, with the tick they give up at. */
    private static final Map<ServerPlayer, Integer> TO_LOBBY = new java.util.LinkedHashMap<>();
    /** How long a login waits for the lobby map (it loads asynchronously at server start). */
    private static final int LOBBY_WAIT_TICKS = 20 * 30;
    /**
     * Send everyone to the PvP lobby when they log in. Off by default since the magic school hub
     * ({@code kim.biryeong.minigame.exam.ExamGame}) became the login destination; {@code -Dmagicalschool.pvpAutoLobby=true}
     * turns it back on. Always off under the GameTest server.
     */
    private static boolean autoLobby = System.getProperty("fabric-api.gametest") == null
            && "true".equalsIgnoreCase(System.getProperty("magicalschool.pvpAutoLobby"));

    private PvpGame() {
    }

    public static ReturnPoint returns() {
        return RETURNS;
    }

    public static InstanceManager manager() {
        return MANAGER;
    }

    public static @Nullable PvpMatch match() {
        return match;
    }

    public static @Nullable PvpLobby lobby() {
        return lobby;
    }

    public static InstanceManager lobbyManager() {
        return LOBBY_MANAGER;
    }

    public static boolean autoLobby() {
        return autoLobby;
    }

    /** Turns sending players to the lobby on login on or off (tests). */
    public static void setAutoLobby(boolean enabled) {
        autoLobby = enabled;
        if (!enabled) {
            TO_LOBBY.clear();
        }
    }

    /** True while the server is shutting down: leaving players go home, not to the lobby. */
    static boolean stopping() {
        return stopping;
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            stopping = false;
            PvpMaps.load(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(PvpGame::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            MANAGER.forget();
            LOBBY_MANAGER.forget();
            match = null;
            lobby = null;
            CLOSING.clear();
            ARRIVALS.clear();
            TO_LOBBY.clear();
            PvpMaps.unload();
        });
        ServerTickEvents.END_SERVER_TICK.register(PvpGame::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ARRIVALS.add(handler.getPlayer()));

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            PvpLobby here = lobbyOf(entity);
            if (here != null) {
                return here.allowDamage(entity);
            }
            var found = find(entity);
            return found == null || found.match().allowDamage(found.member(), source);
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            PvpLobby here = lobbyOf(entity);
            if (here != null) {
                here.damaged(entity, source, taken);
                return;
            }
            var found = find(entity);
            if (found != null) {
                found.match().damaged(found.member(), source, taken);
            }
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            PvpLobby here = lobbyOf(entity);
            if (here != null) {
                return here.allowDeath(entity);
            }
            var found = find(entity);
            return found == null || found.match().allowDeath(found.member(), source);
        });
        // The arena is not to be changed: adventure mode already stops most of it, this covers the rest.
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !inArena(player));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> inArena(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (player instanceof ServerPlayer serverPlayer && PvpKit.isBook(player.getItemInHand(hand))) {
                if (find(serverPlayer) != null || lobby != null && lobby.isMember(serverPlayer)) {
                    SpellBook.show(serverPlayer, false);
                }
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        Loadout.addLock(player -> {
            var found = find(player);
            return found == null ? null : found.match().lockReason(found.member());
        });
        Loadout.listen((player, before, after) -> {
            var found = find(player);
            if (found != null) {
                found.match().loadoutChanged(found.member(), before, after);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("pvp")
                        .executes(PvpGame::status)
                        .then(Commands.literal("join").executes(context -> join(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("play").executes(context -> play(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("lobby").executes(context -> backToLobby(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("leave").executes(context -> leave(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("quit").executes(context -> quit(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("status").executes(PvpGame::status))
                        .then(Commands.literal("stop").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(context -> {
                                    if (match == null) {
                                        context.getSource().sendFailure(Component.literal("진행 중인 경기가 없습니다."));
                                        return 0;
                                    }
                                    match.stop("관리자가 경기를 끝냈습니다.");
                                    return 1;
                                }))));
        MinigameTemplate.LOGGER.info("PvP prototype ready: /pvp join (/대기실)");
    }

    // ---- join / leave -----------------------------------------------------------------------------------------

    /**
     * Takes the player to the lobby, opening it if needed. Without a lobby map (it failed to load) the player
     * goes straight into the match instead.
     * @return 1 when the player is in or on the way into the lobby or the match
     */
    public static int join(ServerPlayer player) {
        if (lobby != null && (lobby.isMember(player) || lobby.isPending(player))) {
            player.sendSystemMessage(Component.literal("이미 대기실에 있습니다. 북쪽 포털이나 /참가 로 경기에 참가하세요.").withColor(0xA7AFB8));
            return 0;
        }
        if (match != null && (match.isMember(player) || match.isPending(player))) {
            player.sendSystemMessage(Component.literal("이미 경기에 참가 중입니다. 대기실로 가려면 /나가기").withColor(0xA7AFB8));
            return 0;
        }
        if (PvpMaps.lobbyFailed()) {
            return joinMatch(player);
        }
        String refused = refusal(player, PvpMaps.lobbyNotReady());
        if (refused != null) {
            player.sendSystemMessage(Component.literal(refused).withColor(0xFF7A6E));
            return 0;
        }
        if (RETURNS.has(player) && !RETURNS.restore(player)) {
            player.sendSystemMessage(Component.literal("이전 경기에서 돌아오지 못한 기록이 있어 참가할 수 없습니다.").withColor(0xFF7A6E));
            return 0;
        }
        PvpLobby target = openLobby(player.level().getServer());
        if (target == null) {
            player.sendSystemMessage(Component.literal("대기실을 정리하는 중입니다. 잠시 후 다시 시도하세요.").withColor(0xFF7A6E));
            return 0;
        }
        target.queue(player);
        return 1;
    }

    private static @Nullable PvpLobby openLobby(MinecraftServer server) {
        if (lobby == null) {
            PvpLobbyMap map = PvpMaps.lobby();
            if (map == null) {
                return null;
            }
            lobby = PvpLobby.open(server, LOBBY_MANAGER, map).orElse(null);
        }
        return lobby != null && !lobby.closed() ? lobby : null;
    }

    /** From the lobby into the match (the portal and {@code /pvp play}). */
    public static int play(ServerPlayer player) {
        if (lobby == null || !lobby.isMember(player)) {
            if (match != null && match.isMember(player)) {
                player.sendSystemMessage(Component.literal("이미 경기에 참가 중입니다.").withColor(0xA7AFB8));
                return 0;
            }
            player.sendSystemMessage(Component.literal("먼저 /대기실 로 대기실에 들어가세요.").withColor(0xA7AFB8));
            return 0;
        }
        if (match != null && match.isPending(player)) {
            return 1;
        }
        String refused = PvpMaps.notReady();
        if (refused == null && player.getSkillManager().isCasting()) {
            refused = "시전을 마친 뒤 참가하세요.";
        }
        if (refused == null && !player.isAlive()) {
            refused = "살아 있을 때 참가할 수 있습니다.";
        }
        if (refused != null) {
            player.sendSystemMessage(Component.literal(refused).withColor(0xFF7A6E));
            return 0;
        }
        return enterMatch(player, true);
    }

    /**
     * Straight into the match, without the lobby: leaving it sends the player home. Used when there is no lobby
     * map, and by tests.
     */
    public static int joinMatch(ServerPlayer player) {
        if (match != null && (match.isMember(player) || match.isPending(player))) {
            player.sendSystemMessage(Component.literal("이미 경기에 참가 중입니다. 나가려면 /나가기").withColor(0xA7AFB8));
            return 0;
        }
        String refused = refusal(player, PvpMaps.notReady());
        if (refused != null) {
            player.sendSystemMessage(Component.literal(refused).withColor(0xFF7A6E));
            return 0;
        }
        if (RETURNS.has(player) && !RETURNS.restore(player)) {
            player.sendSystemMessage(Component.literal("이전 경기에서 돌아오지 못한 기록이 있어 참가할 수 없습니다.").withColor(0xFF7A6E));
            return 0;
        }
        return enterMatch(player, false);
    }

    private static int enterMatch(ServerPlayer player, boolean fromLobby) {
        if (match == null) {
            var opened = PvpMatch.open(player.level().getServer(), MANAGER, PvpMaps.arena());
            if (opened.isEmpty()) {
                player.sendSystemMessage(Component.literal("이전 경기를 정리하는 중입니다. 잠시 후 다시 시도하세요.").withColor(0xFF7A6E));
                return 0;
            }
            match = opened.get();
        }
        match.queue(player, fromLobby);
        return 1;
    }

    /**
     * Brings a player who just left the match back to the lobby.
     * @return false when there is no open lobby (the caller sends them home instead)
     */
    static boolean toLobby(ServerPlayer player, boolean welcome) {
        if (stopping || lobby == null || !lobby.ready() || player.hasDisconnected()) {
            return false;
        }
        return lobby.enter(player, welcome);
    }

    /** One step back: from the match to the lobby, from the lobby home. */
    public static int leave(ServerPlayer player) {
        if (match != null && (match.isMember(player) || match.isPending(player))) {
            if (match.isPending(player)) {
                match.leave(player, "");
                player.sendSystemMessage(Component.literal("경기 참가를 취소했습니다.").withColor(0xA7AFB8));
            } else {
                match.leave(player, "경기에서 나왔습니다.");
            }
            return 1;
        }
        if (lobby != null && (lobby.isMember(player) || lobby.isPending(player))) {
            lobby.forget(player);
            if (RETURNS.restore(player)) {
                player.sendSystemMessage(Component.literal("대기실에서 나와 원래 위치로 돌아왔습니다.").withColor(0xA7AFB8));
            } else {
                player.sendSystemMessage(Component.literal("원래 위치로 돌아가지 못했습니다. 다시 접속하면 돌아갑니다.").withColor(0xFF7A6E));
            }
            return 1;
        }
        player.sendSystemMessage(Component.literal("참가 중인 경기나 대기실이 없습니다.").withColor(0xA7AFB8));
        return 0;
    }

    /** From the match to the lobby ({@code /pvp lobby}). */
    public static int backToLobby(ServerPlayer player) {
        if (match == null || !match.isMember(player)) {
            player.sendSystemMessage(Component.literal("경기에 참가 중일 때만 쓸 수 있습니다.").withColor(0xA7AFB8));
            return 0;
        }
        if (lobby == null || !lobby.ready()) {
            player.sendSystemMessage(Component.literal("열려 있는 대기실이 없습니다. /나가기 로 나가세요.").withColor(0xFF7A6E));
            return 0;
        }
        match.leave(player, "", true);
        if (!lobby.enter(player, false)) {
            return 0;
        }
        player.sendSystemMessage(Component.literal("대기실로 돌아왔습니다.").withColor(0xA7AFB8));
        return 1;
    }

    /** Straight home from the match or the lobby. */
    public static int quit(ServerPlayer player) {
        boolean any = false;
        if (match != null && (match.isMember(player) || match.isPending(player))) {
            match.leave(player, "경기에서 나왔습니다.", true);
            any = true;
        }
        if (lobby != null && (lobby.isMember(player) || lobby.isPending(player))) {
            lobby.forget(player);
            RETURNS.restore(player);
            any = true;
        }
        if (!any) {
            player.sendSystemMessage(Component.literal("참가 중인 경기나 대기실이 없습니다.").withColor(0xA7AFB8));
            return 0;
        }
        player.sendSystemMessage(Component.literal("원래 위치로 돌아왔습니다.").withColor(0xA7AFB8));
        return 1;
    }

    /** A player in a game level who does not belong there: home if they have a record, else the world spawn. */
    static void sendHome(ServerPlayer player) {
        player.setCamera(player);
        if (RETURNS.has(player)) {
            RETURNS.restore(player);
            return;
        }
        var server = player.level().getServer();
        var overworld = server.overworld();
        var spawn = overworld.getRespawnData().pos();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        var mode = player.gameMode.getGameModeForPlayer();
        if (mode == net.minecraft.world.level.GameType.SPECTATOR || mode == net.minecraft.world.level.GameType.ADVENTURE) {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        }
    }

    /** One line about the match for the lobby's portal label and HUD. */
    public static String matchSummary() {
        if (match == null) {
            return "열린 경기 없음 · 포털로 들어가면 새 경기가 열립니다";
        }
        PvpMatch current = match;
        int players = current.memberCount();
        return switch (current.phase()) {
            case PREPARING -> "경기장 준비 중";
            case WAITING -> "상대를 기다리는 중 · " + PvpTeam.RED.title + " " + current.count(PvpTeam.RED) + "명 / "
                    + PvpTeam.BLUE.title + " " + current.count(PvpTeam.BLUE) + "명";
            case PLAYING -> "진행 중 " + PvpRules.clock(current.ticksLeft()) + " · " + PvpTeam.RED.title + " "
                    + current.score(PvpTeam.RED) + " : " + current.score(PvpTeam.BLUE) + " " + PvpTeam.BLUE.title + " · " + players + "명";
            case ROUND_END -> "라운드 " + current.round() + " 종료 · 곧 다음 라운드";
            case CLOSING -> "경기 정리 중";
        };
    }

    private static @Nullable String refusal(ServerPlayer player, @Nullable String mapNotReady) {
        if (mapNotReady != null) {
            return mapNotReady;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return "살아 있고 관전 모드가 아닐 때 참가할 수 있습니다.";
        }
        if (player.isPassenger() || player.isSleeping()) {
            return "탈것에서 내리거나 일어난 뒤 참가하세요.";
        }
        if (player.getSkillManager().isCasting()) {
            return "시전을 마친 뒤 참가하세요.";
        }
        if (MANAGER.isGameLevel(player.level().dimension()) || LOBBY_MANAGER.isGameLevel(player.level().dimension())) {
            return "다른 경기 월드에 있습니다.";
        }
        return null;
    }

    // ---- lookups ----------------------------------------------------------------------------------------------

    record Found(PvpMatch match, PvpMatch.Member member) {
    }

    private static @Nullable Found find(Object entity) {
        if (match == null || !(entity instanceof ServerPlayer player)) {
            return null;
        }
        PvpMatch.Member member = match.member(player);
        return member == null ? null : new Found(match, member);
    }

    /** The lobby whose level this entity is in, if any. */
    private static @Nullable PvpLobby lobbyOf(Object entity) {
        return lobby != null && entity instanceof net.minecraft.world.entity.Entity e && lobby.ready() && e.level() == lobby.level()
                ? lobby : null;
    }

    /** The match this player plays in, if any. */
    public static @Nullable PvpMatch matchOf(ServerPlayer player) {
        Found found = find(player);
        return found == null ? null : found.match();
    }

    private static boolean inArena(Player player) {
        return player instanceof ServerPlayer serverPlayer && (MANAGER.byLevel(serverPlayer.level()).isPresent()
                || LOBBY_MANAGER.byLevel(serverPlayer.level()).isPresent()) && !serverPlayer.isCreative();
    }

    // ---- tick and lifecycle -----------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (PvpMatch closing : List.copyOf(CLOSING)) {
            run(closing);
            if (closing.closed()) {
                CLOSING.remove(closing);
            }
        }
        if (match != null) {
            run(match);
            if (match.phase() == PvpMatch.Phase.CLOSING) {
                CLOSING.add(match);
                match = null;
            }
        }
        if (lobby != null) {
            try {
                lobby.tick();
            } catch (RuntimeException e) {
                MinigameTemplate.LOGGER.error("PvP lobby {} failed", lobby.instance().id(), e);
                lobby.stop();
            }
            if (lobby.closed() && LOBBY_MANAGER.close(lobby.instance())) {
                lobby = null;
            }
        }
        // Safety net: anyone with a return record who is not playing goes home (crash, restart, kicked out).
        for (int i = ARRIVALS.size(); i > 0; i--) {
            ServerPlayer player = ARRIVALS.poll();
            if (player.hasDisconnected()) {
                continue;
            }
            if (player.level().getEntity(player.getUUID()) != player) {
                ARRIVALS.add(player);
                continue;
            }
            boolean playing = match != null && (match.isMember(player) || match.isPending(player))
                    || lobby != null && (lobby.isMember(player) || lobby.isPending(player));
            if (!playing && RETURNS.has(player)) {
                RETURNS.restore(player);
                player.sendSystemMessage(Component.literal("끝난 경기에서 원래 위치로 돌려보냈습니다.").withColor(0xA7AFB8));
            }
            if (!playing && autoLobby) {
                sendToLobbySoon(player);
            }
        }
        sendArrivalsToLobby(server);
    }

    /** Takes the player to the lobby on a coming tick, waiting for the lobby map if it is still loading. */
    public static void sendToLobbySoon(ServerPlayer player) {
        if (!stopping) {
            TO_LOBBY.put(player, player.level().getServer().getTickCount() + LOBBY_WAIT_TICKS);
        }
    }

    /**
     * Logins go straight to the lobby. A player who cannot go right now (lobby map still loading, lobby being
     * reopened, dead on the respawn screen, riding, casting) waits here until they can or the wait runs out;
     * nobody is ever sent into the match without walking through the portal.
     */
    private static void sendArrivalsToLobby(MinecraftServer server) {
        if (TO_LOBBY.isEmpty()) {
            return;
        }
        if (PvpMaps.lobbyFailed()) {
            MinigameTemplate.LOGGER.warn("PvP: lobby map failed to load, {} login(s) stay where they are", TO_LOBBY.size());
            TO_LOBBY.clear();
            return;
        }
        int now = server.getTickCount();
        for (var it = TO_LOBBY.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            ServerPlayer player = entry.getKey();
            if (player.hasDisconnected() || stopping) {
                it.remove();
                continue;
            }
            boolean playing = match != null && (match.isMember(player) || match.isPending(player))
                    || lobby != null && (lobby.isMember(player) || lobby.isPending(player));
            if (playing) {
                // Already got there on their own (/대기실 while waiting).
                it.remove();
                continue;
            }
            if (refusal(player, PvpMaps.lobbyNotReady()) == null && (RETURNS.has(player) ? RETURNS.restore(player) : true)) {
                PvpLobby target = openLobby(server);
                if (target != null) {
                    it.remove();
                    target.queue(player);
                    continue;
                }
            }
            if (now >= entry.getValue()) {
                it.remove();
                player.sendSystemMessage(Component.literal("대기실로 옮기지 못했습니다. /대기실 로 들어가세요.").withColor(0xFF7A6E));
            }
        }
    }

    private static void run(PvpMatch target) {
        try {
            target.tick();
        } catch (RuntimeException e) {
            MinigameTemplate.LOGGER.error("PvP match {} failed in {}", target.instance().id(), target.phase(), e);
            target.stop("오류로 경기를 닫았습니다.");
        }
    }

    private static void stopping(MinecraftServer server) {
        stopping = true;
        if (match != null) {
            match.stop("서버가 종료됩니다.");
            CLOSING.add(match);
            match = null;
        }
        for (PvpMatch closing : List.copyOf(CLOSING)) {
            run(closing);
        }
        if (lobby != null) {
            lobby.stop();
            LOBBY_MANAGER.close(lobby.instance());
        }
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        if (match == null) {
            context.getSource().sendSuccess(() -> Component.literal("진행 중인 경기가 없습니다. /대기실 로 들어가 포털에서 시작합니다.")
                    .withColor(0xA7AFB8), false);
            return 0;
        }
        PvpMatch current = match;
        MutableComponent text = Component.literal("마법 대전 · " + current.arena().name() + " · 라운드 " + current.round())
                .withColor(0xF4D58D);
        text.append(Component.literal("\n" + switch (current.phase()) {
            case PREPARING -> "경기장 준비 중";
            case WAITING -> "상대 팀을 기다리는 중";
            case PLAYING -> "진행 중 · 남은 시간 " + PvpRules.clock(current.ticksLeft());
            case ROUND_END -> "라운드 종료";
            case CLOSING -> "정리 중";
        }).withColor(0xD8D2C4));
        for (PvpTeam team : PvpTeam.values()) {
            text.append(Component.literal("\n" + team.title + " " + current.score(team) + "점  ").withColor(team.color))
                    .append(Component.literal(String.join(", ", current.roster(team))).withColor(0xA7AFB8));
        }
        context.getSource().sendSuccess(() -> text, false);
        return 1;
    }
}
