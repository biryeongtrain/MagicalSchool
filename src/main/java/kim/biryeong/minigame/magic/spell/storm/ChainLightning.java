package kim.biryeong.minigame.magic.spell.storm;

import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Targeting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fulgur: an instant bolt to whatever the caster is looking at, which then jumps to nearby targets.
 * Each jump lands one tick after the last, so the eye can follow the chain.
 */
public final class ChainLightning implements FxRuntime.Fx {
    private static final SpellElement ELEMENT = SpellElement.STORM;
    public static final double RANGE = 26;
    private static final double JUMP_RANGE = 7;
    private static final float[] DAMAGE = {7, 5, 4, 3};

    private record Link(Vec3 from, Vec3 to, @Nullable LivingEntity target) {
    }

    private final ServerLevel level;
    private final LivingEntity caster;
    private final List<Link> links;
    private int next;

    private ChainLightning(ServerLevel level, LivingEntity caster, List<Link> links) {
        this.level = level;
        this.caster = caster;
        this.links = links;
    }

    public static void strike(ServerLevel level, LivingEntity caster, Vec3 from) {
        FxRuntime.add(new ChainLightning(level, caster, plan(level, caster, from)));
        Targeting.sound(level, from, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.9f, 1.5f);
        Targeting.sound(level, from, SoundEvents.TRIDENT_THUNDER.value(), 0.5f, 1.8f);
    }

    /** Decides the whole chain at the moment of the cast; the bolts only replay it. */
    private static List<Link> plan(ServerLevel level, LivingEntity caster, Vec3 from) {
        List<Link> links = new ArrayList<>();
        Vec3 aim = Targeting.aimPoint(level, caster, RANGE);
        Vec3 direction = aim.subtract(from).normalize();
        HitResult hit = Targeting.launchSweep(level, caster, from, from.add(direction.scale(RANGE)), 0.4);
        if (!(hit instanceof EntityHitResult entityHit) || !(entityHit.getEntity() instanceof LivingEntity first)) {
            links.add(new Link(from, hit.getType() == HitResult.Type.MISS ? from.add(direction.scale(RANGE)) : hit.getLocation(), null));
            return links;
        }
        List<LivingEntity> struck = new ArrayList<>();
        struck.add(first);
        links.add(new Link(from, Targeting.center(first), first));
        while (struck.size() < DAMAGE.length) {
            Vec3 last = Targeting.center(struck.getLast());
            LivingEntity jump = Targeting.inSphere(level, caster, last, JUMP_RANGE).stream()
                    .filter(e -> !struck.contains(e) && Targeting.lineOfSight(level, caster, last, Targeting.center(e)))
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(last)))
                    .orElse(null);
            if (jump == null) {
                break;
            }
            struck.add(jump);
            links.add(new Link(last, Targeting.center(jump), jump));
        }
        return links;
    }

    @Override
    public boolean tick() {
        Link link = links.get(next);
        new Arc(level, link.from, link.to).start();
        Particles.line(level, ParticleTypes.ELECTRIC_SPARK, link.from, link.to, 0.8, 0.15);
        Particles.sphere(level, ParticleTypes.ELECTRIC_SPARK, link.to, 14, 0.3 * SpellElement.ELECTRIC_SPARK_SPEED);
        if (link.target != null && link.target.isAlive()) {
            // Damage lands on the tick its bolt appears.
            Targeting.damage(level, caster, link.target, DAMAGE[next], true, School.STORM);
            Targeting.push(link.target, link.to.subtract(link.from).normalize().scale(0.25));
        }
        if (next > 0) {
            Targeting.sound(level, link.to, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.5f, 1.8f + 0.1f * next);
        }
        next++;
        return next < links.size();
    }

    @Override
    public void discard() {
    }

    /**
     * One bolt. Lightning is drawn as straight jagged segments that exist for a few ticks, change shape
     * once and flicker out; nothing about it moves smoothly, so nothing is interpolated.
     */
    public static final class Arc extends SpriteScene {
        private static final String[] VARIANTS = {"bolt_a", "bolt_b", "bolt_c"};
        /** Width of the bolt per tick: it flickers by thinning, then dies. */
        private static final float[] FLICKER = {1, 1, 0.45f, 0.85f, 0.4f, 0.2f};
        private static final float WIDTH = 0.9f;

        private final Vec3 from;
        private final Vec3 to;
        private final int segments;
        private final RandomSource random;
        private final List<SpriteLayer> layers = new ArrayList<>();
        private final SpriteLayer strikeFlash;
        private Vec3[] path;

        public Arc(ServerLevel level, Vec3 from, Vec3 to) {
            super(level, from);
            this.from = from;
            this.to = to;
            this.random = level.getRandom();
            this.segments = Math.clamp((int) Math.ceil(from.distanceTo(to) / 1.6), 2, 6);
            for (int i = 0; i < segments * 2; i++) {
                layers.add(plane(VARIANTS[random.nextInt(VARIANTS.length)], 0xDCE4FF, 0));
            }
            this.strikeFlash = camera("flare", ELEMENT.core, 0);
        }

        @Override
        protected boolean update() {
            if (age >= FLICKER.length) {
                return false;
            }
            if (age == 0 || age == 2) {
                path = route();
            }
            float width = WIDTH * FLICKER[age];
            for (int i = 0; i < segments; i++) {
                Vec3 a = path[i];
                Vec3 b = path[i + 1];
                Vec3 middle = offset(a.lerp(b, 0.5));
                float length = (float) a.distanceTo(b) * 1.06f;
                Frame frame = Frame.along(b.subtract(a));
                layers.get(i * 2).pose(middle, frame.orientation(), 0, width, length, 1);
                layers.get(i * 2 + 1).pose(middle, frame.turned(Math.PI / 2).orientation(), 0, width, length, 1);
            }
            strikeFlash.pose(offset(to), age * 1.1f, 2.0f - age * 0.5f, 0.2f, age < 3 ? 1 : 0);
            return true;
        }

        /** The straight line broken into segments, with the joints pushed sideways. */
        private Vec3[] route() {
            Vec3[] points = new Vec3[segments + 1];
            Frame across = Frame.facing(to.subtract(from));
            double sway = Math.min(0.9, from.distanceTo(to) / segments * 0.35);
            for (int i = 0; i <= segments; i++) {
                Vec3 p = from.lerp(to, (double) i / segments);
                if (i > 0 && i < segments) {
                    p = across.point(p, (random.nextDouble() - 0.5) * 2 * sway, (random.nextDouble() - 0.5) * 2 * sway, 0);
                }
                points[i] = p;
            }
            return points;
        }
    }
}
