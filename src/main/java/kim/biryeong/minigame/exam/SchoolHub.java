package kim.biryeong.minigame.exam;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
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
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import kim.biryeong.minigame.pvp.PvpArena;
import kim.biryeong.minigame.pvp.PvpKit;
import kim.biryeong.minigame.pvp.PvpLobbyMap;
import kim.biryeong.minigame.pvp.TrainingDummy;
import kim.biryeong.minigamelib.cinematic.CinematicListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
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
import xyz.nucleoid.map_templates.BlockBounds;

/**
 * The magic school hub "아스트랄 마법학교": where everyone arrives. Nobody can be hurt here and every spell works;
 * the practice yard's dummies measure damage, the library altar opens the spell book, the student council
 * president ({@link HubNpc}) sets your major. When an operator opens the exam, everyone here watches the opening
 * ceremony ({@link #ceremony()}) and ends up in front of the president; afterwards walking into the exam gate marks you
 * ready (or puts you straight into a running exam). Stays open until the server stops.
 */
public final class SchoolHub {
    static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782, OK = 0x8EE29A;
    private static final String PREFIX = "magicalschool_hub_";
    private static final int GATE_RETRY = 60;

    private final GameInstance instance;
    private final HubMap map;
    private final MinecraftServer server;
    private final Set<ServerPlayer> members = new LinkedHashSet<>();
    private final Set<ServerPlayer> pending = new LinkedHashSet<>();
    private final List<TrainingDummy> dummies = new ArrayList<>();
    private final Map<UUID, Integer> gateTried = new HashMap<>();
    private final Set<UUID> sneaking = new HashSet<>();
    /** Who has watched this session's opening ceremony; latecomers get it on arrival ({@link #ceremonyDue}). */
    private final Set<UUID> sawCeremony = new HashSet<>();
    private final Map<ServerPlayer, Integer> ceremonyDue = new HashMap<>();
    private final HubNpc npc;
    private @Nullable Labels labels;
    private @Nullable GateScene gate;
    private @Nullable PlayerTeam team;
    private boolean ready;
    private boolean closed;

    private SchoolHub(GameInstance instance, HubMap map, MinecraftServer server) {
        this.instance = instance;
        this.map = map;
        this.server = server;
        this.npc = new HubNpc(map.npc(), map.npcYaw());
    }

    static Optional<SchoolHub> open(MinecraftServer server, InstanceManager manager, HubMap map) {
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
                .setGameRule(GameRules.RANDOM_TICK_SPEED, 0)
                .setGameRule(GameRules.SHOW_DEATH_MESSAGES, false);
        // The first camera looks back from beyond the school map. Its 3×3 chunk neighborhood should already be live.
        BlockPos opening = BlockPos.containing(ExamScenes.ceremonyOpening(map));
        BlockBounds warmup = map.bounds().union(BlockBounds.of(opening.offset(-16, 0, -16), opening.offset(16, 0, 16)));
        return manager.open(server, config, warmup, 40 * 20).map(instance -> {
            SchoolHub hub = new SchoolHub(instance, map, server);
            instance.own(hub::cleanUp);
            return hub;
        });
    }

    public ServerLevel level() {
        return instance.level();
    }

    public GameInstance instance() {
        return instance;
    }

    public HubMap map() {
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

    public List<TrainingDummy> dummies() {
        return List.copyOf(dummies);
    }

    public HubNpc npc() {
        return npc;
    }

    int memberCount() {
        return members.size();
    }

    List<ServerPlayer> members() {
        return List.copyOf(members);
    }

    private @Nullable TrainingDummy dummy(Entity entity) {
        for (TrainingDummy dummy : dummies) {
            if (dummy.is(entity)) {
                return dummy;
            }
        }
        return null;
    }

    private int now() {
        return server.getTickCount();
    }

    // ---- entering and leaving --------------------------------------------------------------------------------

    void queue(ServerPlayer player) {
        if (!ready) {
            pending.add(player);
            player.sendSystemMessage(Component.literal("마법학교를 준비하는 중입니다…").withColor(MUTED));
        } else {
            enter(player, true);
        }
    }

    boolean enter(ServerPlayer player, boolean welcome) {
        if (closed || player.hasDisconnected()) {
            return false;
        }
        if (isMember(player) && player.level() == level()) {
            return true;
        }
        pending.remove(player);
        ExamGame.returns().save(player);
        HudScreens.close(player);
        SpellBook.closeIfOpen(player);
        player.stopRiding();
        player.closeContainer();
        player.setCamera(player);
        player.getSkillManager().terminateCasting();
        Statuses.clear(player);
        player.removeAllEffects();
        if (!toSpawn(player)) {
            if (welcome) {
                ExamGame.returns().restore(player);
                player.sendSystemMessage(Component.literal("마법학교로 이동하지 못했습니다.").withColor(0xFF7A6E));
            }
            return false;
        }
        PvpKit.give(player);
        members.add(player);
        if (team != null) {
            server.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        if (welcome) {
            ExamRun.title(player, Component.literal(map.name()).withColor(GOLD), Component.empty(), 10, 40, 15);
        }
        ExamRun.sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        if (ExamGame.isOpen() && !sawCeremony.contains(player.getUUID())) {
            // Arrived after the exam opened: their own ceremony once the school has loaded around them.
            ceremonyDue.put(player, now() + 40);
        }
        return true;
    }

    // ---- the opening ceremony -------------------------------------------------------------------------------------

    /** The exam opened: everyone here watches the ceremony together. */
    void ceremony() {
        sawCeremony.clear();
        ceremonyDue.clear();
        ceremony(List.copyOf(members));
    }

    /** The session ended (left or closed): the next opening shows the ceremony again. */
    void sessionClosed() {
        sawCeremony.clear();
        ceremonyDue.clear();
    }

    /**
     * Lines the viewers up in the hall's aisle in front of the president (the camera is away while they move) and
     * plays the ceremony; it ends with them looking at her. Players without the pack read it in chat, already there.
     */
    private void ceremony(List<ServerPlayer> viewers) {
        List<ServerPlayer> watch = new ArrayList<>();
        for (ServerPlayer player : viewers) {
            if (!members.contains(player) || player.hasDisconnected()) {
                continue;
            }
            ExamScenes.stop(player);
            HudScreens.close(player);
            SpellBook.closeIfOpen(player);
            player.closeContainer();
            player.getSkillManager().terminateCasting();
            PvpArena.Spawn spot = freeGreetSpot(watch);
            player.setDeltaMovement(Vec3.ZERO);
            player.teleportTo(level(), spot.pos().x, spot.pos().y, spot.pos().z, Set.of(), spot.yaw(), 0, true);
            sawCeremony.add(player.getUUID());
            ceremonyDue.remove(player);
            ExamRun.sound(player, SoundEvents.BELL_BLOCK, 1f, 0.8f);
            watch.add(player);
        }
        if (watch.isEmpty()) {
            return;
        }
        List<ExamScenes.Line> lines = ExamScenes.ceremonyLines();
        List<ExamScenes.Line> chat = new ArrayList<>();
        chat.add(ExamScenes.CEREMONY_NARRATION);
        chat.addAll(lines);
        ExamScenes.play(watch, ExamScenes.ceremony(level().dimension(), map, lines), chat, this::afterCeremony,
                CinematicListener.NONE, player -> {
                    if (ExamGame.isOpen() && members.contains(player) && player.level() == level()) {
                        ExamScenes.chat(player, chat);
                        afterCeremony(player);
                    }
                });
    }

    /** The first greeting spot nobody (already placed or standing there) takes. */
    private PvpArena.Spawn freeGreetSpot(List<ServerPlayer> placed) {
        List<PvpArena.Spawn> spots = map.greet();
        for (PvpArena.Spawn spot : spots) {
            boolean taken = false;
            for (ServerPlayer other : members) {
                if (other.level() == level() && other.position().distanceToSqr(spot.pos()) < 0.5) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return spot;
            }
        }
        return spots.get(placed.size() % spots.size());
    }

    private void afterCeremony(ServerPlayer player) {
        if (!members.contains(player) || player.hasDisconnected()) {
            return;
        }
        ExamRun.title(player, Component.literal("입학 시험 개회").withColor(GOLD),
                Component.empty(), 5, 40, 15);
    }

    private boolean toSpawn(ServerPlayer player) {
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

    void forget(ServerPlayer player) {
        pending.remove(player);
        if (!members.remove(player)) {
            return;
        }
        gateTried.remove(player.getUUID());
        sneaking.remove(player.getUUID());
        ceremonyDue.remove(player);
        HudCanvas.clear(player, PREFIX);
        if (team != null && team.getPlayers().contains(player.getScoreboardName())) {
            server.getScoreboard().removePlayerFromTeam(player.getScoreboardName(), team);
        }
    }

    void stop() {
        if (closed) {
            return;
        }
        closed = true;
        instance.drain();
        pending.clear();
        for (ServerPlayer player : List.copyOf(members)) {
            forget(player);
            ExamGame.returns().restore(player);
        }
    }

    // ---- tick -------------------------------------------------------------------------------------------------

    void tick() {
        if (closed) {
            for (ServerPlayer player : List.copyOf(level().players())) {
                ExamGame.sendHome(player);
            }
            return;
        }
        if (!ready) {
            prepare();
            return;
        }
        int now = now();
        for (ServerPlayer player : List.copyOf(members)) {
            if (player.hasDisconnected() || player.isRemoved()) {
                forget(player);
            } else if (player.level() != level()) {
                forget(player);
                if (!ExamGame.elsewhereInGame(player)) {
                    ExamGame.returns().restore(player);
                }
            }
        }
        for (ServerPlayer player : List.copyOf(level().players())) {
            if (!members.contains(player)) {
                ExamGame.sendHome(player);
            }
        }
        for (ServerPlayer player : List.copyOf(members)) {
            tickMember(player, now);
        }
        if (!ceremonyDue.isEmpty()) {
            List<ServerPlayer> due = new ArrayList<>();
            for (var entry : List.copyOf(ceremonyDue.entrySet())) {
                ServerPlayer player = entry.getKey();
                if (!ExamGame.isOpen() || !members.contains(player)) {
                    ceremonyDue.remove(player);
                } else if (now >= entry.getValue() && !ExamScenes.watching(player) && !HudScreens.active(player)) {
                    due.add(player);
                }
            }
            ceremony(due);
        }
        if (gate != null) {
            ExamRun current = ExamGame.run();
            gate.active = ExamGame.isOpen() || current != null && current.accepting();
        }
        for (TrainingDummy dummy : dummies) {
            dummy.tick(level(), now);
        }
        npc.tick(List.copyOf(members));
        if (now % 20 == 0) {
            for (var item : level().getEntities(EntityTypes.ITEM, e -> true)) {
                item.discard();
            }
            for (var orb : level().getEntities(EntityTypes.EXPERIENCE_ORB, e -> true)) {
                orb.discard();
            }
        }
        if (labels != null) {
            labels.tick();
        }
        if (npc.entity() == null || npc.entity().isRemoved()) {
            npc.spawn(level(), team != null ? team.getName() : null);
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
            npc.spawn(level(), team != null ? team.getName() : null);
            decorate();
            for (ServerPlayer player : List.copyOf(pending)) {
                pending.remove(player);
                if (!player.hasDisconnected() && player.isAlive()) {
                    enter(player, true);
                }
            }
            MinigameTemplate.LOGGER.info("Magic school hub {} is open", instance.id());
        } else if (instance.preparer().timedOut()) {
            MinigameTemplate.LOGGER.error("Magic school hub {} did not load in time", instance.id());
            for (ServerPlayer player : List.copyOf(pending)) {
                player.sendSystemMessage(Component.literal("마법학교를 준비하지 못했습니다. 다시 시도하세요.").withColor(0xFF7A6E));
                ExamGame.returns().restore(player);
            }
            pending.clear();
            stop();
        }
    }

    private void decorate() {
        Labels out = new Labels(level());
        ElementHolder title = out.at(map.title().add(0, 0.6, 0));
        Labels.line(title, Component.literal(map.name()).withStyle(s -> s.withColor(GOLD).withBold(true)), 3f, 0.45f, 0);
        Labels.line(title, Component.literal("ASTRAL ACADEMY OF MAGIC").withColor(MUTED), 1.0f, -0.1f, 0);
        ElementHolder gateHolder = out.at(map.gateLabel());
        Labels.line(gateHolder, Component.literal("✦  시험의 문  ✦").withStyle(s -> s.withColor(0xD08BFF).withBold(true)), 2.4f, 0.5f, 0);
        ElementHolder hall = out.at(map.hallLabel());
        Labels.line(hall, Component.literal("대강당").withStyle(s -> s.withColor(GOLD).withBold(true)), 1.6f, 0.3f, 0);
        Labels.line(hall, Component.literal("학생회장 · 시험의 문").withColor(IVORY), 0.7f, 0, 0x80101418);
        ElementHolder book = out.at(map.bookLabel());
        Labels.line(book, Component.literal("마법서 제단").withStyle(s -> s.withColor(GOLD).withBold(true)), 1.4f, 0.25f, 0);
        ElementHolder range = out.at(map.rangeLabel());
        Labels.line(range, Component.literal("실기 연습장").withStyle(s -> s.withColor(GOLD).withBold(true)), 1.6f, 0.4f, 0);
        labels = out;
        AABB g = map.gate();
        gate = new GateScene(level(), new Vec3(g.getCenter().x, g.minY + (g.maxY - g.minY) * 0.45, g.maxZ - 0.3), (float) Math.min(g.getXsize(), g.getYsize()));
        gate.start();
    }

    private void tickMember(ServerPlayer player, int now) {
        if (player.getY() < map.killY()) {
            toSpawn(player);
            player.sendOverlayMessage(Component.literal("섬 밖으로 떨어져 안뜰로 돌아왔습니다").withColor(MUTED));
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
        int hintColor = OK;
        boolean queued = ExamGame.isReady(player);
        if (ExamScenes.watching(player)) {
            // The ceremony moves the camera away from the player's body.
            render(player, null, hintColor);
            return;
        }
        boolean down = player.isShiftKeyDown();
        boolean pressed = down && sneaking.add(player.getUUID());
        if (!down) {
            sneaking.remove(player.getUUID());
        }
        if (map.gate().contains(pos)) {
            Integer tried = gateTried.get(player.getUUID());
            if (!queued && (tried == null || now - tried >= GATE_RETRY)) {
                gateTried.put(player.getUUID(), now);
                ExamGame.enterGate(player);
                if (members.contains(player) && player.level() == level()) {
                    // Ready (or turned away): step back out of the gate so the next walk-in is a fresh decision.
                    Vec3 back = new Vec3(pos.x, pos.y, map.gate().maxZ + 3.5);
                    player.teleportTo(level(), back.x, back.y, back.z, Set.of(), 0, player.getXRot(), true);
                }
                return;
            }
        } else {
            gateTried.remove(player.getUUID());
        }
        if (queued) {
            hint = "준비 완료 · /시험 취소";
            hintColor = GOLD;
        }
        if (npc.near(player)) {
            hint = "웅크려 대화하기 · Shift";
            hintColor = GOLD;
            if (pressed && !HudScreens.active(player) && !ExamScenes.watching(player)) {
                npc.talk(player);
            }
        } else if (map.gate().inflate(3, 1, 6).contains(pos) && !queued) {
            ExamRun current = ExamGame.run();
            if (ExamGame.isOpen()) {
                hint = "문에 들어서면 준비 완료";
                hintColor = 0xD08BFF;
            } else if (current != null && current.accepting()) {
                hint = "문에 들어서면 합류";
                hintColor = 0xD08BFF;
            } else {
                hint = "시험의 문이 닫혀 있습니다";
                hintColor = MUTED;
            }
        } else if (map.book().inflate(1, 0.5, 1).contains(pos)) {
            hint = "웅크려 마법서 열기 · Shift";
            if (pressed && !HudScreens.active(player)) {
                SpellBook.show(player, false);
            }
        }
        render(player, hint, hintColor);
    }

    private void render(ServerPlayer player, @Nullable String hint, int hintColor) {
        if (!PolymerResourcePackUtils.hasMainPack(player.connection) || HudScreens.style() == null) {
            if (now() % 40 == 0) {
                String text = ExamGame.isReady(player) ? ExamGame.status() + " · /시험 취소"
                        : hint != null ? hint : ExamGame.status();
                player.sendOverlayMessage(Component.literal(text).withColor(hint != null ? hintColor : GOLD));
            }
            return;
        }
        if (HudScreens.active(player) || ExamScenes.watching(player)) {
            // Full-screen menus and cinematic dialogue own the screen; the hub panels would sit over them.
            HudCanvas.clear(player, PREFIX);
            return;
        }
        HudCanvas c = new HudCanvas(player, PREFIX, HudScreens.style());
        c.image("plate", "book_pvp_score", 960, 62, 704, 96, 80, 0xC9B68A);
        c.label("title", map.name(), UiFont.TITLE, 960, 52, 1, GOLD, Align.CENTER, 90);
        c.label("sub", "무적 · 주문 연습 가능", UiFont.SMALL, 960, 84, 1, MUTED, Align.CENTER, 90);
        c.label("status", ExamGame.status(), UiFont.SMALL, 960, 126, 1, IVORY, Align.CENTER, 90);
        if (hint != null) {
            c.label("hint", hint, UiFont.BODY, 960, 640, 1, hintColor, Align.CENTER, 90);
        }
        c.label("way_title", "길잡이", UiFont.BODY, 60, 44, 1, GOLD, Align.LEFT, 90);
        c.rect("way_rule", 150, 66, 180, 2, 82, 0x6E5A3A);
        School major = ExamGame.major(player);
        School minor = ExamGame.minor(player, major);
        String[][] rows = {{"북쪽", "대강당 · 학생회장 · 시험의 문"}, {"동쪽", "실기 연습장 · 허수아비"}, {"서쪽", "서고 · 마법서 제단"},
                {"전공", major.title + " / 부전공 " + minor.title + (ExamGame.hasMajor(player) ? "" : " (기본값)")},
                {"점수", ExamGame.credits(player) + "점"}};
        for (int i = 0; i < rows.length; i++) {
            float y = 92 + i * 30;
            c.label("way_k" + i, rows[i][0], UiFont.SMALL, 60, y, 1, IVORY, Align.LEFT, 90);
            c.label("way_v" + i, rows[i][1], UiFont.SMALL, 170, y, 1, i == 3 ? major.color : MUTED, Align.LEFT, 90);
        }
        if (ExamGame.isOpen()) {
            // The ready check, top right: who has walked into the gate.
            List<ServerPlayer> everyone = members();
            int ready = 0;
            for (ServerPlayer other : everyone) {
                if (ExamGame.isReady(other)) {
                    ready++;
                }
            }
            c.label("ready_title", "입학 시험 준비", UiFont.BODY, 1860, 44, 1, GOLD, Align.RIGHT, 90);
            c.rect("ready_rule", 1770, 66, 180, 2, 82, 0x6E5A3A);
            c.label("ready_count", ready + " / " + everyone.size() + "명 준비", UiFont.SMALL, 1860, 92, 1,
                    ready == everyone.size() ? OK : IVORY, Align.RIGHT, 90);
            int shown = Math.min(everyone.size(), 20);
            for (int i = 0; i < shown; i++) {
                ServerPlayer other = everyone.get(i);
                boolean on = ExamGame.isReady(other);
                c.label("ready_p" + i, (on ? "● " : "○ ") + other.getScoreboardName(), UiFont.SMALL, 1860, 122 + i * 26, 1,
                        on ? GOLD : DIM, Align.RIGHT, 90);
            }
        }
        c.finish();
    }

    // ---- damage ----------------------------------------------------------------------------------------------

    boolean allowDamage(Entity entity) {
        return dummy(entity) != null;
    }

    void damaged(Entity entity, DamageSource source, float taken) {
        TrainingDummy dummy = dummy(entity);
        if (dummy != null) {
            dummy.hit(level(), source, taken, now());
        }
    }

    boolean allowDeath(Entity entity) {
        TrainingDummy dummy = dummy(entity);
        if (dummy != null) {
            dummy.refuseDeath();
        } else if (entity instanceof ServerPlayer player) {
            player.setHealth(player.getMaxHealth());
        }
        return false;
    }

    private void createTeam() {
        var scoreboard = server.getScoreboard();
        String name = "msh" + instance.id().toString().substring(0, 8);
        PlayerTeam old = scoreboard.getPlayerTeam(name);
        if (old != null) {
            scoreboard.removePlayerTeam(old);
        }
        PlayerTeam created = scoreboard.addPlayerTeam(name);
        created.setDisplayName(Component.literal("마법학교"));
        created.setColor(Optional.of(TeamColor.GOLD));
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
        npc.discard();
        if (labels != null) {
            labels.destroy();
            labels = null;
        }
        if (gate != null) {
            gate.discard();
            gate = null;
        }
        if (team != null) {
            var scoreboard = server.getScoreboard();
            if (scoreboard.getPlayerTeam(team.getName()) == team) {
                scoreboard.removePlayerTeam(team);
            }
            team = null;
        }
    }

    /** Two counter-rotating circles filling the exam gate. */
    private static final class GateScene extends SpriteScene {
        private static final Frame FACING = Frame.facing(new Vec3(0, 0, 1));
        private final float size;
        private final SpriteLayer outer;
        private final SpriteLayer inner;
        private final SpriteLayer glow;
        /** Open (the exam takes players): full circles. Closed: a dim, slow outer ring. Eased in between. */
        boolean active;
        private float power;

        GateScene(ServerLevel level, Vec3 at, float size) {
            super(level, at);
            this.size = size;
            outer = plane("circle_void_outer", 0xC04CFF, SMOOTH);
            inner = plane("circle_light_inner", 0xFFE08A, SMOOTH);
            glow = plane("glow", 0x9A5CFF, SMOOTH);
        }

        @Override
        protected boolean update() {
            power += ((active ? 1 : 0) - power) * 0.06f;
            float pulse = 1 + 0.04f * power * (float) Math.sin(age * 0.12);
            float turn = 0.006f + 0.014f * power;
            outer.pose(Vec3.ZERO, FACING.orientation(), age * turn, size * pulse, size * pulse, 0.3f + 0.65f * power);
            float core = size * 0.62f * (0.4f + 0.6f * power);
            inner.pose(new Vec3(0, 0, 0.05), FACING.orientation(), -age * 0.035f, core, core, 0.9f * power);
            glow.pose(new Vec3(0, 0, -0.05), FACING.orientation(), 0, size * 1.2f, size * 1.2f, 0.12f + 0.33f * power);
            return true;
        }
    }
}
