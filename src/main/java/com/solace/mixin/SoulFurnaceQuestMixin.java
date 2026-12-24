package com.solace.mixin;

import com.solace.quests.api.QuestApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the quests ({@code furnace_fueled}) that a soul furnace near the player holds a charge from its chalice. */
@Pseudo
@Mixin(targets = "dev.xylonity.companions.common.blockentity.SoulFurnaceBlockEntity", remap = false)
public class SoulFurnaceQuestMixin {
    @Shadow(remap = false)
    public int charges;

    /** The furnace calls this every server tick to drink from the chalice above it. */
    @Inject(method = "handleGreatChaliceInteraction", at = @At("RETURN"), remap = false)
    private void solace$fueled(Level level, BlockPos pos, CallbackInfo ci) {
        if (charges <= 0 || level.getGameTime() % 20 != 0) return;
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(8))) {
            if (QuestApi.wants(player, "furnace_fueled")) QuestApi.fire(player, "furnace_fueled", 1);
        }
    }
}
