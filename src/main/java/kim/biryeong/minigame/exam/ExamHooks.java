package kim.biryeong.minigame.exam;

import java.util.Map;
import java.util.WeakHashMap;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.SpellHooks;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.StatusState;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.pvp.DamagePopup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The exam's rules on top of the spells: boons (각인), elemental reactions (원소 반응, design doc 5.6), the boss
 * health scale, ink turtle guards and contribution counting. Spells outside a run are left alone: every method
 * first looks up the run of the caster or target and returns the neutral value without one.
 *
 * <p>A reaction fires when a spell of one school hits a foe holding another school's status. If another player
 * set the status the reaction is at full strength and both are credited with a combo; if the caster set it
 * themselves, half.
 */
final class ExamHooks implements SpellHooks {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private final Map<LivingEntity, int[]> staticHits = new WeakHashMap<>();
    private final Map<LivingEntity, Integer> faultUntil = new WeakHashMap<>();
    private final Map<LivingEntity, Integer> reactionCooldown = new WeakHashMap<>();

    static void register() {
        SpellHooks.register(new ExamHooks());
    }

    private static float level(RunPlayer player, Boon boon, float base, float perLevel) {
        int level = player.level(boon);
        return level <= 0 ? 0 : base + perLevel * (level - 1);
    }

    /**
     * Students fight crowds: plain hits from foes do not break a cast, only the telegraphed attacks (curses, slams,
     * boss patterns), which can be dodged. Outside a run the usual rule holds.
     */
    @Override
    public boolean interrupts(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float damage) {
        ExamRun run = ExamGame.runOf(entity);
        if (run == null || !(entity instanceof ServerPlayer player) || run.member(player) == null) {
            return true;
        }
        RunPlayer member = run.boons().caster(player);
        return run.telegraphHit() && (member == null || !player.getSkillManager().isCasting() || !run.boons().steady(member));
    }

    @Override
    public float damage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount, @Nullable School school) {
        ExamRun run = ExamGame.runOf(target);
        if (run == null) {
            return amount;
        }
        RunPlayer from = caster instanceof ServerPlayer p ? run.member(p) : null;
        if (from != null && school != null) {
            StatusState state = Statuses.peek(target);
            float mul = 1;
            if (school == School.FIRE) {
                mul += level(from, Boon.KINDLING, 0.25f, 0.15f);
            }
            if (state != null && state.chillStacks() > 0) {
                mul += level(from, Boon.RIME, 0.15f, 0.10f);
            }
            if (state != null && state.frozen()) {
                mul += level(from, Boon.CRYSTAL, 0.40f, 0.20f);
            }
            if (state != null && state.marked()) {
                mul += level(from, Boon.EVENT_HORIZON, 0.20f, 0.10f);
            }
            mul += level(from, Boon.GLASS_CANNON, 0.35f, 0.15f);
            amount *= mul;
        }
        Foe foe = run.foe(target);
        if (foe != null) {
            amount = foe.guard(caster, amount);
            if (run.warded(foe)) {
                amount *= 0.7f;
            }
        }
        Boss boss = run.boss();
        if (boss != null && boss.mob == target) {
            amount = boss.scale(amount);
        }
        return amount;
    }

    @Override
    public void damaged(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount,
                        @Nullable School school, boolean hurt) {
        ExamRun run = ExamGame.runOf(target);
        if (run == null || !hurt || !run.isEnemy(target)) {
            return;
        }
        RunPlayer from = caster instanceof ServerPlayer p ? run.member(p) : null;
        if (from == null) {
            return;
        }
        Boss boss = run.boss();
        float raw = boss != null && boss.mob == target ? amount * boss.effectiveHealth / Boss.VANILLA_HEALTH : amount;
        if (from.level(Boon.SIPHON) > 0) {
            float before = from.player.getHealth();
            from.player.heal(raw * level(from, Boon.SIPHON, 0.06f, 0.03f));
            if (from.player.getHealth() > before) {
                run.postEffects().triggered(from.player, Boon.SIPHON);
            }
        }
        if (school == null) {
            return;
        }
        if (run.boons().caster(caster) == from) {
            run.boons().hit(from, target, school);
        }
        int now = run.now();
        switch (school) {
            case EARTH -> {
                if (from.level(Boon.AFTERSHOCK) > 0) {
                    float echo = raw * level(from, Boon.AFTERSHOCK, 0.5f, 0.25f);
                    run.later(20, () -> {
                        if (target.isAlive()) {
                            Burst.spawn(level, Targeting.center(target), SpellElement.EARTH, 1.2f, FLAT);
                            Targeting.damage(level, from.player, target, echo, true, null);
                            run.postEffects().triggered(from.player, Boon.AFTERSHOCK);
                        }
                    });
                }
                if (from.level(Boon.FAULT) > 0 && faultUntil.getOrDefault(target, 0) <= now && !(boss != null && boss.mob == target)) {
                    faultUntil.put(target, now + 60);
                    Statuses.root(from.player, target, Math.round(12 + 6 * (from.level(Boon.FAULT) - 1)));
                    run.postEffects().triggered(from.player, Boon.FAULT);
                }
            }
            case STORM -> {
                if (from.level(Boon.STATIC) > 0) {
                    int[] hits = staticHits.computeIfAbsent(target, k -> new int[1]);
                    if (++hits[0] % 3 == 0
                            && chain(level, run, from, target, 3 + 2 * (from.level(Boon.STATIC) - 1), SpellElement.STORM)) {
                        run.postEffects().triggered(from.player, Boon.STATIC);
                    }
                }
            }
            case VOID -> {
                if (from.level(Boon.UMBRAL_MARK) > 0) {
                    Statuses.mark(from.player, target, 60 + 20 * (from.level(Boon.UMBRAL_MARK) - 1));
                    run.postEffects().triggered(from.player, Boon.UMBRAL_MARK);
                }
            }
            default -> {
            }
        }
        react(level, run, from, target, raw, school, now);
    }

    private void react(ServerLevel level, ExamRun run, RunPlayer from, LivingEntity target, float amount, School school, int now) {
        if (reactionCooldown.getOrDefault(target, 0) > now) {
            return;
        }
        StatusState state = Statuses.peek(target);
        String name = null;
        Statuses.Applied status = null;
        SpellElement look = school.element();
        Boss boss = run.boss();
        float boost = boss != null && boss.mob == target && boss.stunned() ? 1.5f : 1;
        if (school == School.FIRE && state != null && state.frozen()) {
            name = "증기 폭발";
            status = Statuses.Applied.FREEZE;
        } else if (school == School.EARTH && state != null && state.chillStacks() >= 3) {
            name = "균열";
            status = Statuses.Applied.CHILL;
        } else if (school == School.STORM && state != null && state.rooted()) {
            name = "과충전";
            status = Statuses.Applied.ROOT;
        } else if (school == School.STORM && !target.onGround() && target.getDeltaMovement().y > -2 && !target.isNoGravity()) {
            name = "공중 감전";
        } else if (school == School.LIGHT && state != null && state.marked()) {
            name = "심판";
            status = Statuses.Applied.MARK;
        } else if (school == School.VOID && target.isOnFire()) {
            name = "화염 소용돌이";
            status = Statuses.Applied.IGNITE;
        }
        if (name == null) {
            return;
        }
        LivingEntity applier = status != null ? Statuses.applier(target, status) : null;
        boolean together = applier != null && applier != from.player;
        float efficiency = (applier == null || together ? 1 : 0.5f) * boost;
        reactionCooldown.put(target, now + 10);
        Vec3 at = Targeting.center(target);
        ExamBoons boons = run.boons();
        boolean applyBoons = boons.caster(from.player) == from;
        switch (name) {
            case "증기 폭발" -> {
                Statuses.consumeFreeze(target);
                float splash = amount * 0.6f * efficiency + 3 * efficiency;
                var base = run.enemiesNear(at, 3);
                for (LivingEntity near : base) {
                    if (applyBoons && from.level(Boon.SCALDING_MIST) > 0 && near != target && !Targeting.exposed(level, at, near)) {
                        continue;
                    }
                    Targeting.damage(level, from.player, near, splash, true, null);
                }
                float radius = applyBoons ? boons.steam(from, at, base, splash) : 3;
                Burst.shockwave(level, at, SpellElement.FROST, radius, FLAT);
                Burst.spawn(level, at, SpellElement.FIRE, 2.5f, FLAT);
            }
            case "균열" -> {
                int stacks = Statuses.consumeChill(target);
                Targeting.damage(level, from.player, target, stacks * 2.5f * efficiency, true, null);
                if (applyBoons) {
                    boons.fissure(from, target);
                }
                Burst.shockwave(level, Targeting.floor(level, target.position(), 3).add(0, 0.1, 0), SpellElement.EARTH, 2.5f, FLAT);
            }
            case "과충전" -> chain(level, run, from, target, 4 * efficiency, SpellElement.STORM);
            case "공중 감전" -> {
                Targeting.damage(level, from.player, target, Math.max(2, amount) * efficiency, true, null);
                if (applyBoons) {
                    boons.airShock(from, Targeting.floor(level, target.position(), 4).add(0, 0.15, 0));
                }
                Burst.spawn(level, at, SpellElement.STORM, 1.6f, FLAT);
            }
            case "심판" -> {
                Statuses.consumeMark(target);
                Targeting.damage(level, from.player, target, 7 * efficiency, true, null);
                for (ServerPlayer ally : run.alivePlayers()) {
                    if (ally.position().distanceTo(target.position()) <= 5) {
                        Targeting.heal(from.player, ally, 3 * efficiency);
                    }
                }
                Burst.shockwave(level, at, SpellElement.LIGHT, 4, FLAT);
            }
            default -> {
                for (LivingEntity near : run.enemiesNear(at, 2.8)) {
                    Targeting.damage(level, from.player, near, 4 * efficiency, true, null);
                    Statuses.ignite(from.player, near, 2);
                }
                if (applyBoons) {
                    boons.vortex(from, at, target);
                }
                Burst.shockwave(level, at, SpellElement.FIRE, 2.8f, FLAT);
                Burst.spawn(level, at, SpellElement.VOID, 2f, FLAT);
            }
        }
        int color = together ? 0xFFD36B : look.mid;
        DamagePopup.word(level, at.add(0, 0.9, 0), Component.literal(name + (together ? " · 협공!" : ""))
                .withStyle(s -> s.withColor(color).withBold(true)), together ? 1.6f : 1.25f);
        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, together ? 1.6f : 1.1f);
        from.reactions.merge(name, 1, Integer::sum);
        from.add(RunPlayer.Stat.COMBO, 1);
        if (together && applier instanceof ServerPlayer other) {
            RunPlayer partner = run.member(other);
            if (partner != null) {
                partner.add(RunPlayer.Stat.COMBO, 1);
                if (applyBoons) {
                    boons.cooperation(from, partner);
                }
            }
            run.comboFeed(from, partner, name);
        }
    }

    private boolean chain(ServerLevel level, ExamRun run, RunPlayer from, LivingEntity origin, float damage, SpellElement element) {
        LivingEntity best = null;
        double distance = 36;
        for (LivingEntity near : run.enemiesNear(origin.position(), 6)) {
            double d = near.distanceToSqr(origin);
            if (near != origin && d < distance) {
                distance = d;
                best = near;
            }
        }
        if (best != null) {
            Burst.spawn(level, Targeting.center(best), element, 1.2f, FLAT);
            Targeting.damage(level, from.player, best, damage, true, null);
            Targeting.sound(level, best.position(), SoundEvents.LIGHTNING_BOLT_IMPACT, 0.4f, 1.8f);
        }
        return best != null;
    }

    @Override
    public float heal(@Nullable LivingEntity caster, LivingEntity target, float amount) {
        ExamRun run = ExamGame.runOf(target);
        RunPlayer from = run != null && caster instanceof ServerPlayer p ? run.member(p) : null;
        if (from == null) {
            return amount;
        }
        return amount * (1 + level(from, Boon.CHEER, 0.25f, 0.15f));
    }

    @Override
    public void healed(@Nullable LivingEntity caster, LivingEntity target, float restored) {
        ExamRun run = ExamGame.runOf(target);
        RunPlayer from = run != null && caster instanceof ServerPlayer p ? run.member(p) : null;
        if (from == null || restored <= 0) {
            return;
        }
        from.add(RunPlayer.Stat.SUPPORT, restored);
        if (from.level(Boon.WARM_LIGHT) > 0) {
            Statuses.shield(target, 60, restored * level(from, Boon.WARM_LIGHT, 0.3f, 0.15f));
            if (target instanceof ServerPlayer player) {
                run.postEffects().triggered(player, Boon.WARM_LIGHT);
            }
        }
    }

    @Override
    public void lightHealed(LivingEntity caster, LivingEntity target, float before, float restored) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        if (from != null) {
            run.boons().lightHealed(from, target, before, restored);
        }
    }

    @Override
    public void cleansed(LivingEntity caster, LivingEntity target) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        if (from != null) {
            run.boons().cleansed(from, target);
        }
    }

    @Override
    public void froze(LivingEntity caster, LivingEntity target) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        if (from != null) {
            run.boons().froze(from, target);
        }
    }

    @Override
    public void thawed(LivingEntity caster, LivingEntity target) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        if (from != null) {
            run.boons().thawed(from, target);
        }
    }

    @Override
    public int castTime(LivingEntity caster, Spell spell, int ticks) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        return from != null ? run.boons().castTime(from, spell, ticks) : ticks;
    }

    @Override
    public void released(LivingEntity caster, Spell spell) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run == null ? null : run.boons().caster(caster);
        if (from != null) {
            run.boons().released(from, spell);
        }
    }

    @Override
    public int cooldown(LivingEntity caster, Spell spell, int ticks) {
        ExamRun run = ExamGame.runOf(caster);
        RunPlayer from = run != null && caster instanceof ServerPlayer p ? run.member(p) : null;
        if (from == null) {
            return ticks;
        }
        float mul = 1 - level(from, Boon.FOCUS, 0.10f, 0.05f);
        if (spell.school() == School.FIRE && from.level(Boon.KINDLING) > 0) {
            mul += 0.15f;
        }
        if (spell.school() == School.STORM) {
            mul -= level(from, Boon.OVERLOAD, 0.25f, 0.10f);
        }
        return Math.round(ticks * Math.max(0.3f, mul));
    }
}
