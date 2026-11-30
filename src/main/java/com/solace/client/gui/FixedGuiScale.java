package com.solace.client.gui;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/**
 * Solace's full-screen UIs (quest book, loading screens) are laid out for a screen 360 units high, which is
 * 1080p at GUI scale 3, and drawn at that size whatever the player's GUI scale, so they look the same for all.
 */
public final class FixedGuiScale {
    private static final double LAYOUT_HEIGHT = 360;

    private FixedGuiScale() {
    }

    /** GUI units per layout unit: scale the pose by this, divide screen sizes and mouse positions by it. */
    public static float factor() {
        Window window = Minecraft.getInstance().getWindow();
        return (float) (window.getHeight() / LAYOUT_HEIGHT / window.getGuiScale());
    }
}
