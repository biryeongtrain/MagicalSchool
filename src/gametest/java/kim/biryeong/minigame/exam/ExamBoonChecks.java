package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.SpellInput;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Runs with the simulated raid and a controlled floor inside the actual exam level. */
final class ExamBoonChecks {
    private record Saved(RunPlayer member, Vec3 position, float health, Map<Boon, Integer> boons) {}

    private final GameTestHelper helper;
    private final ExamRun run;
    private final RunPlayer caster;
    private final RunPlayer ally;
    private final Vec3 center;
    private final List<Saved> saved = new ArrayList<>();
    private final List<LivingEntity> targets = new ArrayList<>();
    private final List<LivingEntity> boltTargets = new ArrayList<>();
    private LivingEntity thawNeighbor;
    private float thawHealth;
    private int launchTick;
    private float boltHealth;

    ExamBoonChecks(GameTestHelper helper, ExamRun run, ServerPlayer caster, ServerPlayer ally) {
        this.helper = helper;
        this.run = run;
        this.caster = run.member(caster);
        this.ally = run.member(ally);
        var floor = BlockPos.containing(caster.getX(), 110, caster.getZ());
        center = Vec3.atBottomCenterOf(floor.above());
        for (var pos : BlockPos.betweenClosed(floor.offset(-12, 0, -12), floor.offset(12, 0, 12))) {
            run.level().setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for (RunPlayer member : run.members()) {
            saved.add(new Saved(member, member.player.position(), member.player.getHealth(), new EnumMap<>(member.boons)));
            member.graceUntil = 0;
            member.boons.clear();
            member.player.getSkillManager().terminateCasting();
            Statuses.clear(member.player);
            move(member.player, center);
            member.player.setHealth(member.player.getMaxHealth());
        }
    }

    void start() {
        for (Boon boon : Boon.values()) {
            if (boon.hasRankValues()) {
                caster.boons.put(boon, 3);
            }
        }
        // The whole party casts a close earth hit in the same tick. Only the strongest reduction applies.
        LivingEntity earthTarget = target(2, 0);
        for (RunPlayer member : run.members()) {
            member.boons.putIfAbsent(Boon.BEDROCK, 1);
            hit(member, earthTarget, School.EARTH, 0.3f);
        }
        var enemyHit = run.level().damageSources().mobAttack(earthTarget);
        near(run.capEnemyDamage(ally.player, enemyHit, 4), 3, "overlapping Bedrock");
        Statuses.mark(caster.player, earthTarget, 40);
        near(run.capEnemyDamage(caster.player, enemyHit, 8), 0.8f, "Bedrock, Dark Knot, and the first Spare Uniform hit");
        near(run.capEnemyDamage(caster.player, enemyHit, 8), 4.8f, "Spare Uniform was spent");

        caster.player.getSkillCooldownManager().setCooldown(Spells.GLACIES.skill(), 0);
        SpellInput.cast(caster.player, Spells.GLACIES);
        check(caster.player.getSkillManager().isCasting(), "cannot start test cast");
        run.hurt(caster.player, earthTarget, 1);
        check(caster.player.getSkillManager().isCasting(), "Steady Footing failed");
        run.hurt(caster.player, earthTarget, 1);
        check(!caster.player.getSkillManager().isCasting(), "Steady Footing protected twice");

        LivingEntity frost = target(0, 6);
        LivingEntity spread = target(1, 6);
        hit(caster, frost, School.FROST, 1);
        check(Statuses.peek(frost).chillStacks() == 1, "First Frost did not add chill");
        Statuses.chill(caster.player, frost, 4);
        check(Statuses.peek(frost).frozen() && Statuses.peek(spread).chillStacks() == 1, "Spreading Rime did not spread");

        // The base steam hit has one victim and the outer ring has six candidates, including one behind a wall.
        LivingEntity steam = target(-6, -5);
        var ring = List.of(target(-2, -5), target(-6, -1), target(-10, -5), target(-6, -9), target(-3, -2), target(-9, -8));
        for (int y = 0; y < 3; y++) {
            run.level().setBlockAndUpdate(BlockPos.containing(center.add(-8, y, -5)), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        Statuses.freeze(ally.player, steam, 20, true, 0);
        hit(caster, steam, School.FIRE, 2);
        check(ring.stream().filter(mob -> mob.getHealth() < mob.getMaxHealth()).count() == 4, "Scalding Mist did not cap at four");
        check(ring.get(2).getHealth() == ring.get(2).getMaxHealth(), "Scalding Mist hit through a wall");
        near(caster.player.getAbsorptionAmount(), 4, "Joint Practice caster shield");
        near(ally.player.getAbsorptionAmount(), 4, "Joint Practice partner shield");

        LivingEntity corpse = target(8, -5);
        LivingEntity next = target(9, -5);
        Statuses.mark(caster.player, corpse, 20);
        corpse.setHealth(1);
        hit(caster, corpse, School.FIRE, 4);
        check(!corpse.isAlive() && next.isOnFire() && Statuses.applier(next, Statuses.Applied.MARK) == caster.player,
                "Leaping Ember or Trailing Shadow missed the nearest target");
        LivingEntity noChain = target(10, -5);
        next.setHealth(1);
        Targeting.secondaryDamage(run.level(), caster.player, next, 8);
        check(!next.isAlive() && !noChain.isOnFire() && Statuses.peek(noChain) == null, "secondary damage started another boon");

        LivingEntity fissure = target(9, 1);
        LivingEntity fissureNeighbor = target(9, 2);
        Statuses.chill(ally.player, fissure, 3);
        hit(caster, fissure, School.EARTH, 1);
        near(fissureNeighbor.getHealth(), fissureNeighbor.getMaxHealth() - 5, "Split Ground");

        LivingEntity vortex = target(9, 7);
        LivingEntity inward = target(10, 7);
        Statuses.ignite(ally.player, vortex, 3);
        hit(caster, vortex, School.VOID, 1);
        check(inward.getDeltaMovement().x < 0, "Empty Center failed to pull a nearby foe");

        var patient = ally.player;
        var second = run.members().stream().filter(member -> member != caster && member != ally).findFirst().orElseThrow().player;
        caster.player.setHealth(15);
        patient.setHealth(7);
        second.setHealth(5);
        Targeting.lightHeal(caster.player, patient, 4);
        near(patient.getHealth(), 11, "light heal");
        near(caster.player.getHealth(), 16.8f, "Returning Light");
        near(second.getHealth(), 10, "Radiant Spread");
        double speed = patient.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Statuses.cleanse(caster.player, patient);
        check(patient.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed, "Clear Breath started with nothing to cleanse");
        Statuses.silence(patient, 40);
        Statuses.cleanse(caster.player, patient);
        check(patient.getAttributeValue(Attributes.MOVEMENT_SPEED) > speed * 1.14, "Clear Breath did not grant speed");

        var manager = caster.player.getSkillCooldownManager();
        manager.setCooldown(Spells.SCINTILLA.skill(), 100);
        run.boons().released(caster, Spells.SCINTILLA);
        check(caster.player.getAttributeValue(Attributes.MOVEMENT_SPEED) > speed * 1.19, "Lightning Step did not grant speed");
        run.boons().released(caster, Spells.FULGUR);
        check(manager.getCooldown(Spells.SCINTILLA.skill()) == 50, "Relay did not reduce the first spell's cooldown");
        SpellInput.cast(caster.player, Spells.IGNIS);
        var cast = caster.player.getSkillManager().getCastingInstance(Spells.IGNIS.skill());
        check(cast != null && cast.getDurationTicks() == Math.round(Spells.IGNIS.castTicks() * 0.65f), "Preheat did not shorten Sigil's cast");
        check(caster.player.getSkillManager().cancelCasting() && caster.boonState.heat == 2, "cancelling spent Preheat");
        SpellInput.cast(caster.player, Spells.IGNIS);
        var retry = caster.player.getSkillManager().getCastingInstance(Spells.IGNIS.skill());
        check(retry != null, "the preheated fire spell could not be restarted");
        // The simulated connection does not send the movement packets that drive a real player's doTick.
        for (int i = 0; i < retry.getDurationTicks(); i++) {
            caster.player.doTick();
        }
        check(caster.boonState.heat == 0, "the completed fire cast did not spend Preheat");

        LivingEntity lifted = target(-5, 6);
        for (int i = 0; i < 4; i++) {
            boltTargets.add(target(-6.6 + i * 0.37, 7));
        }
        boltHealth = boltTargets.getFirst().getMaxHealth();
        check(!lifted.onGround() && !lifted.isNoGravity(), "airborne fixture");
        hit(caster, lifted, School.STORM, 0.5f);
        check(boltTargets.stream().allMatch(mob -> mob.getHealth() == boltHealth), "Striking Bolt hit during the warning");
        launchTick = run.now();

        LivingEntity thaw = target(5, 6);
        thawNeighbor = target(6, 6);
        thawHealth = thawNeighbor.getHealth();
        Statuses.freeze(caster.player, thaw, 4, true, 0);
    }

    void finish() {
        check(run.now() - launchTick >= 14, "the delayed proc was checked early");
        check(boltTargets.stream().filter(mob -> mob.getHealth() < boltHealth).count() == 2,
                "Striking Bolt did not hit the origin and at most two others");
        near(thawNeighbor.getHealth(), thawHealth - 6, "Ice Splinters on a natural thaw");
        var server = run.level().getServer();
        org.slf4j.LoggerFactory.getLogger("EXAMCHECK").info("Boons, {} simulated players, average tick {} ms",
                run.playerCount(), server.getAverageTickTimeNanos() / 1_000_000.0);
        targets.forEach(LivingEntity::discard);
        for (Saved entry : saved) {
            RunPlayer member = entry.member();
            member.player.getSkillManager().terminateCasting();
            Statuses.clear(member.player);
            run.boons().clearPlayer(member);
            member.boons.clear();
            member.boons.putAll(entry.boons());
            move(member.player, entry.position());
            member.player.setHealth(entry.health());
        }
    }

    private LivingEntity target(double x, double z) {
        var mob = java.util.Objects.requireNonNull(EntityTypes.HUSK.create(run.level(), EntitySpawnReason.COMMAND));
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.addTag(Foe.TAG);
        Vec3 pos = center.add(x, 0, z);
        mob.snapTo(pos.x, pos.y, pos.z, 0, 0);
        run.level().addFreshEntity(mob);
        targets.add(mob);
        return mob;
    }

    private void move(ServerPlayer player, Vec3 pos) {
        player.teleportTo(run.level(), pos.x, pos.y, pos.z, Set.of(), 0, 75, true);
    }

    private void hit(RunPlayer member, LivingEntity target, School school, float amount) {
        check(Targeting.damage(run.level(), member.player, target, amount, true, school), "test spell did not hit");
    }

    private void near(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < 0.001f, message + " (" + actual + " vs " + expected + ")");
    }

    private void check(boolean ok, String message) {
        helper.assertTrue(ok, message);
    }
}
