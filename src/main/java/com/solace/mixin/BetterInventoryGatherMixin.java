package com.solace.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Better Inventory sends every pickup into the worn backpack first, so a stack already in the main inventory gets a
 * second, separate stack in the pack. Top up the main inventory's matching stacks first; only the rest goes on.
 */
@Mixin(targets = "dev.fallingcloud.betterinventory.logic.GatherService", remap = false)
public abstract class BetterInventoryGatherMixin {
    @Inject(method = "route", at = @At("HEAD"), cancellable = true, require = 0)
    private static void solace$fillMainStacks(ServerPlayer player, dev.fallingcloud.betterinventory.inv.PlayerLoadout loadout,
                                              ItemStack stack, CallbackInfo ci) {
        var items = player.getInventory().items;
        for (int slot = 0; slot < items.size() && !stack.isEmpty(); slot++) {
            ItemStack held = items.get(slot);
            if (held.isEmpty() || !ItemStack.isSameItemSameTags(held, stack)) continue;
            int room = Math.min(held.getMaxStackSize(), player.getInventory().getMaxStackSize()) - held.getCount();
            if (room <= 0) continue;
            int n = Math.min(room, stack.getCount());
            held.grow(n);
            stack.shrink(n);
            player.getInventory().setChanged();
        }
        if (stack.isEmpty()) ci.cancel();
    }
}
