package kim.biryeong.minigame.exam;

import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpellElement;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.spell.Burst;
import kim.biryeong.minigame.magic.spell.Projectile;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.status.Statuses;
import kr.toxicity.model.api.tracker.DummyTracker;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class FrostBolt extends Projectile {
    private static final SpellElement FROST = SpellElement.FROST;
    private final ExamRun run;
    private final Mob penguin;
    private final boolean elite;
    private final SpriteLayer glint;
    private final @Nullable DummyTracker shard;

    FrostBolt(ExamRun run, Mob penguin, ServerPlayer target, boolean elite) {
        super(run.level(), penguin, penguin.getEyePosition(),
                Targeting.center(target).subtract(penguin.getEyePosition()), .63, 34, .25);
        this.run = run;
        this.penguin = penguin;
        this.elite = elite;
        shard = FrostModels.show(FrostModels.SHARD, level, position, .22f, FrostModels.aim(velocity), false);
        glint = camera("shard", FROST.core, SMOOTH);
    }

    @Override
    protected void pose() {
        if (shard != null) {
            FrostModels.move(shard, level, position, velocity);
        }
        glint.pose(offset(position), Frame.along(velocity).orientation(), 0, shard == null ? .72f : .32f, .36f, .85f);
    }

    @Override
    protected void trail(Vec3 from, Vec3 to) {
        level.sendParticles(ParticleTypes.SNOWFLAKE, from.x, from.y, from.z, 2, .09, .09, .09, .016);
    }

    @Override
    protected void impact(HitResult hit) {
        if (hit instanceof EntityHitResult entity && entity.getEntity() instanceof ServerPlayer player
                && run.hurt(player, penguin, elite ? 5 : 3)) {
            Statuses.chill(penguin, player, 1);
        }
        Burst.spawn(level, position, FROST, .75f, Frame.facing(velocity));
        Targeting.sound(level, position, SoundEvents.GLASS_BREAK, .65f, 1.5f);
    }

    @Override
    public void discard() {
        if (!isDiscarded() && shard != null) {
            shard.close();
        }
        super.discard();
    }
}
