package com.solace.mixin;

import com.solace.client.IntroHoldClient;
import com.solace.client.quests.QuestToast;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No advancement or recipe-unlock toasts at all, no other toast queued behind the first-join loading screen
 * (quest toasts are kept), and nothing drawn over a loading screen: queued toasts wait and play once it lifts.
 */
@Mixin(ToastComponent.class)
public abstract class ToastComponentFilterMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void solace$filterToast(Toast toast, CallbackInfo ci) {
        if (toast instanceof AdvancementToast || toast instanceof RecipeToast
                || (IntroHoldClient.muting() && !(toast instanceof QuestToast))) {
            ci.cancel();
        }
    }

    // A toast's display time starts at its first draw, so skipping the draw defers it rather than eating it.
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void solace$holdBehindLoadingScreens(GuiGraphics graphics, CallbackInfo ci) {
        var screen = Minecraft.getInstance().screen;
        if (IntroHoldClient.muting() || screen instanceof ReceivingLevelScreen
                || screen instanceof LevelLoadingScreen || screen instanceof ProgressScreen) {
            ci.cancel();
        }
    }
}
