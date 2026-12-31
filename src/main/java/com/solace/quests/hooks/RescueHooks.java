package com.solace.quests.hooks;

import com.solace.item.BuildingSchematicItem;
import com.solace.quests.api.QuestApi;
import com.solace.quests.dialogue.DialogueManager;
import com.solace.quests.npc.NpcRegistry;
import com.solace.quests.state.Areas;
import com.solace.quests.state.QuestEngine;
import com.solace.quests.state.ServerCtx;
import com.solace.registry.SolaceEntities;
import com.solace.world.HomeVillage;
import com.solace.world.VillageBeds;
import com.solace.world.VillageBuildingLocator;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerDataHolder;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chapter 1, part II (P2.1 to P2.2): what the quest files cannot say. Objective handlers: {@code village_second} (one per
 * second spent in Bellhaven), {@code wrangler_back} (a day after {@code wrangler_leaves}) and {@code captive_home} (the
 * freed Leatherworker is in Bellhaven). Effects: {@code wrangler_leaves} and {@code wrangler_horse} (data: the breed).
 */
public final class RescueHooks {
    private static final String BELLHAVEN = "bellhaven";
    private static final ResourceLocation STABLE = new ResourceLocation("astralis", "stable");

    private static final ResourceLocation WRANGLER = new ResourceLocation("astralis", "wrangler");
    private static final ResourceLocation WRANGLER_JOB = new ResourceLocation("icys-better-horses", "wrangler");
    private static final String BACK_AT = "c1.wrangler_back";
    private static final String ARRIVING = "c1.wrangler_arriving";
    private static final String STOCK = "astralis_stable_stock";
    private static final List<String> BREEDS = List.of("haflinger", "friesian", "morgan", "percheron");
    /** Two blocks of the schematic each horse stands between: the three pens, then the front room. */
    private static final int[][] PENS = {{1, 7, 2, 7}, {4, 7, 5, 7}, {7, 7, 8, 7}, {5, 3, 6, 3}};

    private static final String LEATHERWORKER = "astralis:leatherworker";
    private static final String FREE = "c1.leatherworker_free";
    /** On the freed Leatherworker until home: the cell to go back to on death. */
    private static final String CELL = "solace_cell";
    private static final String WAITED = "solace_waited";
    private static final String CAPTIVE = "astralis_captive_leatherworker";
    private static final ResourceLocation TANNERY = new ResourceLocation("minecraft", "village/plains/houses/plains_tannery_1");
    private static final Map<UUID, Villager> FOLLOWING = new HashMap<>();
    private static final Map<UUID, Trail> TRAILS = new HashMap<>();

    private static final String HORSE_ID = "horse:id";
    private static final String HORSE_SPOT = "building:astralis:horse";
    private static final String ORDER_BOARD = "building:astralis:order_board";
    private static final ResourceLocation SQUARE = new ResourceLocation("minecraft", "village/plains/town_centers/plains_meeting_point_2");
    private static final BlockPos BOARD_IN_SQUARE = new BlockPos(11, 9, 19);

    private static final String RUVO = "astralis_captain_ruvo";
    private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();

    private RescueHooks() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.register(RescueHooks.class);
        QuestApi.registerEffect("wrangler_leaves", (player, data) ->
                QuestApi.setVariable(player, BACK_AT, (int) player.server.overworld().getDayTime() + 24000));
        QuestApi.registerEffect("wrangler_horse", (player, data) -> giveHorse(player, data.replace("\"", "")));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.level().dimension() != ServerLevel.OVERWORLD) return;
        // Often enough that the villager's own wandering never gets a turn in between.
        if (player.tickCount % 2 == 0 && FOLLOWING.containsKey(player.getUUID())) follow(player, FOLLOWING.get(player.getUUID()));
        if (player.tickCount % 20 != 0) return;
        horse(player);
        if (QuestApi.inArea(player, BELLHAVEN)) {
            orderBoard(player);
            findWrangler(player);
        }
        if (QuestApi.inArea(player, BELLHAVEN)) QuestApi.fire(player, "village_second", 1);
        if (QuestApi.wants(player, "wrangler_back")) away(player);
        if (QuestApi.hasFlag(player, ARRIVING)) arrive(player);
        if (QuestApi.wants(player, "captive_home")) escort(player);
    }

    // ---------- places the markers point at ("building" markers read these) ----------

    /** Where the player left their horse: the one last ridden. No spot while riding it. */
    private static void horse(ServerPlayer player) {
        ServerCtx ctx = QuestEngine.ctx(player);
        Map<String, String> positions = ctx.data().positions;
        if (player.getVehicle() instanceof AbstractHorse horse) {
            String id = horse.getStringUUID();
            if (positions.remove(HORSE_SPOT) != null | !id.equals(positions.put(HORSE_ID, id))) ctx.changed();
            return;
        }
        String id = positions.get(HORSE_ID);
        Entity horse = id == null ? null : player.serverLevel().getEntity(UUID.fromString(id));
        if (horse == null || !horse.isAlive()) return; // unloaded: where it was last seen
        BlockPos at = horse.blockPosition();
        String spot = "minecraft:overworld " + at.getX() + " " + at.getY() + " " + at.getZ();
        if (!spot.equals(positions.put(HORSE_SPOT, spot))) ctx.changed();
    }

    private static void orderBoard(ServerPlayer player) {
        ServerCtx ctx = QuestEngine.ctx(player);
        BlockPos home = HomeVillage.homeVillage(player.serverLevel());
        if (home == null || ctx.data().positions.containsKey(ORDER_BOARD)) return;
        var piece = VillageBuildingLocator.findPiece(player.serverLevel(), home, SQUARE);
        if (piece == null) return;
        BlockPos at = StructureTemplate.calculateRelativePosition(new StructurePlaceSettings().setRotation(piece.getRotation()),
                BOARD_IN_SQUARE).offset(piece.getPosition());
        ctx.data().positions.put(ORDER_BOARD, "minecraft:overworld " + at.getX() + " " + at.getY() + " " + at.getZ());
        ctx.changed();
    }

    // ---------- the Wrangler ----------

    /** The story stops without a Wrangler: a village that was generated without one, or whose Wrangler died, gets one. */
    private static void findWrangler(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        NpcRegistry registry = NpcRegistry.get(player.server);
        if (!"active".equals(QuestApi.state(player, "astralis:c1/main/p2_1b_wranglers_stable")) || stable(player) != null
                || registry.bound(WRANGLER) != null) return;
        ServerCtx ctx = QuestEngine.ctx(player);
        BlockPos home = HomeVillage.homeVillage(level);
        var tannery = home == null ? null : VillageBuildingLocator.find(level, home, TANNERY);
        BlockPos at = tannery != null ? tannery.getCenter().atY(tannery.minY() + 1)
                : level.getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), player.blockPosition(), 96, PoiManager.Occupancy.ANY).orElse(null);
        if (at == null || !level.isPositionEntityTicking(at)
                || NpcRegistry.nearest(ctx, ctx.content().npcs.get(WRANGLER), 160) != null) return;
        BlockPos spot = BlockPos.betweenClosedStream(at.offset(-4, -1, -4), at.offset(4, 2, 4))
                .filter(pos -> level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                        && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                        && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty())
                .map(BlockPos::immutable).min(Comparator.comparingDouble(pos -> pos.distSqr(at))).orElse(null);
        if (spot != null) spawnWrangler(player, spot);
    }

    private static void spawnWrangler(ServerPlayer player, BlockPos at) {
        ServerLevel level = player.serverLevel();
        Villager wrangler = EntityType.VILLAGER.create(level);
        VillagerProfession job = ForgeRegistries.VILLAGER_PROFESSIONS.getValue(WRANGLER_JOB);
        if (wrangler == null || job == null) return;
        wrangler.moveTo(Vec3.atBottomCenterOf(at));
        wrangler.setVillagerData(wrangler.getVillagerData().setProfession(job));
        level.addFreshEntity(wrangler);
        NpcRegistry.get(player.server).bind(WRANGLER.toString(), wrangler, true);
        VillageBeds.settle(wrangler, at);
    }

    private static void away(ServerPlayer player) {
        Entity wrangler = NpcRegistry.get(player.server).entity(player.server, WRANGLER);
        if (wrangler != null) {
            if (DialogueManager.npc(player) == wrangler) return; // still talking
            if (wrangler instanceof Villager villager) { // discarding alone would leave the bed taken for good
                villager.releasePoi(MemoryModuleType.HOME);
                villager.releasePoi(MemoryModuleType.JOB_SITE);
            }
            wrangler.discard(); // the registry keeps who it was
        }
        long left = QuestApi.getVariable(player, BACK_AT) - player.server.overworld().getDayTime();
        if (left <= 0 || left > 24000) { // more than a day: someone set the clock back
            QuestApi.setFlag(player, ARRIVING, true);
            QuestApi.fire(player, "wrangler_back", 1);
        }
    }

    /** The Wrangler and four horses appear at the stable once it is loaded, wherever the player was when the day ended. */
    private static void arrive(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BuildingSchematicItem.Site stable = stable(player);
        if (stable == null) {
            QuestApi.setFlag(player, ARRIVING, false);
            return;
        }
        BlockPos door = stable.at(8, 0, 0);
        if (!level.isPositionEntityTicking(door) || !level.isPositionEntityTicking(stable.at(0, 0, 9))) return;
        QuestApi.setFlag(player, ARRIVING, false);
        spawnWrangler(player, door);
        for (int i = 0; i < PENS.length; i++) {
            int[] pen = PENS[i];
            spawnHorse(level, BREEDS.get(i), Vec3.atBottomCenterOf(stable.at(pen[0], 0, pen[1]))
                    .add(Vec3.atBottomCenterOf(stable.at(pen[2], 0, pen[3]))).scale(0.5));
        }
    }

    private static BuildingSchematicItem.Site stable(ServerPlayer player) {
        return BuildingSchematicItem.Site.parse(QuestEngine.ctx(player).data().positions.get("site:" + STABLE));
    }

    private static AbstractHorse spawnHorse(ServerLevel level, String breed, Vec3 at) {
        if (!(create(level, "icys-better-horses:" + breed + "_horse", at) instanceof AbstractHorse horse)) return null;
        horse.setAge(0);
        horse.addTag(STOCK);
        return horse;
    }

    private static void giveHorse(ServerPlayer player, String breed) {
        ServerLevel level = player.serverLevel();
        ResourceLocation type = new ResourceLocation("icys-better-horses", breed + "_horse");
        AbstractHorse horse = level.getEntitiesOfClass(AbstractHorse.class, player.getBoundingBox().inflate(64),
                        candidate -> candidate.isAlive() && candidate.getTags().contains(STOCK)
                                && type.equals(ForgeRegistries.ENTITY_TYPES.getKey(candidate.getType())))
                .stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (horse == null) horse = spawnHorse(level, breed, player.position()); // it died or ran off
        if (horse == null) return;
        horse.removeTag(STOCK);
        horse.setOwnerUUID(player.getUUID());
        horse.setTamed(true);
        horse.equipSaddle(SoundSource.NEUTRAL);
        QuestEngine.ctx(player).data().positions.put(HORSE_ID, horse.getStringUUID());
    }

    // ---------- the Leatherworker ----------

    /** A captive wears a prisoner's rags, not the clothes of a job. On join: spawning dresses them for the biome. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity().getTags().contains(CAPTIVE)
                && event.getEntity() instanceof VillagerDataHolder captive && !(captive instanceof Villager)) {
            captive.setVillagerData(new VillagerData(SolaceEntities.PRISONER.get(), VillagerProfession.NONE, 2));
        }
    }

    /** A captive became a free villager, by the dialogue or by Goety's own unshackling. */
    public static void freed(Entity captive, Entity villager) {
        if (captive instanceof Villager || !(villager instanceof Villager)
                || !LEATHERWORKER.equals(NpcRegistry.identity(villager))) return;
        villager.setInvulnerable(false); // the captive is
        Villager free = (Villager) villager;
        if (free.getVillagerData().getProfession() != VillagerProfession.LEATHERWORKER
                || free.getVillagerData().getType() == SolaceEntities.PRISONER.get()) {
            free.setVillagerData(new VillagerData(VillagerType.PLAINS, VillagerProfession.LEATHERWORKER, 2));
        }
        free.setVillagerXp(Math.max(10, free.getVillagerXp())); // without experience the job would be lost
        // Bound a moment ago, still jobless: without this the new job reads as a change of job and unbinds him.
        NpcRegistry.get(captive.getServer()).remember(LEATHERWORKER, villager);
        villager.getPersistentData().putLong(CELL, captive.blockPosition().asLong());
        captive.getServer().getPlayerList().getPlayers().forEach(player -> QuestApi.setFlag(player, FREE, true));
    }

    private static void escort(ServerPlayer player) {
        FOLLOWING.remove(player.getUUID());
        if (!(QuestApi.npc(player.server, LEATHERWORKER) instanceof Villager villager) || !villager.isAlive()
                || villager.level() != player.level() || !villager.getPersistentData().contains(CELL)) return;
        if (Areas.get(player.server).contains(BELLHAVEN, "minecraft:overworld", villager.getX(), villager.getZ())
                // Near the bell, not at the first field: set down at the edge he would be left behind there, far from any bed.
                && player.serverLevel().getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), villager.blockPosition(), 48, PoiManager.Occupancy.ANY).isPresent()) {
            villager.stopRiding();
            villager.getPersistentData().remove(CELL);
            // A bed or a workplace claimed at the outpost or on the way: he would walk back to it.
            for (var place : List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT)) {
                villager.releasePoi(place);
                villager.getBrain().eraseMemory(place);
            }
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            ServerLevel level = player.serverLevel();
            BlockPos home = HomeVillage.homeVillage(level);
            var tannery = home == null ? null : VillageBuildingLocator.find(level, home, TANNERY);
            VillageBeds.settle(villager, tannery != null ? tannery.getCenter() : home != null ? home : villager.blockPosition());
            QuestApi.fire(player, "captive_home", 1);
            return;
        }
        if (villager.isPassenger()) return;
        double distance = villager.distanceTo(player);
        if (player.getVehicle() instanceof AbstractHorse horse) {
            // Towers have ladders and corners a villager can't manage: after 15 seconds of waiting he is simply there.
            int waited = villager.getPersistentData().getInt(WAITED) + 1;
            if (distance < 5 || (distance < 40 && waited > 15)) {
                waited = 0;
                villager.startRiding(horse);
            }
            villager.getPersistentData().putInt(WAITED, waited);
        }
        // Follows on foot out of the tower, but no further: the way home needs the horse.
        BlockPos cell = BlockPos.of(villager.getPersistentData().getLong(CELL));
        if (!villager.isPassenger() && distance < 64
                && Math.hypot(player.getX() - cell.getX(), player.getZ() - cell.getZ()) < 48) {
            FOLLOWING.put(player.getUUID(), villager);
        } else {
            TRAILS.remove(player.getUUID());
        }
    }

    /**
     * Walks where the player walked, step by step. Heading straight for a player who is floors below sends a villager
     * to whichever spot looks closest, up and down the tower.
     */
    private static void follow(ServerPlayer player, Villager villager) {
        if (!villager.isAlive() || villager.isPassenger()) return;
        Trail trail = TRAILS.computeIfAbsent(player.getUUID(), id -> new Trail());
        BlockPos feet = player.blockPosition();
        if (player.onGround() && (trail.steps.isEmpty() || trail.steps.peekLast().distManhattan(feet) >= 2)) trail.steps.addLast(feet);
        // The furthest step already reached; everything before it was a detour.
        int reached = 0, index = 0;
        for (BlockPos step : trail.steps) {
            index++;
            if (Math.abs(step.getY() - villager.getY()) < 1.2 && villager.position().distanceToSqr(Vec3.atBottomCenterOf(step)) < 2.5) reached = index;
        }
        for (int i = 0; i < reached; i++) trail.steps.pollFirst();
        if (reached > 0) trail.since = villager.tickCount;
        boolean close = villager.distanceToSqr(player) < 9 && Math.abs(villager.getY() - player.getY()) < 1.5;
        if (close) trail.steps.clear();
        BlockPos next = close || trail.steps.isEmpty() ? villager.blockPosition() : trail.steps.peekFirst();
        if (close || trail.steps.isEmpty() || villager.tickCount < trail.since) trail.since = villager.tickCount;
        if (villager.tickCount - trail.since > 60) { // a ladder, a drop, a shut door: simply there
            villager.teleportTo(next.getX() + 0.5, next.getY(), next.getZ() + 0.5);
            trail.since = villager.tickCount;
        }
        BehaviorUtils.setWalkAndLookTargetMemories(villager, next, villager.distanceTo(player) > 8 ? 0.8F : 0.6F, 0);
        villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
    }

    private static final class Trail {
        private final ArrayDeque<BlockPos> steps = new ArrayDeque<>();
        private int since;
    }

    /** Killed on the way home: back in the cell, to be freed again. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Villager villager) || !(villager.level() instanceof ServerLevel level)
                || !villager.getPersistentData().contains(CELL)) return;
        BlockPos cell = BlockPos.of(villager.getPersistentData().getLong(CELL));
        CompoundTag was = villager.saveWithoutId(new CompoundTag());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "goety:prisoner");
        for (String key : new String[] {"Xp", "Offers", "CustomName"}) {
            if (was.contains(key)) tag.put(key, was.get(key).copy());
        }
        ListTag tags = new ListTag();
        for (String name : new String[] {"astralis_prof_leatherworker", CAPTIVE,
                NpcRegistry.IDENTITY + "=" + LEATHERWORKER}) {
            tags.add(StringTag.valueOf(name));
        }
        tag.put("Tags", tags);
        tag.putBoolean("Invulnerable", true);
        level.getChunk(cell);
        Entity prisoner = EntityType.loadEntityRecursive(tag, level, entity -> {
            entity.moveTo(Vec3.atBottomCenterOf(cell));
            return entity;
        });
        if (prisoner == null) return;
        if (prisoner instanceof Mob mob) mob.setPersistenceRequired();
        level.addFreshEntity(prisoner);
        level.getServer().getPlayerList().getPlayers().forEach(player -> QuestApi.setFlag(player, FREE, false));
    }

    // ---------- Captain Ruvo ----------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (!event.getEntity().getTags().contains(RUVO) || !(event.getEntity() instanceof Mob ruvo)
                || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        float left = ruvo.getHealth() - event.getAmount();
        if (ruvo.addTag("solace_met")) say(player, "A villager with a sword. How brave.");
        if (left > 0 && left <= ruvo.getMaxHealth() / 2 && ruvo.addTag("solace_called")) {
            say(player, "The Augur will have you either way, star-fallen.");
        }
    }

    /** Boss bar for everyone within 32 blocks, from the moment he picks a fight or is hit. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().tickCount % 5 != 0 || !(event.getEntity().level() instanceof ServerLevel level)
                || !event.getEntity().getTags().contains(RUVO) || !(event.getEntity() instanceof Mob ruvo)) return;
        boolean fighting = ruvo.isAlive() && (ruvo.getTarget() instanceof ServerPlayer || ruvo.getTags().contains("solace_met"));
        ServerBossEvent bar = BARS.get(ruvo.getUUID());
        if (bar == null) {
            if (!fighting) return;
            bar = new ServerBossEvent(ruvo.getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
            BARS.put(ruvo.getUUID(), bar);
        }
        bar.setProgress(Math.min(1, ruvo.getHealth() / ruvo.getMaxHealth()));
        for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
            if (!fighting || player.level() != level || player.isRemoved() || player.distanceTo(ruvo) > 32) bar.removePlayer(player);
        }
        if (!fighting) return;
        for (ServerPlayer player : level.players()) {
            if (player.distanceTo(ruvo) <= 32) bar.addPlayer(player);
        }
    }

    /** Dead or unloaded: a loaded one gets a new bar. */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        ServerBossEvent bar = event.getLevel().isClientSide() ? null : BARS.remove(event.getEntity().getUUID());
        if (bar != null) bar.removeAllPlayers();
    }

    private static void say(ServerPlayer player, String line) {
        player.displayClientMessage(Component.literal("Captain Ruvo: ").withStyle(ChatFormatting.RED)
                .append(Component.literal(line).withStyle(ChatFormatting.WHITE)), true);
    }

    /** A persistent mob with its usual equipment, coat and stats, or null if its mod is missing. */
    private static Mob create(ServerLevel level, String id, Vec3 at) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(id));
        if (!ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation(id)) || !(type.create(level) instanceof Mob mob)) return null;
        mob.moveTo(at);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.EVENT, null, null);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }
}
