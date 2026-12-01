package kim.biryeong.minigame;

import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.zuttomae.sigil.api.skill.SkillResponse;

/**
 * Server-side behaviour of the spell prototype: registration, cast timing, cooldowns, interruption and
 * that spells reach their targets. Nothing here looks at a client, so it says nothing about visuals.
 */
public final class MagicGameTest {
    private static final Identifier SOURCE = Identifier.fromNamespaceAndPath("magicalschool", "gametest");
    /** Longer than any cast plus the flight of its projectile; the default limit is one second. */
    private static final int LONG = 100;

    /** A caster that stands still in mid-air, facing down the structure's z axis. */
    private static Mob caster(GameTestHelper helper, Spell spell) {
        Mob caster = helper.spawnWithNoFreeWill(EntityTypes.PIG, 4.5f, 3f, 1.5f);
        caster.setNoGravity(true);
        caster.getSkillContainer().addTransientSkill(spell.skill(), SOURCE);
        return caster;
    }

    private static IronGolem targetInFrontOf(GameTestHelper helper, Mob caster) {
        IronGolem target = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, 4.5f, 2f, 6.5f);
        target.setNoGravity(true);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0, target.getBbHeight() * 0.5, 0));
        return target;
    }

    private static void cast(GameTestHelper helper, LivingEntity caster, Spell spell) {
        SkillResponse response = caster.getSkillManager().castSkill(spell.skill());
        helper.assertTrue(response instanceof SkillResponse.Success, spell.name() + " did not start: " + response);
    }

    @GameTest(maxTicks = LONG)
    public void castTakesItsCastTimeThenStartsTheCooldown(GameTestHelper helper) {
        Spell spell = Spells.IGNIS;
        Mob caster = caster(helper, spell);
        cast(helper, caster, spell);
        helper.assertTrue(caster.getSkillManager().isCasting(), "caster should be casting");
        helper.assertTrue(caster.getSkillManager().castSkill(spell.skill()) instanceof SkillResponse.Failure,
                "a second cast must be refused while one is in progress");

        helper.runAfterDelay(spell.castTicks() - 3, () -> {
            helper.assertTrue(caster.getSkillManager().isCasting(), "cast ended before its cast time");
            helper.assertTrue(caster.getSkillCooldownManager().getCooldown(spell.skill()) == 0, "cooldown started before the release");
        });
        helper.runAfterDelay(spell.castTicks() + 3, () -> {
            helper.assertFalse(caster.getSkillManager().isCasting(), "cast did not end after its cast time");
            int cooldown = caster.getSkillCooldownManager().getCooldown(spell.skill());
            helper.assertTrue(cooldown > spell.cooldownTicks() - 10 && cooldown <= spell.cooldownTicks(), "unexpected cooldown " + cooldown);
            helper.assertTrue(caster.getSkillManager().castSkill(spell.skill()) instanceof SkillResponse.Failure,
                    "the spell must not be castable during its cooldown");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = LONG)
    public void casterCanBackOutOnlyBeforeTheCommitPoint(GameTestHelper helper) {
        Spell spell = Spells.NOX;
        Mob early = caster(helper, spell);
        Mob late = caster(helper, spell);
        cast(helper, early, spell);
        cast(helper, late, spell);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(early.getSkillManager().cancelCasting(), "an early cancel must be allowed");
            helper.assertFalse(early.getSkillManager().isCasting(), "cancel did not end the cast");
            helper.assertTrue(early.getSkillCooldownManager().getCooldown(spell.skill()) == 0, "a cancelled cast must not cost a cooldown");
        });
        helper.runAfterDelay(spell.castTicks() - 3, () -> {
            helper.assertFalse(late.getSkillManager().cancelCasting(), "a cancel just before the release must be refused");
            helper.assertTrue(late.getSkillManager().isCasting(), "the refused cancel ended the cast");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = LONG)
    public void damageBreaksACastAndCostsAShortCooldown(GameTestHelper helper) {
        Spell spell = Spells.NOX;
        Mob caster = caster(helper, spell);
        cast(helper, caster, spell);

        helper.runAfterDelay(8, () -> {
            caster.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 1);
            helper.assertFalse(caster.getSkillManager().isCasting(), "damage did not interrupt the cast");
            int cooldown = caster.getSkillCooldownManager().getCooldown(spell.skill());
            helper.assertTrue(cooldown > 0 && cooldown < spell.cooldownTicks(), "an interrupted cast should cost a short cooldown, got " + cooldown);
            helper.succeed();
        });
    }

    @GameTest(maxTicks = LONG)
    public void ignisHitsWhatTheCasterLooksAt(GameTestHelper helper) {
        spellDamagesTarget(helper, Spells.IGNIS);
    }

    @GameTest(maxTicks = LONG)
    public void glaciesHitsWhatTheCasterLooksAt(GameTestHelper helper) {
        spellDamagesTarget(helper, Spells.GLACIES);
    }

    @GameTest(maxTicks = LONG)
    public void fulgurHitsWhatTheCasterLooksAt(GameTestHelper helper) {
        spellDamagesTarget(helper, Spells.FULGUR);
    }

    @GameTest(maxTicks = 2 * LONG)
    public void noxHitsWhatTheCasterLooksAt(GameTestHelper helper) {
        spellDamagesTarget(helper, Spells.NOX);
    }

    @GameTest(maxTicks = LONG)
    public void luxHitsWhatTheCasterLooksAt(GameTestHelper helper) {
        spellDamagesTarget(helper, Spells.LUX);
    }

    @GameTest(maxTicks = LONG)
    public void luxKeepsTheCasterBusyForItsWholeChannel(GameTestHelper helper) {
        Spell spell = Spells.LUX;
        Mob caster = caster(helper, spell);
        cast(helper, caster, spell);

        helper.runAfterDelay(spell.castTicks() + spell.channelTicks() / 2, () ->
                helper.assertTrue(caster.getSkillManager().isCasting(), "the channel ended early"));
        helper.runAfterDelay(spell.totalTicks() + 3, () -> {
            helper.assertFalse(caster.getSkillManager().isCasting(), "the channel did not end");
            helper.assertTrue(caster.getSkillCooldownManager().getCooldown(spell.skill()) > 0, "no cooldown after the channel");
            helper.succeed();
        });
    }

    private static void spellDamagesTarget(GameTestHelper helper, Spell spell) {
        Mob caster = caster(helper, spell);
        IronGolem target = targetInFrontOf(helper, caster);
        float before = target.getHealth();
        cast(helper, caster, spell);
        helper.runAfterDelay(spell.castTicks() - 3, () ->
                helper.assertTrue(target.getHealth() == before, spell.name() + " hurt its target before the circle was complete"));
        helper.succeedWhen(() -> helper.assertTrue(target.getHealth() < before, spell.name() + " has not damaged its target"));
    }

    /**
     * Regression for a server crash (ConcurrentModificationException in Statuses.tick): frostbite killing a creature
     * runs the death handler, which removes its entry while the status loop is iterating.
     */
    @GameTest(maxTicks = 120)
    public void frostbiteThatKillsDoesNotBreakTheStatusLoop(GameTestHelper helper) {
        java.util.List<LivingEntity> victims = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            var husk = helper.spawn(EntityTypes.HUSK, new net.minecraft.world.phys.Vec3(1.5 + i, 1, 1.5));
            husk.setNoAi(true);
            husk.setHealth(1);
            kim.biryeong.minigame.magic.status.Statuses.frostbite(husk, husk, 40, 50);
            kim.biryeong.minigame.magic.status.Statuses.chill(husk, husk, 1);
            victims.add(husk);
        }
        helper.succeedWhen(() -> {
            for (LivingEntity victim : victims) {
                helper.assertTrue(!victim.isAlive(), "a victim survived its frostbite");
                helper.assertTrue(kim.biryeong.minigame.magic.status.Statuses.peek(victim) == null, "a dead victim kept its statuses");
            }
        });
    }
}
