package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.core.Strain;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** La caja negra: el barco tal como lo tiene el cliente, con sus deformaciones y su curva, para dibujarlo fuera del juego. */
final class PruebaCaja {
    private PruebaCaja() {
    }

    static void write(Minecraft mc, String name) {
        ClientShip best = null;
        double most = 0;
        for (ClientShip s : ClientShips.all()) {
            ClientSubLevel body = ClientShips.body(s);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            BoundingBox3ic b = body.getPlot().getBoundingBox();
            double size = (double) (b.maxX() - b.minX() + 1) * (b.maxY() - b.minY() + 1) * (b.maxZ() - b.minZ() + 1);
            if (size > most) {
                most = size;
                best = s;
            }
        }
        if (best == null) return;
        ClientSubLevel body = ClientShips.body(best);
        BoundingBox3ic b = body.getPlot().getBoundingBox();
        int x0 = b.minX(), y0 = b.minY(), z0 = b.minZ(), nx = b.maxX() - x0 + 1, ny = b.maxY() - y0 + 1, nz = b.maxZ() - z0 + 1;
        Map<BlockState, Integer> kinds = new HashMap<>();
        List<BlockState> list = new ArrayList<>();
        short[] cells = new short[nx * ny * nz];
        LinkedHashSet<Strain.Entry> entries = new LinkedHashSet<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            BlockState state = mc.level.getBlockState(at.set(x0 + x, y0 + y, z0 + z));
            Integer k = kinds.get(state);
            if (k == null) {
                kinds.put(state, k = list.size());
                list.add(state);
            }
            cells[x + nx * (z + nz * y)] = (short) (int) k;
        }
        List<Strain.Entry> all = Strains.every(at.set(body.getPlot().getCenterBlock()));
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(Path.of("screenshots", name + ".bin.gz")))))) {
            for (int v : new int[]{x0, y0, z0, nx, ny, nz, list.size()}) out.writeInt(v);
            for (BlockState s : list) {
                out.writeUTF(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath());
                out.writeBoolean(!s.isAir() && !s.liquid() && s.isSolidRender(mc.level, BlockPos.ZERO));
            }
            for (short c : cells) out.writeShort(c);
            Strain.writeAll(all, out);
            Curve c = Bends.at(at.getX(), at.getZ());
            out.writeBoolean(c != null);
            if (c != null) {
                out.writeBoolean(c.alongX);
                for (int v : new int[]{c.hinge, c.way, c.sense, c.moved.length}) out.writeInt(v);
                for (float v : new float[]{c.arc, c.slope, c.turn}) out.writeFloat(v);
                out.write(c.moved);
                out.write(c.aside);
            }
            out.writeBoolean(Fairs.at(at.getX(), at.getZ()) != null);
        } catch (IOException e) {
            Hundimiento.LOG.error("[prueba] sin caja negra", e);
        }
        Hundimiento.LOG.info("[prueba] caja negra {}: {}x{}x{}, {} deformaciones, curva {}, liso {}", name, nx, ny, nz, all.size(), Bends.at(at.getX(), at.getZ()) != null, Fairs.at(at.getX(), at.getZ()) != null);
    }
}
