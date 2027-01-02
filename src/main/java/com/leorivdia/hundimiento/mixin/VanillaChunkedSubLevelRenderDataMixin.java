package com.leorivdia.hundimiento.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.client.Camera;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Un trozo de barco que se empieza a dibujar antes de que hayan llegado los de al lado se cancela y pide que lo repitan; pero Sable deja de escuchar justo en ese momento y el aviso se
 * pierde. A un barco recien partido le faltaba asi una columna entera de la popa, con el timon y la bandera, hasta que algo volvia a tocarla.
 */
@Mixin(value = VanillaChunkedSubLevelRenderData.class, remap = false)
public abstract class VanillaChunkedSubLevelRenderDataMixin {
    @Shadow
    @Final
    private ObjectList<SectionRenderDispatcher.RenderSection> allRenderSections;
    @Shadow
    @Final
    private ObjectList<SectionRenderDispatcher.RenderSection> dirtyRenderSections;
    @Shadow
    @Final
    private SectionRenderDispatcher sectionRenderDispatcher;
    @Unique
    private int hundimiento$turn;
    @Unique
    private long hundimiento$checked;
    @Unique
    private Set<SectionRenderDispatcher.RenderSection> hundimiento$blank = Set.of();

    @Inject(method = "compileSections", at = @At("HEAD"), require = 0)
    private void hundimiento$forgotten(PrioritizeChunkUpdates updates, RenderRegionCache cache, Camera camera, CallbackInfo ci) {
        if (++hundimiento$turn % 4 != 0) return;
        Set<SectionRenderDispatcher.RenderSection> listed = null;
        for (SectionRenderDispatcher.RenderSection s : allRenderSections) {
            if (!s.isDirty()) continue;
            if (listed == null) {
                listed = Collections.newSetFromMap(new IdentityHashMap<>());
                listed.addAll(dirtyRenderSections);
            }
            if (listed.add(s)) dirtyRenderSections.add(s);
        }
        // Lo que no se ha llegado a dibujar nunca, ni esta pendiente, ni queda nada en la cola: se pide otra vez.
        long now = System.nanoTime();
        if (now - hundimiento$checked < 500_000_000L) return;
        hundimiento$checked = now;
        Set<SectionRenderDispatcher.RenderSection> blank = Set.of();
        if (sectionRenderDispatcher.isQueueEmpty()) for (SectionRenderDispatcher.RenderSection s : allRenderSections) {
            if (s.isDirty() || s.getCompiled() != SectionRenderDispatcher.CompiledSection.UNCOMPILED) continue;
            if (hundimiento$blank.contains(s)) s.setDirty(false);
            else {
                if (blank.isEmpty()) blank = Collections.newSetFromMap(new IdentityHashMap<>());
                blank.add(s);
            }
        }
        hundimiento$blank = blank;
    }

    /** Se da por atendido antes de mandarlo a dibujar, y no despues: si el que dibuja lo devuelve, queda apuntado. */
    @WrapOperation(method = "compileSections", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;rebuildSectionAsync(Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;Lnet/minecraft/client/renderer/chunk/RenderRegionCache;)V"))
    private void hundimiento$noticeFirst(SectionRenderDispatcher.RenderSection section, SectionRenderDispatcher dispatcher, RenderRegionCache cache, Operation<Void> original) {
        var task = section.createCompileTask(cache);
        section.setNotDirty();
        hundimiento$noticed = true;
        dispatcher.schedule(task);
    }

    @Unique
    private boolean hundimiento$noticed;

    @WrapOperation(method = "compileSections", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;setNotDirty()V"))
    private void hundimiento$already(SectionRenderDispatcher.RenderSection section, Operation<Void> original) {
        if (!hundimiento$noticed) original.call(section);
        hundimiento$noticed = false;
    }
}
