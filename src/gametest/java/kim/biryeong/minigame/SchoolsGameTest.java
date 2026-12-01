package kim.biryeong.minigame;

import eu.pb4.sgui.api.ClickType;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.status.StatusState;
import kim.biryeong.minigame.magic.status.Statuses;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import org.zuttomae.sigil.api.skill.SkillResponse;
import org.zuttomae.sigil.api.skill.registry.SkillRegistries;

/**
 * The six schools on a server: every one of the 24 spells does what its row in the table says, the
 * statuses stop casting, and the aptitude rule holds for real players. Server behaviour only; nothing
 * here says how a spell looks.
 *
 * <p>Arena: a stone floor at y 0 of the 8x8 structure. The caster stands at z 1.5, the target 5 blocks
 * ahead at z 6.5, both on the floor.
 */
public final class SchoolsGameTest {
    private static final Identifier SOURCE = Identifier.fromNamespaceAndPath("magicalschool", "gametest");
    private static final int LONG = 200;

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }

    private static Mob caster(GameTestHelper helper, Spell spell, float z) {
        Mob caster = helper.spawnWithNoFreeWill(EntityTypes.PIG, 4.5f, 1f, z);
        caster.getSkillContainer().addTransientSkill(spell.skill(), SOURCE);
        return caster;
    }

    private static IronGolem target(GameTestHelper helper, float z) {
        return helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, 4.5f, 1f, z);
    }

    private static void aimAt(Mob caster, LivingEntity target) {
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0, target.getBbHeight() * 0.5, 0));
    }

    /** Faces the target's direction but looks at the sky: nothing is under the crosshair. */
    private static void lookUpTowards(Mob caster, LivingEntity target) {
        aimAt(caster, target);
        caster.setXRot(-85);
    }

    private static void cast(GameTestHelper helper, LivingEntity caster, Spell spell) {
        SkillResponse response = caster.getSkillManager().castSkill(spell.skill());
        helper.assertTrue(response instanceof SkillResponse.Success, spell.name() + " did not start: " + response);
    }

    private static PlayerTeam team(GameTestHelper helper, LivingEntity... members) {
        var scoreboard = helper.getLevel().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("ms" + Long.toHexString(helper.getLevel().getRandom().nextLong()));
        for (LivingEntity member : members) {
            scoreboard.addPlayerToTeam(member.getScoreboardName(), team);
        }
        return team;
    }

    /** Casts {@code spell} at a golem 5 blocks ahead and succeeds once {@code check} passes. */
    private static void againstGolem(GameTestHelper helper, Spell spell, float targetZ, boolean lookUp, Consumer<IronGolem> check) {
        floor(helper);
        Mob caster = caster(helper, spell, 1.5f);
        IronGolem target = target(helper, targetZ);
        if (lookUp) {
            lookUpTowards(caster, target);
        } else {
            aimAt(caster, target);
        }
        float before = target.getHealth();
        cast(helper, caster, spell);
        helper.runAfterDelay(spell.castTicks() - 2, () ->
                helper.assertTrue(target.getHealth() == before, spell.name() + " acted before its circle was complete"));
        helper.succeedWhen(() -> {
            helper.assertTrue(target.getHealth() < before, spell.name() + " has not damaged the golem");
            check.accept(target);
        });
    }

    private static void damages(GameTestHelper helper, Spell spell) {
        againstGolem(helper, spell, 6.5f, false, _ -> { });
    }

    private static StatusState status(GameTestHelper helper, LivingEntity entity) {
        StatusState state = Statuses.peek(entity);
        helper.assertTrue(state != null, "no status on " + entity.getName().getString());
        return state;
    }

    /** A foe a block in front of the caster stands between its eyes and the circle: the spell must still hit it. */
    private static void pointBlank(GameTestHelper helper, Spell spell) {
        floor(helper);
        Mob caster = caster(helper, spell, 1.5f);
        var target = helper.spawnWithNoFreeWill(EntityTypes.HUSK, 4.5f, 1f, 2.4f);
        aimAt(caster, target);
        float before = target.getHealth();
        cast(helper, caster, spell);
        helper.succeedWhen(() -> helper.assertTrue(target.getHealth() < before, spell.name() + " missed a foe in the caster's face"));
    }

    @GameTest(maxTicks = LONG)
    public void ignisHitsAFoeInTheFace(GameTestHelper helper) {
        pointBlank(helper, Spells.IGNIS);
    }

    @GameTest(maxTicks = LONG)
    public void glaciesHitsAFoeInTheFace(GameTestHelper helper) {
        pointBlank(helper, Spells.GLACIES);
    }

    @GameTest(maxTicks = LONG)
    public void scintillaHitsAFoeInTheFace(GameTestHelper helper) {
        pointBlank(helper, Spells.SCINTILLA);
    }

    @GameTest(maxTicks = LONG)
    public void fulgurHitsAFoeInTheFace(GameTestHelper helper) {
        pointBlank(helper, Spells.FULGUR);
    }

    // ---- catalogue ----

    @GameTest
    public void thirtySixSpellsInSixSchoolsWithTheirArt(GameTestHelper helper) {
        helper.assertTrue(Spells.all().size() == 36, "expected 36 spells, found " + Spells.all().size());
        for (School school : School.values()) {
            List<Spell> spells = Spells.bySchool(school);
            helper.assertTrue(spells.size() == 6, school + " has " + spells.size() + " spells");
            for (int tier = 1; tier <= 4; tier++) {
                int t = tier;
                long count = spells.stream().filter(spell -> spell.tier() == t).count();
                helper.assertTrue(count == (tier == 2 || tier == 3 ? 2 : 1), school + " tier " + tier);
            }
            Sprite.get(school.element().circleSprite("outer"));
            Sprite.get(school.element().circleSprite("inner"));
            Sprite.get("hud_fill_" + school.element().id());
        }
        for (Spell spell : Spells.all()) {
            helper.assertTrue(SkillRegistries.SKILL.containsKey(spell.id()), spell.id() + " is not registered");
            helper.assertTrue(Spells.byId(spell.id().toString()) == spell && Spells.byId(spell.id().getPath()) == spell,
                    spell.id() + " does not map back");
            Sprite.get(spell.emblem());
            Sprite.get("hud_name_" + spell.id().getPath());
        }
        helper.succeed();
    }

    // ---- fire: one heavy hit, slow casts ----

    @GameTest(maxTicks = LONG)
    public void ignisDamages(GameTestHelper helper) {
        damages(helper, Spells.IGNIS);
    }

    @GameTest(maxTicks = LONG)
    public void flammaDamagesAndSetsOnFire(GameTestHelper helper) {
        againstGolem(helper, Spells.FLAMMA, 6.5f, false, target ->
                helper.assertTrue(target.getRemainingFireTicks() > 0, "flamma did not ignite"));
    }

    @GameTest(maxTicks = LONG)
    public void phoenixDamages(GameTestHelper helper) {
        damages(helper, Spells.PHOENIX);
    }

    @GameTest(maxTicks = LONG)
    public void solHitsHarderThanIgnis(GameTestHelper helper) {
        againstGolem(helper, Spells.SOL, 6.5f, false, target ->
                helper.assertTrue(target.getMaxHealth() - target.getHealth() >= 20, "sol hit for only " + (target.getMaxHealth() - target.getHealth())));
    }

    // ---- frost: statuses and damage over time ----

    @GameTest(maxTicks = LONG)
    public void glaciesChills(GameTestHelper helper) {
        againstGolem(helper, Spells.GLACIES, 6.5f, false, target -> {
            StatusState state = status(helper, target);
            helper.assertTrue(state.chillStacks() > 0 || state.frozen(), "glacies left no chill");
        });
    }

    @GameTest(maxTicks = LONG)
    public void frigorBitesAndChills(GameTestHelper helper) {
        againstGolem(helper, Spells.FRIGOR, 6.5f, false, target -> {
            StatusState state = status(helper, target);
            helper.assertTrue(state.frostbiteDamage() > 0, "no frostbite");
            helper.assertTrue(state.chillStacks() >= 2, "expected two chill stacks, got " + state.chillStacks());
        });
    }

    @GameTest(maxTicks = LONG)
    public void nivisChillsWhatStandsInIt(GameTestHelper helper) {
        againstGolem(helper, Spells.NIVIS, 6.5f, false, target ->
                helper.assertTrue(status(helper, target).chillStacks() >= 1, "nivis did not chill"));
    }

    @GameTest(maxTicks = LONG)
    public void hiemsFreezesAroundTheCasterThenShatters(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.HIEMS;
        Mob caster = caster(helper, spell, 1.5f);
        IronGolem target = target(helper, 4.5f);
        aimAt(caster, target);
        float before = target.getHealth();
        cast(helper, caster, spell);
        helper.runAfterDelay(spell.castTicks() + 3, () -> {
            helper.assertTrue(status(helper, target).frozen(), "hiems did not freeze the golem");
            helper.assertTrue(target.getHealth() == before, "the shatter came before the thaw");
        });
        helper.runAfterDelay(spell.castTicks() + 3 + 70, () -> {
            helper.assertFalse(status(helper, target).frozen(), "the golem did not thaw");
            helper.assertTrue(target.getHealth() < before, "the thaw did not shatter");
            helper.succeed();
        });
    }

    // ---- earth: areas on the ground, no aiming ----

    @GameTest(maxTicks = LONG)
    public void terraHitsTheGroundAheadWhileLookingAtTheSky(GameTestHelper helper) {
        againstGolem(helper, Spells.TERRA, 6.5f, true, _ -> { });
    }

    @GameTest(maxTicks = LONG)
    public void saxumHitsAroundTheAimedGroundNotTheCrosshairTarget(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.SAXUM;
        Mob caster = caster(helper, spell, 1.5f);
        IronGolem target = target(helper, 6.5f);
        // Look at the floor two blocks short of the golem: the golem is not under the crosshair.
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 1.0, 4.5)));
        float before = target.getHealth();
        cast(helper, caster, spell);
        helper.succeedWhen(() -> helper.assertTrue(target.getHealth() < before, "no boulder hit the golem"));
    }

    @GameTest(maxTicks = LONG)
    public void monsRingRunsOutFromTheCasterWhileLookingAtTheSky(GameTestHelper helper) {
        againstGolem(helper, Spells.MONS, 6.0f, true, _ -> { });
    }

    @GameTest(maxTicks = LONG)
    public void terraMotusShakesTheGroundAheadWhileLookingAtTheSky(GameTestHelper helper) {
        againstGolem(helper, Spells.TERRA_MOTUS, 6.5f, true, target ->
                helper.assertTrue(target.getMaxHealth() - target.getHealth() >= 8, "only one quake pulse landed"));
    }

    // ---- storm: fast, many light hits ----

    @GameTest(maxTicks = LONG)
    public void scintillaHitsTwoTargets(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.SCINTILLA;
        Mob caster = caster(helper, spell, 1.5f);
        // Both well inside the 30 degree cone (15 either side of the gaze).
        IronGolem a = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, 3.6f, 1f, 7.5f);
        IronGolem b = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, 5.4f, 1f, 7.5f);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 2.0, 7.5)));
        float hpA = a.getHealth();
        float hpB = b.getHealth();
        cast(helper, caster, spell);
        helper.succeedWhen(() -> {
            helper.assertTrue(a.getHealth() < hpA && b.getHealth() < hpB, "scintilla did not hit both golems");
            helper.assertTrue(hpA - a.getHealth() <= 5, "scintilla is meant to be light");
        });
    }

    @GameTest(maxTicks = LONG)
    public void fulgurDamages(GameTestHelper helper) {
        damages(helper, Spells.FULGUR);
    }

    @GameTest(maxTicks = LONG)
    public void tonitrusStrikesRepeatedly(GameTestHelper helper) {
        againstGolem(helper, Spells.TONITRUS, 6.5f, false, target ->
                helper.assertTrue(target.getMaxHealth() - target.getHealth() >= 6, "fewer than two bolts landed"));
    }

    @GameTest(maxTicks = LONG)
    public void volturnaZapsAsItPasses(GameTestHelper helper) {
        damages(helper, Spells.VOLTURNA);
    }

    // ---- void: control ----

    @GameTest(maxTicks = LONG)
    public void umbraStepsForward(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.UMBRA;
        Mob caster = caster(helper, spell, 0.5f);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 1.5, 7.5)));
        Vec3 start = caster.position();
        cast(helper, caster, spell);
        helper.succeedWhen(() -> helper.assertTrue(caster.position().distanceTo(start) >= 4,
                "umbra moved only " + caster.position().distanceTo(start)));
    }

    @GameTest(maxTicks = LONG)
    public void noxDamages(GameTestHelper helper) {
        damages(helper, Spells.NOX);
    }

    @GameTest(maxTicks = LONG)
    public void vinculumPullsAndRoots(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.VINCULUM;
        Mob caster = caster(helper, spell, 0.5f);
        IronGolem target = target(helper, 7.0f);
        aimAt(caster, target);
        double before = target.distanceTo(caster);
        boolean[] rooted = {false};
        cast(helper, caster, spell);
        helper.onEachTick(() -> {
            StatusState state = Statuses.peek(target);
            rooted[0] |= state != null && state.rooted();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(target.distanceTo(caster) < before - 2, "vinculum did not pull: " + target.distanceTo(caster));
            helper.assertTrue(rooted[0], "vinculum did not root");
        });
    }

    @GameTest(maxTicks = LONG)
    public void abyssusSilencesMarksAndCollapses(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.ABYSSUS;
        Mob caster = caster(helper, spell, 1.5f);
        IronGolem target = target(helper, 6.5f);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 1.0, 6.5)));
        float before = target.getHealth();
        boolean[] silenced = {false};
        boolean[] marked = {false};
        cast(helper, caster, spell);
        helper.onEachTick(() -> {
            StatusState state = Statuses.peek(target);
            silenced[0] |= state != null && state.silenced();
            marked[0] |= state != null && state.marked();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(silenced[0] && marked[0], "abyssus did not silence and mark");
            helper.assertTrue(before - target.getHealth() >= 16, "the collapse has not landed");
        });
    }

    // ---- light: support ----

    @GameTest(maxTicks = LONG)
    public void sanatioHealsTheCasterWithNoAllyInSight(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.SANATIO;
        Mob caster = caster(helper, spell, 1.5f);
        caster.setHealth(2);
        cast(helper, caster, spell);
        helper.succeedWhen(() -> helper.assertTrue(caster.getHealth() >= 8, "caster healed to " + caster.getHealth()));
    }

    @GameTest(maxTicks = LONG)
    public void sanatioHealsTheAllyUnderTheCrosshair(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.SANATIO;
        Mob caster = caster(helper, spell, 1.5f);
        Mob ally = helper.spawnWithNoFreeWill(EntityTypes.PIG, 4.5f, 1f, 6.5f);
        team(helper, caster, ally);
        aimAt(caster, ally);
        ally.setHealth(2);
        caster.setHealth(2);
        cast(helper, caster, spell);
        helper.succeedWhen(() -> {
            helper.assertTrue(ally.getHealth() >= 8, "ally healed to " + ally.getHealth());
            helper.assertTrue(caster.getHealth() == 2, "the caster was healed instead");
        });
    }

    @GameTest(maxTicks = LONG)
    public void aegisShieldsTheCasterAndNearbyAlliesOnly(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.AEGIS;
        Mob caster = caster(helper, spell, 1.5f);
        Mob ally = helper.spawnWithNoFreeWill(EntityTypes.PIG, 2.5f, 1f, 3.5f);
        Mob stranger = helper.spawnWithNoFreeWill(EntityTypes.PIG, 6.5f, 1f, 3.5f);
        team(helper, caster, ally);
        cast(helper, caster, spell);
        helper.succeedWhen(() -> {
            helper.assertTrue(caster.getAbsorptionAmount() >= 8 && ally.getAbsorptionAmount() >= 8,
                    "shields " + caster.getAbsorptionAmount() + ", " + ally.getAbsorptionAmount());
            helper.assertTrue(stranger.getAbsorptionAmount() == 0, "a non-ally was shielded");
        });
    }

    @GameTest(maxTicks = LONG)
    public void sanctuariumHealsAndCleansesAllies(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.SANCTUARIUM;
        Mob caster = caster(helper, spell, 3.5f);
        Mob ally = helper.spawnWithNoFreeWill(EntityTypes.PIG, 4.5f, 1f, 5.5f);
        team(helper, caster, ally);
        ally.setHealth(3);
        ally.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 400));
        Statuses.chill(caster, ally, 2);
        cast(helper, caster, spell);
        helper.succeedWhen(() -> {
            helper.assertTrue(ally.getHealth() >= 5, "ally healed to " + ally.getHealth());
            helper.assertFalse(ally.hasEffect(MobEffects.SLOWNESS), "slowness was not cleansed");
            StatusState state = Statuses.peek(ally);
            helper.assertTrue(state == null || state.chillStacks() == 0, "chill was not cleansed");
        });
    }

    @GameTest(maxTicks = LONG)
    public void luxBurnsEnemiesAndHealsAllies(GameTestHelper helper) {
        floor(helper);
        Spell spell = Spells.LUX;
        Mob caster = caster(helper, spell, 1.5f);
        Mob ally = helper.spawnWithNoFreeWill(EntityTypes.PIG, 4.5f, 1f, 5.0f);
        IronGolem enemy = target(helper, 7.2f);
        team(helper, caster, ally);
        ally.setNoGravity(true);
        ally.setHealth(2);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 1.5, 6.5)));
        float before = enemy.getHealth();
        cast(helper, caster, spell);
        helper.succeedWhen(() -> {
            helper.assertTrue(enemy.getHealth() < before, "lux did not burn the golem");
            helper.assertTrue(ally.getHealth() > 2, "lux did not heal the ally in its path");
        });
    }

    // ---- statuses against casting ----

    @GameTest(maxTicks = LONG)
    public void freezingBreaksACastAndRefusesNewOnesUntilItThaws(GameTestHelper helper) {
        breaksAndRefuses(helper, caster -> Statuses.freeze(null, caster, 40, true, 0));
    }

    @GameTest(maxTicks = LONG)
    public void silenceBreaksACastAndRefusesNewOnes(GameTestHelper helper) {
        breaksAndRefuses(helper, caster -> Statuses.silence(caster, 40));
    }

    private static void breaksAndRefuses(GameTestHelper helper, Consumer<Mob> status) {
        floor(helper);
        Spell spell = Spells.IGNIS;
        Mob caster = caster(helper, spell, 1.5f);
        cast(helper, caster, spell);
        helper.runAfterDelay(5, () -> {
            status.accept(caster);
            helper.assertFalse(caster.getSkillManager().isCasting(), "the status did not break the cast");
        });
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(Statuses.blocksCasting(caster), "the status ended too early");
            helper.assertTrue(caster.getSkillManager().castSkill(spell.skill()) instanceof SkillResponse.Failure,
                    "a new cast was allowed during the status");
        });
        helper.runAfterDelay(60, () -> {
            helper.assertFalse(Statuses.blocksCasting(caster), "the status never ended");
            cast(helper, caster, spell);
            caster.getSkillManager().terminateCasting();
            helper.succeed();
        });
    }

    // ---- aptitude and loadout on a real player ----

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Loadout.reset(player);
        Aptitude.setAll(player, Map.of());
        return player;
    }

    private static void done(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest
    public void aLoadoutOverTheAptitudeIsRefused(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Aptitude.set(player, School.FIRE, 30);
        // Ignis (10) is already on right click; Phoenix (35) would make 45 > 30.
        var result = Loadout.set(player, SkillKey.PRIMARY, Spells.PHOENIX);
        helper.assertTrue(result instanceof Loadout.Result.OverBudget(var over)
                && over.school() == School.FIRE && over.used() == 45 && over.cap() == 30, "expected fire 45/30, got " + result);
        helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == Spells.FULGUR, "a refused change altered the loadout");
        // Flamma (20): 30 fits exactly.
        helper.assertTrue(Loadout.set(player, SkillKey.PRIMARY, Spells.FLAMMA) instanceof Loadout.Result.Ok, "flamma should fit");
        done(helper, player);
    }

    @GameTest
    public void loweringAnAptitudeUnequipsTheMostExpensiveSpellsFirst(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Aptitude.set(player, School.FIRE, 100);
        Loadout.set(player, SkillKey.PRIMARY, Spells.FLAMMA);
        Loadout.set(player, SkillKey.DROP, Spells.PHOENIX);
        helper.assertTrue(Loadout.used(Loadout.all(player), School.FIRE) == 65, "setup: fire 65");
        List<Spell> removed = Aptitude.set(player, School.FIRE, 40);
        helper.assertTrue(removed.equals(List.of(Spells.PHOENIX)), "expected phoenix to go, got " + removed);
        helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == Spells.FLAMMA && Loadout.get(player, SkillKey.SECONDARY) == Spells.IGNIS,
                "the cheaper fire spells must stay");
        helper.assertTrue(Loadout.get(player, SkillKey.SWAP) == Spells.NOX, "other schools are untouched");
        Aptitude.set(player, School.FIRE, 0);
        helper.assertTrue(Loadout.used(Loadout.all(player), School.FIRE) == 0, "fire 0 leaves no fire spell");
        // Raising it again does not bring them back: the trim was stored.
        Aptitude.set(player, School.FIRE, 100);
        helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == null, "a removed spell came back");
        done(helper, player);
    }

    @GameTest
    public void aptitudeAndLoadoutSurviveDeathAndAreSaved(GameTestHelper helper) {
        ServerPlayer before = player(helper);
        Aptitude.set(before, School.EARTH, 77);
        Loadout.set(before, SkillKey.PRIMARY, Spells.TERRA);
        helper.assertTrue(Aptitude.get(before, School.EARTH) == 77, "setup: earth 77 on the old player");
        ServerPlayer after = helper.makeMockServerPlayerInLevel();
        after.restoreFrom(before, false);
        // What PlayerList.respawn does after restoreFrom; Fabric copies attachments on this event (alive = false: a death).
        ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(before, after, false);
        helper.assertTrue(Aptitude.get(after, School.EARTH) == 77, "aptitude lost on death: before=" + before.getAttached(Aptitude.attachment())
                + " after=" + after.getAttached(Aptitude.attachment()) + " loadout=" + after.getAttached(Loadout.attachment()));
        helper.assertTrue(Loadout.get(after, SkillKey.PRIMARY) == Spells.TERRA, "loadout lost on death");
        helper.assertTrue(Aptitude.attachment().isPersistent() && Loadout.attachment().isPersistent(), "not saved with the player");
        helper.assertTrue(Aptitude.attachment().copyOnDeath() && Loadout.attachment().copyOnDeath(), "not kept on death");
        done(helper, before, after);
    }

    @GameTest
    public void theSpellBookEquipsThroughTheSameRule(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SpellBook book = SpellBook.open(player);
        // Pick Terra (earth T1) and put it on Q.
        book.clickSlot(SpellBook.slotOf(Spells.TERRA), ClickType.MOUSE_LEFT);
        book.clickSlot(SpellBook.slotOf(SkillKey.DROP), ClickType.MOUSE_LEFT);
        helper.assertTrue(Loadout.get(player, SkillKey.DROP) == Spells.TERRA, "the book did not equip terra");
        // Number key 1 over Terra Motus (50) puts it on left click: earth 60 > 50, refused.
        book.clickSlot(SpellBook.slotOf(Spells.TERRA_MOTUS), ClickType.NUM_KEY_1);
        helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == Spells.FULGUR, "an over-budget spell was equipped");
        // It could still replace Terra on Q (50 of 50), so the book offers it; at earth 40 it cannot go anywhere.
        helper.assertFalse(book.loreOf(SpellBook.slotOf(Spells.TERRA_MOTUS)).stream().anyMatch(line -> line.startsWith("장착 불가")),
                "terra motus fits in place of terra");
        Aptitude.set(player, School.EARTH, 40);
        SpellBook.refresh(player);
        helper.assertTrue(book.loreOf(SpellBook.slotOf(Spells.TERRA_MOTUS)).stream().anyMatch(line -> line.startsWith("장착 불가")),
                "the book does not say why terra motus cannot be equipped");
        // Right click on Q empties it.
        book.clickSlot(SpellBook.slotOf(SkillKey.DROP), ClickType.MOUSE_RIGHT);
        helper.assertTrue(Loadout.get(player, SkillKey.DROP) == null, "right click did not empty the key");
        book.close();
        done(helper, player);
    }
}
