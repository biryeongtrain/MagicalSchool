package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import eu.pb4.polymer.core.api.entity.PolymerEntity;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.minigame.instance.ReturnPoint;
import kim.biryeong.minigame.magic.hud.SpellHud;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Budget;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import kim.biryeong.minigame.pvp.PvpKit;
import kim.biryeong.minigame.pvp.TrainingDummy;
import kim.biryeong.minigamelib.cinematic.CameraViewSession;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import kim.biryeong.minigamelib.cinematic.CinematicData;
import kim.biryeong.minigamelib.displayhud.DisplayHud;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.AbstractIllager.IllagerArmPose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.MapTemplate;

/**
 * The magic school and the exam on real temporary levels: the shipped templates, the hub (safe, dummies, the
 * student council president, the gate queue) and one run driven through its steps with a growing group of test players
 * (briefing, a room fight, a boon, a door vote, a late join, being downed and revived, a combo reaction, the boss,
 * the results and the way back). One sequence because the hub and the run are shared by the server.
 */
public final class ExamGameTest {
    private static final int LONG = 2400;
    private static final int MAP_SPAWN_POINTS = 20;
    private static final int LARGE_PARTY = 34;
    private static int playerCount;

    private static ServerPlayer namedPlayer(GameTestHelper helper) {
        return namedPlayer(helper, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "exam-test-" + ++playerCount));
    }

    private static ServerPlayer namedPlayer(GameTestHelper helper, com.mojang.authlib.GameProfile profile) {
        var server = helper.getLevel().getServer();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void clientLoaded(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            player.hasChangedDimension();
            player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        }
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            org.slf4j.LoggerFactory.getLogger("EXAMCHECK").warn("check failed: {}", message);
            helper.fail(message);
        }
    }

    private static void checkDaylight(GameTestHelper helper, ServerLevel level) {
        var clock = level.clockManager().getInstance(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD));
        check(helper, clock.totalTicks() == 6000 && clock.isPaused(), "the temporary level is not locked at noon");
        check(helper, !level.getGameRules().get(GameRules.ADVANCE_WEATHER)
                && !level.getWeatherData().isRaining() && !level.getWeatherData().isThundering(),
                "the temporary level does not have fixed clear weather");
    }

    private static List<ChunkPos> ceremonyChunks(CameraViewSession camera, boolean opening) {
        ChunkPos center = ChunkPos.containing(BlockPos.containing(camera.position()));
        int radius = CameraViews.viewDistance(camera.player(), camera.level());
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if ((Math.max(Math.abs(x), Math.abs(z)) <= 1) == opening) {
                    chunks.add(new ChunkPos(center.x() + x, center.z() + z));
                }
            }
        }
        return chunks;
    }

    private static void checkNpcConversation(GameTestHelper helper, SchoolHub hub, ServerPlayer player) {
        Vec3 original = player.position();
        float yaw = player.getYRot(), pitch = player.getXRot();
        School originalMajor = ExamGame.major(player), originalMinor = ExamGame.minor(player, originalMajor);
        Vec3 front = hub.map().npc().add(Vec3.directionFromRotation(0, hub.map().npcYaw()).scale(2));
        player.teleportTo(hub.level(), front.x, front.y, front.z, Set.of(), yaw, pitch, true);
        var pack = PolymerResourcePackUtils.getMainUuid();
        player.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                pack, ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        try {
            hub.npc().talk(player);
            var screen = HudScreens.current(player);
            check(helper, screen instanceof TalkScreen && !ExamScenes.watching(player) && player.getCamera() == player,
                    "the NPC did not open the topics immediately in the player's existing view");
            check(helper, DisplayHud.getHud(player, "magicalschool_talk_portrait") != null
                    && HudScreens.qaTargets(player).size() == 5, "the portrait or topics were missing from the first frame");
            HudScreens.hotbar(player, 0);
            check(helper, HudScreens.current(player) == screen && !ExamScenes.watching(player)
                    && DisplayHud.getHud(player, "magicalschool_talk_reply1") != null, "the exam explanation did not appear inline");
            HudScreens.hotbar(player, 2);
            Offer major = ExamGame.offer(player);
            check(helper, major != null && major.kind == Offer.Kind.MAJOR && HudScreens.current(player) instanceof CardScreen,
                    "topic three did not open the major selection");
            HudScreens.hotbar(player, 2);
            HudScreens.qaClick(player, "card2");
            check(helper, ExamGame.offer(player) == major, "input carried over into the newly opened major cards");
            check(helper, ExamGame.pick(player, 1) == 1, "the explicit major choice did not register");
            Offer minor = ExamGame.offer(player);
            check(helper, minor != null && minor.kind == Offer.Kind.MINOR && HudScreens.current(player) instanceof CardScreen cards
                    && cards.presents(minor), "the major choice closed the new minor cards");
            HudScreens.hotbar(player, 2);
            check(helper, ExamGame.offer(player) == minor, "input carried over into the newly opened minor cards");
            check(helper, ExamGame.pick(player, 3) == 1 && ExamGame.major(player) == School.FIRE
                    && ExamGame.minor(player, School.FIRE) == School.STORM, "the major and minor were not saved");
        } finally {
            ExamGame.clearOffer(player);
            ExamGame.setMajor(player, originalMajor, originalMinor);
            HudScreens.close(player);
            player.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                    pack, ServerboundResourcePackPacket.Action.DISCARDED));
            player.teleportTo(hub.level(), original.x, original.y, original.z, Set.of(), yaw, pitch, true);
        }
    }

    private static void skipCatchUp(ServerPlayer player) {
        var offer = ExamGame.offer(player);
        if (offer != null && offer.progress != null) {
            ExamGame.pick(player, 0);
        }
    }

    private static void expectAndlistCast(GameTestHelper helper, AndlistPatterns.Pattern pattern, boolean released) {
        var boss = (ExamEntities.Andlist) ExamGame.run().boss().mob;
        var cast = boss.fight.activeCast();
        helper.assertTrue(cast != null && cast.pattern == pattern && cast.released() == released,
                "waiting for Andlist: " + pattern + " release=" + released);
    }

    private static void placeForAndlistAttack(ServerPlayer player, ExamRun run, Vec3 at) {
        run.member(player).graceUntil = 0;
        player.setHealth(player.getMaxHealth());
        player.teleportTo(run.level(), at.x, at.y, at.z, Set.of(), 0, 0, true);
    }

    private static boolean lostHealth(ServerPlayer player, float before, float damage) {
        return Math.abs(player.getHealth() - (before - damage)) < .01f;
    }

    private static boolean standable(MapTemplate template, Vec3 at) {
        BlockPos feet = BlockPos.containing(at);
        return template.getBlockState(feet).isAir() && template.getBlockState(feet.above()).isAir()
                && !template.getBlockState(feet.below()).isAir();
    }

    private static boolean hasRoomFloor(RunMap run, RunMap.Chamber chamber, int x, int z) {
        BlockPos floor = BlockPos.containing(chamber.area().minX - 1 + x, chamber.area().minY - 1, chamber.area().minZ - 1 + z);
        return !run.template().getBlockState(floor).isAir();
    }

    private static void checkCameraPath(GameTestHelper helper, MapTemplate template, CinematicData.ResolvedScene scene) {
        var clips = scene.scene().cameras();
        check(helper, clips.size() == 1, scene.scene().id() + " has a hard cut in its movement");
        var frames = scene.cameras().get(clips.getFirst().track()).keyframes();
        var previous = frames.getFirst();
        for (double tick = 0.5; tick <= frames.getLast().tick(); tick += 0.5) {
            var frame = CinematicData.sample(frames, tick);
            BlockPos block = BlockPos.containing(frame.x(), frame.y(), frame.z());
            check(helper, template.getBlockState(block).getCollisionShape(EmptyBlockGetter.INSTANCE, block).isEmpty(),
                    scene.scene().id() + " camera intersects a block at tick " + tick + " at " + block);
            double step = Mth.length(frame.x() - previous.x(), frame.y() - previous.y(), frame.z() - previous.z());
            check(helper, step <= 0.5 && Math.abs(Mth.wrapDegrees(frame.yaw() - previous.yaw())) < 3
                            && Math.abs(frame.pitch() - previous.pitch()) < 3 && Math.abs(frame.fov() - previous.fov()) < 0.3,
                    scene.scene().id() + " camera jumps at tick " + tick);
            previous = frame;
        }
    }

    @GameTest
    public void spellHudWaitsForTheCameraToReturn(GameTestHelper helper) {
        ServerPlayer player = namedPlayer(helper);
        try {
            player.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                    PolymerResourcePackUtils.getMainUuid(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
            String firstSlot = "magicalschool:hud/0";
            check(helper, SpellHud.isShown(player) && DisplayHud.getHud(player, firstSlot) != null,
                    "the player's spell HUD was not created");
            DisplayHud.clearHuds(player);
            try (var camera = CameraViews.open(player, player.level(), player.position(), 0, 0)) {
                check(helper, !SpellHud.isShown(player) && DisplayHud.getHud(player, firstSlot) == null,
                        "the spell HUD was rebuilt while the camera blocked its packets");
            }
            check(helper, SpellHud.isShown(player) && DisplayHud.getHud(player, firstSlot) != null,
                    "the spell HUD did not return after the camera closed");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 400)
    public void theSchoolAndExamTemplatesHaveTheirRegions(GameTestHelper helper) {
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ExamMaps.hub() != null && ExamMaps.run() != null,
                        "maps not loaded: " + ExamMaps.hubNotReady() + " / " + ExamMaps.runNotReady()))
                .thenExecute(() -> {
                    HubMap hub = ExamMaps.hub();
                    check(helper, hub.spawns().size() >= 4 && hub.dummies().size() == 7, "hub spawns/dummies " + hub.spawns().size() + "/" + hub.dummies().size());
                    for (var spawn : hub.spawns()) {
                        check(helper, standable(hub.template(), spawn.pos()), "hub spawn " + spawn.pos() + " is not standable");
                    }
                    check(helper, standable(hub.template(), hub.npc()), "the NPC spot is not standable: " + hub.npc());
                    check(helper, hub.greet().size() >= 20, "greeting spots " + hub.greet().size());
                    for (var spot : hub.greet()) {
                        // The aisle has a carpet runner; a carpet is fine underfoot.
                        BlockPos feet = BlockPos.containing(spot.pos());
                        boolean carpet = hub.template().getBlockState(feet).is(net.minecraft.tags.BlockTags.WOOL_CARPETS)
                                && hub.template().getBlockState(feet.above()).isAir();
                        check(helper, carpet || standable(hub.template(), spot.pos()), "greeting spot " + spot.pos() + " is not standable");
                    }
                    check(helper, hub.gate().getXsize() >= 4 && hub.gate().getYsize() >= 4, "gate " + hub.gate());
                    var dimension = helper.getLevel().dimension();
                    checkCameraPath(helper, hub.template(), ExamScenes.ceremony(dimension, hub, ExamScenes.ceremonyLines()));
                    RunMap run = ExamMaps.run();
                    check(helper, AndlistModel.ready(), "the BetterModel player rig did not load before the startup pack");
                    for (int act = 0; act < RunMap.ACTS; act++) {
                        var hall = run.halls().get(act);
                        checkCameraPath(helper, run.template(), ExamScenes.bossIntro(act, dimension, hall.boss(),
                                hall.spawns().getFirst().pos(), ExamScenes.bossLines(act)));
                        var layouts = run.chambers(act);
                        check(helper, layouts.stream().filter(c -> !c.calm()).count() >= 5 && layouts.stream().filter(RunMap.Chamber::calm).count() == 1
                                && layouts.stream().map(RunMap.Chamber::layout).distinct().count() == layouts.size(), "act " + act + " layouts " + layouts.size());
                        var tShape = run.chamber(act, 1);
                        check(helper, hasRoomFloor(run, tShape, 3, 7) && hasRoomFloor(run, tShape, 36, 7)
                                && hasRoomFloor(run, tShape, 20, 34) && !hasRoomFloor(run, tShape, 3, 34)
                                && !hasRoomFloor(run, tShape, 36, 34), "missing T-shaped floor in act " + act);
                        var uShape = run.chamber(act, 4);
                        check(helper, hasRoomFloor(run, uShape, 9, 7) && hasRoomFloor(run, uShape, 30, 7)
                                && !hasRoomFloor(run, uShape, 20, 7) && hasRoomFloor(run, uShape, 20, 28),
                                "missing U-shaped floor in act " + act);
                    }
                    for (RunMap.Chamber chamber : run.chambers().values()) {
                        check(helper, chamber.spawns().stream().map(spawn -> spawn.pos()).distinct().count() == MAP_SPAWN_POINTS
                                && (chamber.calm() || chamber.enemies().size() >= ExamRules.waveSize(MAP_SPAWN_POINTS, chamber.key().act(), false))
                                && chamber.doors().size() == 2, "chamber " + chamber.key() + " " + chamber.layout());
                        check(helper, chamber.area().getXsize() == 38 && chamber.area().getZsize() == 38, "chamber size " + chamber.key());
                        for (var spawn : chamber.spawns()) {
                            check(helper, standable(run.template(), spawn.pos()), "chamber spawn " + spawn.pos() + " is not standable");
                            check(helper, chamber.area().contains(spawn.pos()), "chamber spawn outside the chamber");
                        }
                        for (Vec3 enemy : chamber.enemies()) {
                            check(helper, standable(run.template(), enemy), "enemy point " + enemy + " in " + chamber.key() + " is not standable");
                        }
                        for (var door : chamber.doors()) {
                            Vec3 pad = door.getCenter();
                            check(helper, standable(run.template(), new Vec3(pad.x, door.minY, pad.z)),
                                    "door pad is blocked in " + chamber.key());
                        }
                    }
                    for (RunMap.BossHall hall : run.halls()) {
                        check(helper, (hall.act() == 2 ? hall.runes().size() == 3 && hall.adds().isEmpty()
                                : hall.runes().size() == 6 && hall.adds().size() == 6)
                                && hall.spawns().stream().map(spawn -> spawn.pos()).distinct().count() == MAP_SPAWN_POINTS,
                                "hall " + hall.act());
                        check(helper, hall.area().getXsize() == 72 && hall.area().getZsize() == 72, "hall size " + hall.act());
                        for (var spawn : hall.spawns()) {
                            check(helper, hall.area().contains(spawn.pos()) && standable(run.template(), spawn.pos()),
                                    "boss hall spawn " + spawn.pos() + " is obstructed");
                        }
                        check(helper, standable(run.template(), hall.boss()), "boss point not standable");
                        for (Vec3 rune : hall.runes()) {
                            check(helper, standable(run.template(), rune), "rune " + rune + " not standable");
                        }
                    }
                    check(helper, run.atrium().stream().map(spawn -> spawn.pos()).distinct().count() == MAP_SPAWN_POINTS
                            && run.atriumArea().getXsize() == 50 && run.atriumArea().getZsize() == 50, "atrium size or spawn count");
                    for (var spawn : run.atrium()) {
                        check(helper, run.atriumArea().contains(spawn.pos()) && standable(run.template(), spawn.pos()),
                                "atrium spawn not standable");
                    }
                })
                .thenSucceed();
    }

    @GameTest(maxTicks = LONG * 3)
    public void aWholeExamFromTheHubToTheResults(GameTestHelper helper) {
        ServerPlayer a = namedPlayer(helper);
        ServerPlayer b = namedPlayer(helper);
        ExamGame.setAutoStart(false);
        ExamGame.seed(42);
        ExamGame.setMajor(a, School.FIRE, School.FROST);
        ExamGame.setMajor(b, School.FROST, School.LIGHT);
        Loadout.reset(a);
        Aptitude.setAll(a, java.util.Map.of(School.FIRE, 50, School.STORM, 50));
        @SuppressWarnings("unchecked") ResourceKey<Level>[] runKey = new ResourceKey[1];
        SchoolHub[] sharedSchool = new SchoolHub[1];
        ReturnPoint.Record[] originalReturn = new ReturnPoint.Record[1];
        int[] boonsBefore = new int[1];
        float[] attackHealth = new float[2];
        Foe[] spellFoes = new Foe[2];
        List<ServerPlayer> guests = new ArrayList<>();
        RoomType[] voted = new RoomType[1];
        ExamBoonChecks[] boonChecks = new ExamBoonChecks[1];
        ExamSpellChecks[] spellChecks = new ExamSpellChecks[1];
        Offer[] reconnectOffer = new Offer[1];
        String[] catchUpSpell = new String[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ExamMaps.hub() != null && ExamMaps.run() != null, "maps not loaded"))
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run() == null, "another run is still open"))
                .thenExecute(() -> {
                    ExamGame.sendToHubSoon(a);
                    ExamGame.sendToHubSoon(b);
                })
                .thenWaitUntil(() -> {
                    SchoolHub hub = ExamGame.hub();
                    helper.assertTrue(hub != null && hub.ready() && hub.isMember(a) && hub.isMember(b) && a.level() == hub.level(),
                            "not in the hub yet");
                })
                .thenExecute(() -> {
                    clientLoaded(a, b);
                    a.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                            PolymerResourcePackUtils.getMainUuid(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
                    var server = a.level().getServer();
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "exam start");
                    check(helper, CameraViews.get(a) != null, "/exam start did not open the packed ceremony");
                })
                .thenWaitUntil(() -> {
                    var camera = CameraViews.get(a);
                    helper.assertTrue(camera != null && (ceremonyChunks(camera, true).stream().anyMatch(camera::tracks)
                            || ceremonyChunks(camera, false).stream().anyMatch(camera::tracks)), "no ceremony chunks sent");
                })
                .thenExecute(() -> {
                    var camera = CameraViews.get(a);
                    check(helper, ceremonyChunks(camera, false).stream().noneMatch(camera::tracks)
                            && ceremonyChunks(camera, true).stream().allMatch(camera::tracks),
                            "the opening batch did not send the nine camera chunks first");
                    // Simulate a client that requests very small subsequent batches.
                    camera.chunks().onChunkBatchReceivedByClient(0.25f);
                })
                .thenWaitUntil(() -> {
                    var camera = CameraViews.get(a);
                    helper.assertTrue(camera != null && camera.ready(), "camera waited on background chunks after the first batch");
                })
                .thenExecute(() -> {
                    ExamScenes.stop(a);
                    ExamGame.close();
                    a.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                            PolymerResourcePackUtils.getMainUuid(), ServerboundResourcePackPacket.Action.DISCARDED));
                })
                .thenExecute(() -> {
                    SchoolHub hub = ExamGame.hub();
                    sharedSchool[0] = hub;
                    originalReturn[0] = ExamGame.returns().get(a);
                    check(helper, originalReturn[0] != null, "the school did not save a return point");
                    clientLoaded(a, b);
                    checkDaylight(helper, hub.level());
                    check(helper, !hub.level().getGameRules().get(GameRules.LOCATOR_BAR), "the school locator bar is enabled");
                    check(helper, PvpKit.intact(a), "no kit in the hub");
                    check(helper, a.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "hub game mode " + a.gameMode.getGameModeForPlayer());
                    check(helper, !Targeting.damage(hub.level(), b, a, 6, true), "a player was hurt in the hub");
                    TrainingDummy dummy = hub.dummies().getFirst();
                    check(helper, Targeting.damage(hub.level(), a, dummy.entity(), 5, true), "the dummy refused damage");
                    var practice = new kim.biryeong.minigame.magic.book.SpellBookScreen(a);
                    check(helper, HudScreens.open(a, practice) && HudScreens.qaClick(a, "tab_fire")
                            && HudScreens.qaClick(a, "turn_page") && HudScreens.qaClick(a, "card_cineres")
                            && HudScreens.qaClick(a, "slot_q") && Loadout.get(a, SkillKey.DROP) == Spells.CINERES,
                            "the practice book did not equip a new spell from its second page");
                    HudScreens.close(a);
                    Mannequin npc = hub.npc().entity();
                    check(helper, npc != null && npc.isAlive() && npc.getProfile() != null, "no NPC");
                    checkNpcConversation(helper, hub, b);
                    // The gate is shut until an operator opens the exam.
                    check(helper, ExamGame.enterGate(a) == 0 && !ExamGame.isReady(a), "the gate took a before the exam opened");
                    check(helper, ExamGame.open(hub.level().getServer()), "the exam did not open");
                    check(helper, !ExamGame.open(hub.level().getServer()), "the exam opened twice");
                    // The ceremony (in chat for these players) lines everyone up in front of the president.
                    Vec3 npcAt = hub.map().npc();
                    check(helper, a.position().distanceTo(npcAt) < 14 && b.position().distanceTo(npcAt) < 14
                            && a.position().distanceToSqr(b.position()) > 0.5, "not lined up before the president: " + a.position() + " " + b.position());
                    check(helper, ExamGame.enterGate(a) == 1 && ExamGame.isReady(a), "a was not ready");
                    check(helper, ExamGame.enterGate(b) == 1 && ExamGame.isReady(b) && ExamGame.readyCount() == 2, "b was not ready");
                    check(helper, ExamGame.cancel(b) == 1 && !ExamGame.isReady(b), "b could not step back");
                    check(helper, ExamGame.startNow(hub.level().getServer()), "the run did not open");
                    check(helper, !ExamGame.isOpen() && !ExamGame.isReady(a), "the session stayed open after leaving");
                    check(helper, hub.isMember(a) && a.level() == hub.level(), "the pending player was removed from the school");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    helper.assertTrue(run != null && run.phase() == ExamRun.Phase.BRIEFING && run.member(a) != null
                            && a.level() == run.level(), "not briefed yet");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    runKey[0] = run.level().dimension();
                    clientLoaded(a);
                    checkDaylight(helper, run.level());
                    check(helper, !run.level().getGameRules().get(GameRules.LOCATOR_BAR), "the exam locator bar is enabled");
                    RunPlayer member = run.member(a);
                    check(helper, Aptitude.get(a, School.FIRE) == 40 && Aptitude.get(a, School.FROST) == 20
                            && Aptitude.get(a, School.STORM) == 0, "run aptitude " + Aptitude.all(a));
                    check(helper, Aptitude.stored(a, School.STORM) == 50, "the stored aptitude changed");
                    check(helper, Loadout.get(a, SkillKey.PRIMARY) == Spells.IGNIS && Loadout.get(a, SkillKey.SECONDARY) == Spells.GLACIES,
                            "start spells " + Loadout.all(a));
                    check(helper, Loadout.set(a, SkillKey.DROP, Spells.SCINTILLA) instanceof Loadout.Result.Unavailable,
                            "a spell not found in the run could be equipped");
                    check(helper, Loadout.set(a, SkillKey.DROP, Spells.CINERES) instanceof Loadout.Result.Unavailable,
                            "a practice spell carried into an exam without a reward");
                    check(helper, member.squad() == run.group(), "a was not in the shared group");
                    check(helper, run.ward() == ExamRules.startWard(1), "ward " + run.ward());
                    a.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                            PolymerResourcePackUtils.getMainUuid(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
                    run.postEffects().acquired(a, Boon.RIME, false);
                    check(helper, a.getPostEffects().contains(ExamPostEffects.Look.FROST.id)
                            && !b.getPostEffects().contains(ExamPostEffects.Look.FROST.id), "the boon effect was not private to its player");
                    run.postEffects().triggered(a, Boon.PHOENIX_FEATHER);
                    check(helper, a.getPostEffects().contains(ExamPostEffects.Look.PHOENIX.id)
                            && !a.getPostEffects().contains(ExamPostEffects.Look.FROST.id), "the phoenix effect did not replace the boon pulse");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, !a.getPostEffects().contains(ExamPostEffects.Look.PHOENIX.id), "the phoenix effect did not expire");
                    a.connection.handleResourcePackResponse(new ServerboundResourcePackPacket(
                            PolymerResourcePackUtils.getMainUuid(), ServerboundResourcePackPacket.Action.DISCARDED));
                    check(helper, run.skip(), "skip the briefing");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    Squad squad = run.member(a).squad();
                    helper.assertTrue(run.phase() == ExamRun.Phase.ROOMS && squad.fight() != null && squad.fight().alive() > 0,
                            "no foes yet: " + run.phase());
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Squad squad = run.member(a).squad();
                    check(helper, squad.room() == RoomType.COMBAT && squad.row() == 0, "the first room is not a fight");
                    check(helper, !squad.chamber().calm() && squad.chamber().area().contains(a.position()), "a is not in the first room");
                    for (Foe foe : squad.fight().foes()) {
                        var expected = foe.kind == Foe.Kind.INK_TURTLE ? ExamEntities.INK_TURTLE : ExamEntities.SULFUR_CUBE;
                        check(helper, foe.mob.getType() == expected && PolymerEntity.get(foe.mob) != null,
                                "wrong Polymer entity for " + foe.kind);
                    }
                    // A foe frozen by someone else and hit with fire: the steam reaction, credited to both.
                    Foe target = squad.fight().foes().getFirst();
                    Statuses.freeze(b, target.mob, 60, true, 0);
                    Targeting.damage(run.level(), a, target.mob, 2, true, School.FIRE);
                    RunPlayer member = run.member(a);
                    check(helper, member.reactions.getOrDefault("증기 폭발", 0) == 1, "no steam reaction: " + member.reactions);
                    check(helper, member.stat(RunPlayer.Stat.COMBO) == 1 && member.stat(RunPlayer.Stat.DAMAGE) > 0, "combo/damage not counted");
                    // Alone in the squad: a fatal hit downs a, who gets back up alone for one ward instead of wiping.
                    a.setInvulnerableTime(0);
                    a.hurtServer(run.level(), run.level().damageSources().magic(), 500);
                    check(helper, member.life() == RunPlayer.Life.DOWNED && member.selfRise, "a solo down did not rise alone: " + member.life());
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(a).alive(), "a did not get up alone"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Squad squad = run.member(a).squad();
                    check(helper, run.ward() == ExamRules.startWard(1) - 1, "solo rise ward " + run.ward());
                    check(helper, squad.step() == Squad.Step.ROOM && squad.fight() != null, "the solo down wiped the squad: " + squad.step());
                    check(helper, run.member(a).graceUntil > run.now(), "getting up gave no grace");
                    // A plain foe hit does not break a cast; a telegraphed one does.
                    run.member(a).graceUntil = 0;
                    Foe hitter = squad.fight().foes().getFirst();
                    kim.biryeong.minigame.magic.spell.SpellInput.cast(a, Spells.IGNIS);
                    check(helper, a.getSkillManager().isCasting(), "the cast did not start");
                    a.setInvulnerableTime(0);
                    a.damageCooldownTime = 0;
                    a.hurtServer(run.level(), run.level().damageSources().mobAttack(hitter.mob), 1);
                    check(helper, a.getSkillManager().isCasting(), "a plain hit broke the cast");
                    run.hurt(a, hitter.mob, 1);
                    check(helper, !a.getSkillManager().isCasting(), "a telegraphed hit did not break the cast");
                    // Clear the room the hard way.
                    for (Foe foe : List.copyOf(squad.fight().foes())) {
                        Targeting.damage(run.level(), a, foe.mob, 9999, true, School.FIRE);
                    }
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    Squad squad = run.member(a).squad();
                    if (squad.fight() != null) {
                        for (Foe foe : List.copyOf(squad.fight().foes())) {
                            Targeting.damage(run.level(), a, foe.mob, 9999, true, null);
                        }
                    }
                    helper.assertTrue(squad.step() == Squad.Step.REWARD && ExamGame.offer(a) != null, "no reward yet: " + squad.step());
                })
                .thenExecute(() -> {
                    Offer offer = ExamGame.offer(a);
                    check(helper, offer.kind == Offer.Kind.BOON && offer.cards.size() == 3, "reward " + offer.kind + " " + offer.cards.size());
                    boonsBefore[0] = ExamGame.member(a).boons().size();
                    check(helper, ExamGame.pick(a, 1) == 1, "the pick was refused");
                    check(helper, ExamGame.member(a).boons().size() == boonsBefore[0] + 1, "the boon was not taken");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(a).squad().step() == Squad.Step.VOTE, "no vote"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, ExamGame.enterGate(b) == 1, "b could not request a late join");
                    Offer initial = ExamGame.offer(b);
                    check(helper, initial != null && initial.progress != null && initial.progress.total() == 1
                            && initial.kind == Offer.Kind.BOON && !PolymerResourcePackUtils.hasMainPack(b.connection),
                            "the first missed reward did not appear through the chat offer");
                    check(helper, run.isPending(b) && run.member(b) == null && b.level() == sharedSchool[0].level(),
                            "the selection moved the player out of the lobby");
                    check(helper, ExamGame.cancel(b) == 1 && ExamGame.offer(b) == null && !run.isPending(b),
                            "cancel did not pause the lobby selection");
                    check(helper, ExamGame.enterGate(b) == 1 && ExamGame.offer(b).cards.equals(initial.cards)
                            && ExamGame.offer(b).deadline == initial.deadline, "retry rerolled the offer or its deadline");
                    Squad squad = run.member(a).squad();
                    var door = squad.chamber().doors().get(0);
                    a.teleportTo(run.level(), door.getCenter().x, door.minY, door.getCenter().z, Set.of(), 180, 0, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(a).squad().row() == 1, "the door did not take the squad on"))
                .thenExecute(() -> {
                    check(helper, ExamGame.run().member(b) == null && ExamGame.offer(b) != null,
                            "the party waited on the catch-up pick");
                    check(helper, ExamGame.pick(b, 1) == 1, "the catch-up pick was refused");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    helper.assertTrue(run.member(b) != null && b.level() == run.level(), "b is not in the run");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    clientLoaded(b);
                    RunPlayer late = run.member(b);
                    check(helper, late.squad() == run.member(a).squad(), "b joined another squad");
                    check(helper, late.boons().size() == 1 && ExamGame.offer(b) == null
                            && late.squad().chamber().area().contains(b.position()), "the selected boon or latest room was lost");
                    // A fatal hit downs a (past the grace from getting up alone); b crouching next to a revives them.
                    run.member(a).graceUntil = 0;
                    a.setInvulnerableTime(0);
                    a.hurtServer(run.level(), run.level().damageSources().magic(), 500);
                    check(helper, a.isAlive() && run.member(a).life() == RunPlayer.Life.DOWNED, "a is not downed: " + run.member(a).life());
                    check(helper, !run.member(a).selfRise, "a in a squad of two would rise alone");
                    check(helper, Loadout.lockReason(a) != null, "a downed player may change the loadout");
                    b.teleportTo(run.level(), a.getX() + 1, a.getY(), a.getZ(), Set.of(), 0, 0, true);
                    b.setShiftKeyDown(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(a).alive(), "a was not revived"))
                .thenExecute(() -> {
                    b.setShiftKeyDown(false);
                    check(helper, ExamGame.member(b).stat(RunPlayer.Stat.REVIVE) == 1, "the revive was not credited");
                    // Run through the rest of act 1 to the boss.
                    ExamGame.run().skip();
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    if (run.phase() == ExamRun.Phase.ROOMS) {
                        for (RunPlayer member : run.members()) {
                            ExamGame.clearOffer(member.player);
                        }
                        run.skip();
                    }
                    helper.assertTrue(run.phase() == ExamRun.Phase.BOSS && run.boss() != null, "no boss yet: " + run.phase());
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Boss boss = run.boss();
                    check(helper, run.group().row() == ExamRules.ROOMS_PER_ACT - 1, "the first boss started before the eighth room");
                    check(helper, run.map().halls().get(0).area().contains(a.position()), "a is not in the boss hall");
                    check(helper, boss.mob.getType() == ExamEntities.GRADING_GOLEM && PolymerEntity.get(boss.mob) != null,
                            "the raid golem did not spawn as a Polymer entity");
                    check(helper, boss.mob.getScale() == Boss.GOLEM_SCALE && run.level().noCollision(boss.mob),
                            "the scaled raid golem does not fit its spawn point");
                    check(helper, boss.title().codePoints().allMatch(UiFont.TITLE::has), "the boss HUD font is missing a name glyph");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    helper.assertTrue(!run.inIntro() && !run.level().getEntities(ExamEntities.SEAL_STONE, stone -> stone.tickCount > 2).isEmpty(),
                            "the seal stones did not spawn after the intro");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Boss boss = run.boss();
                    var stones = run.level().getEntities(ExamEntities.SEAL_STONE, stone -> stone.isAlive());
                    check(helper, stones.size() == 1, "a group of two should see one seal stone");
                    check(helper, RunHud.objective(run, run.member(a)).isEmpty() && boss.name().getString().contains("봉인석 1개"),
                            "the boss bar should own the seal counter without a second objective line");
                    check(helper, boss.bar().getPlayers().containsAll(List.of(a, b)), "packless players did not get the native boss bar");
                    var stone = stones.getFirst();
                    check(helper, PolymerEntity.get(stone) != null && stone.isInvisible() && Targeting.isTarget(a, stone),
                            "the seal stone is not an invisible Polymer spell target");
                    float health = boss.mob.getHealth();
                    check(helper, !Targeting.damage(run.level(), a, boss.mob, 10, true, School.FIRE), "a spell bypassed the stones");
                    check(helper, !boss.mob.hurtServer(run.level(), run.level().damageSources().playerAttack(a), 10)
                            && boss.mob.getHealth() == health, "a direct hit bypassed the stones");
                    check(helper, Targeting.damage(run.level(), b, stone, 999, true, School.FIRE) && !stone.isAlive(),
                            "a player's spell did not break the stone");
                })
                .thenWaitUntil(() -> helper.assertTrue(!ExamGame.run().boss().damageBlocked(), "the ward did not break"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Boss boss = run.boss();
                    check(helper, run.level().getEntities(ExamEntities.SEAL_STONE, stone -> true).isEmpty(), "a broken stone stayed in the hall");
                    check(helper, RunHud.objective(run, run.member(a)).isEmpty(), "boss HUD repeated combat instructions after the ward dropped");
                    float before = boss.mob.getHealth();
                    Targeting.damage(run.level(), a, boss.mob, 10, true, null);
                    float taken = before - boss.mob.getHealth();
                    float expected = 10 * Boss.VANILLA_HEALTH / boss.effectiveHealth;
                    check(helper, Math.abs(taken - expected) < 2, "boss damage scale: took " + taken + ", expected about " + expected);
                    float afterSpell = boss.mob.getHealth();
                    boss.mob.damageCooldownTime = 0;
                    check(helper, boss.mob.hurtServer(run.level(), run.level().damageSources().playerAttack(a), 10)
                                    && Math.abs(afterSpell - boss.mob.getHealth() - taken) < .01f,
                            "direct damage bypassed the boss health scale");
                    check(helper, boss.trailHealth() > boss.healthRatio(), "the boss HUD did not keep the damage trail");
                    check(helper, run.skip(), "skip the boss");
                    check(helper, boss.bar().getPlayers().isEmpty(), "the native boss bar stayed after the fight");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().phase() == ExamRun.Phase.INTERMISSION, "no intermission"))
                .thenExecute(() -> ExamGame.run().skip())
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().phase() == ExamRun.Phase.ROOMS && ExamGame.run().act() == 1, "act 2 did not start"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Room room = run.member(a).squad().fight();
                    Vec3 at = a.position();
                    run.member(a).graceUntil = 0;
                    spellFoes[0] = Foe.spawn(run.level(), Foe.Kind.PROCTOR, at.add(-1.6, 0, 0), 1, 1, null,
                            room.chamber.area(), run.foeTeam(), run.now() - 200);
                    spellFoes[1] = Foe.spawn(run.level(), Foe.Kind.WITCH, at.add(1.6, 0, 0), 1, 1, null,
                            room.chamber.area(), run.foeTeam(), run.now() - 200);
                    for (Foe foe : spellFoes) {
                        check(helper, foe != null && PolymerEntity.get(foe.mob) != null, "missing act 2 spellcaster");
                        foe.mob.setTarget(a);
                        room.foes().add(foe);
                    }
                })
                .thenWaitUntil(() -> {
                    var illusioner = (ExamEntities.ExamIllusioner) spellFoes[0].mob;
                    helper.assertTrue(illusioner.getArmPose() == IllagerArmPose.SPELLCASTING, "the illusioner did not raise its arms");
                    check(helper, illusioner.getType() == ExamEntities.ILLUSIONER && !illusioner.isInvisible()
                            && illusioner.getMainHandItem().isEmpty(), "the second-floor illusioner was replaced or retained its bow");
                })
                .thenWaitUntil(() -> helper.assertTrue(a.getLastDamageSource() != null
                        && a.getLastDamageSource().getEntity() == spellFoes[0].mob, "illusioner's spell did not land"))
                .thenExecute(() -> {
                    var illusioner = (ExamEntities.ExamIllusioner) spellFoes[0].mob;
                    check(helper, illusioner.getArmPose() == IllagerArmPose.CROSSED, "the illusioner kept casting after release");
                    check(helper, Statuses.applier(a, Statuses.Applied.CHILL) != illusioner, "the illusioner cast the iceologer's attack");
                })
                .thenWaitUntil(() -> helper.assertTrue(a.getLastDamageSource() != null
                        && a.getLastDamageSource().getEntity() == spellFoes[1].mob, "witch's curse did not land"))
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().group().fight.started(), "the second-floor wave did not spawn"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, run.level().getEntities(ExamEntities.ICEOLOGER, mob -> true).isEmpty(), "an iceologer spawned on the second floor");
                    check(helper, run.level().getEntities(EntityTypes.SPLASH_POTION, potion -> true).isEmpty()
                            && run.level().getEntities(EntityTypes.LINGERING_POTION, potion -> true).isEmpty(), "the witch threw a vanilla potion");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    for (int i = 0; i < MAP_SPAWN_POINTS - 2; i++) {
                        ServerPlayer guest = namedPlayer(helper);
                        guests.add(guest);
                        check(helper, ExamGame.enterGate(guest) == 1, "late join " + i);
                    }
                })
                .thenWaitUntil(() -> {
                    guests.forEach(ExamGameTest::skipCatchUp);
                    helper.assertTrue(ExamGame.run().playerCount() == MAP_SPAWN_POINTS, "late players are still picking");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    clientLoaded(guests.toArray(ServerPlayer[]::new));
                    check(helper, run.playerCount() == MAP_SPAWN_POINTS && run.group().size() == MAP_SPAWN_POINTS
                            && run.members().stream().map(member -> member.spawnSlot).distinct().count() == MAP_SPAWN_POINTS,
                            "twenty players do not share a single group with distinct spawn slots");

                    // A normal hit gets credit for the health actually removed, even on the killing blow.
                    var witch = spellFoes[1].mob;
                    witch.damageCooldownTime = 0;
                    witch.setHealth(0.5f);
                    float before = run.member(b).stat(RunPlayer.Stat.DAMAGE);
                    check(helper, witch.hurtServer(run.level(), run.level().damageSources().playerAttack(b), 40)
                            && Math.abs(run.member(b).stat(RunPlayer.Stat.DAMAGE) - before - 0.5f) < 0.001f,
                            "overkill or ordinary damage was scored incorrectly");
                    for (int i = 0; i < guests.size(); i++) {
                        run.member(guests.get(i)).add(RunPlayer.Stat.DAMAGE, 2000 + 100 * i);
                    }
                    var leaders = RunHud.damageLeaders(run.members());
                    check(helper, leaders.size() == 5 && leaders.getFirst().member().player == guests.getLast()
                            && leaders.getLast().member().player == guests.get(guests.size() - 5)
                            && leaders.getFirst().value().equals("3,700.0"), "damage chart rank or format");

                    // Eleven votes on the left decide where the whole group goes, including the nine on the right.
                    run.skip();
                    run.skip();
                    voted[0] = run.group().behind()[0];
                    var doors = run.group().chamber().doors();
                    List<RunPlayer> members = run.members();
                    for (int i = 0; i < members.size(); i++) {
                        var door = doors.get(i < 11 ? 0 : 1);
                        members.get(i).player.teleportTo(run.level(), door.getCenter().x, door.minY, door.getCenter().z, Set.of(), 180, 0, true);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().group().row() == 1, "the group did not follow the vote"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var chamber = run.group().chamber();
                    check(helper, run.group().room() == voted[0] && chamber.calm() == !voted[0].fight
                            && run.members().stream().allMatch(member -> chamber.area().contains(member.player.position())),
                            "the vote did not move all twenty players together");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    if (run.phase() == ExamRun.Phase.ROOMS) {
                        run.skip();
                    }
                    helper.assertTrue(run.phase() == ExamRun.Phase.BOSS, "the second boss did not start");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var hall = run.map().halls().get(1);
                    check(helper, run.group().row() == ExamRules.ROOMS_PER_ACT - 1, "the second boss started before the eighth room");
                    check(helper, run.members().stream().allMatch(member -> hall.area().contains(member.player.position()))
                            && run.members().stream().map(member -> member.player.blockPosition()).distinct().count() == MAP_SPAWN_POINTS,
                            "the boss hall did not receive twenty separated players");
                })
                .thenWaitUntil(() -> helper.assertTrue(!ExamGame.run().inIntro(), "headmaster intro still running"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Vec3 at = run.boss().hall.boss();
                    a.teleportTo(run.level(), at.x, at.y, at.z, Set.of(), 0, 0, true);
                    clientLoaded(a);
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().boss().statusText().equals(
                        a.getScoreboardName() + " · 위치 기록 1/3"), "first footprint did not sample the nearest student"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Vec3 at = run.boss().hall.boss().add(7, 0, 0);
                    a.teleportTo(run.level(), at.x, at.y, at.z, Set.of(), 0, 0, true);
                    clientLoaded(a);
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().boss().statusText().startsWith("역재생 3/3"),
                        "an early footprint fired before the last two"))
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().boss().stunned(),
                        "the first footprint did not rebound onto the headmaster"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    run.skip();
                    check(helper, run.phase() == ExamRun.Phase.INTERMISSION, "the headmaster ended the exam");
                    check(helper, run.members().stream().allMatch(m -> m.alive() && m.player.getHealth() == m.player.getMaxHealth()),
                            "the group did not recover for act 3");
                    for (int i = run.playerCount(); i < LARGE_PARTY; i++) {
                        ServerPlayer guest = namedPlayer(helper);
                        guests.add(guest);
                        check(helper, ExamGame.enterGate(guest) == 1, "overflow join " + i);
                    }
                })
                .thenWaitUntil(() -> {
                    guests.forEach(ExamGameTest::skipCatchUp);
                    helper.assertTrue(ExamGame.run().playerCount() == LARGE_PARTY, "overflow players are still picking");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    clientLoaded(guests.toArray(ServerPlayer[]::new));
                    check(helper, run.playerCount() == LARGE_PARTY && run.group().size() == LARGE_PARTY
                                    && run.members().stream().map(member -> member.spawnSlot).distinct().count() == LARGE_PARTY,
                            "the larger party did not get distinct logical spawn slots");
                    ServerPlayer returning = guests.get(22);
                    int freedSlot = run.member(returning).spawnSlot;
                    check(helper, ExamGame.leave(returning) == 1 && ExamGame.enterGate(returning) == 1
                            && run.member(returning).spawnSlot == freedSlot, "could not reclaim a vacant spawn slot");
                    clientLoaded(returning);
                    run.skip();
                    check(helper, run.phase() == ExamRun.Phase.ROOMS && run.act() == 2 && run.group().row() == 0,
                            "the third act did not start in its first room");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().group().fight.foes().stream()
                        .anyMatch(foe -> foe.mob instanceof ExamEntities.Penguin), "no penguin in the third floor's first wave"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Room room = run.group().fight;
                    check(helper, room.foes().size() == 24 && room.wavesLeft() == 6 && room.total() == 168,
                            "the 34-player raid did not get seven packs of 24");
                    for (Foe foe : room.foes()) {
                        check(helper, Math.abs(foe.mob.getMaxHealth() - foe.kind.health * ExamRules.foeHealth(LARGE_PARTY, 2)) < .01f
                                        && foe.attackScale == ExamRules.foeAttack(LARGE_PARTY),
                                "the room did not apply its scaled enemy stats");
                    }
                    Foe first = room.foes().getFirst(), second = room.foes().get(1);
                    placeForAndlistAttack(a, run, a.position());
                    float health = a.getHealth();
                    a.damageCooldownTime = 0;
                    check(helper, a.hurtServer(run.level(), run.level().damageSources().mobAttack(first.mob), health * .35f)
                                    && run.hurt(a, second.mob, health * .35f / second.attackScale)
                                    && lostHealth(a, health, health * ExamRules.ENEMY_DAMAGE_WINDOW_FRACTION),
                            "melee and telegraph damage bypassed the shared burst limit");
                    check(helper, !run.hurt(a, first.mob, 3), "the damage limit did not reject a third hit in the same tick");
                })
                .thenIdle(ExamRules.ENEMY_DAMAGE_WINDOW_TICKS)
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, run.member(a).enemyDamageRoom(run.now()) >= a.getMaxHealth() * ExamRules.ENEMY_DAMAGE_WINDOW_FRACTION,
                            "enemy damage did not expire from the rolling window");
                    var fight = run.group().fight;
                    var penguin = fight.foes().stream().filter(foe -> foe.mob instanceof ExamEntities.Penguin).findFirst().orElseThrow();
                    spellFoes[0] = penguin;
                    check(helper, fight.foes().stream().anyMatch(foe -> foe.kind == Foe.Kind.ICEOLOGER)
                                    && fight.foes().stream().noneMatch(foe -> foe.kind == Foe.Kind.PROCTOR),
                            "the third-floor wave did not replace the illusioner with an iceologer");
                    check(helper, PolymerEntity.get(penguin.mob) != null && penguin.kind.spellOnly()
                            && kr.toxicity.model.api.BetterModel.model(FrostModels.PENGUIN).isPresent(),
                            "the penguin does not have its Polymer entity and BetterModel rig");
                    var passenger = net.minecraft.world.entity.EntityAttachment.PASSENGER;
                    check(helper, penguin.mob.getAttachments().get(passenger, 0, 0).equals(
                                    net.minecraft.world.entity.EntityTypes.TURTLE.getDimensions().attachments().get(passenger, 0, 0)),
                            "the penguin model is anchored below its client-side mount point");
                    for (Foe foe : fight.foes()) {
                        if (foe != penguin) {
                            foe.mob.setNoAi(true);
                            Statuses.silence(foe.mob, LONG);
                        }
                    }
                    var spots = fight.chamber.spawns().stream().map(spawn -> spawn.pos()).toList();
                    Vec3 shooter = spots.getFirst();
                    Vec3 target = spots.stream().filter(spot -> spot.distanceTo(shooter) >= 6 && spot.distanceTo(shooter) <= 15
                            && Targeting.lineOfSight(run.level(), penguin.mob, shooter.add(0, .9, 0), spot.add(0, .9, 0)))
                            .findFirst().orElseThrow();
                    Vec3 sideline = spots.stream().filter(spot -> AndlistPatterns.segmentDistanceSq(spot, shooter, target) > 4)
                            .findFirst().orElseThrow();
                    for (RunPlayer member : run.members()) {
                        if (member.player != a) {
                            member.player.teleportTo(run.level(), sideline.x, sideline.y, sideline.z, Set.of(), 0, 0, true);
                        }
                    }
                    placeForAndlistAttack(a, run, target);
                    attackHealth[0] = a.getHealth();
                    penguin.mob.snapTo(shooter.x, shooter.y, shooter.z, 0, 0);
                    penguin.mob.setTarget(a);
                })
                .thenWaitUntil(() -> helper.assertTrue(a.getHealth() < attackHealth[0], "the penguin did not hit at range"))
                .thenExecute(() -> check(helper, lostHealth(a, attackHealth[0], 3 * ExamRules.foeAttack(LARGE_PARTY)),
                        "wrong scaled penguin ice bolt damage"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Room room = run.group().fight;
                    Vec3 shooter = spellFoes[0].mob.position();
                    spellFoes[0].discard();
                    Statuses.clear(a);
                    a.setHealth(a.getMaxHealth());
                    Foe iceologer = Foe.spawn(run.level(), Foe.Kind.ICEOLOGER, shooter, 1, ExamRules.foeAttack(LARGE_PARTY), null,
                            room.chamber.area(), run.foeTeam(), run.now() - 200);
                    check(helper, iceologer != null && iceologer.mob instanceof ExamEntities.Iceologer caster
                            && caster.getPolymerEntityType(null) == EntityTypes.INTERACTION
                            && !caster.canSynchronizeToPolymerClient(a) && PolymerEntity.get(caster) != null,
                            "the iceologer does not use its own mob and virtual hitbox");
                    check(helper, kr.toxicity.model.api.BetterModel.model(FrostModels.ICEOLOGER).isPresent()
                            && kr.toxicity.model.api.BetterModel.model(FrostModels.CLUSTER).isPresent(), "missing iceologer model or ice cluster");
                    spellFoes[1] = iceologer;
                    iceologer.mob.setTarget(a);
                    room.foes().add(iceologer);
                })
                .thenWaitUntil(() -> helper.assertTrue(Statuses.applier(a, Statuses.Applied.CHILL) == spellFoes[1].mob,
                        "the third-floor ice cluster did not hit and apply chill"))
                .thenExecute(() -> {
                    boonChecks[0] = new ExamBoonChecks(helper, ExamGame.run(), guests.get(0), guests.get(1));
                    boonChecks[0].start();
                })
                .thenIdle(42)
                .thenExecute(() -> boonChecks[0].finish())
                .thenExecute(() -> {
                    spellChecks[0] = new ExamSpellChecks(helper, ExamGame.run());
                    spellChecks[0].start();
                })
                .thenIdle(24)
                .thenExecute(() -> spellChecks[0].finish())
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    if (run.phase() == ExamRun.Phase.ROOMS) {
                        run.skip();
                    }
                    helper.assertTrue(run.phase() == ExamRun.Phase.BOSS && run.boss() != null, "no third boss yet");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var hall = run.map().halls().get(2);
                    check(helper, run.group().row() == ExamRules.ROOMS_PER_ACT - 1, "Andlist started before the eighth room");
                    check(helper, run.members().stream().allMatch(m -> hall.area().contains(m.player.position()))
                            && run.members().stream().map(m -> m.player.blockPosition()).distinct().count() == MAP_SPAWN_POINTS,
                            "the larger party did not use all of Andlist's authored spawn points");
                    check(helper, run.boss().players == LARGE_PARTY && run.boss().attackScale == ExamRules.bossAttack(LARGE_PARTY)
                                    && run.boss().effectiveHealth == ExamRules.bossHealth(LARGE_PARTY, 2),
                            "Andlist used the wrong party size for damage or health");
                    check(helper, run.boss().mob instanceof ExamEntities.Andlist && PolymerEntity.get(run.boss().mob) != null,
                            "the final boss is not a Polymer caster");
                    check(helper, run.boss().mob.isSilent(), "Andlist still uses the base mob sounds");
                    for (ServerPlayer guest : guests) {
                        run.member(guest).graceUntil = run.now() + LONG;
                    }
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.WAVE, true))
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.PILLARS, true))
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.RING, true))
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.CROSS, false))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var mob = (ExamEntities.Andlist) run.boss().mob;
                    var cast = mob.fight.activeCast();
                    Vec3 side = new Vec3(-cast.direction.z, 0, cast.direction.x);
                    placeForAndlistAttack(a, run, cast.origin.add(cast.direction.scale(12)));
                    placeForAndlistAttack(b, run, cast.origin.add(cast.direction.scale(8)).add(side.scale(8)));
                    attackHealth[0] = a.getHealth();
                    attackHealth[1] = b.getHealth();
                    check(helper, AndlistFight.recovery(1) == 50 && AndlistFight.recovery(20) == 35, "wrong raid attack recovery");
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.CROSS, true))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Boss boss = run.boss();
                    check(helper, lostHealth(a, attackHealth[0], 7 * boss.attackScale) && b.getHealth() == attackHealth[1],
                            "the cross missed its lane or hit a diagonal safe spot");
                    boss.mob.damageCooldownTime = 0;
                    check(helper, Targeting.damage(run.level(), a, boss.mob, 100_000, true, null)
                            && boss.healthRatio() == 0.5f && boss.damageBlocked() && boss.alive(), "lethal spell bypassed half health");
                    check(helper, !boss.mob.hurtServer(run.level(), run.level().damageSources().playerAttack(b), 1_000),
                            "another hit bypassed the threshold on the same tick");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().boss().statusText().equals("얼음 결정 3"), "three crystals did not appear"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var boss = (ExamEntities.Andlist) run.boss().mob;
                    check(helper, !boss.getSkillManager().isCasting() && boss.fight.activeCast() == null, "the shield kept an active attack");
                    var crystals = run.level().getEntities(ExamEntities.SEAL_STONE, stone -> stone.isAlive());
                    check(helper, crystals.size() == 3 && crystals.stream().map(stone -> stone.position()).distinct().count() == 3,
                            "the shield crystals did not get separate hitboxes");
                    for (var crystal : crystals) {
                        Vec3 center = Targeting.center(crystal);
                        Vec3 outward = crystal.position().subtract(boss.position()).normalize();
                        var hit = Targeting.sweep(run.level(), b, center.add(outward.scale(4)), center, 0);
                        check(helper, PolymerEntity.get(crystal) != null
                                && crystal.getBoundingBox().intersects(boss.getBoundingBox())
                                && hit instanceof net.minecraft.world.phys.EntityHitResult target && target.getEntity() == crystal,
                                "the crystal did not cover Andlist or could not be targeted from outside");
                    }
                    check(helper, Targeting.damage(run.level(), b, crystals.getFirst(), 1000, true, null),
                            "a spell could not shatter the first crystal");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().boss().statusText().equals("얼음 결정 2"), "an individual crystal did not break"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, run.boss().damageBlocked(), "breaking one crystal removed the shield");
                    for (var crystal : run.level().getEntities(ExamEntities.SEAL_STONE, stone -> stone.isAlive())) {
                        check(helper, Targeting.damage(run.level(), b, crystal, 1000, true, null), "a spell could not shatter a crystal");
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.run().level().getEntities(ExamEntities.PENGUIN, penguin -> penguin.isAlive()).size() == 4,
                        "Andlist did not summon four penguins for 34 students"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var summoned = run.level().getEntities(ExamEntities.PENGUIN, mob -> mob.isAlive());
                    Statuses.silence(summoned.getFirst(), LONG);
                    for (var penguin : summoned.subList(1, summoned.size())) {
                        check(helper, Targeting.damage(run.level(), b, penguin, 1000, true, null), "a summoned penguin could not be defeated");
                    }
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.WALL, true))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var boss = (ExamEntities.Andlist) run.boss().mob;
                    var cast = boss.fight.activeCast();
                    check(helper, !run.boss().damageBlocked() && run.boss().statusText().isEmpty(),
                            "the shield status remained after the crystals broke");
                    Vec3 side = new Vec3(-cast.direction.z, 0, cast.direction.x);
                    placeForAndlistAttack(a, run, cast.origin.add(side.scale(7)));
                    placeForAndlistAttack(b, run, cast.origin.add(side.scale(3)));
                    attackHealth[0] = a.getHealth();
                    attackHealth[1] = b.getHealth();
                })
                .thenIdle(37)
                .thenExecute(() -> {
                    check(helper, a.getHealth() == attackHealth[0], "the gap in the passing wall dealt damage");
                    check(helper, lostHealth(b, attackHealth[1], 6 * ExamGame.run().boss().attackScale), "passing wall did not hit exactly once");
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.BLADES, true))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var boss = (ExamEntities.Andlist) run.boss().mob;
                    var cast = boss.fight.activeCast();
                    placeForAndlistAttack(a, run, cast.blade(9, -1));
                    placeForAndlistAttack(b, run, cast.blade(31, 1));
                    attackHealth[0] = a.getHealth();
                    attackHealth[1] = b.getHealth();
                })
                .thenIdle(18)
                .thenExecute(() -> {
                    check(helper, lostHealth(a, attackHealth[0], 4 * ExamGame.run().boss().attackScale), "outgoing blade did not hit");
                    check(helper, b.getHealth() == attackHealth[1], "the return lane was hit on the outgoing pass");
                })
                .thenIdle(18)
                .thenExecute(() -> {
                    float damage = 4 * ExamGame.run().boss().attackScale;
                    check(helper, lostHealth(a, attackHealth[0], damage) && lostHealth(b, attackHealth[1], damage),
                            "the returning blade missed or a player was hit twice");
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.FRACTURE, false))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var mob = (ExamEntities.Andlist) run.boss().mob;
                    var cast = mob.fight.activeCast();
                    Vec3 side = new Vec3(-cast.direction.z, 0, cast.direction.x);
                    placeForAndlistAttack(a, run, cast.origin.add(cast.direction.scale(12)).add(side.scale(4)));
                    placeForAndlistAttack(b, run, cast.origin.add(cast.direction.scale(4)).add(side.scale(12)));
                    attackHealth[0] = a.getHealth();
                    attackHealth[1] = b.getHealth();
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.FRACTURE, true))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, lostHealth(a, attackHealth[0], 8 * run.boss().attackScale) && b.getHealth() == attackHealth[1],
                            "the fracture did not alternate dangerous and safe sectors");
                    Vec3 origin = run.boss().mob.position();
                    for (int i = 0; i < guests.size(); i++) {
                        Vec3 spot = origin.add((i % 6 - 2.5) * 6, 0, 8 + (i / 6) * 6);
                        guests.get(i).teleportTo(run.level(), spot.x, spot.y, spot.z, Set.of(), 0, 0, true);
                    }
                })
                .thenWaitUntil(() -> expectAndlistCast(helper, AndlistPatterns.Pattern.SHOWER, false))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var mob = (ExamEntities.Andlist) run.boss().mob;
                    var cast = mob.fight.activeCast();
                    check(helper, cast.marks.size() == 8 && cast.marks.stream().distinct().count() == 8,
                            "expected eight different landing sites from " + run.alivePlayers().size()
                                    + " standing players, got " + cast.marks.size());
                    placeForAndlistAttack(a, run, cast.marks.getFirst());
                    placeForAndlistAttack(b, run, cast.origin.add(0, 0, -28));
                    attackHealth[0] = a.getHealth();
                    attackHealth[1] = b.getHealth();
                })
                .thenWaitUntil(() -> {
                    var mob = (ExamEntities.Andlist) ExamGame.run().boss().mob;
                    helper.assertTrue(!mob.fight.activeCast().secondVolley().isEmpty(), "second landing sites were not marked after the first fall");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    var mob = (ExamEntities.Andlist) run.boss().mob;
                    var cast = mob.fight.activeCast();
                    check(helper, lostHealth(a, attackHealth[0], 6 * run.boss().attackScale) && b.getHealth() == attackHealth[1],
                            "first shower impact missed or hit an unmarked player");
                    Vec3 target = cast.secondVolley().getFirst();
                    a.teleportTo(run.level(), target.x, target.y, target.z, Set.of(), 0, 0, true);
                    placeForAndlistAttack(b, run, cast.origin.add(0, 0, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(lostHealth(a, attackHealth[0], 12 * ExamGame.run().boss().attackScale),
                        "the second volley did not hit once after its own warning"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    Boss boss = run.boss();
                    check(helper, b.getHealth() == attackHealth[1], "moving away from the second warning did not protect the player");
                    check(helper, run.level().getEntities(ExamEntities.PENGUIN, mob -> mob.isAlive()).size() == 1,
                            "the remaining penguin did not stay in the final encounter");
                    boss.mob.damageCooldownTime = 0;
                    check(helper, Targeting.damage(run.level(), a, boss.mob, 100_000, true, null) && !boss.alive(),
                            "boss did not die after the crystals broke");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    helper.assertTrue(run != null && run.phase() == ExamRun.Phase.RESULTS && run.results() != null, "no results");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, run.results().passed(), "three bosses did not pass the exam");
                    check(helper, run.level().getEntities(ExamEntities.PENGUIN, mob -> true).isEmpty(),
                            "a summoned penguin stayed after Andlist was defeated");
                    check(helper, ExamGame.credits(a) > 0, "no credits");
                })
                .thenWaitUntil(() -> {
                    SchoolHub hub = ExamGame.hub();
                    helper.assertTrue(hub == sharedSchool[0] && hub.isMember(a) && hub.isMember(b)
                            && a.level() == hub.level() && b.level() == hub.level()
                            && guests.stream().allMatch(player -> hub.isMember(player) && player.level() == hub.level()),
                            "the results timer did not return the party to the original school");
                    helper.assertTrue(helper.getLevel().getServer().getLevel(runKey[0]) == null, "the run level still exists");
                })
                .thenExecute(() -> {
                    check(helper, Aptitude.get(a, School.STORM) == 50, "the aptitude was not restored: " + Aptitude.all(a));
                    check(helper, Loadout.get(a, SkillKey.PRIMARY) == Spells.FULGUR, "the loadout was not restored: " + Loadout.all(a));
                    check(helper, originalReturn[0].equals(ExamGame.returns().get(a)), "returning to the school rewrote the original return point");
                    SchoolHub hub = sharedSchool[0];
                    check(helper, ExamGame.open(hub.level().getServer()) && ExamGame.enterGate(a) == 1
                            && ExamGame.startNow(hub.level().getServer()), "could not start a second exam from the same school");
                    check(helper, hub.isMember(a) && a.level() == hub.level(), "the next exam took the player out of the school before it was ready");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    helper.assertTrue(run != null && run.phase() == ExamRun.Phase.BRIEFING && run.member(a) != null,
                            "the second exam did not pick up the waiting player");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    clientLoaded(a);
                    check(helper, run.level().dimension() != runKey[0] && sharedSchool[0].isMember(b)
                            && originalReturn[0].equals(ExamGame.returns().get(a)), "departing again changed the hub or the player's return point");
                    runKey[0] = run.level().dimension();
                    run.member(a).graceUntil = run.now() + LONG;
                    run.skip();
                    // Make the first reward deterministic so the catch-up draw must keep the elite rarity.
                    run.group().room = RoomType.ELITE;
                    run.skip();
                    ExamGame.pick(a, 0);
                    check(helper, ExamGame.enterGate(b) == 1 && ExamGame.offer(b).progress.total() == 1,
                            "a new exam carried over the old catch-up ledger");
                    ServerPlayer first = guests.getFirst();
                    check(helper, ExamGame.enterGate(first) == 1, "the reconnect probe could not request admission");
                    reconnectOffer[0] = ExamGame.offer(first);
                    check(helper, reconnectOffer[0].kind == Offer.Kind.BOON
                            && reconnectOffer[0].cards.stream().noneMatch(card -> card.tagColor() == Boon.Rarity.COMMON.color),
                            "the elite catch-up draw contained a common boon");
                    helper.getLevel().getServer().getPlayerList().remove(first);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    ServerPlayer old = guests.getFirst();
                    ServerPlayer joined = namedPlayer(helper, old.getGameProfile());
                    guests.set(0, joined);
                    check(helper, ExamGame.enterGate(joined) == 1 && ExamGame.offer(joined).cards.equals(reconnectOffer[0].cards)
                            && ExamGame.offer(joined).deadline == reconnectOffer[0].deadline, "reconnecting rerolled the reserved cards");
                    int choice = reconnectOffer[0].cards.getFirst().title().equals(Boon.PHOENIX_FEATHER.title) ? 2 : 1;
                    check(helper, ExamGame.pick(joined, choice) == 1, "the reconnected guest could not select a card");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(guests.getFirst()) != null, "the reconnected guest was not admitted"))
                .thenExecute(() -> {
                    ServerPlayer joined = guests.getFirst();
                    clientLoaded(joined);
                    check(helper, ExamGame.member(joined).boons().size() == 1 && ExamGame.member(b) == null,
                            "the reconnected guest lost the pick or the timed offer ended early");
                    ExamGame.member(joined).graceUntil = ExamGame.run().now() + LONG;
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(b) != null && ExamGame.run().group().fight() != null,
                        "the shared deadline did not admit the player to the running fight"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    check(helper, ExamGame.member(b).boons().isEmpty() && ExamGame.offer(b) == null,
                            "expiration granted an unchosen reward");
                    clientLoaded(b);
                    ServerPlayer joined = guests.getFirst();
                    RunPlayer retained = run.member(joined);
                    joined.setHealth(7);
                    check(helper, ExamGame.leave(joined) == 1 && ExamGame.enterGate(joined) == 1
                            && run.member(joined) == retained && retained.boons().size() == 1
                            && joined.getHealth() == 7 && ExamGame.offer(joined) == null,
                            "same-fight reentry reset health, the build or the offer ledger");
                    clientLoaded(joined);
                    retained.graceUntil = 0;
                    joined.damageCooldownTime = 0;
                    joined.hurtServer(run.level(), run.level().damageSources().magic(), 500);
                    int downUntil = retained.downUntil;
                    check(helper, retained.life() == RunPlayer.Life.DOWNED && ExamGame.leave(joined) == 1
                            && ExamGame.enterGate(joined) == 1 && run.member(joined) == retained
                            && retained.life() == RunPlayer.Life.DOWNED && retained.downUntil == downUntil,
                            "same-fight reentry cleared a down");
                    check(helper, ExamGame.leave(b) == 1, "the library probe could not leave");
                    run.group().room = RoomType.LIBRARY;
                    run.skip();
                    check(helper, ExamGame.enterGate(b) == 1, "the library probe could not rejoin");
                })
                .thenWaitUntil(() -> {
                    Offer offer = ExamGame.offer(b);
                    if (offer != null && offer.kind != Offer.Kind.SPELL) {
                        skipCatchUp(b);
                    }
                    helper.assertTrue(offer != null && offer.kind == Offer.Kind.SPELL && offer.progress != null,
                            "a missed library reward was not offered as a spell");
                })
                .thenExecute(() -> {
                    Offer offer = ExamGame.offer(b);
                    for (int i = 0; i < offer.cards.size(); i++) {
                        Offer.Card card = offer.cards.get(i);
                        if (card.tagColor() == 0xFFB86B) {
                            catchUpSpell[0] = card.title();
                            ExamGame.pick(b, i + 1);
                            break;
                        }
                    }
                    check(helper, catchUpSpell[0] != null, "the spell probe had no over-budget card");
                })
                .thenWaitUntil(() -> {
                    skipCatchUp(b);
                    helper.assertTrue(ExamGame.member(b) != null, "the library probe did not rejoin");
                })
                .thenExecute(() -> {
                    clientLoaded(b);
                    RunPlayer member = ExamGame.member(b);
                    check(helper, member.owned().stream().anyMatch(spell -> spell.name().equals(catchUpSpell[0]))
                            && Loadout.all(b).values().stream().noneMatch(spell -> spell.name().equals(catchUpSpell[0]))
                            && Budget.check(Loadout.toSpecs(Loadout.all(b)), member.aptitude()::get).isEmpty(),
                            "the catch-up spell ignored the aptitude budget");
                })
                .thenWaitUntil(() -> {
                    ExamRun run = ExamGame.run();
                    if (run.phase() == ExamRun.Phase.ROOMS) {
                        run.skip();
                    }
                    helper.assertTrue(run.phase() == ExamRun.Phase.BOSS && run.inIntro(), "the boss intro did not start");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    ServerPlayer waiting = guests.get(1);
                    check(helper, ExamGame.enterGate(waiting) == 1 && ExamGame.offer(waiting) != null,
                            "a boss intro did not let the player prepare");
                })
                .thenIdle(10)
                .thenWaitUntil(() -> {
                    ServerPlayer waiting = guests.get(1);
                    Offer offer = ExamGame.offer(waiting);
                    boolean last = offer != null && offer.progress != null && offer.progress.step() == offer.progress.total();
                    skipCatchUp(waiting);
                    helper.assertTrue(last, "the intro probe is still choosing");
                })
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    ServerPlayer waiting = guests.get(1);
                    check(helper, run.inIntro() && run.isPending(waiting) && run.member(waiting) == null,
                            "the prepared player entered while the boss intro was running");
                })
                .thenWaitUntil(() -> helper.assertTrue(ExamGame.member(guests.get(1)) != null,
                        "the prepared player did not join after the boss intro"))
                .thenExecute(() -> {
                    ExamRun run = ExamGame.run();
                    RunPlayer newcomer = run.member(guests.get(1));
                    check(helper, !run.inIntro() && newcomer.graceUntil > run.now()
                            && run.map().halls().get(0).area().contains(newcomer.player.position()),
                            "late boss entry did not land in the hall with grace");
                    ServerPlayer waiting = guests.get(2);
                    check(helper, ExamGame.enterGate(waiting) == 1 && ExamGame.offer(waiting) != null,
                            "there is no pending catch-up offer to close");
                    run.setWard(0);
                    check(helper, run.results() != null && !run.results().passed(), "the second results should be a failure");
                    check(helper, !run.isPending(waiting) && ExamGame.offer(waiting) == null
                            && waiting.level() == sharedSchool[0].level(), "finish did not close the lobby pick");
                })
                .thenWaitUntil(() -> helper.assertTrue(sharedSchool[0] == ExamGame.hub() && sharedSchool[0].isMember(a)
                        && a.level() == sharedSchool[0].level() && helper.getLevel().getServer().getLevel(runKey[0]) == null,
                        "a failed exam did not return to the same school"))
                .thenExecute(() -> {
                    check(helper, Loadout.get(a, SkillKey.DROP) == Spells.CINERES, "the school did not restore its practice loadout");
                    check(helper, ExamGame.quit(a) == 1 && a.level() == helper.getLevel(), "a did not go home");
                    check(helper, Loadout.get(a, SkillKey.DROP) == Spells.GLACIES
                            && Loadout.set(a, SkillKey.DROP, Spells.CINERES) instanceof Loadout.Result.Unavailable,
                            "a new spell became available in the ordinary world");
                    check(helper, !ExamGame.returns().has(a), "the return record stayed");
                    ExamGame.quit(b);
                    guests.forEach(ExamGame::quit);
                    guests.add(a);
                    guests.add(b);
                    for (ServerPlayer player : guests) {
                        helper.getLevel().getServer().getPlayerList().remove(player);
                    }
                })
                .thenSucceed();
    }
}
