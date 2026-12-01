package kim.biryeong.minigame.magic.spell;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.Particles;
import kim.biryeong.minigame.magic.fx.RockLayer;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.ExamSpells.Scope;
import kim.biryeong.minigame.magic.status.Statuses;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** In-world shapes for the exam spells. The displays keep the spell boundaries visible at low particle settings. */
final class ExamSpellScenes {
    private static final Frame FLOOR = Frame.ground(new Vec3(0, 0, 1));

    private ExamSpellScenes() {
    }

    static void strip(Scope scope, List<Vec3> cells, Vec3 forward, float length, float width, int ticks,
                      SpellElement element, boolean stone, Runnable contacts) {
        new SpriteScene(scope.level(), cells.getFirst()) {
            private final Frame floor = Frame.ground(forward);
            private final List<SpriteLayer> tiles = cells.stream().map(_ -> plane("ring", element.mid, SMOOTH)).toList();
            private final List<SpriteLayer> flames = stone ? List.of()
                    : cells.stream().map(_ -> camera("emblem_cineres", 0xFFFFFF, SMOOTH)).toList();
            private final List<RockLayer> stones = stone
                    ? cells.stream().map(_ -> rock(Blocks.TUFF_BRICKS.defaultBlockState(), SMOOTH)).toList() : List.of();

            @Override
            protected boolean update() {
                if (age > ticks || !scope.active()) {
                    return false;
                }
                contacts.run();
                for (int i = 0; i < cells.size(); i++) {
                    Vec3 at = cells.get(i);
                    float glow = 0.7f + 0.22f * (float) Math.sin((age - i * 2) * 0.32);
                    tiles.get(i).pose(offset(at.add(0, 0.043, 0)), floor.orientation(), 0, width, length, glow);
                    if (stone) {
                        float lift = Math.min(1, (age + 1) / 6f);
                        stones.get(i).pose(offset(at.add(0, lift * 0.32, 0)),
                                new Quaternionf().rotateY((float) Math.atan2(forward.x, forward.z)),
                                width * 0.68f, lift * (0.54f + (i % 2) * 0.13f), length * 0.86f);
                    } else {
                        flames.get(i).pose(offset(at.add(0, 0.33, 0)), 0, 0.68f + 0.37f * glow, 0, glow);
                        if ((age + 2 * i) % 6 == 0) {
                            Particles.burst(level, ParticleTypes.FLAME, at.add(0, 0.22, 0), 3, 0.24, 0.025);
                        }
                    }
                }
                return true;
            }
        }.start();
    }

    static void ward(Scope scope, Vec3 origin, double radius, int ticks) {
        SpellElement earth = SpellElement.EARTH;
        new SpriteScene(scope.level(), origin) {
            private final Set<LivingEntity> blessed = new HashSet<>();
            private final SpriteLayer outline = plane(earth.circleSprite("outer"), 0xFFFFFF, SMOOTH);
            private final SpriteLayer rune = plane("emblem_praesidium", 0xFFFFFF, SMOOTH);
            private final RockLayer[] pillars = new RockLayer[6];
            private int pulseUntil;
            {
                for (int i = 0; i < pillars.length; i++) {
                    pillars[i] = rock(Blocks.COBBLED_DEEPSLATE.defaultBlockState(), SMOOTH);
                }
            }

            @Override
            protected boolean update() {
                if (age > ticks || !scope.active()) {
                    return false;
                }
                if (blessed.size() < 4) {
                    var allies = Targeting.alliesInSphere(level, scope.caster(), origin, radius).stream().filter(scope::ally)
                            .filter(ally -> Math.abs(ally.getY() - origin.y) < 1.4
                                    && Targeting.horizontalDistance(ally.position(), origin) <= radius
                                    && Targeting.lineOfSight(level, scope.caster(), origin.add(0, 0.35, 0), Targeting.center(ally))
                                    && !blessed.contains(ally))
                            .sorted(Comparator.comparingDouble(ally -> ally.distanceToSqr(origin)))
                            .limit(4 - blessed.size()).toList();
                    for (LivingEntity ally : allies) {
                        blessed.add(ally);
                        Statuses.shield(ally, 80, 6);
                        flash(level, ally.position().add(0, 0.45, 0), earth, 1.25f);
                        pulseUntil = age + 12;
                    }
                }
                float lift = Math.min(1, (age + 1) / 8f);
                float diameter = (float) radius * 2;
                outline.pose(new Vec3(0, 0.05, 0), FLOOR.orientation(), 0, diameter, diameter, 0.9f);
                rune.pose(new Vec3(0, 0.07, 0), FLOOR.orientation(), 0, 2.4f, 2.4f,
                        age < pulseUntil ? 1f : 0.35f);
                for (int i = 0; i < pillars.length; i++) {
                    double angle = i * Math.PI * 2 / pillars.length;
                    Vec3 p = new Vec3(Math.cos(angle) * radius * 0.92, lift * 0.45, Math.sin(angle) * radius * 0.92);
                    pillars[i].pose(p, new Quaternionf().rotateY((float) angle), 0.45f, lift * 0.9f, 0.45f);
                }
                return true;
            }
        }.start();
    }

    static void brand(Scope scope, LivingEntity target, int delay, Runnable explode) {
        new SpriteScene(scope.level(), Targeting.center(target)) {
            private final SpriteLayer seal = camera("emblem_fornax", 0xFFFFFF, SMOOTH);
            private final SpriteLayer ring = plane("ring", SpellElement.FIRE.mid, SMOOTH);

            @Override
            protected boolean update() {
                if (!scope.active() || !scope.enemy(target)) {
                    return false;
                }
                if (age >= delay) {
                    explode.run();
                    return false;
                }
                Vec3 at = Targeting.center(target);
                float progress = age / (float) delay;
                seal.pose(offset(at.add(0, target.getBbHeight() * 0.6, 0)), 0, 1.35f - progress * 0.8f, 0.15f, 1);
                float size = 3.4f - progress * 2.25f;
                ring.pose(offset(target.position().add(0, 0.055, 0)), FLOOR.orientation(), 0, size, size, 0.93f);
                if (age % 5 == 0) {
                    Particles.burst(level, ParticleTypes.FLAME, at, 5, 0.25, 0.025);
                }
                return true;
            }
        }.start();
    }

    static void lightning(Scope scope, List<Vec3> sites, int delay, Runnable strike) {
        new SpriteScene(scope.level(), sites.getFirst()) {
            private final List<SpriteLayer> borders = sites.stream().map(_ -> plane("ring", SpellElement.STORM.mid, SMOOTH)).toList();
            private final List<SpriteLayer> runes = sites.stream().map(_ -> plane("emblem_fulmen", 0xFFFFFF, SMOOTH)).toList();

            @Override
            protected boolean update() {
                if (!scope.active()) {
                    return false;
                }
                if (age >= delay) {
                    strike.run();
                    return false;
                }
                for (int i = 0; i < sites.size(); i++) {
                    Vec3 at = sites.get(i);
                    float size = 1.05f + 0.85f * age / delay;
                    borders.get(i).pose(offset(at.add(0, 0.06, 0)), FLOOR.orientation(), 0, 4, 4, 0.92f);
                    runes.get(i).pose(offset(at.add(0, 0.08, 0)), FLOOR.orientation(), 0, size, size, 1);
                    if (age == 0) {
                        Particles.ring(level, ParticleTypes.ELECTRIC_SPARK, at.add(0, 0.1, 0), FLOOR.right(), FLOOR.up(),
                                2, 14, 0, -0.035);
                        Targeting.sound(level, at, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 1.55f);
                    }
                }
                return true;
            }
        }.start();
    }

    static void mark(Scope scope, LivingEntity target) {
        new SpriteScene(scope.level(), Targeting.center(target)) {
            private final SpriteLayer seal = camera("emblem_lacuna", 0xFFFFFF, SMOOTH);

            @Override
            protected boolean update() {
                if (age >= 60 || !scope.active() || !scope.enemy(target)
                        || Statuses.applier(target, Statuses.Applied.MARK) != scope.caster()
                        || Statuses.peek(target) == null || !Statuses.peek(target).marked()) {
                    return false;
                }
                seal.pose(offset(target.position().add(0, target.getBbHeight() + 0.37, 0)), 0, 0.85f, 0.1f, 0.94f);
                return true;
            }
        }.start();
    }

    static void flash(ServerLevel level, Vec3 at, SpellElement element, float size) {
        Burst.spawn(level, at, element, size, FLOOR);
    }

    static void trace(ServerLevel level, Vec3 from, Vec3 to, SpellElement element, String sprite, float width, int ticks) {
        Vec3 direction = to.subtract(from);
        float length = (float) direction.length();
        if (length < 0.05f) {
            return;
        }
        Vec3 center = from.lerp(to, 0.5);
        Frame along = Frame.along(direction);
        new SpriteScene(level, center) {
            private final SpriteLayer a = plane(sprite, element.core, 1);
            private final SpriteLayer b = plane(sprite, element.mid, 1);
            private final Frame cross = along.turned(Math.PI / 2);

            @Override
            protected boolean update() {
                if (age >= ticks) {
                    return false;
                }
                float alpha = 1 - age / (float) ticks;
                a.pose(Vec3.ZERO, along.orientation(), 0, width, length, alpha);
                b.pose(Vec3.ZERO, cross.orientation(), 0, width, length, alpha);
                if (age == 0) {
                    Particles.line(level, element.spark, from, to, 0.8, 0.075);
                }
                return true;
            }
        }.start();
    }
}
