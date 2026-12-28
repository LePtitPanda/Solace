package com.solace.compat.betterinventory;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.ISlotType;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Shift-click equipping of curios in Better Inventory's screen. Its own version only fills the slots its accessories
 * panel is showing at that moment; this one looks at every Curios slot the player has.
 */
public final class CurioQuickEquip {
    private CurioQuickEquip() {
    }

    /** Moves {@code stack} into the first free slot that takes it, shrinking it; false when there is none. */
    public static boolean equip(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ICuriosItemHandler inventory = CuriosApi.getCuriosInventory(player).resolve().orElse(null);
        if (inventory == null) {
            return false;
        }
        Map<String, ISlotType> types = CuriosApi.getPlayerSlots(player.level());
        List<Map.Entry<String, ICurioStacksHandler>> curios = new ArrayList<>(inventory.getCurios().entrySet());
        curios.sort(Comparator.comparingInt(entry -> { // the order the accessories panel shows them in
            ISlotType type = types.get(entry.getKey());
            return type == null ? Integer.MAX_VALUE : type.getOrder();
        }));
        for (Map.Entry<String, ICurioStacksHandler> entry : curios) {
            ICurioStacksHandler handler = entry.getValue();
            if (!handler.isVisible()) {
                continue;
            }
            IDynamicStackHandler stacks = handler.getStacks();
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (!stacks.getStackInSlot(i).isEmpty()) {
                    continue;
                }
                int before = stack.getCount();
                new CurioSlot(player, stacks, i, entry.getKey(), 0, 0, handler.getRenders(), handler.canToggleRendering())
                        .safeInsert(stack); // checks that the item belongs there, and plays its equip sound
                if (stack.getCount() != before) {
                    return true;
                }
            }
        }
        return false;
    }
}
