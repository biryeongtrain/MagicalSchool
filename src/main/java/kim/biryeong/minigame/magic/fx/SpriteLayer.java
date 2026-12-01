package kim.biryeong.minigame.magic.fx;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/**
 * One sprite in the world, drawn by text displays at full brightness.
 *
 * <p>A plane sprite has a fixed orientation. Text is only drawn on its front, so a plane is two displays
 * back to back. A camera sprite turns to face every viewer.
 */
public final class SpriteLayer {
    /** Below this the text shader discards most of a sprite, so the layer is hidden instead. */
    static final float MIN_ALPHA = 0.12f;
    private static final Quaternionfc FLIP = new Quaternionf().rotateY((float) Math.PI);
    private static final Brightness FULL_BRIGHT = new Brightness(15, 15);

    private final int rgb;
    private final int interpolationTicks;
    private final TextDisplayElement front;
    private final TextDisplayElement back;
    private final Quaternionf rotation = new Quaternionf();
    private final Vector3f scale = new Vector3f();
    private final Vector3f toCamera = new Vector3f();
    private Sprite sprite;
    private boolean snap;
    private boolean snapped;

    private SpriteLayer(Sprite sprite, int rgb, boolean plane, int interpolationTicks) {
        this.sprite = sprite;
        this.rgb = rgb;
        this.interpolationTicks = interpolationTicks;
        this.front = display(sprite, rgb, plane, interpolationTicks);
        this.back = plane ? display(sprite, rgb, true, interpolationTicks) : null;
    }

    /** A sprite with a fixed orientation, visible from both sides. */
    public static SpriteLayer plane(Sprite sprite, int rgb, int interpolationTicks) {
        return new SpriteLayer(sprite, rgb, true, interpolationTicks);
    }

    /** A sprite that always faces the viewer. */
    public static SpriteLayer camera(Sprite sprite, int rgb, int interpolationTicks) {
        return new SpriteLayer(sprite, rgb, false, interpolationTicks);
    }

    private static TextDisplayElement display(Sprite sprite, int rgb, boolean plane, int interpolationTicks) {
        var display = new TextDisplayElement(sprite.component(rgb));
        display.setBackground(0);
        display.setBrightness(FULL_BRIGHT);
        display.setBillboardMode(plane ? Display.BillboardConstraints.FIXED : Display.BillboardConstraints.CENTER);
        display.setInterpolationDuration(interpolationTicks);
        display.setTeleportDuration(interpolationTicks);
        display.setScale(new Vector3f(0));
        display.setTextOpacity((byte) 255);
        return display;
    }

    public SpriteLayer addTo(ElementHolder holder) {
        holder.addElement(front);
        if (back != null) {
            holder.addElement(back);
        }
        return this;
    }

    /**
     * Places a plane sprite.
     *
     * @param offset      centre of the sprite relative to the holder
     * @param orientation maps the sprite's right, up and front to world directions
     * @param spin        rotation in radians about the sprite's front axis
     * @param width       size in blocks along the sprite's right
     * @param height      size in blocks along the sprite's up
     * @param alpha       0..1; the layer is hidden below {@link #MIN_ALPHA}
     */
    public void pose(Vec3 offset, Quaternionfc orientation, float spin, float width, float height, float alpha) {
        boolean visible = alpha >= MIN_ALPHA;
        scale.set(visible ? width / sprite.width() : 0, visible ? height / sprite.height() : 0, 1);
        byte opacity = opacity(alpha);
        rotation.set(orientation).rotateZ(spin);
        apply(front, offset, opacity);
        if (back != null) {
            rotation.mul(FLIP);
            apply(back, offset, opacity);
        }
        posed();
    }

    /**
     * Places a camera sprite.
     *
     * @param depth distance in blocks the sprite is moved towards the viewer, to order overlapping sprites
     */
    public void pose(Vec3 offset, float roll, float size, float depth, float alpha) {
        boolean visible = alpha >= MIN_ALPHA;
        float s = visible ? size / sprite.unitSize() : 0;
        scale.set(s, s, 1);
        rotation.identity().rotateZ(roll);
        // A billboard applies its transformation in view space, where +Z points at the viewer.
        front.setTranslation(toCamera.set(0, 0, depth));
        apply(front, offset, opacity(alpha));
        posed();
    }

    /**
     * Swaps the image. Sprites with a soft falloff dissolve through a sequence of thinner frames,
     * because lowering their opacity pushes the falloff under the text shader's alpha cut-off.
     */
    public void show(Sprite next) {
        if (next.equals(sprite)) {
            return;
        }
        if (next.cols() != sprite.cols() || next.rows() != sprite.rows()) {
            throw new IllegalArgumentException(next.name() + " and " + sprite.name() + " differ in size");
        }
        sprite = next;
        front.setText(next.component(rgb));
        if (back != null) {
            back.setText(next.component(rgb));
        }
    }

    /** Makes the next pose take effect at once instead of being interpolated from the last one. */
    public void snap() {
        snap = true;
    }

    public void hide() {
        scale.set(0, 0, 1);
        front.setScale(scale);
        front.startInterpolation();
        if (back != null) {
            back.setScale(scale);
            back.startInterpolation();
        }
    }

    private void posed() {
        snapped = snap;
        snap = false;
    }

    private void apply(TextDisplayElement display, Vec3 offset, byte opacity) {
        if (snap || snapped) {
            display.setInterpolationDuration(snap ? 0 : interpolationTicks);
        }
        display.setOffset(offset);
        display.setLeftRotation(rotation);
        display.setScale(scale);
        display.setTextOpacity(opacity);
        // Restart on every update: a change without a new start time would jump to its target.
        display.startInterpolation();
    }

    static byte opacity(float alpha) {
        return (byte) Math.round(Ease.clamp01(Math.max(alpha, MIN_ALPHA)) * 255);
    }
}
