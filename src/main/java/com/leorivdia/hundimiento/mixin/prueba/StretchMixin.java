package com.leorivdia.hundimiento.mixin.prueba;

import com.leorivdia.hundimiento.Hundimiento;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** Solo en las pruebas: avisa de cualquier cara que se salga de su trozo, que se veria como una raya cruzando el cielo. */
@Mixin(SectionCompiler.class)
public abstract class StretchMixin {
    @Inject(method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;Ljava/util/List;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;", at = @At("RETURN"), require = 0)
    private void hundimiento$stretched(SectionPos section, RenderChunkRegion region, VertexSorting sorting, SectionBufferBuilderPack pack, java.util.List<?> extra, CallbackInfoReturnable<SectionCompiler.Results> cir) {
        if (region == null) return;
        for (Map.Entry<RenderType, MeshData> e : cir.getReturnValue().renderedLayers.entrySet()) {
            var data = e.getValue().vertexBuffer();
            int stride = e.getValue().drawState().format().getVertexSize(), count = e.getValue().drawState().vertexCount(), from = data.position(), said = 0;
            for (int q = 0; q + 3 < count && said < 3; q += 4) {
                float long_ = 0;
                for (int k = 1; k < 4; k++) for (int a = 0; a < 3; a++) long_ = Math.max(long_, Math.abs(data.getFloat(from + (q + k) * stride + 4 * a) - data.getFloat(from + q * stride + 4 * a)));
                if (long_ < 8) continue;
                StringBuilder s = new StringBuilder();
                BlockPos o = section.origin();
                for (int k = 0; k < 4; k++) s.append(String.format(java.util.Locale.ROOT, " [%.2f %.2f %.2f]", data.getFloat(from + (q + k) * stride), data.getFloat(from + (q + k) * stride + 4), data.getFloat(from + (q + k) * stride + 8)));
                float x = data.getFloat(from + q * stride), y = data.getFloat(from + q * stride + 4), z = data.getFloat(from + q * stride + 8);
                BlockPos at = o.offset((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                Hundimiento.LOG.info("[prueba] ESTIRADO en {} capa {}: {} junto a {} ({})", o.toShortString(), e.getKey().toString().split(":")[0], s, at.toShortString(), Math.abs(x) < 32 && Math.abs(z) < 32 ? region.getBlockState(at) : "fuera");
                said++;
            }
        }
    }
}
