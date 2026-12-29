package com.solace.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.deployer.DeployerMovementBehaviour;
import com.simibubi.create.content.schematics.cannon.SchematicannonInventory;
import com.solace.item.BuildingSchematicItem;
import com.solace.quests.content.BuildingSchematic;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The machines that print a schematic take a Building Schematic too, unless its plan says "cannon": false. */
@Mixin(value = {SchematicannonInventory.class, DeployerMovementBehaviour.class}, remap = false)
public abstract class CreateBuildingSchematicPrintMixin {
    @WrapOperation(method = {"isItemValid", "activate", "tryGrabbingItem"}, at = @At(value = "INVOKE",
            target = "Lcom/tterrag/registrate/util/entry/ItemEntry;isIn(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean solace$acceptPlan(ItemEntry<?> schematic, ItemStack stack, Operation<Boolean> original) {
        BuildingSchematic plan = BuildingSchematicItem.plan(stack);
        return plan == null ? original.call(schematic, stack) : plan.cannon();
    }
}
