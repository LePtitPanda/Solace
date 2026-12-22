package com.solace.mixin;

import com.petrolpark.compat.jei.PetrolparkJEI;
import mezz.jei.api.IModPlugin;
import mezz.jei.forge.startup.ForgePluginFinder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Registers Petrolpark's JEI plugin, whose own hook breaks on JEI 15.75 (see petrolpark_jei_compat.js). */
// Applied early: Connector Extras' hook on the same return replaces the list and returns, skipping later hooks.
@Mixin(value = ForgePluginFinder.class, remap = false, priority = 500)
public class PetrolparkJeiPluginMixin {
    @Inject(method = "getModPlugins", at = @At("RETURN"))
    private static void solace$addPetrolparkPlugin(CallbackInfoReturnable<List<IModPlugin>> callback) {
        callback.getReturnValue().add(new PetrolparkJEI());
    }
}
