package com.solace.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.solace.client.performance.DiegesisLod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Records the surface point count LiquidRenderer.render computes, for DiegesisLiquidLodMixin. */
@Pseudo
@Mixin(targets = "com.pockyl.diegesis.impl.client.fx.LiquidRenderer", remap = false)
public abstract class DiegesisLiquidCutsMixin {
    @ModifyExpressionValue(method = "render", require = 0, remap = false, at = @At(value = "INVOKE",
            target = "Lcom/pockyl/diegesis/impl/client/fx/LiquidRenderer;surfacePoints(IFLorg/joml/Vector3fc;F)I"))
    private static int solace$recordCuts(int cuts) {
        DiegesisLod.cuts = cuts;
        return cuts;
    }
}
