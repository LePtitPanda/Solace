package com.solace.compat;

import com.solace.Solace;
import com.solace.quests.content.Locks.QuestItem;
import com.solace.quests.content.QuestContent;
import com.solace.quests.state.QuestEngine;
import com.solace.quests.state.ServerCtx;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Lost quest items come back at a Legendary Shrine: right-clicking the shrine the player is already linked to opens
 * a chest of every unique quest item (content kind {@code quest_items}) they have unlocked. Taking one gives a copy.
 */
@Mod.EventBusSubscriber(modid = Solace.MOD_ID)
public final class ShrineQuestItems {
    private static final ResourceLocation SHRINE = new ResourceLocation("legendaryshrines", "shrine");
    private static final MenuType<?>[] ROWS = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};

    private ShrineQuestItems() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseShrine(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ModList.get().isLoaded("legendaryshrines")) {
            return;
        }
        var state = event.getLevel().getBlockState(event.getPos());
        if (!SHRINE.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock()))) {
            return;
        }
        BlockPos base = state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                ? event.getPos().below() : event.getPos();
        if (!Linked.to(player, base)) {
            return; // the shrine's own click links it
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        List<ItemStack> items = unlocked(player);
        if (items.isEmpty()) {
            player.displayClientMessage(Component.literal("The shrine holds nothing of yours."), true);
            return;
        }
        open(player, items);
    }

    static List<ItemStack> unlocked(ServerPlayer player) {
        ServerCtx ctx = QuestEngine.ctx(player);
        List<ItemStack> items = new ArrayList<>();
        for (QuestItem quest : QuestContent.current.questItems.values()) {
            var item = ForgeRegistries.ITEMS.getValue(quest.item());
            if (item != null && quest.unlockWhen().test(ctx)) {
                ItemStack stack = new ItemStack(item);
                if (quest.nbt() != null) {
                    stack.setTag(quest.nbt().copy());
                }
                items.add(stack);
            }
        }
        return items.subList(0, Math.min(items.size(), 54));
    }

    private static void open(ServerPlayer player, List<ItemStack> items) {
        int rows = Math.max(1, (items.size() + 8) / 9);
        SimpleContainer shelf = new SimpleContainer(rows * 9);
        for (int i = 0; i < items.size(); i++) {
            shelf.setItem(i, items.get(i));
        }
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new Shelf(ROWS[rows - 1], id, inventory, shelf, rows),
                Component.literal("Lost Quest Items")));
    }

    /** A chest whose top slots only hand out copies: nothing can be taken away for good or put in. */
    private static final class Shelf extends ChestMenu {
        private final int size;

        Shelf(MenuType<?> type, int id, net.minecraft.world.entity.player.Inventory inventory, SimpleContainer shelf, int rows) {
            super(type, id, inventory, shelf, rows);
            this.size = rows * 9;
        }

        @Override
        public void clicked(int slot, int button, ClickType type, Player player) {
            if (slot >= 0 && slot < size) {
                ItemStack copy = getSlot(slot).getItem().copy();
                if (!copy.isEmpty() && getCarried().isEmpty() && (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)
                        && !player.getInventory().add(copy)) {
                    player.drop(copy, false);
                }
                broadcastFullState();
                return;
            }
            super.clicked(slot, button, type, player);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY; // shift-click from the player's own inventory puts nothing in
        }
    }

    /** Kept apart so Legendary Shrines' classes load only when the mod is there. */
    private static final class Linked {
        static boolean to(ServerPlayer player, BlockPos base) {
            var bind = com.krampus.legendaryshrines.data.ShrineBinding.get(player);
            return bind != null && bind.pos().equals(base) && bind.dimension().equals(player.level().dimension());
        }
    }
}
