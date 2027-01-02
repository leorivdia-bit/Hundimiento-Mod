package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.wreck.Debris;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.TreeMap;

/** Solo en las pruebas: lo que hay en el mundo en el momento de una foto. */
public final class PruebaRayas {
    public static void log(Minecraft mc, String name) {
        if (mc.level == null) return;
        Map<String, Integer> kinds = new TreeMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Player) continue;
            kinds.merge(e.getType().toShortString(), 1, Integer::sum);
            if (!(e instanceof Debris d) || d.pieces().isEmpty()) continue;
            BlockPos a = d.pieces().getFirst().offset(), b = a;
            for (Debris.Piece p : d.pieces()) {
                a = new BlockPos(Math.min(a.getX(), p.offset().getX()), Math.min(a.getY(), p.offset().getY()), Math.min(a.getZ(), p.offset().getZ()));
                b = new BlockPos(Math.max(b.getX(), p.offset().getX()), Math.max(b.getY(), p.offset().getY()), Math.max(b.getZ(), p.offset().getZ()));
            }
            BlockPos size = b.subtract(a);
            if (Math.max(size.getX(), Math.max(size.getY(), size.getZ())) > 9) Hundimiento.LOG.info("[prueba] {}: escombro largo de {} ({} piezas, {}) en {}", name, size.toShortString(), d.pieces().size(), d.pieces().getFirst().state(), d.position());
        }
        StringBuilder ships = new StringBuilder();
        var all = SubLevelContainer.getContainer(mc.level);
        if (all != null) for (var s : all.getAllSubLevels()) {
            var p = s.logicalPose().position();
            var b = s.getPlot().getBoundingBox();
            ships.append(String.format(java.util.Locale.ROOT, " %s en %.0f %.0f %.0f caja %d x %d x %d;", s.getUniqueId().toString().substring(0, 4), p.x(), p.y(), p.z(), b.maxX() - b.minX() + 1, b.maxY() - b.minY() + 1, b.maxZ() - b.minZ() + 1));
        }
        Hundimiento.LOG.info("[prueba] {}: entidades {}, cuerpos{}", name, kinds, ships);
    }

    private PruebaRayas() {
    }
}
