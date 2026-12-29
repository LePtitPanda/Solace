package com.solace.quests.content;

import com.google.gson.JsonParser;
import com.solace.quests.content.BuildingSchematic.Fit;
import com.solace.quests.content.BuildingSchematic.Spot;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BuildingSchematicTest {
    @BeforeAll
    static void registries() throws Exception {
        // Block states only: skips Forge's own startup, as tools/noise-hash does.
        SharedConstants.tryDetectVersion();
        var bootstrapped = Bootstrap.class.getDeclaredField("isBootstrapped");
        bootstrapped.setAccessible(true);
        bootstrapped.setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");
    }

    private static BuildingSchematic plan() throws Exception {
        CompoundTag nbt = TagParser.parseTag("""
                {size:[2,1,1],palette:[{Name:"minecraft:oak_stairs",Properties:{facing:"east"}},{Name:"minecraft:air"},
                {Name:"minecraft:cauldron"}],blocks:[{pos:[0,0,0],state:0},{pos:[0,0,0],state:1},{pos:[1,0,0],state:2}]}""");
        return BuildingSchematic.read(new ResourceLocation("t:shed"), JsonParser.parseString(
                "{\"name\":\"Shed\",\"cannon\":false,\"accept\":{\"minecraft:oak_log\":\"minecraft:birch_log\"}}"), nbt);
    }

    @Test
    void airIsNotAskedForAndSpotsTurnWithTheHologram() throws Exception {
        List<Spot> placed = plan().placed(new BlockPos(10, 64, 10),
                new StructurePlaceSettings().setRotation(Rotation.CLOCKWISE_90));
        assertEquals(2, placed.size());
        assertEquals(new BlockPos(10, 64, 10), placed.get(0).pos());
        assertEquals(Direction.SOUTH, placed.get(0).state().getValue(StairBlock.FACING));
        assertEquals(new BlockPos(10, 64, 11), placed.get(1).pos());
    }

    @Test
    void otherBlocksCountOnlyWhenAcceptedAndTurnedRight() throws Exception {
        BuildingSchematic plan = plan();
        BlockState log = Blocks.OAK_LOG.defaultBlockState();
        assertEquals(Fit.YES, plan.fit(log, Blocks.BIRCH_LOG.defaultBlockState()));
        assertEquals(Fit.NO, plan.fit(log, Blocks.SPRUCE_LOG.defaultBlockState()));
        assertEquals(Fit.WRONG_WAY, plan.fit(log, log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)));
        BlockState slab = Blocks.OAK_SLAB.defaultBlockState();
        assertEquals(Fit.WRONG_WAY, plan.fit(slab, slab.setValue(SlabBlock.TYPE, SlabType.TOP)));
    }

    @Test
    void anOpenGateStillCounts() throws Exception {
        BlockState gate = Blocks.OAK_FENCE_GATE.defaultBlockState();
        assertEquals(Fit.YES, plan().fit(gate, gate.setValue(FenceGateBlock.OPEN, true)
                .setValue(FenceGateBlock.FACING, Direction.SOUTH)));
        assertEquals(Fit.WRONG_WAY, plan().fit(gate, gate.setValue(FenceGateBlock.FACING, Direction.EAST)));
    }
}
