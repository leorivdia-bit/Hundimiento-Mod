package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.net.DrawnPayload;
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
        if (sections != null && !sections.isQueueEmpty()) {
            restart();
            return;
        }
        // La cola vacia no cuenta lo que se esta dibujando en este momento: se espera a que siga vacia unos fotogramas.
        if (++frames < 4 || System.nanoTime() - since < 150_000_000) return;
        if (Minecraft.getInstance().getConnection() != null) for (int ticket : ASKED) PacketDistributor.sendToServer(new DrawnPayload(ticket));
        ASKED.clear();
    }

    private Drawn() {
    }
}
