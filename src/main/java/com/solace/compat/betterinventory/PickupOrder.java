package com.solace.compat.betterinventory;

import dev.fallingcloud.betterinventory.inv.BetterInventorySettings;
import dev.fallingcloud.betterinventory.net.BetterInventoryPayloads;
import dev.fallingcloud.betterinventory.net.Net;
import net.minecraft.world.entity.player.Player;

/**
 * The "Fill First" setting: whether picked-up items fill the main inventory or the backpack first. Kept among the
 * player's Better Inventory upgrade switches, which it saves and syncs by name, and which are on until turned off.
 */
public final class PickupOrder {
    private static final String MAIN_FIRST = "solace_main_first";

    private PickupOrder() {
    }

    public static boolean mainFirst(Player player) {
        return BetterInventorySettings.upgradeEnabled(player, MAIN_FIRST);
    }

    /** Client side: flips the setting here and on the server. */
    public static void toggle(Player player) {
        boolean mainFirst = !mainFirst(player);
        BetterInventorySettings.setUpgradeEnabled(player, MAIN_FIRST, mainFirst);
        Net.sendToServer(new BetterInventoryPayloads.ToggleUpgrade(0, MAIN_FIRST, mainFirst));
    }
}
