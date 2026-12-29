package com.solace.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.cannon.SchematicannonInventory;
import com.solace.item.BuildingSchematicItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** The cannon turns a finished schematic into an empty one. A Building Schematic stays in its slot instead. */
@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class CreateBuildingSchematicCannonMixin {
    @Shadow public SchematicannonInventory inventory;

    @WrapMethod(method = "finishedPrinting")
    private void solace$keepFinished(Operation<Void> original) {
        solace$keepPlan(original::call);
    }

    @WrapMethod(method = "initializePrinter")
    private void solace$keepFailed(ItemStack blueprint, Operation<Void> original) {
        solace$keepPlan(() -> original.call(blueprint));
    }

    @Unique
    private void solace$keepPlan(Runnable print) {
        ItemStack plan = inventory.getStackInSlot(0);
        ItemStack output = inventory.getStackInSlot(1).copy();
        print.run();
        if (BuildingSchematicItem.id(plan) != null && inventory.getStackInSlot(0).isEmpty()) {
            inventory.setStackInSlot(0, plan);
            inventory.setStackInSlot(1, output);
        }
    }
}
