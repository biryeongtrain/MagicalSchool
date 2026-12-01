package kim.biryeong.minigame.magic.spell.frost;

import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Glacies: three fast ice lances fired one after another from points on the circle. Each hit chills. */
public final class FrostLance extends SpriteScene {
    private static final SpellElement ELEMENT = SpellElement.FROST;
    public static final double RANGE = 44;
    private static final double SPEED = 2.0;
    private static final float DAMAGE = 5;
    private static final float LENGTH = 2.0f;
    private static final float WIDTH = 0.45f;

    private final LivingEntity caster;
    private final Vec3 velocity;
    private final Frame frame;
    private final Frame crossFrame;
    private final SpriteLayer blade;
    private final SpriteLayer crossBlade;
    private final SpriteLayer glint;
    private Vec3 position;

    private FrostLance(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        super(level, from);
        this.caster = caster;
        this.position = from;
        this.velocity = direction.normalize().scale(SPEED);
        this.frame = Frame.along(direction);
        this.crossFrame = frame.turned(Math.PI / 2);
        this.blade = plane("shard", 0xFFFFFF, 1);
        this.crossBlade = plane("shard", 0xFFFFFF, 1);
        this.glint = camera("flare", ELEMENT.core, 1);
    }

    /** Fires the volley: one lance now and two more at three-tick intervals. */
    public static void volley(ServerLevel level, LivingEntity caster, MagicCircle circle) {
        FxRuntime.add(new Volley(level, caster, circle));
    }

    private static void launch(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 direction) {
        new FrostLance(level, caster, from, direction).start();
        Targeting.sound(level, from, SoundEvents.GLASS_BREAK, 0.7f, 1.7f);
        Targeting.sound(level, from, SoundEvents.TRIDENT_THROW.value(), 1.0f, 1.4f);
    }

    @Override
    protected boolean update() {
        if (age > 0 && !fly()) {
            return false;
        }
        // The lance stretches out of the circle over its first two ticks.
        float grow = Ease.outCubic((age + 1) / 3f);
        Vec3 middle = offset(position.subtract(velocity.normalize().scale(LENGTH * 0.5 * grow)));
        blade.pose(middle, frame.orientation(), 0, WIDTH, LENGTH * grow, 1);
        crossBlade.pose(middle, crossFrame.orientation(), 0, WIDTH, LENGTH * grow, 1);
        glint.pose(offset(position), age * 0.7f, 0.8f, 0.05f, 1);
        return true;
    }

    private boolean fly() {
        if (age * SPEED > RANGE) {
            return false;
        }
        Vec3 next = position.add(velocity);
        HitResult hit = age == 1 ? Targeting.launchSweep(level, caster, position, next, 0.25)
                : Targeting.sweep(level, caster, position, next, 0.25);
        if (hit.getType() != HitResult.Type.MISS) {
            shatter(hit);
            return false;
        }
        if (age > 1) {
            Particles.line(level, ELEMENT.spark, position, next, 1.0, 0.03);
        }
        position = next;
        return true;
    }

    private void shatter(HitResult hit) {
        Vec3 at = hit.getLocation();
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity struck) {
            Targeting.damage(level, caster, struck, DAMAGE, true, School.FROST);
            // Each lance adds a stack of chill; the fifth stack freezes.
            Statuses.chill(caster, struck, 1);
        }
        Vec3 surface = Targeting.surfaceNormal(hit);
        new Shatter(level, at, surface != null ? surface : velocity.normalize().scale(-1)).start();
        Particles.sphere(level, ELEMENT.spark, at, 14, 0.2 * ELEMENT.sparkSpeed);
        Particles.sphere(level, ParticleTypes.SNOWFLAKE, at, 8, 0.12);
        Particles.burst(level, ParticleTypes.ITEM_SNOWBALL, at, 6, 0.15, 0);
        Targeting.sound(level, at, SoundEvents.GLASS_BREAK, 1.0f, 1.25f);
        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.8f);
    }

    /** Launches the lances; the caster may turn between shots. */
    private static final class Volley implements FxRuntime.Fx {
        private static final int SHOTS = 3;
        private static final int INTERVAL = 3;

        private final ServerLevel level;
        private final LivingEntity caster;
        private final MagicCircle circle;
        private int ticks;

        Volley(ServerLevel level, LivingEntity caster, MagicCircle circle) {
            this.level = level;
            this.caster = caster;
            this.circle = circle;
        }

        @Override
        public boolean tick() {
            int shot = ticks / INTERVAL;
            if (ticks % INTERVAL == 0) {
                if (!caster.isAlive() || caster.isRemoved() || caster.level() != level) {
                    return false;
                }
                // Each lance leaves from a different corner of the figure and they meet at the aim point.
                double angle = Math.PI / 2 + shot * Mth.TWO_PI / SHOTS;
                Vec3 from = circle.frame().point(circle.muzzle(), Math.cos(angle) * 0.32, Math.sin(angle) * 0.32, 0);
                Vec3 aim = Targeting.aimPoint(level, caster, RANGE);
                launch(level, caster, from, aim.subtract(from));
            }
            ticks++;
            return ticks <= (SHOTS - 1) * INTERVAL;
        }

        @Override
        public void discard() {
        }
    }

    /**
     * Ice breaks differently from fire: the shards jump outwards in two ticks, then hang still before
     * they melt away. The stop is what makes it read as something hard.
     */
    public static final class Shatter extends SpriteScene {
        private static final int SHARDS = 7;
        private static final int TICKS = 14;

        private final List<SpriteLayer> shards = new ArrayList<>();
        private final List<Frame> frames = new ArrayList<>();
        private final SpriteLayer flash;

        public Shatter(ServerLevel level, Vec3 at, Vec3 outward) {
            super(level, at);
            Frame base = Frame.facing(outward);
            for (int i = 0; i < SHARDS; i++) {
                // A crown of shards leaning away from the surface.
                double around = Mth.TWO_PI * i / SHARDS + level.getRandom().nextDouble() * 0.5;
                double lean = 0.35 + level.getRandom().nextDouble() * 0.45;
                Vec3 direction = base.normal().scale(lean)
                        .add(base.right().scale(Math.cos(around)))
                        .add(base.up().scale(Math.sin(around)));
                frames.add(Frame.along(direction));
                shards.add(plane("shard", 0xFFFFFF, 1));
            }
            this.flash = camera("flare", ELEMENT.core, 1);
        }

        @Override
        protected boolean update() {
            if (age >= TICKS) {
                return false;
            }
            float out = Ease.outExpo(age / 3f);
            float melt = 1 - Ease.inQuad(Ease.window(age, 8, TICKS));
            for (int i = 0; i < SHARDS; i++) {
                Frame frame = frames.get(i);
                float length = (0.55f + 0.12f * (i % 3)) * out;
                Vec3 middle = frame.up().scale(0.15 + length * 0.5);
                shards.get(i).pose(middle, frame.orientation(), 0, 0.2f * melt, length * melt, 1);
            }
            flash.pose(Vec3.ZERO, 0, 1.8f - age * 0.45f, 0.2f, age < 3 ? 1 : 0);
            return true;
        }
    }
}
