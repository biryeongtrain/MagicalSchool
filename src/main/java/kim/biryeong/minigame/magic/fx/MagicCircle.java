package kim.biryeong.minigame.magic.fx;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.minigame.magic.fx.CircleTimeline.Layer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The circle that forms in front of a caster during a cast.
 *
 * <p>It is three sprites at different depths (rune ring, figure, emblem), so it has parallax when the
 * caster turns. It follows the caster's aim with a short delay, which hides the 50 ms steps of a server
 * that only knows where the player looked last tick.
 *
 * <p>The cast drives it: {@link #setProgress} while charging, then exactly one of {@link #release},
 * {@link #fizzle} or {@link #abandon}.
 */
public final class MagicCircle extends SpriteScene {
    /** Distance from the caster's eyes to the rune ring. */
    public static final double DISTANCE = 1.9;
    private static final double FIGURE_DEPTH = 0.10;
    private static final double EMBLEM_DEPTH = 0.22;
    private static final float EMBLEM_SIZE = 0.26f;
    /** Ticks one gathering ring takes to close in on the emblem during the wind-up. */
    private static final int GATHER_TICKS = 5;
    private static final String[] GATHER = {"ring_fade2", "ring_fade2", "ring_fade1", "ring_fade1", "ring"};
    /** Share of the remaining turn the circle makes each tick while following the caster's aim. */
    private static final double FOLLOW = 0.6;

    private enum Phase { FORMING, HOLDING, RELEASED, FIZZLED }

    /** How an element's circle moves; the shapes differ per element and so does the motion. */
    private record Motion(float ringSpin, float figureSpin, float jitter, float flicker, float breath, int stepTicks) {
        static Motion of(SpellElement element) {
            return switch (element) {
                case FIRE -> new Motion(1.4f, -2.6f, 0, 0.10f, 0.03f, 0);     // restless, flickering
                case FROST -> new Motion(15f, -30f, 0, 0, 0, 5);              // turns in steps and locks, like a crystal
                case STORM -> new Motion(3.0f, -5.0f, 5f, 0.22f, 0, 0);       // fast, twitching
                case VOID -> new Motion(-0.9f, 1.8f, 0, 0, 0.06f, 0);         // slow, turning the other way, breathing
                case LIGHT -> new Motion(0.8f, -0.8f, 0, 0, 0.02f, 0);        // calm and even
                case EARTH -> new Motion(0.5f, -0.9f, 0.6f, 0, 0, 0);         // slow and grinding
            };
        }
    }

    private record Anchor(Vec3 center, Vec3 normal) {}

    private final LivingEntity caster;
    private final SpellElement element;
    private final float size;
    private final Motion motion;
    private final RandomSource random;
    private final SpriteLayer ring;
    private final SpriteLayer figure;
    private final SpriteLayer emblem;
    private final SpriteLayer glow;
    private final SpriteLayer shockwave;
    private final SpriteLayer flare;
    private final SpriteLayer gather;
    private final SpriteLayer[] tracers = new SpriteLayer[2];
    /** Rings around the circle of tier 3 and 4 spells, from Kenney's particle pack; they turn against each other. */
    private static final String[] HALOS = {"halo_nodes8", "halo_nodes5"};
    private static final float[] HALO_SIZE = {1.75f, 2.15f};
    private static final float[] HALO_SPIN = {0.9f, -0.6f};
    private final SpriteLayer[] halos;
    private final float[] haloAngles;
    /** Blocks between the caster and the near edge of a ground circle. */
    private static final double GROUND_AHEAD = 1.8;
    /** Lies on the ground in front of the caster instead of standing in the air before their eyes. */
    private final boolean ground;
    private final @Nullable Anchor anchor;
    /** The shockwave breaks up into dots over its last ticks. */
    private static final String[] WAVE = {"ring", "ring", "ring", "ring_fade1", "ring_fade1", "ring_fade2"};

    private Phase phase = Phase.FORMING;
    private float progress;
    private int phaseTicks;
    private int burstTicks = -1;
    private int windupTicks;
    private Vec3 normal;
    private Vec3 center;
    private Frame frame;
    private float ringAngle;
    private float figureAngle;
    private Layer ringAtBreak = Layer.HIDDEN;
    private Layer figureAtBreak = Layer.HIDDEN;
    private Layer emblemAtBreak = Layer.HIDDEN;

    private MagicCircle(ServerLevel level, LivingEntity caster, SpellElement element, float size, String emblemSprite,
                        int haloCount, boolean ground, @Nullable Anchor anchor) {
        super(level, anchor != null ? anchor.center() : ground ? caster.position() : caster.getEyePosition(),
                player -> anchor == null || PolymerResourcePackUtils.hasMainPack(player.connection));
        this.ground = ground;
        this.anchor = anchor;
        this.caster = caster;
        this.element = element;
        this.size = size;
        this.motion = anchor != null && element == SpellElement.FROST
                ? new Motion(1.5f, -2.1f, 0, 0, 0.025f, 0) : Motion.of(element);
        this.random = RandomSource.create();
        this.ring = plane(element.circleSprite("outer"), 0xFFFFFF, SMOOTH);
        this.figure = plane(element.circleSprite("inner"), 0xFFFFFF, SMOOTH);
        this.emblem = plane(emblemSprite, 0xFFFFFF, SMOOTH);
        this.halos = new SpriteLayer[Math.min(haloCount, HALOS.length)];
        this.haloAngles = new float[halos.length];
        for (int i = 0; i < halos.length; i++) {
            halos[i] = plane(HALOS[i], element.mid, SMOOTH);
        }
        this.glow = camera("glow", element.mid, SMOOTH);
        this.shockwave = plane("ring", element.core, 1);
        this.flare = camera("flare", element.core, 1);
        this.gather = plane("ring", element.mid, 1);
        for (int i = 0; i < tracers.length; i++) {
            tracers[i] = camera("flare", element.core, SMOOTH);
        }
        this.normal = anchor != null ? anchor.normal() : ground ? new Vec3(0, 1, 0) : caster.getViewVector(1);
        this.ringAngle = random.nextFloat() * Mth.TWO_PI;
        this.figureAngle = random.nextFloat() * Mth.TWO_PI;
        place();
    }

    /**
     * Starts a circle of {@code size} blocks across in front of {@code caster}, or flat on the ground ahead
     * when {@code ground} is set.
     *
     * @param emblemSprite the spell's own centre picture
     * @param haloCount    0..2 extra rings, for more powerful spells
     */
    public static MagicCircle open(ServerLevel level, LivingEntity caster, SpellElement element, float size,
                                   String emblemSprite, int haloCount, boolean ground) {
        var circle = new MagicCircle(level, caster, element, size, emblemSprite, haloCount, ground, null);
        circle.start();
        return circle;
    }

    /** Uses the spell's locked position and direction while keeping the usual layered cast timeline. */
    public static MagicCircle fixed(ServerLevel level, LivingEntity caster, SpellElement element, float size,
                                    String emblemSprite, int haloCount, Vec3 center, Vec3 normal) {
        var circle = new MagicCircle(level, caster, element, size, emblemSprite, haloCount, false,
                new Anchor(center, normal.normalize()));
        circle.start();
        return circle;
    }

    /** Cast progress 0..1. The circle is complete at 1. */
    public void setProgress(float progress) {
        if (phase == Phase.FORMING) {
            this.progress = Ease.clamp01(progress);
        }
    }

    /**
     * The spell leaves the circle: flash, shockwave, and the circle is thrown apart.
     *
     * @param keepOpen true for a channelled spell; the circle stays until {@link #close()}
     */
    public void release(boolean keepOpen) {
        if (phase != Phase.FORMING) {
            return;
        }
        progress = 1;
        burstTicks = 0;
        enter(keepOpen ? Phase.HOLDING : Phase.RELEASED);
    }

    /** Ends a circle that was kept open by {@link #release}. */
    public void close() {
        if (phase == Phase.HOLDING) {
            enter(Phase.RELEASED);
        }
    }

    /** The cast was cancelled or interrupted: the circle breaks apart without firing. */
    public void fizzle() {
        if (phase == Phase.RELEASED || phase == Phase.FIZZLED) {
            return;
        }
        ringAtBreak = CircleTimeline.ring(progress);
        figureAtBreak = CircleTimeline.figure(progress);
        emblemAtBreak = CircleTimeline.emblem(progress);
        enter(Phase.FIZZLED);
        Particles.burst(level, ParticleTypes.SMOKE, center, 6, size * 0.2, 0.02);
    }

    /** The cast ended without telling the circle how. Removes it at once. */
    public void abandon() {
        if (phase == Phase.FORMING || phase == Phase.HOLDING) {
            discard();
        }
    }

    public boolean isOpen() {
        return phase == Phase.FORMING || phase == Phase.HOLDING;
    }

    /** Centre of the rune ring. */
    public Vec3 center() {
        return center;
    }

    /** The point spells leave from: the emblem, in front of the ring. */
    public Vec3 muzzle() {
        return center.add(normal.scale(EMBLEM_DEPTH));
    }

    public Frame frame() {
        return frame;
    }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
        hideForming();
    }

    @Override
    protected boolean update() {
        boolean casterGone = caster.isRemoved() || !caster.isAlive() || caster.level() != level;
        if (casterGone && isOpen()) {
            fizzle();
        }
        if (!casterGone && phase != Phase.FIZZLED) {
            follow();
        }
        if (age > 0) {
            phaseTicks++;
            spin();
        }
        return switch (phase) {
            case FORMING -> forming();
            case HOLDING -> holding();
            case RELEASED -> released();
            case FIZZLED -> fizzled();
        };
    }

    private void follow() {
        if (anchor != null) {
            return;
        }
        if (ground) {
            place();
            return;
        }
        Vec3 look = caster.getViewVector(1);
        Vec3 blended = normal.lerp(look, FOLLOW);
        normal = blended.lengthSqr() < 1.0e-6 ? look : blended.normalize();
        place();
    }

    private void place() {
        if (anchor != null) {
            center = anchor.center();
            frame = Frame.facing(normal);
            return;
        }
        if (ground) {
            // On the ground ahead, far enough that the whole circle sits in a first-person view looking ahead.
            Vec3 ahead = Vec3.directionFromRotation(0, caster.getYRot()).scale(GROUND_AHEAD + size * 0.5);
            Vec3 above = caster.position().add(ahead).add(0, 1.2, 0);
            BlockHitResult floor = level.clip(new ClipContext(above, above.subtract(0, 4, 0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, caster));
            Vec3 at = floor.getType() == HitResult.Type.MISS ? caster.position().add(ahead) : floor.getLocation();
            center = at.add(0, 0.06, 0);
            frame = Frame.facing(normal);
            return;
        }
        Vec3 eye = caster.getEyePosition();
        // Keep the circle out of a wall the caster is facing.
        Vec3 reach = eye.add(normal.scale(DISTANCE + 0.4));
        HitResult wall = level.clip(new ClipContext(eye, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double distance = wall.getType() == HitResult.Type.MISS
                ? DISTANCE
                : Mth.clamp(wall.getLocation().distanceTo(eye) - 0.4, 0.6, DISTANCE);
        center = eye.add(normal.scale(distance));
        frame = Frame.facing(normal);
    }

    private void spin() {
        float charge = phase == Phase.FORMING ? CircleTimeline.windup(progress) : 1;
        float ringRate = motion.ringSpin * (1 + 5 * CircleTimeline.ringUnrest(progress) + 3 * charge);
        float figureRate = motion.figureSpin * (1 + 5 * CircleTimeline.figureUnrest(progress) + 3 * charge);
        if (motion.stepTicks > 0) {
            // Stepped motion: turn one notch, then hold still.
            boolean notch = age % Math.max(2, Math.round(motion.stepTicks * (1 - 0.5f * charge))) == 0;
            ringRate = notch ? motion.ringSpin : 0;
            figureRate = notch ? motion.figureSpin : 0;
        }
        ringAngle += (ringRate + jitter()) * Mth.DEG_TO_RAD;
        for (int i = 0; i < halos.length; i++) {
            haloAngles[i] += HALO_SPIN[i] * (1 + 4 * charge) * Mth.DEG_TO_RAD;
        }
        figureAngle += (figureRate + jitter()) * Mth.DEG_TO_RAD;
    }

    private float jitter() {
        return motion.jitter == 0 ? 0 : (random.nextFloat() - 0.5f) * 2 * motion.jitter;
    }

    private boolean forming() {
        float charge = CircleTimeline.windup(progress);
        pose(CircleTimeline.ring(progress), CircleTimeline.figure(progress), CircleTimeline.emblem(progress), 0.25f + 0.55f * charge);
        hideBurst();
        trace();
        gather(charge);
        return true;
    }

    /** Two points of light run around the circumference while the rune ring fades in, as if drawing it. */
    private void trace() {
        boolean tracing = CircleTimeline.tracing(progress);
        double radius = size * 0.5 * CircleTimeline.ring(progress).size() * 0.93;
        double head = age * 0.5;
        for (int i = 0; i < tracers.length; i++) {
            double a = head + Math.PI * i;
            Vec3 p = frame.point(center, Math.cos(a) * radius, Math.sin(a) * radius, 0);
            tracers[i].pose(offset(p), age * 0.6f, size * 0.2f, 0.04f, tracing ? 1 : 0);
        }
    }

    /** During the wind-up, rings of light close in on the emblem one after another. */
    private void gather(float charge) {
        if (charge <= 0) {
            gather.hide();
            return;
        }
        int step = windupTicks++ % GATHER_TICKS;
        if (step == 0) {
            gather.snap();
        }
        float diameter = size * Ease.lerp(1.1f, 0.3f, step / (float) (GATHER_TICKS - 1));
        gather.show(Sprite.get(GATHER[step]));
        gather.pose(offset(muzzle().add(normal.scale(0.03))), frame.orientation(), 0, diameter, diameter, 1);
    }

    private boolean holding() {
        float beat = 0.5f + 0.5f * Mth.sin(phaseTicks * 0.9f);
        pose(new Layer(1 + 0.03f * beat, 1), new Layer(1, 1), new Layer(1.2f + 0.15f * beat, 1), 0.8f);
        burst();
        return true;
    }

    private boolean released() {
        if (phaseTicks >= CircleTimeline.RELEASE_TICKS) {
            return false;
        }
        pose(CircleTimeline.releasedRing(phaseTicks), CircleTimeline.releasedFigure(phaseTicks),
                CircleTimeline.releasedEmblem(phaseTicks), 0.8f * (1 - (float) phaseTicks / CircleTimeline.RELEASE_TICKS));
        burst();
        return true;
    }

    private boolean fizzled() {
        if (phaseTicks >= CircleTimeline.FIZZLE_TICKS) {
            return false;
        }
        pose(CircleTimeline.fizzled(ringAtBreak, phaseTicks, 0.25f), CircleTimeline.fizzled(figureAtBreak, phaseTicks, -0.3f),
                CircleTimeline.fizzled(emblemAtBreak, phaseTicks, -0.6f), 0);
        hideBurst();
        return true;
    }

    /** The muzzle flash and shockwave, which start at the release whatever the circle does afterwards. */
    private void burst() {
        if (burstTicks < 0) {
            hideBurst();
            return;
        }
        Layer wave = CircleTimeline.shockwave(burstTicks);
        shockwave.show(Sprite.get(WAVE[Math.min(burstTicks, WAVE.length - 1)]));
        shockwave.pose(offset(muzzle()), frame.orientation(), 0, size * wave.size(), size * wave.size(), wave.alpha() > 0 ? 1 : 0);
        float flash = burstTicks < 3 ? 1 : 0;
        // Small enough that the caster, who looks straight into it, still sees the spell leave.
        flare.pose(offset(muzzle()), ringAngle, size * (0.75f - 0.2f * burstTicks), 0.12f, flash);
        burstTicks = wave.alpha() > 0 ? burstTicks + 1 : -1;
    }

    private void hideBurst() {
        shockwave.hide();
        flare.hide();
    }

    private void hideForming() {
        gather.hide();
        for (SpriteLayer tracer : tracers) {
            tracer.hide();
        }
    }

    /** @param glow 0..1, how strongly the emblem is lit from behind */
    private void pose(Layer ringLayer, Layer figureLayer, Layer emblemLayer, float glow) {
        float flicker = motion.flicker == 0 ? 1 : 1 - motion.flicker * random.nextFloat();
        float breath = 1 + motion.breath * Mth.sin(age * 0.25f);
        ring.pose(offset(center), frame.orientation(), ringAngle, size * ringLayer.size() * breath, size * ringLayer.size() * breath,
                ringLayer.alpha() * flicker);
        figure.pose(offset(center.add(normal.scale(FIGURE_DEPTH))), frame.orientation(), figureAngle,
                size * figureLayer.size(), size * figureLayer.size(), figureLayer.alpha() * flicker);
        for (int i = 0; i < halos.length; i++) {
            // The halos arrive with the rune ring, each a little later, and sit just behind it.
            float d = size * HALO_SIZE[i] * ringLayer.size() * (1 + 0.04f * (1 - ringLayer.alpha()) * (i + 1)) * breath;
            halos[i].pose(offset(center.subtract(normal.scale(0.05 * (i + 1)))), frame.orientation(), haloAngles[i], d, d,
                    ringLayer.alpha() * (i == 0 ? 1 : Ease.clamp01(ringLayer.alpha() * 1.4f - 0.4f)));
        }
        float emblemSize = size * EMBLEM_SIZE * emblemLayer.size();
        emblem.pose(offset(muzzle()), frame.orientation(), 0, emblemSize, emblemSize, emblemLayer.alpha());
        // A soft light behind the emblem that grows with the charge; gone once the emblem is.
        boolean lit = emblemLayer.alpha() >= SpriteLayer.MIN_ALPHA && glow > 0;
        this.glow.pose(offset(muzzle()), 0, size * (0.3f + 0.3f * glow) * Math.max(emblemLayer.size(), 0.01f), -0.05f, lit ? 1 : 0);
    }
}
