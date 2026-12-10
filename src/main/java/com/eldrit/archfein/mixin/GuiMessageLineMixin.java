package com.eldrit.archfein.mixin;

import com.eldrit.archfein.online.ChatNames;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each chat line, as it's made: VIP names in it animate while chat is drawn. */
@Mixin(GuiMessage.Line.class)
abstract class GuiMessageLineMixin {
    @Mutable
    @Shadow
    @Final
    private FormattedCharSequence content;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void archfein$animatedNames(GuiMessage parent, FormattedCharSequence content, boolean endOfEntry,
                                        CallbackInfo ci) {
        this.content = ChatNames.wrap(content);
    }
}
