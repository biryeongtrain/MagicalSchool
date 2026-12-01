package kim.biryeong.minigame.exam;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Floating text in the world (titles over doors, signs in the hub). Destroy them with {@link #destroy}. */
final class Labels {
    private final ServerLevel level;
    private final List<ElementHolder> holders = new ArrayList<>();

    Labels(ServerLevel level) {
        this.level = level;
    }

    ElementHolder at(Vec3 position) {
        ElementHolder holder = new ElementHolder();
        holders.add(holder);
        ChunkAttachment.of(holder, level, position);
        return holder;
    }

    static TextDisplayElement line(ElementHolder holder, Component text, float scale, float up, int background) {
        TextDisplayElement display = new TextDisplayElement(text);
        display.setBillboardMode(Display.BillboardConstraints.CENTER);
        display.setBackground(background);
        display.setShadow(background == 0);
        display.setBrightness(Brightness.FULL_BRIGHT);
        display.setLineWidth(400);
        display.setScale(new Vector3f(scale));
        display.setTranslation(new Vector3f(0, up, 0));
        holder.addElement(display);
        return display;
    }

    void tick() {
        for (ElementHolder holder : holders) {
            holder.tick();
        }
    }

    void destroy() {
        for (ElementHolder holder : holders) {
            holder.destroy();
        }
        holders.clear();
    }
}
