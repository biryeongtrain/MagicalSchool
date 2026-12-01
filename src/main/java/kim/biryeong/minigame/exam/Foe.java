package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One enemy of a run. Ink turtles guard their front, curse cubes cast interruptible curses,
 * and elites slam the ground around them. Server thread only.
 */
public final class Foe {
    public static final String TAG = "magicalschool_foe";
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));

    public enum Kind {
        BOOKWORM("책벌레 큐브", ExamEntities.SULFUR_CUBE, 8, 1, 0),
        INK_TURTLE("잉크 거북이", ExamEntities.INK_TURTLE, 28, 3, 0),
        CURSE_CUBE("낙서 큐브", ExamEntities.SULFUR_CUBE, 16, 2, 0),
        WITCH("과제 안 한 마녀", ExamEntities.WITCH, 22, 0, 1),
        PROCTOR("복도 감독관", ExamEntities.ILLUSIONER, 24, 0, 1),
        FROST_CUBE("서리 큐브", ExamEntities.SULFUR_CUBE, 18, 2, 1),
        PENGUIN("서리 펭귄", ExamEntities.PENGUIN, 19, 0, 2),
        ICEOLOGER("얼음술사", ExamEntities.ICEOLOGER, 24, 0, 2);

        public final String title;
        public final EntityType<? extends Mob> type;
        public final float health;
        public final float attack;
        public final int act;

        Kind(String title, EntityType<? extends Mob> type, float health, float attack, int act) {
            this.title = title;
            this.type = type;
            this.health = health;
            this.attack = attack;
            this.act = act;
        }

        boolean caster() {
            return this == CURSE_CUBE || this == FROST_CUBE || spellOnly();
        }

        boolean spellOnly() {
            return this == WITCH || this == PROCTOR || this == PENGUIN || this == ICEOLOGER;
        }
    }

    /** What an elite has on top of its kind (design doc 6.3). */
    public enum Mutation {
        FURY("격노"), WARD("수호");

        public final String title;

        Mutation(String title) {
            this.title = title;
        }
    }

    public final Mob mob;
    public final Kind kind;
    public final @Nullable Mutation mutation;
    final AABB area;
    final float attackScale;
    private int nextAbility;
    private @Nullable Telegraph telegraph;
    /** Who froze, rooted or silenced this foe while it was casting: credited for the interrupt. */
    private @Nullable LivingEntity interrupter;
    private @Nullable FrostBolt frostBolt;
    private @Nullable IceCluster iceCluster;

    private Foe(Mob mob, Kind kind, @Nullable Mutation mutation, AABB area, float attackScale, int now) {
        this.mob = mob;
        this.kind = kind;
        this.mutation = mutation;
        this.area = area;
        this.attackScale = attackScale;
        this.nextAbility = now + 60 + mob.getRandom().nextInt(60);
    }

    /** Spawns a foe with its encounter's multipliers, or returns null if the level refused it. */
    static @Nullable Foe spawn(ServerLevel level, Kind kind, Vec3 at, float health, float attackScale,
                               @Nullable Mutation mutation, AABB area, @Nullable String team, int now) {
        Mob mob = kind.type.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (mob == null) {
            return null;
        }
        mob.snapTo(at.x, at.y, at.z, mob.getRandom().nextFloat() * 360, 0);
        try {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.MOB_SUMMONED, null);
        } catch (RuntimeException e) {
            MinigameTemplate.LOGGER.debug("finalizeSpawn of {} failed: {}", kind, e.toString());
        }
        if (mob instanceof ExamEntities.LibraryCube cube) {
            cube.setSize(kind == Kind.BOOKWORM ? 1 : 2, false);
            set(cube, Attributes.MOVEMENT_SPEED, kind == Kind.BOOKWORM ? 0.30 : 0.25);
        } else if (mob instanceof ExamEntities.InkTurtle turtle) {
            turtle.setBaby(false);
        } else if (mob instanceof ExamEntities.ExamIllusioner illusioner) {
            illusioner.clearVanillaEquipment();
        }
        mob.stopRiding();
        mob.setPersistenceRequired();
        mob.addTag(TAG);
        boolean elite = mutation != null;
        float max = kind.health * health * (elite ? 3.2f : 1);
        set(mob, Attributes.MAX_HEALTH, max);
        mob.setHealth(max);
        if (kind.attack > 0) {
            set(mob, Attributes.ATTACK_DAMAGE, kind.attack * attackScale * (mutation == Mutation.FURY ? 1.4f : 1));
        }
        set(mob, Attributes.FOLLOW_RANGE, 40);
        if (elite) {
            set(mob, Attributes.SCALE, 1.35);
            set(mob, Attributes.KNOCKBACK_RESISTANCE, 0.6);
            if (mutation == Mutation.FURY) {
                AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) {
                    speed.setBaseValue(speed.getBaseValue() * 1.3);
                }
            }
            mob.setGlowingTag(true);
            mob.setCustomName(Component.literal("정예 · " + kind.title + " [" + mutation.title + "]").withColor(0xFF7A6E));
            mob.setCustomNameVisible(true);
        } else {
            mob.setCustomName(Component.literal(kind.title).withColor(0xE8D9B0));
        }
        if (team != null) {
            var scoreboard = level.getServer().getScoreboard();
            var playerTeam = scoreboard.getPlayerTeam(team);
            if (playerTeam != null) {
                scoreboard.addPlayerToTeam(mob.getStringUUID(), playerTeam);
            }
        }
        if (!level.addFreshEntity(mob)) {
            return null;
        }
        if (mob instanceof ExamEntities.Penguin penguin) {
            penguin.attachModel();
            Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, .7f, 1.35f);
        } else if (mob instanceof ExamEntities.Iceologer iceologer) {
            iceologer.attachModel();
            Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_RESONATE, .68f, .95f);
        } else {
            Targeting.sound(level, at, SoundEvents.EVOKER_PREPARE_SUMMON, 0.6f, 1.4f);
        }
        return new Foe(mob, kind, mutation, area, attackScale, now);
    }

    private static void set(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    public boolean alive() {
        return mob.isAlive() && !mob.isRemoved();
    }

    public boolean elite() {
        return mutation != null;
    }

    /** Picks a target among {@code players} and runs the foe's pattern. {@code hurt} deals attack damage to a player. */
    void tick(ServerLevel level, List<ServerPlayer> players, int now, ExamRun run) {
        if (!alive()) {
            cancel();
            return;
        }
        if (!area.inflate(2).contains(mob.position())) {
            Vec3 c = area.getCenter();
            mob.teleportTo(c.x, area.minY, c.z);
        }
        if (mob instanceof ExamEntities.Iceologer iceologer) {
            iceologer.trackModel();
        }
        if (now % 10 == 0) {
            LivingEntity target = mob.getTarget();
            if (!(target instanceof ServerPlayer p) || !players.contains(p)) {
                ServerPlayer best = null;
                double bestDistance = Double.MAX_VALUE;
                for (ServerPlayer player : players) {
                    double d = player.distanceToSqr(mob);
                    if (d < bestDistance) {
                        bestDistance = d;
                        best = player;
                    }
                }
                mob.setTarget(best);
            }
        }
        if (telegraph != null) {
            if (Statuses.blocksCasting(mob) && (telegraph.windingUp() || telegraph.cancelled())) {
                cancel();
                run.interrupted(this, interrupter());
                nextAbility = now + 80;
            } else if (!telegraph.windingUp()) {
                cancel();
            }
            return;
        }
        if (kind.spellOnly() && now % 10 == 0) {
            moveIntoCastingRange(players);
        }
        if (now < nextAbility || Statuses.blocksCasting(mob)) {
            return;
        }
        if (kind == Kind.PENGUIN) {
            iceBolt(level, players, now, run);
        } else if (kind == Kind.PROCTOR || kind == Kind.ICEOLOGER) {
            if (elite() && mob.getTarget() != null && mob.distanceTo(mob.getTarget()) <= 3.4f) {
                slam(level, now, run);
            } else if (kind == Kind.ICEOLOGER) {
                dropIce(level, players, now, run);
            } else {
                illusoryStroke(level, players, now, run);
            }
        } else if (kind.caster()) {
            curse(level, players, now, run);
        } else if (elite()) {
            slam(level, now, run);
        } else {
            nextAbility = now + 200;
        }
    }

    private @Nullable LivingEntity interrupter() {
        LivingEntity by = Statuses.applier(mob, Statuses.Applied.SILENCE);
        if (by == null) {
            by = Statuses.applier(mob, Statuses.Applied.FREEZE);
        }
        if (by == null) {
            by = Statuses.applier(mob, Statuses.Applied.ROOT);
        }
        return by != null ? by : interrupter;
    }

    private void moveIntoCastingRange(List<ServerPlayer> players) {
        LivingEntity target = mob.getTarget();
        if (!(target instanceof ServerPlayer player) || !players.contains(player) || Statuses.blocksCasting(mob)) {
            mob.getNavigation().stop();
        } else if (mob.distanceTo(player) > 16 || !mob.getSensing().hasLineOfSight(player)) {
            mob.getNavigation().moveTo(player, 1);
        } else {
            mob.getNavigation().stop();
            mob.getLookControl().setLookAt(player);
        }
    }

    private @Nullable ServerPlayer spellTarget(List<ServerPlayer> players) {
        if (mob.getTarget() instanceof ServerPlayer player && players.contains(player) && mob.distanceTo(player) <= 20
                && (!kind.spellOnly() || mob.getSensing().hasLineOfSight(player))) {
            return player;
        }
        return null;
    }

    private void iceBolt(ServerLevel level, List<ServerPlayer> players, int now, ExamRun run) {
        ServerPlayer target = spellTarget(players);
        if (target == null) {
            nextAbility = now + 15;
            return;
        }
        ((ExamEntities.Penguin) mob).windup();
        Targeting.sound(level, mob.position(), SoundEvents.AMETHYST_BLOCK_CHIME, .72f, .9f);
        beginCast(level, List.of(mob.position()), .86f, 18, SpellElement.FROST, "circle_frost_outer", () -> {
            if (run.alivePlayers().contains(target) && target.distanceToSqr(mob) <= 20 * 20
                    && mob.getSensing().hasLineOfSight(target)) {
                frostBolt = new FrostBolt(run, mob, target, elite());
                frostBolt.start();
                Targeting.sound(level, mob.position(), SoundEvents.SNOWBALL_THROW, .85f, .8f);
            }
        });
        nextAbility = now + 64 + mob.getRandom().nextInt(27);
    }

    /** A curse circle under the target, with an interruptible windup. */
    private void curse(ServerLevel level, List<ServerPlayer> players, int now, ExamRun run) {
        ServerPlayer player = spellTarget(players);
        if (player == null) {
            nextAbility = now + 40;
            return;
        }
        Vec3 at = Targeting.floor(level, player.position(), 4);
        SpellElement element = kind == Kind.FROST_CUBE ? SpellElement.FROST : SpellElement.VOID;
        boolean witch = kind == Kind.WITCH;
        float radius = witch ? 2.5f : 2.2f;
        Targeting.sound(level, mob.position(), witch ? SoundEvents.AMETHYST_BLOCK_RESONATE : SoundEvents.EVOKER_PREPARE_ATTACK,
                0.8f, witch ? 0.72f : 1.6f);
        beginCast(level, List.of(at), radius, witch ? 36 : 30, element, element.circleSprite("outer"), () -> {
            for (ServerPlayer p : players) {
                if (telegraphCovers(at, radius, p.position())) {
                    boolean hit = run.hurt(p, mob, kind == Kind.FROST_CUBE ? 4 : 5);
                    if (hit && kind == Kind.FROST_CUBE) {
                        Statuses.chill(mob, p, 1);
                    }
                }
            }
            Targeting.sound(level, at, SoundEvents.EVOKER_CAST_SPELL, 0.8f, 0.8f);
        });
        nextAbility = now + 110 + mob.getRandom().nextInt(50);
    }

    private void dropIce(ServerLevel level, List<ServerPlayer> players, int now, ExamRun run) {
        ServerPlayer player = spellTarget(players);
        if (player == null) {
            nextAbility = now + 40;
            return;
        }
        Vec3 at = Targeting.floor(level, player.position(), 4);
        float radius = 2.45f;
        ((ExamEntities.Iceologer) mob).windup("summon_floating", 3.15f * 20 / IceCluster.WINDUP);
        iceCluster = IceCluster.summon(level, mob, at);
        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_RESONATE, .9f, .82f);
        beginCast(level, List.of(at), radius, IceCluster.WINDUP, SpellElement.FROST, "circle_frost_outer", () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                if (telegraphCovers(at, radius, p.position()) && run.hurt(p, mob, elite() ? 7 : 5)) {
                    Statuses.chill(mob, p, 1);
                }
            }
            Burst.spawn(level, at.add(0, .14, 0), SpellElement.FROST, radius, FLAT);
            Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 1.05f, .69f);
        });
        nextAbility = now + 125 + mob.getRandom().nextInt(45);
    }

    private void illusoryStroke(ServerLevel level, List<ServerPlayer> players, int now, ExamRun run) {
        ServerPlayer player = spellTarget(players);
        if (player == null) {
            nextAbility = now + 40;
            return;
        }
        Vec3 at = Targeting.floor(level, player.position(), 4);
        Vec3 toward = player.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
        if (toward.lengthSqr() < 0.01) {
            toward = Targeting.forward(mob);
        }
        List<Vec3> line = new ArrayList<>();
        line.add(at);
        AABB floorArea = area.inflate(0, 0.5, 0);
        for (double offset : new double[]{-3.3, -1.65, 1.65, 3.3}) {
            Vec3 point = Targeting.floor(level, at.add(toward.scale(offset)), 4);
            if (floorArea.contains(point)) {
                line.add(point);
            }
        }
        Targeting.sound(level, mob.position(), SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, 0.9f, 1f);
        beginCast(level, line, 1.25f, 34, SpellElement.STORM, "circle_storm_inner", () -> {
            for (ServerPlayer p : players) {
                if (line.stream().anyMatch(point -> telegraphCovers(point, 1.25f, p.position()))) {
                    run.hurt(p, mob, elite() ? 7 : 5);
                }
            }
            Targeting.sound(level, at, SoundEvents.ILLUSIONER_CAST_SPELL, 0.9f, 1f);
        });
        nextAbility = now + 125 + mob.getRandom().nextInt(45);
    }

    private void beginCast(ServerLevel level, List<Vec3> centers, float radius, int windup, SpellElement element,
                           String sprite, Runnable effect) {
        if (kind.spellOnly()) {
            mob.getNavigation().stop();
            if (mob.getTarget() != null) {
                mob.getLookControl().setLookAt(mob.getTarget());
            }
        }
        castPose(windup + 1);
        telegraph = Telegraph.show(level, centers, radius, windup, element, sprite,
                () -> alive() && !Statuses.blocksCasting(mob), () -> {
                    castPose(0);
                    effect.run();
                });
    }

    private void castPose(int ticks) {
        if (mob instanceof ExamEntities.ExamIllusioner illusioner) {
            illusioner.castPose(ticks);
        } else if (mob instanceof ExamEntities.Iceologer iceologer) {
            iceologer.castPose(ticks);
        }
    }

    /** Elite: a slam around itself. */
    private void slam(ServerLevel level, int now, ExamRun run) {
        Vec3 at = mob.position();
        boolean frost = mob instanceof ExamEntities.Iceologer;
        if (mob instanceof ExamEntities.Iceologer iceologer) {
            iceologer.windup("summon_spikes", 1.9f * 20 / 32);
        }
        Targeting.sound(level, at, frost ? SoundEvents.AMETHYST_BLOCK_RESONATE : SoundEvents.RAVAGER_ROAR, 0.6f, 1.5f);
        SpellElement element = frost ? SpellElement.FROST : SpellElement.FIRE;
        beginCast(level, List.of(at), 3.6f, 32, element, element.circleSprite("outer"), () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                if (telegraphCovers(at, 3.6f, p.position()) && run.hurt(p, mob, 7)) {
                    Vec3 push = p.position().subtract(at).multiply(1, 0, 1).normalize().scale(0.9).add(0, 0.45, 0);
                    Targeting.push(p, push);
                }
            }
            if (frost) {
                Burst.shockwave(level, at, SpellElement.FROST, 3.6f, FLAT);
            }
            Targeting.sound(level, at, frost ? SoundEvents.GLASS_BREAK : SoundEvents.GENERIC_EXPLODE.value(), 0.6f, 1.3f);
        });
        nextAbility = now + 140 + mob.getRandom().nextInt(40);
    }

    static boolean telegraphCovers(Vec3 center, float radius, Vec3 point) {
        double dx = point.x - center.x, dz = point.z - center.z;
        return dx * dx + dz * dz <= radius * radius && Math.abs(point.y - center.y) < 2.5;
    }

    void cancel() {
        if (telegraph != null) {
            if (telegraph.windingUp() || telegraph.cancelled()) {
                if (mob instanceof ExamEntities.Penguin penguin) {
                    penguin.interrupt();
                } else if (mob instanceof ExamEntities.Iceologer iceologer) {
                    iceologer.interrupt();
                    discardCluster();
                }
            }
            telegraph.cancel();
            telegraph = null;
        }
        castPose(0);
        if (!alive()) {
            removeEffects();
        }
    }

    void discard() {
        cancel();
        removeEffects();
        if (!mob.isRemoved()) {
            mob.discard();
        }
    }

    private void discardCluster() {
        if (iceCluster != null) {
            iceCluster.discard();
            iceCluster = null;
        }
    }

    private void removeEffects() {
        discardCluster();
        if (frostBolt != null) {
            frostBolt.discard();
            frostBolt = null;
        }
        if (mob instanceof ExamEntities.Penguin penguin) {
            penguin.detachModel();
        } else if (mob instanceof ExamEntities.Iceologer iceologer) {
            iceologer.detachModel();
        }
    }

    /** Ink turtles guard their front: hits from within 70 degrees of where they look do half damage. */
    float guard(@Nullable LivingEntity caster, float amount) {
        if (kind != Kind.INK_TURTLE || caster == null) {
            return amount;
        }
        Vec3 look = mob.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 to = caster.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
        return look.dot(to) > 0.35 ? amount * 0.5f : amount;
    }
}
