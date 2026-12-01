package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.instance.GameInstance;
import kim.biryeong.minigame.instance.InstanceManager;
import kim.biryeong.minigame.instance.TemplateChunkGenerator;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.StatusState;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.pvp.DamagePopup;
import kim.biryeong.minigame.pvp.PvpArena;
import kim.biryeong.minigame.pvp.PvpKit;
import kim.biryeong.minigamelib.Playback;
import kim.biryeong.minigamelib.cinematic.CameraViewSession;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import kim.biryeong.minigamelib.cinematic.CinematicListener;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.minecraft.world.scores.TeamColor;
import org.jspecify.annotations.Nullable;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;

/**
 * One entrance exam run: a briefing in the atrium, then two acts.
 * Everyone chooses doors and moves through three rooms together before each boss. The shared ward (결계)
 * tracks the cost of ghosts and group wipes. Players can join the group in its current room and leave at any time.
 *
 * <pre>
 * PREPARING → BRIEFING → ROOMS → BOSS → (act 1) INTERMISSION → ROOMS … BOSS → RESULTS → CLOSED
 *                                     ward 0 or the bell at any point → RESULTS
 * </pre>
 *
 * Server thread only. Owned by {@link ExamGame}, which routes events here.
 */
public final class ExamRun {
    public enum Phase { PREPARING, BRIEFING, ROOMS, BOSS, INTERMISSION, RESULTS, CLOSED }

    public record Award(RunPlayer.Stat stat, String name, float value) {
    }

    public record Results(boolean passed, String reason, String grade, int ticks, int ward, int wardStart, List<Award> awards) {
    }

    public record FeedLine(Component text, int until) {
    }

    private record Later(int at, Runnable action) {
    }

    private record Victory(AndlistModel model, Playback playback) {
    }

    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final Identifier HEALTH_ID = Identifier.fromNamespaceAndPath("magicalschool", "exam_boon_health");

    private final GameInstance instance;
    private final RunMap map;
    private final MinecraftServer server;
    private final RandomGenerator random;
    private final ExamAdmissions admissions;
    private final Map<UUID, RunPlayer> members = new LinkedHashMap<>();
    private final Set<ServerPlayer> pending = new java.util.LinkedHashSet<>();
    private final Squad group = new Squad();
    private final List<Foe> adds = new ArrayList<>();
    private final List<Later> later = new ArrayList<>();
    private final ExamBoons boons = new ExamBoons(this);
    private final ExamPostEffects postEffects = new ExamPostEffects(this);
    private final ExamMusic music = new ExamMusic();
    private final List<FeedLine> feed = new ArrayList<>();
    private @Nullable Labels doorLabels;
    private TextDisplayElement @Nullable [] doorTexts;
    private @Nullable Labels atriumLabels;
    private @Nullable Boss boss;
    private @Nullable PlayerTeam team;
    private @Nullable PlayerTeam foeTeam;
    private Phase phase = Phase.PREPARING;
    private int act;
    private int phaseStart;
    private int startedAt = -1;
    private int ward;
    private boolean telegraphHit;
    private int introUntil = -1;
    private @Nullable Playback bossIntro;
    private final Set<ServerPlayer> bossReveals = new HashSet<>();
    private int wardStart;
    private int bossesBeaten;
    private int encounter;
    private @Nullable Results results;
    private @Nullable Victory victory;

    private ExamRun(GameInstance instance, RunMap map, MinecraftServer server, RandomGenerator random) {
        this.instance = instance;
        this.map = map;
        this.server = server;
        this.random = random;
        this.admissions = new ExamAdmissions(this);
    }

    static Optional<ExamRun> open(MinecraftServer server, InstanceManager manager, RunMap map, RandomGenerator random) {
        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                .setGenerator(new TemplateChunkGenerator(server, map.template()))
                .setMirrorOverworldGameRules(false)
                .setMirrorOverworldDifficulty(false)
                .setMirrorOverworldClocks(false)
                .setDifficulty(Difficulty.NORMAL)
                .setGameRule(GameRules.PVP, false)
                .setGameRule(GameRules.LOCATOR_BAR, false)
                .setGameRule(GameRules.SPAWN_MOBS, false)
                .setGameRule(GameRules.SPAWN_MONSTERS, false)
                .setGameRule(GameRules.FALL_DAMAGE, false)
                .setGameRule(GameRules.KEEP_INVENTORY, true)
                .setGameRule(GameRules.IMMEDIATE_RESPAWN, true)
                .setGameRule(GameRules.MOB_GRIEFING, false)
                .setGameRule(GameRules.BLOCK_DROPS, false)
                .setGameRule(GameRules.ENTITY_DROPS, false)
                .setGameRule(GameRules.MOB_DROPS, false)
                .setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, false)
                .setGameRule(GameRules.SHOW_DEATH_MESSAGES, false);
        return manager.open(server, config, map.bounds(), 40 * 20).map(instance -> {
            ExamRun run = new ExamRun(instance, map, server, random);
            instance.own(run::cleanUp);
            return run;
        });
    }

    // ---- queries ------------------------------------------------------------------------------------------------

    public ServerLevel level() {
        return instance.level();
    }

    public GameInstance instance() {
        return instance;
    }

    public RunMap map() {
        return map;
    }

    public Phase phase() {
        return phase;
    }

    public int act() {
        return act;
    }

    public int ward() {
        return ward;
    }

    public int wardStart() {
        return wardStart;
    }

    public int now() {
        return server.getTickCount();
    }

    public int phaseTicks() {
        return now() - phaseStart;
    }

    /** Ticks since the briefing started, 0 before. */
    public int elapsed() {
        return startedAt < 0 ? 0 : now() - startedAt;
    }

    public int playerCount() {
        return members.size();
    }

    public boolean allowsStudentCast() {
        return phase != Phase.RESULTS && phase != Phase.CLOSED && !inIntro();
    }

    public @Nullable RunPlayer member(ServerPlayer player) {
        RunPlayer member = members.get(player.getUUID());
        return member != null && member.player == player ? member : null;
    }

    public List<RunPlayer> members() {
        return List.copyOf(members.values());
    }

    public boolean isPending(ServerPlayer player) {
        return pending.contains(player) || admissions.pending(player);
    }

    boolean cancelJoin(ServerPlayer player) {
        return pending.remove(player) || admissions.pause(player);
    }

    public Squad group() {
        return group;
    }

    public @Nullable Boss boss() {
        return boss;
    }

    ExamBoons boons() {
        return boons;
    }

    ExamPostEffects postEffects() {
        return postEffects;
    }

    public @Nullable Results results() {
        return results;
    }

    int earnedCredits(RunPlayer member, boolean passed) {
        int rooms = member.squad != null ? member.squad.roomsCleared : 0;
        return rooms * 2 + bossesBeaten * 5 + (passed ? 10 : 0);
    }

    public List<FeedLine> feed() {
        feed.removeIf(line -> line.until() < now());
        return List.copyOf(feed);
    }

    @Nullable String foeTeam() {
        return foeTeam != null ? foeTeam.getName() : null;
    }

    /** True while new players may join (everything but the results and after). */
    public boolean accepting() {
        return phase != Phase.RESULTS && phase != Phase.CLOSED;
    }

    public boolean closed() {
        return phase == Phase.CLOSED;
    }

    public @Nullable Foe foe(Entity entity) {
        if (group.fight != null) {
            for (Foe foe : group.fight.foes()) {
                if (foe.mob == entity) {
                    return foe;
                }
            }
        }
        for (Foe foe : adds) {
            if (foe.mob == entity) {
                return foe;
            }
        }
        return null;
    }

    /** A foe or the boss of this run. */
    public boolean isEnemy(Entity entity) {
        return entity instanceof Mob mob && mob.level() == level() && mob.entityTags().contains(Foe.TAG);
    }

    public void recordDamage(ServerPlayer player, LivingEntity target, float damage) {
        RunPlayer member = member(player);
        if (member == null || !isEnemy(target) || !(damage > 0)) {
            return;
        }
        if (boss != null && boss.mob == target) {
            damage *= boss.effectiveHealth / Boss.VANILLA_HEALTH;
        }
        member.add(RunPlayer.Stat.DAMAGE, damage);
    }

    /** An elite with the ward mutation stands within 6 blocks: foes near it take less damage. */
    boolean warded(Foe target) {
        for (Foe foe : allFoes()) {
            if (foe.mutation == Foe.Mutation.WARD && foe.alive() && foe != target && foe.mob.distanceToSqr(target.mob) < 36) {
                return true;
            }
        }
        return false;
    }

    private List<Foe> allFoes() {
        List<Foe> out = new ArrayList<>(adds);
        if (group.fight != null) {
            out.addAll(group.fight.foes());
        }
        return out;
    }

    List<LivingEntity> enemiesNear(Vec3 at, double radius) {
        return level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, radius * 2, radius * 2 + 2, radius * 2),
                e -> e.isAlive() && isEnemy(e) && e.position().distanceTo(at) <= radius + e.getBbWidth() / 2);
    }

    /** Players standing (not down, not ghosts), anywhere in the run. */
    public List<ServerPlayer> alivePlayers() {
        List<ServerPlayer> out = new ArrayList<>();
        for (RunPlayer member : members.values()) {
            if (member.alive() && member.player.level() == level()) {
                out.add(member.player);
            }
        }
        return out;
    }

    void later(int ticks, Runnable action) {
        later.add(new Later(now() + ticks, action));
    }

    // ---- joining and leaving ------------------------------------------------------------------------------------

    /** Brings the player in now if the level is ready, otherwise as soon as it is. */
    void queue(ServerPlayer player) {
        if (phase == Phase.PREPARING) {
            pending.add(player);
            player.sendSystemMessage(Component.literal("시험장을 준비하는 중입니다…").withColor(0xA7AFB8));
        } else {
            admissions.request(player);
        }
    }

    boolean enter(ServerPlayer player) {
        pending.remove(player);
        if (!accepting() || player.hasDisconnected() || members.containsKey(player.getUUID())) {
            return false;
        }
        List<String> saved = player.getAttached(Loadout.attachment());
        RunPlayer member = admissions.build(player);
        member.savedLoadout = saved == null ? null : List.copyOf(saved);
        boolean firstEntry = member.joinedAt < 0;
        boolean sameEncounter = member.departedEncounter == encounter
                && (phase == Phase.BOSS || phase == Phase.ROOMS && group.fight != null);
        BitSet occupied = new BitSet();
        for (RunPlayer other : members.values()) {
            occupied.set(other.spawnSlot);
        }
        member.spawnSlot = occupied.nextClearBit(0);
        member.squad = group;
        group.members.add(member);
        members.put(member.id, member);
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.stopRiding();
        player.closeContainer();
        player.setCamera(player);
        player.getSkillManager().terminateCasting();
        Statuses.clear(player);
        player.removeAllEffects();
        PvpKit.give(player);
        player.setAttached(Loadout.attachment(), member.runLoadout);
        PvpArena.Spawn spawn = home(member);
        Vec3 at = spawn.pos();
        if (!player.teleportTo(level(), at.x, at.y, at.z, Set.of(), spawn.yaw(), 0, true)) {
            members.remove(member.id);
            group.members.remove(member);
            restore(member);
            return false;
        }
        SchoolHub school = ExamGame.hub();
        if (school != null) {
            school.forget(player);
        }
        if (team != null) {
            server.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        if (firstEntry) {
            member.joinedAt = now();
        }
        if (!sameEncounter) {
            member.life = RunPlayer.Life.ALIVE;
            member.selfRise = false;
            member.reviveProgress = 0;
            member.reviver = null;
            member.boonState.uniformUsed = false;
            member.graceUntil = firstEntry && (phase == Phase.BOSS || phase == Phase.ROOMS && group.fight != null)
                    ? now() + ExamRules.RISE_GRACE_TICKS : 0;
        }
        for (Spell spell : member.catchUpSpells) {
            autoEquip(member, spell);
        }
        member.catchUpSpells.clear();
        player.setGameMode(GameType.ADVENTURE);
        applyHealth(member);
        player.setHealth(sameEncounter ? Math.clamp(member.departedHealth, 1, player.getMaxHealth()) : player.getMaxHealth());
        if (member.life == RunPlayer.Life.DOWNED) {
            downedEffects(member);
        } else if (member.life == RunPlayer.Life.GHOST) {
            player.setGameMode(GameType.SPECTATOR);
        }
        player.getFoodData().setFoodLevel(20);
        if (phase != Phase.BRIEFING && phase != Phase.PREPARING) {
            feed(Component.literal(player.getScoreboardName() + "님이 합류했습니다").withColor(0xA7AFB8));
        }
        sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        return true;
    }

    /** Takes the player out of the run; where they go next is up to {@link ExamGame}. */
    void leave(ServerPlayer player) {
        cancelJoin(player);
        RunPlayer member = member(player);
        if (member == null) {
            return;
        }
        member.runLoadout = List.copyOf(Loadout.encode(Loadout.all(player)));
        members.remove(member.id);
        member.departedEncounter = encounter;
        member.departedHealth = player.getHealth();
        group.members.remove(member);
        restore(member);
    }

    /** Puts back the player's own loadout and health, and drops the run's HUD, team and effects. */
    private void restore(RunPlayer member) {
        ServerPlayer player = member.player;
        music.stop(player);
        postEffects.stop(player);
        clearBossReveal(player);
        boons.clearPlayer(member);
        ExamScenes.stop(player);
        if (member.savedLoadout == null) {
            player.removeAttached(Loadout.attachment());
        } else {
            player.setAttached(Loadout.attachment(), member.savedLoadout);
        }
        var health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(HEALTH_ID);
        }
        Statuses.clear(player);
        player.removeAllEffects();
        HudScreens.close(player);
        RunHud.clear(player);
        if (boss != null) {
            boss.bar().removePlayer(player);
        }
        if (team != null && team.getPlayers().contains(player.getScoreboardName())) {
            server.getScoreboard().removePlayerFromTeam(player.getScoreboardName(), team);
        }
        if (!player.isSpectator()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    // ---- tick ---------------------------------------------------------------------------------------------------

    void tick() {
        if (phase == Phase.CLOSED) {
            return;
        }
        int now = now();
        if (phase == Phase.PREPARING) {
            prepare();
            return;
        }
        for (Later entry : List.copyOf(later)) {
            if (entry.at() <= now) {
                later.remove(entry);
                entry.action().run();
            }
        }
        for (RunPlayer member : List.copyOf(members.values())) {
            ServerPlayer player = member.player;
            if (player.hasDisconnected() || player.isRemoved() || player.level() != level()) {
                leave(player);
                ExamGame.left(player);
                continue;
            }
            tickPlayer(member, now);
        }
        boons.tick();
        if (members.isEmpty() && phase != Phase.RESULTS) {
            MinigameTemplate.LOGGER.info("Exam run {} is empty; closing", instance.id());
            close();
            return;
        }
        switch (phase) {
            case BRIEFING -> {
                if (phaseTicks() >= ExamRules.BRIEFING_TICKS) {
                    startAct(0);
                }
            }
            case ROOMS -> tickRoom(now);
            case BOSS -> tickBoss(now);
            case INTERMISSION -> {
                if (phaseTicks() >= ExamRules.INTERMISSION_TICKS) {
                    startAct(act + 1);
                }
            }
            case RESULTS -> {
                if (victory != null) {
                    if (!victory.playback().done()) {
                        victory.model().track(victoryViewers());
                        break;
                    }
                    closeVictory();
                    phaseStart = now;
                }
                if (phaseTicks() >= ExamRules.RESULTS_TICKS) {
                    close();
                    return;
                }
            }
            default -> {
            }
        }
        boolean finishingBoss = phase == Phase.BOSS && boss != null && !boss.alive();
        if (!finishingBoss && phase != Phase.RESULTS && phase != Phase.CLOSED && elapsed() >= ExamRules.TIME_LIMIT_TICKS) {
            finish(false, "종이 울렸습니다: 시간 초과");
        }
        admissions.tick(now);
        if (now % 20 == 0) {
            creditControl();
            for (var orb : level().getEntities(EntityTypes.EXPERIENCE_ORB, e -> true)) {
                orb.discard();
            }
            for (var item : level().getEntities(EntityTypes.ITEM, e -> true)) {
                item.discard();
            }
        }
        if (doorLabels != null) {
            doorLabels.tick();
        }
        postEffects.tick();
        var track = ExamMusic.track(phase, act);
        var damageLeaders = RunHud.damageLeaders(members.values());
        for (RunPlayer member : members.values()) {
            music.sync(member.player, track, now);
            RunHud.render(this, member, damageLeaders);
        }
    }

    private void prepare() {
        if (instance.preparer().tick()) {
            instance.ready();
            instance.running();
            createTeams();
            atriumLabels = new Labels(level());
            ElementHolder holder = atriumLabels.at(map.atriumLabel());
            Labels.line(holder, Component.literal("입학 시험").withStyle(s -> s.withColor(0xF4D58D).withBold(true)), 2.6f, 0.4f, 0);
            Labels.line(holder, Component.literal("결계가 무너지기 전에 학장을 넘어서라").withColor(0xF2EBDD), 1.0f, -0.2f, 0);
            phase = Phase.BRIEFING;
            phaseStart = now();
            startedAt = now();
            for (ServerPlayer player : List.copyOf(pending)) {
                if (!player.hasDisconnected() && player.isAlive()) {
                    enter(player);
                }
            }
            pending.clear();
            ward = ExamRules.startWard(members.size());
            wardStart = ward;
            brief();
            MinigameTemplate.LOGGER.info("Exam run {} started with {} players", instance.id(), members.size());
        } else if (instance.preparer().timedOut()) {
            MinigameTemplate.LOGGER.error("Exam run {} did not load in time", instance.id());
            for (ServerPlayer player : List.copyOf(pending)) {
                player.sendSystemMessage(Component.literal("시험장을 준비하지 못했습니다. 다시 시도하세요.").withColor(0xFF7A6E));
                ExamGame.left(player);
            }
            pending.clear();
            close();
        }
    }

    private void tickPlayer(RunPlayer member, int now) {
        ServerPlayer player = member.player;
        if (now % 100 == 0) {
            player.getFoodData().setFoodLevel(20);
        }
        if (now % 20 == 0 && member.alive()) {
            int size = members.size();
            int amplifier = ExamRules.smallSquadResistance(size);
            if (amplifier >= 0) {
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, amplifier, false, false, false));
            }
        }
        if (player.getY() < map.killY()) {
            PvpArena.Spawn spawn = home(member);
            player.teleportTo(level(), spawn.pos().x, spawn.pos().y, spawn.pos().z, Set.of(), spawn.yaw(), 0, true);
            player.resetFallDistance();
        }
        switch (member.life) {
            case DOWNED -> tickDowned(member, now);
            case GHOST -> {
                AABB area = area().inflate(1, 6, 1);
                if (!area.contains(player.position())) {
                    PvpArena.Spawn spawn = home(member);
                    player.teleportTo(level(), spawn.pos().x, spawn.pos().y + 1, spawn.pos().z, Set.of(), spawn.yaw(), 0, true);
                }
            }
            default -> {
            }
        }
    }

    /** Where the member belongs right now (their room, the boss hall, the atrium). */
    private AABB area() {
        return switch (phase) {
            case BOSS, INTERMISSION -> map.halls().get(act).area();
            case ROOMS -> group.chamber.area();
            default -> map.atriumArea();
        };
    }

    private PvpArena.Spawn home(RunPlayer member) {
        List<PvpArena.Spawn> spawns = switch (phase) {
            case BOSS, INTERMISSION -> map.halls().get(act).spawns();
            case ROOMS -> group.chamber.spawns();
            default -> map.atrium();
        };
        return spawnFor(member, spawns);
    }

    private static PvpArena.Spawn spawnFor(RunPlayer member, List<PvpArena.Spawn> spawns) {
        return spawns.get(member.spawnSlot % spawns.size());
    }

    // ---- acts and rooms ----------------------------------------------------------------------------------------

    /** The president's briefing as a cinematic in the atrium (chat for players without the pack). */
    private void brief() {
        List<ServerPlayer> viewers = new ArrayList<>();
        for (RunPlayer member : members.values()) {
            viewers.add(member.player);
        }
        List<ExamScenes.Line> lines = ExamScenes.briefingLines();
        Vec3 label = map.atriumLabel();
        Vec3 stand = new Vec3(label.x, map.atrium().getFirst().pos().y, label.z + 1.5);
        ExamScenes.play(viewers, ExamScenes.briefing(level().dimension(), stand, lines), lines, p -> { });
    }

    private void stopScenes() {
        for (RunPlayer member : members.values()) {
            ExamScenes.stop(member.player);
        }
    }

    private void startAct(int next) {
        stopScenes();
        act = next;
        phase = Phase.ROOMS;
        phaseStart = now();
        if (atriumLabels != null) {
            atriumLabels.destroy();
            atriumLabels = null;
        }
        group.plan = new LanePlan();
        group.recent.clear();
        enterRoom(group, RoomType.COMBAT);
        broadcastTitle(Component.literal((act + 1) + "막 · " + ExamRules.actName(act)).withColor(Boss.color(act)),
                Component.empty(), 10, 40, 15);
    }

    private void enterRoom(Squad squad, RoomType type) {
        encounter++;
        if (squad.fight != null) {
            squad.fight.discard();
            squad.fight = null;
        }
        squad.plan.enter(type, ward <= LanePlan.LOW_WARD, random);
        squad.room = type;
        squad.votes.clear();
        RunMap.Chamber chamber = map.pick(act, type, squad.recent, random);
        squad.chamber = chamber;
        squad.recent.remove(chamber.key());
        squad.recent.addLast(chamber.key());
        int row = squad.row();
        for (RunPlayer member : squad.members) {
            if (member.life != RunPlayer.Life.ALIVE) {
                rise(member, member.life == RunPlayer.Life.GHOST ? 0.5f : ExamRules.REVIVE_HEALTH, false);
            }
            PvpArena.Spawn spawn = spawnFor(member, chamber.spawns());
            ServerPlayer player = member.player;
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.teleportTo(level(), spawn.pos().x, spawn.pos().y, spawn.pos().z, Set.of(), spawn.yaw(), 0, true);
            title(player, Component.literal(type.title).withColor(type.color),
                    Component.literal((act + 1) + "막 " + (row + 1) + "/" + squad.rooms() + " · " + chamber.layout())
                            .withColor(0xF2EBDD), 5, 35, 10);
            sound(player, SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.3f);
        }
        doorLabels(squad, chamber);
        squad.step = Squad.Step.ROOM;
        squad.stepStart = now();
        if (type.fight) {
            squad.fight = new Room(chamber, type, act, squad.members.size(), now());
            boons.enter();
        } else {
            roomCleared(squad);
        }
    }

    private void doorLabels(Squad squad, RunMap.Chamber chamber) {
        clearDoorLabels();
        Labels labels = new Labels(level());
        TextDisplayElement[] texts = new TextDisplayElement[2];
        RoomType[] behind = squad.behind();
        for (int side = 0; side < 2; side++) {
            ElementHolder holder = labels.at(chamber.doorLabels().get(side));
            RoomType type = behind[side];
            Labels.line(holder, Component.literal((side == 0 ? "◀ " : "") + type.title + (side == 1 ? " ▶" : ""))
                    .withStyle(s -> s.withColor(type.color).withBold(true)), 1.6f, 0.35f, 0);
            texts[side] = Labels.line(holder, Component.literal(type.hint).withColor(0xF2EBDD), 0.55f, 0f, 0x90101418);
        }
        doorLabels = labels;
        doorTexts = texts;
    }

    private void clearDoorLabels() {
        if (doorLabels != null) {
            doorLabels.destroy();
            doorLabels = null;
        }
        doorTexts = null;
    }

    private void tickRoom(int now) {
        switch (group.step) {
            case ROOM -> {
                Room fight = group.fight;
                if (fight != null) {
                    fight.tick(level(), this, group, now);
                    if (wiped(group)) {
                        squadWiped(group);
                    } else if (fight.cleared()) {
                        group.fight = null;
                        roomCleared(group);
                    }
                }
            }
            case REWARD -> {
                boolean waiting = group.members.stream().anyMatch(member -> ExamGame.offer(member.player) != null);
                if (!waiting || now - group.stepStart > ExamRules.PICK_TICKS + 20) {
                    group.step = Squad.Step.VOTE;
                    group.stepStart = now;
                }
            }
            case VOTE -> vote(group, now);
        }
    }

    private boolean wiped(Squad squad) {
        for (RunPlayer member : squad.members) {
            if (member.alive() || member.selfRise && member.life == RunPlayer.Life.DOWNED) {
                return false;
            }
        }
        return !squad.members.isEmpty();
    }

    private void squadWiped(Squad squad) {
        boons.clear();
        squad.wipes++;
        if (squad.fight != null) {
            squad.fight.discard();
            squad.fight = null;
        }
        changeWard(-2, "전원 쓰러짐");
        for (RunPlayer member : squad.members) {
            rise(member, 0.5f, true);
        }
        squad.step = Squad.Step.VOTE;
        squad.stepStart = now();
        squadNotice(squad, "전멸했습니다… 보상 없이 다음 방으로 갑니다", 0xFF7A6E);
    }

    private void roomCleared(Squad squad) {
        boons.clear();
        squad.roomsCleared++;
        squad.step = Squad.Step.REWARD;
        squad.stepStart = now();
        RoomType type = squad.room;
        ExamAdmissions.Reward reward = ExamAdmissions.Reward.forRoom(type);
        admissions.roomReward(reward, squad.members);
        for (RunPlayer member : squad.members) {
            ServerPlayer player = member.player;
            if (member.life == RunPlayer.Life.DOWNED) {
                rise(member, ExamRules.REVIVE_HEALTH, true);
            }
            if (type == RoomType.REST) {
                if (member.life == RunPlayer.Life.GHOST) {
                    rise(member, 1f, true);
                }
                player.setHealth(player.getMaxHealth());
            } else if (member.alive()) {
                player.heal(player.getMaxHealth() * 0.3f);
            }
            if (type.fight) {
                sound(player, SoundEvents.PLAYER_LEVELUP, 0.6f, 1.1f);
            }
            if (reward != null) {
                offerReward(member, reward);
            }
        }
        if (type == RoomType.REST) {
            changeWard(3, "휴식");
            squadNotice(squad, "휴식: 체력 회복, 영혼 부활, 결계 +3", 0xC9A0FF);
        }
    }

    private void vote(Squad squad, int now) {
        RunMap.Chamber chamber = squad.chamber;
        int[] count = new int[2];
        int voters = 0;
        squad.votes.clear();
        for (RunPlayer member : squad.members) {
            if (!member.alive()) {
                continue;
            }
            voters++;
            for (int side = 0; side < 2; side++) {
                if (chamber.doors().get(side).inflate(0.3, 1, 0.3).contains(member.player.position())) {
                    count[side]++;
                    squad.votes.put(member.id, side);
                }
            }
        }
        TextDisplayElement[] texts = doorTexts;
        RoomType[] behind = squad.behind();
        if (texts != null) {
            for (int side = 0; side < 2; side++) {
                Component next = Component.literal(behind[side].hint + "  ·  " + count[side] + "/" + voters + "명").withColor(0xF2EBDD);
                if (!next.equals(texts[side].getText())) {
                    texts[side].setText(next);
                }
            }
        }
        int waited = now - squad.stepStart;
        int chosen = -1;
        if (voters > 0 && (count[0] == voters || count[1] == voters) && waited >= 10) {
            chosen = count[0] == voters ? 0 : 1;
        } else if (waited >= ExamRules.VOTE_TICKS) {
            if (count[0] != count[1]) {
                chosen = count[0] > count[1] ? 0 : 1;
            } else {
                chosen = random.nextInt(2);
            }
        }
        if (chosen < 0) {
            return;
        }
        RoomType next = behind[chosen];
        if (squad.plan.lastRoom() || next == RoomType.BOSS) {
            startBoss();
        } else {
            enterRoom(squad, next);
        }
    }

    // ---- the boss -------------------------------------------------------------------------------------------------

    private void startBoss() {
        encounter++;
        clearDoorLabels();
        phase = Phase.BOSS;
        phaseStart = now();
        RunMap.BossHall hall = map.halls().get(act);
        for (RunPlayer member : members.values()) {
            if (member.life != RunPlayer.Life.ALIVE) {
                rise(member, member.life == RunPlayer.Life.GHOST ? 0.5f : ExamRules.REVIVE_HEALTH, false);
            }
            PvpArena.Spawn spawn = spawnFor(member, hall.spawns());
            member.player.setDeltaMovement(Vec3.ZERO);
            member.player.resetFallDistance();
            member.player.teleportTo(level(), spawn.pos().x, spawn.pos().y, spawn.pos().z, Set.of(), spawn.yaw(), 0, true);
        }
        boss = Boss.spawn(level(), act, hall, members.size(), foeTeam(), now());
        if (boss == null) {
            MinigameTemplate.LOGGER.error("Exam run {}: the act {} boss did not spawn", instance.id(), act);
            failEncounter();
            return;
        }
        boons.enter();
        // Chat-only players keep the usual briefing window. A cinematic also waits for camera loading and its return fade.
        List<ExamScenes.Line> lines = ExamScenes.bossLines(act);
        introUntil = now() + ExamScenes.estimate(ExamScenes.BOSS_DIALOGUE_START, lines, ExamScenes.BOSS_HOLD) + 6;
        boss.hold();
        List<ServerPlayer> viewers = members.values().stream().map(member -> member.player).toList();
        List<ServerPlayer> watching = viewers.stream().filter(ExamScenes::canWatch).toList();
        Map<ServerPlayer, CameraViewSession> views = new LinkedHashMap<>();
        Set<ServerPlayer> darkened = new HashSet<>();
        PvpArena.Spawn crowd = hall.spawns().getFirst();
        var scene = ExamScenes.bossIntro(act, level().dimension(), hall.boss(), crowd.pos(), lines);
        Playback playback = ExamScenes.play(viewers, scene, lines, _ -> {}, new CinematicListener() {
            @Override
            public void onMarker(String id, int tick) {
                if (ExamScenes.BOSS_RETURN_FADE.equals(id)) {
                    views.forEach((player, view) -> {
                        if (member(player) != null && CameraViews.get(player) == view) {
                            ExamScenes.fade(player, ExamScenes.BOSS_FADE_TO_BLACK, 3, 0);
                            darkened.add(player);
                        }
                    });
                }
            }
        });
        if (playback == null) {
            return;
        }
        for (ServerPlayer player : watching) {
            CameraViewSession view = CameraViews.get(player);
            if (view != null) {
                views.put(player, view);
            }
        }
        bossIntro = playback;
        // Playback completes on the server thread, after the camera is restored. Send the next black frame in that same tick.
        playback.completion().thenAccept(result -> {
            if (bossIntro != playback) {
                return;
            }
            bossIntro = null;
            if (result.status() != Playback.Status.COMPLETED) {
                return;
            }
            for (ServerPlayer player : darkened) {
                if (member(player) != null && !player.hasDisconnected() && player.level() == level() && CameraViews.get(player) == null) {
                    ExamScenes.fade(player, 0, ExamScenes.BOSS_RETURN_HOLD, ExamScenes.BOSS_FADE_FROM_BLACK);
                    bossReveals.add(player);
                }
            }
            if (!bossReveals.isEmpty()) {
                introUntil = Math.max(introUntil, now() + ExamScenes.BOSS_RETURN_HOLD + ExamScenes.BOSS_FADE_FROM_BLACK);
            }
        });
    }

    /** The view is restored and readable. Start the boss's attacks and reveal its title. */
    private void endIntro() {
        clearBossIntro();
        if (boss != null) {
            boss.release(now() - phaseStart);
        }
        if (act == 2) {
            return;
        }
        broadcastTitle(Component.literal(Boss.title(act)).withColor(Boss.color(act)),
                Component.empty(), 10, 40, 15);
    }

    private void clearBossIntro() {
        introUntil = -1;
        Playback playback = bossIntro;
        bossIntro = null;
        if (playback != null) {
            playback.stop();
        }
        for (ServerPlayer player : List.copyOf(bossReveals)) {
            clearBossReveal(player);
        }
    }

    private void clearBossReveal(ServerPlayer player) {
        if (bossReveals.remove(player) && !player.hasDisconnected() && CameraViews.get(player) == null) {
            player.connection.send(new ClientboundClearTitlesPacket(true));
        }
    }

    /** Holds combat and admissions until the boss intro and its return to gameplay are complete. */
    boolean inIntro() {
        return introUntil >= 0;
    }

    private void tickBoss(int now) {
        Boss current = boss;
        if (current == null) {
            return;
        }
        if (act == 2) {
            current.trackModel(members.values().stream().map(m -> m.player).toList());
        }
        if (introUntil >= 0) {
            if (current.alive() && (bossIntro != null || now < introUntil)) {
                current.tickIntro(now);
                return;
            }
            endIntro();
        }
        if (now % 20 == 0) {
            StatusState state = Statuses.peek(current.mob);
            if (state != null && state.held()) {
                credit(current.mob, 2);
            }
        }
        current.tick(level(), this, now);
        if (phase != Phase.BOSS) {
            return;
        }
        if (act == 2 && !current.alive()) {
            discardAdds();
        }
        List<ServerPlayer> alive = alivePlayers();
        adds.removeIf(foe -> {
            if (!foe.alive()) {
                foe.cancel();
                return true;
            }
            return false;
        });
        for (Foe foe : adds) {
            foe.tick(level(), alive, now, this);
        }
        if (!current.alive()) {
            if (current.deathAnimationDone(now)) {
                bossDefeated();
            }
            return;
        }
        boolean risingAlone = members.values().stream().anyMatch(m -> m.selfRise && m.life == RunPlayer.Life.DOWNED);
        if (alive.isEmpty() && !members.isEmpty() && !risingAlone) {
            changeWard(-3, "전원 쓰러짐");
            if (phase == Phase.BOSS) {
                for (RunPlayer member : members.values()) {
                    rise(member, 0.5f, true);
                }
                broadcastTitle(Component.literal("다시 일어서라!").withColor(0xFFB86B),
                        Component.literal("결계 -3 · 모두 다시 일어납니다").withColor(0xF2EBDD), 5, 30, 10);
            }
        }
    }

    void failEncounter() {
        finish(false, "전투를 시작할 수 없습니다");
    }

    void summonAdds() {
        RunMap.BossHall hall = map.halls().get(act);
        int players = boss == null ? playerCount() : boss.players;
        int packSize = 2 + ExamRules.packPopulation(players) / 4;
        int active = (int) adds.stream().filter(Foe::alive).count();
        int count = Math.min(packSize, 2 * packSize - active);
        if (count <= 0) {
            return;
        }
        float health = ExamRules.foeHealth(players, act);
        float attack = ExamRules.foeAttack(players);
        for (int i = 0; i < count; i++) {
            Vec3 at = hall.adds().get(random.nextInt(hall.adds().size()));
            Foe.Kind kind = act == 0 ? (i % 2 == 0 ? Foe.Kind.BOOKWORM : Foe.Kind.INK_TURTLE)
                    : (i % 2 == 0 ? Foe.Kind.PROCTOR : Foe.Kind.WITCH);
            Burst.spawn(level(), at.add(0, 0.1, 0), Telegraph.HOSTILE_CORE, Telegraph.HOSTILE_MID, 1.4f, FLAT);
            Foe foe = Foe.spawn(level(), kind, at, health, attack, null, hall.area(), foeTeam(), now());
            if (foe != null) {
                adds.add(foe);
            }
        }
        feed(Component.literal(act == 0 ? "서고의 수호수들이 깨어났습니다." : "학장: \"감독관, 들어오게.\"").withColor(0xFFB86B));
    }

    void summonPenguins(int players) {
        RunMap.BossHall hall = map.halls().get(act);
        int population = ExamRules.packPopulation(players);
        int count = Math.min((population + 5) / 6, 3) + Math.max(0, population - ExamRules.SCALING_BASELINE) / 6;
        int encounterSize = boss == null ? playerCount() : boss.players;
        float health = ExamRules.foeHealth(encounterSize, act);
        float attack = ExamRules.foeAttack(encounterSize);
        for (int i = 0; i < count; i++) {
            double angle = i * Math.TAU / count;
            Vec3 at = hall.boss().add(7 * Math.sin(angle), 0, -7 * Math.cos(angle));
            Foe foe = Foe.spawn(level(), Foe.Kind.PENGUIN, at, health, attack, null, hall.area(), foeTeam(), now());
            if (foe != null) {
                adds.add(foe);
                Burst.spawn(level(), at.add(0, .15, 0), SpellElement.FROST, 1.6f, FLAT);
            }
        }
    }

    private void discardAdds() {
        adds.forEach(Foe::discard);
        adds.clear();
    }

    void sealBroken(boolean success) {
        if (!success) {
            changeWard(-3, "봉인 실패");
        }
    }

    private void bossDefeated() {
        boons.clear();
        clearBossIntro();
        stopScenes();
        discardAdds();
        if (boss != null) {
            boss.discard();
            boss = null;
        }
        bossesBeaten++;
        if (act + 1 < RunMap.ACTS) {
            phase = Phase.INTERMISSION;
            phaseStart = now();
            for (RunPlayer member : members.values()) {
                rise(member, 1f, member.life != RunPlayer.Life.ALIVE);
                member.player.setHealth(member.player.getMaxHealth());
                sound(member.player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
            }
            broadcastTitle(Component.literal((act + 1) + "막 통과!").withColor(0x8EE29A),
                    Component.empty(), 10, 60, 15);
        } else {
            finish(true, "입학 시험을 통과했습니다");
        }
    }

    // ---- damage and downing -------------------------------------------------------------------------------------

    /** Damage from an enemy pattern (telegraphs): ignores the half second of hit protection. */
    boolean hurt(ServerPlayer player, LivingEntity from, float amount) {
        RunPlayer member = member(player);
        if (member == null || !member.alive()) {
            return false;
        }
        if (isEnemy(from) && member.enemyDamageRoom(now()) <= 0) {
            return false;
        }
        if (boss != null && boss.mob == from) {
            amount *= boss.attackScale;
        } else {
            Foe foe = foe(from);
            if (foe != null) {
                amount *= foe.attackScale;
            }
        }
        player.setInvulnerableTime(0);
        player.damageCooldownTime = 0;
        telegraphHit = true;
        try {
            return player.hurtServer(level(), level().damageSources().mobAttack(from), amount) && member.alive();
        } finally {
            telegraphHit = false;
        }
    }

    public float scaleDirectBossDamage(ServerPlayer player, LivingEntity target, float amount) {
        return boss != null && boss.mob == target && member(player) != null ? boss.scale(amount) : amount;
    }

    /** Applies the damage window to health loss after armour, resistance and absorption. */
    public float capEnemyDamage(ServerPlayer player, DamageSource source, float amount) {
        RunPlayer member = member(player);
        if (member == null || !(source.getEntity() instanceof LivingEntity attacker) || !isEnemy(attacker) || !(amount > 0)) {
            return amount;
        }
        if (boons.caster(player) == member) {
            amount = boons.mitigate(member, attacker, amount);
        }
        return member.takeEnemyDamage(now(), Math.min(amount, player.getHealth()));
    }

    /** True while a telegraphed attack is landing: the only kind of foe hit that breaks a student's cast. */
    boolean telegraphHit() {
        return telegraphHit;
    }

    boolean allowDamage(LivingEntity entity, DamageSource source) {
        if (boss != null && boss.mob == entity && (boss.damageBlocked() || inIntro())) {
            return false;
        }
        if (entity instanceof ExamEntities.SealStone) {
            RunPlayer caster = source.getEntity() instanceof ServerPlayer player ? member(player) : null;
            return caster != null && caster.alive();
        }
        if (entity instanceof ServerPlayer player) {
            RunPlayer member = member(player);
            if (member == null) {
                return true;
            }
            if (!member.alive() || phase == Phase.BRIEFING || phase == Phase.INTERMISSION || phase == Phase.RESULTS
                    || ExamGame.godMode(player) || now() < member.graceUntil || inIntro()) {
                return false;
            }
            Entity attacker = source.getEntity();
            return !(attacker instanceof ServerPlayer) && (!isEnemy(attacker) || member.enemyDamageRoom(now()) > 0);
        }
        if (isEnemy(entity)) {
            Entity attacker = source.getEntity();
            return attacker == null || !isEnemy(attacker);
        }
        return true;
    }

    boolean allowDeath(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            return true;
        }
        RunPlayer member = member(player);
        if (member == null) {
            return true;
        }
        if (member.alive()) {
            if (member.level(Boon.PHOENIX_FEATHER) > 0 && !member.phoenixUsed) {
                member.phoenixUsed = true;
                player.setHealth(player.getMaxHealth() * 0.5f);
                postEffects.triggered(player, Boon.PHOENIX_FEATHER);
                Vec3 at = player.position();
                for (LivingEntity near : enemiesNear(at, 3.5)) {
                    Targeting.damage(level(), player, near, 12, true, null);
                }
                Burst.shockwave(level(), at.add(0, 0.2, 0), SpellElement.FIRE, 3.5f, FLAT);
                Targeting.sound(level(), at, SoundEvents.TOTEM_USE, 1f, 1.2f);
                feed(Component.literal(player.getScoreboardName() + "의 불사조의 깃이 타올랐습니다!").withColor(0xFF8A3D));
                return false;
            }
            down(member);
        } else {
            player.setHealth(1);
        }
        return false;
    }

    private void down(RunPlayer member) {
        ServerPlayer player = member.player;
        postEffects.stop(player);
        boons.clearPlayer(member);
        member.life = RunPlayer.Life.DOWNED;
        member.selfRise = alone();
        member.downUntil = now() + (member.selfRise ? ExamRules.SOLO_RISE_TICKS : ExamRules.DOWN_TICKS);
        member.reviveProgress = 0;
        player.setHealth(1);
        player.getSkillManager().terminateCasting();
        HudScreens.close(player);
        downedEffects(member);
        if (!member.selfRise) {
            feed(Component.literal(player.getScoreboardName() + " 쓰러짐").withColor(0xFF7A6E));
        }
        for (Mob mob : level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(40), m -> m.getTarget() == player)) {
            mob.setTarget(null);
        }
        sound(player, SoundEvents.PLAYER_HURT, 1, 0.6f);
    }

    private void downedEffects(RunPlayer member) {
        int ticks = Math.max(20, member.downUntil - now() + 20);
        Statuses.silence(member.player, ticks);
        member.player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 3, false, false));
        member.player.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, false, false));
    }

    private void tickDowned(RunPlayer member, int now) {
        ServerPlayer player = member.player;
        RunPlayer helper = null;
        for (RunPlayer other : members.values()) {
            if (other != member && other.alive() && other.player.isShiftKeyDown()
                    && other.player.position().distanceTo(player.position()) <= ExamRules.REVIVE_RANGE) {
                helper = other;
                break;
            }
        }
        if (helper != null) {
            member.reviveProgress += 1;
            member.reviver = helper.id;
            int needed = helper.major == School.LIGHT ? ExamRules.REVIVE_TICKS_LIGHT : ExamRules.REVIVE_TICKS;
            if (now % 4 == 0) {
                Burst.spawn(level(), player.position().add(0, 0.1, 0), SpellElement.LIGHT, 1.2f, FLAT);
                helper.player.sendOverlayMessage(Component.literal(player.getScoreboardName() + " 일으키는 중 "
                        + Math.round(100f * member.reviveProgress / needed) + "%").withColor(0xFFE08A));
            }
            if (member.reviveProgress >= needed) {
                rise(member, ExamRules.REVIVE_HEALTH, true);
                helper.add(RunPlayer.Stat.REVIVE, 1);
                if (helper.level(Boon.OATH) > 0) {
                    float shield = 4 + 2 * (helper.level(Boon.OATH) - 1);
                    Statuses.shield(player, 80, shield);
                    Statuses.shield(helper.player, 80, shield);
                    postEffects.triggered(player, Boon.OATH);
                    postEffects.triggered(helper.player, Boon.OATH);
                }
                DamagePopup.word(level(), player.position().add(0, 2.2, 0),
                        Component.literal("부활!").withStyle(s -> s.withColor(0xFFE08A).withBold(true)), 1.5f);
                feed(Component.literal(helper.player.getScoreboardName() + " → " + player.getScoreboardName() + " 부활").withColor(0xFFE08A));
            }
        } else {
            member.reviveProgress = Math.max(0, member.reviveProgress - 1);
        }
        if (member.life == RunPlayer.Life.DOWNED && now >= member.downUntil) {
            if (member.selfRise) {
                rise(member, ExamRules.REVIVE_HEALTH, false);
                changeWard(-1, player.getScoreboardName() + " 홀로 일어남");
            } else {
                ghost(member);
            }
        }
    }

    private boolean alone() {
        return members.size() == 1;
    }

    private void ghost(RunPlayer member) {
        ServerPlayer player = member.player;
        member.life = RunPlayer.Life.GHOST;
        player.removeAllEffects();
        Statuses.clear(player);
        player.setGameMode(GameType.SPECTATOR);
        player.setHealth(player.getMaxHealth());
        title(player, Component.literal("영혼이 되었습니다").withColor(0xA7AFB8),
                Component.literal("다음 방에서 되살아납니다 · 결계 -1").withColor(0xF2EBDD), 5, 40, 10);
        changeWard(-1, player.getScoreboardName() + " 영혼");
    }

    /** Back on their feet with {@code health} of their max; {@code inPlace} keeps them where they are. */
    private void rise(RunPlayer member, float health, boolean inPlace) {
        ServerPlayer player = member.player;
        boolean wasGhost = member.life == RunPlayer.Life.GHOST;
        member.life = RunPlayer.Life.ALIVE;
        member.selfRise = false;
        member.graceUntil = now() + ExamRules.RISE_GRACE_TICKS;
        member.reviveProgress = 0;
        player.removeAllEffects();
        Statuses.clear(player);
        if (wasGhost || player.isSpectator()) {
            player.setGameMode(GameType.ADVENTURE);
            if (inPlace) {
                PvpArena.Spawn spawn = home(member);
                player.teleportTo(level(), spawn.pos().x, spawn.pos().y, spawn.pos().z, Set.of(), spawn.yaw(), 0, true);
            }
        }
        player.setHealth(Math.max(1, player.getMaxHealth() * health));
    }

    void interrupted(Foe foe, @Nullable LivingEntity by) {
        DamagePopup.word(level(), foe.mob.position().add(0, foe.mob.getBbHeight() + 0.6, 0),
                Component.literal("시전 끊김!").withStyle(s -> s.withColor(0x7FE0FF).withBold(true)), 1.2f);
        if (by instanceof ServerPlayer player) {
            RunPlayer member = member(player);
            if (member != null) {
                member.add(RunPlayer.Stat.CONTROL, 3);
            }
        }
    }

    /** Every second: each held foe credits whoever froze or rooted it with a second of control. */
    private void creditControl() {
        for (Foe foe : allFoes()) {
            StatusState state = Statuses.peek(foe.mob);
            if (state != null && state.held()) {
                credit(foe.mob, 1);
            }
        }
    }

    private void credit(LivingEntity target, float amount) {
        LivingEntity by = Statuses.applier(target, Statuses.Applied.FREEZE);
        if (by == null) {
            by = Statuses.applier(target, Statuses.Applied.ROOT);
        }
        if (by instanceof ServerPlayer player) {
            RunPlayer member = member(player);
            if (member != null) {
                member.add(RunPlayer.Stat.CONTROL, amount);
            }
        }
    }

    void comboFeed(RunPlayer from, @Nullable RunPlayer partner, String reaction) {
        feed(Component.literal((partner != null ? partner.player.getScoreboardName() + " + " : "") + from.player.getScoreboardName()
                + " · " + reaction + "!").withColor(0xFFD36B));
    }

    private void changeWard(int delta, String reason) {
        if (phase == Phase.RESULTS || phase == Phase.CLOSED) {
            return;
        }
        ward = Math.max(0, ward + delta);
        feed(Component.literal("결계 " + (delta > 0 ? "+" : "") + delta + " (" + reason + ") → " + ward)
                .withColor(delta > 0 ? 0x8EE29A : 0xFF7A6E));
        for (RunPlayer member : members.values()) {
            sound(member.player, delta > 0 ? SoundEvents.BEACON_POWER_SELECT : SoundEvents.GLASS_BREAK, 0.6f, delta > 0 ? 1.4f : 0.8f);
        }
        if (ward <= 0) {
            finish(false, "결계가 무너졌습니다");
        }
    }

    // ---- rewards --------------------------------------------------------------------------------------------------

    private Set<School> equipped(RunPlayer member, boolean catchUp) {
        Set<School> out = EnumSet.noneOf(School.class);
        if (catchUp) {
            for (String id : member.runLoadout) {
                Spell spell = Spells.byId(id);
                if (spell != null) {
                    out.add(spell.school());
                }
            }
        } else {
            for (Spell spell : Loadout.all(member.player).values()) {
                out.add(spell.school());
            }
        }
        return out;
    }

    private void offerReward(RunPlayer member, ExamAdmissions.Reward reward) {
        Offer.Selection selection = rewardSelection(member, reward, random, false);
        ExamGame.offer(member.player, new Offer(selection.kind(), selection.cards(), now() + ExamRules.PICK_TICKS, true, index -> {
            if (index >= 0 && member(member.player) == member) {
                selection.apply().accept(index);
            }
        }));
    }

    Offer.Selection rewardSelection(RunPlayer member, ExamAdmissions.Reward reward, RandomGenerator draws, boolean catchUp) {
        return switch (reward) {
            case BOON -> boonSelection(member, draws, false, catchUp);
            case ELITE_BOON -> boonSelection(member, draws, true, catchUp);
            case SPELL -> spellSelection(member, draws, catchUp);
            case TRAINING -> trainingSelection(member, draws, catchUp);
        };
    }

    private Offer.Selection boonSelection(RunPlayer member, RandomGenerator draws, boolean rare, boolean catchUp) {
        List<Boon> boons = Picks.boons(draws, equipped(member, catchUp), member.boons, member.lastOffered, rare);
        member.lastOffered = boons.isEmpty() ? EnumSet.noneOf(Boon.class) : EnumSet.copyOf(boons);
        List<Offer.Card> cards = new ArrayList<>();
        for (Boon boon : boons) {
            int level = member.level(boon);
            String icon = "book_sigil_" + (boon.school != null ? boon.school.id : member.major.id);
            String rank = level == 0 ? "새 각인" : "Lv" + level + " → Lv" + (level + 1);
            String detail = boon.hasRankValues() ? rank + " · " + boon.rankLabel(level + 1)
                    : level == 0 ? rank : rank + " (" + boon.perLevel + ")";
            cards.add(new Offer.Card(boon.title, boon.rarity.title + (boon.school != null ? " · " + boon.school.title : " · 범용"),
                    boon.description, detail,
                    boon.color(), icon, boon.rarity.color));
        }
        return new Offer.Selection(Offer.Kind.BOON, cards, index -> {
            Boon boon = boons.get(index);
            if (!boon.canUpgrade(member.level(boon))) {
                return;
            }
            member.boons.merge(boon, 1, Integer::sum);
            if (boon == Boon.SCHOLAR) {
                member.addAptitude(member.major, ExamRules.SCHOLAR_APTITUDE);
            }
            postEffects.acquired(member.player, boon, catchUp);
            if (!catchUp) {
                applyHealth(member);
                squadFeed(member, member.player.getScoreboardName() + "이(가) '" + boon.title + "' 각인을 얻었습니다", boon.color());
            }
        });
    }

    private void applyHealth(RunPlayer member) {
        var health = member.player.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) {
            return;
        }
        double minus = (member.level(Boon.GLASS_CANNON) > 0 ? 6 : 0) + (member.level(Boon.OVERLOAD) > 0 ? 2 : 0);
        health.removeModifier(HEALTH_ID);
        if (minus > 0) {
            health.addTransientModifier(new AttributeModifier(HEALTH_ID, -minus, AttributeModifier.Operation.ADD_VALUE));
        }
        if (member.player.getHealth() > member.player.getMaxHealth()) {
            member.player.setHealth(member.player.getMaxHealth());
        }
    }

    private Offer.Selection spellSelection(RunPlayer member, RandomGenerator draws, boolean catchUp) {
        List<Spell> spells = Picks.spells(draws, member.owned, member.aptitude);
        if (spells.isEmpty()) {
            return boonSelection(member, draws, false, catchUp);
        }
        List<Offer.Card> cards = new ArrayList<>();
        String[] numerals = {"I", "II", "III", "IV"};
        for (Spell spell : spells) {
            int cap = member.aptitude.getOrDefault(spell.school(), 0);
            cards.add(new Offer.Card(spell.name(), spell.school().title + " " + numerals[spell.tier() - 1], spell.description(),
                    "비용 " + spell.cost() + " · 지금 적성 " + cap + (spell.cost() > cap ? " (적성이 더 필요)" : " (바로 장착 가능)"),
                    spell.school().color, "book_emblem_" + spell.spec().path, spell.cost() > cap ? 0xFFB86B : 0x8EE29A));
        }
        return new Offer.Selection(Offer.Kind.SPELL, cards, index -> {
            Spell spell = spells.get(index);
            member.owned.add(spell);
            if (catchUp) {
                member.catchUpSpells.add(spell);
                return;
            }
            String where = autoEquip(member, spell);
            member.player.sendSystemMessage(Component.literal("주문 획득: ").withColor(0xF4D58D).append(spell.title())
                    .append(Component.literal(where != null ? "  → " + where + " 키에 장착" : "  (마법서에서 장착하세요)").withColor(0xA7AFB8)));
            squadFeed(member, member.player.getScoreboardName() + "이(가) 주문 '" + spell.name() + "'을(를) 얻었습니다", spell.school().color);
        });
    }

    private @Nullable String autoEquip(RunPlayer member, Spell spell) {
        Map<SkillKey, Spell> current = Loadout.all(member.player);
        for (SkillKey key : SkillKey.values()) {
            if (!current.containsKey(key) && Loadout.set(member.player, key, spell) instanceof Loadout.Result.Ok) {
                return key.label;
            }
        }
        return null;
    }

    private Offer.Selection trainingSelection(RunPlayer member, RandomGenerator draws, boolean catchUp) {
        List<School> schools = Picks.training(draws, member.major, member.minor);
        List<Offer.Card> cards = new ArrayList<>();
        for (School school : schools) {
            int now = member.aptitude.getOrDefault(school, 0);
            int next = Math.min(School.MAX_APTITUDE, now + ExamRules.TRAINING_APTITUDE);
            cards.add(new Offer.Card(school.title + " 수련", "적성 " + now + " → " + next, school.role,
                    school == member.major ? "전공" : school == member.minor ? "부전공" : "새 분파", school.color,
                    "book_sigil_" + school.id, school.color));
        }
        return new Offer.Selection(Offer.Kind.TRAINING, cards, index -> {
            School school = schools.get(index);
            member.addAptitude(school, ExamRules.TRAINING_APTITUDE);
            if (!catchUp) {
                squadFeed(member, member.player.getScoreboardName() + "의 " + school.title + " 적성이 올랐습니다", school.color);
            }
        });
    }

    // ---- results ---------------------------------------------------------------------------------------------------

    private void finish(boolean passed, String reason) {
        if (phase == Phase.RESULTS || phase == Phase.CLOSED) {
            return;
        }
        boons.clear();
        clearBossIntro();
        postEffects.clear();
        music.clear();
        int ticks = elapsed();
        if (group.fight != null) {
            group.fight.discard();
            group.fight = null;
        }
        discardAdds();
        if (boss != null) {
            boss.discard();
            boss = null;
        }
        clearDoorLabels();
        List<Award> awards = new ArrayList<>();
        for (RunPlayer.Stat stat : RunPlayer.Stat.values()) {
            RunPlayer best = null;
            for (RunPlayer member : members.values()) {
                if (member.stat(stat) > 0 && (best == null || member.stat(stat) > best.stat(stat))) {
                    best = member;
                }
            }
            if (best != null) {
                awards.add(new Award(stat, best.player.getScoreboardName(), best.stat(stat)));
            }
        }
        String grade = ExamRules.grade(passed, ward, wardStart, ticks);
        stopScenes();
        results = new Results(passed, reason, grade, ticks, ward, wardStart, List.copyOf(awards));
        phase = Phase.RESULTS;
        phaseStart = now();
        admissions.close();
        for (RunPlayer member : members.values()) {
            ServerPlayer player = member.player;
            HudScreens.close(player);
            ExamGame.clearOffer(player);
            if (member.life != RunPlayer.Life.ALIVE) {
                rise(member, 1f, true);
            }
            int credits = earnedCredits(member, passed);
            ExamGame.addCredits(player, credits);
            sound(player, passed ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.WITHER_DEATH, 0.7f, passed ? 1 : 1.4f);
            if (!RunHud.available(player)) {
                player.sendSystemMessage(Component.literal("[입학 시험] " + (passed ? "합격" : "불합격") + " · 성적 " + grade
                        + " · " + ExamRules.clock(ticks) + " · 획득 점수 +" + credits + "\n" + reason).withColor(0xF4D58D));
            }
        }
        if (passed) {
            playVictory();
        }
        MinigameTemplate.LOGGER.info("Exam run {} finished: passed={} ({}), grade {}, {} ticks, ward {}/{}", instance.id(), passed,
                reason, grade, ticks, ward, wardStart);
    }

    private void playVictory() {
        var players = members.values().stream().map(member -> member.player).filter(p -> !p.hasDisconnected()).toList();
        var lines = ExamScenes.victoryLines();
        if (!AndlistModel.ready()) {
            players.forEach(player -> ExamScenes.chat(player, lines));
            return;
        }
        var hall = map.halls().getLast();
        Vec3 stand = hall.boss();
        Vec3 front = hall.spawns().getFirst().pos().subtract(stand).multiply(1, 0, 1).normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-front.x, front.z));
        var model = new AndlistModel(level(), stand, yaw);
        var playback = ExamScenes.play(players, ExamScenes.victory(level(), stand, front, lines), lines, _ -> {},
                new CinematicListener() {
                    @Override
                    public void onMarker(String id, int tick) {
                        if (id.equals(ExamScenes.VICTORY_JUMP)) {
                            model.play("celebrate");
                        }
                    }
                });
        if (playback != null) {
            victory = new Victory(model, playback);
            model.track(victoryViewers());
        }
    }

    private List<ServerPlayer> victoryViewers() {
        return members.values().stream().map(member -> member.player).filter(ExamScenes::watching).toList();
    }

    private void closeVictory() {
        if (victory != null) {
            victory.model().close();
            victory.playback().stop();
            victory = null;
        }
    }

    /** Ends the run: everyone back to the hub, the level is deleted once empty. */
    void close() {
        if (phase == Phase.CLOSED) {
            return;
        }
        boons.clear();
        clearBossIntro();
        postEffects.clear();
        music.clear();
        phase = Phase.CLOSED;
        closeVictory();
        admissions.close();
        instance.drain();
        for (ServerPlayer player : List.copyOf(pending)) {
            ExamGame.left(player);
        }
        pending.clear();
        for (RunPlayer member : List.copyOf(members.values())) {
            leave(member.player);
            ExamGame.left(member.player);
        }
    }

    private void cleanUp() {
        closeVictory();
        if (group.fight != null) {
            group.fight.discard();
            group.fight = null;
        }
        discardAdds();
        if (boss != null) {
            boss.discard();
            boss = null;
        }
        clearDoorLabels();
        if (atriumLabels != null) {
            atriumLabels.destroy();
        }
        var scoreboard = server.getScoreboard();
        for (PlayerTeam t : new PlayerTeam[]{team, foeTeam}) {
            if (t != null && scoreboard.getPlayerTeam(t.getName()) == t) {
                scoreboard.removePlayerTeam(t);
            }
        }
        team = null;
        foeTeam = null;
    }

    private void createTeams() {
        var scoreboard = server.getScoreboard();
        String id = instance.id().toString().substring(0, 8);
        team = team(scoreboard, "msx" + id, "수험생", TeamColor.GOLD);
        foeTeam = team(scoreboard, "msf" + id, "시험", TeamColor.RED);
        // Students walk through each other but not through foes, or melee foes end up standing inside them.
        team.setCollisionRule(Team.CollisionRule.PUSH_OTHER_TEAMS);
        foeTeam.setCollisionRule(Team.CollisionRule.PUSH_OTHER_TEAMS);
    }

    private static PlayerTeam team(net.minecraft.world.scores.Scoreboard scoreboard, String name, String display, TeamColor color) {
        PlayerTeam old = scoreboard.getPlayerTeam(name);
        if (old != null) {
            scoreboard.removePlayerTeam(old);
        }
        PlayerTeam created = scoreboard.addPlayerTeam(name);
        created.setDisplayName(Component.literal(display));
        created.setColor(Optional.of(color));
        created.setAllowFriendlyFire(false);
        created.setSeeFriendlyInvisibles(true);
        created.setCollisionRule(Team.CollisionRule.NEVER);
        return created;
    }

    // ---- operator shortcuts (QA) ------------------------------------------------------------------------------------

    void setWard(int value) {
        ward = Math.max(0, value);
        if (ward <= 0) {
            finish(false, "결계가 무너졌습니다");
        }
    }

    /** Moves the run one step on: the briefing ends, every room is cleared or left, the boss falls. */
    boolean skip() {
        switch (phase) {
            case BRIEFING -> startAct(0);
            case INTERMISSION -> startAct(act + 1);
            case ROOMS -> {
                switch (group.step) {
                    case ROOM -> {
                        if (group.fight != null) {
                            group.fight.discard();
                            group.fight = null;
                        }
                        roomCleared(group);
                    }
                    case REWARD -> {
                        for (RunPlayer member : group.members) {
                            ExamGame.clearOffer(member.player);
                        }
                        group.step = Squad.Step.VOTE;
                        group.stepStart = now() - ExamRules.VOTE_TICKS;
                    }
                    case VOTE -> group.stepStart = now() - ExamRules.VOTE_TICKS;
                }
            }
            case BOSS -> {
                if (boss != null) {
                    boss.mob.setHealth(0);
                    boss.mob.discard();
                }
                bossDefeated();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    // ---- messages -------------------------------------------------------------------------------------------------

    void feed(Component text) {
        feed.add(new FeedLine(text, now() + 20 * 6));
        while (feed.size() > 5) {
            feed.removeFirst();
        }
    }

    private void squadFeed(RunPlayer member, String text, int color) {
        Squad squad = member.squad;
        if (squad == null) {
            return;
        }
        for (RunPlayer other : squad.members) {
            if (other != member) {
                other.player.sendSystemMessage(Component.literal(text).withColor(color));
            }
        }
    }

    void squadNotice(Squad squad, String text, int color) {
        for (RunPlayer member : squad.members) {
            member.player.sendOverlayMessage(Component.literal(text).withColor(color));
        }
    }

    void broadcastTitle(Component title, Component subtitle, int in, int stay, int out) {
        for (RunPlayer member : members.values()) {
            title(member.player, title, subtitle, in, stay, out);
        }
    }

    static void title(ServerPlayer player, Component title, Component subtitle, int in, int stay, int out) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
        player.connection.send(new ClientboundSetTitleTextPacket(title));
        player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
    }

    static void sound(ServerPlayer player, SoundEvent event, float volume, float pitch) {
        if (!player.hasDisconnected()) {
            player.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(event), SoundSource.MASTER,
                    player.getX(), player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
        }
    }

    static void sound(ServerPlayer player, net.minecraft.core.Holder<SoundEvent> event, float volume, float pitch) {
        sound(player, event.value(), volume, pitch);
    }
}
