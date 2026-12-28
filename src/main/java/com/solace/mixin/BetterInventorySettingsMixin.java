package com.solace.mixin;

import com.solace.compat.betterinventory.PickupOrder;
import dev.fallingcloud.betterinventory.client.screen.SettingsScreen;
import dev.fallingcloud.betterinventory.menu.SettingsMenu;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the "Fill First" row ({@link PickupOrder}) to Better Inventory's settings, under Gather Hub. */
@Mixin(value = SettingsScreen.class, remap = false)
public abstract class BetterInventorySettingsMixin extends AbstractContainerScreen<SettingsMenu> {
    /** Better Inventory's four rows: where the first starts and how far apart they are. */
    @Unique
    private static final int SOLACE$OLD_TOP = 32, SOLACE$OLD_PITCH = 17;
    /** Five rows in the same space. */
    @Unique
    private static final int SOLACE$TOP = 30, SOLACE$PITCH = 14;
    @Unique
    private static final int SOLACE$VALUE_WIDTH = 88, SOLACE$MARGIN = 10, SOLACE$LABEL_COLOR = 4144966;

    private BetterInventorySettingsMixin(SettingsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = "m_7856_", at = @At("TAIL"), require = 0) // init
    private void solace$fillFirstRow(CallbackInfo ci) {
        for (GuiEventListener child : children()) {
            if (!(child instanceof AbstractWidget widget)) {
                continue;
            }
            int offset = widget.getY() - topPos - SOLACE$OLD_TOP;
            if (offset < 0 || offset > 3 * SOLACE$OLD_PITCH || offset % SOLACE$OLD_PITCH != 0) {
                continue;
            }
            int row = offset / SOLACE$OLD_PITCH;
            widget.setY(solace$rowY(row == 0 ? 0 : row + 1));
            widget.setHeight(SOLACE$PITCH);
        }
        int y = solace$rowY(1);
        Button value = addRenderableWidget(Button.builder(solace$fillFirst(), button -> {
            PickupOrder.toggle(minecraft.player);
            button.setMessage(solace$fillFirst());
        }).bounds(leftPos + imageWidth - SOLACE$MARGIN - SOLACE$VALUE_WIDTH, y, SOLACE$VALUE_WIDTH, SOLACE$PITCH).build());
        value.setTooltip(Tooltip.create(Component.translatable("screen.solace.fill_first.tip")));
        addRenderableOnly((graphics, mouseX, mouseY, partialTick) -> graphics.drawString(font,
                Component.translatable("screen.solace.fill_first"), leftPos + SOLACE$MARGIN, y + 4, SOLACE$LABEL_COLOR, false));
    }

    @Unique
    private int solace$rowY(int row) {
        return topPos + SOLACE$TOP + row * SOLACE$PITCH;
    }

    @Unique
    private Component solace$fillFirst() {
        return Component.translatable(PickupOrder.mainFirst(minecraft.player)
                ? "screen.solace.fill_first.inventory" : "screen.solace.fill_first.backpack");
    }
}
