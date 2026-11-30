package com.solace.mixin;

import com.pockyl.diegesis.impl.client.fx.LiquidSim;
import com.solace.client.performance.DiegesisLod;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Diegesis rebuilds a "mottled" liquid surface of 16x16 cells (four vertices each, with noise, foam and boil
 * shading) for every visible tank every frame: 3.6% of the render thread in the starter village. For stations
 * farther than the LOD distance the plain surface the renderer already uses for round or tilted tanks is drawn
 * instead; the colour, level, waves and wake lighting stay, the mottle/foam/boil detail is dropped.
 */
@Pseudo
@Mixin(targets = "com.pockyl.diegesis.impl.client.fx.LiquidRenderer$Pass", remap = false)
public abstract class DiegesisLiquidLodMixin {
    @Shadow(remap = false)
    abstract void surface(int cuts, LiquidSim sim, Vector3fc lightDir, boolean waves);

    @Inject(method = "mottled(FFLcom/pockyl/diegesis/impl/client/fx/LiquidSim;Lorg/joml/Vector3fc;)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void solace$plainWhenFar(float hx, float hz, LiquidSim sim, Vector3fc lightDir, CallbackInfo ci) {
        if (DiegesisLod.far && DiegesisLod.cuts >= 3) {
            // same wave rule as LiquidRenderer.render uses for the plain surface
            surface(DiegesisLod.cuts, sim, lightDir, sim.isRippling() && Math.min(hx, hz) * 2.0F >= 3.0F);
            ci.cancel();
        }
    }
}
