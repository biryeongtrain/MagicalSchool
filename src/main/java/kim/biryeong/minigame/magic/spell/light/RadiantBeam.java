package kim.biryeong.minigame.magic.spell.light;

import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Targeting;

import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lux: a beam of light held for a second. It burns targets and heals allies standing in it. It leaves the circle at a right angle, so it sweeps as the
 * circle follows the caster's aim, and it passes through every target on its way to the first wall.
 */
public final class RadiantBeam extends SpriteScene {
    private static final SpellElement ELEMENT = SpellElement.LIGHT;
    public static final double RANGE = 30;
    /** Damage is dealt on every fourth tick, and the beam swells on the same ticks. */
    public static final int HIT_INTERVAL = 4;
    private static final float DAMAGE = 3;
    public static final float HEAL = 2;
    private static final double HIT_RADIUS = 0.6;
    private static final int FADE_TICKS = 4;

    private final LivingEntity caster;
    private final MagicCircle circle;
    private final SpriteLayer core;
    private final SpriteLayer coreCross;
    private final SpriteLayer sheath;
    private final SpriteLayer sheathCross;
    private final SpriteLayer muzzleFlare;
    private final SpriteLayer muzzleCore;
    private final SpriteLayer impactFlare;
    private final SpriteLayer impactGlow;
    private int fading = -1;
    private Vec3 from;
    private Vec3 to;

    private RadiantBeam(ServerLevel level, LivingEntity caster, MagicCircle circle) {
        super(level, circle.muzzle());
        this.caster = caster;
        this.circle = circle;
        this.core = plane("beam", 0xFFFFFF, SMOOTH);
        this.coreCross = plane("beam", 0xFFFFFF, SMOOTH);
        this.sheath = plane("beam", ELEMENT.mid, SMOOTH);
        this.sheathCross = plane("beam", ELEMENT.mid, SMOOTH);
        this.muzzleFlare = camera("flare", ELEMENT.core, SMOOTH);
        this.muzzleCore = camera("orb", ELEMENT.core, SMOOTH);
        this.impactFlare = camera("flare", ELEMENT.core, SMOOTH);
        this.impactGlow = camera("glow", ELEMENT.mid, SMOOTH);
        aim();
    }

    public static RadiantBeam fire(ServerLevel level, LivingEntity caster, MagicCircle circle) {
        var beam = new RadiantBeam(level, caster, circle);
        beam.start();
        Vec3 at = circle.muzzle();
        Targeting.sound(level, at, SoundEvents.BEACON_POWER_SELECT, 1.4f, 1.5f);
        Targeting.sound(level, at, SoundEvents.FIREWORK_ROCKET_BLAST, 1.0f, 0.6f);
        return beam;
    }

    /** The channel ended: the beam thins out and disappears. */
    public void stop() {
        if (fading < 0) {
            fading = 0;
            Targeting.sound(level, from, SoundEvents.BEACON_DEACTIVATE, 1.0f, 1.6f);
        }
    }

    @Override
    protected boolean update() {
        if (fading >= 0 && ++fading > FADE_TICKS) {
            return false;
        }
        if (fading < 0) {
            if (circle.isDiscarded() || !caster.isAlive() || caster.isRemoved()) {
                return false;
            }
            aim();
            if (age > 0) {
                burn();
            }
        }
        pose();
        return true;
    }

    private void aim() {
        Frame circleFrame = circle.frame();
        from = circle.muzzle();
        Vec3 reach = from.add(circleFrame.normal().scale(RANGE));
        HitResult wall = level.clip(new ClipContext(from, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        to = wall.getType() == HitResult.Type.MISS ? reach : wall.getLocation();
    }

    private void burn() {
        if (age % HIT_INTERVAL == 1) {
            for (LivingEntity struck : Targeting.alongSegment(level, caster, from, to, HIT_RADIUS)) {
                Targeting.damage(level, caster, struck, DAMAGE, true, School.LIGHT);
                Targeting.push(struck, to.subtract(from).normalize().scale(0.12));
                Particles.sphere(level, ELEMENT.spark, Targeting.center(struck), 8, 0.2 * ELEMENT.sparkSpeed);
            }
            for (LivingEntity ally : Targeting.alliesAlongSegment(level, caster, from, to, HIT_RADIUS)) {
                Targeting.lightHeal(caster, ally, HEAL);
                Particles.burst(level, net.minecraft.core.particles.ParticleTypes.END_ROD, Targeting.center(ally), 4, 0.3, 0.04);
            }
        }
        Particles.sphere(level, ELEMENT.spark, to, 4, 0.25 * ELEMENT.sparkSpeed);
        if (age % 8 == 1) {
            Targeting.sound(level, from, SoundEvents.BEACON_AMBIENT, 1.6f, 2.0f);
        }
    }

    private void pose() {
        float open = fading < 0 ? Ease.backOut((age + 1) / 3f) : 1 - Ease.inQuad((float) fading / FADE_TICKS);
        // Swell on the ticks that deal damage, so the hits can be seen in the beam itself.
        float swell = 1 + 0.25f * Math.max(0, Mth.cos((age % HIT_INTERVAL - 1) * Mth.HALF_PI));
        float width = open * swell;
        Vec3 axis = to.subtract(from);
        float length = (float) axis.length();
        Vec3 middle = offset(from.lerp(to, 0.5));
        Frame frame = Frame.along(axis);
        core.pose(middle, frame.orientation(), 0, 0.42f * width, length, 1);
        coreCross.pose(middle, frame.turned(Math.PI / 2).orientation(), 0, 0.42f * width, length, 1);
        // The coloured sheath is turned 45 degrees so it never lies in the same plane as the core.
        sheath.pose(middle, frame.turned(Math.PI / 4).orientation(), 0, 1.1f * width, length, 1);
        sheathCross.pose(middle, frame.turned(3 * Math.PI / 4).orientation(), 0, 1.1f * width, length, 1);
        // The beam's planes all contain its axis, so the caster sees them edge-on. These two sprites
        // are what the beam looks like from behind: a bright disc with a small star around it.
        muzzleFlare.pose(offset(from), age * 0.35f, 1.1f * width, 0.3f, 1);
        muzzleCore.pose(offset(from), 0, 0.5f * width, 0.36f, 1);
        impactGlow.pose(offset(to), 0, 2.4f * width, 0.2f, 1);
        impactFlare.pose(offset(to), -age * 0.5f, 2.2f * width, 0.35f, 1);
    }
}
