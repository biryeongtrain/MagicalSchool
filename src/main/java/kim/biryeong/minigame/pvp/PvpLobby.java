package kim.biryeong.minigame.pvp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.instance.GameInstance;
import kim.biryeong.minigame.instance.InstanceManager;
import kim.biryeong.minigame.instance.TemplateChunkGenerator;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.ui.HudScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;

/**
 * The waiting room of the PvP prototype, "별빛 테라스": one temporary level opened on the first {@code /pvp join}
 * and kept until the server stops. Everyone here is invulnerable and on one scoreboard team, so spells can be
 * tried freely: they pass through other players (and healing reaches them) and only hurt the training dummies,
 * which measure the damage. Walking into the portal joins the match; leaving the match brings the player back
 * here. Server thread only.
 */
public final class PvpLobby {
    /** Ticks between two tries of the portal by the same player, so a refusal is not repeated every tick. */
    static final int PORTAL_RETRY_TICKS = 60;

    private final GameInstance instance;
    private final PvpLobbyMap map;
    private final MinecraftServer server;
    private final Set<ServerPlayer> members = new LinkedHashSet<>();
    private final Set<ServerPlayer> pending = new LinkedHashSet<>();
    private final List<TrainingDummy> dummies = new ArrayList<>();
    private final Map<UUID, Integer> portalTried = new HashMap<>();
    private final Set<UUID> sneaking = new HashSet<>();
    private final AABB range;
    private @Nullable LobbyDecor decor;
    private @Nullable PlayerTeam team;
    private boolean ready;
    private boolean closed;

    private PvpLobby(GameInstance instance, PvpLobbyMap map, MinecraftServer server) {
        this.instance = instance;
        this.map = map;
        this.server = server;
        AABB area = null;
        for (PvpLobbyMap.Dummy dummy : map.dummies()) {
            AABB at = new AABB(dummy.pos(), dummy.pos());
            area = area == null ? at : area.minmax(at);
        }
        this.range = area == null ? new AABB(Vec3.ZERO, Vec3.ZERO)
                : area.minmax(new AABB(map.rangeLabel(), map.rangeLabel())).inflate(3, 4, 4);
    }

    static Optional<PvpLobby> open(MinecraftServer server, InstanceManager manager, PvpLobbyMap map) {
        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                .setGenerator(new TemplateChunkGenerator(server, map.template()))
                .setMirrorOverworldGameRules(false)
                .setMirrorOverworldDifficulty(false)
                .setMirrorOverworldClocks(false)
                .setDifficulty(Difficulty.NORMAL)
                // Dusk: the sky turns purple and the lanterns and spell sprites stand out.
                .setGameRule(GameRules.PVP, false)
                .setGameRule(GameRules.SPAWN_MOBS, false)
                .setGameRule(GameRules.SPAWN_MONSTERS, false)
                .setGameRule(GameRules.FALL_DAMAGE, false)
                .setGameRule(GameRules.KEEP_INVENTORY, true)
                .setGameRule(GameRules.IMMEDIATE_RESPAWN, true)
                .setGameRule(GameRules.MOB_GRIEFING, false)
                .setGameRule(GameRules.BLOCK_DROPS, false)
                .setGameRule(GameRules.ENTITY_DROPS, false);
        return manager.open(server, config, map.bounds(), 30 * 20).map(instance -> {
            PvpLobby lobby = new PvpLobby(instance, map, server);
            instance.own(lobby::cleanUp);
            return lobby;
        });
    }

    // ---- queries ----------------------------------------------------------------------------------------------

    public ServerLevel level() {
        return instance.level();
    }

    public GameInstance instance() {
        return instance;
    }

    public PvpLobbyMap map() {
        return map;
    }

    public boolean ready() {
        return ready && !closed;
    }

    public boolean closed() {
        return closed;
    }

    public boolean isMember(ServerPlayer player) {
        return members.contains(player);
    }

    public boolean isPending(ServerPlayer player) {
        return pending.contains(player);
    }

    public int memberCount() {
        return members.size();
    }

    public List<TrainingDummy> dummies() {
        return List.copyOf(dummies);
    }

    @Nullable TrainingDummy dummy(Entity entity) {
        for (TrainingDummy dummy : dummies) {
            if (dummy.is(entity)) {
                return dummy;
            }
        }
        return null;
    }

    int now() {
        return server.getTickCount();
    }

    // ---- entering and leaving ---------------------------------------------------------------------------------

    /** Brings the player in now if the lobby is ready, otherwise as soon as it is. */
    void queue(ServerPlayer player) {
        if (!ready) {
            pending.add(player);
            player.sendSystemMessage(Component.literal("대기실을 준비하는 중입니다…").withColor(LobbyDecor.MUTED));
        } else {
            enter(player, true);
        }
    }

    /** Puts the player on a spawn point with the kit. {@code welcome} shows the title, for a fresh arrival. */
    boolean enter(ServerPlayer player, boolean welcome) {
        if (closed || player.hasDisconnected()) {
            return false;
        }
        pending.remove(player);
        PvpGame.returns().save(player);
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.stopRiding();
        player.closeContainer();
        player.setCamera(player);
        player.getSkillManager().terminateCasting();
        Statuses.clear(player);
        player.removeAllEffects();
        PvpKit.give(player);
        if (!toSpawn(player)) {
            PvpGame.returns().restore(player);
            player.sendSystemMessage(Component.literal("대기실로 이동하지 못했습니다.").withColor(0xFF7A6E));
            return false;
        }
        members.add(player);
        if (team != null) {
            server.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        if (welcome) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(map.name()).withColor(LobbyDecor.GOLD)));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("마법 대전 대기실").withColor(LobbyDecor.IVORY)));
            player.sendSystemMessage(Component.empty()
                    .append(Component.literal("[대기실] ").withColor(LobbyDecor.GOLD))
                    .append(Component.literal("여기서는 무적입니다. 지팡이로 주문을 시험하고, 동쪽 훈련장의 허수아비로 피해량을 재 보세요. "
                            + "북쪽 포털로 들어가면 경기에 참가합니다.").withColor(LobbyDecor.IVORY)));
        }
        PvpMatch.sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        return true;
    }

    private boolean toSpawn(ServerPlayer player) {
        // The spawn with the fewest players around it, so a crowd spreads out.
        PvpArena.Spawn best = map.spawns().getFirst();
        int fewest = Integer.MAX_VALUE;
        for (PvpArena.Spawn spawn : map.spawns()) {
            int near = 0;
            for (ServerPlayer other : members) {
                if (other != player && other.level() == level() && other.position().distanceToSqr(spawn.pos()) < 4) {
                    near++;
                }
            }
            if (near < fewest) {
                fewest = near;
                best = spawn;
            }
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        Vec3 at = best.pos();
        if (!player.teleportTo(level(), at.x, at.y, at.z, Set.of(), best.yaw(), 0, true)) {
            return false;
        }
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        return true;
    }

    /** Drops the player from the lobby's lists, the HUD and the team; where they go is up to the caller. */
    void forget(ServerPlayer player) {
        pending.remove(player);
        if (!members.remove(player)) {
            return;
        }
        portalTried.remove(player.getUUID());
        sneaking.remove(player.getUUID());
        LobbyHud.clear(player);
        if (team != null && team.getPlayers().contains(player.getScoreboardName())) {
            server.getScoreboard().removePlayerFromTeam(player.getScoreboardName(), team);
        }
    }

    /** Sends everyone home and deletes the level (server stopping). */
    void stop() {
        if (closed) {
            return;
        }
        closed = true;
        instance.drain();
        pending.clear();
        for (ServerPlayer player : List.copyOf(members)) {
            forget(player);
            PvpGame.returns().restore(player);
        }
    }

    // ---- tick -------------------------------------------------------------------------------------------------

    void tick() {
        if (closed) {
            for (ServerPlayer player : List.copyOf(level().players())) {
                PvpGame.sendHome(player);
            }
            return;
        }
        if (!ready) {
            prepare();
            return;
        }
        int now = now();
        PvpMatch match = PvpGame.match();
        for (ServerPlayer player : List.copyOf(members)) {
            boolean playing = match != null && (match.isMember(player) || match.isPending(player));
            if (player.hasDisconnected() || player.isRemoved()) {
                // Offline: the return record stays and brings them home on their next login.
                forget(player);
            } else if (player.level() != level()) {
                forget(player);
                if (!playing) {
                    PvpGame.returns().restore(player);
                    player.sendSystemMessage(Component.literal("대기실을 벗어나 원래 위치로 돌아왔습니다.").withColor(LobbyDecor.MUTED));
                }
            }
        }
        for (ServerPlayer player : List.copyOf(level().players())) {
            if (!members.contains(player)) {
                PvpGame.sendHome(player);
            }
        }
        for (ServerPlayer player : List.copyOf(members)) {
            tickMember(player, now, match);
        }
        for (TrainingDummy dummy : dummies) {
            dummy.tick(level(), now);
        }
        if (now % 20 == 0) {
            for (ItemEntity item : level().getEntities(EntityTypes.ITEM, e -> true)) {
                item.discard();
            }
        }
        if (decor != null) {
            decor.tick(now);
            if (now % 10 == 0) {
                decor.status(Component.literal(PvpGame.matchSummary()).withColor(LobbyDecor.IVORY));
            }
        }
    }

    private void prepare() {
        if (instance.preparer().tick()) {
            instance.ready();
            instance.running();
            ready = true;
            createTeam();
            for (PvpLobbyMap.Dummy spot : map.dummies()) {
                TrainingDummy dummy = new TrainingDummy(spot);
                dummy.spawn(level());
                dummies.add(dummy);
            }
            decor = new LobbyDecor(level(), map);
            for (ServerPlayer player : List.copyOf(pending)) {
                pending.remove(player);
                if (!player.hasDisconnected() && player.isAlive()) {
                    enter(player, true);
                }
            }
            MinigameTemplate.LOGGER.info("PvP lobby {} is open", instance.id());
        } else if (instance.preparer().timedOut()) {
            MinigameTemplate.LOGGER.error("PvP lobby {} did not load in time ({}%)", instance.id(),
                    Math.round(instance.preparer().progress() * 100));
            for (ServerPlayer player : List.copyOf(pending)) {
                player.sendSystemMessage(Component.literal("대기실을 준비하지 못했습니다. 다시 시도하세요.").withColor(0xFF7A6E));
                PvpGame.returns().restore(player);
            }
            pending.clear();
            stop();
        }
    }

    private void tickMember(ServerPlayer player, int now, @Nullable PvpMatch match) {
        if (player.getY() < map.killY()) {
            toSpawn(player);
            player.sendOverlayMessage(Component.literal("섬 밖으로 떨어져 광장으로 돌아왔습니다").withColor(LobbyDecor.MUTED));
            return;
        }
        if (player.getHealth() < player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
        if (now % 20 == 0) {
            player.getFoodData().setFoodLevel(20);
            if (player.isOnFire()) {
                player.clearFire();
            }
        }
        if (now % 10 == 0 && !PvpKit.intact(player) && !player.getSkillManager().isCasting()) {
            PvpKit.give(player);
        }
        Vec3 pos = player.position();
        String hint = null;
        int hintColor = LobbyHud.OK;
        boolean waiting = match != null && match.isPending(player);
        if (map.portal().contains(pos)) {
            Integer tried = portalTried.get(player.getUUID());
            if (!waiting && (tried == null || now - tried >= PORTAL_RETRY_TICKS)) {
                portalTried.put(player.getUUID(), now);
                if (PvpGame.play(player) == 0 && members.contains(player) && player.level() == level()) {
                    toSpawn(player);
                }
                return;
            }
        } else if (!waiting) {
            portalTried.remove(player.getUUID());
        }
        if (waiting) {
            hint = "경기장을 준비하는 중입니다…";
            hintColor = LobbyHud.GOLD;
        } else if (map.portal().inflate(2, 1, 5).contains(pos)) {
            hint = "포털로 들어가면 마법 대전에 참가합니다";
            hintColor = LobbyHud.GOLD;
        } else if (map.book().inflate(1, 0.5, 1).contains(pos)) {
            hint = "웅크리면(Shift) 마법서가 열립니다";
            boolean down = player.isShiftKeyDown();
            if (down && sneaking.add(player.getUUID()) && !HudScreens.active(player)) {
                SpellBook.show(player, false);
            } else if (!down) {
                sneaking.remove(player.getUUID());
            }
        } else if (range.contains(pos)) {
            hint = "허수아비를 공격해 피해량과 DPS를 재 보세요";
        } else {
            for (PvpLobbyMap.Shrine shrine : map.shrines()) {
                double dx = shrine.pos().x - pos.x, dz = shrine.pos().z - pos.z;
                if (dx * dx + dz * dz < 2.6 * 2.6 && Math.abs(shrine.pos().y - pos.y) < 6) {
                    School school = shrine.school();
                    int cap = Aptitude.get(player, school);
                    hint = school.title + " 적성 " + cap + "  ·  장착 비용 " + Loadout.used(Loadout.all(player), school) + "/" + cap
                            + "  ·  " + school.role;
                    hintColor = school.color;
                }
            }
        }
        if (!map.book().inflate(1, 0.5, 1).contains(pos)) {
            sneaking.remove(player.getUUID());
        }
        LobbyHud.render(player, map.name(), PvpGame.matchSummary(), hint, hintColor, now);
    }

    // ---- damage -----------------------------------------------------------------------------------------------

    /** ALLOW_DAMAGE for anything in the lobby level: players never take damage, dummies always do. */
    boolean allowDamage(Entity entity) {
        return !(entity instanceof ServerPlayer);
    }

    void damaged(Entity entity, DamageSource source, float taken) {
        TrainingDummy dummy = dummy(entity);
        if (dummy != null) {
            dummy.hit(level(), source, taken, now());
        }
    }

    /** ALLOW_DEATH: nothing dies in the lobby. */
    boolean allowDeath(Entity entity) {
        TrainingDummy dummy = dummy(entity);
        if (dummy != null) {
            dummy.refuseDeath();
        } else if (entity instanceof ServerPlayer player) {
            player.setHealth(player.getMaxHealth());
        }
        return false;
    }

    // ---- scoreboard team --------------------------------------------------------------------------------------

    /**
     * One team for everyone in the lobby: spells treat teammates as allies, so attacks pass through other
     * players and only the dummies (on no team) are targets, while heals and shields reach friends.
     */
    private void createTeam() {
        var scoreboard = server.getScoreboard();
        String name = "msl" + instance.id().toString().substring(0, 8);
        PlayerTeam old = scoreboard.getPlayerTeam(name);
        if (old != null) {
            scoreboard.removePlayerTeam(old);
        }
        PlayerTeam created = scoreboard.addPlayerTeam(name);
        created.setDisplayName(Component.literal("대기실"));
        created.setColor(Optional.of(net.minecraft.world.scores.TeamColor.GOLD));
        created.setAllowFriendlyFire(false);
        created.setSeeFriendlyInvisibles(true);
        created.setCollisionRule(Team.CollisionRule.NEVER);
        team = created;
    }

    private void cleanUp() {
        for (TrainingDummy dummy : dummies) {
            dummy.discard();
        }
        dummies.clear();
        if (decor != null) {
            decor.destroy();
            decor = null;
        }
        if (team != null) {
            var scoreboard = server.getScoreboard();
            if (scoreboard.getPlayerTeam(team.getName()) == team) {
                scoreboard.removePlayerTeam(team);
            }
            team = null;
        }
    }
}
