package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.List;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An act boss. Arden is protected by seal stones, while Arcanus seals himself once at half health.
 * Both summon foes and use telegraphed attacks. Freezing or rooting a boss fills its control gauge.
 *
 * <p>The boss has 1000 vanilla health; spell damage is scaled by {@code 1000 / effective health} so the bar works
 * for any number of players.
 */
public final class Boss {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    static final String ARDEN = "서고의 파수인 아르덴";
    static final float GOLEM_SCALE = 2.35f;
    static final float VANILLA_HEALTH = 1000;
    private static final int RUNE_TICKS = 60;
    private static final int SEAL_LIMIT = 20 * 40;

    public final int act;
    public final Mob mob;
    final RunMap.BossHall hall;
    final float effectiveHealth;
    final int players;
    final float attackScale;
    private final ServerBossEvent bar;
    private final @Nullable ArdenWard ward;
    private final @Nullable GolemSigil sigil;
    private final @Nullable AndlistFight andlist;
    private final List<Telegraph> telegraphs = new ArrayList<>();
    private int nextAttack;
    private int nextSummon;
    private int nextHop;
    private float lastHealth = 1;
    private float trailHealth = 1;
    private int settleAt;
    private float gauge;
    private int stunnedUntil;
    private boolean sealedOnce;
    private @Nullable Seal seal;
    private int attackIndex;
    private @Nullable Footnote footnote;

    private Boss(int act, Mob mob, RunMap.BossHall hall, int players, int now) {
        this.act = act;
        this.mob = mob;
        this.hall = hall;
        this.players = players;
        this.effectiveHealth = ExamRules.bossHealth(players, act);
        this.attackScale = ExamRules.bossAttack(players);
        this.ward = act == 0 ? new ArdenWard() : null;
        this.andlist = mob instanceof ExamEntities.Andlist caster ? new AndlistFight(caster, now) : null;
        this.bar = new ServerBossEvent(mob.getUUID(), name(), act == 0 ? BossEvent.BossBarColor.RED
                : act == 2 ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.PURPLE,
                BossEvent.BossBarOverlay.NOTCHED_10);
        this.nextAttack = now + 60;
        this.nextSummon = now + 20 * 12;
        this.nextHop = now + 20 * 10;
        this.sigil = act == 0 ? new GolemSigil() : null;
    }

    static @Nullable Boss spawn(ServerLevel level, int act, RunMap.BossHall hall, int players, @Nullable String team, int now) {
        Mob mob = switch (act) {
            case 0 -> ExamEntities.GRADING_GOLEM.create(level, EntitySpawnReason.MOB_SUMMONED);
            case 1 -> ExamEntities.HEADMASTER.create(level, EntitySpawnReason.MOB_SUMMONED);
            default -> ExamEntities.ANDLIST.create(level, EntitySpawnReason.MOB_SUMMONED);
        };
        if (mob == null) {
            return null;
        }
        Vec3 at = hall.boss();
        mob.snapTo(at.x, at.y + (act == 1 ? 1.5 : 0), at.z, 0, 0);
        mob.setPersistenceRequired();
        mob.addTag(Foe.TAG);
        set(mob, Attributes.MAX_HEALTH, VANILLA_HEALTH);
        mob.setHealth(VANILLA_HEALTH);
        set(mob, Attributes.SCALE, act == 0 ? GOLEM_SCALE : act == 1 ? 1.9 : 1);
        set(mob, Attributes.KNOCKBACK_RESISTANCE, 1);
        set(mob, Attributes.FOLLOW_RANGE, 64);
        if (act == 0) {
            set(mob, Attributes.ATTACK_DAMAGE, 7 * ExamRules.bossAttack(players));
            // A slow juggernaut: at golem speed the scaled-up body caught students in seconds and filled their view.
            set(mob, Attributes.MOVEMENT_SPEED, 0.17);
            mob.setCustomName(Component.literal(ARDEN).withColor(0xFF5A4A));
        } else {
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.setCustomName(Component.literal(title(act)).withColor(color(act)));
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
        Burst.shockwave(level, at.add(0, 0.2, 0), act == 0 ? SpellElement.FIRE : act == 1 ? SpellElement.VOID : SpellElement.FROST, 6, FLAT);
        SoundEvent entranceSound = switch (act) {
            case 0 -> SoundEvents.IRON_GOLEM_REPAIR;
            case 1 -> SoundEvents.EVOKER_PREPARE_WOLOLO;
            default -> SoundEvents.AMETHYST_BLOCK_RESONATE;
        };
        Targeting.sound(level, at, entranceSound, 2f, 0.6f);
        return new Boss(act, mob, hall, players, now);
    }

    private static void set(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    public Component name() {
        String status = statusText();
        return Component.literal(status.isEmpty() ? title() : title() + " · " + status);
    }

    String title() {
        return title(act);
    }

    static String title(int act) {
        return switch (act) {
            case 0 -> ARDEN;
            case 1 -> "학장 아르카누스";
            default -> "앤드리스트";
        };
    }

    static int color(int act) {
        return switch (act) {
            case 0 -> 0xFF5A4A;
            case 1 -> 0xD08BFF;
            default -> 0x81DDF4;
        };
    }

    String statusText() {
        if (footnote != null) {
            return footnote.status();
        }
        if (andlist != null) {
            return andlist.status();
        }
        if (ward != null && ward.active()) {
            return ward.barStatus();
        }
        if (seal != null) {
            return "봉인진 " + seal.done() + "/" + seal.runes.size();
        }
        return stunned() ? "기절" : gauge > 0 ? "제어 " + Math.round(gauge) + "%" : "";
    }

    float healthRatio() {
        return Math.clamp(mob.getHealth() / mob.getMaxHealth(), 0, 1);
    }

    float trailHealth() {
        return trailHealth;
    }

    private void updateHealthBar(int now) {
        float health = healthRatio();
        if (health < lastHealth && trailHealth - lastHealth < 0.001f) {
            settleAt = now + 7;
        }
        if (health >= trailHealth || trailHealth - health < 0.001f) {
            trailHealth = health;
        } else if (now >= settleAt) {
            trailHealth += (health - trailHealth) * 0.16f;
        }
        lastHealth = health;
        bar.setProgress(health);
    }

    /** The boss waits while the intro and return fade are on screen. */
    void hold() {
        mob.setNoAi(true);
    }

    /** Offset the attack timers by the time the intro actually took, including camera loading and the fade. */
    void release(int heldTicks) {
        nextAttack += heldTicks;
        nextSummon += heldTicks;
        nextHop += heldTicks;
        if (andlist != null) {
            andlist.hold(heldTicks);
        }
        if (act == 0) {
            mob.setNoAi(false);
        }
    }

    /** During the intro: only the bar moves. */
    void tickIntro(int now) {
        updateHealthBar(now);
    }

    public ServerBossEvent bar() {
        return bar;
    }

    public boolean alive() {
        return mob.isAlive() && !mob.isRemoved();
    }

    public boolean stunned() {
        return mob.level().getServer().getTickCount() < stunnedUntil;
    }

    public boolean sealed() {
        return seal != null;
    }

    boolean damageBlocked() {
        return ward != null && ward.active() || andlist != null && andlist.shielded();
    }

    /** Damage against the boss, accounting for the health scale, the seal and the stun. */
    float scale(float amount) {
        if (damageBlocked()) {
            return 0;
        }
        float out = amount * VANILLA_HEALTH / effectiveHealth;
        if (seal != null) {
            out *= 0.1f;
        }
        if (stunned()) {
            out *= 1.5f;
        }
        return out;
    }

    void tick(ServerLevel level, ExamRun run, int now) {
        updateHealthBar(now);
        if (now % 5 == 0) {
            bar.setName(name());
        }
        telegraphs.removeIf(SpriteScene::isDiscarded);
        if (!alive()) {
            return;
        }
        List<ServerPlayer> alive = run.alivePlayers();
        if (ward != null && ward.tick(run, this)) {
            cancelAttacks();
            nextAttack = now + 60;
        }
        // Holds feed the control gauge instead of holding.
        if (Statuses.consumeHold(mob)) {
            gauge += 20;
        }
        if (gauge >= 100 && !stunned()) {
            gauge = 0;
            stunnedUntil = now + 40;
            if (mob instanceof ExamEntities.Headmaster) {
                cancelAttacks();
            }
            Targeting.sound(level, mob.position(), SoundEvents.ANVIL_LAND, 1.2f, 0.7f);
        }
        if (andlist != null) {
            andlist.tick(run, now, alive, stunned());
            return;
        }
        if (act == 0) {
            if (stunned() || windingUp()) {
                mob.getNavigation().stop();
                mob.setTarget(null);
            } else if (now % 20 == 0) {
                ServerPlayer target = nearest(alive);
                mob.setTarget(target);
            }
        } else {
            mob.setDeltaMovement(Vec3.ZERO);
            ServerPlayer look = nearest(alive);
            if (look != null) {
                mob.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, look.getEyePosition());
            }
            if (footnote == null && now >= nextHop && seal == null && !stunned()) {
                hop(level);
                nextHop = now + 20 * 12;
            }
        }
        if (ward == null && !sealedOnce && mob.getHealth() <= mob.getMaxHealth() * 0.5f) {
            sealedOnce = true;
            int count = Math.clamp((run.playerCount() + 2) / 3, 1, hall.runes().size());
            seal = new Seal(level, hall.runes().subList(0, count), now);
            seal.start();
            cancelAttacks();
            run.broadcastTitle(Component.literal("대마법진").withColor(0xFFD36B),
                    Component.empty(), 5, 35, 10);
            Targeting.sound(level, mob.position(), SoundEvents.BEACON_ACTIVATE, 2f, 0.8f);
        }
        if (seal != null) {
            tickSeal(level, run, now, alive);
            return;
        }
        if (stunned()) {
            return;
        }
        if (footnote != null) {
            footnote.tick(level, run, now, alive);
            return;
        }
        if (now >= nextAttack && !alive.isEmpty()) {
            attack(level, run, alive);
            boolean angry = ward != null ? mob.getHealth() <= mob.getMaxHealth() * 0.5f : sealedOnce;
            nextAttack = now + (act == 0 ? (angry ? 65 : 95) : (angry ? 55 : 80));
        }
        if (now >= nextSummon) {
            run.summonAdds();
            nextSummon = now + 20 * (act == 0 ? 20 : 18);
        }
    }

    private void tickSeal(ServerLevel level, ExamRun run, int now, List<ServerPlayer> alive) {
        Seal s = seal;
        boolean all = true;
        for (int i = 0; i < s.runes.size(); i++) {
            Vec3 rune = s.runes.get(i);
            boolean standing = false;
            for (ServerPlayer p : alive) {
                if (Targeting.horizontalDistance(p.position(), rune) <= 1.8 && Math.abs(p.getY() - rune.y) < 2) {
                    standing = true;
                    break;
                }
            }
            s.progress[i] = Math.clamp(s.progress[i] + (standing ? 1 : -2), 0, RUNE_TICKS);
            if (s.progress[i] < RUNE_TICKS) {
                all = false;
            }
        }
        if (all) {
            seal = null;
            s.discard();
            stunnedUntil = now + 100;
            mob.hurtServer(level, level.damageSources().magic(), mob.getMaxHealth() * 0.15f);
            run.broadcastTitle(Component.literal("봉인 해제").withColor(0x8EE29A), Component.empty(), 5, 35, 10);
            Targeting.sound(level, mob.position(), SoundEvents.TOTEM_USE, 1.5f, 1f);
            Burst.shockwave(level, hall.boss().add(0, 0.2, 0), SpellElement.LIGHT, 14, FLAT);
            run.sealBroken(true);
        } else if (now - s.startedAt > SEAL_LIMIT) {
            seal = null;
            s.discard();
            run.broadcastTitle(Component.literal("봉인 실패").withColor(0xFF7A6E),
                    Component.literal("결계 -3. 봉인은 저절로 풀렸습니다").withColor(0xF2EBDD), 5, 40, 10);
            run.sealBroken(false);
        } else if (now % 40 == 0) {
            // Keep the pressure on while the runes fill: ink rain on two random players.
            List<Vec3> spots = new ArrayList<>();
            for (int i = 0; i < Math.min(2, alive.size()); i++) {
                spots.add(Targeting.floor(level, alive.get(mob.getRandom().nextInt(alive.size())).position(), 4));
            }
            if (!spots.isEmpty()) {
                rain(level, run, spots, 2.0f, 5);
            }
        }
    }

    private @Nullable ServerPlayer nearest(List<ServerPlayer> players) {
        ServerPlayer best = null;
        double distance = Double.MAX_VALUE;
        for (ServerPlayer player : players) {
            double d = player.distanceToSqr(mob);
            if (d < distance) {
                distance = d;
                best = player;
            }
        }
        return best;
    }

    private boolean windingUp() {
        return telegraphs.stream().anyMatch(Telegraph::windingUp);
    }

    private void castAttack(ServerLevel level, List<Vec3> centers, float radius, int windup, SpellElement element,
                            String sprite, Runnable effect) {
        telegraphs.add(Telegraph.show(level, centers, radius, windup, element, sprite, this::alive, () -> {
            updateCastPose();
            effect.run();
        }));
        updateCastPose();
    }

    private void updateCastPose() {
        if (mob instanceof ExamEntities.Headmaster headmaster) {
            headmaster.castPose(windingUp());
        }
    }

    private void cancelAttacks() {
        footnote = null;
        telegraphs.forEach(Telegraph::cancel);
        updateCastPose();
    }

    private void hop(ServerLevel level) {
        Vec3 c = hall.boss();
        double a = mob.getRandom().nextDouble() * Math.PI * 2;
        Vec3 to = c.add(Math.cos(a) * 7, 1.5, Math.sin(a) * 7);
        Burst.spawn(level, mob.position().add(0, 1, 0), SpellElement.VOID, 2.5f, FLAT);
        mob.teleportTo(to.x, to.y, to.z);
        Burst.spawn(level, to.add(0, 1, 0), SpellElement.VOID, 2.5f, FLAT);
        Targeting.sound(level, to, SoundEvents.ENDERMAN_TELEPORT, 1.2f, 0.7f);
    }

    private void attack(ServerLevel level, ExamRun run, List<ServerPlayer> alive) {
        int cycle = act == 1 ? 4 : 3;
        int pattern = attackIndex++ % cycle;
        if (act == 1 && pattern == 0) {
            ServerPlayer scribe = nearest(alive);
            footnote = new Footnote(scribe, run.now());
            run.broadcastTitle(Component.literal("역순 필사").withColor(0xCBB8FF),
                    Component.literal(scribe.getScoreboardName() + " · 학장 발밑을 지나세요"), 4, 42, 8);
            Targeting.sound(level, mob.position(), SoundEvents.ENCHANTMENT_TABLE_USE, 1.4f, 0.65f);
            return;
        }
        if (act == 0) {
            switch (pattern) {
                case 0 -> slam(level, run, 6.5f, 9);
                case 1 -> line(level, run, alive.get(mob.getRandom().nextInt(alive.size())));
                default -> rain(level, run, spots(level, alive, 3 + run.playerCount() / 3), 2.2f, 6);
            }
        } else {
            switch (pattern - 1) {
                case 0 -> rain(level, run, spots(level, alive, Math.min(alive.size(), 6) + 1), 2.5f, 7);
                case 1 -> grid(level, run);
                default -> slam(level, run, 5.5f, 8);
            }
        }
    }

    /** The student's route writes the score. Three notes sound again from last to first. */
    private final class Footnote {
        private static final int BEAT = 20;
        private static final float RADIUS = 2.8f;
        private final ServerPlayer scribe;
        private final List<Vec3> marks = new ArrayList<>(3);
        private int nextBeat;
        private int played;
        private boolean replay;

        Footnote(ServerPlayer scribe, int now) {
            this.scribe = scribe;
            nextBeat = now + 40;
        }

        String status() {
            return replay ? "역재생 " + played + "/3 · 원 밖으로" :
                    scribe.getScoreboardName() + " · 위치 기록 " + marks.size() + "/3";
        }

        void tick(ServerLevel level, ExamRun run, int now, List<ServerPlayer> alive) {
            if (!replay && !alive.contains(scribe)) {
                footnote = null;
                nextAttack = now + BEAT;
                return;
            }
            if (now % 5 == 0) {
                for (Vec3 at : marks.subList(0, marks.size() - played)) {
                    level.sendParticles(ParticleTypes.END_ROD,
                            at.x, at.y + .25, at.z, 3, .18, .12, .18, .01);
                }
            }
            if (now < nextBeat) {
                return;
            }
            nextBeat = now + BEAT;
            if (!replay) {
                Vec3 at = Targeting.floor(level, scribe.position(), 6);
                marks.add(at);
                Burst.shockwave(level, at.add(0, .1, 0), SpellElement.LIGHT, RADIUS, FLAT);
                Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, pitch(marks.size()));
                if (marks.size() == 3) {
                    replay = true;
                    run.broadcastTitle(Component.literal("역재생").withColor(0xFF927F),
                            Component.literal("마지막 발자국부터 터집니다"), 2, 22, 6);
                }
                return;
            }
            if (played == marks.size()) {
                return;
            }
            Vec3 at = marks.get(marks.size() - 1 - played++);
            Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, pitch(4 - played));
            castAttack(level, List.of(at), RADIUS, BEAT - 2, SpellElement.VOID, "circle_void_outer", () -> {
                for (ServerPlayer player : run.alivePlayers()) {
                    if (Foe.telegraphCovers(at, RADIUS, player.position())) {
                        run.hurt(player, mob, 6);
                    }
                }
                if (Foe.telegraphCovers(at, RADIUS, Targeting.floor(level, mob.position(), 6))) {
                    stunnedUntil = run.now() + 60;
                    run.broadcastTitle(Component.literal("오답 반사").withColor(0xFFE19B),
                            Component.literal("학장 기절 · 3초간 주문 피해 증가"), 2, 28, 8);
                    Burst.shockwave(level, mob.position(), SpellElement.LIGHT, 5, FLAT);
                    Targeting.sound(level, mob.position(), SoundEvents.BEACON_ACTIVATE, 1.3f, 1.5f);
                    footnote = null;
                } else if (played == 3) {
                    footnote = null;
                }
                if (footnote == null) {
                    nextAttack = run.now() + 60;
                }
            });
        }

        private float pitch(int note) {
            return switch (note) {
                case 1 -> .8f;
                case 2 -> 1f;
                default -> 1.2f;
            };
        }
    }

    private List<Vec3> spots(ServerLevel level, List<ServerPlayer> alive, int count) {
        List<ServerPlayer> shuffled = new ArrayList<>(alive);
        java.util.Collections.shuffle(shuffled, new java.util.Random(mob.getRandom().nextLong()));
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Vec3 at = shuffled.get(i % shuffled.size()).position();
            if (i >= shuffled.size()) {
                at = at.add(mob.getRandom().nextGaussian() * 3, 0, mob.getRandom().nextGaussian() * 3);
            }
            out.add(Targeting.floor(level, at, 4));
        }
        return out;
    }

    /** The red ring around the boss: get away. */
    private void slam(ServerLevel level, ExamRun run, float radius, float damage) {
        Vec3 at = Targeting.floor(level, mob.position(), 4);
        Targeting.sound(level, at, SoundEvents.RAVAGER_ROAR, 1.5f, act == 0 ? 0.6f : 1.2f);
        castAttack(level, List.of(at), radius, 34, SpellElement.FIRE, "circle_fire_outer", () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                if (Foe.telegraphCovers(at, radius, p.position()) && run.hurt(p, mob, damage)) {
                    Targeting.push(p, p.position().subtract(at).multiply(1, 0, 1).normalize().scale(1.1).add(0, 0.5, 0));
                }
            }
            Targeting.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.8f);
        });
    }

    /** A line of ruptures from the boss through a player. */
    private void line(ServerLevel level, ExamRun run, ServerPlayer target) {
        Vec3 from = mob.position();
        Vec3 dir = target.position().subtract(from).multiply(1, 0, 1);
        if (dir.lengthSqr() < 0.01) {
            dir = new Vec3(0, 0, 1);
        }
        dir = dir.normalize();
        List<Vec3> points = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            points.add(Targeting.floor(level, from.add(dir.scale(i * 1.6)), 4));
        }
        Targeting.sound(level, from, SoundEvents.ANVIL_LAND, 1.2f, 0.65f);
        castAttack(level, points, 1.3f, 26, SpellElement.FIRE, "circle_fire_inner", () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                for (Vec3 c : points) {
                    if (Foe.telegraphCovers(c, 1.3f, p.position())) {
                        run.hurt(p, mob, 8);
                        break;
                    }
                }
            }
        });
    }

    /** Ink rain / falling stars: a circle under each spot. */
    private void rain(ServerLevel level, ExamRun run, List<Vec3> spots, float radius, float damage) {
        SpellElement element = act == 0 ? SpellElement.VOID : SpellElement.STORM;
        Targeting.sound(level, mob.position(), SoundEvents.EVOKER_PREPARE_ATTACK, 1.2f, 0.9f);
        castAttack(level, spots, radius, 30, element, element.circleSprite("outer"), () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                for (Vec3 c : spots) {
                    if (Foe.telegraphCovers(c, radius, p.position())) {
                        run.hurt(p, mob, damage);
                        break;
                    }
                }
            }
            Targeting.sound(level, spots.getFirst(), SoundEvents.LIGHTNING_BOLT_IMPACT, 0.8f, 1.4f);
        });
    }

    /** Three parallel lightning lines across the hall. */
    private void grid(ServerLevel level, ExamRun run) {
        Vec3 c = hall.boss();
        double a = mob.getRandom().nextDouble() * Math.PI;
        Vec3 along = new Vec3(Math.cos(a), 0, Math.sin(a));
        Vec3 across = new Vec3(-along.z, 0, along.x);
        List<Vec3> points = new ArrayList<>();
        for (int k = -1; k <= 1; k++) {
            for (int i = -8; i <= 8; i++) {
                points.add(Targeting.floor(level, c.add(across.scale(k * 6.5)).add(along.scale(i * 2.2)), 6));
            }
        }
        Targeting.sound(level, c, SoundEvents.BEACON_POWER_SELECT, 1.5f, 1.6f);
        castAttack(level, points, 1.5f, 32, SpellElement.STORM, "circle_storm_inner", () -> {
            for (ServerPlayer p : run.alivePlayers()) {
                for (Vec3 point : points) {
                    if (Foe.telegraphCovers(point, 1.5f, p.position())) {
                        run.hurt(p, mob, 8);
                        break;
                    }
                }
            }
            Targeting.sound(level, c, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8f, 1.2f);
        });
    }

    void discard() {
        if (andlist != null) {
            andlist.close();
        }
        cancelAttacks();
        telegraphs.clear();
        if (seal != null) {
            seal.discard();
            seal = null;
        }
        bar.removeAllPlayers();
        if (sigil != null) {
            sigil.destroy();
        }
        if (ward != null) {
            ward.discard();
        }
        if (!mob.isRemoved()) {
            mob.discard();
        }
    }

    void trackModel(List<ServerPlayer> viewers) {
        if (andlist != null) {
            andlist.track(viewers);
        }
    }

    boolean deathAnimationDone(int now) {
        return andlist == null || andlist.deathAnimationDone(now);
    }

    /** The grading seal lights up on the golem's chest as it prepares an arena attack. */
    private final class GolemSigil extends ElementHolder {
        private final SpriteLayer ring = SpriteLayer.plane(Sprite.get("circle_fire_outer"), Telegraph.HOSTILE_MID, 3).addTo(this);
        private final SpriteLayer mark = SpriteLayer.plane(Sprite.get("circle_fire_inner"), Telegraph.HOSTILE_CORE, 3).addTo(this);
        private final SpriteLayer core = SpriteLayer.plane(Sprite.get("circle_light_inner"), 0xFFF2B3, 3).addTo(this);
        private int age;
        private float charge;
        private float spin;

        GolemSigil() {
            pose();
            EntityAttachment.ofTicking(this, mob);
        }

        @Override
        protected void onTick() {
            if (++age % 2 == 0) {
                float target = windingUp() ? 1 : 0;
                charge += (target - charge) * 0.22f;
                spin = (spin + 0.032f + 0.10f * charge) % ((float) Math.PI * 2);
                pose();
            }
        }

        private void pose() {
            float scale = mob.getScale();
            Vec3 forward = Vec3.directionFromRotation(0, mob.yBodyRot);
            Frame frame = Frame.facing(forward);
            Vec3 chest = forward.scale(0.43 * scale).add(0, 1.66 * scale, 0);
            float d = scale * (0.64f + 0.20f * charge);
            boolean open = !damageBlocked() && !windingUp();
            ring.pose(chest, frame.orientation(), spin, d, d, open ? 0 : 0.58f + 0.42f * charge);
            float inner = d * 0.72f;
            Vec3 raised = chest.add(forward.scale(0.025));
            mark.pose(raised, frame.orientation(), 0, inner, inner, open ? 0 : 0.55f + 0.45f * charge);
            core.pose(raised, frame.orientation(), spin, d, d, open ? 1 : 0);
        }
    }

    /** The rune circles of the seal: a school-coloured circle each, filling while someone stands on it. */
    private static final class Seal extends SpriteScene {
        final List<Vec3> runes;
        final int[] progress;
        final int startedAt;
        private final List<SpriteLayer[]> layers = new ArrayList<>();

        Seal(ServerLevel level, List<Vec3> runes, int now) {
            super(level, runes.getFirst());
            this.runes = List.copyOf(runes);
            this.progress = new int[runes.size()];
            this.startedAt = now;
            School[] schools = School.values();
            for (int i = 0; i < runes.size(); i++) {
                School school = schools[i % schools.length];
                layers.add(new SpriteLayer[]{plane(school.element().circleSprite("outer"), school.color, SMOOTH),
                        plane(school.element().circleSprite("inner"), school.color, SMOOTH),
                        plane("ring", 0xFFFFFF, SMOOTH)});
            }
        }

        int done() {
            int n = 0;
            for (int p : progress) {
                if (p >= RUNE_TICKS) {
                    n++;
                }
            }
            return n;
        }

        @Override
        protected boolean update() {
            for (int i = 0; i < runes.size(); i++) {
                Vec3 at = offset(runes.get(i));
                float fill = progress[i] / (float) RUNE_TICKS;
                SpriteLayer[] l = layers.get(i);
                float pulse = 1 + 0.05f * (float) Math.sin(age * 0.25 + i);
                l[0].pose(at.add(0, 0.05, 0), FLAT.orientation(), age * 0.02f, 3.6f * pulse, 3.6f * pulse, 0.9f);
                l[1].pose(at.add(0, 0.07, 0), FLAT.orientation(), -age * 0.04f, 2.2f, 2.2f, 0.4f + 0.6f * fill);
                l[2].pose(at.add(0, 0.09, 0), FLAT.orientation(), 0, 3.6f * fill, 3.6f * fill, fill >= 1 ? 1 : 0.7f);
            }
            return true;
        }
    }
}
