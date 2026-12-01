package kim.biryeong.minigame.magic.ui;

import kim.biryeong.minigamelib.displayhud.DisplayHud;
import kim.biryeong.minigamelib.displayhud.DisplayHudManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Vector3f;

/**
 * A one-line text display centred on its location, for {@link UiFont} labels and VFX-font pictures. Both fonts
 * centre a one-line glyph on the display (ascent = cell / 2 - 2), so the location is the middle of the text.
 * Same placement rule as the skill bar's sprites.
 */
public final class UiText extends DisplayHud {
    private final Display.TextDisplay text;

    public UiText() {
        super(new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, DisplayHudManager.server().overworld()));
        this.text = (Display.TextDisplay) display;
        updateWhenDataChanged(false);
        text.setBackgroundColor(0);
        text.setLineWidth(4096);
        text.setText(Component.empty());
        display.setBrightnessOverride(new Brightness(15, 15));
        setAboveHand(true);
        setAlignment(HudAlignment.CENTER);
        setViewRange(1000);
        removeWhenPlayerDied(true);
    }

    public void show(Component component) {
        text.setText(component);
    }

    @Override
    public void setLeftRotation(Vector3f vector, int time) {
        // Text faces -Z; turn it towards the camera like minigame-lib's TextDisplayHud.
        super.setLeftRotation(new Vector3f(vector).add(0, 180, 0), time);
    }

    @Override
    public Vector3f getLocationVector() {
        return screenTranslation(0, 0, 0);
    }
}
