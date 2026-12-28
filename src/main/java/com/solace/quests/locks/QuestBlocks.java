package com.solace.quests.locks;

import com.solace.Solace;
import com.solace.quests.content.Locks.QuestBlock;
import com.solace.quests.content.QuestContent;
import com.solace.quests.state.QuestEngine;
import com.solace.quests.state.ServerCtx;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDestroyBlockEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Quest blocks (content kind {@code quest_blocks}) cannot be lost while a quest needs them: one that a player breaks
 * without getting the item mends itself where it stood, and explosions and mobs leave it alone.
 */
@Mod.EventBusSubscriber(modid = Solace.MOD_ID)
public final class QuestBlocks {
    private static final int MEND_TICKS = 40;
    /** How long a block waits for someone standing in its place before it drops as an item instead. */
    private static final int GIVE_UP_TICKS = 200;
    private static final List<Mending> MENDING = new ArrayList<>();

    private QuestBlocks() {
    }

    /** The first quest block entry that keeps this block safe for this player right now, or null. */
    private static QuestBlock guarding(ServerPlayer player, BlockState state) {
        ServerCtx ctx = null;
        for (QuestBlock block : QuestContent.current.questBlocks.values()) {
            if (!block.block().matches(state)) {
                continue;
            }
            if (ctx == null) {
                ctx = QuestEngine.ctx(player);
            }
            if (!block.until().test(ctx)) {
                return block;
            }
        }
        return null;
    }

    private static boolean guarded(ServerLevel level, BlockState state) {
        return !QuestContent.current.questBlocks.isEmpty()
                && level.players().stream().anyMatch(player -> guarding(player, state) != null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || player instanceof FakePlayer || player.isCreative()) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockState state = event.getState();
        BlockPos pos = event.getPos().immutable();
        if (level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS) && state.canHarvestBlock(level, pos, player)) {
            return; // it drops
        }
        QuestBlock block = guarding(player, state);
        if (block == null) {
            return;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        MENDING.add(new Mending(level, pos, state, entity == null ? null : entity.saveWithoutMetadata()));
        if (block.message() != null) {
            player.displayClientMessage(block.message(), true);
        }
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) {
            event.getAffectedBlocks().removeIf(pos -> guarded(level, level.getBlockState(pos)));
        }
    }

    @SubscribeEvent
    public static void onMobDestroys(LivingDestroyBlockEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && guarded(level, event.getState())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !MENDING.isEmpty()) {
            for (Iterator<Mending> iterator = MENDING.iterator(); iterator.hasNext(); ) {
                if (iterator.next().tick()) {
                    iterator.remove();
                }
            }
        }
    }

    /** Before the world is saved for the last time, so that quitting mid-effect loses nothing. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MENDING.forEach(Mending::finish);
        MENDING.clear();
    }

    private static final class Mending {
        private final ServerLevel level;
        private final BlockPos pos;
        private final BlockState state;
        private final CompoundTag data;
        private int age;

        Mending(ServerLevel level, BlockPos pos, BlockState state, CompoundTag data) {
            this.level = level;
            this.pos = pos;
            this.state = state;
            this.data = data;
        }

        /** True when done. */
        boolean tick() {
            if (++age == 1 && level.getBlockState(pos).is(state.getBlock())) {
                return true; // it never broke
            }
            if (age < MEND_TICKS) {
                aura();
                return false;
            }
            if (age < GIVE_UP_TICKS && !level.isUnobstructed(state, pos, CollisionContext.empty())) {
                return false;
            }
            finish();
            return true;
        }

        private void aura() {
            double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
            // Two motes circle the empty spot, closing in as the block comes back.
            double radius = 1.1 - 0.7 * age / MEND_TICKS;
            for (int side = 0; side < 2; side++) {
                double angle = age * 0.35 + side * Math.PI;
                level.sendParticles(ParticleTypes.END_ROD, x + Math.cos(angle) * radius, y - 0.4 + 0.9 * age / MEND_TICKS,
                        z + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
            }
            level.sendParticles(ParticleTypes.ENCHANT, x, y + 0.5, z, 4, 0.2, 0.2, 0.2, 0.8);
            if (age % 10 == 1) {
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1F, 0.7F + 0.02F * age);
            }
        }

        void finish() {
            BlockState there = level.getBlockState(pos);
            if (!there.canBeReplaced() || !level.isUnobstructed(state, pos, CollisionContext.empty())) {
                Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(state.getBlock()));
                return;
            }
            level.setBlockAndUpdate(pos, state);
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity != null && data != null) {
                if (entity instanceof Clearable inventory) {
                    entity.load(data);
                    inventory.clearContent(); // what it held fell out when it broke
                    entity.setChanged();
                } else if (!entity.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent()) {
                    entity.load(data);
                    entity.setChanged();
                } // an inventory we cannot empty: a fresh block, or its items would double
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 20,
                    0.4, 0.4, 0.4, 0.03);
            level.playSound(null, pos, state.getSoundType(level, pos, null).getPlaceSound(), SoundSource.BLOCKS, 1F, 1F);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1F, 1.4F);
        }
    }
}
