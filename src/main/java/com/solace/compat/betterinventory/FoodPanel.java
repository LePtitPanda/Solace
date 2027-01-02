package com.solace.compat.betterinventory;

import dev.fallingcloud.betterinventory.client.ClientTheme;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import vice.solcheesecake.FoodApi;
import vice.solcheesecake.ValheimFoodData;
import vice.solcheesecake.accessors.PlayerEntityMixinDataAccessor;

import java.util.List;

/** The food panel: a cell per food slot with the time left, then the bonuses they give. Only loaded with Spice of Life: Cheesecake Edition. */
final class FoodPanel {
    private static final int LEFT = 6, WIDTH = 66, CELL = 18, DRINK_GAP = 4;
    private static final int SLOTS_TOP = 7, LINE_TOP = 33, BONUS_TOP = 38, BONUS_HEIGHT = 86;
    private static final int HOVER_WASH = 0x50FFFFFF;

    private FoodPanel() {
    }

    static Component render(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        ValheimFoodData data = ((PlayerEntityMixinDataAccessor) player).solcheesecake$getFoodData();
        Component tooltip = null;

        // Food slots, then the drink slot a little apart.
        int slots = Math.max(FoodApi.getMaxSlots(player), data.ItemEntries.size() + 1);
        float scale = Math.min(1, (float) (WIDTH - DRINK_GAP) / (slots * (CELL + 1)));
        float pitch = (CELL + 1) * scale;
        float start = x + LEFT + (WIDTH - DRINK_GAP - slots * pitch) / 2;
        for (int i = 0; i < slots; i++) {
            boolean drink = i == slots - 1;
            ValheimFoodData.EatenFoodItem food = drink ? data.DrinkSlot : i < data.ItemEntries.size() ? data.ItemEntries.get(i) : null;
            int cellX = Math.round(start + i * pitch) + (drink ? DRINK_GAP : 0);
            boolean hovered = BetterInventoryExtras.over(cellX, y + SLOTS_TOP, Math.round(pitch), Math.round(23 * scale), mouseX, mouseY);
            graphics.pose().pushPose();
            graphics.pose().translate(cellX, y + SLOTS_TOP, 0);
            graphics.pose().scale(scale, scale, 1);
            cell(graphics, food, hovered);
            graphics.pose().popPose();
            if (hovered && food != null) {
                int seconds = food.ticksLeft / 20;
                tooltip = Component.empty().append(food.stack.getHoverName())
                        .append(String.format(": %d:%02d", seconds / 60, seconds % 60));
            }
        }
        graphics.fill(x + LEFT, y + LINE_TOP, x + LEFT + WIDTH, y + LINE_TOP + 1, BetterInventoryExtras.well());

        List<Component> bonuses = FoodApi.getActiveBonuses(player);
        if (bonuses.isEmpty()) {
            line(graphics, font, Component.translatable("gui.solace.food.empty"), x + LEFT, y + BONUS_TOP, crisp(0.75F), ClientTheme.panelTextDim());
            return tooltip;
        }
        // Same size for every line. Long ones scroll; hovering shows them whole.
        int row = Math.min(9, BONUS_HEIGHT / bonuses.size());
        float textScale = crisp(Math.min(0.75F, row / 8F));
        for (int i = 0; i < bonuses.size(); i++) {
            int rowY = y + BONUS_TOP + i * row;
            line(graphics, font, bonuses.get(i), x + LEFT, rowY, textScale, ClientTheme.panelText());
            if (BetterInventoryExtras.over(x + LEFT, rowY, WIDTH, row, mouseX, mouseY)) {
                tooltip = bonuses.get(i);
            }
        }
        return tooltip;
    }

    /** One slot at the origin: frame, food and its time bar. An empty slot is only the frame. */
    private static void cell(GuiGraphics graphics, ValheimFoodData.EatenFoodItem food, boolean hovered) {
        graphics.renderOutline(0, 0, CELL, CELL, BetterInventoryExtras.well());
        if (food == null) {
            return;
        }
        graphics.renderItem(food.stack, 1, 1);
        var config = food.getConfig();
        float left = config == null ? 0 : Mth.clamp((float) food.ticksLeft / config.getTime(), 0, 1);
        BetterInventoryExtras.bar(graphics, 0, CELL + 1, CELL, 4, left, Mth.hsvToRgb(left / 3, 0.6F, 0.85F));
        if (hovered) {
            graphics.fill(1, 1, CELL - 1, CELL - 1, HOVER_WASH);
        }
    }

    /** The largest scale up to this one where every font pixel covers whole screen pixels. */
    private static float crisp(float scale) {
        float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
        return Math.max(1, Mth.floor(scale * gui)) / gui;
    }

    private static void line(GuiGraphics graphics, Font font, Component text, int x, int y, float scale, int color) {
        float over = font.width(text) * scale - WIDTH;
        float shift = 0;
        if (over > 0) { // back and forth, resting at both ends like vanilla's buttons
            double period = Math.max(over * 0.25, 3);
            shift = (float) (Math.sin(Math.PI / 2 * Math.cos(2 * Math.PI * Util.getMillis() / 1000.0 / period)) / 2 + 0.5) * over;
            graphics.enableScissor(x, y - 1, x + WIDTH, y + 9);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x - shift, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
        if (over > 0) {
            graphics.disableScissor();
        }
    }
}
