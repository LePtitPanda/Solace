package com.solace.mixin;

import com.solace.compat.SpellTotem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The old man's scrolls survive a miss: {@link SpellTotem#onSoundHit} uses one up when the spell hits. */
@Mixin(targets = "io.redspace.ironsspellbooks.item.Scroll", remap = false)
public class OldScrollMixin {
    @Inject(method = "removeScrollAfterCast", at = @At("HEAD"), cancellable = true, remap = false)
    private void solace$keepOldScroll(ServerPlayer player, ItemStack stack, CallbackInfo ci) {
        if (SpellTotem.isOldScroll(stack)) ci.cancel();
    }
}
