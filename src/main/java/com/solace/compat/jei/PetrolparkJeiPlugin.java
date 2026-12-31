package com.solace.compat.jei;

import com.petrolpark.compat.jei.PetrolparkJEI;
import mezz.jei.api.JeiPlugin;

/** Petrolpark's plugin has no @JeiPlugin, so TMRV cannot find it by itself. */
// shortcut: needs Petrolpark installed; delete this class if Petrolpark leaves the pack, or TMRV loads no JEI plugins.
@JeiPlugin
public class PetrolparkJeiPlugin extends PetrolparkJEI {
}
