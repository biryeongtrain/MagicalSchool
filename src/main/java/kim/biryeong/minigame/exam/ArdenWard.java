package kim.biryeong.minigame.exam;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Targeting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Brightness;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Kill the marked stones once to remove Arden's protection for the rest of the fight. */
final class ArdenWard {
    private static final Frame FLAT = Frame.facing(new Vec3(0, 1, 0));
    private final List<Stone> stones = new ArrayList<>();
    private boolean started;
    private boolean broken;

    private record Stone(ExamEntities.SealStone entity, ElementHolder visuals) {
        void discard() {
            visuals.destroy();
            entity.discard();
        }
    }

    boolean active() {
        return !broken;
    }

    String barStatus() {
        return started ? "봉인석 " + stones.size() + "개" : "봉인";
    }

    /** Returns true on the tick that the last stone breaks. */
    boolean tick(ExamRun run, Boss boss) {
        if (broken) {
            return false;
        }
        if (!started) {
            started = true;
            spawnStones(run, boss.hall);
        }
        for (Iterator<Stone> each = stones.iterator(); each.hasNext();) {
            Stone stone = each.next();
            if (!stone.entity().isAlive()) {
                Vec3 at = stone.entity().position();
                stone.discard();
                each.remove();
                Burst.spawn(run.level(), at.add(0, 1, 0), SpellElement.LIGHT, 2.2f, FLAT);
                Targeting.sound(run.level(), at, SoundEvents.AMETHYST_BLOCK_BREAK, 1.2f, 0.8f);
            }
        }
        if (!stones.isEmpty()) {
            return false;
        }
        broken = true;
        run.broadcastTitle(Component.literal("봉인 해제").withColor(0x9BF0BA), Component.empty(), 5, 35, 10);
        Burst.shockwave(run.level(), boss.mob.position().add(0, 0.2, 0), SpellElement.LIGHT, 8, FLAT);
        Targeting.sound(run.level(), boss.mob.position(), SoundEvents.BEACON_DEACTIVATE, 1.5f, 0.75f);
        return true;
    }

    private void spawnStones(ExamRun run, RunMap.BossHall hall) {
        int players = Math.max(1, run.playerCount());
        int count = Math.min(hall.runes().size(), players >= 10 ? 3 : players >= 5 ? 2 : 1);
        float health = 35 + 10 * ((players + count - 1) / count);
        Vec3 entry = hall.spawns().get(hall.spawns().size() / 2).pos();
        List<Vec3> positions = new ArrayList<>(hall.runes());
        positions.sort(Comparator.comparingDouble(at -> at.distanceToSqr(entry)));
        for (Vec3 at : positions.subList(0, count)) {
            ExamEntities.SealStone stone = ExamEntities.SEAL_STONE.create(run.level(), EntitySpawnReason.MOB_SUMMONED);
            if (stone == null) {
                continue;
            }
            stone.snapTo(at.x, at.y, at.z, 0, 0);
            stone.setPersistenceRequired();
            stone.addTag(Foe.TAG);
            stone.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, MobEffectInstance.INFINITE_DURATION,
                    0, false, false, false));
            stone.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
            stone.setHealth(health);
            if (run.level().addFreshEntity(stone)) {
                stones.add(new Stone(stone, display(stone)));
            }
        }
    }

    private static ElementHolder display(ExamEntities.SealStone stone) {
        var holder = new ElementHolder();
        block(holder, Blocks.CHISELED_TUFF.defaultBlockState(), 0, 1.4f, 0.45f, 11);
        block(holder, Blocks.CRYING_OBSIDIAN.defaultBlockState(), 0.45f, 1.2f, 1.65f, 12);
        block(holder, Blocks.AMETHYST_BLOCK.defaultBlockState(), 2.1f, 0.94f, 0.6f, 15);
        Labels.line(holder, Component.literal("봉인석").withColor(0xFFE0A8), 1.1f, 3, 0x9C181017);
        EntityAttachment.of(holder, stone);
        return holder;
    }

    private static void block(ElementHolder holder, BlockState state, float y, float width, float height, int light) {
        var part = new BlockDisplayElement(state);
        part.setTranslation(new Vector3f(-width / 2, y, -width / 2));
        part.setScale(new Vector3f(width, height, width));
        part.setBrightness(new Brightness(light, light));
        holder.addElement(part);
    }

    void discard() {
        stones.forEach(Stone::discard);
        stones.clear();
    }
}
