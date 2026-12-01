package kim.biryeong.minigame.pvp;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A damage number that pops out of a training dummy, rises and fades: a text display that grows from small to
 * full size in two ticks, then drifts up for the rest of its life and fades over the last few ticks. Big hits are
 * drawn larger and bold.
 */
public final class DamagePopup implements FxRuntime.Fx {
    static final int LIFE = 18;
    private static final int POP = 2;
    private static final int FADE = 6;

    private final ElementHolder holder = new ElementHolder();
    private final TextDisplayElement text;
    private final float size;
    private final float drift;
    private int age;
    private boolean discarded;

    private DamagePopup(ServerLevel level, Vec3 at, Component label, float size, float drift) {
        this.size = size;
        this.drift = drift;
        text = new TextDisplayElement(label);
        text.setBackground(0);
        text.setShadow(true);
        text.setSeeThrough(false);
        text.setBrightness(Brightness.FULL_BRIGHT);
        text.setBillboardMode(Display.BillboardConstraints.CENTER);
        text.setScale(new Vector3f(size * 0.4f));
        text.setTextOpacity((byte) 255);
        text.setViewRange(0.6f);
        holder.addElement(text);
        ChunkAttachment.of(holder, level, at);
    }

    /** A short floating word (a reaction name, "부활!"), drawn like a big hit. */
    public static void word(ServerLevel level, Vec3 at, Component label, float size) {
        FxRuntime.add(new DamagePopup(level, at, label, size, 0.8f));
    }

    public static void show(ServerLevel level, Vec3 at, float amount, int color, boolean big) {
        String number = DamageMeter.format(amount);
        Component label = big
                ? Component.literal(number + "!").withStyle(style -> style.withColor(color).withBold(true))
                : Component.literal(number).withColor(color);
        var random = level.getRandom();
        Vec3 jitter = new Vec3((random.nextDouble() - 0.5) * 0.35, random.nextDouble() * 0.45, (random.nextDouble() - 0.5) * 0.35);
        FxRuntime.add(new DamagePopup(level, at.add(jitter), label, big ? 1.7f : 1.15f, big ? 0.9f : 0.7f));
    }

    @Override
    public boolean tick() {
        if (discarded) {
            return false;
        }
        age++;
        if (age > LIFE) {
            discard();
            return false;
        }
        if (age == 1) {
            // Pop: overshoot a little, then settle while rising.
            pose(POP, size * 1.2f, 0.15f, 255);
        } else if (age == POP + 1) {
            pose(LIFE - POP - FADE, size, drift * 0.8f, 255);
        } else if (age == LIFE - FADE) {
            pose(FADE, size * 0.85f, drift, 0);
        }
        holder.tick();
        return true;
    }

    private void pose(int ticks, float scale, float up, int opacity) {
        text.setInterpolationDuration(ticks);
        text.setScale(new Vector3f(scale));
        text.setTranslation(new Vector3f(0, up, 0));
        // Text below 26 opacity is drawn fully opaque by the client; stop just above that.
        text.setTextOpacity((byte) Math.max(30, opacity));
        text.startInterpolation();
    }

    @Override
    public void discard() {
        if (!discarded) {
            discarded = true;
            holder.destroy();
        }
    }
}
