package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.net.DrawnPayload;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Avisa al servidor cuando este ordenador ha terminado de dibujar los trozos de barco que le han llegado. */
public final class Drawn {
    private static final IntArrayList ASKED = new IntArrayList();
    private static int frames;
    private static long since;

    public static void receive(DrawnPayload payload) {
        ASKED.add(payload.ticket());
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
        if (ASKED.isEmpty()) return;
        SectionRenderDispatcher sections = Minecraft.getInstance().levelRenderer.getSectionRenderDispatcher();
        if (sections != null && !sections.isQueueEmpty() || !everythingVisible()) {
            restart();
            return;
        }
        // La cola vacia no cuenta lo que se esta dibujando en este momento: se espera a que siga vacia unos fotogramas.
        if (++frames < 3 || System.nanoTime() - since < 150_000_000) return;
        if (Minecraft.getInstance().getConnection() != null) for (int ticket : ASKED) PacketDistributor.sendToServer(new DrawnPayload(ticket));
        ASKED.clear();
    }

    /** Si ya se ha dibujado al menos una vez cada trozo de cada barco. */
    private static boolean everythingVisible() {
        SubLevelContainer container = Minecraft.getInstance().level == null ? null : SubLevelContainer.getContainer(Minecraft.getInstance().level);
        if (container == null) return true;
        for (SubLevel body : container.getAllSubLevels()) {
            if (body.isRemoved() || !(body instanceof ClientSubLevel ship) || ship.getRenderData() == null) continue;
            BoundingBox3ic box = ship.getPlot().getBoundingBox();
            if (box == null || box.equals(BoundingBox3i.EMPTY)) continue;
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++)
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) if (!ship.getRenderData().isSectionCompiled(x, y, z)) return false;
        }
        return true;
    }

    private Drawn() {
    }
}
