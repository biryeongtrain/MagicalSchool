package kim.biryeong.minigame.magic.fx;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

/**
 * Where a plane sprite points: its right, its up and the normal of its front face, as world directions,
 * together with the rotation that takes a text display to them.
 */
public record Frame(Vec3 right, Vec3 up, Vec3 normal, Quaternionfc orientation) {
    private static final Vec3 X = new Vec3(1, 0, 0);

    /** A plane facing {@code direction}, kept upright (its right stays horizontal). */
    public static Frame facing(Vec3 direction) {
        Vec3 normal = direction.normalize();
        Vec3 right = new Vec3(normal.z, 0, -normal.x);
        right = right.lengthSqr() < 1.0e-6 ? X : right.normalize();
        return of(right, normal.cross(right), normal);
    }

    /** A plane whose up runs along {@code axis}: for beams, bolts and other long sprites. */
    public static Frame along(Vec3 axis) {
        Vec3 up = axis.normalize();
        Vec3 normal = facing(up).right();
        return of(up.cross(normal), up, normal);
    }

    /** A floor decal whose top runs along the horizontal attack direction. */
    public static Frame ground(Vec3 forward) {
        Vec3 normal = new Vec3(0, 1, 0);
        Vec3 up = forward.multiply(1, 0, 1).normalize();
        return of(up.cross(normal), up, normal);
    }

    /** This frame turned about its own up, so two of them make a cross that reads from every side. */
    public Frame turned(double radians) {
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        Vec3 newRight = right.scale(cos).subtract(normal.scale(sin));
        Vec3 newNormal = right.scale(sin).add(normal.scale(cos));
        return of(newRight, up, newNormal);
    }

    /** A point on the plane: {@code x} along right, {@code y} along up, {@code z} out of the front. */
    public Vec3 point(Vec3 center, double x, double y, double z) {
        return center.add(right.scale(x)).add(up.scale(y)).add(normal.scale(z));
    }

    private static Frame of(Vec3 right, Vec3 up, Vec3 normal) {
        var matrix = new Matrix3f(
                (float) right.x, (float) right.y, (float) right.z,
                (float) up.x, (float) up.y, (float) up.z,
                (float) normal.x, (float) normal.y, (float) normal.z);
        return new Frame(right, up, normal, new Quaternionf().setFromNormalized(matrix));
    }
}
