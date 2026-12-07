package com.solace.world;

import com.solace.Solace;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The player's home village: the nearest village to world spawn, found once at world load and kept in
 * Solace world data. A player joining for the first time is placed on the sleeping bag in the old prison
 * under that village's centre. Until he sets a spawn of his own (a bed, an anchor), he respawns there too.
 */
public final class HomeVillage {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final String DATA_NAME = Solace.MOD_ID + "_world_data";
    private static final int SEARCH_RADIUS_CHUNKS = 128;
    // Version 2 invalidates locations produced by the old experimental predictor.
    private static final int LOCATOR_VERSION = 2;
    // shortcut: the Astralis prison is hard-coded; make these config values if another pack needs a different start.
    private static final ResourceLocation PRISON_CENTRE =
            new ResourceLocation("minecraft", "village/plains/town_centers/plains_meeting_point_2");
    private static final ResourceLocation SLEEPING_BAG = new ResourceLocation("comforts", "sleeping_bag_gray");
    private static final ResourceLocation GUARD = new ResourceLocation("guardvillagers", "guard");
    private static final String PRISON_GUARD_POOL = "astralis:village/prison_guard";

    private HomeVillage() {
    }

    /** At overworld load: find the home village once, then keep other structures away from it. */
    public static void onOverworldLoad(ServerLevel level) {
        if (!level.dimension().equals(ServerLevel.OVERWORLD)) return;
        SolaceWorldData data = data(level);
        BlockPos village = data.homeVillage(LOCATOR_VERSION);
        if (village == null) {
            LOGGER.info("[Solace] Finding the home village during world load.");
            long started = System.currentTimeMillis();
            village = level.findNearestMapStructure(StructureTags.VILLAGE, level.getSharedSpawnPos(), SEARCH_RADIUS_CHUNKS, false);
            LOGGER.info("[Solace] Home village search took {} ms.", System.currentTimeMillis() - started);
            if (village == null) {
                LOGGER.warn("[Solace] No village within {} placement rings of spawn; there is no home village.", SEARCH_RADIUS_CHUNKS);
                IntroVillageStructureProtection.clearTarget(level);
                return;
            }
            LOGGER.info("[Solace] Home village at {} {} {}.", village.getX(), village.getY(), village.getZ());
            data.setHomeVillage(village, LOCATOR_VERSION);
        }
        IntroVillageStructureProtection.setTarget(level, village);
        // World spawn goes to the prison, so the start region is prepared around the village and a new player
        // is never placed far from it (the village can be kilometres from the original spawn).
        BlockPos bag = prisonSleepingBag(level);
        if (bag != null && !bag.equals(level.getSharedSpawnPos())) {
            LOGGER.info("[Solace] World spawn moved to the prison sleeping bag at {} {} {}.", bag.getX(), bag.getY(), bag.getZ());
            level.setDefaultSpawnPos(bag, 0.0F);
        }
    }

    /** New world: the first spawn is the prison sleeping bag found at load, not vanilla's pick. False if there is none. */
    public static boolean keepPrisonSpawn(ServerLevel level, net.minecraft.world.level.storage.ServerLevelData settings) {
        if (!level.dimension().equals(ServerLevel.OVERWORLD)) return false;
        BlockPos bag = prisonSleepingBag(level);
        if (bag == null) return false;
        settings.setSpawn(bag, 0.0F);
        LOGGER.info("[Solace] New world spawn set to the prison sleeping bag at {} {} {}.", bag.getX(), bag.getY(), bag.getZ());
        return true;
    }

    /** The home village found at world load, or null if none was found. Never searches. */
    public static BlockPos homeVillage(ServerLevel overworld) {
        return data(overworld).homeVillage(LOCATOR_VERSION);
    }

    /** First join only: put the player on the prison sleeping bag. */
    public static void placeNewPlayer(ServerPlayer player) {
        ServerLevel overworld = player.server.overworld();
        SolaceWorldData data = data(overworld);
        if (data.isPlaced(player.getUUID())) {
            // Reconnected before the opening was ready: hold him again so the ready signal is sent.
            if (!com.solace.quests.api.QuestApi.hasFlag(player, "intro.ready")) IntroHold.hold(player);
            return;
        }
        BlockPos bag = prisonSleepingBag(overworld);
        if (bag == null) {
            LOGGER.warn("[Solace] No prison sleeping bag found in the home village; {} stays at world spawn.",
                    player.getGameProfile().getName());
            return; // retried at the next login
        }
        clearCentre(overworld, data);
        ensureCellGuard(overworld);
        IntroHold.hold(player);
        player.teleportTo(overworld, bag.getX() + 0.5, bag.getY() + 0.6, bag.getZ() + 0.5, player.getYRot(), player.getXRot());
        data.setPlaced(player.getUUID());
    }

    /**
     * A player who didn't wake at a spawn of his own (none set, or the bed is gone or blocked) wakes on the prison
     * sleeping bag, not at world spawn (which can be kilometres away). A bag can't simply be his respawn point:
     * Comforts refuses sleeping bags as spawns.
     */
    public static void respawn(ServerPlayer player) {
        BlockPos own = player.getRespawnPosition();
        if (own != null && player.level().dimension() == player.getRespawnDimension()
                && own.closerToCenterThan(player.position(), 4)) return;
        ServerLevel overworld = player.server.overworld();
        // Only the vanilla fallback (world spawn) is replaced: another mod (a shrine) may already have moved him.
        BlockPos spawn = overworld.getSharedSpawnPos();
        double dx = player.getX() - spawn.getX(), dz = player.getZ() - spawn.getZ();
        if (player.level() != overworld || dx * dx + dz * dz > 32 * 32) return;
        BlockPos bag = prisonSleepingBag(overworld);
        if (bag != null) {
            player.teleportTo(overworld, bag.getX() + 0.5, bag.getY() + 0.6, bag.getZ() + 0.5, player.getYRot(), player.getXRot());
        }
    }

    /**
     * Once per world, before the first player arrives: whatever decoration or a neighbouring piece left where the
     * square's template has air (a tree, a boulder, a stray block in front of a door) is removed.
     */
    private static void clearCentre(ServerLevel overworld, SolaceWorldData data) {
        if (data.centreCleared()) return;
        BlockPos home = homeVillage(overworld);
        var piece = home == null ? null : VillageBuildingLocator.findPiece(overworld, home, PRISON_CENTRE);
        var template = overworld.getStructureManager().get(PRISON_CENTRE).orElse(null);
        if (piece == null || template == null) return;
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setRotation(piece.getRotation());
        int cleared = 0;
        for (var info : template.filterBlocks(piece.getPosition(), settings, net.minecraft.world.level.block.Blocks.AIR)) {
            if (!overworld.getBlockState(info.pos()).isAir()) {
                overworld.setBlock(info.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                cleared++;
            }
        }
        LOGGER.info("[Solace] Cleared {} stray blocks from the village square.", cleared);
        data.setCentreCleared();
    }

    /**
     * The cell guard comes from a one-entity jigsaw piece, which some worlds lose (the piece isn't placed or the
     * guard walks off). On a player's first placement a guard is made to stand at the jigsaw's spot, and is pinned
     * there with Guard Villagers' own patrol point.
     */
    private static void ensureCellGuard(ServerLevel overworld) {
        BlockPos home = homeVillage(overworld);
        var piece = home == null ? null : VillageBuildingLocator.findPiece(overworld, home, PRISON_CENTRE);
        var template = overworld.getStructureManager().get(PRISON_CENTRE).orElse(null);
        var guardType = net.minecraft.world.entity.EntityType.byString(GUARD.toString()).orElse(null);
        if (piece == null || template == null || guardType == null) return;
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setRotation(piece.getRotation());
        BlockPos spot = null;
        for (var info : template.filterBlocks(piece.getPosition(), settings, net.minecraft.world.level.block.Blocks.JIGSAW)) {
            if (info.nbt() != null && PRISON_GUARD_POOL.equals(info.nbt().getString("pool"))) spot = info.pos().above();
        }
        if (spot == null) return;
        if (!overworld.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(spot))) {
            LOGGER.warn("[Solace] Cell guard check skipped: entities at {} not loaded yet.", spot);
            return;
        }
        var around = new net.minecraft.world.phys.AABB(spot).inflate(2.5);
        if (!overworld.getEntities(guardType, around, e -> true).isEmpty()) return;
        var guard = guardType.create(overworld);
        if (!(guard instanceof net.minecraft.world.entity.Mob mob)) return;
        mob.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, overworld.random.nextFloat() * 360F, 0F);
        mob.finalizeSpawn(overworld, overworld.getCurrentDifficultyAt(spot), net.minecraft.world.entity.MobSpawnType.STRUCTURE, null, null);
        mob.setPersistenceRequired();
        // Guard Villagers' patrol point keeps him in the cell; written through NBT to avoid a compile dependency.
        var tag = mob.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.putInt("PatrolPosX", spot.getX());
        tag.putInt("PatrolPosY", spot.getY());
        tag.putInt("PatrolPosZ", spot.getZ());
        tag.putBoolean("Patrolling", true);
        mob.load(tag);
        overworld.addFreshEntity(mob);
        LOGGER.info("[Solace] Placed the cell guard at {}.", spot);
    }

    private static BlockPos prisonSleepingBag(ServerLevel overworld) {
        BlockPos home = homeVillage(overworld);
        if (home == null || !ForgeRegistries.BLOCKS.containsKey(SLEEPING_BAG)) return null;
        BoundingBox centre = VillageBuildingLocator.find(overworld, home, PRISON_CENTRE);
        if (centre == null) return null;
        return VillageBuildingLocator.findBlock(overworld, centre,
                block -> SLEEPING_BAG.equals(ForgeRegistries.BLOCKS.getKey(block.getState().getBlock())));
    }

    private static SolaceWorldData data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(SolaceWorldData::load, SolaceWorldData::new, DATA_NAME);
    }
}
