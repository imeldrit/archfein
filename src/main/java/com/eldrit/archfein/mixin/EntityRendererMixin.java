package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.BoardLineHolder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The leaderboard line over a player's name. It's drawn together with the name, in the name's own pose, so it sits
 * one line above the name however other mods size or move it (SBO's customizer makes names bigger, for one).
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    /** One line up, in nametag text units (Minecraft spaces its lines 9 × 1.15). */
    private static final int ARCHFEIN_LINE_UP = 10;

    /** Ordinal 1: the name (ordinal 0 is the score line under it). */
    @WrapOperation(method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitNameTag(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;ILnet/minecraft/network/chat/Component;ZILnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
    private void archfein$boardLine(SubmitNodeCollector collector, PoseStack pose, Vec3 attachment, int offset,
                                    Component name, boolean seeThrough, int light, CameraRenderState camera,
                                    Operation<Void> original, @Local(argsOnly = true) EntityRenderState state) {
        original.call(collector, pose, attachment, offset, name, seeThrough, light, camera);
        if (!(state instanceof BoardLineHolder holder)) return;
        Component line = holder.archfein$boardLine();
        if (line != null) collector.submitNameTag(pose, attachment, offset - ARCHFEIN_LINE_UP, line, seeThrough, light, camera);
    }
}
