package com.solace.item;

import com.solace.quests.content.BuildingSchematic;
import com.solace.quests.content.BuildingSchematic.Fit;
import com.solace.quests.content.BuildingSchematic.Spot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import java.util.List;

/**
 * {Building:"&lt;id&gt;"}, a {@link BuildingSchematic}. Create treats it as its own schematic (see the
 * CreateBuildingSchematic mixins) once the tags Create reads have been added, on the first inventory tick.
 * It has no edit screen, and the Schematic Table does not take it, so the plan itself cannot be changed.
 */
public class BuildingSchematicItem extends Item {
    public BuildingSchematicItem(Properties properties) {
        super(properties);
    }

    /** Null for any other item. */
    public static ResourceLocation id(ItemStack stack) {
        return stack.getItem() instanceof BuildingSchematicItem && stack.getTag() != null
                && stack.getTag().contains("Building", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(stack.getTag().getString("Building")) : null;
    }

    /** The plan of a stack that Create can read, or null. */
    public static BuildingSchematic plan(ItemStack stack) {
        ResourceLocation id = id(stack);
        return id == null || !stack.getTag().contains("File") ? null : BuildingSchematic.get(id);
    }

    /** Where this stack's building goes, or null while it is not placed in this dimension. */
    public static List<Spot> spots(ItemStack stack, Level level) {
        BuildingSchematic plan = plan(stack);
        CompoundTag tag = stack.getTag();
        if (plan == null || !tag.getBoolean("Deployed")
                || !tag.getString("Dimension").equals(level.dimension().location().toString())) {
            return null;
        }
        return plan.placed(NbtUtils.readBlockPos(tag.getCompound("Anchor")), new StructurePlaceSettings()
                .setRotation(Rotation.valueOf(tag.getString("Rotation")))
                .setMirror(Mirror.valueOf(tag.getString("Mirror"))));
    }

    /** Where a building went up: turns positions in its schematic into positions in the world. */
    public record Site(BlockPos anchor, Rotation rotation, Mirror mirror) {
        public BlockPos at(int x, int y, int z) {
            return net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.calculateRelativePosition(
                    new StructurePlaceSettings().setRotation(rotation).setMirror(mirror), new BlockPos(x, y, z)).offset(anchor);
        }

        @Override
        public String toString() {
            return anchor.getX() + " " + anchor.getY() + " " + anchor.getZ() + " " + rotation.name() + " " + mirror.name();
        }

        /** The reverse of toString; null for null. */
        public static Site parse(String saved) {
            if (saved == null) {
                return null;
            }
            String[] parts = saved.split(" ");
            return new Site(new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])),
                    Rotation.valueOf(parts[3]), Mirror.valueOf(parts[4]));
        }
    }

    /** Where the player finished this plan, or null. */
    public static Site finished(Player player, ResourceLocation id) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            List<Spot> spots = id.equals(id(stack)) ? spots(stack, player.level()) : null;
            if (spots != null && spots.stream().allMatch(spot -> player.level().isLoaded(spot.pos())
                    && plan(stack).fit(spot.state(), player.level().getBlockState(spot.pos())) == Fit.YES)) {
                CompoundTag tag = stack.getTag();
                return new Site(NbtUtils.readBlockPos(tag.getCompound("Anchor")), Rotation.valueOf(tag.getString("Rotation")),
                        Mirror.valueOf(tag.getString("Mirror")));
            }
        }
        return null;
    }

    /** Most right blocks at any place the player put this plan, or -1 when none is placed and loaded. */
    public static int built(Player player, ResourceLocation id) {
        int best = -1;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            List<Spot> spots = id.equals(id(stack)) ? spots(stack, player.level()) : null;
            if (spots != null && spots.stream().allMatch(spot -> player.level().isLoaded(spot.pos()))) {
                BuildingSchematic plan = plan(stack);
                best = Math.max(best, (int) spots.stream().filter(spot ->
                        plan.fit(spot.state(), player.level().getBlockState(spot.pos())) == Fit.YES).count());
            }
        }
        return best;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        ResourceLocation id = id(stack);
        BuildingSchematic plan = level.isClientSide || id == null ? null : BuildingSchematic.get(id);
        if (plan == null) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (!tag.contains("File")) {
            tag.putString("File", id.toString());
            tag.putString("Owner", "");
            tag.putBoolean("Deployed", false);
            tag.put("Anchor", NbtUtils.writeBlockPos(BlockPos.ZERO));
            tag.putString("Rotation", Rotation.NONE.name());
            tag.putString("Mirror", Mirror.NONE.name());
            ListTag bounds = new ListTag();
            bounds.add(IntTag.valueOf(plan.size().getX()));
            bounds.add(IntTag.valueOf(plan.size().getY()));
            bounds.add(IntTag.valueOf(plan.size().getZ()));
            tag.put("Bounds", bounds);
        }
        // Create only stores the position, so note the dimension each time that changes.
        if (tag.getBoolean("Deployed") && !tag.get("Anchor").equals(tag.get("PlacedAt"))) {
            tag.put("PlacedAt", tag.get("Anchor").copy());
            tag.putString("Dimension", level.dimension().location().toString());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        BuildingSchematic plan = BuildingSchematic.get(id(stack));
        if (plan != null) {
            lines.add(plan.name().copy().withStyle(ChatFormatting.GOLD));
        }
        lines.add(Component.translatable("item.solace.building_schematic.desc").withStyle(ChatFormatting.GRAY));
    }
}
