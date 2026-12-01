package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import kim.biryeong.minigame.magic.fx.CircleTimeline;
import kim.biryeong.minigame.magic.fx.CircleTimeline.Layer;
import org.junit.jupiter.api.Test;

/**
 * Draws how each circle forms and releases, straight on, into {@code build/reports/vfx}.
 *
 * <p>The sizes and opacities come from {@link CircleTimeline} and the pixels from the real sprite sheets,
 * so this shows the choreography the server will send. It is not a game capture: there is no
 * perspective, no depth between the layers, no particles, and the client's own interpolation and
 * texture filtering are not simulated. Judge the final look in a client.
 */
class CircleStoryboardTest {
    private static final String[] ELEMENTS = {"fire", "frost", "earth", "storm", "void", "light"};
    /** A tier 1 spell of each element, whose emblem sits in the middle of the circle. */
    private static final String[] EMBLEMS = {"ignis", "glacies", "terra", "scintilla", "umbra", "sanatio"};
    private static final int CAST_TICKS = 26;
    private static final int CELL = 250;
    /** Diameter of the resting circle inside a cell; the released ring grows past it. */
    private static final int CIRCLE = 150;
    private static final float EMBLEM = 0.26f;
    /** The text shader drops fragments below this alpha, which is why faint halos appear late in a fade. */
    private static final int SHADER_CUTOFF = 26;

    private record Frame(String label, Layer ring, Layer figure, Layer emblem, Layer shockwave, double ringAngle, double figureAngle) {
    }

    @Test
    void writesStoryboards() throws IOException {
        Path directory = Path.of("build", "reports", "vfx");
        Files.createDirectories(directory);
        List<Frame> frames = frames();
        for (var background : List.of(new Object[]{"night", new Color(0x10131C)}, new Object[]{"day", new Color(0x8FB8F2)})) {
            BufferedImage sheet = new BufferedImage(frames.size() * CELL, ELEMENTS.length * CELL + 28, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor((Color) background[1]);
            g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            for (int column = 0; column < frames.size(); column++) {
                Frame frame = frames.get(column);
                g.setColor(background[0].equals("night") ? new Color(0xB8C0D0) : new Color(0x1B2A44));
                g.drawString(frame.label, column * CELL + 10, 19);
                for (int row = 0; row < ELEMENTS.length; row++) {
                    int cx = column * CELL + CELL / 2;
                    int cy = 28 + row * CELL + CELL / 2;
                    String element = ELEMENTS[row];
                    draw(g, sprite("circle_" + element + "_outer"), cx, cy, CIRCLE * frame.ring.size(), frame.ringAngle, frame.ring.alpha());
                    draw(g, sprite("circle_" + element + "_inner"), cx, cy, CIRCLE * frame.figure.size(), frame.figureAngle, frame.figure.alpha());
                    draw(g, sprite("emblem_" + EMBLEMS[row]), cx, cy, CIRCLE * EMBLEM * frame.emblem.size(), 0, frame.emblem.alpha());
                    draw(g, sprite("ring"), cx, cy, CIRCLE * frame.shockwave.size(), 0, frame.shockwave.alpha());
                }
            }
            g.dispose();
            Path file = directory.resolve("circle-storyboard-" + background[0] + ".png");
            ImageIO.write(sheet, "png", file.toFile());
            assertTrue(Files.size(file) > 10_000, file + " looks empty");
        }
    }

    /** Samples of the cast, then of the release, with the spin each layer has accumulated by then. */
    private static List<Frame> frames() {
        List<Frame> frames = new ArrayList<>();
        double ringAngle = 0;
        double figureAngle = 0;
        int[] castSamples = {3, 7, 11, 15, 19, 23, 26};
        int next = 0;
        for (int tick = 1; tick <= CAST_TICKS; tick++) {
            float progress = (float) tick / CAST_TICKS;
            float charge = CircleTimeline.windup(progress);
            ringAngle += 1.4 * (1 + 5 * CircleTimeline.ringUnrest(progress) + 3 * charge);
            figureAngle += -2.6 * (1 + 5 * CircleTimeline.figureUnrest(progress) + 3 * charge);
            if (next < castSamples.length && tick == castSamples[next]) {
                next++;
                frames.add(new Frame(String.format("cast %d%%", Math.round(progress * 100)), CircleTimeline.ring(progress),
                        CircleTimeline.figure(progress), CircleTimeline.emblem(progress), new Layer(0, 0), ringAngle, figureAngle));
            }
        }
        for (int ticks : new int[]{1, 3, 6}) {
            ringAngle += 1.4 * 4 * (ticks == 1 ? 1 : 2.5);
            figureAngle += -2.6 * 4 * (ticks == 1 ? 1 : 2.5);
            frames.add(new Frame("release +" + ticks + " ticks", CircleTimeline.releasedRing(ticks), CircleTimeline.releasedFigure(ticks),
                    CircleTimeline.releasedEmblem(ticks), CircleTimeline.shockwave(ticks), ringAngle, figureAngle));
        }
        return frames;
    }

    private static void draw(Graphics2D g, BufferedImage sprite, int cx, int cy, double size, double degrees, float alpha) {
        if (alpha < 0.12f || size < 1) {
            return;
        }
        BufferedImage faded = new BufferedImage(sprite.getWidth(), sprite.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < sprite.getHeight(); y++) {
            for (int x = 0; x < sprite.getWidth(); x++) {
                int argb = sprite.getRGB(x, y);
                int a = Math.round((argb >>> 24) * alpha);
                faded.setRGB(x, y, a < SHADER_CUTOFF ? 0 : (a << 24) | (argb & 0xFFFFFF));
            }
        }
        AffineTransform transform = new AffineTransform();
        transform.translate(cx, cy);
        transform.rotate(Math.toRadians(-degrees));
        transform.scale(size / sprite.getWidth(), size / sprite.getHeight());
        transform.translate(-sprite.getWidth() / 2.0, -sprite.getHeight() / 2.0);
        g.setComposite(AlphaComposite.SrcOver);
        g.drawImage(faded, transform, null);
    }

    private static BufferedImage sprite(String name) {
        try (var stream = CircleStoryboardTest.class.getResourceAsStream("/assets/magicalschool/textures/font/vfx/" + name + ".png")) {
            return ImageIO.read(stream);
        } catch (IOException e) {
            throw new IllegalStateException(name, e);
        }
    }
}
