package com.solace.mixin;

import com.solace.world.JigsawVillageBuildingTool;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lithostitched redirects every JigsawStructure to its own generator, so villages never reach the vanilla placer.
 * Filtering here, with the generator's own piece list (start piece first), keeps the building limits independent
 * of thread-local tracking, which FastChunkGen broke.
 */
@Pseudo
@Mixin(targets = "dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawGenerator$StructurePoolGenerator", remap = false)
public abstract class LithostitchedPoolGeneratorMixin {
    @Shadow(remap = false) @Final private List<? super PoolElementStructurePiece> piecesToPlace;

    @Inject(method = "getPoolElements", at = @At("RETURN"), cancellable = true, remap = false)
    private void solace$filterVillageCandidates(
            ResourceKey<StructureTemplatePool> poolKey,
            MutableObject<List<ResourceKey<StructureTemplatePool>>> visitedPools,
            int depth,
            boolean useFallback,
            CallbackInfoReturnable<List<StructurePoolElement>> cir
    ) {
        cir.setReturnValue(JigsawVillageBuildingTool.filterCandidates(new ArrayList<>(cir.getReturnValue()), this.piecesToPlace));
    }
}
