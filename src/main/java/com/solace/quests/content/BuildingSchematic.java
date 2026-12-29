package com.solace.quests.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A building the player is asked to build: config/solace/quests/&lt;ns&gt;/schematics/&lt;path&gt;.nbt (a Create
 * schematic) and a .json of the same name. Client and server each read it from their own config folder.
 * {@code accept}: the block or tag that counts for a drawn block besides itself.
 */
public record BuildingSchematic(Component name, boolean cannon, Map<ResourceLocation, Target> accept,
                                List<Spot> spots, Vec3i size, CompoundTag nbt) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, Optional<BuildingSchematic>> LOADED = new ConcurrentHashMap<>();

    public record Spot(BlockPos pos, BlockState state) {
    }

    public enum Fit { YES, WRONG_WAY, NO }

    /** Null when there is no such schematic or its files are broken (logged once per reload). */
    public static BuildingSchematic get(ResourceLocation id) {
        return id == null ? null : LOADED.computeIfAbsent(id, BuildingSchematic::load).orElse(null);
    }

    public static void clear() {
        LOADED.clear();
    }

    private static Optional<BuildingSchematic> load(ResourceLocation id) {
        try {
            Path root = QuestContentLoader.looseRoot().resolve(id.getNamespace()).resolve("schematics").normalize();
            Path json = root.resolve(id.getPath() + ".json").normalize();
            File nbt = root.resolve(id.getPath() + ".nbt").toFile();
            // The id can come from an item's NBT, so it must not climb out of the folder.
            if (!json.startsWith(root)) {
                return Optional.empty();
            }
            return Optional.of(read(id, JsonParser.parseString(Files.readString(json)), NbtIo.readCompressed(nbt)));
        } catch (Exception exception) {
            LOGGER.error("[Solace Quests] Could not load building schematic {}", id, exception);
            return Optional.empty();
        }
    }

    static BuildingSchematic read(ResourceLocation id, JsonElement json, CompoundTag nbt) {
        In.Out out = new In.Out("schematics", id, QuestContentLoader::exists);
        In in = new In(json.getAsJsonObject(), "$", out);
        Component name = in.text("name", true);
        boolean cannon = in.bool("cannon", true);
        Map<ResourceLocation, Target> accept = new HashMap<>();
        In acceptIn = in.obj("accept");
        if (acceptIn != null) {
            for (String block : acceptIn.keys()) {
                ResourceLocation drawn = ResourceLocation.tryParse(block);
                Target target = acceptIn.target(block, "block", true);
                if (drawn == null) {
                    acceptIn.err(block, "not a valid id");
                } else if (target != null) {
                    accept.put(drawn, target);
                }
            }
        }
        in.done();
        out.problems.forEach(problem -> LOGGER.warn("[Solace Quests] {}", problem));
        if (out.failed()) {
            throw new IllegalArgumentException("invalid JSON fields, see above");
        }

        ListTag palette = nbt.getList("palette", Tag.TAG_COMPOUND);
        List<Spot> spots = new ArrayList<>();
        for (Tag entry : nbt.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) entry;
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),
                    palette.getCompound(block.getInt("state")));
            // Air is never asked for; it is also what an unknown block reads as.
            if (!state.isAir()) {
                spots.add(new Spot(new BlockPos(vec(block.getList("pos", Tag.TAG_INT))), state));
            }
        }
        if (spots.isEmpty()) {
            throw new IllegalArgumentException("the schematic has no blocks");
        }
        return new BuildingSchematic(name, cannon, Map.copyOf(accept), List.copyOf(spots),
                vec(nbt.getList("size", Tag.TAG_INT)), nbt);
    }

    private static Vec3i vec(ListTag list) {
        return new Vec3i(list.getInt(0), list.getInt(1), list.getInt(2));
    }

    /** Every spot at its place in the world, turned the way the hologram was placed. */
    public List<Spot> placed(BlockPos anchor, StructurePlaceSettings settings) {
        return spots.stream().map(spot -> new Spot(
                StructureTemplate.calculateRelativePosition(settings, spot.pos).offset(anchor),
                spot.state.mirror(settings.getMirror()).rotate(settings.getRotation()))).toList();
    }

    /** Whether a block in the world does for a drawn one. Open gates, water, connections and the like don't matter. */
    public Fit fit(BlockState drawn, BlockState built) {
        Target other = accepted(drawn);
        if (!built.is(drawn.getBlock()) && (other == null || !other.matches(built))) {
            return Fit.NO;
        }
        // A trapdoor drawn open looks the same whether it hinges at the top or the bottom.
        boolean openTrapdoor = drawn.getBlock() instanceof TrapDoorBlock && drawn.getValue(TrapDoorBlock.OPEN);
        boolean same = same(drawn, built, BlockStateProperties.AXIS) && same(drawn, built, BlockStateProperties.SLAB_TYPE)
                && same(drawn, built, BlockStateProperties.DOUBLE_BLOCK_HALF)
                && (openTrapdoor || same(drawn, built, BlockStateProperties.HALF));
        if (drawn.getBlock() instanceof StairBlock || openTrapdoor) {
            same &= same(drawn, built, BlockStateProperties.HORIZONTAL_FACING);
        } else if (drawn.getBlock() instanceof FenceGateBlock && built.hasProperty(FenceGateBlock.FACING)) {
            // Opening a gate can turn it around.
            Direction facing = built.getValue(FenceGateBlock.FACING);
            same &= facing.getAxis() == drawn.getValue(FenceGateBlock.FACING).getAxis();
        }
        return same ? Fit.YES : Fit.WRONG_WAY;
    }

    private static <T extends Comparable<T>> boolean same(BlockState drawn, BlockState built, Property<T> property) {
        return !drawn.hasProperty(property) || !built.hasProperty(property)
                || drawn.getValue(property).equals(built.getValue(property));
    }

    private Target accepted(BlockState drawn) {
        return accept.get(BuiltInRegistries.BLOCK.getKey(drawn.getBlock()));
    }

    /** "Oak Log", or "any logs" when a tag is accepted. */
    public Component describe(BlockState drawn) {
        Target other = accepted(drawn);
        if (other != null && other.tag()) {
            String path = other.id().getPath();
            return Component.literal("any " + path.substring(path.lastIndexOf('/') + 1).replace('_', ' '));
        }
        return drawn.getBlock().getName();
    }
}
