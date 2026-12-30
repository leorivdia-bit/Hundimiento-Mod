package com.leorivdia.hundimiento.mixin.iris;

import com.leorivdia.hundimiento.client.SeaMask;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.LinkedHashMap;
import java.util.Map;

/** Con un paquete de shaders el mar lo dibuja un sombreador del paquete: el recorte de dentro de los barcos hay que ponerselo tambien a ese. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.SodiumPrograms", remap = false)
public abstract class SodiumProgramsMixin {
    @Inject(method = "transformShaders", at = @At("RETURN"), cancellable = true, require = 0)
    private void hundimiento$hideSea(CallbackInfoReturnable<Map<Object, String>> cir) {
        Map<Object, String> all = cir.getReturnValue();
        if (all == null || !SeaMask.fits()) return;
        Map<Object, String> out = new LinkedHashMap<>(all);
        out.replaceAll((stage, source) -> source != null && stage instanceof Enum<?> e && e.name().equals("FRAGMENT") ? SeaMask.patchSodium(source) : source);
        cir.setReturnValue(out);
    }
}
