package kim.biryeong.minigame.magic.ui;

/** Axis-aligned screen rectangle on the 1920 x 1080 canvas, given by its CENTRE (+Y is down). */
public record Box(float x, float y, float width, float height) {
    public Box {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                || width <= 0 || height <= 0)
            throw new IllegalArgumentException("A screen box must be finite and have positive dimensions");
    }

    /** All four edges are inside; leave gaps between controls so neighbours never overlap. */
    public boolean contains(float px, float py) {
        return Float.isFinite(px) && Float.isFinite(py)
                && px >= x - width / 2 && px <= x + width / 2
                && py >= y - height / 2 && py <= y + height / 2;
    }
}
