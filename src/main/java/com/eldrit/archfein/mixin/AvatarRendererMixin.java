package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.BoardLineHolder;
import com.eldrit.archfein.online.Nametags;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players' names: the VIP style, and the leaderboard line on a line of its own above everything else. */
@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
    /** One nametag line's height, as Minecraft spaces the score line and the name. */
    private static final float ARCHFEIN_LINE = 9f * 1.15f * 0.025f;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void archfein$nametag(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        String name = avatar instanceof Player player ? player.getGameProfile().name() : avatar.getScoreboardName();
        Nametags.apply(avatar.getUUID(), name, state);
    }

    @Inject(method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("TAIL"))
    private void archfein$boardLine(AvatarRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                    CameraRenderState camera, CallbackInfo ci) {
        Component line = ((BoardLineHolder) state).archfein$boardLine();
        if (line == null || state.nameTag == null || state.nameTagAttachment == null) return;
        // Above the name, and above the score line under it when there is one (Hypixel's health, for one).
        pose.pushPose();
        pose.translate(0f, ARCHFEIN_LINE * (state.scoreText != null ? 2 : 1), 0f);
        collector.submitNameTag(pose, state.nameTagAttachment, state.showExtraEars ? -10 : 0, line, !state.isDiscrete,
                state.lightCoords, camera);
        pose.popPose();
    }
}
