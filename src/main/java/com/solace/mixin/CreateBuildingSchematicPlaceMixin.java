package com.solace.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.schematics.packet.SchematicSyncPacket;
import com.solace.item.BuildingSchematicItem;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets the server save where a Building Schematic was placed. */
@Mixin(value = SchematicSyncPacket.class, remap = false)
public abstract class CreateBuildingSchematicPlaceMixin {
    @WrapOperation(method = "lambda$handle$0", at = @At(value = "INVOKE",
            target = "Lcom/tterrag/registrate/util/entry/ItemEntry;isIn(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean solace$acceptPlan(ItemEntry<?> schematic, ItemStack stack, Operation<Boolean> original) {
        return original.call(schematic, stack) || BuildingSchematicItem.plan(stack) != null;
    }
}
