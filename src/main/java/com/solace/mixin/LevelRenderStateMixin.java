package com.solace.mixin;

import com.solace.client.performance.WorldRenderState;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the span in which the level is drawn, for patches that only apply to world rendering. */
@Mixin(LevelRenderer.class)
public abstract class LevelRenderStateMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void solace$enterLevel(CallbackInfo ci) {
        WorldRenderState.inLevel = true;
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void solace$leaveLevel(CallbackInfo ci) {
        WorldRenderState.inLevel = false;
    }
}
