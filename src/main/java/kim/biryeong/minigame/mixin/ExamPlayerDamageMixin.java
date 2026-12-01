package kim.biryeong.minigame.mixin;

import kim.biryeong.minigame.exam.ExamGame;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
public abstract class ExamPlayerDamageMixin {
    // Player overrides the living-entity damage path. This point sees damage after armour and absorption.
    @ModifyVariable(method = "actuallyHurt", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/DamageSource;getFoodExhaustion()F"))
    private float magicalschool$limitEnemyBurst(float amount, ServerLevel level, DamageSource source) {
        if ((Object) this instanceof ServerPlayer player) {
            var run = ExamGame.runOf(player);
            if (run != null) {
                return run.capEnemyDamage(player, source, amount);
            }
        }
        return amount;
    }
}
