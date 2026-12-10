package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.Nametags;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** VIP names in the tab list too. */
@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void archfein$vipName(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        if (info.getProfile() == null || info.getProfile().id() == null) return;
        Component styled = Nametags.tabName(info.getProfile().id(), info.getProfile().name(), cir.getReturnValue());
        if (styled != cir.getReturnValue()) cir.setReturnValue(styled);
    }
}
