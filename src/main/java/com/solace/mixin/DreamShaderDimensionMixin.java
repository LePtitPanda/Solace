package com.solace.mixin;

import com.solace.world.DreamDimension;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Shader packs treat unknown dimensions as the overworld, so Complementary draws its sky (auroras included) over
 * the dream. Ask for the programs of a void-like dimension packs already know instead: a flat sky in the
 * dimension's own colour (black here), with no auroras, stars, moon or clouds.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.ShaderPack", remap = false)
public abstract class DreamShaderDimensionMixin {
    @ModifyVariable(method = "getProgramSet", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private NamespacedId solace$dreamIsAVoid(NamespacedId dimension) {
        return dimension.equals(new NamespacedId(DreamDimension.ID.toString()))
                ? new NamespacedId("irons_spellbooks", "pocket_dimension") : dimension;
    }
}
