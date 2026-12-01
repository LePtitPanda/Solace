package com.solace.client.quests;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** A read knowledge book: the things it taught, as icons on book pages. Clicking one opens its ponder. */
public class KnowledgeBookScreen extends Screen {
    private static final int COLS = 6, ROWS = 7, CELL = 18, PER_PAGE = COLS * ROWS;
    private final List<ItemStack> items = new ArrayList<>();
    private int page;
    private PageButton next, back;

    private KnowledgeBookScreen(String title, List<ResourceLocation> ids) {
        super(Component.literal(title));
        for (ResourceLocation id : ids) {
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item != null && item != Items.AIR) items.add(new ItemStack(item));
        }
    }

    public static void open(String title, List<ResourceLocation> ids) {
        Minecraft.getInstance().setScreen(new KnowledgeBookScreen(title, ids));
    }

    private int left() {
        return (width - 192) / 2;
    }

    private int pages() {
        return Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
    }

    @Override
    protected void init() {
        int y = 2 + 154;
        next = addRenderableWidget(new PageButton(left() + 116, y, true, b -> turn(1), true));
        back = addRenderableWidget(new PageButton(left() + 43, y, false, b -> turn(-1), true));
        turn(0);
    }

    private void turn(int by) {
        page = Math.max(0, Math.min(pages() - 1, page + by));
        next.visible = page < pages() - 1;
        back.visible = page > 0;
    }

    /** Index of the item under the mouse on this page, or -1. */
    private int slotAt(double mouseX, double mouseY) {
        int col = (int) Math.floor((mouseX - left() - 42) / CELL), row = (int) Math.floor((mouseY - 2 - 34) / CELL);
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return -1;
        int index = page * PER_PAGE + row * COLS + col;
        return index < items.size() ? index : -1;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.blit(BookViewScreen.BOOK_LOCATION, left(), 2, 0, 0, 192, 192);
        int titleWidth = font.width(title);
        graphics.drawString(font, title, left() + 96 - titleWidth / 2, 2 + 16, 0x000000, false);
        if (pages() > 1) {
            Component count = Component.translatable("book.pageIndicator", page + 1, pages());
            graphics.drawString(font, count, left() + 148 - font.width(count), 2 + 16 + 10, 0x000000, false);
        }
        int hovered = slotAt(mouseX, mouseY);
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < items.size(); i++) {
            int x = left() + 42 + i % COLS * CELL, y = 2 + 34 + i / COLS * CELL;
            if (page * PER_PAGE + i == hovered) graphics.fill(x, y, x + 16, y + 16, 0x40000000);
            graphics.renderItem(items.get(page * PER_PAGE + i), x, y);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hovered >= 0) {
            graphics.renderComponentTooltip(font, List.of(items.get(hovered).getHoverName(),
                    Component.literal("Click to ponder").withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = slotAt(mouseX, mouseY);
        if (index >= 0 && button == 0) {
            ponder(items.get(index));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Ponder ships inside Create; reached by reflection so Solace doesn't need it to compile or run. */
    private void ponder(ItemStack stack) {
        try {
            Object ui = Class.forName("net.createmod.ponder.foundation.ui.PonderUI").getMethod("of", ItemStack.class).invoke(null, stack);
            Class.forName("net.createmod.catnip.gui.ScreenOpener").getMethod("open", Screen.class).invoke(null, ui);
        } catch (ReflectiveOperationException | LinkageError e) {
            Minecraft.getInstance().player.displayClientMessage(Component.literal("Ponder isn't available."), true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
