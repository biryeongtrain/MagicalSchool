package kim.biryeong.minigame.exam;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.minigame.magic.fx.Ease;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.MagicCircle;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.ModelRotation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

final class AndlistPatterns {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final BlockState WARNING = Blocks.CONCRETE.red().defaultBlockState();
    private static final BlockState RETURN_WARNING = Blocks.CONCRETE.orange().defaultBlockState();
    private static final BlockState ICE = Blocks.BLUE_ICE.defaultBlockState();
    private static final BlockState CRYSTAL = Blocks.STAINED_GLASS.lightBlue().defaultBlockState();
    private static final double WALL_RANGE = 34;
    private static final double WALK_RADIUS = 35;
    private static final double GAP_CENTER = 7;
    private static final double GAP_HALF = 2.5;
    private static final int WALL_TIME = 56;
    private static final int BLADE_TIME = 40;
    private static final double CROSS_HALF_WIDTH = 3.25;
    private static final double FRACTURE_SAFE_RADIUS = 4.5;
    private static final double SHOWER_RADIUS = 3.2;
    private static final int FALL_TICKS = 9;
    private static final int SECOND_FALL = FALL_TICKS + 30;
    private static final int SECOND_IMPACT = SECOND_FALL + FALL_TICKS;

    enum Pattern {
        WAVE(26, 4), PILLARS(36, 5), RING(32, 5), WALL(40, 6), BLADES(24, 4),
        CROSS(38, 7), FRACTURE(44, 8), SHOWER(38, 6);

        final int windup;
        final float damage;

        Pattern(int windup, float damage) {
            this.windup = windup;
            this.damage = damage;
        }
    }

    static final class Cast implements AutoCloseable {
        final Pattern pattern;
        final Vec3 origin;
        final Vec3 direction;
        final List<Vec3> marks;
        private final ExamRun run;
        private final Mob caster;
        private final Vec3 side;
        private final Set<UUID> hit = new HashSet<>();
        private final ElementHolder warning = new PackDecals(false);
        private final ElementHolder runes = new PackDecals(true);
        private final List<Mark> markings = new ArrayList<>();
        private final ElementHolder effect = new ElementHolder();
        private final ElementHolder iceFallback = new PackDecals(false);
        private final List<BlockDisplayElement> moving = new ArrayList<>();
        private final List<DummyTracker> wallShards = new ArrayList<>();
        private final List<DummyTracker> rising = new ArrayList<>();
        private final List<FlyingIce> flying = new ArrayList<>();
        private @Nullable ElementHolder secondWarning;
        private @Nullable ElementHolder secondRunes;
        private List<Vec3> followUp = List.of();
        private int age;
        private boolean released;
        private @Nullable MagicCircle focus;

        private record FlyingIce(@Nullable DummyTracker model, BlockDisplayElement fallback, ElementHolder holder) {
            void close() {
                if (model != null) {
                    model.close();
                }
                holder.removeElement(fallback);
            }
        }

        Cast(Pattern pattern, ExamRun run, Mob caster, List<ServerPlayer> players) {
            this.pattern = pattern;
            this.run = run;
            this.caster = caster;
            origin = caster.position();
            ServerPlayer target = players.stream().min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(caster))).orElseThrow();
            Vec3 offset = target.position().subtract(origin).multiply(1, 0, 1).normalize();
            direction = pattern == Pattern.WALL ? cardinal(offset)
                    : offset.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : offset;
            side = new Vec3(-direction.z, 0, direction.x);
            var shuffled = new ArrayList<>(players);
            Collections.shuffle(shuffled, new Random(caster.getRandom().nextLong()));
            marks = switch (pattern) {
                case PILLARS -> shuffled.subList(0, Math.min(4, (players.size() + 4) / 5)).stream()
                        .map(this::feet).toList();
                case SHOWER -> showerMarks(shuffled);
                default -> List.of();
            };
        }

        private Vec3 feet(ServerPlayer player) {
            return new Vec3(player.getX(), origin.y, player.getZ());
        }

        private List<Vec3> showerMarks(List<ServerPlayer> players) {
            int count = Math.min(8, (players.size() + 1) / 2);
            var points = new ArrayList<>(players.stream().map(this::feet).toList());
            var selected = new ArrayList<Vec3>(count);
            if (count > 0) {
                selected.add(points.removeFirst());
            }
            // Spread the warnings over the raid, even when some students are standing on the same tile.
            while (selected.size() < count) {
                Vec3 next = Collections.max(points, java.util.Comparator.comparingDouble(p -> selected.stream()
                        .mapToDouble(p::distanceToSqr).min().orElseThrow()));
                if (selected.stream().anyMatch(p -> p.distanceToSqr(next) < 4)) {
                    break;
                }
                selected.add(next);
                points.remove(next);
            }
            return List.copyOf(selected);
        }

        void warn() {
            switch (pattern) {
                case WAVE -> {
                    for (int s : new int[]{-2, 2}) {
                        line(warning, at(0, s), at(18, s), WARNING, .12f, .07f, 0);
                    }
                    line(warning, at(18, -2), at(18, 2), WARNING, .12f, .07f, 0);
                    for (int d = 3; d < 18; d += 3) {
                        line(warning, at(d - 1, -1), at(d, 0), WARNING, .09f, .06f, 0);
                        line(warning, at(d, 0), at(d - 1, 1), WARNING, .09f, .06f, 0);
                    }
                }
                case PILLARS -> marks.forEach(mark -> circle(warning, mark, 3, WARNING, 20, .14f));
                case RING -> {
                    circle(warning, origin, 10, WARNING, 32, .18f);
                    circle(warning, origin, 24, WARNING, 48, .20f);
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6;
                        line(warning, radial(origin, 14, a), radial(origin, 20, a + .07), WARNING, .12f, .07f, 0);
                    }
                }
                case WALL -> {
                    for (double forward : new double[]{-31, -15, 0, 15, 31}) {
                        for (double[] span : spans(forward)) {
                            line(warning, at(forward, span[0]), at(forward, span[1]), WARNING, .14f, .07f, 0);
                        }
                    }
                    for (double gap : new double[]{-GAP_CENTER, GAP_CENTER}) {
                        line(warning, at(-30, gap - GAP_HALF), at(30, gap - GAP_HALF),
                                Blocks.CONCRETE.cyan().defaultBlockState(), .11f, .06f, 0);
                        line(warning, at(-30, gap + GAP_HALF), at(30, gap + GAP_HALF),
                                Blocks.CONCRETE.cyan().defaultBlockState(), .11f, .06f, 0);
                    }
                }
                case BLADES -> {
                    for (int sign : new int[]{-1, 1}) {
                        for (int tick = 2; tick <= BLADE_TIME; tick += 2) {
                            line(warning, blade(tick - 2, sign), blade(tick, sign),
                                    tick <= 20 ? WARNING : RETURN_WARNING, .17f, .07f, 0);
                        }
                    }
                }
                case CROSS -> warnCross();
                case FRACTURE -> warnFracture();
                case SHOWER -> marks.forEach(at -> circle(warning, at, SHOWER_RADIUS, WARNING, 18, .16f));
            }
            switch (pattern) {
                case WAVE -> mark("lane", at(9, 0), Frame.ground(direction), 4 / .9f, 20, .7f);
                case PILLARS -> marks.forEach(at -> mark("locus", at, FLAT, 6 / .9f, 6 / .9f, .82f));
                case RING -> {
                    mark("band", origin, FLAT, 20 / .9f, 20 / .9f, .91f);
                    mark("band", origin, FLAT, 48 / .9f, 48 / .9f, .82f);
                }
                case WALL -> {
                    for (double forward : new double[]{-31, -15, 0, 15, 31}) {
                        for (double[] span : spans(forward)) {
                            ribbon("rail", at(forward, span[0]), at(forward, span[1]), .9f, .8f);
                        }
                    }
                    for (double gap : new double[]{-GAP_CENTER, GAP_CENTER}) {
                        ribbon("gap", at(-30, gap - GAP_HALF), at(30, gap - GAP_HALF), .85f, .66f);
                        ribbon("gap", at(-30, gap + GAP_HALF), at(30, gap + GAP_HALF), .85f, .66f);
                    }
                }
                case BLADES -> {
                    Frame floor = Frame.ground(direction);
                    mark("blades_out", at(11, 0), floor, 36, 26, .88f);
                    mark("blades_back", at(11, 0).add(0, .008, 0), floor, 36, 26, .7f);
                }
                case CROSS -> mark("cross", origin, Frame.ground(direction), 70 / .9f, 70 / .9f, .94f);
                case FRACTURE -> mark("fracture", origin, Frame.ground(direction), 70 / .9f, 70 / .9f, .98f);
                case SHOWER -> marks.forEach(at -> mark("locus", at, FLAT,
                        (float) (2 * SHOWER_RADIUS / .9), (float) (2 * SHOWER_RADIUS / .9), .94f));
            }
            focus = openFocus();
            charge(0);
            ChunkAttachment.of(warning, run.level(), origin);
            ChunkAttachment.of(runes, run.level(), origin);
            Targeting.sound(run.level(), caster.getEyePosition(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, .65f);
        }

        private MagicCircle openFocus() {
            Vec3 at = origin.add(0, 1.47, 0).add(direction.scale(1.15));
            return switch (pattern) {
                case WAVE -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 2.25f,
                        "emblem_glacies", 1, at.add(side.scale(.39)), direction);
                case PILLARS -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 2.65f,
                        "emblem_nivis", 1, at.add(0, -.4, 0), direction.scale(.55).add(0, .84, 0));
                case RING -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 3.5f,
                        "emblem_hiems", 2, origin.add(0, .7, 0), new Vec3(0, 1, 0));
                case WALL -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 3.05f,
                        "emblem_aegis", 2, at, direction.add(0, .12, 0));
                case BLADES -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 2.75f,
                        "emblem_frigor", 2, at, direction.add(0, .35, 0));
                case CROSS -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 3.1f,
                        "emblem_glacies", 2, at, direction);
                case FRACTURE -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 3.7f,
                        "emblem_hiems", 2, origin.add(0, .85, 0), new Vec3(0, 1, 0));
                case SHOWER -> MagicCircle.fixed(run.level(), caster, SpellElement.FROST, 2.85f,
                        "emblem_nivis", 2, at.add(0, .24, 0), direction.scale(.45).add(0, .9, 0));
            };
        }

        private void warnCross() {
            double f = Math.sqrt(WALK_RADIUS * WALK_RADIUS - CROSS_HALF_WIDTH * CROSS_HALF_WIDTH);
            for (double s : new double[]{-CROSS_HALF_WIDTH, CROSS_HALF_WIDTH}) {
                line(warning, at(-f, s), at(f, s), WARNING, .17f, .07f, 0);
                line(warning, at(s, -f), at(s, f), WARNING, .17f, .07f, 0);
            }
        }

        private void warnFracture() {
            for (int sector = 0; sector < 8; sector += 2) {
                double start = sector * Math.PI / 4;
                double end = start + Math.PI / 4;
                line(warning, sectorPoint(FRACTURE_SAFE_RADIUS, start), sectorPoint(WALK_RADIUS, start), WARNING, .17f, .07f, 0);
                line(warning, sectorPoint(FRACTURE_SAFE_RADIUS, end), sectorPoint(WALK_RADIUS, end), WARNING, .17f, .07f, 0);
                for (int i = 0; i < 9; i++) {
                    double from = start + (end - start) * i / 9;
                    double to = start + (end - start) * (i + 1) / 9;
                    line(warning, sectorPoint(WALK_RADIUS, from), sectorPoint(WALK_RADIUS, to), WARNING, .14f, .07f, 0);
                }
                line(warning, sectorPoint(FRACTURE_SAFE_RADIUS, start), sectorPoint(FRACTURE_SAFE_RADIUS, end), WARNING, .14f, .07f, 0);
            }
        }

        private Vec3 sectorPoint(double radius, double angle) {
            return at(radius * Math.cos(angle), radius * Math.sin(angle));
        }

        void charge(int ticks) {
            float progress = Math.clamp(ticks / (float) pattern.windup, 0f, 1f);
            if (focus != null) {
                focus.setProgress(progress);
            }
            float beat = .78f + .22f * Ease.outCubic(progress) + .06f * (float) Math.sin(ticks * .35);
            for (Mark mark : markings) {
                mark.layer().pose(mark.offset(), mark.frame().orientation(), 0, mark.width(), mark.height(),
                        Math.min(1, mark.alpha() * beat));
            }
            runes.tick();
        }

        private void ribbon(String name, Vec3 a, Vec3 b, float width, float alpha) {
            Vec3 vector = b.subtract(a);
            Vec3 across = vector.normalize();
            Frame frame = Frame.ground(new Vec3(across.z, 0, -across.x));
            mark(name, a.lerp(b, .5), frame, (float) vector.length() / .96f, width, alpha);
        }

        private void mark(String name, Vec3 at, Frame frame, float width, float height, float alpha) {
            var layer = SpriteLayer.plane(Sprite.get("andlist_warning_" + name), 0xFFFFFF, 2).addTo(runes);
            markings.add(new Mark(layer, at.subtract(origin).add(0, .06, 0), frame, width, height, alpha));
        }

        private void showFollowUp() {
            secondWarning = new PackDecals(false);
            secondRunes = new PackDecals(true);
            float size = (float) (2 * SHOWER_RADIUS / .9);
            for (Vec3 at : followUp) {
                circle(secondWarning, at, SHOWER_RADIUS, WARNING, 18, .16f);
                SpriteLayer.plane(Sprite.get("andlist_warning_locus"), 0xFFFFFF, 2).addTo(secondRunes)
                        .pose(at.subtract(origin).add(0, .06, 0), FLAT.orientation(), 0, size, size, .92f);
            }
            ChunkAttachment.of(secondWarning, run.level(), origin);
            ChunkAttachment.of(secondRunes, run.level(), origin);
            Targeting.sound(run.level(), origin, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.25f);
        }

        private void hideFollowUp() {
            if (secondWarning != null) {
                secondWarning.destroy();
                secondWarning = null;
            }
            if (secondRunes != null) {
                secondRunes.destroy();
                secondRunes = null;
            }
        }

        void release() {
            warning.destroy();
            runes.destroy();
            if (focus != null) {
                focus.release(false);
            }
            released = true;
            Targeting.sound(run.level(), origin, SoundEvents.GLASS_BREAK, 1.7f, .74f);
            switch (pattern) {
                case WAVE -> {
                    for (int i = 2; i <= 18; i += 4) {
                        impact(at(i, 0), 2);
                        spire(at(i, 0), 1.9f, 1.1f);
                    }
                    for (int i = -1; i <= 1; i++) {
                        line(effect, at(0, i * 1.2), at(18, i * 1.2), ICE, .22f, .38f + (i == 0 ? .25f : 0), 0);
                    }
                }
                case PILLARS -> {
                    for (Vec3 mark : marks) {
                        impact(mark, 3);
                        spire(mark, 1.0f, 4.2f);
                        spire(mark.add(.82, 0, .5), .55f, 2);
                        spire(mark.add(-.7, 0, -.73), .55f, 2.6f);
                    }
                }
                case RING -> {
                    Burst.shockwave(run.level(), origin, SpellElement.FROST, 24, FLAT);
                    for (int i = 0; i < 18; i++) {
                        double angle = i * Math.PI / 9;
                        Vec3 point = radial(origin, 17 + 4 * (i % 3), angle);
                        spire(point, .65f, 1.5f + i % 3 * .4f);
                    }
                }
                case WALL -> {
                    for (int i = 0; i < 6; i++) {
                        var part = display(i % 2 == 0 ? ICE : CRYSTAL, 1);
                        moving.add(part);
                        effect.addElement(part);
                    }
                    for (int index = 0; index < 9; index++) {
                        var shard = FrostModels.show(FrostModels.SHARD, run.level(), origin.add(0, -8, 0),
                                .67f, ModelRotation.EMPTY, false);
                        if (shard == null) {
                            break;
                        }
                        wallShards.add(shard);
                    }
                    move(0);
                }
                case BLADES -> {
                    for (int sign : new int[]{-1, 1}) {
                        Vec3 start = blade(0, sign);
                        launchIce(start.add(0, .75, 0), blade(1, sign).subtract(start), .58f);
                    }
                }
                case CROSS -> {
                    line(effect, at(-34, 0), at(34, 0), ICE, 1.7f, .75f, 0);
                    line(effect, at(0, -34), at(0, 34), ICE, 1.7f, .75f, .04);
                    for (int offset : new int[]{-29, -19, -9, 9, 19, 29}) {
                        impact(at(offset, 0), 2.1f);
                        impact(at(0, offset), 2.1f);
                        spire(at(offset, 0), 1.45f, 1.7f);
                        spire(at(0, offset), 1.45f, 1.7f);
                    }
                }
                case FRACTURE -> {
                    for (int sector = 0; sector < 8; sector += 2) {
                        double angle = (sector + .5) * Math.PI / 4;
                        line(effect, sectorPoint(5, angle), sectorPoint(34, angle), CRYSTAL, .65f, .48f, 0);
                        for (int radius : new int[]{9, 18, 27, 33}) {
                            Vec3 pos = sectorPoint(radius, angle + .14 * (radius % 2 == 0 ? 1 : -1));
                            spire(pos, 1.3f, 2.7f);
                            impact(pos, 2.9f);
                        }
                    }
                }
                case SHOWER -> startFall(marks);
            }
            ChunkAttachment.of(effect, run.level(), origin);
            ChunkAttachment.of(iceFallback, run.level(), origin);
            if (instant()) {
                damage(0);
            }
        }

        // The active phase owns moving hitboxes even after Sigil's windup has completed.
        boolean tick() {
            if (!released) {
                return false;
            }
            age++;
            if (pattern == Pattern.WALL || pattern == Pattern.BLADES) {
                move(age);
                effect.tick();
                iceFallback.tick();
                damage(age);
            } else if (pattern == Pattern.SHOWER) {
                tickShower();
            } else if (age == 12) {
                rising.forEach(FrostModels::retract);
            }
            return age >= switch (pattern) {
                case WALL -> WALL_TIME;
                case BLADES -> BLADE_TIME;
                case SHOWER -> SECOND_IMPACT + 8;
                default -> 20;
            };
        }

        boolean instant() {
            return pattern != Pattern.WALL && pattern != Pattern.BLADES && pattern != Pattern.SHOWER;
        }

        int livingPlayers() {
            return run.alivePlayers().size();
        }

        private void startFall(List<Vec3> strikes) {
            for (Vec3 at : strikes) {
                launchIce(at.add(0, 9.45, 0), new Vec3(0, -1, 0), .62f);
            }
        }

        private void fall(List<Vec3> strikes, int ticks) {
            double lift = 8.5 * (1 - Math.pow(ticks / (double) FALL_TICKS, 1.55));
            for (int i = 0; i < strikes.size(); i++) {
                Vec3 at = strikes.get(i);
                Vec3 spin = new Vec3(Math.cos((ticks + i) * .37) * .15, -1, Math.sin((ticks + i) * .37) * .15);
                poseFlight(flying.get(i), at.add(0, lift + .95, 0), spin, .58f, 1.8f);
            }
            effect.tick();
            iceFallback.tick();
        }

        private void land(List<Vec3> strikes) {
            clearFlight();
            strikes.forEach(at -> impact(at, (float) SHOWER_RADIUS));
            Targeting.sound(run.level(), origin, SoundEvents.GLASS_BREAK, 1.7f, .82f);
            damage(age);
        }

        private void tickShower() {
            if (age < FALL_TICKS) {
                fall(marks, age);
            } else if (age == FALL_TICKS) {
                land(marks);
                followUp = showerMarks(run.alivePlayers());
                showFollowUp();
            } else if (age == SECOND_FALL) {
                hideFollowUp();
                hit.clear();
                startFall(followUp);
            } else if (age > SECOND_FALL && age < SECOND_IMPACT) {
                fall(followUp, age - SECOND_FALL);
            } else if (age == SECOND_IMPACT) {
                land(followUp);
            }
        }

        boolean released() {
            return released;
        }

        boolean bladesTurningBack() {
            return pattern == Pattern.BLADES && age == BLADE_TIME / 2;
        }

        boolean showerDropsAgain() {
            return pattern == Pattern.SHOWER && age == SECOND_FALL && !followUp.isEmpty();
        }

        List<Vec3> secondVolley() {
            return followUp;
        }

        private void move(int tick) {
            if (pattern == Pattern.WALL) {
                double forward = wallAt(tick);
                var strips = spans(forward);
                for (int i = 0; i < moving.size(); i++) {
                    if (i / 2 >= strips.size()) {
                        moving.get(i).setScale(new Vector3f());
                        continue;
                    }
                    double[] strip = strips.get(i / 2);
                    pose(moving.get(i), at(forward, strip[0]), at(forward, strip[1]),
                            i % 2 == 0 ? .8f : .48f, i % 2 == 0 ? 2.6f : 1.25f, i % 2 == 0 ? .05 : 2.65);
                }
                for (int i = 0; i < wallShards.size(); i++) {
                    int stripIndex = i / 3;
                    Vec3 center = origin.add(0, -8, 0);
                    if (stripIndex < strips.size()) {
                        double[] strip = strips.get(stripIndex);
                        double across = strip[0] + (strip[1] - strip[0]) * ((i % 3 + 1) / 4d);
                        center = at(forward, across).add(0, 2.7 + (i % 2) * .22, 0);
                    }
                    FrostModels.move(wallShards.get(i), run.level(), center, direction.scale(.23).add(0, 1, 0));
                }
            } else {
                for (int i = 0; i < 2; i++) {
                    int sign = i == 0 ? -1 : 1;
                    Vec3 now = blade(tick, sign);
                    Vec3 tangent = blade(tick + (tick < BLADE_TIME ? 1 : -1), sign).subtract(now).normalize();
                    poseFlight(flying.get(i), now.add(0, .75, 0), tangent, .62f, .88f);
                }
            }
        }

        private void launchIce(Vec3 position, Vec3 heading, float scale) {
            var model = FrostModels.show(FrostModels.SHARD, run.level(), position, scale, FrostModels.aim(heading), false);
            var flight = new FlyingIce(model, display(ICE, 1), model == null ? effect : iceFallback);
            poseFlight(flight, position, heading, .58f, heading.y < -.5 ? 1.8f : .88f);
            flight.holder().addElement(flight.fallback());
            flying.add(flight);
        }

        private void poseFlight(FlyingIce flight, Vec3 position, Vec3 heading, float width, float height) {
            if (flight.model() != null) {
                FrostModels.move(flight.model(), run.level(), position, heading);
            }
            Vec3 along = heading.y < -.5 ? new Vec3(.38, 0, .22) : heading.scale(.85);
            pose(flight.fallback(), position.subtract(along), position.add(along), width, height, -height / 2);
        }

        private void clearFlight() {
            flying.forEach(FlyingIce::close);
            flying.clear();
        }

        private void damage(int tick) {
            for (ServerPlayer p : run.alivePlayers()) {
                Vec3 pos = p.position();
                Vec3 delta = pos.subtract(origin);
                if (Math.abs(delta.y) > (pattern == Pattern.WALL ? 3.9 : 3) || hit.contains(p.getUUID())) {
                    continue;
                }
                double f = delta.dot(direction), s = delta.dot(side);
                boolean inside = switch (pattern) {
                    case WAVE -> f >= 0 && f <= 18 && Math.abs(s) <= 2;
                    case PILLARS -> marks.stream().anyMatch(mark -> horizontalSq(pos, mark) <= 9);
                    case RING -> {
                        double d = f * f + s * s;
                        yield d >= 100 && d <= 576;
                    }
                    case WALL -> wallHits(f, s, tick);
                    case BLADES -> bladeHits(pos, tick, -1) || bladeHits(pos, tick, 1);
                    case CROSS -> crossHits(f, s);
                    case FRACTURE -> fractureHits(f, s);
                    case SHOWER -> (tick == FALL_TICKS ? marks : followUp).stream()
                            .anyMatch(mark -> horizontalSq(pos, mark) <= SHOWER_RADIUS * SHOWER_RADIUS);
                };
                if (!inside) {
                    continue;
                }
                hit.add(p.getUUID());
                if (run.hurt(p, caster, pattern.damage)) {
                    if (pattern == Pattern.WAVE) {
                        Statuses.chill(caster, p, 1);
                    } else if (pattern == Pattern.PILLARS) {
                        Statuses.freeze(caster, p, 16, false, 0);
                    }
                }
            }
        }

        private boolean bladeHits(Vec3 player, int tick, int sign) {
            return segmentDistanceSq(player, blade(tick - 1, sign), blade(tick, sign)) <= 1.15 * 1.15;
        }

        Vec3 blade(int tick, int sign) {
            double t = Math.clamp(tick, 0, BLADE_TIME) / (double) BLADE_TIME;
            return at(22 * Math.sin(t * Math.PI), sign * (11 * Math.sin(t * Math.PI) + 6 * Math.sin(t * 2 * Math.PI)));
        }

        private Vec3 at(double forward, double across) {
            return origin.add(direction.scale(forward)).add(side.scale(across));
        }

        private void circle(ElementHolder holder, Vec3 center, double radius, BlockState state, int count, float width) {
            for (int i = 0; i < count; i++) {
                line(holder, radial(center, radius, 2 * Math.PI * i / count),
                        radial(center, radius, 2 * Math.PI * (i + 1) / count), state, width, .07f, 0);
            }
        }

        private void impact(Vec3 pos, float radius) {
            Burst.spawn(run.level(), pos.add(0, .12, 0), SpellElement.FROST, radius, FLAT);
            run.level().sendParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y + 1, pos.z, 12, .5, .8, .5, .06);
        }

        private void spire(Vec3 pos, float width, float height) {
            boolean low = height < 1.45f;
            float scale = low ? width / 2.4f : height / 3.1f;
            var orientation = new ModelRotation(0, Math.floorMod(pos.hashCode(), 360));
            var model = FrostModels.show(low ? FrostModels.SMALL_SPIKE : FrostModels.SPIKE,
                    run.level(), pos, scale, orientation, true);
            ElementHolder fallback = model == null ? effect : iceFallback;
            if (model != null) {
                rising.add(model);
            }
            line(fallback, pos.add(-width / 2, 0, 0), pos.add(width / 2, 0, 0), ICE, width, height, 0);
            line(fallback, pos.add(-width * .31, 0, 0), pos.add(width * .31, 0, 0), CRYSTAL, width * .62f, height * .25f, height);
        }

        private void line(ElementHolder holder, Vec3 a, Vec3 b, BlockState block, float width, float height, double lift) {
            var part = display(block, 0);
            pose(part, a, b, width, height, lift);
            holder.addElement(part);
        }

        private void pose(BlockDisplayElement part, Vec3 a, Vec3 b, float width, float height, double lift) {
            Vec3 vector = b.subtract(a);
            Quaternionf rotation = new Quaternionf().rotateY((float) -Math.atan2(vector.z, vector.x));
            part.setOffset(a.subtract(origin).add(0, lift + .04, 0));
            part.setLeftRotation(rotation);
            part.setScale(new Vector3f((float) vector.horizontalDistance(), height, width));
            part.setTranslation(rotation.transform(new Vector3f(0, 0, -width / 2)));
            part.startInterpolation();
        }

        @Override
        public void close() {
            warning.destroy();
            runes.destroy();
            hideFollowUp();
            clearFlight();
            rising.forEach(DummyTracker::close);
            wallShards.forEach(DummyTracker::close);
            effect.destroy();
            iceFallback.destroy();
            if (focus != null) {
                focus.discard();
            }
        }
    }

    static boolean crossHits(double forward, double side) {
        return forward * forward + side * side <= WALK_RADIUS * WALK_RADIUS
                && Math.min(Math.abs(forward), Math.abs(side)) <= CROSS_HALF_WIDTH;
    }

    static boolean fractureHits(double forward, double side) {
        double distance = forward * forward + side * side;
        int sector = (int) Math.floor(Math.atan2(side, forward) / (Math.PI / 4));
        return distance >= FRACTURE_SAFE_RADIUS * FRACTURE_SAFE_RADIUS && distance <= WALK_RADIUS * WALK_RADIUS
                && (sector & 1) == 0;
    }

    private record Mark(SpriteLayer layer, Vec3 offset, Frame frame, float width, float height, float alpha) {}

    private static final class PackDecals extends ElementHolder {
        private final boolean required;

        PackDecals(boolean required) {
            this.required = required;
        }

        @Override
        public boolean startWatching(ServerGamePacketListenerImpl listener) {
            return AndlistModel.hasPack(listener.getPlayer()) == required && super.startWatching(listener);
        }
    }

    private static BlockDisplayElement display(BlockState block, int interpolation) {
        var part = new BlockDisplayElement(block);
        part.setBrightness(new Brightness(15, 15));
        part.setInterpolationDuration(interpolation);
        part.setTeleportDuration(interpolation);
        part.setViewRange(2);
        return part;
    }

    static double wallAt(int tick) {
        return -WALL_RANGE + 2 * WALL_RANGE * tick / WALL_TIME;
    }

    static boolean wallHits(double f, double side, int tick) {
        if (Math.abs(side) > WALK_RADIUS || Math.abs(Math.abs(side) - GAP_CENTER) <= GAP_HALF
                || f < wallAt(tick - 1) - .55 || f > wallAt(tick) + .55) {
            return false;
        }
        return f * f + side * side <= WALK_RADIUS * WALK_RADIUS;
    }

    private static List<double[]> spans(double f) {
        double edge = Math.sqrt(WALK_RADIUS * WALK_RADIUS - f * f);
        List<double[]> spans = new ArrayList<>(3);
        for (double[] strip : new double[][]{{-edge, -GAP_CENTER - GAP_HALF},
                {Math.max(-edge, -GAP_CENTER + GAP_HALF), Math.min(edge, GAP_CENTER - GAP_HALF)},
                {GAP_CENTER + GAP_HALF, edge}}) {
            if (strip[0] < strip[1]) {
                spans.add(strip);
            }
        }
        return spans;
    }

    private static Vec3 cardinal(Vec3 facing) {
        return Math.abs(facing.x) > Math.abs(facing.z) ? new Vec3(Math.copySign(1, facing.x), 0, 0)
                : new Vec3(0, 0, Math.copySign(1, facing.z));
    }

    private static Vec3 radial(Vec3 center, double radius, double a) {
        return center.add(radius * Math.cos(a), 0, radius * Math.sin(a));
    }

    private static double horizontalSq(Vec3 a, Vec3 b) {
        return a.subtract(b).horizontalDistanceSqr();
    }

    static double segmentDistanceSq(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 v = b.subtract(a).multiply(1, 0, 1);
        double n = v.lengthSqr();
        double t = n == 0 ? 0 : Math.clamp(point.subtract(a).dot(v) / n, 0, 1);
        return horizontalSq(point, a.add(v.scale(t)));
    }

    private AndlistPatterns() {
    }
}
