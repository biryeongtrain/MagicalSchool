package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Predicate;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Encounter effects and timers owned by one exam. */
final class ExamBoons {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final Identifier SPEED = MagicalSchoolMagic.id("exam_boon_speed");

    static final class PlayerState {
        final EnumMap<Boon, Integer> nextReady = new EnumMap<>(Boon.class);
        int heat;
        @Nullable Spell lastStorm;
        int steadyUntil;
        int stepUntil;
        int breathUntil;
        double stepSpeed;
        double appliedSpeed;
        boolean uniformUsed;
    }

    private final ExamRun run;
    private final List<Protection> protections = new ArrayList<>();
    private boolean fighting;
    private int encounter;

    ExamBoons(ExamRun run) {
        this.run = run;
    }

    void enter() {
        clear();
        fighting = true;
        for (RunPlayer member : run.members()) {
            member.boonState.uniformUsed = false;
        }
    }

    void clear() {
        fighting = false;
        encounter++;
        protections.forEach(Protection::discard);
        protections.clear();
        for (RunPlayer member : run.members()) {
            clearPlayer(member);
        }
    }

    void clearPlayer(RunPlayer member) {
        PlayerState state = member.boonState;
        state.steadyUntil = 0;
        state.stepUntil = 0;
        state.breathUntil = 0;
        setSpeed(member, 0);
        protections.removeIf(zone -> {
            if (zone.owner != member) {
                return false;
            }
            zone.discard();
            return true;
        });
    }

    void tick() {
        if (!fighting) {
            return;
        }
        protections.removeIf(SpriteScene::isDiscarded);
        for (RunPlayer member : run.members()) {
            refreshSpeed(member);
        }
    }

    @Nullable RunPlayer caster(@Nullable LivingEntity entity) {
        if (!fighting || !(entity instanceof ServerPlayer player) || player.level() != run.level()) {
            return null;
        }
        RunPlayer member = run.member(player);
        return member != null && member.alive() ? member : null;
    }

    private boolean ready(RunPlayer member, Boon boon) {
        return member.level(boon) > 0 && run.now() >= member.boonState.nextReady.getOrDefault(boon, 0);
    }

    private void cooldown(RunPlayer member, Boon boon, int ticks) {
        member.boonState.nextReady.put(boon, run.now() + ticks);
        if (boon != Boon.STRIKING_BOLT) {
            run.postEffects().triggered(member.player, boon);
        }
    }

    private static float power(RunPlayer member, Boon boon) {
        return boon.power(member.level(boon));
    }

    private boolean vulnerable(LivingEntity entity) {
        Boss boss = run.boss();
        return entity.isAlive() && run.isEnemy(entity) && (boss == null || boss.mob != entity || !boss.damageBlocked());
    }

    private List<LivingEntity> nearest(Vec3 at, double radius, int limit, Predicate<LivingEntity> accepts) {
        return run.enemiesNear(at, radius).stream()
                .filter(enemy -> enemy.position().distanceToSqr(at) <= radius * radius && vulnerable(enemy) && accepts.test(enemy))
                .sorted(Comparator.comparingDouble(enemy -> enemy.position().distanceToSqr(at)))
                .filter(enemy -> Targeting.exposed(run.level(), at, enemy))
                .limit(limit).toList();
    }

    void hit(RunPlayer member, LivingEntity target, School school) {
        if (school == School.FIRE && !target.isAlive() && ready(member, Boon.LEAPING_EMBER)) {
            for (LivingEntity enemy : nearest(target.position().add(0, 0.4, 0), 4, 1, e -> !e.isOnFire())) {
                cooldown(member, Boon.LEAPING_EMBER, 40);
                Statuses.ignite(member.player, enemy, power(member, Boon.LEAPING_EMBER));
                Burst.spawn(run.level(), Targeting.center(enemy), SpellElement.FIRE, 0.9f, FLAT);
            }
        }
        if (school == School.FROST && vulnerable(target) && ready(member, Boon.FIRST_FROST)) {
            var status = Statuses.peek(target);
            if (status == null || status.chillStacks() == 0 && !status.frozen()) {
                cooldown(member, Boon.FIRST_FROST, (int) power(member, Boon.FIRST_FROST) * 20);
                Statuses.splashChill(member.player, target);
            }
        }
        if (school == School.EARTH && member.player.distanceToSqr(target) <= 25) {
            if (ready(member, Boon.STEADY_FOOTING)) {
                cooldown(member, Boon.STEADY_FOOTING, (int) power(member, Boon.STEADY_FOOTING) * 20);
                member.boonState.steadyUntil = run.now() + 80;
            }
            if (ready(member, Boon.BEDROCK)) {
                cooldown(member, Boon.BEDROCK, 240);
                Vec3 at = Targeting.floor(run.level(), member.player.position(), 3);
                Protection protection = new Protection(member, at, power(member, Boon.BEDROCK) / 100);
                protections.add(protection);
                protection.start();
            }
        }
    }

    void froze(RunPlayer member, LivingEntity target) {
        if (!vulnerable(target) || !ready(member, Boon.SPREADING_RIME)) {
            return;
        }
        var nearby = nearest(target.position().add(0, 0.4, 0), 4, (int) power(member, Boon.SPREADING_RIME), enemy -> {
            var status = Statuses.peek(enemy);
            return enemy != target && (status == null || !status.frozen());
        });
        if (!nearby.isEmpty()) {
            cooldown(member, Boon.SPREADING_RIME, 80);
            for (LivingEntity enemy : nearby) {
                Statuses.splashChill(member.player, enemy);
                Burst.spawn(run.level(), Targeting.center(enemy), SpellElement.FROST, 0.8f, FLAT);
            }
        }
    }

    void thawed(RunPlayer member, LivingEntity target) {
        if (!vulnerable(target) || !ready(member, Boon.ICE_SPLINTERS)) {
            return;
        }
        var nearby = nearest(target.position().add(0, 0.4, 0), 3, 3, enemy -> enemy != target);
        if (!nearby.isEmpty()) {
            cooldown(member, Boon.ICE_SPLINTERS, 120);
            for (LivingEntity enemy : nearby) {
                boonDamage(member, enemy, power(member, Boon.ICE_SPLINTERS), SpellElement.FROST);
            }
        }
    }

    void markedDeath(LivingEntity entity) {
        var state = Statuses.peek(entity);
        if (state == null || !state.marked()) {
            return;
        }
        RunPlayer member = caster(Statuses.applier(entity, Statuses.Applied.MARK));
        if (member == null || !ready(member, Boon.TRAILING_SHADOW)) {
            return;
        }
        for (LivingEntity enemy : nearest(entity.position().add(0, 0.4, 0), 5, 1, e -> {
            var other = Statuses.peek(e);
            return e != entity && (other == null || !other.marked());
        })) {
            cooldown(member, Boon.TRAILING_SHADOW, 60);
            Statuses.mark(member.player, enemy, (int) power(member, Boon.TRAILING_SHADOW) * 20);
            Burst.spawn(run.level(), Targeting.center(enemy), SpellElement.VOID, 0.9f, FLAT);
        }
    }

    float steam(RunPlayer member, Vec3 at, List<LivingEntity> base, float damage) {
        float range = power(member, Boon.SCALDING_MIST);
        if (range == 0) {
            return 3;
        }
        for (LivingEntity enemy : nearest(at, range, 4, e -> !base.contains(e))) {
            Targeting.secondaryDamage(run.level(), member.player, enemy, damage);
        }
        run.postEffects().triggered(member.player, Boon.SCALDING_MIST);
        return range;
    }

    void fissure(RunPlayer member, LivingEntity origin) {
        float damage = power(member, Boon.SPLIT_GROUND);
        if (damage > 0) {
            for (LivingEntity enemy : nearest(origin.position().add(0, 0.4, 0), 3, 3, e -> e != origin)) {
                boonDamage(member, enemy, damage, SpellElement.EARTH);
                run.postEffects().triggered(member.player, Boon.SPLIT_GROUND);
            }
        }
    }

    void airShock(RunPlayer member, Vec3 at) {
        if (!ready(member, Boon.STRIKING_BOLT)) {
            return;
        }
        cooldown(member, Boon.STRIKING_BOLT, 100);
        int currentEncounter = encounter;
        float damage = power(member, Boon.STRIKING_BOLT);
        run.later(14, () -> {
            if (currentEncounter != encounter || caster(member.player) != member) {
                return;
            }
            run.postEffects().triggered(member.player, Boon.STRIKING_BOLT);
            Burst.spawn(run.level(), at, SpellElement.STORM, 2, FLAT);
            for (LivingEntity enemy : nearest(at, 2, 3, e -> true)) {
                Targeting.secondaryDamage(run.level(), member.player, enemy, damage);
            }
        });
    }

    void vortex(RunPlayer member, Vec3 at, LivingEntity origin) {
        if (!ready(member, Boon.EMPTY_CENTER)) {
            return;
        }
        var nearby = nearest(at, 2.8, (int) power(member, Boon.EMPTY_CENTER), e ->
                e != origin && !(e instanceof ExamEntities.SealStone) && (run.boss() == null || e != run.boss().mob));
        if (!nearby.isEmpty()) {
            cooldown(member, Boon.EMPTY_CENTER, 120);
            for (LivingEntity enemy : nearby) {
                Vec3 pull = at.subtract(enemy.position()).multiply(1, 0, 1);
                Targeting.push(enemy, pull.normalize().scale(Math.min(0.6, pull.horizontalDistance())));
            }
        }
    }

    void cooperation(RunPlayer member, RunPlayer partner) {
        if (partner.alive() && ready(member, Boon.JOINT_PRACTICE)) {
            cooldown(member, Boon.JOINT_PRACTICE, 160);
            float shield = power(member, Boon.JOINT_PRACTICE);
            Statuses.shield(member.player, 60, shield);
            Statuses.shield(partner.player, 60, shield);
            run.postEffects().triggered(partner.player, Boon.JOINT_PRACTICE);
        }
    }

    private void boonDamage(RunPlayer member, LivingEntity enemy, float damage, SpellElement color) {
        Burst.spawn(run.level(), Targeting.center(enemy), color, 1, FLAT);
        Targeting.secondaryDamage(run.level(), member.player, enemy, damage);
    }

    int castTime(RunPlayer member, Spell spell, int ticks) {
        if (spell.school() == School.FIRE && member.boonState.heat >= 2) {
            return Math.round(ticks * (1 - power(member, Boon.PREHEAT) / 100));
        }
        return ticks;
    }

    void released(RunPlayer member, Spell spell) {
        PlayerState state = member.boonState;
        if (member.level(Boon.PREHEAT) > 0) {
            if (spell.school() == School.FIRE) {
                if (state.heat >= 2) {
                    state.heat = 0;
                    run.postEffects().triggered(member.player, Boon.PREHEAT);
                }
            } else {
                state.heat = Math.min(2, state.heat + 1);
            }
        }
        if (spell.school() != School.STORM) {
            state.lastStorm = null;
            return;
        }
        if (ready(member, Boon.LIGHTNING_STEP)) {
            cooldown(member, Boon.LIGHTNING_STEP, 120);
            state.stepUntil = run.now() + 40;
            state.stepSpeed = power(member, Boon.LIGHTNING_STEP) / 100.0;
            refreshSpeed(member);
        }
        Spell previous = state.lastStorm;
        state.lastStorm = spell;
        if (previous != null && previous != spell && ready(member, Boon.RELAY)) {
            var manager = member.player.getSkillCooldownManager();
            int time = manager.getCooldown(previous.skill());
            if (time > 0) {
                cooldown(member, Boon.RELAY, 160);
                manager.setCooldown(previous.skill(), Math.max(0, time - (int) (power(member, Boon.RELAY) * 20)));
            }
        }
    }

    boolean steady(RunPlayer member) {
        if (member.boonState.steadyUntil > run.now()) {
            member.boonState.steadyUntil = 0;
            run.postEffects().triggered(member.player, Boon.STEADY_FOOTING);
            return true;
        }
        return false;
    }

    float mitigate(RunPlayer member, LivingEntity attacker, float amount) {
        float shield = 0;
        for (Protection zone : protections) {
            if (zone.covers(member.player)) {
                shield = Math.max(shield, zone.reduction);
            }
        }
        var status = Statuses.peek(attacker);
        if (member.level(Boon.DARK_KNOT) > 0 && status != null && status.marked()
                && Statuses.applier(attacker, Statuses.Applied.MARK) == member.player) {
            amount *= 1 - power(member, Boon.DARK_KNOT) / 100;
            run.postEffects().triggered(member.player, Boon.DARK_KNOT);
        }
        amount *= 1 - shield;
        if (shield > 0) {
            run.postEffects().triggered(member.player, Boon.BEDROCK);
        }
        if (member.level(Boon.SPARE_UNIFORM) > 0 && !member.boonState.uniformUsed) {
            member.boonState.uniformUsed = true;
            amount = Math.max(0, amount - power(member, Boon.SPARE_UNIFORM));
            run.postEffects().triggered(member.player, Boon.SPARE_UNIFORM);
        }
        return amount;
    }

    void lightHealed(RunPlayer member, LivingEntity target, float before, float restored) {
        if (member.player == target || caster(target) == null) {
            return;
        }
        if (ready(member, Boon.RETURNING_LIGHT) && member.player.getHealth() < member.player.getMaxHealth()) {
            cooldown(member, Boon.RETURNING_LIGHT, 60);
            bonusHeal(member, member.player, restored * power(member, Boon.RETURNING_LIGHT) / 100);
        }
        if (before <= target.getMaxHealth() * 0.4f && ready(member, Boon.RADIANT_SPREAD)) {
            run.alivePlayers().stream()
                    .filter(ally -> ally != target && ally.distanceToSqr(target) <= 25 && ally.getHealth() < ally.getMaxHealth())
                    .filter(ally -> Targeting.exposed(run.level(), Targeting.center(target), ally))
                    .min(Comparator.comparingDouble(ServerPlayer::getHealth)
                            .thenComparingDouble(ally -> ally.distanceToSqr(target)))
                    .ifPresent(ally -> {
                        cooldown(member, Boon.RADIANT_SPREAD, 120);
                        bonusHeal(member, ally, power(member, Boon.RADIANT_SPREAD));
                        run.postEffects().triggered(ally, Boon.RADIANT_SPREAD);
                    });
        }
    }

    private void bonusHeal(RunPlayer member, ServerPlayer target, float amount) {
        float before = target.getHealth();
        target.heal(amount);
        member.add(RunPlayer.Stat.SUPPORT, target.getHealth() - before);
        Burst.spawn(run.level(), Targeting.center(target), SpellElement.LIGHT, 0.8f, FLAT);
    }

    void cleansed(RunPlayer member, LivingEntity target) {
        RunPlayer ally = caster(target);
        if (ally != null && member.level(Boon.CLEAR_BREATH) > 0) {
            ally.boonState.breathUntil = Math.max(ally.boonState.breathUntil, run.now() + (int) (power(member, Boon.CLEAR_BREATH) * 20));
            refreshSpeed(ally);
            run.postEffects().triggered(ally.player, Boon.CLEAR_BREATH);
        }
    }

    private void refreshSpeed(RunPlayer member) {
        PlayerState state = member.boonState;
        int now = run.now();
        double speed = Math.max(now < state.stepUntil ? state.stepSpeed : 0, now < state.breathUntil ? 0.15 : 0);
        setSpeed(member, speed);
    }

    private static void setSpeed(RunPlayer member, double speed) {
        if (member.boonState.appliedSpeed == speed) {
            return;
        }
        member.boonState.appliedSpeed = speed;
        var movement = member.player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement != null) {
            movement.removeModifier(SPEED);
            if (speed > 0) {
                movement.addTransientModifier(new AttributeModifier(SPEED, speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    private final class Protection extends SpriteScene {
        private static final int DURATION = 80;
        private static final float DIAMETER = 6;
        private final RunPlayer owner;
        private final float reduction;
        private final int expires;
        private final SpriteLayer edge = plane("ring", 0x8BE5BB, SMOOTH);
        private final SpriteLayer sigil = plane("circle_earth_inner", 0xD4F0B4, SMOOTH);

        Protection(RunPlayer owner, Vec3 at, float reduction) {
            super(run.level(), at);
            this.owner = owner;
            this.reduction = reduction;
            this.expires = run.now() + DURATION;
        }

        boolean covers(ServerPlayer player) {
            Vec3 at = player.position();
            return run.now() < expires && Math.abs(at.y - origin.y) <= 2
                    && Targeting.horizontalDistance(at, origin) <= DIAMETER / 2
                    && Targeting.exposed(level, origin.add(0, 0.4, 0), player);
        }

        @Override
        protected boolean update() {
            if (age > DURATION) {
                return false;
            }
            float open = Ease.outCubic(Math.min(1, (age + 2) / 8f));
            float opacity = open * Math.min(1, (DURATION - age) / 8f);
            edge.pose(new Vec3(0, 0.08, 0), FLAT.orientation(), 0, DIAMETER * open, DIAMETER * open, opacity);
            sigil.pose(new Vec3(0, 0.1, 0), FLAT.orientation(), age * 0.015f, 3.8f * open, 3.8f * open, opacity * 0.7f);
            return true;
        }
    }
}
