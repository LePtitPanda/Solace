package com.solace.mixin;

import com.simibubi.create.content.schematics.SchematicItem;
import com.solace.item.BuildingSchematicItem;
import com.solace.quests.content.BuildingSchematic;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Building Schematic's blocks come from the quest folder, not from the player's uploaded schematics. */
@Mixin(value = SchematicItem.class, remap = false)
public abstract class CreateBuildingSchematicLoadMixin {
    @Inject(method = "loadSchematic", at = @At("HEAD"), cancellable = true)
    private static void solace$loadPlan(Level level, ItemStack stack, CallbackInfoReturnable<StructureTemplate> cir) {
        BuildingSchematic plan = BuildingSchematicItem.plan(stack);
        if (plan != null) {
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), plan.nbt().copy());
            cir.setReturnValue(template);
        }
    }
}
