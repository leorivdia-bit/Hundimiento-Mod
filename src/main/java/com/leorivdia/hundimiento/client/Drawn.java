package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.net.DrawnPayload;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import com.leorivdia.hundimiento.mixin.ReachAroundSubLevelRenderDispatcherMixin;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Avisa al servidor cuando este ordenador ha terminado de dibujar los trozos de barco que le han llegado. */
public final class Drawn {
    private static final List<DrawnPayload> ASKED = new ArrayList<>();
    private static int frames, idle;
    private static SectionRenderDispatcher known;
    private static long since;

    public static void receive(DrawnPayload payload) {
        ASKED.add(payload);
        restart();
    }

    private static void restart() {
        frames = 0;
        since = System.nanoTime();
    }

    static void clear() {
        ASKED.clear();
    }

    static void onFrame(RenderFrameEvent.Post event) {
        // Con Sodium los barcos van por una cola de Sable; sin el, por la del juego.
        SectionRenderDispatcher sections = SubLevelRenderDispatcher.get() instanceof ReachAroundSubLevelRenderDispatcherMixin own ? own.hundimiento$sections() : Minecraft.getInstance().levelRenderer.getSectionRenderDispatcher();
        if (sections != known) {
            known = sections;
            idle = 0;
        }
        // La cola no cuenta los trozos que se estan dibujando en este momento, pero cada uno de ellos tiene ocupado un hueco.
        int free = sections == null ? 0 : sections.getFreeBufferCount();
        idle = Math.max(idle, free);
        if (ASKED.isEmpty()) return;
        if (sections != null && (!sections.isQueueEmpty() || free < idle)) {
            restart();
            return;
        }
        // Se espera a que siga todo terminado unos fotogramas y a que las dos mitades se vean enteras. Si algun trozo sigue sin
        // verse pasado un rato, es que no tiene nada que dibujar.
        long calm = System.nanoTime() - since;
        if (++frames < 3 || calm < 120_000_000) return;
        for (Iterator<DrawnPayload> it = ASKED.iterator(); it.hasNext(); ) {
            DrawnPayload asked = it.next();
            if (calm < 2_500_000_000L && !(visible(asked.host()) && visible(asked.guest()))) continue;
            it.remove();
            if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(asked);
        }
    }

    /** Si ya se ha dibujado al menos una vez cada trozo del cuerpo. */
    private static boolean visible(UUID id) {
        SubLevelContainer container = Minecraft.getInstance().level == null ? null : SubLevelContainer.getContainer(Minecraft.getInstance().level);
        if (container == null || !(container.getSubLevel(id) instanceof ClientSubLevel ship) || ship.isRemoved() || ship.getRenderData() == null) return true;
        BoundingBox3ic box = ship.getPlot().getBoundingBox();
        if (box == null || box.equals(BoundingBox3i.EMPTY)) return true;
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++)
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) if (!ship.getRenderData().isSectionCompiled(x, y, z)) return false;
        return true;
    }

    private Drawn() {
    }
}
