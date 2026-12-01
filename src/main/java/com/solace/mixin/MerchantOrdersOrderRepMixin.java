package com.solace.mixin;

import com.solace.compat.VillagerStanding;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A bought Order Board order (it earns the player order XP) also earns villager standing. */
@Mixin(targets = "com.overyourhead.merchant_orders.common.player.PlayerOrderData", remap = false)
public abstract class MerchantOrdersOrderRepMixin {
    @Shadow @Final private ServerPlayer player;

    @Inject(method = "addXp", at = @At("HEAD"), require = 0)
    private void solace$orderRep(int amount, CallbackInfo ci) {
        if (amount > 0) {
            VillagerStanding.award(player);
        }
    }
}
