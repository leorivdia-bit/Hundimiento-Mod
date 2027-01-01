package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Echo;
import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bajo el agua, lo que suena en el mundo pierde los agudos. La musica y los menus, no. */
@Mixin(Channel.class)
public abstract class ChannelMixin {
    @Shadow
    @Final
    private int source;
    @Unique
    private boolean hundimiento$relative;

    @Inject(method = "setRelative", at = @At("HEAD"), require = 0)
    private void hundimiento$remember(boolean relative, CallbackInfo ci) {
        hundimiento$relative = relative;
    }

    @Inject(method = "play", at = @At("HEAD"), require = 0)
    private void hundimiento$muffle(CallbackInfo ci) {
        Echo.muffle(source, hundimiento$relative);
    }
}
