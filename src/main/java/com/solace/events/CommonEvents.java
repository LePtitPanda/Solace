package com.solace.events;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.logging.LogUtils;
import com.solace.compat.GulingSentinelProofSupport;
import com.solace.compat.IntegratedApiLocatorShutdownSupport;
import com.solace.compat.InstrumentCockroachBandSupport;
import com.solace.compat.PreserverPlacedBlockSupport;
import com.solace.config.EnchantingReworkConfig;
import com.solace.config.PerformanceConfig;
import com.solace.loot.LootEditorConfig;
import com.solace.loot.LootExtraDetector;
import com.solace.performance.ServerWorkScheduler;
import com.solace.performance.VMinusIngredientFilterCache;
import com.solace.spawn.OverworldSpawnManager;
import com.solace.world.HomeVillage;
import com.solace.world.IntroVillageStructureProtection;
import com.solace.world.JigsawVillageBuildingTool;
import com.solace.world.VillageBarrelGolemLimiter;
import com.solace.world.VillageBuildingLocator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.blocks.BlockPredicateArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.function.Predicate;

public final class CommonEvents {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation MOON_ID = ResourceLocation.fromNamespaceAndPath("ad_astra", "moon");
    private static final ResourceLocation GULING_SENTINEL_ID = ResourceLocation.fromNamespaceAndPath("eeeabsmobs", "guling_sentinel");

    private CommonEvents() {
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ServerWorkScheduler.registerLevel(level);
            HomeVillage.onOverworldLoad(level);
        }
    }

    /**
     * A new world's spawn is chosen after the overworld's Load event, so vanilla would undo the move to the prison
     * made at load and the first player would join near 0,0. Keep the prison as the first spawn instead.
     */
    @SubscribeEvent
    public static void onCreateSpawnPosition(LevelEvent.CreateSpawnPosition event) {
        if (event.getLevel() instanceof ServerLevel level && HomeVillage.keepPrisonSpawn(level, event.getSettings())) {
            event.setCanceled(true);
        }
    }

    /** Survival placements a Stone Preserver cannot see would become unbreakable there; see PreserverPlacedBlockSupport. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof net.minecraft.world.entity.player.Player player)
                || player.getAbilities().instabuild || !ModList.get().isLoaded("dungeonnowloading")) {
            return;
        }
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            multi.getReplacedBlockSnapshots().forEach(s -> PreserverPlacedBlockSupport.markPlaced(level, s.getPos()));
        } else {
            PreserverPlacedBlockSupport.markPlaced(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            IntroVillageStructureProtection.clearTarget(level);
            ServerWorkScheduler.unregisterLevel(level);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        ServerWorkScheduler.onServerTick(event);
        LootExtraDetector.onServerTick(event);
        if (event.phase == TickEvent.Phase.END && !RINGING.isEmpty()) {
            RINGING.removeIf(CommonEvents::tickRing);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        LootExtraDetector.start(event.getServer(), false, null);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        IntroVillageStructureProtection.reset();
        LootExtraDetector.reset(event.getServer());
        ServerWorkScheduler.reset(event.getServer());
        IntegratedApiLocatorShutdownSupport.shutdownAfterWorldSave();
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new SimplePreparableReloadListener<Void>() {
            @Override
            protected Void prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
                return null;
            }

            @Override
            protected void apply(Void ignored, ResourceManager resourceManager, ProfilerFiller profiler) {
                EnchantingReworkConfig.reload();
                LootEditorConfig.load();
                OverworldSpawnManager.reload();
            }
        });
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        InstrumentCockroachBandSupport.tryGiveInstrumentToMob(event);
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        if (VillageBarrelGolemLimiter.shouldRejectJoin(level, event.getEntity())) {
            event.setCanceled(true);
            return;
        }

        if (!MOON_ID.equals(level.dimension().location())
                || !GULING_SENTINEL_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(event.getEntity().getType()))
                || !ModList.get().isLoaded("ad_astra_giselle_addon")) {
            return;
        }

        GulingSentinelProofSupport.applyGravityProof(event.getEntity());
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        InstrumentCockroachBandSupport.tick(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            HomeVillage.placeNewPlayer(player);
        }
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST) // after mods that place him themselves
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player) {
            HomeVillage.respawn(player);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("solace")
                .then(Commands.literal("what_building")
                        .executes(context -> whatBuilding(context.getSource())))
                .then(Commands.literal("village_buildings")
                        .executes(context -> listVillageBuildings(context.getSource())))
                .then(Commands.literal("at_building")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("building", ResourceLocationArgument.id())
                                .executes(context -> reportBuilding(context, null))
                                .then(Commands.literal("run")
                                        .redirect(dispatcher.getRoot(), context -> atBuilding(context, null)))
                                .then(Commands.literal("on")
                                        .then(Commands.argument("block", BlockPredicateArgument.blockPredicate(event.getBuildContext()))
                                                .executes(context -> reportBuilding(context, BlockPredicateArgument.getBlockPredicate(context, "block")))
                                                .then(Commands.literal("run")
                                                        .redirect(dispatcher.getRoot(), context -> atBuilding(context,
                                                                BlockPredicateArgument.getBlockPredicate(context, "block"))))))))
                .then(Commands.literal("ring_bell")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> ringBells(context.getSource())))
                .then(Commands.literal("performance")
                        .executes(context -> showPerformanceStatus(context.getSource()))
                        .then(Commands.literal("reload")
                                .requires(source -> source.hasPermission(4))
                                .executes(context -> reloadPerformanceConfig(context.getSource()))))
                .then(Commands.literal("spawns")
                        .executes(context -> showSpawnStatus(context.getSource()))
                        .then(Commands.literal("reload")
                                .requires(source -> source.hasPermission(4))
                                .executes(context -> reloadSpawnConfig(context.getSource()))))
                .then(Commands.literal("village_jigsaws")
                        .then(Commands.literal("place_test")
                                .requires(source -> source.hasPermission(4))
                                .executes(context -> runVillageJigsawPlacementTest(context.getSource(), "command")))
                        .executes(context -> showVillageJigsaws(context.getSource()))));

        dispatcher.register(Commands.literal("what_building")
                .executes(context -> whatBuilding(context.getSource())));
        dispatcher.register(Commands.literal("village_buildings")
                .executes(context -> listVillageBuildings(context.getSource())));
    }

    private static int showPerformanceStatus(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(ServerWorkScheduler.describeStatus(source.getServer())), false);
        if (ModList.get().isLoaded("vminus")) {
            source.sendSuccess(() -> Component.literal(VMinusIngredientFilterCache.describeStatus()), false);
        }
        return 1;
    }

    private static int reloadPerformanceConfig(CommandSourceStack source) {
        PerformanceConfig.reload();
        source.sendSuccess(() -> Component.literal("Reloaded Solace performance prototype config."), false);
        return showPerformanceStatus(source);
    }

    private static int showSpawnStatus(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(OverworldSpawnManager.describeStatus()), false);
        return 1;
    }

    private static int reloadSpawnConfig(CommandSourceStack source) {
        OverworldSpawnManager.reload();
        source.sendSuccess(() -> Component.literal("Reloaded Astralis native spawn configuration."), false);
        return showSpawnStatus(source);
    }

    private static int showVillageJigsaws(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("Configured plains village building rules: " + JigsawVillageBuildingTool.describeUniqueTargets()), false);

        java.util.List<String> reports = JigsawVillageBuildingTool.describeRecentReports();
        if (reports.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No plains village jigsaw reports recorded yet."), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Recent plains village jigsaw reports:"), false);
        for (String report : reports) {
            source.sendSuccess(() -> Component.literal(report), false);
        }

        return reports.size();
    }

    private static int runVillageJigsawPlacementTest(CommandSourceStack source, String reason) {
        Vec3 position = source.getPosition();
        CommandSourceStack testSource = source
                .withPermission(4)
                .withSuppressedOutput()
                .withPosition(position)
                .withRotation(Vec2.ZERO);
        String command = "place jigsaw minecraft:village/plains/town_centers minecraft:bottom 8 "
                + (int) Math.floor(position.x) + " "
                + (int) Math.floor(position.y) + " "
                + (int) Math.floor(position.z);
        int result = source.getServer().getCommands().performPrefixedCommand(testSource, command);
        java.util.List<String> reports = JigsawVillageBuildingTool.describeRecentReports();
        LOGGER.info("[Solace] Village jigsaw placement test ({}) ran `{}` result {}; reports: {}", reason, command, result, reports);

        source.sendSuccess(() -> Component.literal("Placed plains village jigsaw test; command result " + result + "."), false);
        if (reports.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No plains village jigsaw reports recorded yet."), false);
        } else {
            for (String report : reports) {
                source.sendSuccess(() -> Component.literal(report), false);
            }
        }
        return result;
    }

    private static final SimpleCommandExceptionType NO_BUILDING = new SimpleCommandExceptionType(
            Component.literal("That building (or that block in it) is not in the home village or the village here."));

    private record BuildingSpot(ServerLevel level, BlockPos pos) {
    }

    /**
     * Where a building is: in the home village first, else in the village at the command's position.
     * With a block predicate, the matching block inside the building (e.g. #minecraft:beds); otherwise the
     * building's floor centre.
     */
    private static BuildingSpot buildingSpot(CommandContext<CommandSourceStack> context,
                                             Predicate<BlockInWorld> block) throws CommandSyntaxException {
        ResourceLocation building = ResourceLocationArgument.getId(context, "building");
        CommandSourceStack source = context.getSource();
        ServerLevel overworld = source.getServer().overworld();
        BlockPos home = HomeVillage.homeVillage(overworld);
        ServerLevel level = overworld;
        BoundingBox box = home == null ? null : VillageBuildingLocator.find(overworld, home, building);
        if (box == null) {
            level = source.getLevel();
            box = VillageBuildingLocator.find(level, BlockPos.containing(source.getPosition()), building);
        }
        if (box == null) {
            throw NO_BUILDING.create();
        }
        BlockPos pos = block == null ? new BlockPos(box.getCenter().getX(), box.minY(), box.getCenter().getZ())
                : VillageBuildingLocator.findBlock(level, box, block);
        if (pos == null) {
            throw NO_BUILDING.create();
        }
        return new BuildingSpot(level, pos);
    }

    /** A bell being rung for a while: {@code left} strikes, one every {@link #RING_GAP} ticks. */
    private static final class Ring {
        final ServerLevel level;
        final BlockPos pos;
        int left = RING_STRIKES;
        int wait;

        Ring(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }
    }

    private static final java.util.List<Ring> RINGING = new java.util.ArrayList<>();
    private static final int RING_STRIKES = 16;
    private static final int RING_GAP = 25;

    /** One tick of a ringing bell; true once it is done. */
    private static boolean tickRing(Ring ring) {
        if (--ring.wait > 0) {
            return false;
        }
        ring.wait = RING_GAP;
        if (!(ring.level.getBlockState(ring.pos).getBlock() instanceof net.minecraft.world.level.block.BellBlock bell)) {
            return true;
        }
        bell.attemptToRing(null, ring.level, ring.pos, null);
        // The bell's own sound carries ~32 blocks; this one carries ~128, so the whole valley hears it.
        ring.level.playSound(null, ring.pos, net.minecraft.sounds.SoundEvents.BELL_BLOCK,
                net.minecraft.sounds.SoundSource.BLOCKS, 8.0F, 1.0F);
        return --ring.left <= 0;
    }

    /** "/solace ring_bell": rings every bell within 40 blocks for ~20 s, as if a player kept striking it. */
    private static int ringBells(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos at = BlockPos.containing(source.getPosition());
        int rung = 0;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-40, -16, -40), at.offset(40, 16, 40))) {
            if (level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.BellBlock) {
                RINGING.add(new Ring(level, pos.immutable()));
                rung++;
            }
        }
        int count = rung;
        source.sendSuccess(() -> Component.literal("Ringing " + count + " bell(s)."), false);
        return rung;
    }

    /** "/solace at_building <building> [on <block>] run <command>": runs the command positioned there. */
    private static CommandSourceStack atBuilding(CommandContext<CommandSourceStack> context,
                                                 Predicate<BlockInWorld> block) throws CommandSyntaxException {
        BuildingSpot spot = buildingSpot(context, block);
        return context.getSource().withLevel(spot.level()).withPosition(Vec3.atBottomCenterOf(spot.pos()));
    }

    private static int reportBuilding(CommandContext<CommandSourceStack> context,
                                      Predicate<BlockInWorld> block) throws CommandSyntaxException {
        BlockPos pos = buildingSpot(context, block).pos();
        context.getSource().sendSuccess(() -> Component.literal(ResourceLocationArgument.getId(context, "building")
                + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ()), false);
        return 1;
    }

    private static int whatBuilding(CommandSourceStack source) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.literal("Only players can query buildings."));
            return 0;
        }

        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        StructureManager structureManager = level.structureManager();
        java.util.Map<net.minecraft.world.level.levelgen.structure.Structure, ?> structures = structureManager.getAllStructuresAt(pos);

        boolean foundPiece = false;
        for (net.minecraft.world.level.levelgen.structure.Structure structure : structures.keySet()) {
            ResourceLocation structureId = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(structure);
            if (structureId == null || !structureId.getPath().contains("village")) {
                continue;
            }

            net.minecraft.world.level.levelgen.structure.StructureStart start = structureManager.getStructureAt(pos, structure);
            if (start == null || !start.isValid()) {
                continue;
            }

            for (net.minecraft.world.level.levelgen.structure.StructurePiece piece : start.getPieces()) {
                if (piece.getBoundingBox().isInside(pos)) {
                    if (piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece poolPiece) {
                        java.util.Optional<ResourceLocation> templateId = JigsawVillageBuildingTool.templateId(poolPiece.getElement());
                        if (templateId.isPresent()) {
                            source.sendSuccess(() -> Component.literal("You are standing in village building: " + templateId.get().toString()), false);
                            foundPiece = true;
                            break;
                        }
                    }
                }
            }
            if (foundPiece) break;
        }

        if (!foundPiece) {
            source.sendFailure(Component.literal("You are not standing inside any village building piece."));
            return 0;
        }
        return 1;
    }

    private static int listVillageBuildings(CommandSourceStack source) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.literal("Only players can list village buildings."));
            return 0;
        }

        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        StructureManager structureManager = level.structureManager();
        java.util.Map<net.minecraft.world.level.levelgen.structure.Structure, ?> structures = structureManager.getAllStructuresAt(pos);

        net.minecraft.world.level.levelgen.structure.StructureStart villageStart = null;
        ResourceLocation villageId = null;
        for (net.minecraft.world.level.levelgen.structure.Structure structure : structures.keySet()) {
            ResourceLocation structureId = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(structure);
            if (structureId != null && structureId.getPath().contains("village")) {
                net.minecraft.world.level.levelgen.structure.StructureStart start = structureManager.getStructureAt(pos, structure);
                if (start != null && start.isValid()) {
                    villageStart = start;
                    villageId = structureId;
                    break;
                }
            }
        }

        if (villageStart == null || villageId == null) {
            source.sendFailure(Component.literal("You are not inside a village."));
            return 0;
        }

        java.util.Map<ResourceLocation, Integer> counts = new java.util.LinkedHashMap<>();
        for (net.minecraft.world.level.levelgen.structure.StructurePiece piece : villageStart.getPieces()) {
            if (piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece poolPiece) {
                java.util.Optional<ResourceLocation> templateId = JigsawVillageBuildingTool.templateId(poolPiece.getElement());
                templateId.ifPresent(id -> {
                    String path = id.getPath();
                    if (path.contains("streets/") || path.contains("villagers/") || path.contains("common/") || path.contains("terminators/")) {
                        return;
                    }
                    counts.merge(id, 1, Integer::sum);
                });
            }
        }

        if (counts.isEmpty()) {
            source.sendFailure(Component.literal("No building pieces found in this village."));
            return 0;
        }

        final ResourceLocation finalVillageId = villageId;
        source.sendSuccess(() -> Component.literal("Buildings in village (" + finalVillageId.toString() + "):"), false);
        for (java.util.Map.Entry<ResourceLocation, Integer> entry : counts.entrySet()) {
            final ResourceLocation key = entry.getKey();
            final int count = entry.getValue();
            source.sendSuccess(() -> Component.literal("- " + key.toString() + " x" + count), false);
        }

        return counts.size();
    }
}
