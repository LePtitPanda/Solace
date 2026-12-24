package com.solace.client;

import com.solace.Solace;
import com.solace.compat.SpellTotem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Shows how much power a Rooted Totem holds: the model property {@code solace:power} (0 to 1) and a tooltip line. */
public final class SpellTotemClient {
    private SpellTotemClient() {
    }

    @Mod.EventBusSubscriber(modid = Solace.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {
        }

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                Item totem = ForgeRegistries.ITEMS.getValue(SpellTotem.TOTEM);
                if (!ForgeRegistries.ITEMS.containsKey(SpellTotem.TOTEM)) return;
                ItemProperties.register(totem, new ResourceLocation(Solace.MOD_ID, "power"),
                        (stack, level, entity, seed) -> SpellTotem.power(stack) / (float) SpellTotem.MAX_POWER);
            });
        }
    }

    @Mod.EventBusSubscriber(modid = Solace.MOD_ID, value = Dist.CLIENT)
    public static final class ForgeBus {
        private ForgeBus() {
        }

        @SubscribeEvent
        public static void onTooltip(ItemTooltipEvent event) {
            if (!SpellTotem.is(event.getItemStack(), SpellTotem.TOTEM)) return;
            int power = SpellTotem.power(event.getItemStack());
            event.getToolTip().add(Component.literal("Power: " + power + " / " + SpellTotem.MAX_POWER)
                    .withStyle(power > SpellTotem.LOW_POWER ? ChatFormatting.AQUA : ChatFormatting.RED));
            event.getToolTip().add(Component.literal("Right-click it with magic essence to refill it.")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
