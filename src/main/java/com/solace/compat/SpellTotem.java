package com.solace.compat;

import com.solace.quests.api.QuestApi;
import io.redspace.ironsspellbooks.api.events.InscribeSpellEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.gui.inscription_table.InscriptionTableMenu;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ItemStackedOnOtherEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The Rooted Totem is what lets a player use magic. Magic essence right-clicked onto the wooden totem in an inventory
 * wakes it, and later refills it. Every scroll and every point of mana spent drains it. Without a worn totem that
 * still holds power there is no mana at all and nothing can be cast. It never breaks. Creative players are exempt.
 *
 * <p>Also guards the old man's scrolls (tag {@code astralis_item:"old_scroll"}), so none can be wasted: they only work
 * while a quest wants {@code sound_hit}, and one is used up by a hit, not by a miss.
 */
public final class SpellTotem {
    public static final ResourceLocation TOTEM = new ResourceLocation("kubejs", "rooted_totem");
    public static final ResourceLocation WOODEN_TOTEM = new ResourceLocation("kubejs", "wooden_totem");
    public static final ResourceLocation ESSENCE = new ResourceLocation("kubejs", "magic_essence");
    public static final int MAX_POWER = 1000;
    public static final int LOW_POWER = 200;
    private static final int ESSENCE_POWER = 500;
    private static final int SCROLL_COST = 100;
    private static final int TOTEM_MANA = 100;
    private static final String POWER_TAG = "solace_power";
    /** How long after an old scroll was cast its projectile may still land. */
    private static final int OLD_SCROLL_FLIGHT_TICKS = 200;
    private static final AttributeModifier NO_MANA = new AttributeModifier(
            UUID.fromString("6b1c3b52-6f0a-4a53-9f0e-2f4c1d7a90be"), "solace_no_totem", -1, AttributeModifier.Operation.MULTIPLY_TOTAL);

    /** Players whose scroll cast has begun and is not paid for yet: a continuous spell is cast many times. */
    private static final Set<UUID> UNPAID_SCROLLS = new HashSet<>();
    /** When each player last cast one of the old man's scrolls. */
    private static final Map<UUID, Long> OLD_SCROLL_CASTS = new HashMap<>();

    private SpellTotem() {
    }

    public static void register() {
        if (ModList.get().isLoaded("irons_spellbooks") && ModList.get().isLoaded("curios")) {
            MinecraftForge.EVENT_BUS.register(SpellTotem.class);
        }
    }

    public static boolean is(ItemStack stack, ResourceLocation id) {
        return !stack.isEmpty() && id.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    /** A totem without the tag (from a command, or made before totems held power) counts as freshly woken. */
    public static int power(ItemStack totem) {
        return totem.hasTag() && totem.getTag().contains(POWER_TAG, Tag.TAG_ANY_NUMERIC)
                ? Math.max(0, Math.min(MAX_POWER, totem.getTag().getInt(POWER_TAG))) : ESSENCE_POWER;
    }

    private static void setPower(ItemStack totem, int power) {
        totem.getOrCreateTag().putInt(POWER_TAG, Math.max(0, Math.min(MAX_POWER, power)));
    }

    public static boolean isOldScroll(ItemStack stack) {
        return stack.hasTag() && "old_scroll".equals(stack.getTag().getString("astralis_item"));
    }

    private static ItemStack worn(Player player, Predicate<ItemStack> test) {
        return CuriosApi.getCuriosInventory(player).resolve()
                .flatMap(curios -> curios.findFirstCurio(stack -> is(stack, TOTEM) && test.test(stack)))
                .map(SlotResult::stack).orElse(ItemStack.EMPTY);
    }

    private static ItemStack poweredTotem(Player player) {
        return worn(player, stack -> power(stack) > 0);
    }

    // ---------- waking and refilling ----------

    @SubscribeEvent
    public static void onEssenceOnTotem(ItemStackedOnOtherEvent event) {
        // Forge passes the two stacks in a different order than their names say: read them from where they are.
        Slot slot = event.getSlot();
        ItemStack target = slot.getItem();
        ItemStack carried = event.getCarriedSlotAccess().get();
        Player player = event.getPlayer();
        boolean wooden = is(target, WOODEN_TOTEM);
        if (event.getClickAction() != ClickAction.SECONDARY || !is(carried, ESSENCE)
                || !wooden && !is(target, TOTEM) || !slot.allowModification(player)) return;
        event.setCanceled(true);
        if (wooden) {
            Item item = ForgeRegistries.ITEMS.getValue(TOTEM);
            if (item == null) return;
            ItemStack awake = new ItemStack(item);
            setPower(awake, ESSENCE_POWER);
            slot.set(awake);
        } else {
            if (power(target) >= MAX_POWER) return;
            setPower(target, power(target) + ESSENCE_POWER);
            slot.setChanged();
        }
        carried.shrink(1);
        if (player instanceof ServerPlayer server) {
            server.playNotifySound(wooden ? SoundEvents.BEACON_ACTIVATE : SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.6F, wooden ? 1.6F : 1.0F);
            updateMana(server);
        }
    }

    // ---------- mana ----------

    /** A totem crafted by the old recipe carries its mana in its own tag. */
    @SubscribeEvent
    public static void onTotemAttributes(CurioAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (is(stack, TOTEM) && "charm".equals(event.getSlotContext().identifier())
                && !(stack.hasTag() && stack.getTag().contains("CurioAttributeModifiers"))) {
            event.addModifier(AttributeRegistry.MAX_MANA.get(), new AttributeModifier(event.getUuid(), "rooted_totem",
                    TOTEM_MANA, AttributeModifier.Operation.ADDITION));
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 10 != 0) return;
        updateMana(player);
        // Checked rather than fired when it happens, so a player who is ahead of the quest cannot get stuck in it.
        checkQuest(player, "totem_awake", false);
        checkQuest(player, "magic_essence_made", true);
        checkQuest(player, "furnace_fueled", true); // the essence or the totem proves the furnace once burned
    }

    /** Fires {@code handler} when it is wanted and the player has an awakened totem (or, if it counts, magic essence). */
    private static void checkQuest(ServerPlayer player, String handler, boolean essenceCounts) {
        if (QuestApi.wants(player, handler) && (!worn(player, stack -> true).isEmpty()
                || player.getInventory().hasAnyMatching(stack -> is(stack, TOTEM) || essenceCounts && is(stack, ESSENCE)))) {
            QuestApi.fire(player, handler, 1);
        }
    }

    /** No powered totem: no mana from anything else either (robes, rings). Iron's Spellbooks lowers the current mana itself. */
    private static void updateMana(ServerPlayer player) {
        AttributeInstance mana = player.getAttribute(AttributeRegistry.MAX_MANA.get());
        if (mana == null) return;
        boolean blocked = !player.isCreative() && poweredTotem(player).isEmpty();
        if (blocked && !mana.hasModifier(NO_MANA)) {
            mana.addTransientModifier(NO_MANA);
        } else if (!blocked && mana.hasModifier(NO_MANA)) {
            mana.removeModifier(NO_MANA.getId());
        }
    }

    // ---------- casting ----------

    private static boolean needsTotem(CastSource source) {
        return source == CastSource.SCROLL || source == CastSource.SPELLBOOK || source == CastSource.SWORD;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPreCast(SpellPreCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || !needsTotem(event.getCastSource())) return;
        if (poweredTotem(player).isEmpty()) {
            event.setCanceled(true);
            say(player, worn(player, stack -> true).isEmpty() ? "Nothing happens." : "The totem is empty.");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCastBegins(SpellPreCastEvent event) {
        if (event.getCastSource() == CastSource.SCROLL && event.getEntity() instanceof ServerPlayer player) {
            UNPAID_SCROLLS.add(player.getUUID());
        }
    }

    /** Lowest, so the mana cost is what the other mods left of it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCast(SpellOnCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || !needsTotem(event.getCastSource())) return;
        MagicData magic = MagicData.getPlayerMagicData(player);
        boolean recast = magic.getPlayerRecasts().hasRecastForSpell(event.getSpellId());
        if (event.getCastSource() != CastSource.SCROLL) {
            if (!recast) drain(player, event.getManaCost()); // Iron's Spellbooks takes no mana for a recast either
            return;
        }
        if (!UNPAID_SCROLLS.remove(player.getUUID()) || recast) return;
        if (isOldScroll(magic.getPlayerCastingItem())) {
            OLD_SCROLL_CASTS.put(player.getUUID(), player.level().getGameTime()); // paid for when it hits
        } else {
            drain(player, SCROLL_COST);
        }
    }

    private static void drain(ServerPlayer player, int amount) {
        ItemStack totem = poweredTotem(player);
        if (totem.isEmpty() || amount <= 0) return;
        int before = power(totem);
        setPower(totem, before - amount);
        int after = power(totem);
        if (after == 0) {
            say(player, "The totem goes dark.");
            player.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6F, 1.6F);
            updateMana(player);
        } else if (before > LOW_POWER && after <= LOW_POWER) {
            say(player, "The totem is almost empty.");
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    // ---------- the old man's scrolls ----------

    @SubscribeEvent
    public static void onReadOldScroll(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || !isOldScroll(event.getItemStack())
                || QuestApi.wants(player, "sound_hit")) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        say(player, poweredTotem(player).isEmpty() ? "Nothing happens."
                : oldScrolls(player) > 1 ? "I should show the Cleric first."
                : "This is the last one. I should keep it.");
    }

    /** Kept whole until the spell book has its own quest: remove this when that quest wants the last scroll inscribed. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInscribeOldScroll(InscribeSpellEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isCreative()
                && player.containerMenu instanceof InscriptionTableMenu table && isOldScroll(table.getScrollSlot().getItem())) {
            event.setCanceled(true);
            say(player, "I should keep this one.");
        }
    }

    private static int oldScrolls(ServerPlayer player) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (isOldScroll(stack)) count += stack.getCount();
        }
        return count;
    }

    /** Called when a Sound spell hits, before the quest hears of it: the scroll that did it is used up now. */
    public static void onSoundHit(ServerPlayer player) {
        Long cast = OLD_SCROLL_CASTS.get(player.getUUID());
        if (cast == null || !QuestApi.wants(player, "sound_hit")) return;
        OLD_SCROLL_CASTS.remove(player.getUUID());
        if (player.level().getGameTime() - cast > OLD_SCROLL_FLIGHT_TICKS || player.isCreative()) return;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (isOldScroll(stack)) {
                stack.shrink(1);
                break;
            }
        }
        drain(player, SCROLL_COST);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UNPAID_SCROLLS.remove(event.getEntity().getUUID());
        OLD_SCROLL_CASTS.remove(event.getEntity().getUUID());
    }
}
