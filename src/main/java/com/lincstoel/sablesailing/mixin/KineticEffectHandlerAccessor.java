package com.lincstoel.sablesailing.mixin;

import com.simibubi.create.content.kinetics.base.KineticEffectHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KineticEffectHandler.class)
public interface KineticEffectHandlerAccessor {
    /** How strongly Create tints the turning parts of a block: red if positive, green if negative. It fades by itself. */
    @Accessor("overStressedEffect")
    float sableSailing$overStressedEffect();

    @Accessor("overStressedEffect")
    void sableSailing$setOverStressedEffect(float effect);
}
