package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.Nametags;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players' names: the VIP style, and the leaderboard line ({@link EntityRendererMixin} draws it). */
@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void archfein$nametag(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        String name = avatar instanceof Player player ? player.getGameProfile().name() : avatar.getScoreboardName();
        Nametags.apply(avatar.getUUID(), name, state);
    }
}
