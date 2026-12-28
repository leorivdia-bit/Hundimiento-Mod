package com.leorivdia.hundimiento.mixin;

import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un animal o un jugador subido a un barco que se acaba de deshacer preguntaba por su velocidad y se cerraba la partida. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.ActiveSableCompanion", remap = false)
public abstract class ActiveSableCompanionMixin {
    @Inject(method = "getVelocity(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/companion/SubLevelAccess;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;",
            at = @At("HEAD"), cancellable = true)
    private void hundimiento$goneBodyIsStill(Level level, SubLevelAccess body, Vector3dc pos, Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (body instanceof SubLevel gone && gone.isRemoved()) cir.setReturnValue(dest.zero());
    }
}
