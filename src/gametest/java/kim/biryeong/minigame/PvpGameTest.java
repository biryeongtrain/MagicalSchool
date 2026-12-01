package kim.biryeong.minigame;

import java.util.List;
import java.util.Map;
import java.util.Set;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.SpellInput;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.pvp.PvpArena;
import kim.biryeong.minigame.pvp.PvpGame;
import kim.biryeong.minigame.pvp.PvpKit;
import kim.biryeong.minigame.pvp.PvpLobby;
import kim.biryeong.minigame.pvp.PvpLobbyMap;
import kim.biryeong.minigame.pvp.TrainingDummy;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.pvp.PvpMaps;
import kim.biryeong.minigame.pvp.PvpMatch;
import kim.biryeong.minigame.pvp.PvpMusic;
import kim.biryeong.minigame.pvp.PvpRules;
import kim.biryeong.minigame.pvp.PvpTeam;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The PvP prototype on a real temporary level: the shipped arena template, cover against area spells, and one
 * whole match (joining, teams, kit, combat lock, attunement, being downed and respawning, joining mid-match,
 * strangers being sent out, leaving with the original items, the level being deleted). The match test is one
 * sequence because there is a single shared match.
 */
public final class PvpGameTest {
    private static final int LONG = 1600;
    /**
     * The match and the lobby are shared by the whole server, and GameTests of one batch run side by side: the
     * tests that use them take turns. The owner is set and cleared on the server thread.
     */
    private static GameTestHelper owner;

    private static void takeTurn(GameTestHelper helper) {
        if (owner == null) {
            owner = helper;
        }
        helper.assertTrue(owner == helper, "waiting for another PvP test");
    }

    private static void endTurn(GameTestHelper helper) {
        if (owner == helper) {
            owner = null;
        }
    }

    private static void arenaLoaded(GameTestHelper helper) {
        helper.assertTrue(PvpMaps.arena() != null, "the arena is not loaded: " + PvpMaps.notReady());
    }

    @GameTest(maxTicks = 400)
    public void theArenaTemplateHasItsRegionsAndMirroredHalves(GameTestHelper helper) {
        helper.startSequence().thenWaitUntil(() -> arenaLoaded(helper)).thenExecute(() -> {
            PvpArena arena = PvpMaps.arena();
            for (PvpTeam team : PvpTeam.values()) {
                helper.assertTrue(arena.spawns().get(team).size() == 3, team + " has " + arena.spawns().get(team).size() + " spawns");
                for (PvpArena.Spawn spawn : arena.spawns().get(team)) {
                    helper.assertTrue(arena.baseAt(spawn.pos()) == team, "a " + team + " spawn is not in its base");
                    BlockPos feet = BlockPos.containing(spawn.pos());
                    helper.assertTrue(arena.template().getBlockState(feet).isAir()
                            && arena.template().getBlockState(feet.above()).isAir()
                            && !arena.template().getBlockState(feet.below()).isAir(), "spawn " + feet + " is not standable: " + arena.template().getBlockState(feet.below()) + " / "
                            + arena.template().getBlockState(feet) + " / " + arena.template().getBlockState(feet.above()) + " / bounds " + arena.template().getBounds());
                }
            }
            helper.assertTrue(arena.killY() < 64, "kill height " + arena.killY());
            // The east half is the west half turned around, with the team colours swapped.
            var west = arena.template().getBlockState(new BlockPos(13, 67, 25));
            var east = arena.template().getBlockState(new BlockPos(82, 67, 30));
            helper.assertTrue(west.is(Blocks.STAINED_GLASS.red()) && east.is(Blocks.STAINED_GLASS.blue()),
                    "base windows: " + west + " / " + east);
            helper.assertTrue(arena.template().getBlockState(new BlockPos(47, 64, 27)).isSolid(), "no floor at the centre");
        }).thenSucceed();
    }

    /**
     * A login lands in the lobby. Under the GameTest server the automatic hook is off (test players would be
     * pulled out of their fixtures), so this checks that and drives the same path directly.
     */
    @GameTest(maxTicks = 400)
    public void aLoginIsSentToTheLobby(GameTestHelper helper) {
        check(helper, !PvpGame.autoLobby(), "auto lobby must stay off under GameTest");
        ServerPlayer player = namedPlayer(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(PvpMaps.lobby() != null, "lobby map not loaded"))
                .thenExecute(() -> PvpGame.sendToLobbySoon(player))
                .thenWaitUntil(() -> {
                    PvpLobby lobby = PvpGame.lobby();
                    helper.assertTrue(lobby != null && lobby.ready() && lobby.isMember(player)
                            && player.level() == lobby.level(), "the login did not reach the lobby");
                })
                .thenExecute(() -> {
                    check(helper, PvpGame.leave(player) == 1, "leaving the lobby failed");
                    check(helper, player.level() == helper.getLevel(), "leaving did not bring the player back");
                    helper.getLevel().getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    /** The BGM length comes from the Ogg stream inside the mod jar; minigame-lib schedules the loop with it. */
    @GameTest
    public void matchMusicLengthIsReadFromTheBundledTrack(GameTestHelper helper) {
        double seconds = PvpMusic.seconds();
        check(helper, Math.abs(seconds - 176.55) < 0.05, "bundled BGM length " + seconds);
        helper.succeed();
    }

    @GameTest
    public void areaSpellsDoNotReachTargetsBehindCover(GameTestHelper helper) {
        ServerPlayer caster = helper.makeMockServerPlayerInLevel();
        ServerLevel level = helper.getLevel();
        for (int z = 0; z < 5; z++) {
            for (int y = 1; y < 4; y++) {
                helper.setBlock(new BlockPos(4, y, z), Blocks.STONE_BRICKS);
            }
        }
        Husk hidden = husk(helper, new Vec3(6.5, 1, 2.5));
        Husk open = husk(helper, new Vec3(2.5, 1, 6.5));
        Vec3 blast = helper.absoluteVec(new Vec3(2.5, 1.5, 2.5));
        List<LivingEntity> hit = Targeting.inSphere(level, caster, blast, 6);
        helper.assertTrue(hit.contains(open), "the target in the open was not hit");
        helper.assertFalse(hit.contains(hidden), "the target behind the wall was hit");
        // A blast lying on the wall's face (where a projectile struck it) still reaches the open side.
        Vec3 onFace = helper.absoluteVec(new Vec3(4.0, 1.5, 3.5));
        helper.assertTrue(Targeting.exposed(level, onFace, husk(helper, new Vec3(2.5, 1, 3.5))), "a blast on the face missed its side");
        helper.assertFalse(Targeting.exposed(level, onFace, hidden), "a blast on the face went through the wall");
        helper.getLevel().getServer().getPlayerList().remove(caster);
        helper.succeed();
    }

    private static Husk husk(GameTestHelper helper, Vec3 relative) {
        Husk husk = helper.spawn(EntityTypes.HUSK, relative);
        husk.setNoAi(true);
        husk.setNoGravity(true);
        return husk;
    }

    /**
     * A GameTest sequence keeps running after a failed step and only reports the last failure, so the first
     * failure of a step is remembered here and reported instead.
     */
    private static final java.util.Map<GameTestHelper, String> FIRST_FAILURE = new java.util.IdentityHashMap<>();

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            FIRST_FAILURE.putIfAbsent(helper, message);
            helper.assertTrue(false, FIRST_FAILURE.get(helper).equals(message) ? message : FIRST_FAILURE.get(helper) + " (then: " + message + ")");
        }
    }

    private static void checkNot(GameTestHelper helper, boolean condition, String message) {
        check(helper, !condition, message);
    }

    private static int playerCount;

    /**
     * Like {@link GameTestHelper#makeMockServerPlayerInLevel()}, but each player has its own name: scoreboard
     * teams go by name, so the helper's players (all "test-mock-player") would share one team. It also does not
     * pretend to be in creative mode, so the real game mode is what the match set.
     */
    private static ServerPlayer namedPlayer(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "pvp-test-" + ++playerCount), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    /**
     * A real client tells the server when it has loaded a new level and moves there; until then the player cannot
     * be hurt. Test players have no client, so this answers for them after they enter the arena.
     */
    private static void clientLoaded(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            player.hasChangedDimension();
            player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        }
    }

    @GameTest(maxTicks = LONG * 3)
    public void aWholeMatchFromJoiningToTheLevelBeingDeleted(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerPlayer a = namedPlayer(helper);
        ServerPlayer b = namedPlayer(helper);
        ServerPlayer[] late = new ServerPlayer[2];
        @SuppressWarnings("unchecked") ResourceKey<Level>[] key = new ResourceKey[1];
        for (ServerPlayer player : List.of(a, b)) {
            Loadout.reset(player);
            // Room in the storm budget for the spells swapped in below.
            Aptitude.setAll(player, Map.of(kim.biryeong.minigame.magic.spell.School.STORM, 100));
        }
        a.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 7));

        helper.startSequence()
                .thenWaitUntil(() -> arenaLoaded(helper))
                .thenWaitUntil(() -> takeTurn(helper))
                .thenWaitUntil(() -> helper.assertTrue(PvpGame.match() == null, "a match from another test is still closing"))
                .thenExecute(() -> {
                    check(helper, PvpGame.joinMatch(a) == 1 && PvpGame.joinMatch(b) == 1, "join refused");
                    key[0] = PvpGame.match().level().dimension();
                })
                .thenWaitUntil(() -> {
                    PvpMatch match = PvpGame.match();
                    helper.assertTrue(match != null && match.isMember(a) && match.isMember(b)
                            && a.level() == match.level() && b.level() == match.level(), "not in the arena yet");
                    // The match starts on the tick after both teams have someone.
                    helper.assertTrue(match.phase() == PvpMatch.Phase.PLAYING, "phase " + match.phase());
                })
                .thenExecute(() -> {
                    PvpMatch match = PvpGame.match();
                    clientLoaded(a, b);
                    check(helper, match.teamOf(a) != match.teamOf(b), "both players are on one team");
                    check(helper, PvpKit.intact(a) && a.getInventory().getItem(3).isEmpty(), "the kit replaced nothing");
                    check(helper, PvpGame.returns().has(a), "no return record");
                    check(helper, a.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "not in adventure mode: " + a.gameMode.getGameModeForPlayer());
                    check(helper, Loadout.set(a, SkillKey.SWAP, Spells.ARCUS) instanceof Loadout.Result.Unavailable,
                            "a practice spell could be equipped in PvP");
                    SpellInput.cast(a, Spells.ARCUS);
                    check(helper, !a.getSkillManager().isCasting(), "wand input could start a practice spell in PvP");
                    a.getSkillContainer().addTransientSkill(Spells.ARCUS.skill(), kim.biryeong.minigame.magic.MagicalSchoolMagic.id("pvp_test"));
                    var attempt = a.getSkillManager().castSkill(Spells.ARCUS.skill());
                    check(helper, attempt instanceof org.zuttomae.sigil.api.skill.SkillResponse.Failure,
                            "a direct Sigil cast could bypass the PvP restriction");
                    // Spawn protection.
                    checkNot(helper, Targeting.damage(match.level(), a, b, 4, true), "a fresh spawn took damage");
                })
                .thenIdle(PvpRules.SPAWN_PROTECTION_TICKS + 5)
                .thenExecute(() -> {
                    PvpMatch match = PvpGame.match();
                    check(helper, Targeting.damage(match.level(), a, b, 4, true), "damage after the protection was refused");
                    check(helper, Loadout.lockReason(b) != null, "the hit player may still open the book");
                    check(helper, Loadout.lockReason(a) == null, "the attacker is locked");
                    // In the own base a new spell is ready at once; outside it needs attuning.
                    Loadout.set(a, SkillKey.SWAP, Spells.SCINTILLA);
                    check(helper, a.getSkillCooldownManager().getCooldown(Spells.SCINTILLA.skill()) == 0, "attuned inside the base");
                    a.teleportTo(match.level(), 47.5, 67, 27.5, Set.of(), 0, 0, true);
                    check(helper, Loadout.set(a, SkillKey.SWAP, Spells.TONITRUS) instanceof Loadout.Result.Ok, "could not equip the test spell");
                    check(helper, a.getSkillCooldownManager().getCooldown(Spells.TONITRUS.skill()) >= PvpRules.ATTUNE_TICKS - 1,
                            "a spell equipped outside the base is ready at once");
                    // A fatal hit downs instead of killing, and scores for the attacker's team.
                    PvpTeam scorer = match.teamOf(a);
                    Targeting.damage(match.level(), a, b, 200, true);
                    check(helper, b.isAlive() && match.isDowned(b) && b.isSpectator(), "b is not downed");
                    check(helper, match.score(scorer) == 1, "no point for the kill");
                    check(helper, Loadout.lockReason(b) != null, "a downed player may open the book");
                })
                .thenWaitUntil(() -> {
                    PvpMatch match = PvpGame.match();
                    helper.assertTrue(match.isMember(b), "b dropped out of the match while downed: level " + b.level().dimension().identifier()
                            + ", removed " + b.isRemoved() + ", disconnected " + b.hasDisconnected());
                    helper.assertTrue(!match.isDowned(b) && b.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "b did not respawn");
                    helper.assertTrue(match.arena().baseAt(b.position()) == match.teamOf(b), "b respawned outside its base");
                    helper.assertTrue(b.getHealth() == b.getMaxHealth() && PvpKit.intact(b), "b respawned hurt or without kit");
                })
                .thenExecute(() -> {
                    PvpMatch match = PvpGame.match();
                    // Joining mid-match: sizes are even, so the team that is behind gets the new player.
                    late[0] = namedPlayer(helper);
                    check(helper, PvpGame.joinMatch(late[0]) == 1, "a mid-match join was refused");
                })
                // Joins are queued and let in on the match's next tick.
                .thenWaitUntil(() -> helper.assertTrue(PvpGame.match().isMember(late[0]), "the late player was not let in"))
                .thenExecute(() -> {
                    PvpMatch match = PvpGame.match();
                    check(helper, match.teamOf(late[0]) == match.teamOf(b), "the late player joined the leading team: late " + match.teamOf(late[0]) + ", a " + match.teamOf(a) + ", b " + match.teamOf(b)
                            + ", red " + match.count(PvpTeam.RED) + "/" + match.score(PvpTeam.RED) + ", blue " + match.count(PvpTeam.BLUE) + "/" + match.score(PvpTeam.BLUE) + ", round " + match.round() + " winner " + match.lastWinner() + " left " + match.ticksLeft());
                    // A stranger in the arena is sent out.
                    late[1] = namedPlayer(helper);
                    late[1].teleportTo(match.level(), 47.5, 67, 27.5, Set.of(), 0, 0, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(late[1] != null && late[1].level() != PvpGame.match().level(), "the stranger stayed in the arena"))
                .thenExecute(() -> {
                    PvpGame.leave(a);
                    check(helper, a.level() == origin, "a did not go home");
                    check(helper, a.getInventory().getItem(3).is(Items.DIAMOND) && a.getInventory().getItem(3).getCount() == 7,
                            "a did not get the diamonds back");
                    checkNot(helper, PvpGame.returns().has(a), "the return record stayed");
                    PvpGame.leave(b);
                    PvpGame.leave(late[0]);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(PvpGame.match() == null && PvpGame.manager().all().isEmpty(), "the match did not close");
                    helper.assertTrue(helper.getLevel().getServer().getLevel(key[0]) == null, "the arena level still exists");
                })
                .thenExecute(() -> {
                    for (ServerPlayer player : List.of(a, b, late[0], late[1])) {
                        helper.getLevel().getServer().getPlayerList().remove(player);
                    }
                    endTurn(helper);
                })
                .thenSucceed();
    }

    // ---- lobby --------------------------------------------------------------------------------------------------

    private static void lobbyLoaded(GameTestHelper helper) {
        helper.assertTrue(PvpMaps.lobby() != null, "the lobby is not loaded: " + PvpMaps.lobbyNotReady());
    }

    @GameTest(maxTicks = 400)
    public void theLobbyTemplateHasItsRegions(GameTestHelper helper) {
        helper.startSequence().thenWaitUntil(() -> lobbyLoaded(helper)).thenExecute(() -> {
            PvpLobbyMap map = PvpMaps.lobby();
            helper.assertTrue(map.spawns().size() == 4, map.spawns().size() + " spawns");
            helper.assertTrue(map.dummies().size() == 7, map.dummies().size() + " dummies");
            java.util.EnumSet<School> schools = java.util.EnumSet.noneOf(School.class);
            map.shrines().forEach(shrine -> schools.add(shrine.school()));
            helper.assertTrue(schools.size() == School.values().length, "shrines for " + schools);
            List<Vec3> feet = new java.util.ArrayList<>();
            map.spawns().forEach(spawn -> feet.add(spawn.pos()));
            map.dummies().forEach(dummy -> feet.add(dummy.pos()));
            for (Vec3 at : feet) {
                BlockPos pos = BlockPos.containing(at);
                helper.assertTrue(map.template().getBlockState(pos).isAir() && map.template().getBlockState(pos.above()).isAir()
                        && !map.template().getBlockState(pos.below()).isAir(), "not standable: " + pos);
            }
            // The portal opening is clear, with floor at its bottom, so walking into it is possible.
            BlockPos gate = BlockPos.containing(map.portal().getCenter().x, map.portal().minY, map.portal().getCenter().z);
            helper.assertTrue(map.template().getBlockState(gate).isAir() && map.template().getBlockState(gate.above()).isAir()
                    && !map.template().getBlockState(gate.below()).isAir(), "the portal is blocked at " + gate);
            for (PvpArena.Spawn spawn : map.spawns()) {
                helper.assertTrue(spawn.pos().y > map.killY(), "a spawn is below the kill height");
            }
        }).thenSucceed();
    }

    @GameTest(maxTicks = LONG * 3)
    public void theLobbyIsSafeMeasuresDamageAndLeadsIntoTheMatch(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerPlayer a = namedPlayer(helper);
        ServerPlayer b = namedPlayer(helper);
        ServerPlayer[] stranger = new ServerPlayer[1];
        for (ServerPlayer player : List.of(a, b)) {
            Loadout.reset(player);
        }
        a.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 7));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    arenaLoaded(helper);
                    lobbyLoaded(helper);
                })
                .thenWaitUntil(() -> takeTurn(helper))
                .thenWaitUntil(() -> helper.assertTrue(PvpGame.match() == null, "a match from another test is still closing"))
                .thenExecute(() -> check(helper, PvpGame.join(a) == 1 && PvpGame.join(b) == 1, "join refused"))
                .thenWaitUntil(() -> {
                    PvpLobby lobby = PvpGame.lobby();
                    helper.assertTrue(lobby != null && lobby.ready() && lobby.isMember(a) && lobby.isMember(b)
                            && a.level() == lobby.level() && b.level() == lobby.level(), "not in the lobby yet");
                    helper.assertTrue(lobby.dummies().size() == 7 && lobby.dummies().stream().allMatch(d -> d.entity() != null
                            && d.entity().isAlive()), "the dummies are missing");
                })
                .thenExecute(() -> {
                    PvpLobby lobby = PvpGame.lobby();
                    ServerLevel level = lobby.level();
                    clientLoaded(a, b);
                    check(helper, PvpKit.intact(a) && a.getInventory().getItem(3).isEmpty(), "no kit in the lobby");
                    check(helper, PvpGame.returns().has(a), "no return record");
                    check(helper, a.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "not in adventure mode");
                    // Everyone is invulnerable, and other players are allies: spells pass through them.
                    checkNot(helper, Targeting.damage(level, a, b, 10, true), "a player was hurt in the lobby");
                    checkNot(helper, b.hurtServer(level, level.damageSources().generic(), 5), "the lobby let generic damage through");
                    check(helper, b.getHealth() == b.getMaxHealth(), "b lost health");
                    checkNot(helper, Targeting.isTarget(a, b), "another player is a target in the lobby");
                    // Spells can be cast and the loadout changed freely.
                    check(helper, Loadout.lockReason(a) == null, "the book is locked in the lobby");
                    check(helper, Loadout.set(a, SkillKey.SWAP, Spells.SCINTILLA) instanceof Loadout.Result.Ok, "could not change the loadout");
                    kim.biryeong.minigame.magic.spell.SpellInput.cast(a, Spells.IGNIS);
                    check(helper, a.getSkillManager().isCasting(), "a spell could not be cast in the lobby");
                    a.getSkillManager().terminateCasting();

                    // The dummies take every hit, measure it and never die.
                    TrainingDummy dummy = lobby.dummies().getFirst();
                    LivingEntity body = dummy.entity();
                    check(helper, Targeting.isTarget(a, body), "a dummy is not a target");
                    check(helper, Targeting.damage(level, a, body, 7, true), "the dummy took no damage");
                    check(helper, Targeting.damage(level, a, body, 3, true), "the dummy took no second hit");
                    check(helper, dummy.meter().hits() == 2 && Math.abs(dummy.meter().total() - 10) < 1e-3
                            && Math.abs(dummy.meter().best() - 7) < 1e-3, "measured " + dummy.meter().hits() + " hits, " + dummy.meter().total());
                    Targeting.damage(level, a, body, 5000, true);
                    check(helper, body.isAlive() && body.getHealth() == body.getMaxHealth(), "the dummy died or stayed hurt");
                    check(helper, Math.abs(dummy.meter().last() - 5000) < 1e-3, "a huge hit was not measured in full: " + dummy.meter().last());
                    Statuses.chill(a, body, 2);
                    check(helper, TrainingDummy.statuses(body).contains("냉기 2"), "the panel does not show the chill: " + TrainingDummy.statuses(body));

                    // Falling off the island brings the player back.
                    a.teleportTo(level, 42.5, lobby.map().killY() - 4, 42.5, Set.of(), 0, 0, true);
                    // A stranger in the lobby level is sent out.
                    stranger[0] = namedPlayer(helper);
                    stranger[0].teleportTo(level, 42.5, 66, 42.5, Set.of(), 0, 0, true);
                })
                .thenWaitUntil(() -> {
                    PvpLobby lobby = PvpGame.lobby();
                    helper.assertTrue(a.getY() > lobby.map().killY() + 5, "a was not brought back from the fall: " + a.getY());
                    helper.assertTrue(stranger[0] != null && stranger[0].level() != lobby.level(), "the stranger stayed in the lobby");
                })
                .thenExecute(() -> {
                    // Walking into the portal joins the match.
                    PvpLobby lobby = PvpGame.lobby();
                    Vec3 gate = lobby.map().portal().getCenter();
                    a.teleportTo(lobby.level(), gate.x, lobby.map().portal().minY, gate.z, Set.of(), 0, 0, true);
                })
                .thenWaitUntil(() -> {
                    PvpMatch match = PvpGame.match();
                    helper.assertTrue(match != null && match.isMember(a) && a.level() == match.level(), "the portal did not lead into the match");
                })
                .thenWaitUntil(() -> helper.assertFalse(PvpGame.lobby().isMember(a), "a is still listed in the lobby"))
                .thenExecute(() -> {
                    // Leaving the match goes back to the lobby; leaving the lobby goes home with the items.
                    check(helper, PvpGame.leave(a) == 1, "leaving the match was refused");
                    PvpLobby lobby = PvpGame.lobby();
                    check(helper, lobby.isMember(a) && a.level() == lobby.level(), "a did not come back to the lobby");
                    check(helper, PvpKit.intact(a) && PvpGame.returns().has(a), "a came back without kit or record");
                    check(helper, PvpGame.leave(a) == 1, "leaving the lobby was refused");
                    check(helper, a.level() == origin, "a did not go home");
                    check(helper, a.getInventory().getItem(3).is(Items.DIAMOND) && a.getInventory().getItem(3).getCount() == 7,
                            "a did not get the diamonds back");
                    checkNot(helper, PvpGame.returns().has(a), "the return record stayed");
                    check(helper, PvpGame.quit(b) == 1 && b.level() == origin, "b did not go home");
                    checkNot(helper, lobby.isMember(b), "b is still in the lobby");
                })
                .thenWaitUntil(() -> helper.assertTrue(PvpGame.match() == null, "the empty match did not close"))
                .thenExecute(() -> {
                    check(helper, PvpGame.lobby() != null && PvpGame.lobby().ready(), "the lobby closed with the match");
                    for (ServerPlayer player : new ServerPlayer[]{a, b, stranger[0]}) {
                        if (player != null) {
                            helper.getLevel().getServer().getPlayerList().remove(player);
                        }
                    }
                    endTurn(helper);
                })
                .thenSucceed();
    }
}
