package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.SpellInput;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Exercises the registered spells on the actual exam level and damage rules. */
final class ExamSpellChecks {
    private record Saved(RunPlayer member, Vec3 position, float health, float yaw, float pitch, Map<Boon, Integer> boons,
                         Set<Spell> owned) { }

    private final GameTestHelper helper;
    private final ExamRun run;
    private final RunPlayer caster;
    private final RunPlayer ally;
    private final Vec3 origin;
    private final List<Saved> saved = new ArrayList<>();
    private final List<LivingEntity> enemies = new ArrayList<>();
    private final List<LivingEntity> burning = new ArrayList<>();
    private LivingEntity brand;
    private LivingEntity splash;
    private LivingEntity sheltered;
    private LivingEntity overlap;
    private LivingEntity cancelled;
    private List<ServerPlayer> wardAllies;

    ExamSpellChecks(GameTestHelper helper, ExamRun run) {
        this.helper = helper;
        this.run = run;
        caster = run.members().get(2);
        ally = run.members().get(9);
        BlockPos floor = BlockPos.containing(caster.player.getX(), 113, caster.player.getZ());
        origin = Vec3.atBottomCenterOf(floor.above());
        for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-23, 0, -5), floor.offset(23, 0, 18))) {
            run.level().setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for (RunPlayer member : run.members()) {
            ServerPlayer player = member.player;
            saved.add(new Saved(member, player.position(), player.getHealth(), player.getYRot(), player.getXRot(),
                    new EnumMap<>(member.boons), Set.copyOf(member.owned)));
            member.boons.clear();
            Statuses.clear(player);
            player.getSkillManager().terminateCasting();
            move(player, 19, -3, 0);
        }
    }

    void start() {
        move(caster.player, 0, 0, 0);
        checkLibraryReward();
        for (int z = 2; z <= 7; z++) {
            burning.add(enemy(0, z));
        }
        cast(caster, Spells.CINERES);
        check(burning.stream().filter(LivingEntity::isOnFire).count() == 4, "Cineres target cap and ignite");
        check(burning.stream().filter(e -> lost(e, 5)).count() == 4, "Cineres damage");
        clearEnemies();

        move(caster.player, -7, 0, 0);
        LivingEntity frost = enemy(-7, 5);
        LivingEntity neighbor = enemy(-5, 6);
        LivingEntity distant = enemy(-11, 6);
        cast(caster, Spells.GELU);
        check(lost(frost, 4) && chill(frost) == 2 && chill(distant) == 0, "Gelu cone and chill");
        int before = chill(neighbor);
        cast(caster, Spells.SPECULUM);
        check(lost(frost, 9) && chill(frost) == 2 && chill(neighbor) == before + 2, "Speculum copies chill without draining it");
        Statuses.clear(neighbor);
        aim(caster.player, neighbor);
        cast(caster, Spells.SPECULUM);
        check(chill(neighbor) == 2, "Speculum's unchilled target receives two stacks");
        clearEnemies();

        move(caster.player, 7, 0, 0);
        LivingEntity blocked = enemy(7, 4);
        cast(caster, Spells.VALLUM);
        check(lost(blocked, 4) && Statuses.peek(blocked).rooted(), "Vallum damage and root");
        LivingEntity chilled = enemy(8, 4);
        Statuses.chill(ally.player, chilled, 3);
        var combinedHits = caster.stat(RunPlayer.Stat.COMBO);
        // Replacing the wall with a new cast allows a second target to demonstrate the base Frost-to-Earth reaction.
        cast(caster, Spells.VALLUM);
        check(lost(chilled, 11.5f) && chill(chilled) == 0 && caster.stat(RunPlayer.Stat.COMBO) > combinedHits,
                "Vallum did not trigger the Frost-to-Earth reaction");
        clearEnemies();

        move(caster.player, 7, 0, 0);
        wall(7, 10);
        List<LivingEntity> aligned = new ArrayList<>();
        for (int z = 3; z <= 11; z += 2) {
            aligned.add(enemy(7, z));
        }
        // A fifth exposed target is closer than the wall; the one behind the wall is never reached.
        LivingEntity uncapped = enemy(7, 9.3);
        cast(caster, Spells.ARCUS);
        check(aligned.subList(0, 4).stream().allMatch(e -> lost(e, 4))
                && lost(aligned.getLast(), 0) && lost(uncapped, 0), "Arcus cap and cover "
                + aligned.stream().map(LivingEntity::getHealth).toList() + " extra " + uncapped.getHealth());
        removeWall(7, 10);
        clearEnemies();

        move(caster.player, -14, 0, 0);
        LivingEntity marked = enemy(-14, 7);
        LivingEntity secondary = enemy(-12, 7);
        LivingEntity third = enemy(-11, 7);
        cast(caster, Spells.LACUNA);
        check(Statuses.applier(marked, Statuses.Applied.MARK) == caster.player
                && Statuses.applier(secondary, Statuses.Applied.MARK) == caster.player
                && Statuses.applier(third, Statuses.Applied.MARK) == null, "Lacuna marks the aimed target and its nearest neighbor");
        Targeting.damage(run.level(), ally.player, marked, 2, true, School.LIGHT);
        check(!Statuses.peek(marked).marked() && ally.stat(RunPlayer.Stat.COMBO) > 0,
                "Lacuna did not trigger Judgment from an ally's light hit");
        clearEnemies();

        checkSilence();

        move(caster.player, 0, 0, 0);
        move(ally.player, 0, 5, 0);
        ally.player.setHealth(10);
        Statuses.silence(ally.player, 80);
        cast(caster, Spells.LUMEN);
        check(ally.player.getHealth() == 14 && !Statuses.blocksCasting(ally.player), "Lumen heals and cleanses its ally");
        move(ally.player, 3, 5, 0);
        caster.player.setHealth(10);
        cast(caster, Spells.LUMEN);
        check(caster.player.getHealth() == 14, "Lumen falls back to self");

        wardAllies = run.members().stream().filter(member -> member != caster).limit(5).map(member -> member.player).toList();
        for (int i = 0; i < wardAllies.size(); i++) {
            ServerPlayer student = wardAllies.get(i);
            Statuses.clear(student);
            student.setHealth(10);
            move(student, (i % 2 == 0 ? -1 : 1) * 0.85, 3 + i, 0);
        }
        caster.player.setHealth(10);
        wall(-1, 6);
        cast(caster, Spells.LUCERNA);
        check(caster.player.getHealth() == 15 && caster.player.getAbsorptionAmount() == 4, "Lucerna heals and shields the caster");
        check(wardAllies.stream().filter(player -> player.getHealth() == 15 && player.getAbsorptionAmount() == 4).count() == 3
                && wardAllies.get(4).getHealth() == 10, "Lucerna caps allies and respects cover");
        removeWall(-1, 6);
        Statuses.clear(caster.player);
        for (int i = 0; i < wardAllies.size(); i++) {
            Statuses.clear(wardAllies.get(i));
            move(wardAllies.get(i), 16, -3 + i, 0);
        }
        move(caster.player, 0, 0, 25);
        cast(caster, Spells.PRAESIDIUM);
        for (int i = 0; i < wardAllies.size(); i++) {
            move(wardAllies.get(i), (i - 2) * 0.55, 3.8, 0);
        }

        move(caster.player, 14, 0, 0);
        brand = enemy(14, 8);
        splash = enemy(16, 8);
        sheltered = enemy(11, 8);
        wall(12, 8);
        cast(caster, Spells.FORNAX);
        check(lost(brand, 0), "Fornax hit before the warning");

        move(caster.player, -14, 0, 0);
        enemy(-14.8, 6);
        enemy(-13.2, 6);
        overlap = enemy(-14, 7);
        cast(caster, Spells.FULMEN);
        check(lost(overlap, 0), "Fulmen hit before the warning");

        move(ally.player, 21, 0, 0);
        cancelled = enemy(21, 6);
        cast(ally, Spells.FORNAX);
        ally.life = RunPlayer.Life.DOWNED;
    }

    private void checkLibraryReward() {
        ServerPlayer player = caster.player;
        var savedLoadout = player.getAttached(Loadout.attachment());
        var savedAptitude = new EnumMap<>(caster.aptitude);
        caster.owned.remove(Spells.CINERES);
        caster.aptitude.put(School.FIRE, 100);
        check(Loadout.accessReason(player, Spells.CINERES) != null, "the new spell was available before the reward");
        Random draws = new Random(124);
        for (int i = 0; i < 80; i++) {
            var reward = run.rewardSelection(caster, ExamAdmissions.Reward.SPELL, draws, false);
            check(reward.kind() == Offer.Kind.SPELL && reward.cards().size() == 3, "the library did not offer three spells");
            for (int card = 0; card < reward.cards().size(); card++) {
                if (reward.cards().get(card).title().equals(Spells.CINERES.name())) {
                    reward.apply().accept(card);
                    check(caster.owned.contains(Spells.CINERES) && Loadout.set(player, SkillKey.PRIMARY,
                            Spells.CINERES) instanceof Loadout.Result.Ok, "the drawn spell could not be equipped");
                    player.setAttached(Loadout.attachment(), savedLoadout);
                    caster.aptitude.clear();
                    caster.aptitude.putAll(savedAptitude);
                    return;
                }
            }
        }
        check(false, "the library never offered a new spell");
    }

    private void checkSilence() {
        move(caster.player, 14, 0, 0);
        Vec3 spot = origin.add(14, 0, 7);
        Foe foe = Objects.requireNonNull(Foe.spawn(run.level(), Foe.Kind.PROCTOR, spot, 40, 1, null,
                AABB.ofSize(spot, 20, 5, 20), run.foeTeam(), run.now() - 200));
        foe.mob.setNoAi(true);
        foe.mob.setTarget(caster.player);
        foe.tick(run.level(), List.of(caster.player), run.now(), run);
        float contribution = caster.stat(RunPlayer.Stat.CONTROL);
        cast(caster, Spells.SILENTIUM);
        check(lost(foe.mob, 7) && Statuses.applier(foe.mob, Statuses.Applied.SILENCE) == caster.player, "Silentium damage and silence");
        foe.tick(run.level(), List.of(caster.player), run.now(), run);
        foe.tick(run.level(), List.of(caster.player), run.now(), run);
        check(caster.stat(RunPlayer.Stat.CONTROL) == contribution + 3, "Silentium credits one real interrupt");
        foe.discard();
    }

    void finish() {
        check(lost(brand, 12) && lost(splash, 7) && splash.isOnFire() && lost(sheltered, 0), "Fornax burst and cover");
        check(lost(overlap, 7), "Fulmen damaged the overlap once");
        check(lost(cancelled, 0), "the downed caster's brand still exploded");
        check(wardAllies.stream().filter(player -> player.getAbsorptionAmount() == 6).count() == 4
                && wardAllies.stream().noneMatch(player -> player.getAbsorptionAmount() > 6),
                "Praesidium shield or zone cap");
        ally.life = RunPlayer.Life.ALIVE;
        removeWall(12, 8);
        clearEnemies();
        for (Saved entry : saved) {
            RunPlayer member = entry.member();
            ServerPlayer player = member.player;
            Statuses.clear(player);
            member.boons.clear();
            member.boons.putAll(entry.boons());
            member.owned.clear();
            member.owned.addAll(entry.owned());
            Vec3 at = entry.position();
            player.teleportTo(run.level(), at.x, at.y, at.z, Set.of(), entry.yaw(), entry.pitch(), true);
            player.setHealth(entry.health());
        }
    }

    private void cast(RunPlayer member, Spell spell) {
        member.owned.add(spell);
        ServerPlayer player = member.player;
        player.getSkillCooldownManager().setCooldown(spell.skill(), 0);
        SpellInput.cast(player, spell);
        var instance = player.getSkillManager().getCastingInstance(spell.skill());
        check(instance != null, "cast did not start: " + spell.name());
        for (int i = 0; i < instance.getDurationTicks(); i++) {
            player.doTick();
        }
        check(!player.getSkillManager().isCasting(), "cast did not end: " + spell.name());
    }

    private LivingEntity enemy(double x, double z) {
        var entity = Objects.requireNonNull(EntityTypes.HUSK.create(run.level(), EntitySpawnReason.COMMAND));
        entity.setNoAi(true);
        entity.setPersistenceRequired();
        entity.addTag(Foe.TAG);
        Vec3 at = origin.add(x, 0, z);
        entity.snapTo(at.x, at.y, at.z, 0, 0);
        entity.setOnGround(true);
        run.level().addFreshEntity(entity);
        enemies.add(entity);
        return entity;
    }

    private void clearEnemies() {
        enemies.forEach(LivingEntity::discard);
        enemies.clear();
    }

    private void move(ServerPlayer player, double x, double z, float pitch) {
        Vec3 at = origin.add(x, 0, z);
        player.teleportTo(run.level(), at.x, at.y, at.z, Set.of(), 0, pitch, true);
    }

    private void aim(ServerPlayer player, LivingEntity target) {
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
    }

    private void wall(int x, int z) {
        setWall(x, z, Blocks.STONE);
    }

    private void removeWall(int x, int z) {
        setWall(x, z, Blocks.AIR);
    }

    private void setWall(int x, int z, net.minecraft.world.level.block.Block block) {
        for (int y = 0; y < 3; y++) {
            run.level().setBlockAndUpdate(BlockPos.containing(origin.add(x, y, z)), block.defaultBlockState());
        }
    }

    private static boolean lost(LivingEntity mob, float damage) {
        return Math.abs(mob.getMaxHealth() - mob.getHealth() - damage) < 0.001f;
    }

    private static int chill(LivingEntity mob) {
        var state = Statuses.peek(mob);
        return state != null ? state.chillStacks() : 0;
    }

    private void check(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }
}
