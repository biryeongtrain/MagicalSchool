package kim.biryeong.minigame.exam;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.exam.AndlistPatterns.Cast;
import kim.biryeong.minigame.exam.AndlistPatterns.Pattern;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Brightness;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.zuttomae.sigil.api.skill.Skill;
import org.zuttomae.sigil.api.skill.registry.SkillRegistries;
import org.zuttomae.sigil.api.skill.duration.SkillDurationProvider;
import org.zuttomae.sigil.api.skill.state.SkillStateFactory;

final class AndlistFight {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private static final net.minecraft.resources.Identifier SOURCE = MagicalSchoolMagic.id("andlist");
    private static final int SHIELD_FACES = 6;
    private static final double FACE_ANGLE = Math.TAU / SHIELD_FACES;

    private static final List<Holder.Reference<Skill<Pattern>>> SPELLS = java.util.Arrays.stream(Pattern.values())
            .map(AndlistFight::registerSpell).toList();
    private static final List<Pattern> OPENING = List.of(Pattern.WAVE, Pattern.PILLARS, Pattern.RING, Pattern.CROSS);
    private static final List<Pattern> AFTER_SHIELD = List.of(Pattern.WALL, Pattern.BLADES, Pattern.FRACTURE, Pattern.SHOWER);

    private final ExamEntities.Andlist mob;
    private final AndlistModel model;
    private final List<Crystal> crystals = new ArrayList<>();
    private final Deque<Pattern> queue = new ArrayDeque<>(OPENING);
    private @Nullable Cast cast;
    private @Nullable Pattern last;
    private int nextAttack;
    private int deathAt = -1;
    private boolean phaseTwo;

    private record Crystal(ExamEntities.SealStone mob, ElementHolder display) {
        void close() {
            display.destroy();
            mob.discard();
        }
    }

    static void register() {
        AndlistModel.register();
    }

    private static Holder.Reference<Skill<Pattern>> registerSpell(Pattern pattern) {
        return Registry.registerForHolder(SkillRegistries.SKILL,
                MagicalSchoolMagic.id("andlist_" + pattern.name().toLowerCase(java.util.Locale.ROOT)),
                Skill.<Pattern>builder()
                        .setStateFactory(SkillStateFactory.alwaysOk(_ -> pattern))
                        .setDurationProvider(SkillDurationProvider.constant(pattern.windup))
                        .setStartBehavior(i -> {
                            if (i.getSource() instanceof ExamEntities.Andlist mob && mob.fight != null) {
                                mob.fight.windup();
                            }
                        })
                        .setTickBehavior(i -> {
                            if (i.getSource() instanceof ExamEntities.Andlist mob && mob.fight != null && mob.fight.cast != null) {
                                mob.fight.cast.charge(i.getElapsedTicks());
                            }
                        })
                        .setCompleteBehavior(i -> {
                            if (i.getSource() instanceof ExamEntities.Andlist mob && mob.fight != null) {
                                mob.fight.releaseSpell();
                            }
                        })
                        .setEndBehavior(i -> {
                            if (i.getSource() instanceof ExamEntities.Andlist mob && mob.fight != null) {
                                mob.fight.endSigil();
                            }
                        }).build());
    }

    AndlistFight(ExamEntities.Andlist mob, int now) {
        this.mob = mob;
        this.model = new AndlistModel(mob);
        nextAttack = now + 60;
        mob.fight = this;
        for (var spell : SPELLS) {
            mob.getSkillContainer().addTransientSkill(spell, SOURCE);
        }
    }

    void hold(int ticks) {
        nextAttack += ticks;
    }

    boolean shielded() {
        return !phaseTwo && mob.getHealth() <= mob.getMaxHealth() / 2 || !crystals.isEmpty();
    }

    String status() {
        return crystals.isEmpty() ? "" : "얼음 결정 " + crystals.size();
    }

    void track(List<ServerPlayer> viewers) {
        model.track(viewers);
    }

    void tick(ExamRun run, int now, List<ServerPlayer> players, boolean stunned) {
        if (!phaseTwo && shielded()) {
            if (players.isEmpty()) {
                return;
            }
            cancel();
            if (!raiseShield(run, players.size())) {
                return;
            }
            phaseTwo = true;
            queue.clear();
            queue.addAll(AFTER_SHIELD);
        }
        if (!crystals.isEmpty()) {
            crystals.removeIf(crystal -> {
                if (crystal.mob().isAlive()) {
                    return false;
                }
                Vec3 at = crystal.mob().position();
                crystal.close();
                Burst.spawn(run.level(), at.add(0, .7, 0), SpellElement.FROST, 2.6f, FLAT);
                Targeting.sound(run.level(), at, SoundEvents.AMETHYST_BLOCK_BREAK, 1.4f, 1.05f);
                return true;
            });
            if (crystals.isEmpty()) {
                mob.passHalfHealth();
                model.play("shield_break");
                Burst.shockwave(run.level(), mob.position(), SpellElement.FROST, 8, FLAT);
                Targeting.sound(run.level(), mob.position(), SoundEvents.GLASS_BREAK, 1.8f, .66f);
                if (!players.isEmpty()) {
                    run.summonPenguins(players.size());
                }
                nextAttack = now + 50;
            }
            return;
        }
        if (stunned) {
            cancel();
            nextAttack = now + 50;
            return;
        }
        if (cast != null) {
            boolean finished = cast.tick();
            if (cast.bladesTurningBack()) {
                model.play("blades_return");
            } else if (cast.showerDropsAgain()) {
                model.play("shower_release");
            }
            if (finished) {
                if (!cast.instant()) {
                    nextAttack = now + recovery(players.size());
                }
                cast.close();
                cast = null;
            }
            return;
        }
        if (players.isEmpty() || now < nextAttack) {
            return;
        }
        if (queue.isEmpty()) {
            var shuffled = new ArrayList<>(phaseTwo ? List.of(Pattern.values()) : OPENING);
            Collections.shuffle(shuffled, new Random(mob.getRandom().nextLong()));
            if (shuffled.getFirst() == last) {
                Collections.swap(shuffled, 0, 1);
            }
            queue.addAll(shuffled);
        }
        Pattern pattern = queue.getFirst();
        cast = new Cast(pattern, run, mob, players);
        if (mob.getSkillManager().castSkill(SPELLS.get(pattern.ordinal()))
                instanceof org.zuttomae.sigil.api.skill.SkillResponse.Failure) {
            cancel();
            nextAttack = now + 10;
            return;
        }
        queue.removeFirst();
        last = pattern;
    }

    private void windup() {
        if (cast != null) {
            Vec3 facing = cast.direction;
            model.face((float) Math.toDegrees(Math.atan2(-facing.x, facing.z)));
            mob.castPose(true);
            model.play(animation(cast.pattern, "_raise"));
            cast.warn();
        }
    }

    private void releaseSpell() {
        if (cast != null && mob.isAlive() && !shielded()) {
            mob.castPose(false);
            model.play(animation(cast.pattern, "_release"));
            cast.release();
            if (cast.instant()) {
                nextAttack = mob.level().getServer().getTickCount() + recovery(cast.livingPlayers());
            }
        }
    }

    static int recovery(int players) {
        return Math.clamp(54 - players, 35, 50);
    }

    private static String animation(Pattern pattern, String suffix) {
        return pattern.name().toLowerCase(java.util.Locale.ROOT) + suffix;
    }

    private void endSigil() {
        mob.castPose(false);
    }

    private boolean raiseShield(ExamRun run, int players) {
        int count = players >= 10 ? 3 : players >= 5 ? 2 : 1;
        int health = 35 + 10 * ((players + count - 1) / count);
        int facesPerCrystal = SHIELD_FACES / count;
        Vec3 center = mob.position();
        for (int firstFace = 0; firstFace < SHIELD_FACES; firstFace += facesPerCrystal) {
            double angle = (firstFace + (facesPerCrystal - 1) * .5) * FACE_ANGLE;
            Vec3 offset = count == 1 ? Vec3.ZERO : shieldOffset(angle, .88);
            Vec3 at = center.add(offset);
            var crystal = ExamEntities.SEAL_STONE.create(run.level(), EntitySpawnReason.MOB_SUMMONED);
            if (crystal == null) {
                break;
            }
            crystal.snapTo(at.x, at.y, at.z, 0, 0);
            crystal.addTag(Foe.TAG);
            crystal.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, MobEffectInstance.INFINITE_DURATION,
                    0, false, false, false));
            crystal.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
            crystal.setHealth(health);
            if (!run.level().addFreshEntity(crystal)) {
                break;
            }
            crystals.add(new Crystal(crystal, crystalDisplay(crystal, offset, firstFace, facesPerCrystal)));
        }
        if (crystals.size() != count) {
            MinigameTemplate.LOGGER.error("Andlist: spawned {} of {} ice crystals", crystals.size(), count);
            run.failEncounter();
            return false;
        }
        model.play("shield");
        Burst.shockwave(run.level(), mob.position(), SpellElement.FROST, 10, FLAT);
        Targeting.sound(run.level(), mob.position(), SoundEvents.BEACON_ACTIVATE, 1.6f, 1.4f);
        return true;
    }

    private static Vec3 shieldOffset(double angle, double radius) {
        return new Vec3(Math.sin(angle) * radius, 0, Math.cos(angle) * radius);
    }

    private static ElementHolder crystalDisplay(ExamEntities.SealStone mob, Vec3 offset, int firstFace, int faceCount) {
        var holder = new ElementHolder();
        for (int face = firstFace; face < firstFace + faceCount; face++) {
            double angle = face * FACE_ANGLE;
            var facing = new Quaternionf().rotationY((float) angle);
            Vec3 middle = shieldOffset(angle, 1.05).subtract(offset);
            Vec3 crown = shieldOffset(angle, .81).subtract(offset);
            Vec3 foot = shieldOffset(angle, .94).subtract(offset);
            crystalPart(holder, Blocks.STAINED_GLASS.lightBlue().defaultBlockState(), middle.add(0, 1.25, 0),
                    new Vector3f(1.21f, 1.70f, .12f), facing);
            crystalPart(holder, Blocks.STAINED_GLASS.cyan().defaultBlockState(), crown.add(0, 2.49, 0),
                    new Vector3f(.96f, .92f, .12f), new Quaternionf(facing).rotateX(-.54f));
            crystalPart(holder, Blocks.BLUE_ICE.defaultBlockState(), foot.add(0, .26, 0),
                    new Vector3f(1.13f, .59f, .17f), new Quaternionf(facing).rotateX(.43f));
            Vec3 seam = middle.add(new Vec3(Math.cos(angle), 0, -Math.sin(angle)).scale(.54));
            crystalPart(holder, Blocks.PACKED_ICE.defaultBlockState(), seam.add(0, 1.22, 0),
                    new Vector3f(.10f, 1.52f, .18f), new Quaternionf(facing).rotateZ(.10f));
        }
        EntityAttachment.of(holder, mob);
        return holder;
    }

    private static void crystalPart(ElementHolder holder, BlockState state, Vec3 center, Vector3f scale, Quaternionf facing) {
        var part = new BlockDisplayElement(state);
        part.setTranslation(center.toVector3f().sub(facing.transform(new Vector3f(scale).mul(.5f))));
        part.setScale(scale);
        part.setLeftRotation(facing);
        part.setBrightness(new Brightness(15, 15));
        holder.addElement(part);
    }

    boolean deathAnimationDone(int now) {
        if (deathAt < 0) {
            deathAt = now;
            cancel();
            if (!model.play("defeat")) {
                return true;
            }
        }
        return now - deathAt >= 30;
    }

    @Nullable Cast activeCast() {
        return cast;
    }

    void cancel() {
        mob.getSkillManager().terminateCasting();
        if (cast != null) {
            cast.close();
            cast = null;
        }
        model.stopCast();
    }

    void close() {
        cancel();
        mob.getSkillContainer().removeSkills(SOURCE);
        model.close();
        crystals.forEach(Crystal::close);
        crystals.clear();
        mob.fight = null;
    }
}
