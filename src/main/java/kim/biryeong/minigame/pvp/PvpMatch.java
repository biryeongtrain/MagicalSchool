package kim.biryeong.minigame.pvp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.instance.GameInstance;
import kim.biryeong.minigame.instance.InstanceManager;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.hud.SpellHud;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.ui.HudScreens;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;

/**
 * One running PvP match in its own temporary level: two teams, kills score, players join and leave at any
 * time. Rounds end at {@link PvpRules#SCORE_LIMIT} kills or when the clock runs out (the clock only runs while
 * both teams have players), then the next round starts in the same level with the scores reset.
 *
 * <p>Death is never vanilla death: a fatal hit leaves the player downed (spectating their killer) for
 * {@link PvpRules#RESPAWN_TICKS}, then they respawn at the base spawn farthest from enemies. Server thread only.
 */
public final class PvpMatch {
    public enum Phase { PREPARING, WAITING, PLAYING, ROUND_END, CLOSING }

    static final class Member {
        final UUID id;
        final ServerPlayer player;
        final Object connection;
        PvpTeam team;
        int kills;
        int deaths;
        int downUntil = -1;
        @Nullable UUID killer;
        int protectedUntil;
        int lastHurt = Integer.MIN_VALUE / 2;
        @Nullable UUID lastAttacker;
        int lastAttackedAt = Integer.MIN_VALUE / 2;
        int warnedAt = Integer.MIN_VALUE / 2;
        /** Came through the lobby's portal, so leaving the match goes back there instead of home. */
        boolean fromLobby;

        Member(ServerPlayer player, PvpTeam team) {
            this.id = player.getUUID();
            this.player = player;
            this.connection = player.connection;
            this.team = team;
        }

        boolean downed() {
            return downUntil >= 0;
        }
    }

    record Feed(String killer, PvpTeam killerTeam, String victim, PvpTeam victimTeam, int at) {
    }

    private record Remembered(PvpTeam team, int until) {
    }

    private final GameInstance instance;
    private final InstanceManager manager;
    private final PvpArena arena;
    private final MinecraftServer server;
    private final Map<UUID, Member> members = new LinkedHashMap<>();
    private final Set<ServerPlayer> pending = new LinkedHashSet<>();
    private final Set<UUID> viaLobby = new java.util.HashSet<>();
    private final Map<PvpTeam, Integer> score = new EnumMap<>(PvpTeam.class);
    private final Map<PvpTeam, PlayerTeam> teams = new EnumMap<>(PvpTeam.class);
    private final Map<UUID, Remembered> remembered = new HashMap<>();
    private final Deque<Feed> feed = new ArrayDeque<>();
    private Phase phase = Phase.PREPARING;
    private int ticksLeft = PvpRules.ROUND_TICKS;
    private int phaseUntil;
    private @Nullable PvpTeam lastWinner;
    private int round = 1;
    private boolean closed;

    private PvpMatch(GameInstance instance, InstanceManager manager, PvpArena arena, MinecraftServer server) {
        this.instance = instance;
        this.manager = manager;
        this.arena = arena;
        this.server = server;
        for (PvpTeam team : PvpTeam.values()) {
            score.put(team, 0);
        }
    }

    static Optional<PvpMatch> open(MinecraftServer server, InstanceManager manager, PvpArena arena) {
        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                .setGenerator(new kim.biryeong.minigame.instance.TemplateChunkGenerator(server, arena.template()))
                .setMirrorOverworldGameRules(false)
                .setMirrorOverworldDifficulty(false)
                .setMirrorOverworldClocks(false)
                .setDifficulty(net.minecraft.world.Difficulty.NORMAL)
                // The arena is for fighting even on servers that turn player damage off elsewhere.
                .setGameRule(GameRules.PVP, true)
                .setGameRule(GameRules.SPAWN_MOBS, false)
                .setGameRule(GameRules.SPAWN_MONSTERS, false)
                .setGameRule(GameRules.FALL_DAMAGE, false)
                .setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, false)
                .setGameRule(GameRules.KEEP_INVENTORY, true)
                .setGameRule(GameRules.IMMEDIATE_RESPAWN, true)
                .setGameRule(GameRules.MOB_GRIEFING, false)
                .setGameRule(GameRules.BLOCK_DROPS, false)
                .setGameRule(GameRules.ENTITY_DROPS, false);
        return manager.open(server, config, arena.bounds(), 30 * 20).map(instance -> {
            PvpMatch match = new PvpMatch(instance, manager, arena, server);
            instance.own(match::removeTeams);
            return match;
        });
    }

    // ---- queries ----------------------------------------------------------------------------------------------

    public ServerLevel level() {
        return instance.level();
    }

    public GameInstance instance() {
        return instance;
    }

    public PvpArena arena() {
        return arena;
    }

    public Phase phase() {
        return phase;
    }

    public boolean closed() {
        return closed;
    }

    public int score(PvpTeam team) {
        return score.get(team);
    }

    public int ticksLeft() {
        return ticksLeft;
    }

    public int round() {
        return round;
    }

    public @Nullable PvpTeam lastWinner() {
        return lastWinner;
    }

    public int phaseTicksLeft() {
        return Math.max(0, phaseUntil - now());
    }

    public boolean isMember(ServerPlayer player) {
        Member member = members.get(player.getUUID());
        return member != null && member.player == player;
    }

    public boolean isPending(ServerPlayer player) {
        return pending.contains(player);
    }

    public @Nullable PvpTeam teamOf(ServerPlayer player) {
        Member member = member(player);
        return member == null ? null : member.team;
    }

    public boolean isDowned(ServerPlayer player) {
        Member member = member(player);
        return member != null && member.downed();
    }

    public int count(PvpTeam team) {
        int n = 0;
        for (Member member : members.values()) {
            if (member.team == team) {
                n++;
            }
        }
        return n;
    }

    public int memberCount() {
        return members.size();
    }

    Collection<Member> members() {
        return members.values();
    }

    @Nullable Member member(ServerPlayer player) {
        Member member = members.get(player.getUUID());
        return member != null && member.player == player ? member : null;
    }

    List<Feed> feed() {
        return List.copyOf(feed);
    }

    int now() {
        return server.getTickCount();
    }

    // ---- joining and leaving ----------------------------------------------------------------------------------

    /**
     * Adds the player now if the arena is ready, otherwise as soon as it is. {@code fromLobby}: leaving the match
     * returns them to the lobby instead of home.
     */
    void queue(ServerPlayer player, boolean fromLobby) {
        if (fromLobby) {
            viaLobby.add(player.getUUID());
        } else {
            viaLobby.remove(player.getUUID());
        }
        if (phase == Phase.PREPARING) {
            pending.add(player);
            player.sendSystemMessage(Component.literal("경기장을 준비하는 중입니다…").withColor(0xA7AFB8));
        } else {
            enter(player);
        }
    }

    private void enter(ServerPlayer player) {
        if (phase == Phase.CLOSING || player.hasDisconnected()) {
            return;
        }
        PvpGame.returns().save(player);
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.stopRiding();
        player.closeContainer();
        player.getSkillManager().terminateCasting();
        Statuses.clear(player);
        player.removeAllEffects();

        Map<PvpTeam, Integer> sizes = new EnumMap<>(PvpTeam.class);
        for (PvpTeam team : PvpTeam.values()) {
            sizes.put(team, count(team));
        }
        Remembered memory = remembered.remove(player.getUUID());
        PvpTeam team = PvpRules.pickTeam(sizes, score, memory != null && memory.until >= now() ? memory.team : null);
        Member member = new Member(player, team);
        member.fromLobby = viaLobby.remove(player.getUUID());
        members.put(member.id, member);
        joinTeam(member);
        PvpKit.give(player);
        if (!placeAtSpawn(member)) {
            members.remove(member.id);
            leaveTeam(member);
            if (!member.fromLobby || !PvpGame.toLobby(player, false)) {
                PvpGame.returns().restore(player);
            }
            player.sendSystemMessage(Component.literal("경기장으로 이동하지 못했습니다.").withColor(0xFF7A6E));
            return;
        }
        player.sendSystemMessage(Component.empty()
                .append(Component.literal("[마법 대전] ").withColor(0xF4D58D))
                .append(Component.literal(team.title + " 팀").withColor(team.color))
                .append(Component.literal(member.fromLobby
                        ? "으로 참가했습니다. 지팡이: 스킬 키 4개, 9번 칸 마법서: 배치 변경, /나가기: 대기실로"
                        : "으로 참가했습니다. 지팡이: 스킬 키 4개, 9번 칸 마법서: 배치 변경, /나가기: 나가기")
                        .withColor(0xD8D2C4)));
        broadcast(Component.empty().append(Component.literal(player.getScoreboardName()).withColor(team.color))
                .append(Component.literal(" 님이 " + team.title + " 팀에 합류했습니다").withColor(0xA7AFB8)), member);
        sound(player, SoundEvents.BEACON_ACTIVATE, 0.6f, 1.4f);
        PvpMusic.start(player, p -> !closed && phase != Phase.CLOSING && member(p) != null);
    }

    /** Takes the player out of the match: back to the lobby if they came from it, otherwise home with their items. */
    void leave(ServerPlayer player, String reason) {
        leave(player, reason, false);
    }

    /** As {@link #leave(ServerPlayer, String)}; {@code home} skips the lobby. */
    void leave(ServerPlayer player, String reason, boolean home) {
        pending.remove(player);
        viaLobby.remove(player.getUUID());
        Member member = member(player);
        if (member == null) {
            return;
        }
        remove(member);
        PvpHud.clear(player);
        player.setCamera(player);
        Statuses.clear(player);
        player.getSkillManager().terminateCasting();
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.setGameMode(GameType.ADVENTURE);
        if (!home && member.fromLobby && PvpGame.toLobby(player, false)) {
            if (!reason.isEmpty()) {
                player.sendSystemMessage(Component.literal(reason + " 대기실로 돌아왔습니다.").withColor(0xA7AFB8));
            }
        } else if (!PvpGame.returns().restore(player)) {
            player.sendSystemMessage(Component.literal("원래 위치로 돌아가지 못했습니다. 다시 접속하면 돌아갑니다.").withColor(0xFF7A6E));
        } else if (!reason.isEmpty()) {
            player.sendSystemMessage(Component.literal(reason).withColor(0xA7AFB8));
        }
    }

    private void remove(Member member) {
        PvpMusic.stop(member.player);
        members.remove(member.id);
        leaveTeam(member);
        remembered.put(member.id, new Remembered(member.team, now() + PvpRules.REJOIN_MEMORY_TICKS));
        broadcast(Component.empty().append(Component.literal(member.player.getScoreboardName()).withColor(member.team.color))
                .append(Component.literal(" 님이 나갔습니다").withColor(0xA7AFB8)), null);
    }

    /** Ends the match: everyone is sent home, then the level is deleted. */
    public void stop(String reason) {
        if (phase == Phase.CLOSING) {
            return;
        }
        phase = Phase.CLOSING;
        instance.drain();
        for (ServerPlayer player : List.copyOf(pending)) {
            player.sendSystemMessage(Component.literal(reason).withColor(0xA7AFB8));
        }
        pending.clear();
        viaLobby.clear();
        for (Member member : List.copyOf(members.values())) {
            leave(member.player, reason, PvpGame.stopping());
        }
    }

    // ---- tick -------------------------------------------------------------------------------------------------

    void tick() {
        if (closed) {
            return;
        }
        if (phase == Phase.CLOSING) {
            for (ServerPlayer player : List.copyOf(level().players())) {
                expel(player);
            }
            closed = manager.close(instance);
            return;
        }
        if (phase == Phase.PREPARING) {
            prepare();
            return;
        }
        int now = now();
        for (Member member : List.copyOf(members.values())) {
            ServerPlayer player = member.player;
            if (player.hasDisconnected() || player.isRemoved() || player.connection != member.connection) {
                // Offline: the return record stays and brings them home on their next login.
                remove(member);
            } else if (player.level() != level()) {
                leave(player, "경기장을 벗어나 경기에서 나갔습니다.");
            }
        }
        for (ServerPlayer player : List.copyOf(level().players())) {
            if (member(player) == null && !pending.contains(player)) {
                expel(player);
            }
        }
        if (members.isEmpty() && pending.isEmpty()) {
            stop("참가자가 없어 경기를 닫았습니다.");
            return;
        }
        remembered.values().removeIf(memory -> memory.until < now);

        boolean both = count(PvpTeam.RED) > 0 && count(PvpTeam.BLUE) > 0;
        switch (phase) {
            case WAITING -> {
                if (both) {
                    phase = Phase.PLAYING;
                    broadcast(Component.literal("양 팀이 모였습니다. 경기 시작!").withColor(0xF4D58D), null);
                    for (Member member : members.values()) {
                        sound(member.player, SoundEvents.RAID_HORN.value(), 0.5f, 1.2f);
                    }
                }
            }
            case PLAYING -> {
                if (!both) {
                    phase = Phase.WAITING;
                } else if (--ticksLeft <= 0 || PvpRules.roundOver(score, ticksLeft)) {
                    endRound(PvpRules.winner(score, ticksLeft));
                }
            }
            case ROUND_END -> {
                if (now >= phaseUntil) {
                    newRound();
                }
            }
            default -> {
            }
        }

        for (Member member : List.copyOf(members.values())) {
            if (member.downed()) {
                tickDowned(member, now);
            } else {
                tickAlive(member, now);
            }
        }
        if (now % 20 == 0) {
            for (ItemEntity item : level().getEntities(EntityTypes.ITEM, e -> true)) {
                item.discard();
            }
        }
        while (!feed.isEmpty() && now - feed.peekFirst().at() > 160) {
            feed.removeFirst();
        }
        for (Member member : members.values()) {
            PvpHud.render(this, member);
        }
    }

    private void prepare() {
        if (instance.preparer().tick()) {
            instance.ready();
            instance.running();
            createTeams();
            phase = Phase.WAITING;
            for (ServerPlayer player : List.copyOf(pending)) {
                pending.remove(player);
                if (!player.hasDisconnected() && player.isAlive()) {
                    enter(player);
                }
            }
        } else if (instance.preparer().timedOut()) {
            MinigameTemplate.LOGGER.error("PvP arena {} did not load in time ({}%)", instance.id(),
                    Math.round(instance.preparer().progress() * 100));
            stop("경기장을 준비하지 못했습니다. 다시 시도하세요.");
        }
    }

    private void tickAlive(Member member, int now) {
        ServerPlayer player = member.player;
        if (player.getY() < arena.killY()) {
            down(member, credit(member, null), "추락");
            return;
        }
        PvpTeam base = arena.baseAt(player.position());
        if (base == member.team.other() && phase != Phase.ROUND_END && now % PvpRules.BASE_BARRIER_INTERVAL == 0) {
            member.lastHurt = now;
            player.setInvulnerableTime(0);
            player.damageCooldownTime = 0;
            player.hurtServer(level(), level().damageSources().magic(), PvpRules.BASE_BARRIER_DAMAGE);
            if (now - member.warnedAt > 40) {
                member.warnedAt = now;
                player.sendOverlayMessage(Component.literal("적 기지 결계: 물러나세요!").withColor(0xFF7A6E));
            }
        }
        if (now - member.lastHurt >= PvpRules.REGEN_DELAY_TICKS && now % PvpRules.REGEN_INTERVAL_TICKS == 0
                && player.getHealth() < player.getMaxHealth()) {
            player.heal(1);
        }
        if (now % 20 == 0) {
            player.getFoodData().setFoodLevel(20);
        }
        if (now % 10 == 0 && !PvpKit.intact(player) && !player.getSkillManager().isCasting()) {
            PvpKit.give(player);
        }
    }

    private void tickDowned(Member member, int now) {
        ServerPlayer player = member.player;
        if (phase != Phase.ROUND_END && now >= member.downUntil) {
            respawn(member);
            return;
        }
        var camera = player.getCamera();
        if (camera != player && (!camera.isAlive() || camera.isRemoved() || camera.level() != level()
                || camera instanceof ServerPlayer watched && isDowned(watched))) {
            player.setCamera(player);
            overview(player);
        } else if (camera == player && player.position().distanceToSqr(arena.overview().pos()) > 4) {
            overview(player);
        }
    }

    // ---- combat -----------------------------------------------------------------------------------------------

    /** ALLOW_DAMAGE for a member. */
    boolean allowDamage(Member victim, DamageSource source) {
        if (phase == Phase.PREPARING || phase == Phase.ROUND_END || phase == Phase.CLOSING || victim.downed()) {
            return false;
        }
        if (now() < victim.protectedUntil && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        Member attacker = source.getEntity() instanceof ServerPlayer player ? member(player) : null;
        return attacker == null || attacker == victim || attacker.team != victim.team;
    }

    /** AFTER_DAMAGE for a member. */
    void damaged(Member victim, DamageSource source, float taken) {
        if (taken <= 0) {
            return;
        }
        victim.lastHurt = now();
        Member attacker = source.getEntity() instanceof ServerPlayer player ? member(player) : null;
        if (attacker != null && attacker.team != victim.team) {
            victim.lastAttacker = attacker.id;
            victim.lastAttackedAt = now();
            attacker.protectedUntil = 0;
        }
        SpellBook.closeIfOpen(victim.player);
    }

    /** ALLOW_DEATH for a member: always refused; the member is downed instead. */
    boolean allowDeath(Member victim, DamageSource source) {
        ServerPlayer player = victim.player;
        player.setHealth(player.getMaxHealth());
        if (phase == Phase.CLOSING || victim.downed()) {
            return false;
        }
        down(victim, credit(victim, source), null);
        return false;
    }

    private @Nullable Member credit(Member victim, @Nullable DamageSource source) {
        if (source != null && source.getEntity() instanceof ServerPlayer player) {
            Member killer = member(player);
            if (killer != null && killer.team != victim.team) {
                return killer;
            }
        }
        if (victim.lastAttacker != null && now() - victim.lastAttackedAt <= PvpRules.ASSIST_WINDOW_TICKS) {
            Member killer = members.get(victim.lastAttacker);
            if (killer != null && killer.team != victim.team) {
                return killer;
            }
        }
        return null;
    }

    private void down(Member victim, @Nullable Member killer, @Nullable String cause) {
        ServerPlayer player = victim.player;
        victim.deaths++;
        victim.downUntil = now() + PvpRules.RESPAWN_TICKS;
        victim.killer = killer == null ? null : killer.id;
        victim.lastAttacker = null;
        player.getSkillManager().terminateCasting();
        Statuses.clear(player);
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.removeAllEffects();
        player.setHealth(player.getMaxHealth());
        player.setGameMode(GameType.SPECTATOR);
        if (killer != null && killer.player.level() == level() && !killer.downed()) {
            player.setCamera(killer.player);
        } else {
            overview(player);
        }
        sound(player, SoundEvents.PLAYER_DEATH, 0.8f, 1f);
        String victimName = player.getScoreboardName();
        if (killer != null) {
            feed.addLast(new Feed(killer.player.getScoreboardName(), killer.team, victimName, victim.team, now()));
            if (feed.size() > 5) {
                feed.removeFirst();
            }
            sound(killer.player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f, 1.6f);
            if (phase == Phase.PLAYING) {
                killer.kills++;
                score.merge(killer.team, 1, Integer::sum);
                if (PvpRules.winner(score, ticksLeft) != null) {
                    endRound(PvpRules.winner(score, ticksLeft));
                }
            }
            broadcast(Component.empty()
                    .append(Component.literal(killer.player.getScoreboardName()).withColor(killer.team.color))
                    .append(Component.literal("  ▶  ").withColor(0xA7AFB8))
                    .append(Component.literal(victimName).withColor(victim.team.color)), null);
        } else {
            broadcast(Component.empty().append(Component.literal(victimName).withColor(victim.team.color))
                    .append(Component.literal(cause != null ? " 님이 " + cause + "로 쓰러졌습니다" : " 님이 쓰러졌습니다")
                            .withColor(0xA7AFB8)), null);
        }
    }

    private void respawn(Member member) {
        ServerPlayer player = member.player;
        member.downUntil = -1;
        member.killer = null;
        player.setCamera(player);
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.removeAllEffects();
        Statuses.clear(player);
        PvpKit.give(player);
        placeAtSpawn(member);
        sound(player, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 0.6f, 1.3f);
    }

    /** Moves a member to the spawn of their team farthest from living enemies and makes them ready to fight. */
    private boolean placeAtSpawn(Member member) {
        ServerPlayer player = member.player;
        PvpArena.Spawn best = null;
        double bestDistance = -1;
        for (PvpArena.Spawn spawn : arena.spawns().get(member.team)) {
            double nearest = Double.MAX_VALUE;
            for (Member other : members.values()) {
                if (other.team != member.team && !other.downed() && other.player.level() == level()) {
                    nearest = Math.min(nearest, other.player.position().distanceToSqr(spawn.pos()));
                }
            }
            double jitter = player.getRandom().nextDouble() * 0.01;
            if (nearest + jitter > bestDistance) {
                bestDistance = nearest + jitter;
                best = spawn;
            }
        }
        player.setCamera(player);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        Vec3 at = best.pos();
        if (!player.teleportTo(level(), at.x, at.y, at.z, Set.of(), best.yaw(), 0, true)) {
            return false;
        }
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        member.protectedUntil = now() + PvpRules.SPAWN_PROTECTION_TICKS;
        member.lastHurt = Integer.MIN_VALUE / 2;
        return true;
    }

    private void overview(ServerPlayer player) {
        Vec3 at = arena.overview().pos();
        player.teleportTo(level(), at.x, at.y, at.z, Set.of(), arena.overview().yaw(), arena.overview().pitch(), true);
    }

    /** Sends a non-member out of the arena level: home if they have a return record, else to the world spawn. */
    private void expel(ServerPlayer player) {
        PvpHud.clear(player);
        player.setCamera(player);
        if (PvpGame.returns().has(player)) {
            PvpGame.returns().restore(player);
        } else {
            ServerLevel overworld = server.overworld();
            var spawn = overworld.getRespawnData().pos();
            player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.of(), 0, 0, true);
            if (player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR || player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE) {
                player.setGameMode(GameType.SURVIVAL);
            }
        }
    }

    // ---- rounds -----------------------------------------------------------------------------------------------

    private void endRound(@Nullable PvpTeam winner) {
        if (phase == Phase.ROUND_END) {
            return;
        }
        phase = Phase.ROUND_END;
        phaseUntil = now() + PvpRules.ROUND_END_TICKS;
        lastWinner = winner;
        MutableComponent text = winner == null
                ? Component.literal("무승부").withColor(0xF2EBDD)
                : Component.literal(winner.title + " 팀 승리").withColor(winner.color);
        broadcast(Component.empty().append(Component.literal("라운드 " + round + " 종료: ").withColor(0xF4D58D)).append(text)
                .append(Component.literal("  (" + score(PvpTeam.RED) + " : " + score(PvpTeam.BLUE) + ")").withColor(0xA7AFB8)), null);
        for (Member member : members.values()) {
            boolean won = member.team == winner;
            sound(member.player, won ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.BEACON_DEACTIVATE,
                    0.7f, won ? 1f : 0.8f);
            member.player.getSkillManager().terminateCasting();
        }
    }

    private void newRound() {
        round++;
        ticksLeft = PvpRules.ROUND_TICKS;
        feed.clear();
        for (PvpTeam team : PvpTeam.values()) {
            score.put(team, 0);
        }
        Map<PvpTeam, Integer> sizes = new EnumMap<>(PvpTeam.class);
        for (PvpTeam team : PvpTeam.values()) {
            sizes.put(team, count(team));
        }
        PvpTeam overfull;
        while ((overfull = PvpRules.overfull(sizes)) != null) {
            List<Member> candidates = new ArrayList<>();
            for (Member member : members.values()) {
                if (member.team == overfull) {
                    candidates.add(member);
                }
            }
            Member moved = candidates.get(level().getRandom().nextInt(candidates.size()));
            leaveTeam(moved);
            moved.team = overfull.other();
            joinTeam(moved);
            moved.player.sendSystemMessage(Component.literal("인원을 맞추려고 " + moved.team.title + " 팀으로 옮겼습니다.")
                    .withColor(moved.team.color));
            sizes.merge(overfull, -1, Integer::sum);
            sizes.merge(overfull.other(), 1, Integer::sum);
        }
        for (Member member : members.values()) {
            member.kills = 0;
            member.deaths = 0;
            respawn(member);
        }
        phase = count(PvpTeam.RED) > 0 && count(PvpTeam.BLUE) > 0 ? Phase.PLAYING : Phase.WAITING;
        broadcast(Component.literal("라운드 " + round + " 시작!").withColor(0xF4D58D), null);
    }

    // ---- loadout ----------------------------------------------------------------------------------------------

    @Nullable String lockReason(Member member) {
        if (member.downed()) {
            return "쓰러진 동안에는 마법서를 쓸 수 없습니다.";
        }
        if (phase != Phase.ROUND_END && now() - member.lastHurt < PvpRules.COMBAT_LOCK_TICKS) {
            return "교전 중: 피해를 받은 뒤 3초 동안은 마법서를 쓸 수 없습니다.";
        }
        return null;
    }

    boolean inOwnBase(Member member) {
        return arena.baseAt(member.player.position()) == member.team;
    }

    /** A spell put on a key outside the own base needs {@link PvpRules#ATTUNE_TICKS} before it can be cast. */
    void loadoutChanged(Member member, Map<SkillKey, Spell> before, Map<SkillKey, Spell> after) {
        if (phase == Phase.ROUND_END || inOwnBase(member)) {
            return;
        }
        ServerPlayer player = member.player;
        boolean attuned = false;
        for (Spell spell : after.values()) {
            if (!before.containsValue(spell)) {
                var cooldowns = player.getSkillCooldownManager();
                if (cooldowns.getCooldown(spell.skill()) < PvpRules.ATTUNE_TICKS) {
                    cooldowns.setCooldown(spell.skill(), PvpRules.ATTUNE_TICKS);
                    SpellHud.cooldownStarted(player, spell, PvpRules.ATTUNE_TICKS);
                }
                attuned = true;
            }
        }
        if (attuned) {
            player.sendOverlayMessage(Component.literal("기지 밖에서 장착한 주문은 5초 뒤에 쓸 수 있습니다").withColor(0xFFB86B));
        }
    }

    // ---- scoreboard teams -------------------------------------------------------------------------------------

    private void createTeams() {
        var scoreboard = server.getScoreboard();
        String prefix = "msp" + instance.id().toString().substring(0, 6);
        for (PvpTeam team : PvpTeam.values()) {
            String name = prefix + team.id.charAt(0);
            PlayerTeam old = scoreboard.getPlayerTeam(name);
            if (old != null) {
                scoreboard.removePlayerTeam(old);
            }
            PlayerTeam created = scoreboard.addPlayerTeam(name);
            created.setDisplayName(Component.literal(team.title));
            created.setColor(Optional.of(team.teamColor));
            created.setAllowFriendlyFire(false);
            created.setSeeFriendlyInvisibles(true);
            created.setCollisionRule(Team.CollisionRule.PUSH_OTHER_TEAMS);
            teams.put(team, created);
        }
    }

    private void joinTeam(Member member) {
        PlayerTeam team = teams.get(member.team);
        if (team != null) {
            server.getScoreboard().addPlayerToTeam(member.player.getScoreboardName(), team);
        }
    }

    private void leaveTeam(Member member) {
        PlayerTeam team = teams.get(member.team);
        if (team != null && team.getPlayers().contains(member.player.getScoreboardName())) {
            server.getScoreboard().removePlayerFromTeam(member.player.getScoreboardName(), team);
        }
    }

    private void removeTeams() {
        var scoreboard = server.getScoreboard();
        for (PlayerTeam team : teams.values()) {
            if (scoreboard.getPlayerTeam(team.getName()) == team) {
                scoreboard.removePlayerTeam(team);
            }
        }
        teams.clear();
    }

    // ---- output -----------------------------------------------------------------------------------------------

    private void broadcast(Component message, @Nullable Member except) {
        for (Member member : members.values()) {
            if (member != except) {
                member.player.sendSystemMessage(message);
            }
        }
    }

    static void sound(ServerPlayer player, SoundEvent event, float volume, float pitch) {
        if (player.hasDisconnected()) {
            return;
        }
        player.connection.send(new ClientboundSoundPacket(Holder.direct(event), SoundSource.MASTER, player.getX(),
                player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
    }

    /** For the status command. */
    List<String> roster(PvpTeam team) {
        List<String> out = new ArrayList<>();
        for (Member member : members.values()) {
            if (member.team == team) {
                out.add(member.player.getScoreboardName() + " " + member.kills + "/" + member.deaths);
            }
        }
        return out;
    }
}
