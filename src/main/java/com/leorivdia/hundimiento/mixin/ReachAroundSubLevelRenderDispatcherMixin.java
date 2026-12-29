package com.leorivdia.hundimiento.mixin;

import dev.ryanhcode.sable.sublevel.render.dispatcher.ReachAroundSubLevelRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Con Sodium, Sable dibuja los barcos con una cola aparte y muy pocos huecos: en un ordenador normal, uno o dos trozos por fotograma. Un barco enorme
 * que se acaba de partir tardaba varios segundos en verse, y mientras tanto le faltaba media popa.
 */
@Mixin(value = ReachAroundSubLevelRenderDispatcher.class, remap = false)
public interface ReachAroundSubLevelRenderDispatcherMixin {
    @Accessor("sectionRenderDispatcher")
    SectionRenderDispatcher hundimiento$sections();
}
