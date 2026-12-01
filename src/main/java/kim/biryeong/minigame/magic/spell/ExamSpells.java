package kim.biryeong.minigame.magic.spell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import kim.biryeong.minigame.exam.ExamGame;
import kim.biryeong.minigame.exam.ExamRun;
import kim.biryeong.minigame.exam.RunMap;
import kim.biryeong.minigame.exam.RunPlayer;
import kim.biryeong.minigame.exam.Squad;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/** The spells taught in the exam library and available to try at school. */
final class ExamSpells {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int STRIP_TICKS = 50;
    private static final int TARGET_LIMIT = 4;

    private ExamSpells() {
    }

    static @Nullable String castBlock(LivingEntity caster, Spell spell) {
        if (!(caster instanceof ServerPlayer player)) {
            return "입학 시험과 학교 연습장에서 쓰는 주문입니다";
        }
        String reason = Loadout.accessReason(player, spell);
        if (reason != null) {
            return reason;
        }
        ExamRun run = ExamGame.runOf(player);
        if (run != null && (!activeStudent(run.member(player)) || !run.allowsStudentCast())) {
            return "지금은 시전할 수 없습니다";
        }
        return null;
    }

    private static boolean activeStudent(@Nullable RunPlayer member) {
        return member != null && member.alive();
    }

    /** The owner and encounter captured when the cast starts, including room changes within one world. */
    record Scope(ServerPlayer caster, ServerLevel level, @Nullable ExamRun run, @Nullable RunPlayer member,
                 ExamRun.@Nullable Phase phase, Squad.@Nullable Step step, RunMap.@Nullable Chamber chamber, int row) {
        static Scope capture(LivingEntity caster, ServerLevel level) {
            ServerPlayer player = (ServerPlayer) caster;
            ExamRun run = ExamGame.runOf(player);
            if (run == null) {
                return new Scope(player, level, null, null, null, null, null, -1);
            }
            Squad group = run.group();
            return new Scope(player, level, run, run.member(player), run.phase(), group.step(), group.chamber(), group.row());
        }

        boolean active() {
            if (caster.level() != level || !caster.isAlive() || caster.isRemoved()
                    || caster.hasDisconnected() || caster.isSpectator()) {
                return false;
            }
            if (run == null) {
                return ExamGame.inSchoolPractice(caster);
            }
            Squad group = run.group();
            return ExamGame.runOf(caster) == run && run.member(caster) == member && activeStudent(member)
                    && run.allowsStudentCast() && run.phase() == phase
                    && group.step() == step && group.chamber() == chamber && group.row() == row;
        }

        boolean enemy(LivingEntity target) {
            return target.level() == level && Targeting.isTarget(caster, target)
                    && (run != null || ExamGame.isPracticeDummy(target));
        }

        boolean ally(LivingEntity target) {
            return target.level() == level && Targeting.isAlly(caster, target)
                    && (run == null || target instanceof ServerPlayer player && activeStudent(run.member(player)));
        }

        boolean boss(LivingEntity target) {
            return run != null && run.boss() != null && run.boss().mob == target;
        }

        @Nullable LivingEntity sight(double range) {
            return Targeting.enemyInSight(level, caster, range, this::enemy);
        }

        List<LivingEntity> near(Vec3 at, double radius) {
            return Targeting.inSphere(level, caster, at, radius).stream()
                    .filter(e -> enemy(e) && Targeting.lineOfSight(level, caster, at, Targeting.center(e)))
                    .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(at))).toList();
        }

        boolean damage(LivingEntity target, float amount, School school) {
            return enemy(target) && Targeting.damage(level, caster, target, amount, true, school);
        }
    }

    private static Scope scope(Spell.Cast cast) {
        return Objects.requireNonNull(cast.examScope);
    }

    static void cineres(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 forward = Targeting.forward(caster);
        Vec3 end = floorLaneEnd(scope, caster.position(), forward, 8);
        boolean placed = strip(scope, caster.position(), end, forward, 0.75, STRIP_TICKS, SpellElement.FIRE, false, target -> {
            if (scope.damage(target, 5, School.FIRE) && target.isAlive()) {
                Statuses.ignite(caster, target, 2);
            }
        });
        if (placed) {
            Targeting.sound(level, caster.position(), SoundEvents.BLAZE_SHOOT, 0.8f, 0.8f);
        }
    }

    static void fornax(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        LivingEntity target = scope.sight(16);
        if (target == null) {
            return;
        }
        ExamSpellScenes.brand(scope, target, 20, () -> {
            Vec3 at = Targeting.center(target);
            scope.damage(target, 12, School.FIRE);
            scope.near(at, 3.5).stream().filter(e -> e != target).limit(TARGET_LIMIT).forEach(e -> {
                if (scope.damage(e, 7, School.FIRE) && e.isAlive()) {
                    Statuses.ignite(caster, e, 2);
                }
            });
            ExamSpellScenes.flash(level, at, SpellElement.FIRE, 3.8f);
            Targeting.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.8f, 1.25f);
        });
    }

    static void gelu(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 eye = caster.getEyePosition();
        Vec3 aim = caster.getViewVector(1);
        for (int angle : new int[]{-25, -12, 0, 12, 25}) {
            Vec3 end = Targeting.clippedEnd(level, caster, eye, eye.add(aim.yRot((float) Math.toRadians(angle)).scale(7)));
            ExamSpellScenes.trace(level, eye.lerp(end, 0.16), end, SpellElement.FROST, "shard", 0.6f, 7);
        }
        Targeting.inCone(level, caster, eye, aim, 25, 7).stream().filter(scope::enemy).limit(TARGET_LIMIT).forEach(e -> {
            if (scope.damage(e, 4, School.FROST) && e.isAlive()) {
                Statuses.chill(caster, e, 2);
            }
        });
        Targeting.sound(level, eye, SoundEvents.AMETHYST_BLOCK_BREAK, 0.8f, 1.45f);
    }

    static void speculum(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        LivingEntity target = scope.sight(15);
        if (target == null) {
            return;
        }
        var state = Statuses.peek(target);
        int chill = state == null ? 0 : Math.min(3, state.chillStacks());
        Vec3 at = Targeting.center(target);
        if (!scope.damage(target, 5, School.FROST)) {
            return;
        }
        ExamSpellScenes.flash(level, at, SpellElement.FROST, 1.3f);
        if (chill == 0) {
            if (target.isAlive()) {
                Statuses.chill(caster, target, 2);
            }
            return;
        }
        scope.near(at, 3.5).stream().filter(e -> e != target).limit(3).forEach(e -> {
            Statuses.chill(caster, e, chill);
            ExamSpellScenes.trace(level, at, Targeting.center(e), SpellElement.FROST, "shard", 0.45f, 9);
        });
        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.9f, 1.6f);
    }

    static void vallum(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 forward = Targeting.forward(caster);
        Vec3 wanted = caster.position().add(forward.scale(4));
        if (!Targeting.lineOfSight(level, caster, caster.position().add(0, 0.6, 0), wanted.add(0, 0.6, 0))) {
            return;
        }
        Vec3 at = ground(level, wanted, 2);
        if (at == null) {
            return;
        }
        Vec3 across = forward.cross(UP);
        Vec3 from = floorLaneEnd(scope, at, across.reverse(), 3);
        Vec3 to = floorLaneEnd(scope, at, across, 3);
        if (strip(scope, from, to, across, 0.45, STRIP_TICKS, SpellElement.EARTH, true, target -> {
            if (scope.damage(target, 4, School.EARTH) && target.isAlive()) {
                Statuses.root(caster, target, 13);
            }
        })) {
            Targeting.sound(level, at, SoundEvents.STONE_BREAK, 1.25f, 0.65f);
        }
    }

    static void praesidium(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 at = ground(level, Targeting.groundAim(level, caster, 10), 0.5);
        if (at == null || caster.distanceToSqr(at) > 100.01
                || !Targeting.lineOfSight(level, caster, caster.getEyePosition(), at.add(0, 0.12, 0))) {
            return;
        }
        ExamSpellScenes.ward(scope, at, 3, 100);
        Targeting.sound(level, at, SoundEvents.BEACON_ACTIVATE, 0.75f, 0.85f);
    }

    static void arcus(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 eye = caster.getEyePosition();
        Vec3 end = Targeting.clippedEnd(level, caster, eye, eye.add(caster.getViewVector(1).scale(14)));
        Targeting.alongSegment(level, caster, eye, end, 0.18).stream().filter(scope::enemy)
                .filter(e -> Targeting.lineOfSight(level, caster, eye, Targeting.center(e)))
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(eye))).limit(TARGET_LIMIT)
                .forEach(e -> scope.damage(e, 4, School.STORM));
        ExamSpellScenes.trace(level, eye.lerp(end, 0.08), end, SpellElement.STORM, "bolt_a", 0.48f, 7);
        Targeting.sound(level, eye, SoundEvents.TRIDENT_THUNDER.value(), 0.65f, 1.65f);
    }

    static void fulmen(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 eye = caster.getEyePosition();
        List<Vec3> sites = Targeting.inCone(level, caster, eye, caster.getViewVector(1), 40, 16).stream()
                .filter(scope::enemy)
                .sorted(Comparator.comparingInt((LivingEntity e) -> stormPriority(e) ? 0 : 1))
                .map(e -> ground(level, e.position(), 6)).filter(Objects::nonNull).limit(2).toList();
        if (sites.isEmpty()) {
            return;
        }
        ExamSpellScenes.lightning(scope, sites, 12, () -> {
            Set<LivingEntity> hit = new HashSet<>();
            for (Vec3 site : sites) {
                Vec3 center = site.add(0, 0.5, 0);
                for (LivingEntity target : scope.near(center, 2)) {
                    if (hit.add(target)) {
                        scope.damage(target, 7, School.STORM);
                    }
                }
                ExamSpellScenes.trace(level, site.add(0, 6, 0), site, SpellElement.STORM, "bolt_b", 0.95f, 10);
                ExamSpellScenes.flash(level, center, SpellElement.STORM, 2.4f);
                Targeting.sound(level, site, SoundEvents.TRIDENT_THUNDER.value(), 0.95f, 1.25f);
            }
        });
    }

    private static boolean stormPriority(LivingEntity target) {
        var state = Statuses.peek(target);
        return state != null && state.rooted() || !target.onGround();
    }

    static void lacuna(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        LivingEntity target = scope.sight(15);
        if (target == null) {
            return;
        }
        mark(scope, target);
        scope.near(Targeting.center(target), 3.5).stream().filter(e -> e != target).findFirst().ifPresent(e -> mark(scope, e));
        Targeting.sound(level, target.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 0.65f);
    }

    private static void mark(Scope scope, LivingEntity target) {
        if (scope.boss(target) && scope.run().boss().sealed()) {
            return;
        }
        Statuses.mark(scope.caster(), target, 60);
        ExamSpellScenes.mark(scope, target);
    }

    static void silentium(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        LivingEntity target = scope.sight(14);
        if (target == null) {
            return;
        }
        if (scope.damage(target, 7, School.VOID) && target.isAlive() && !scope.boss(target)) {
            Statuses.silence(caster, target, 24);
        }
        ExamSpellScenes.flash(level, Targeting.center(target), SpellElement.VOID, 1.8f);
        Targeting.sound(level, target.position(), SoundEvents.ENDERMAN_TELEPORT, 0.65f, 0.7f);
    }

    static void lumen(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        LivingEntity ally = Targeting.allyInSight(level, caster, 16, scope::ally);
        LivingEntity target = ally != null ? ally : caster;
        boolean cleansed = Statuses.cleanse(caster, target);
        Targeting.lightHeal(caster, target, 4);
        if (cleansed) {
            ExamSpellScenes.flash(level, target.position().add(0, 0.45, 0), SpellElement.LIGHT, 1.6f);
        }
        Targeting.sound(level, target.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.6f);
    }

    static void lucerna(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Scope scope = scope(cast);
        Vec3 feet = caster.position();
        Vec3 forward = Targeting.forward(caster);
        Vec3 end = floorLaneEnd(scope, feet, forward, 12);
        Vec3 from = feet.add(0, 0.55, 0);
        Vec3 to = end.add(0, 0.55, 0);
        bless(caster, caster);
        Targeting.alliesAlongSegment(level, caster, from, to, 1.25).stream().filter(scope::ally)
                .filter(e -> Targeting.lineOfSight(level, caster, caster.getEyePosition(), Targeting.center(e)))
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(from))).limit(TARGET_LIMIT - 1)
                .forEach(e -> bless(caster, e));
        ExamSpellScenes.trace(level, feet.add(0, 0.08, 0).add(forward.scale(0.1)), end.add(0, 0.08, 0),
                SpellElement.LIGHT, "beam", 2.5f, 14);
        Targeting.sound(level, feet, SoundEvents.BEACON_POWER_SELECT, 0.8f, 1.6f);
    }

    private static void bless(LivingEntity caster, LivingEntity ally) {
        Targeting.lightHeal(caster, ally, 5);
        Statuses.shield(ally, 80, 4);
    }

    private static Vec3 floorLaneEnd(Scope scope, Vec3 from, Vec3 direction, double range) {
        Vec3 lift = new Vec3(0, 0.65, 0);
        return Targeting.clippedEnd(scope.level(), scope.caster(), from.add(lift), from.add(lift).add(direction.scale(range)))
                .subtract(lift);
    }

    private static @Nullable Vec3 ground(ServerLevel level, Vec3 at, double depth) {
        var hit = level.clip(new ClipContext(at.add(0, 0.55, 0), at.subtract(0, depth, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() != HitResult.Type.MISS && hit.getDirection().getStepY() > 0 ? hit.getLocation() : null;
    }

    private static boolean strip(Scope scope, Vec3 from, Vec3 to, Vec3 forward, double halfWidth, int ticks,
                                 SpellElement element, boolean stone, Consumer<LivingEntity> contact) {
        double length = from.distanceTo(to);
        int count = (int) Math.ceil(length - 1.0e-5);
        if (count <= 0) {
            return false;
        }
        double cellSize = length / count;
        List<Vec3> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Vec3 cell = ground(scope.level(), from.add(forward.scale((i + 0.5) * cellSize)), 1.5);
            if (cell != null) {
                cells.add(cell);
            }
        }
        if (cells.isEmpty()) {
            return false;
        }
        Set<LivingEntity> hit = new HashSet<>();
        ExamSpellScenes.strip(scope, cells, forward, (float) cellSize, (float) (2 * halfWidth), ticks, element, stone, () -> {
            if (hit.size() < TARGET_LIMIT) {
                stripContacts(scope, cells, forward, cellSize * 0.5, halfWidth, hit, contact);
            }
        });
        return true;
    }

    private static void stripContacts(Scope scope, List<Vec3> cells, Vec3 forward, double halfLength, double halfWidth,
                                      Set<LivingEntity> hit, Consumer<LivingEntity> contact) {
        Vec3 across = forward.cross(UP);
        AABB bounds = new AABB(-halfLength, -0.5, -halfWidth, halfLength, 1.15, halfWidth);
        for (Vec3 cell : cells) {
            var targets = Targeting.onGround(scope.level(), scope.caster(), cell, Math.hypot(halfLength, halfWidth), 1.85);
            for (LivingEntity target : targets) {
                Vec3 feet = local(target.position().subtract(cell), forward, across);
                AABB body = bounds.inflate(target.getBbWidth() * 0.25, 0, target.getBbWidth() * 0.25);
                if (body.contains(feet) && scope.enemy(target)
                        && Targeting.lineOfSight(scope.level(), scope.caster(), cell.add(0, 0.5, 0), Targeting.center(target))
                        && hit.add(target)) {
                    contact.accept(target);
                    if (hit.size() >= TARGET_LIMIT) {
                        return;
                    }
                }
            }
        }
    }

    private static Vec3 local(Vec3 delta, Vec3 forward, Vec3 across) {
        return new Vec3(delta.dot(forward), delta.y, delta.dot(across));
    }
}
