package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.BoardLineHolder;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Room on each player's render state for the leaderboard line drawn above the name. */
@Mixin(AvatarRenderState.class)
abstract class AvatarRenderStateMixin implements BoardLineHolder {
    @Unique
    private Component archfein$boardLine;

    @Override
    public Component archfein$boardLine() {
        return archfein$boardLine;
    }

    @Override
    public void archfein$setBoardLine(Component line) {
        archfein$boardLine = line;
    }
}
