package com.solace.compat.performance;

import com.Polarice3.Goety.common.effects.GoetyEffects;
import com.Polarice3.Goety.common.items.ModItems;
import com.Polarice3.Goety.common.items.magic.CommandFocus;
import com.Polarice3.Goety.common.items.magic.OrderFocus;
import com.Polarice3.Goety.utils.WandUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;

/**
 * Goety 2.5.43.1 hooks {@code Minecraft.shouldEntityAppearGlowing}, which runs for every rendered entity each
 * frame, and per entity checks the player's effects, wand focus (twice), held items and sneaking (2.4% of the
 * render thread in the starter village). Its handler can only return true while one of those player-side
 * conditions holds, so the handler is skipped when none does. The player-side state is computed once per
 * client tick; it only changes with ticks (effects, held items, sneaking).
 */
public final class GoetyGlowGate {
    private static LocalPlayer player;
    private static long tick = Long.MIN_VALUE;
    private static boolean idle;

    private GoetyGlowGate() {
    }

    /** True when Goety's glow handler cannot make any entity glow this tick. Called from the patched handler. */
    public static boolean idle() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer current = minecraft.player;
        if (current == null || minecraft.level == null) return false;
        long now = minecraft.level.getGameTime();
        if (current != player || now != tick) {
            player = current;
            tick = now;
            idle = computeIdle(current);
        }
        return idle;
    }

    private static boolean computeIdle(LocalPlayer player) {
        try {
            if (player.hasEffect(GoetyEffects.TREMOR_SENSE.get())) return false;
            Item focus = WandUtil.findFocus(player).getItem();
            if (focus instanceof CommandFocus || focus instanceof OrderFocus) return false;
            if (player.isHolding(ModItems.TRANSFER_SCROLL.get()) || player.isHolding(ModItems.COMMAND_HORN.get())) return false;
            // raider servants linked to an ominous idol glow while the player sneaks
            return !player.isShiftKeyDown() && !player.isCrouching();
        } catch (RuntimeException | LinkageError e) {
            return false; // unknown Goety state: keep the original behaviour
        }
    }
}
