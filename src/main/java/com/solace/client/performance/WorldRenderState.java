package com.solace.client.performance;

import com.solace.Solace;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Render-thread state read by the client performance patches: the frame's culling frustum and whether the
 * level (rather than the GUI) is being drawn. Both are only touched from the render thread.
 */
@Mod.EventBusSubscriber(modid = Solace.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WorldRenderState {
    /** True between LevelRenderer.renderLevel's head and return (set by LevelRenderStateMixin). */
    public static boolean inLevel;
    private static Frustum frustum;

    private WorldRenderState() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) frustum = event.getFrustum();
    }

    /** True when the box may be on screen this frame; true as well when no frustum is known yet. */
    public static boolean maybeVisible(AABB box) {
        Frustum current = frustum;
        return current == null || current.isVisible(box);
    }
}
