package kim.biryeong.minigame.magic.spell;

import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The moment something hits: a white flash for a tick or two, a ball of the element's colour that
 * reaches full size almost at once, and a shockwave ring that outlives both. Short and bright; the
 * smoke and sparks that linger are particles added by the spell.
 */
public final class Burst extends SpriteScene {
    private static final int TICKS = 9;
    /** The ball dissolves through thinner frames, one per tick. */
    private static final String[] RING = {"ring", "ring", "ring", "ring", "ring", "ring_fade1", "ring_fade1", "ring_fade2", "ring_fade2"};
    private static final String[] BALL = {"orb", "orb", "orb_fade1", "orb_fade1", "orb_fade2", "orb_fade3"};

    private final float radius;
    /** Only the shockwave: for a burst centred on the caster, whose camera would sit inside the flash and ball. */
    private final boolean ringOnly;
    private final Frame ringFrame;
    private final SpriteLayer flash;
    private final SpriteLayer ball;
    private final SpriteLayer heart;
    private final SpriteLayer ring;

    private Burst(ServerLevel level, Vec3 at, SpellElement element, float radius, Frame ringFrame, boolean ringOnly) {
        this(level, at, element.core, element.mid, radius, ringFrame, ringOnly);
    }

    private Burst(ServerLevel level, Vec3 at, int core, int mid, float radius, Frame ringFrame, boolean ringOnly) {
        super(level, at);
        this.radius = radius;
        this.ringOnly = ringOnly;
        this.ringFrame = ringFrame;
        this.flash = camera("flare", core, 1);
        this.ball = camera("orb", mid, 1);
        this.heart = camera("orb", core, 1);
        this.ring = plane("ring", core, 1);
    }

    /** A burst in explicit colours (enemy attacks use a hostile red instead of a school's colours). */
    public static void spawn(ServerLevel level, Vec3 at, int core, int mid, float radius, Frame ringPlane) {
        new Burst(level, at, core, mid, radius, ringPlane, false).start();
    }

    /**
     * @param radius    how far the effect reaches; the shockwave ends exactly at this distance
     * @param ringPlane the plane the shockwave spreads in
     */
    public static void spawn(ServerLevel level, Vec3 at, SpellElement element, float radius, Frame ringPlane) {
        new Burst(level, at, element, radius, ringPlane, false).start();
    }

    /**
     * Just the shockwave ring, for bursts around the caster. Camera-facing sprites a block or two from a
     * player's eyes fill their screen with magnified glyph tiles, so the flash and ball are left out.
     */
    public static void shockwave(ServerLevel level, Vec3 at, SpellElement element, float radius, Frame ringPlane) {
        new Burst(level, at, element, radius, ringPlane, true).start();
    }

    @Override
    protected boolean update() {
        if (age >= TICKS) {
            return false;
        }
        Vec3 here = Vec3.ZERO;
        float ringT = age / (float) (TICKS - 1);
        float diameter = radius * 2 * Ease.lerp(0.2f, 1, Ease.outExpo(ringT));
        ring.show(Sprite.get(RING[age]));
        ring.pose(here, ringFrame.orientation(), 0, diameter, diameter, 1);
        if (ringOnly) {
            flash.hide();
            ball.hide();
            heart.hide();
            return true;
        }
        float flashT = age / 3f;
        flash.pose(here, age * 0.4f, radius * (0.9f + 0.9f * Ease.outExpo(flashT)), 0.3f, flashT < 1 ? 1 : 0);
        if (age < BALL.length) {
            ball.show(Sprite.get(BALL[age]));
            ball.pose(here, 0, radius * (0.5f + 1.3f * Ease.outExpo(age / (float) BALL.length)), 0.1f, 1);
        } else {
            ball.hide();
        }
        // The white heart shrinks back into the ball instead of fading.
        float heartT = age / 4f;
        heart.pose(here, 0, radius * 0.7f * (1 - Ease.inQuad(heartT)), 0.2f, heartT < 1 ? 1 : 0);
        return true;
    }
}
