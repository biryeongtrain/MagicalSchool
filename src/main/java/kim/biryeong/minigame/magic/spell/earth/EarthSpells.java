package kim.biryeong.minigame.magic.spell.earth;

import kim.biryeong.minigame.magic.spell.School;
import java.util.HashSet;
import java.util.Set;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.RockLayer;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.GroundZone;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * The earth school. No spell here looks for a target: they hit the ground where the caster stands or
 * looks, and whatever stands there is hit. Rocks are block displays, so they look like stone.
 */
public final class EarthSpells {
    private static final SpellElement EARTH = SpellElement.EARTH;
    private static final BlockState[] STONES = {Blocks.STONE.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
            Blocks.DEEPSLATE.defaultBlockState(), Blocks.COBBLED_DEEPSLATE.defaultBlockState()};
    public static final int TERRA_LENGTH = 12;
    public static final float TERRA_DAMAGE = 6;
    public static final double SAXUM_RANGE = 18;
    public static final float SAXUM_RADIUS = 2.2f;
    public static final float SAXUM_DAMAGE = 8;
    public static final float MONS_FROM = 2;
    public static final float MONS_TO = 7;
    public static final float MONS_DAMAGE = 10;
    public static final float MOTUS_RADIUS = 8;
    public static final double MOTUS_AHEAD = 6;
    public static final float MOTUS_TICK_DAMAGE = 4;
    public static final float MOTUS_ERUPTION = 12;

    private EarthSpells() {
    }

    private static BlockState stone(RandomSource random) {
        return STONES[random.nextInt(STONES.length)];
    }

    /** Terra: a line of spikes running out along the ground in front of the caster, one block per tick. */
    public static void terra(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 forward = Targeting.forward(caster);
        Vec3 start = caster.position().add(forward.scale(1.5));
        FxRuntime.add(new Fissure(level, caster, start, forward));
        Targeting.sound(level, start, SoundEvents.ANVIL_LAND, 0.8f, 0.5f);
    }

    /** Saxum: three boulders land in a triangle around the ground the caster looks at. */
    public static void saxum(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.groundAim(level, caster, SAXUM_RANGE);
        double yaw = Math.toRadians(caster.getYRot());
        for (int i = 0; i < 3; i++) {
            double a = yaw + Mth.TWO_PI * i / 3;
            Vec3 p = Targeting.floor(level, at.add(Math.cos(a) * 2.4, 0.5, Math.sin(a) * 2.4), 6);
            new Boulder(level, caster, p, i * 6).start();
        }
        Targeting.sound(level, at.add(0, 6, 0), SoundEvents.ROOTED_DIRT_BREAK, 2.0f, 0.5f);
    }

    /** Mons: a ring of stone that runs out from the caster and throws everything it passes outward. */
    public static void mons(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        new Wave(level, caster, Targeting.floor(level, caster.position(), 4)).start();
        Targeting.sound(level, caster.position(), SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 0.5f);
        Targeting.sound(level, caster.position(), SoundEvents.ANVIL_LAND, 1.4f, 0.4f);
    }

    /** Terra Motus: the ground ahead shakes for two seconds, holding everything on it, then erupts. */
    public static void terraMotus(ServerLevel level, LivingEntity caster, MagicCircle circle, Spell.Cast cast) {
        Vec3 at = Targeting.floor(level, caster.position().add(Targeting.forward(caster).scale(MOTUS_AHEAD)).add(0, 1, 0), 8);
        new Quake(level, caster, at).start();
        Targeting.sound(level, at, SoundEvents.WARDEN_EMERGE, 1.6f, 0.8f);
    }

    /** One spike of stone that rises out of the ground, stands, and sinks back. */
    static final class Spike extends SpriteScene {
        private static final int RISE = 2;
        private final RockLayer[] rocks = new RockLayer[3];
        private final Quaternionf[] tilts = new Quaternionf[3];
        private final float[] heights = new float[3];
        private final Vec3[] spots = new Vec3[3];
        private final int hold;

        Spike(ServerLevel level, Vec3 at, float height, int hold) {
            super(level, at);
            this.hold = hold;
            RandomSource random = level.getRandom();
            for (int i = 0; i < 3; i++) {
                rocks[i] = rock(stone(random), 1);
                float lean = i == 0 ? 0.12f : 0.45f;
                tilts[i] = new Quaternionf().rotateY(random.nextFloat() * Mth.TWO_PI)
                        .rotateX((random.nextFloat() - 0.5f) * 2 * lean).rotateY(Mth.PI / 4);
                heights[i] = height * (i == 0 ? 1 : 0.55f + 0.2f * random.nextFloat());
                double a = random.nextDouble() * Mth.TWO_PI;
                spots[i] = i == 0 ? Vec3.ZERO : new Vec3(Math.cos(a) * 0.35, 0, Math.sin(a) * 0.35);
            }
        }

        @Override
        protected boolean update() {
            int sink = 4;
            if (age > RISE + hold + sink) {
                return false;
            }
            float up = age <= RISE ? Ease.backOut(age / (float) RISE) : 1 - Ease.inQuad(Ease.window(age, RISE + hold, RISE + hold + sink));
            for (int i = 0; i < 3; i++) {
                float h = heights[i];
                float w = h * (i == 0 ? 0.32f : 0.4f);
                rocks[i].pose(spots[i].add(0, h * (up * 0.8f - 0.5f), 0), tilts[i], w, h, w);
            }
            return true;
        }
    }

    static final class Fissure implements FxRuntime.Fx {
        private final ServerLevel level;
        private final LivingEntity caster;
        private final Vec3 start;
        private final Vec3 forward;
        private final Set<LivingEntity> hit = new HashSet<>();
        private int step;

        Fissure(ServerLevel level, LivingEntity caster, Vec3 start, Vec3 forward) {
            this.level = level;
            this.caster = caster;
            this.start = start;
            this.forward = forward;
        }

        @Override
        public boolean tick() {
            Vec3 at = Targeting.floor(level, start.add(forward.scale(step)).add(0, 1.5, 0), 5);
            new Spike(level, at, 1.4f + 0.06f * step, 6).start();
            Particles.burst(level, EARTH.spark, at.add(0, 0.3, 0), 6, 0.3, 0.05);
            for (LivingEntity target : Targeting.onGround(level, caster, at, 1.1, 2.5)) {
                if (hit.add(target)) {
                    Targeting.damage(level, caster, target, TERRA_DAMAGE, true, School.EARTH);
                    Targeting.push(target, forward.scale(0.15).add(0, 0.6, 0));
                }
            }
            if (step % 3 == 0) {
                Targeting.sound(level, at, SoundEvents.STONE_BREAK, 1.0f, 0.6f);
            }
            return ++step < TERRA_LENGTH;
        }

        @Override
        public void discard() {
        }
    }

    /** Stone chips thrown out of an impact, falling under gravity. */
    static final class Debris extends SpriteScene {
        private static final int TICKS = 12;
        private final RockLayer[] rocks;
        private final Vec3[] velocity;
        private final Vec3[] place;
        private final Quaternionf[] spin;
        private final float size;

        Debris(ServerLevel level, Vec3 at, int count, float size, double speed) {
            super(level, at);
            this.size = size;
            RandomSource random = level.getRandom();
            rocks = new RockLayer[count];
            velocity = new Vec3[count];
            place = new Vec3[count];
            spin = new Quaternionf[count];
            for (int i = 0; i < count; i++) {
                rocks[i] = rock(stone(random), 1);
                double a = random.nextDouble() * Mth.TWO_PI;
                velocity[i] = new Vec3(Math.cos(a) * speed, speed * (0.9 + random.nextDouble()), Math.sin(a) * speed);
                place[i] = new Vec3(0, 0.2, 0);
                spin[i] = new Quaternionf().rotateXYZ(random.nextFloat() * 3, random.nextFloat() * 3, random.nextFloat() * 3);
            }
        }

        @Override
        protected boolean update() {
            if (age >= TICKS) {
                return false;
            }
            float shrink = 1 - Ease.inQuad(Ease.window(age, 8, TICKS));
            for (int i = 0; i < rocks.length; i++) {
                if (age > 0) {
                    place[i] = place[i].add(velocity[i]);
                    velocity[i] = velocity[i].add(0, -0.08, 0);
                    spin[i].rotateXYZ(0.3f, 0.2f, 0.1f);
                }
                float s = size * shrink * (0.6f + 0.4f * ((i * 37) % 10) / 10f);
                rocks[i].pose(place[i], spin[i], s, s, s);
            }
            return true;
        }
    }

    /** A boulder that drops from the sky onto {@code at}, with its shadow growing under it. */
    static final class Boulder extends SpriteScene {
        private static final int FALL = 8;
        private static final double HEIGHT = 9;
        private final LivingEntity caster;
        private final int delay;
        private final RockLayer rock;
        private final RockLayer cap;
        private final SpriteLayer shadow;
        private final Quaternionf spin = new Quaternionf();

        Boulder(ServerLevel level, LivingEntity caster, Vec3 at, int delay) {
            super(level, at);
            this.caster = caster;
            this.delay = delay;
            this.rock = rock(Blocks.COBBLED_DEEPSLATE.defaultBlockState(), 1);
            this.cap = rock(Blocks.TUFF.defaultBlockState(), 1);
            this.shadow = plane("scorch", 0x3A2410, 1);
            spin.rotateXYZ(level.getRandom().nextFloat(), level.getRandom().nextFloat(), level.getRandom().nextFloat());
        }

        @Override
        protected boolean update() {
            int t = age - delay;
            if (t > FALL + 14) {
                return false;
            }
            Frame flat = Frame.facing(new Vec3(0, 1, 0));
            if (t < 0) {
                rock.pose(new Vec3(0, HEIGHT, 0), spin, 0, 0, 0);
                cap.pose(new Vec3(0, HEIGHT, 0), spin, 0, 0, 0);
                shadow.pose(new Vec3(0, 0.04, 0), flat.orientation(), 0, 0, 0, 0);
                return true;
            }
            float fall = Ease.inQuad(Math.min(1, t / (float) FALL));
            float sink = Ease.inQuad(Ease.window(t, FALL + 6, FALL + 14));
            double y = Mth.lerp(fall, HEIGHT, 0.55) - sink * 1.6;
            if (t < FALL) {
                spin.rotateXYZ(0.25f, 0.15f, 0.05f);
            }
            rock.pose(new Vec3(0, y, 0), spin, 1.5f, 1.3f, 1.4f);
            cap.pose(new Vec3(0.15, y + 0.25, -0.1), new Quaternionf(spin).rotateY(0.7f), 1.0f, 1.0f, 1.0f);
            float d = SAXUM_RADIUS * 2 * Mth.lerp(fall, 0.3f, 1);
            shadow.pose(new Vec3(0, 0.04, 0), flat.orientation(), 0, d, d, 1 - sink);
            if (t == FALL) {
                land();
            }
            return true;
        }

        private void land() {
            for (LivingEntity target : Targeting.inSphere(level, caster, origin.add(0, 0.6, 0), SAXUM_RADIUS)) {
                Targeting.damage(level, caster, target, SAXUM_DAMAGE, true, School.EARTH);
                Vec3 away = target.position().subtract(origin);
                Targeting.push(target, (away.horizontalDistanceSqr() < 1.0e-4 ? Vec3.ZERO : away.normalize().scale(0.4)).add(0, 0.35, 0));
            }
            Burst.spawn(level, origin.add(0, 0.25, 0), EARTH, SAXUM_RADIUS, Frame.facing(new Vec3(0, 1, 0)));
            new Debris(level, origin, 6, 0.35f, 0.3).start();
            Particles.sphere(level, EARTH.spark, origin.add(0, 0.4, 0), 16, 0.3 * EARTH.sparkSpeed);
            Targeting.sound(level, origin, SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.6f);
            Targeting.sound(level, origin, SoundEvents.STONE_BREAK, 1.6f, 0.5f);
        }
    }

    /** Mons: the expanding ring. Hits each target once, as the front passes it. */
    static final class Wave extends SpriteScene {
        private static final int TICKS = 10;
        private final LivingEntity caster;
        private final Set<LivingEntity> hit = new HashSet<>();
        private final SpriteLayer front;
        private final SpriteLayer floor;

        Wave(ServerLevel level, LivingEntity caster, Vec3 at) {
            super(level, at);
            this.caster = caster;
            this.front = plane("ring", EARTH.mid, 1);
            this.floor = plane(EARTH.circleSprite("outer"), 0xFFFFFF, 1);
        }

        @Override
        protected boolean update() {
            if (age > TICKS + 6) {
                return false;
            }
            float t = Math.min(1, age / (float) TICKS);
            float r = Mth.lerp(Ease.outCubic(t), MONS_FROM, MONS_TO);
            float fade = 1 - Ease.inQuad(Ease.window(age, TICKS, TICKS + 6));
            Frame flat = Frame.facing(new Vec3(0, 1, 0));
            front.pose(new Vec3(0, 0.1, 0), flat.orientation(), 0, r * 2.2f, r * 2.2f, fade);
            floor.pose(new Vec3(0, 0.05, 0), flat.orientation(), age * 0.05f, MONS_TO * 1.2f * Ease.outExpo(t), MONS_TO * 1.2f * Ease.outExpo(t), fade);
            if (age > 0 && age <= TICKS) {
                for (LivingEntity target : Targeting.onGround(level, caster, origin, r + 0.6, 3)) {
                    double d = Targeting.horizontalDistance(target.position(), origin);
                    if (d >= r - 1.6 && hit.add(target)) {
                        Targeting.damage(level, caster, target, MONS_DAMAGE, true, School.EARTH);
                        Vec3 away = target.position().subtract(origin);
                        Vec3 out = away.horizontalDistanceSqr() < 1.0e-4 ? Targeting.forward(caster) : new Vec3(away.x, 0, away.z).normalize();
                        Targeting.push(target, out.scale(1.1).add(0, 0.4, 0));
                    }
                }
                if (age % 2 == 1) {
                    int n = Math.round(r * 1.4f);
                    for (int i = 0; i < n; i++) {
                        double a = Mth.TWO_PI * (i + 0.5 * (age % 4)) / n;
                        Vec3 p = Targeting.floor(level, origin.add(Math.cos(a) * r, 1, Math.sin(a) * r), 4);
                        new Spike(level, p, 0.9f, 2).start();
                    }
                }
                Particles.ring(level, EARTH.spark, origin.add(0, 0.2, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), r, 24, age, 0.2 * EARTH.sparkSpeed);
            }
            return true;
        }
    }

    /** Terra Motus: two seconds of shaking ground, then the eruption. */
    static final class Quake extends GroundZone {
        private static final int TICKS = 40;
        private final SpriteLayer circle;
        private final SpriteLayer figure;
        private final SpriteLayer scar;

        Quake(ServerLevel level, LivingEntity caster, Vec3 center) {
            super(level, caster, center, MOTUS_RADIUS, TICKS);
            this.circle = plane(EARTH.circleSprite("outer"), 0xFFFFFF, 1);
            this.figure = plane(EARTH.circleSprite("inner"), 0xFFFFFF, 1);
            this.scar = plane("scorch", 0x5A3A1E, 1);
        }

        @Override
        protected void pulse(int tick) {
            for (int i = 0; i < 2; i++) {
                Vec3 p = Targeting.floor(level, randomPoint(radius * 0.9).add(0, 1, 0), 4);
                new Spike(level, p, 0.6f + level.getRandom().nextFloat() * 0.7f, 2).start();
            }
            if (tick % 10 == 0) {
                for (LivingEntity target : Targeting.onGround(level, caster, center, radius, 2.5)) {
                    if (target.onGround()) {
                        Targeting.damage(level, caster, target, MOTUS_TICK_DAMAGE, true, School.EARTH);
                        Statuses.root(caster, target, 12);
                    }
                }
                Targeting.sound(level, center, SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.4f);
            }
            if (tick == TICKS) {
                erupt();
            }
        }

        private void erupt() {
            for (LivingEntity target : Targeting.onGround(level, caster, center, radius, 4)) {
                Targeting.damage(level, caster, target, MOTUS_ERUPTION, true, School.EARTH);
                Targeting.push(target, new Vec3(0, 0.95, 0));
            }
            for (int i = 0; i < 14; i++) {
                double a = Mth.TWO_PI * i / 14;
                double r = 2.5 + (i % 3) * 1.8;
                Vec3 p = Targeting.floor(level, center.add(Math.cos(a) * r, 1, Math.sin(a) * r), 4);
                new Spike(level, p, 2.4f + level.getRandom().nextFloat(), 10).start();
            }
            new Spike(level, center, 3.6f, 12).start();
            new Debris(level, center, 10, 0.45f, 0.45).start();
            Burst.spawn(level, center.add(0, 0.3, 0), EARTH, radius, Frame.facing(new Vec3(0, 1, 0)));
            Particles.sphere(level, EARTH.spark, center.add(0, 0.5, 0), 40, 0.5 * EARTH.sparkSpeed);
            Targeting.sound(level, center, SoundEvents.GENERIC_EXPLODE.value(), 2.6f, 0.5f);
            Targeting.sound(level, center, SoundEvents.WARDEN_SONIC_BOOM, 1.2f, 0.6f);
        }

        @Override
        protected void pose(float open) {
            float shake = age <= TICKS ? 0.08f : 0;
            var r = level.getRandom();
            float d = radius * 2.1f * open;
            Vec3 jitter = new Vec3((r.nextFloat() - 0.5f) * shake, 0, (r.nextFloat() - 0.5f) * shake);
            circle.pose(offset(center.add(jitter).add(0, 0.05, 0)), FLAT.orientation(), age * 0.02f, d, d, 1);
            figure.pose(offset(center.subtract(jitter).add(0, 0.08, 0)), FLAT.orientation(), -age * 0.04f, d * 0.6f, d * 0.6f, 1);
            decal(scar, d * 0.7f, 0, 0.03, open);
        }
    }
}
