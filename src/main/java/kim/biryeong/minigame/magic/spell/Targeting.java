package kim.biryeong.minigame.magic.spell;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * Who a spell can hit and how it hurts them. Prototype rules: an ally is the caster or anything on the
 * caster's scoreboard team; every other living thing is a target. Without teams only the caster is an
 * ally. A real game replaces this with its own team and damage rules.
 */
public final class Targeting {
    // Damage and all its callbacks run synchronously on the server thread.
    private static @Nullable LivingEntity secondaryTarget;
    private Targeting() {
    }

    public static boolean isTarget(LivingEntity caster, Entity entity) {
        return entity instanceof LivingEntity living
                && living != caster
                && living.isAlive()
                && !living.isSpectator()
                && !caster.isAlliedTo(living);
    }

    /** The caster itself or a living thing on its team: what healing and shields may affect. */
    public static boolean isAlly(LivingEntity caster, Entity entity) {
        return entity instanceof LivingEntity living
                && living.isAlive()
                && !living.isSpectator()
                && (living == caster || caster.isAlliedTo(living));
    }

    public static List<LivingEntity> alliesInSphere(ServerLevel level, LivingEntity caster, Vec3 center, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(center, radius * 2, radius * 2, radius * 2),
                e -> isAlly(caster, e) && distanceToBody(e, center) <= radius);
    }

    /** What the segment hits first: a block, a target within {@code radius} of the segment, or nothing. */
    public static HitResult sweep(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to, double radius) {
        HitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, caster, from, end,
                new AABB(from, end).inflate(radius + 1), e -> isTarget(caster, e), (float) radius);
        if (entity == null) {
            // ProjectileUtil misses a body the segment starts inside.
            for (Entity inside : level.getEntities(caster, AABB.ofSize(from, 0.2, 0.2, 0.2).inflate(radius + 1),
                    e -> isTarget(caster, e) && e.getBoundingBox().inflate(radius).contains(from))) {
                entity = new EntityHitResult(inside, from);
                break;
            }
        }
        return entity != null ? entity : block;
    }

    /**
     * A spell's first step out of its circle: like {@link #sweep}, but it also sweeps from the caster's eyes to
     * {@code from}. The circle stands about two blocks ahead, so a foe already in the caster's face would
     * otherwise be skipped: the shot would start behind it.
     */
    public static HitResult launchSweep(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to, double radius) {
        Vec3 eye = caster.getEyePosition();
        if (eye.distanceToSqr(from) > 1.0e-4) {
            HitResult near = sweep(level, caster, eye, from, radius);
            if (near instanceof EntityHitResult) {
                return near;
            }
        }
        return sweep(level, caster, from, to, radius);
    }

    /** The point the caster is looking at, at most {@code range} blocks away. */
    public static Vec3 aimPoint(ServerLevel level, LivingEntity caster, double range) {
        Vec3 eye = caster.getEyePosition();
        Vec3 far = eye.add(caster.getViewVector(1).scale(range));
        HitResult hit = sweep(level, caster, eye, far, 0.3);
        if (hit instanceof EntityHitResult entityHit) {
            return center(entityHit.getEntity());
        }
        return hit.getType() == HitResult.Type.MISS ? far : hit.getLocation();
    }

    public static Vec3 center(Entity entity) {
        return entity.position().add(0, entity.getBbHeight() * 0.5, 0);
    }

    /**
     * Targets within {@code radius} of {@code center} that are not behind a wall from it ({@link #exposed}):
     * blasts, pulls and jumps do not pass through cover.
     */
    public static List<LivingEntity> inSphere(ServerLevel level, LivingEntity caster, Vec3 center, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(center, radius * 2, radius * 2, radius * 2),
                e -> isTarget(caster, e) && distanceToBody(e, center) <= radius && exposed(level, center, e));
    }

    /**
     * Whether a straight line from {@code from} reaches the target's middle, eyes or feet without hitting a
     * block's collision shape. The line starts a little towards the target, so a point lying on a wall's face
     * (a blast where a projectile struck) still sees the open side and not the wall it touches.
     */
    public static boolean exposed(ServerLevel level, Vec3 from, Entity target) {
        Vec3[] points = {center(target), target.getEyePosition(), target.position().add(0, 0.2, 0)};
        for (Vec3 point : points) {
            Vec3 to = point.subtract(from);
            double length = to.length();
            if (length < 0.6) {
                return true;
            }
            Vec3 start = from.add(to.scale(0.3 / length));
            if (level.clip(new ClipContext(start, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    CollisionContext.empty())).getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    /** Targets within {@code radius} of the segment, for beams that pass through bodies. */
    public static List<LivingEntity> alongSegment(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(radius + 1),
                e -> isTarget(caster, e) && crosses(e.getBoundingBox().inflate(radius), from, to));
    }

    public static boolean lineOfSight(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getType() == HitResult.Type.MISS;
    }

    public static Vec3 clippedEnd(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getLocation();
    }

    public static @Nullable LivingEntity enemyInSight(ServerLevel level, LivingEntity caster, double range,
                                                       Predicate<LivingEntity> allowed) {
        Vec3 eye = caster.getEyePosition();
        Vec3 end = clippedEnd(level, caster, eye, eye.add(caster.getViewVector(1).scale(range)));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, caster, eye, end, new AABB(eye, end).inflate(1.5),
                e -> e instanceof LivingEntity living && isTarget(caster, living) && allowed.test(living), 0.3f);
        if (hit != null && lineOfSight(level, caster, eye, hit.getEntity().getBoundingBox().getCenter())) {
            return (LivingEntity) hit.getEntity();
        }
        return null;
    }

    private static double distanceToBody(Entity entity, Vec3 point) {
        AABB box = entity.getBoundingBox();
        double dx = Math.max(Math.max(box.minX - point.x, 0), point.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - point.y, 0), point.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - point.z, 0), point.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Magic damage credited to the caster. Spells that hit several times a second set
     * {@code ignoreRecentHit}, otherwise the half second of protection after a hit would swallow them.
     */
    public static boolean damage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount, boolean ignoreRecentHit) {
        return damage(level, caster, target, amount, ignoreRecentHit, null);
    }

    /**
     * As {@link #damage(ServerLevel, LivingEntity, LivingEntity, float, boolean)}, for a spell of {@code school}
     * (null: damage that must not trigger reactions or boons, see {@link SpellHooks}).
     */
    public static boolean damage(ServerLevel level, @Nullable LivingEntity caster, LivingEntity target, float amount,
                                 boolean ignoreRecentHit, @Nullable School school) {
        amount = SpellHooks.applyDamage(level, caster, target, amount, school);
        if (amount <= 0) {
            return false;
        }
        if (ignoreRecentHit) {
            // 26.x keeps a living thing's hit protection in damageCooldownTime; invulnerableTime is no longer read
            // by LivingEntity.hurtServer, so clearing only that let the second of two quick hits be swallowed.
            target.setInvulnerableTime(0);
            target.damageCooldownTime = 0;
        }
        amount *= Statuses.damageMultiplier(target);
        var source = caster != null && !caster.isRemoved()
                ? level.damageSources().indirectMagic(caster, caster)
                : level.damageSources().magic();
        boolean hurt = target.hurtServer(level, source, amount);
        if (!isSecondaryDamage(target)) {
            SpellHooks.afterDamage(level, caster, target, amount, school, hurt);
        }
        return hurt;
    }

    /** Credits damage and applies ordinary guards, without activating on-hit or on-kill effects. */
    public static void secondaryDamage(ServerLevel level, LivingEntity caster, LivingEntity target, float amount) {
        LivingEntity previous = secondaryTarget;
        secondaryTarget = target;
        try {
            damage(level, caster, target, amount, true, null);
        } finally {
            secondaryTarget = previous;
        }
    }

    public static boolean isSecondaryDamage(LivingEntity target) {
        return secondaryTarget == target;
    }

    /** The segment passes through the box, including when it starts inside it (which {@link AABB#clip} misses). */
    private static boolean crosses(AABB box, Vec3 from, Vec3 to) {
        return box.contains(from) || box.clip(from, to).isPresent();
    }

    public static float heal(LivingEntity target, float amount) {
        return heal(null, target, amount);
    }

    /** Heals {@code target} on behalf of {@code caster}; returns the health actually restored. */
    public static float heal(@Nullable LivingEntity caster, LivingEntity target, float amount) {
        amount = SpellHooks.applyHeal(caster, target, amount);
        float before = target.getHealth();
        target.heal(amount);
        float restored = target.getHealth() - before;
        SpellHooks.afterHeal(caster, target, restored);
        return restored;
    }

    public static void lightHeal(LivingEntity caster, LivingEntity target, float amount) {
        float before = target.getHealth();
        float restored = heal(caster, target, amount);
        if (restored > 0) {
            SpellHooks.ALL.forEach(hooks -> hooks.lightHealed(caster, target, before, restored));
        }
    }

    /**
     * Living things standing within {@code radius} horizontally of {@code center} and near its height, and not
     * behind a wall from half a block above it.
     */
    public static List<LivingEntity> onGround(ServerLevel level, LivingEntity caster, Vec3 center, double radius, double height) {
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(center, radius * 2, height * 2, radius * 2),
                e -> isTarget(caster, e) && horizontalDistance(e.position(), center) <= radius + e.getBbWidth() * 0.5
                        && exposed(level, center.add(0, 0.5, 0), e));
    }

    public static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * The floor under {@code at}: the top of the first solid block within {@code depth} blocks below,
     * searching from a little above so a point inside a block's top face still finds that face.
     */
    public static Vec3 floor(ServerLevel level, Vec3 at, double depth) {
        Vec3 from = at.add(0, 1.0, 0);
        BlockHitResult hit = level.clip(new ClipContext(from, at.subtract(0, depth, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
    }

    /**
     * Where the caster's gaze meets the ground, at most {@code range} blocks away, ignoring creatures:
     * the earth school has no aim assist. Looking at the sky lands {@code range} blocks ahead on the floor.
     */
    public static Vec3 groundAim(ServerLevel level, LivingEntity caster, double range) {
        Vec3 eye = caster.getEyePosition();
        Vec3 far = eye.add(caster.getViewVector(1).scale(range));
        BlockHitResult hit = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        Vec3 point = hit.getType() == HitResult.Type.MISS ? far : hit.getLocation().subtract(caster.getViewVector(1).scale(0.05));
        return floor(level, point, 24);
    }

    /**
     * Targets inside a cone from {@code from} along {@code direction} that can be seen from {@code from},
     * nearest first.
     */
    public static List<LivingEntity> inCone(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction,
                                            double halfAngleDegrees, double range) {
        Vec3 axis = direction.normalize();
        double cos = Math.cos(Math.toRadians(halfAngleDegrees));
        // A cone cast from a circle just ahead of the caster starts at their eyes, so foes in their face count.
        Vec3 eye = caster.getEyePosition();
        Vec3 apex = from.distanceToSqr(eye) < 9 ? eye : from;
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(apex, range * 2, range * 2, range * 2),
                        e -> isTarget(caster, e))
                .stream()
                .filter(e -> {
                    Vec3 to = center(e).subtract(apex);
                    double d = to.length();
                    return d <= range && d > 1.0e-3 && (to.scale(1 / d).dot(axis) >= cos || e.getBoundingBox().inflate(0.3).contains(apex))
                            && lineOfSight(level, caster, apex, center(e));
                })
                .sorted(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(apex)))
                .toList();
    }

    /** The ally the caster is looking at within {@code range}, or null. */
    public static @Nullable LivingEntity allyInSight(ServerLevel level, LivingEntity caster, double range) {
        return allyInSight(level, caster, range, _ -> true);
    }

    public static @Nullable LivingEntity allyInSight(ServerLevel level, LivingEntity caster, double range,
                                                      Predicate<LivingEntity> allowed) {
        Vec3 eye = caster.getEyePosition();
        Vec3 far = eye.add(caster.getViewVector(1).scale(range));
        HitResult block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        Vec3 end = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, caster, eye, end, new AABB(eye, end).inflate(1.5),
                e -> e instanceof LivingEntity living && e != caster && isAlly(caster, e) && allowed.test(living), 0.6f);
        return hit != null ? (LivingEntity) hit.getEntity() : null;
    }

    /** Allies within {@code radius} of the segment. */
    public static List<LivingEntity> alliesAlongSegment(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(radius + 1),
                e -> e != caster && isAlly(caster, e) && crosses(e.getBoundingBox().inflate(radius), from, to));
    }

    /** The caster's look direction flattened onto the ground. */
    public static Vec3 forward(LivingEntity caster) {
        return Vec3.directionFromRotation(0, caster.getYRot());
    }

    public static void push(LivingEntity target, Vec3 impulse) {
        target.push(impulse);
        target.needsSync = true;
    }

    public static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** The surface normal of a block hit, or null for anything else. */
    public static @Nullable Vec3 surfaceNormal(HitResult hit) {
        return hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK
                ? Vec3.atLowerCornerOf(blockHit.getDirection().getUnitVec3i())
                : null;
    }
}
