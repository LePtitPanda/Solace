package com.solace.mixin;

import com.solace.compat.VillagerStanding;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A sale through the trade crate also earns villager standing. */
@Mixin(targets = "com.overyourhead.merchant_orders.common.sale.PlayerSaleData", remap = false)
public abstract class MerchantOrdersSaleRepMixin {
    @Inject(method = "setLastSale", at = @At("HEAD"), require = 0)
    private static void solace$saleRep(ServerPlayer player, long time, CallbackInfo ci) {
        VillagerStanding.award(player);
    }
}
