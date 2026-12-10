package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.Nametags;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Scoreboard sidebar lines (Hypixel's party list, for one): VIP names in them styled. */
@Mixin(Hud.class)
abstract class HudSidebarMixin {
    @ModifyExpressionValue(method = "lambda$displayScoreboardSidebar$1", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent archfein$vipNames(MutableComponent line) {
        Component styled = Nametags.sidebarLine(line);
        return styled == line ? line : styled.copy();
    }
}
