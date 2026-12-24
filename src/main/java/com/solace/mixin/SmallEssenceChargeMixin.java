package com.solace.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Six small essences fill a great chalice (12 charges) instead of twelve: the six the Cleric asks for light the furnace. */
@Pseudo
@Mixin(targets = "dev.xylonity.knightlib.common.item.SmallEssenceItem", remap = false)
public class SmallEssenceChargeMixin {
    @Inject(method = "getChargesToApply", at = @At("HEAD"), cancellable = true, remap = false)
    private void solace$twoCharges(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(2);
    }
}
