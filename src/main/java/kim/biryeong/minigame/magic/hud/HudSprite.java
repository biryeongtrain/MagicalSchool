package kim.biryeong.minigame.magic.hud;

import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigamelib.displayhud.DisplayHud;
import kim.biryeong.minigamelib.displayhud.DisplayHudManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Vector3f;

/**
 * One VFX-font image fixed to the screen. Positions and sizes are DisplayHud reference pixels
 * (1920 x 1080, origin top left) and refer to the centre of the image.
 *
 * <p>Changes are collected and sent by {@link #flush()}, once per tick. Every placement is skipped when
 * nothing changed, so an idle HUD sends no packets.
 */
final class HudSprite extends DisplayHud {
    private final Display.TextDisplay text;
    private Component shown = Component.empty();
    private float nativeScale = 1;
    private float width;
    private float height;
    private float x = Float.NaN;
    private float y;
    private float z;
    private float scaleX = Float.NaN;
    private float scaleY;

    HudSprite(HudAlignment alignment) {
        super(new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, DisplayHudManager.server().overworld()));
        this.text = (Display.TextDisplay) display;
        updateWhenDataChanged(false);
        text.setBackgroundColor(0);
        // Wide enough that no sprite line wraps.
        text.setLineWidth(4096);
        text.setText(Component.empty());
        display.setBrightnessOverride(new Brightness(15, 15));
        // Drawn after the first-person hand, which would otherwise cover the bottom right of the screen.
        setAboveHand(true);
        setAlignment(alignment);
        setScale(0, 0, 1);
    }

    /** Shows a sprite at its own size: one texel is one reference pixel. */
    void show(Sprite sprite, int rgb) {
        show(sprite.component(rgb), sprite.tile() * 4f, sprite.pixelWidth(), sprite.pixelHeight());
    }

    /** Shows numerals with one texel as one reference pixel. */
    void numbers(Sprite.Numerals numerals, String value, int rgb) {
        show(numerals.component(value, rgb), numerals.height() * 4f, numerals.pixelWidth(value), numerals.height());
    }

    /**
     * @param nativeScale DisplayHud scale at which one texel is one reference pixel. DisplayHud draws one
     *                    block as {@code scale} pixels and a glyph line is a quarter block, so it is four
     *                    times the glyph height in texels.
     */
    private void show(Component component, float nativeScale, float pixelWidth, float pixelHeight) {
        if (!component.equals(shown)) {
            shown = component;
            text.setText(component);
        }
        this.nativeScale = nativeScale;
        this.width = pixelWidth;
        this.height = pixelHeight;
    }

    /** Natural width in reference pixels of what is shown. */
    float width() {
        return width;
    }

    float height() {
        return height;
    }

    /**
     * Moves the image.
     *
     * @param sx   horizontal scale, 1 = natural size
     * @param sy   vertical scale
     * @param time client ticks to interpolate over; 0 jumps
     */
    void place(float cx, float cy, float z, float sx, float sy, int time) {
        float ax = nativeScale * sx;
        float ay = nativeScale * sy;
        if (cx == x && cy == y && z == this.z && ax == scaleX && ay == scaleY) {
            return;
        }
        x = cx;
        y = cy;
        this.z = z;
        scaleX = ax;
        scaleY = ay;
        setScale(new Vector3f(ax, ay, 1), time);
        setLocation(new Vector3f(cx, cy, z), time);
    }

    void hide(int time) {
        place(Float.isNaN(x) ? 960 : x, y, z, 0, 0, time);
    }

    void flush() {
        update();
    }

    @Override
    public void setLeftRotation(Vector3f vector, int time) {
        // Text is drawn facing -Z; turn it to face the camera like minigame-lib's TextDisplayHud.
        super.setLeftRotation(new Vector3f(vector).add(0, 180, 0), time);
    }

    @Override
    public Vector3f getLocationVector() {
        // Sprites are centred on the display by their font ascent, so the location is the image centre.
        return screenTranslation(0, 0, 0);
    }
}
