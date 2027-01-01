package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import org.joml.Vector3d;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Solo para las pruebas: saca un barco tal como esta, con sus bloques, sus deformaciones y sus heridas, para mirarlo con calma fuera del juego. */
public final class Volcado {
    private Volcado() {
    }

    public static void save(Ship ship, String name) {
        HullGrid g = ship.grid();
        if (g == null) return;
        Path file = ship.level().getServer().getWorldPath(LevelResource.ROOT).resolve("volcado").resolve(name + ".bin.gz");
        try {
            Files.createDirectories(file.getParent());
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
                BlockPos c = ship.body.getPlot().getCenterBlock();
                for (int v : new int[]{g.nx, g.ny, g.nz, g.ox - c.getX(), g.oy - c.getY(), g.oz - c.getZ()}) out.writeInt(v);
                Map<BlockState, Integer> known = new HashMap<>();
                List<String> names = new ArrayList<>();
                short[] cell = new short[g.nx * g.ny * g.nz];
                float[] wound = new float[cell.length];
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) {
                    BlockState s = ship.level().getBlockState(at.set(g.ox + x, g.oy + y, g.oz + z));
                    if (s.isAir() || s.liquid()) continue;
                    int i = x + g.nx * (z + g.nz * y);
                    cell[i] = (short) (known.computeIfAbsent(s, k -> {
                        names.add(BuiltInRegistries.BLOCK.getKey(k.getBlock()).toString());
                        return names.size();
                    }).intValue());
                    wound[i] = ship.woundAt(at);
                }
                out.writeInt(names.size());
                for (String s : names) out.writeUTF(s);
                for (short s : cell) out.writeShort(s);
                for (float w : wound) out.writeByte((int) (w * 100));
                byte[] strains = ship.plating().save();
                out.writeInt(strains.length);
                out.write(strains);
            }
            Hundimiento.LOG.info("[prueba] volcado {}", name);
        } catch (IOException | RuntimeException e) {
            Hundimiento.LOG.warn("No se ha podido volcar {}", name, e);
        }
    }

    /** Lo lleva hacia arriba como lo llevaria el baston; con up a cero, lo suelta. */
    public static void carry(Ship ship, double up) {
        PhysicsStaff.pretend = up == 0 ? null : ship.body;
        if (up == 0) return;
        var handle = SubLevelPhysicsSystem.require(ship.level()).getPhysicsHandle(ship.body);
        Vector3d v = handle.getLinearVelocity(new Vector3d());
        handle.addLinearAndAngularVelocity(new Vector3d(0, up, 0).sub(v), new Vector3d());
    }
}
