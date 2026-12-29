package com.solace.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.schematics.client.SchematicHandler;
import com.solace.client.quests.BuildingHologram;
import com.solace.item.BuildingSchematicItem;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create's placing tools work with a held Building Schematic, and its hologram stays once it is put away. */
@Mixin(value = SchematicHandler.class, remap = false)
public abstract class CreateBuildingSchematicHologramMixin {
    @WrapOperation(method = "findBlueprintInHand", at = @At(value = "INVOKE",
            target = "Lcom/tterrag/registrate/util/entry/ItemEntry;isIn(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean solace$acceptPlan(ItemEntry<?> schematic, ItemStack stack, Operation<Boolean> original) {
        return original.call(schematic, stack) || BuildingSchematicItem.plan(stack) != null;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void solace$tickHologram(CallbackInfo ci) {
        BuildingHologram.tick();
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/createmod/catnip/render/SuperRenderTypeBuffer;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"))
    private void solace$renderHologram(PoseStack pose, SuperRenderTypeBuffer buffer, Vec3 camera, CallbackInfo ci) {
        BuildingHologram.render(pose, buffer, camera);
    }
}
