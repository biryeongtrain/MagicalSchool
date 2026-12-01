package kim.biryeong.minigame.magic.fx;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import net.minecraft.util.Brightness;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/**
 * A block in the world, drawn by a block display and posed by its centre. The earth school's rocks:
 * real block models read as stone in a way no sprite does. They keep some world light so they look
 * like rock rather than glowing, but never go black at night.
 */
public final class RockLayer {
    private static final Brightness LIT = new Brightness(11, 15);

    private final BlockDisplayElement display;
    private final Vector3f scale = new Vector3f();
    private final Vector3f translation = new Vector3f();
    private final Quaternionf rotation = new Quaternionf();

    RockLayer(BlockState state, int interpolationTicks) {
        display = new BlockDisplayElement(state);
        display.setBrightness(LIT);
        display.setInterpolationDuration(interpolationTicks);
        display.setTeleportDuration(interpolationTicks);
        display.setScale(new Vector3f(0));
    }

    RockLayer addTo(ElementHolder holder) {
        holder.addElement(display);
        return this;
    }

    /**
     * @param offset   centre of the block relative to the holder
     * @param rotation about the centre
     */
    public void pose(Vec3 offset, Quaternionfc rotation, float sx, float sy, float sz) {
        this.rotation.set(rotation);
        scale.set(sx, sy, sz);
        // A display draws its block from the corner: move the scaled, rotated centre back onto the offset.
        this.rotation.transform(translation.set(-sx / 2, -sy / 2, -sz / 2));
        display.setOffset(offset);
        display.setLeftRotation(this.rotation);
        display.setScale(scale);
        display.setTranslation(translation);
        display.startInterpolation();
    }

    public void hide() {
        display.setScale(scale.set(0, 0, 0));
        display.startInterpolation();
    }
}
