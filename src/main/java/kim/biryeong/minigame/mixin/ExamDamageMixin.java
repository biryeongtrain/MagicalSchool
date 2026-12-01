package kim.biryeong.minigame.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kim.biryeong.minigame.exam.ExamGame;
import kim.biryeong.minigame.exam.ExamRun;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class ExamDamageMixin {
    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float magicalschool$scaleDirectBossDamage(float amount, ServerLevel level, DamageSource source) {
        // Targeting.damage has already applied the boss scale to the exam's indirect magic.
        if (source.getEntity() instanceof ServerPlayer player && !source.is(DamageTypes.INDIRECT_MAGIC)) {
            LivingEntity target = (LivingEntity) (Object) this;
            ExamRun run = ExamGame.runOf(target);
            if (run != null) {
                return run.scaleDirectBossDamage(player, target, amount);
            }
        }
        return amount;
    }

    // The health write sees mitigation and the actual loss on killing blows as well.
    @WrapOperation(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void magicalschool$recordExamDamage(LivingEntity target, float remaining, Operation<Void> original,
                                               ServerLevel level, DamageSource source, float amount) {
        float before = target.getHealth();
        original.call(target, remaining);
        if (source.getEntity() instanceof ServerPlayer player) {
            ExamRun run = ExamGame.runOf(target);
            if (run != null) {
                run.recordDamage(player, target, before - target.getHealth());
            }
        }
    }
}
