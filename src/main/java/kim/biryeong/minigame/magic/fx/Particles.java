package kim.biryeong.minigame.magic.fx;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Particle shapes. Sprites carry a spell's silhouette; particles only add texture and motion. */
public final class Particles {
    private Particles() {
    }

    /** A cloud of {@code count} particles with random motion. */
    public static void burst(ServerLevel level, ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    /** One particle with an exact velocity in blocks per tick. */
    public static void shoot(ServerLevel level, ParticleOptions particle, Vec3 at, Vec3 velocity) {
        double speed = velocity.length();
        if (speed < 1.0e-6) {
            level.sendParticles(particle, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            return;
        }
        // Count 0 switches the packet to "one particle, offset is its direction".
        level.sendParticles(particle, at.x, at.y, at.z, 0, velocity.x / speed, velocity.y / speed, velocity.z / speed, speed);
    }

    /** Particles flying outwards from a point in every direction. */
    public static void sphere(ServerLevel level, ParticleOptions particle, Vec3 at, int count, double speed) {
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < count; i++) {
            double y = 1 - (i + 0.5) * 2.0 / count;
            double r = Math.sqrt(1 - y * y);
            double a = golden * i;
            shoot(level, particle, at, new Vec3(Math.cos(a) * r, y, Math.sin(a) * r).scale(speed));
        }
    }

    /** Particles on a circle, each moving along {@code radialSpeed} (negative: towards the centre). */
    public static void ring(ServerLevel level, ParticleOptions particle, Vec3 center, Vec3 right, Vec3 up,
                            double radius, int count, double phase, double radialSpeed) {
        for (int i = 0; i < count; i++) {
            double a = phase + 2 * Math.PI * i / count;
            Vec3 direction = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            shoot(level, particle, center.add(direction.scale(radius)), direction.scale(radialSpeed));
        }
    }

    /** Still particles spaced along a segment. */
    public static void line(ServerLevel level, ParticleOptions particle, Vec3 from, Vec3 to, double spacing, double jitter) {
        double length = from.distanceTo(to);
        int count = Math.max(1, (int) Math.ceil(length / spacing));
        RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++) {
            Vec3 p = from.lerp(to, (i + random.nextDouble()) / count);
            level.sendParticles(particle, p.x, p.y, p.z, 1, jitter, jitter, jitter, 0);
        }
    }
}
