package kim.biryeong.minigame.magic.ui;

import kim.biryeong.minigamelib.displayhud.DisplayHud;
import kim.biryeong.minigamelib.displayhud.ItemDisplayHud;
import kim.biryeong.minigamelib.displayhud.TextDisplayHud;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Retained-mode painter for one frame of a full-screen menu. Every element has a key; unchanged elements send no
 * packets, and {@link #finish()} removes elements of this prefix that the frame did not draw.
 * Coordinates are centres on the 1920 x 1080 CENTER canvas. Create one canvas per frame.
 *
 * Derived from DestinyGuardians' HudPainter, without its weapon/3D-model parts.
 */
public final class HudCanvas {
    private static final String STATE = "hud_canvas_state";

    private record Tile(Box box, float depth, int color, Identifier model, boolean stretch) { }
    private record Label(String text, float x, float y, float pixels, int color, int opacity) { }

    private final ServerPlayer player;
    private final String prefix;
    private final HudStyle style;
    private final Set<String> used = new HashSet<>();

    public HudCanvas(ServerPlayer player, String prefix, HudStyle style) {
        this.player = player; this.prefix = prefix; this.style = style;
    }

    public HudStyle style() { return style; }

    /** Remove every node of {@code prefix} (call when a screen closes). */
    public static void clear(ServerPlayer player, String prefix) {
        for (String id : List.copyOf(DisplayHud.getHuds(player).keySet()))
            if (id.startsWith(prefix)) DisplayHud.removeHud(player, id);
    }

    /** Remove nodes of this prefix that this frame did not draw. Do NOT call after a cursor-only update. */
    public void finish() {
        for (String id : List.copyOf(DisplayHud.getHuds(player).keySet()))
            if (id.startsWith(prefix) && !used.contains(id)) DisplayHud.removeHud(player, id);
    }

    // ---- shapes -------------------------------------------------------------------------------------------------

    public void rect(String key, float x, float y, float width, float height, float depth, int color) {
        paint(key, new Box(x, y, width, height), depth, color, null, false, 0);
    }

    public void backdrop(String key, float depth, int color) {
        paint(key, new Box(960, 540, 1920, 1080), depth, color, null, true, 0);
    }

    public void frame(String key, Box b, float thickness, float depth, int color) {
        rect(key + "_t", b.x(), b.y() - (b.height() - thickness) / 2, b.width(), thickness, depth, color);
        rect(key + "_b", b.x(), b.y() + (b.height() - thickness) / 2, b.width(), thickness, depth, color);
        rect(key + "_l", b.x() - (b.width() - thickness) / 2, b.y(), thickness, b.height(), depth, color);
        rect(key + "_r", b.x() + (b.width() - thickness) / 2, b.y(), thickness, b.height(), depth, color);
    }

    /** Square tinted icon: model {@code <namespace>:gui/hud/<icon>}. */
    public void icon(String key, String icon, float x, float y, float size, float depth, int color) {
        paint(key, new Box(x, y, size, size), depth, color, style.model(icon), false, 0);
    }

    /** Non-square image: model {@code <namespace>:gui/hud/<icon>}. */
    public void image(String key, String icon, float x, float y, float width, float height, float depth, int color) {
        paint(key, new Box(x, y, width, height), depth, color, style.model(icon), false, 0);
    }

    /**
     * The mouse pointer. {@code yaw}/{@code pitch} MUST be {@link PointerControls#yaw()}/{@link PointerControls#pitch()},
     * not the player's current rotation. The pointer icon is drawn white; the shader reuses its tint for the rotation.
     */
    public void pointer(String key, String icon, float x, float y, float size, float depth, float yaw, float pitch) {
        paint(key, new Box(x, y, size, size), depth, DisplayHud.pointerTint(yaw, pitch), style.model(icon), false, 0);
        if (DisplayHud.getHud(player, prefix + key) instanceof ItemDisplayHud hud) { hud.setPointer(true); hud.update(); }
    }

    /** A tile that glides to a new position over {@code glide} client ticks (pure moves only). */
    public void glide(String key, String icon, float x, float y, float size, float depth, int color, int glide) {
        paint(key, new Box(x, y, size, size), depth, color, style.model(icon), false, glide);
    }

    private void paint(String key, Box box, float depth, int color, Identifier model, boolean stretch, int glide) {
        String id = prefix + key;
        used.add(id);
        Tile state = new Tile(box, depth, color, model, stretch);
        DisplayHud old = DisplayHud.getHud(player, id);
        if (old instanceof ItemDisplayHud && state.equals(old.getExtraData(STATE))) return;
        if (old != null && !(old instanceof ItemDisplayHud)) { old.remove(); old = null; }
        ItemDisplayHud hud = old instanceof ItemDisplayHud item ? item : new ItemDisplayHud();
        hud.updateWhenDataChanged(false);
        if (!(old != null && old.getExtraData(STATE) instanceof Tile last && last.color() == color
                && Objects.equals(last.model(), model))) {
            ItemStack stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.ITEM_MODEL, model == null ? style.model("solid") : model);
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), List.of(color)));
            hud.setItem(stack);
        }
        hud.setItemTransform(ItemDisplayContext.NONE);
        hud.setScale(box.width(), box.height(), 1);
        hud.setAlignment(stretch ? DisplayHud.HudAlignment.UNALIGNED : DisplayHud.HudAlignment.CENTER);
        // Only a pure move of the same tile glides; any other change snaps.
        boolean moved = glide > 0 && old != null && old.getExtraData(STATE) instanceof Tile last
                && last.box().width() == box.width() && last.box().height() == box.height() && last.depth() == depth;
        hud.setLocation(box.x(), box.y(), depth, moved ? glide : 0);
        hud.setAboveHand(true);
        hud.setViewRange(1000);
        hud.removeWhenPlayerDied(true);
        hud.setExtraData(STATE, state);
        if (old == null) hud.spawn(player, id);
        hud.update();
    }

    // ---- UiFont labels and VFX pictures -------------------------------------------------------------------------

    public enum Align { LEFT, CENTER, RIGHT }

    private record Glyphs(Component component, float x, float y, float scale, float depth) { }

    /**
     * One line of {@link UiFont} text. {@code x} is the left edge, centre or right edge by {@code align},
     * {@code y} the middle of the line; {@code scale} 1 draws the font at its rasterised size.
     * @return the width of the line in reference pixels
     */
    public float label(String key, String text, UiFont font, float x, float y, float scale, int rgb, Align align,
                       float depth) {
        float width = font.width(text, scale);
        float cx = switch (align) {
            case LEFT -> x + width / 2;
            case CENTER -> x;
            case RIGHT -> x - width / 2;
        };
        Component component = Component.literal(font.encode(text)).withStyle(s -> s.withColor(rgb).withFont(font.font()));
        glyphs(key, new Glyphs(component, cx, y, UiFont.NATIVE_SCALE * scale, depth));
        return width;
    }

    public float label(String key, String text, UiFont font, float x, float y, int rgb, Align align) {
        return label(key, text, font, x, y, 1, rgb, align, 130);
    }

    /** A VFX-font picture centred on (x, y); {@code scale} 1 draws one texel as one reference pixel. */
    public void sprite(String key, kim.biryeong.minigame.magic.fx.Sprite sprite, float x, float y, float scale, int rgb,
                       float depth) {
        glyphs(key, new Glyphs(sprite.component(rgb), x, y, sprite.tile() * 4f * scale, depth));
    }

    /** Dialogue sprites use a bottom-anchored glyph. Preserve its aspect ratio at the given reference height. */
    public void dialogueSprite(String key, kim.biryeong.minigamelib.cinematic.dialogue.DialogueAssets.Glyph sprite,
                               float x, float bottom, float height, float depth) {
        float pixelsPerTexel = height / sprite.height();
        glyphs(key, new Glyphs(sprite.component(), x - 0.5f * pixelsPerTexel, bottom,
                UiFont.NATIVE_SCALE * pixelsPerTexel, depth));
    }

    private void glyphs(String key, Glyphs state) {
        String id = prefix + key;
        used.add(id);
        DisplayHud old = DisplayHud.getHud(player, id);
        if (old instanceof UiText && state.equals(old.getExtraData(STATE))) return;
        if (old != null && !(old instanceof UiText)) { old.remove(); old = null; }
        UiText hud = old instanceof UiText text ? text : new UiText();
        if (!(old != null && old.getExtraData(STATE) instanceof Glyphs last && last.component().equals(state.component())))
            hud.show(state.component());
        hud.setScale(state.scale(), state.scale(), 1);
        hud.setLocation(state.x(), state.y(), state.depth());
        hud.setExtraData(STATE, state);
        if (old == null) hud.spawn(player, id);
        hud.update();
    }

    // ---- text ---------------------------------------------------------------------------------------------------

    public void text(String key, String text, float x, float y, float pixels, int color) {
        text(key, text, x, y, pixels, color, 255);
    }

    /** Centre-aligned single line; {@code opacity} 0..255 fades over a few ticks when it changes. */
    public void text(String key, String text, float x, float y, float pixels, int color, int opacity) {
        pixels = Math.max(style.minTextPixels(), pixels);
        String id = prefix + key;
        used.add(id);
        Label state = new Label(text, x, y, pixels, color, opacity);
        DisplayHud old = DisplayHud.getHud(player, id);
        if (old instanceof TextDisplayHud && state.equals(old.getExtraData(STATE))) return;
        if (old != null && !(old instanceof TextDisplayHud)) { old.remove(); old = null; }
        TextDisplayHud hud = old instanceof TextDisplayHud label ? label : new TextDisplayHud();
        hud.updateWhenDataChanged(false);
        hud.setLineWidth(4096); // single line: wide glyphs must not wrap
        hud.setTextAlignment(Display.TextDisplay.Align.CENTER);
        // The leading newline and the y offset below are layout calibrations carried over from the Destiny font.
        // Verify them with a screenshot when you use another font.
        Component component = Component.literal(text).withStyle(s -> s.withColor(color).withFont(style.font()));
        hud.setText(component);
        hud.getTextDisplay().setText(Component.literal("\n").append(component));
        hud.setBackgroundColor(0);
        hud.setShadowToggle(false);
        boolean fade = old != null && old.getExtraData(STATE) instanceof Label last && last.opacity() != opacity;
        hud.setOpacity(Math.max(4, opacity), fade ? 3 : 0);
        hud.setScale(pixels * style.fontScale(), pixels * style.fontScale(), 1);
        hud.setAlignment(DisplayHud.HudAlignment.CENTER);
        hud.setLocation(x, y + pixels * 1.25f, 130);
        hud.setAboveHand(true);
        hud.setViewRange(1000);
        hud.removeWhenPlayerDied(true);
        hud.setExtraData(STATE, state);
        if (old == null) hud.spawn(player, id);
        hud.update();
    }

    /** Left-aligned: the text starts at {@code left}, clipped with an ellipsis to {@code maxWidth}. */
    public void textLeft(String key, String text, float left, float y, float pixels, int color, float maxWidth) {
        float p = Math.max(style.minTextPixels(), pixels);
        String clipped = style.ellipsized(text, p, maxWidth);
        text(key, clipped, left + style.width(clipped, p) / 2, y, p, color, 255);
    }

    public void textRight(String key, String text, float right, float y, float pixels, int color) {
        float p = Math.max(style.minTextPixels(), pixels);
        text(key, text, right - style.width(text, p) / 2, y, p, color, 255);
    }

    /** Centre-aligned and clipped to {@code maxWidth}. */
    public void textFit(String key, String text, float x, float y, float pixels, int color, float maxWidth) {
        float p = Math.max(style.minTextPixels(), pixels);
        text(key, style.ellipsized(text, p, maxWidth), x, y, p, color, 255);
    }
}
