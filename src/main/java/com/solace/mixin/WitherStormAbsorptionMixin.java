package com.solace.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import nonamecrackers2.witherstormmod.common.entity.WitherStormEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wither Storm's absorption layer is added to every living-entity renderer and, for each entity each frame,
 * searches a 100-block box for a Wither Storm (4.3% of the render thread in the starter village, with no
 * storm anywhere). The layer draws nothing without a storm, so it returns at once while the client level has
 * no Wither Storm loaded. The check is a scan of the level's entities, once per client tick.
 */
@Pseudo
@Mixin(targets = "nonamecrackers2.witherstormmod.client.renderer.entity.layer.AbsorbtionLayer", remap = false)
public abstract class WitherStormAbsorptionMixin {
    @Unique
    private static ClientLevel solace$level;
    @Unique
    private static long solace$tick = Long.MIN_VALUE;
    @Unique
    private static boolean solace$stormLoaded = true;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void solace$skipWithoutStorm(CallbackInfo ci) {
        if (!solace$stormLoaded()) ci.cancel();
    }

    @Unique
    private static boolean solace$stormLoaded() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return true;
        long tick = level.getGameTime();
        if (level != solace$level || tick != solace$tick) {
            solace$level = level;
            solace$tick = tick;
            boolean found = false;
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof WitherStormEntity) {
                    found = true;
                    break;
                }
            }
            solace$stormLoaded = found;
        }
        return solace$stormLoaded;
    }
}
