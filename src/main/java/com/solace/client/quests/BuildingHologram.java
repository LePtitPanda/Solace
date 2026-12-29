package com.solace.client.quests;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.schematics.client.SchematicRenderer;
import com.solace.item.BuildingSchematicItem;
import com.solace.quests.content.BuildingSchematic;
import com.solace.quests.content.BuildingSchematic.Fit;
import com.solace.quests.content.BuildingSchematic.Spot;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.createmod.catnip.outliner.Outliner;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The hologram of placed Building Schematics while they are carried but not held (held, Create draws its
 * own), wrong blocks outlined in red, and the name of the block that goes where the player looks.
 * Only loaded with Create, from CreateBuildingSchematicHologramMixin.
 */
public final class BuildingHologram {
    private static final double REACH = 6;
    private static List<Ghost> ghosts = List.of();

    /** {@code missing}: what the hologram still shows. {@code wrong}: spots holding something else. */
    private record Ghost(BuildingSchematic plan, List<Spot> spots, List<Spot> missing, List<Spot> wrong, BlockPos origin,
                         SchematicRenderer renderer) {
    }

    private BuildingHologram() {
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator()) {
            ghosts = List.of();
            return;
        }
        if (mc.player.tickCount % 5 == 0) {
            refresh(mc);
        }
        for (Ghost ghost : ghosts) {
            for (Spot spot : ghost.wrong) {
                Outliner.getInstance().showAABB(spot, new AABB(spot.pos()).inflate(0.01)).colored(0xE04040)
                        .lineWidth(1 / 16f);
            }
        }
        hint(mc);
    }

    private static void refresh(Minecraft mc) {
        List<Ghost> found = new ArrayList<>();
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            List<Spot> spots = BuildingSchematicItem.spots(stack, mc.level);
            if (spots != null) {
                found.add(ghost(mc.level, BuildingSchematicItem.plan(stack), spots));
            }
        }
        ghosts = found;
    }

    private static Ghost ghost(Level level, BuildingSchematic plan, List<Spot> spots) {
        List<Spot> missing = new ArrayList<>();
        List<Spot> wrong = new ArrayList<>();
        for (Spot spot : spots) {
            BlockState built = level.getBlockState(spot.pos());
            if (plan.fit(spot.state(), built) != Fit.YES) {
                (built.canBeReplaced() ? missing : wrong).add(spot);
            }
        }
        // Rebuilding the model is the only costly part, so keep it until something changes.
        for (Ghost old : ghosts) {
            if (old.plan == plan && old.missing.equals(missing)) {
                return new Ghost(plan, spots, missing, wrong, old.origin, old.renderer);
            }
        }
        BlockPos origin = spots.get(0).pos();
        SchematicLevel ghostLevel = new SchematicLevel(level);
        Level blocks = ghostLevel;
        for (Spot spot : missing) {
            blocks.setBlock(spot.pos().subtract(origin), spot.state(), 0);
        }
        // shortcut: block entities show without their saved data, load the nbt here once a plan needs it.
        for (Spot spot : missing) {
            blocks.getBlockEntity(spot.pos().subtract(origin));
        }
        return new Ghost(plan, spots, missing, wrong, origin,
                missing.isEmpty() ? null : new SchematicRenderer(ghostLevel));
    }

    /** "any logs (42/212)" above the hotbar for the unfinished spot the player looks at. */
    private static void hint(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getLookAngle().scale(REACH));
        // The box of a wrong block starts exactly where the block does.
        double nearest = (mc.hitResult == null ? REACH : Math.min(REACH, mc.hitResult.getLocation().distanceTo(eye))) + 0.01;
        Ghost target = null;
        Spot aimed = null;
        for (Ghost ghost : ghosts) {
            for (List<Spot> spots : List.of(ghost.missing, ghost.wrong)) {
                for (Spot spot : spots) {
                    Vec3 hit = new AABB(spot.pos()).clip(eye, end).orElse(null);
                    if (hit != null && hit.distanceTo(eye) < nearest) {
                        nearest = hit.distanceTo(eye);
                        target = ghost;
                        aimed = spot;
                    }
                }
            }
        }
        if (aimed == null) {
            return;
        }
        int total = target.spots.size();
        MutableComponent text = target.plan.describe(aimed.state()).copy();
        if (target.plan.fit(aimed.state(), mc.level.getBlockState(aimed.pos())) == Fit.WRONG_WAY) {
            text.append(Component.literal(", turned the other way").withStyle(ChatFormatting.RED));
        }
        int done = total - target.missing.size() - target.wrong.size();
        mc.player.displayClientMessage(text.append(" (" + done + "/" + total + ")"), true);
    }

    public static void render(PoseStack pose, SuperRenderTypeBuffer buffer, Vec3 camera) {
        BuildingSchematic held = BuildingSchematicItem.plan(Minecraft.getInstance().player.getMainHandItem());
        for (Ghost ghost : ghosts) {
            if (ghost.plan == held || ghost.renderer == null) {
                continue;
            }
            pose.pushPose();
            pose.translate(ghost.origin.getX() - camera.x, ghost.origin.getY() - camera.y,
                    ghost.origin.getZ() - camera.z);
            ghost.renderer.render(pose, buffer);
            pose.popPose();
        }
    }
}
