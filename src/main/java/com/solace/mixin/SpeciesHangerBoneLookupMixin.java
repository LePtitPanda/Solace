package com.solace.mixin;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** Cache bone bindings for a baked Species Hanger model, not the pose of any entity. */
@Pseudo
@Mixin(targets = "com.ninni.species.client.model.mob.update_3.HangerModel", remap = false)
public abstract class SpeciesHangerBoneLookupMixin<T extends Entity> extends HierarchicalModel<T> {
    @Unique
    private final Map<String, Optional<ModelPart>> solace$boneBindings = new HashMap<>();

    @Override
    public Optional<ModelPart> getAnyDescendantWithName(String name) {
        Optional<ModelPart> cached = solace$boneBindings.get(name);
        if (cached != null) {
            return cached;
        }
        // Delegate the first lookup to vanilla so duplicate-name precedence and misses stay identical.
        Optional<ModelPart> resolved = super.getAnyDescendantWithName(name);
        if (solace$boneBindings.size() < 128) {
            solace$boneBindings.put(name, resolved);
        }
        return resolved;
    }
}
