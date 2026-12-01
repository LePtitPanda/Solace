package com.solace.world;

import com.solace.Solace;
import com.solace.entity.Guildmaster;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Bellhaven's villagers come from the village structures tagged {@value #TAG} (tools/village/build.js). Each one
 * claims the nearest free bed once, before vanilla AI gets a say, and keeps it as home. The Guildmaster claims
 * the bed beside it so no villager takes it. Beds whose chunks are not generated yet are retried later.
 */
@Mod.EventBusSubscriber(modid = Solace.MOD_ID)
public final class VillageBeds {
    public static final String TAG = "astralis_village";
    private static final String GUILDMASTER_BED = "solace_bed_claimed";
    private static final int VILLAGER_RADIUS = 64;
    private static final int GUILDMASTER_RADIUS = 4;
    private static final Set<Entity> PENDING = Collections.newSetFromMap(new WeakHashMap<>());

    private VillageBeds() {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide()) {
            return;
        }
        if ((entity instanceof Villager && entity.getTags().contains(TAG))
                || (entity instanceof Guildmaster && !entity.getPersistentData().getBoolean(GUILDMASTER_BED))) {
            PENDING.add(entity);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        // Every 5 s: claiming reads POI sections, and the village's far chunks may not exist yet anyway.
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 100 != 0 || PENDING.isEmpty()) {
            return;
        }
        for (Entity entity : new ArrayList<>(PENDING)) {
            if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level) || claim(level, entity)) {
                PENDING.remove(entity);
            }
        }
    }

    private static boolean claim(ServerLevel level, Entity entity) {
        if (entity instanceof Villager villager) {
            if (villager.getBrain().getMemory(MemoryModuleType.HOME).isEmpty()) {
                Optional<BlockPos> bed = take(level, villager.blockPosition(), VILLAGER_RADIUS);
                if (bed.isEmpty()) {
                    return false;
                }
                villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed.get()));
            }
            villager.removeTag(TAG);
            return true;
        }
        if (take(level, entity.blockPosition(), GUILDMASTER_RADIUS).isEmpty()) {
            return false;
        }
        entity.getPersistentData().putBoolean(GUILDMASTER_BED, true);
        return true;
    }

    /** Takes a ticket on the nearest bed with room, exactly as a villager claiming its home does. */
    private static Optional<BlockPos> take(ServerLevel level, BlockPos origin, int radius) {
        return level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> true, origin, radius);
    }
}
