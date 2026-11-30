package com.solace.mixin;

import com.pockyl.diegesis.impl.client.ClientStation;
import com.pockyl.diegesis.impl.client.render.SceneRenderer;
import com.solace.client.performance.DiegesisLod;
import com.solace.client.performance.WorldRenderState;
import com.solace.compat.performance.ClientPerformancePatches;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Diegesis (Hands-on Delight's in-world stations) draws every station within 40 blocks each frame, behind the
 * camera too, rebuilding liquid surfaces cell by cell: 8.7% of the render thread in the starter village.
 * Stations whose block (padded for parts that stick out) is outside the frame's frustum are skipped. Their
 * simulation still advances in {@code station.frame}, and hidden-block state does not depend on drawing.
 * Also marks stations beyond the liquid LOD distance for DiegesisLiquidLodMixin.
 */
@Pseudo
@Mixin(targets = "com.pockyl.diegesis.impl.client.render.SceneRenderer", remap = false)
public abstract class DiegesisStationCullMixin {
    @Redirect(method = "renderStations", require = 0, remap = false, at = @At(value = "INVOKE",
            target = "Lcom/pockyl/diegesis/impl/client/render/SceneRenderer;isDrawn(Lcom/pockyl/diegesis/impl/client/ClientStation;Lnet/minecraft/world/phys/Vec3;)Z"))
    private static boolean solace$drawnAndVisible(ClientStation station, Vec3 camera) {
        if (!SceneRenderer.isDrawn(station, camera)
                || !WorldRenderState.maybeVisible(new AABB(station.pos()).inflate(2.0D))) return false;
        double lod = ClientPerformancePatches.diegesisLiquidLodDistance();
        DiegesisLod.far = lod > 0 && station.pos().getCenter().distanceToSqr(camera) > lod * lod;
        return true;
    }

    @Inject(method = "renderStations", at = @At("RETURN"), require = 0, remap = false)
    private static void solace$endStations(CallbackInfo ci) {
        DiegesisLod.far = false; // tanks drawn outside the station loop (held, focused) keep full detail
    }
}
