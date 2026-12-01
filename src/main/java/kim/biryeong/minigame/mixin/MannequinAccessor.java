package kim.biryeong.minigame.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The mannequin's setters are private; the training dummies and the school's NPC need them. */
@Mixin(Mannequin.class)
public interface MannequinAccessor {
    @Invoker("setImmovable")
    void magicalschool$setImmovable(boolean immovable);

    @Invoker("setHideDescription")
    void magicalschool$setHideDescription(boolean hide);

    @Invoker("setProfile")
    void magicalschool$setProfile(net.minecraft.world.item.component.ResolvableProfile profile);
}
