package com.solace.world;

import com.solace.Solace;
import com.solace.quests.npc.NpcRegistry;
import com.solace.entity.Guildmaster;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Bellhaven's villagers come from the village structures tagged {@value #TAG} (tools/village/build.js). Each one
 * claims the nearest free bed once, before vanilla AI gets a say, and keeps it as home. The bed beside the
 * Guildmaster is never a villager's. Beds whose chunks are not generated yet are retried later.
 */
@Mod.EventBusSubscriber(modid = Solace.MOD_ID)
public final class VillageBeds {
    public static final String TAG = "astralis_village";
    private static final String GUILDMASTER_BED = "solace_bed_claimed";
    private static final int VILLAGER_RADIUS = 64;
    private static final int GUILDMASTER_RADIUS = 4;
    private static final int HOME_RADIUS = 96;
    private static final int SWEEP_RADIUS = 160;
    private static final String BED = "solace_bed";
    private static final Set<Guildmaster> GUILDMASTERS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Entity> PENDING = Collections.newSetFromMap(new WeakHashMap<>());

    private VillageBeds() {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (entity instanceof Guildmaster guildmaster) {
            GUILDMASTERS.add(guildmaster);
        } else if (entity instanceof Villager && entity.getTags().contains(TAG)) {
            PENDING.add(entity);
        }
    }

    /** Someone who comes to live in Bellhaven: the free bed nearest to {@code near} becomes home. */
    public static void settle(Villager villager, BlockPos near) {
        if (villager.level() instanceof ServerLevel level && !home(level, villager, near, HOME_RADIUS)
                && !swap(level, villager, near)) {
            villager.addTag(TAG);
            PENDING.add(villager);
        }
    }

    /** Every bed is taken: someone the story doesn't know gives theirs up, a nitwit first, and looks for another. */
    private static boolean swap(ServerLevel level, Villager villager, BlockPos near) {
        Villager host = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(near).inflate(HOME_RADIUS),
                        other -> other != villager && other.isAlive() && NpcRegistry.identity(other) == null
                                && other.getBrain().getMemory(MemoryModuleType.HOME).filter(bed -> bed.dimension() == level.dimension()).isPresent())
                .stream().min(Comparator.<Villager>comparingInt(other -> other.getVillagerData().getProfession() == VillagerProfession.NITWIT ? 0 : 1)
                        .thenComparingDouble(other -> other.getBrain().getMemory(MemoryModuleType.HOME).get().pos().distSqr(near))).orElse(null);
        if (host == null) {
            return false;
        }
        GlobalPos bed = host.getBrain().getMemory(MemoryModuleType.HOME).get();
        evict(host);
        villager.getBrain().setMemory(MemoryModuleType.HOME, bed);
        villager.getPersistentData().putLong(BED, bed.pos().asLong());
        return true;
    }

    /** Forgets the bed without releasing it: it stays taken, for someone else. */
    private static void evict(Villager villager) {
        villager.getBrain().eraseMemory(MemoryModuleType.HOME);
        villager.getPersistentData().remove(BED);
        if (villager.isSleeping()) {
            villager.stopSleeping();
        }
        PENDING.add(villager);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        // Every 5 s: claiming reads POI sections, and the village's far chunks may not exist yet anyway.
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 100 != 0) {
            return;
        }
        // Before any villager looks for a bed.
        for (Guildmaster guildmaster : new ArrayList<>(GUILDMASTERS)) {
            if (guildmaster.isRemoved() || !(guildmaster.level() instanceof ServerLevel level)) {
                GUILDMASTERS.remove(guildmaster);
            } else {
                reserve(level, guildmaster);
            }
        }
        // Every minute: any Bellhaven villager without a bed (a child, a respawn, one whose bed was lost) takes a free one.
        if (event.getServer().getTickCount() % 1200 == 0) {
            sweep(event.getServer().overworld());
        }
        for (Entity entity : new ArrayList<>(PENDING)) {
            if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level) || claim(level, entity)) {
                PENDING.remove(entity);
            }
        }
    }

    private static boolean claim(ServerLevel level, Entity entity) {
        if (entity instanceof Villager villager && !home(level, villager, villager.blockPosition(), VILLAGER_RADIUS)) {
            return false;
        }
        entity.removeTag(TAG);
        return true;
    }

    private static boolean home(ServerLevel level, Villager villager, BlockPos near, int radius) {
        if (villager.getBrain().getMemory(MemoryModuleType.HOME).isEmpty()) {
            Optional<BlockPos> bed = take(level, near, radius);
            if (bed.isEmpty()) {
                return false;
            }
            villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed.get()));
            villager.getPersistentData().putLong(BED, bed.get().asLong());
        }
        return true;
    }

    /** The bed in the guild house is the Guildmaster's: kept taken, and whoever got to it first has to find another. */
    private static void reserve(ServerLevel level, Guildmaster guildmaster) {
        if (guildmaster.home() == null) {
            return;
        }
        var poi = level.getPoiManager();
        if (!guildmaster.getPersistentData().contains(GUILDMASTER_BED + "_at")) {
            poi.findClosest(type -> type.is(PoiTypes.HOME), guildmaster.home(), GUILDMASTER_RADIUS, PoiManager.Occupancy.ANY)
                    .ifPresent(pos -> guildmaster.getPersistentData().putLong(GUILDMASTER_BED + "_at", pos.asLong()));
            if (!guildmaster.getPersistentData().contains(GUILDMASTER_BED + "_at")) {
                return; // that chunk isn't there yet
            }
        }
        BlockPos bed = BlockPos.of(guildmaster.getPersistentData().getLong(GUILDMASTER_BED + "_at"));
        for (Villager villager : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(bed).inflate(SWEEP_RADIUS),
                found -> found.getBrain().getMemory(MemoryModuleType.HOME).filter(pos -> pos.pos().equals(bed)).isPresent())) {
            evict(villager);
        }
        poi.take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1);
    }

    private static void sweep(ServerLevel level) {
        BlockPos home = HomeVillage.homeVillage(level);
        if (home == null) {
            return;
        }
        for (Villager villager : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(home).inflate(SWEEP_RADIUS),
                Entity::isAlive)) {
            Optional<GlobalPos> bed = villager.getBrain().getMemory(MemoryModuleType.HOME);
            if (bed.isEmpty()) {
                bed = take(level, villager.blockPosition(), VILLAGER_RADIUS).map(pos -> GlobalPos.of(level.dimension(), pos));
                bed.ifPresent(pos -> villager.getBrain().setMemory(MemoryModuleType.HOME, pos));
            }
            // Remembered apart from the brain: a dying villager forgets its bed before it turns into a zombie.
            bed.ifPresent(pos -> villager.getPersistentData().putLong(BED, pos.pos().asLong()));
        }
    }

    /**
     * A Bellhaven villager turned into a zombie: a new villager with the same job, trades, name and bed takes their
     * place at that bed (the zombie keeps nothing that matters). Returns the new villager, or null if it had no bed.
     */
    public static Villager replaceZombified(Villager lost) {
        if (!(lost.level() instanceof ServerLevel level)) {
            return null;
        }
        if (!lost.getPersistentData().contains(BED) || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            return null;
        }
        BlockPos bed = BlockPos.of(lost.getPersistentData().getLong(BED));
        Villager fresh = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (fresh == null) {
            return null;
        }
        fresh.moveTo(bed.getX() + 0.5, bed.getY() + 0.6, bed.getZ() + 0.5, lost.getYRot(), 0);
        fresh.setVillagerData(lost.getVillagerData());
        fresh.setVillagerXp(Math.max(1, lost.getVillagerXp()));
        fresh.setOffers(new net.minecraft.world.item.trading.MerchantOffers(lost.getOffers().createTag()));
        fresh.setCustomName(lost.getCustomName());
        fresh.setPersistenceRequired();
        level.addFreshEntity(fresh);
        // The lost villager let go of the bed as it died: the new one takes it, or the nearest free one.
        take(level, bed, 1).or(() -> take(level, bed, VILLAGER_RADIUS)).ifPresent(pos -> {
            fresh.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), pos));
            fresh.getPersistentData().putLong(BED, pos.asLong());
        });
        return fresh;
    }

    /** Takes a ticket on the nearest bed with room, exactly as a villager claiming its home does. */
    private static Optional<BlockPos> take(ServerLevel level, BlockPos origin, int radius) {
        return level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> true, origin, radius);
    }
}
