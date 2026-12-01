package kim.biryeong.minigame.magic.fx;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

/**
 * The look of a school of magic. Colours follow one rule: a near-white core, a saturated middle and a
 * dark edge, so a spell reads by brightness before it reads by hue.
 *
 * <p>Every spark is a particle the client draws at full brightness. Particles that take the world's
 * light (dust, snowflakes, smoke) turn into dark blotches next to the sprites at night. Sparks belong
 * where a spell lands: a particle two blocks from the caster's eyes is a blob that covers the circle.
 */
public enum SpellElement {
    FIRE("fire", 0xFFF1D0, 0xFF6A1A, 0x5A1E0A, ParticleTypes.SMALL_FLAME, 1),
    FROST("frost", 0xF4FEFF, 0x6FDCFF, 0x1C4A6E, ParticleTypes.ELECTRIC_SPARK, SpellElement.ELECTRIC_SPARK_SPEED),
    STORM("storm", 0xFFFFFF, 0x9DB4FF, 0x3A2FD0, ParticleTypes.ELECTRIC_SPARK, SpellElement.ELECTRIC_SPARK_SPEED),
    VOID("void", 0xF3D9FF, 0xC04CFF, 0x14061F, ParticleTypes.REVERSE_PORTAL, 1),
    LIGHT("light", 0xFFFFFF, 0xFFE08A, 0x8A6A1C, ParticleTypes.ELECTRIC_SPARK, SpellElement.ELECTRIC_SPARK_SPEED),
    /** Wax-on glow sparks: amber and full bright, which suits stone better than any flame. */
    EARTH("earth", 0xFFF0D6, 0xD89A4A, 0x3A2410, ParticleTypes.WAX_ON, SpellElement.WAX_SPEED);

    /** The client quarters the velocity it is sent for an electric spark. */
    public static final float ELECTRIC_SPARK_SPEED = 4;
    /** The client scales the velocity it is sent for a wax particle by 0.01 (0.02 upwards). */
    public static final float WAX_SPEED = 100;


    private final String id;
    public final int core;
    public final int mid;
    public final int edge;
    /** A particle that keeps the velocity it is given, for sparks with a direction. */
    public final ParticleOptions spark;
    /** Multiply a wanted speed by this before sending it with {@link #spark}. */
    public final float sparkSpeed;

    SpellElement(String id, int core, int mid, int edge, ParticleOptions spark, float sparkSpeed) {
        this.id = id;
        this.core = core;
        this.mid = mid;
        this.edge = edge;
        this.spark = spark;
        this.sparkSpeed = sparkSpeed;
    }

    public String id() {
        return id;
    }

    public String circleSprite(String part) {
        return "circle_" + id + "_" + part;
    }
}
