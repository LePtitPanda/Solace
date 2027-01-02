package com.solace.compat.betterinventory;

import dev.fallingcloud.betterinventory.client.ClientTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import vice.solcheesecake.FoodApi;
import vice.solcheesecake.ValheimFoodData;
import vice.solcheesecake.accessors.PlayerEntityMixinDataAccessor;

import java.util.ArrayList;
import java.util.List;

/** The food panel: what the player has eaten with the time left, then the bonuses it gives. Only loaded with Spice of Life: Cheesecake Edition. */
final class FoodPanel {
    private static final int LEFT = 5, WIDTH = 68, BONUS_TOP = 34, BONUS_HEIGHT = 90;

    private FoodPanel() {
    }

    static Component render(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        ValheimFoodData data = ((PlayerEntityMixinDataAccessor) player).solcheesecake$getFoodData();
        List<ValheimFoodData.EatenFoodItem> foods = new ArrayList<>(data.ItemEntries);
        if (data.DrinkSlot != null) {
            foods.add(data.DrinkSlot);
        }
        if (foods.isEmpty()) {
            line(graphics, font, Component.translatable("gui.solace.food.empty"), x + LEFT, y + 10, 0.75F, ClientTheme.panelTextDim());
            return null;
        }
        Component tooltip = null;
        int cell = Math.min(23, WIDTH / foods.size());
        for (int i = 0; i < foods.size(); i++) {
            ValheimFoodData.EatenFoodItem food = foods.get(i);
            int cellX = x + LEFT + i * cell;
            graphics.renderItem(food.stack, cellX, y + 7);
            var config = food.getConfig();
            float left = config == null ? 0 : Mth.clamp((float) food.ticksLeft / config.getTime(), 0, 1);
            BetterInventoryExtras.bar(graphics, cellX, y + 25, Math.min(16, cell - 1), 4, left, Mth.hsvToRgb(left / 3, 1, 1));
            if (BetterInventoryExtras.over(cellX, y + 7, cell, 22, mouseX, mouseY)) {
                int seconds = food.ticksLeft / 20;
                tooltip = Component.empty().append(food.stack.getHoverName())
                        .append(String.format(": %d:%02d", seconds / 60, seconds % 60));
            }
        }
        // Long lists and long names shrink to fit; hovering shows the line at full size.
        List<Component> bonuses = FoodApi.getActiveBonuses(player);
        float pitch = Math.min(9F, (float) BONUS_HEIGHT / Math.max(1, bonuses.size()));
        for (int i = 0; i < bonuses.size(); i++) {
            int rowY = y + BONUS_TOP + Math.round(i * pitch);
            line(graphics, font, bonuses.get(i), x + LEFT, rowY, Math.min(0.75F, pitch / 9F), ClientTheme.panelText());
            if (BetterInventoryExtras.over(x + LEFT, rowY, WIDTH, Math.round(pitch), mouseX, mouseY)) {
                tooltip = bonuses.get(i);
            }
        }
        return tooltip;
    }

    private static void line(GuiGraphics graphics, Font font, Component text, int x, int y, float scale, int color) {
        scale = Math.min(scale, (float) WIDTH / font.width(text));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
    }
}
