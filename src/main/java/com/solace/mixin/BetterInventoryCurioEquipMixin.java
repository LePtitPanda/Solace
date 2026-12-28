package com.solace.mixin;

import com.solace.compat.betterinventory.CurioQuickEquip;
import dev.fallingcloud.betterinventory.menu.BetterInventoryMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shift-clicking a curio wears it, whichever panel or accessories page is open: see {@link CurioQuickEquip}. */
@Mixin(value = BetterInventoryMenu.class, remap = false)
public abstract class BetterInventoryCurioEquipMixin {
    @Shadow
    @Final
    public Player player;

    /** From the hotbar and main inventory, once Better Inventory's own slots (armor, gear) did not take the item. */
    @Inject(method = "tryEquip", at = @At("RETURN"), cancellable = true, require = 0)
    private void solace$equipCurio(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && CurioQuickEquip.equip(player, stack)) {
            cir.setReturnValue(true);
        }
    }

    /** From a backpack page; Better Inventory never equips anything from there. */
    @Inject(method = "m_7648_", at = @At("HEAD"), cancellable = true, require = 0) // quickMoveStack
    private void solace$equipCurioFromPack(Player clicker, int index, CallbackInfoReturnable<ItemStack> cir) {
        if (index < BetterInventoryMenu.SLOT_GATHER || index >= BetterInventoryMenu.SLOT_GATHER_END) {
            return;
        }
        Slot slot = ((BetterInventoryMenu) (Object) this).slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (!CurioQuickEquip.equip(player, stack)) {
            return;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(clicker, stack);
        cir.setReturnValue(copy);
    }
}
