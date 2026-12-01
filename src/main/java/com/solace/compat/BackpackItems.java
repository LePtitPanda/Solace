package com.solace.compat;

import dev.fallingcloud.betterinventory.inv.BigStackHandler;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.function.Predicate;

/**
 * Better Inventory and Backpacks keeps a worn backpack's pages outside the vanilla inventory, so quests must look
 * there too. Every method is a no-op without the mod.
 */
public final class BackpackItems {
    private static final boolean LOADED = ModList.get().isLoaded("betterinventory");

    /** Items in the backpack pages matching {@code match}. */
    public static int count(Player player, Predicate<ItemStack> match) {
        return LOADED ? Impl.take(player, match, 0, false) : 0;
    }

    /** Removes up to {@code amount} matching items from the backpack pages; returns how many were removed. */
    public static int take(Player player, Predicate<ItemStack> match, int amount) {
        return LOADED && amount > 0 ? Impl.take(player, match, amount, true) : 0;
    }

    /** Vanilla inventory first, then the backpack: removes {@code amount} items in total. */
    public static void clear(Player player, Predicate<ItemStack> match, int amount) {
        int taken = player.getInventory().clearOrCountMatchingItems(match, amount, player.inventoryMenu.getCraftSlots());
        take(player, match, amount - taken);
    }

    private static final class Impl {
        static int take(Player player, Predicate<ItemStack> match, int amount, boolean remove) {
            PlayerLoadout loadout = PlayerLoadout.existing(player);
            if (loadout == null) return 0;
            BigStackHandler pages = loadout.pageStore();
            if (pages == null) return 0;
            int total = 0;
            for (int slot = 0; slot < pages.getSlots(); slot++) {
                ItemStack stack = pages.getStackInSlot(slot);
                if (stack.isEmpty() || !match.test(stack)) continue;
                if (!remove) {
                    total += stack.getCount();
                    continue;
                }
                int n = Math.min(stack.getCount(), amount - total);
                ItemStack rest = stack.copy();
                rest.shrink(n);
                pages.setStackInSlot(slot, rest);
                total += n;
                if (total >= amount) break;
            }
            if (remove && total > 0) loadout.dirty = true;
            return total;
        }
    }

    private BackpackItems() {
    }
}
