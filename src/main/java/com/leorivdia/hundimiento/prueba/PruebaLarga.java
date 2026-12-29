package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;

/**
 * El caso del Britannic: 269 metros de barco en 120 de agua. Una mina lo abre cerca de la proa, se hunde de cabeza y la proa toca el fondo con la
 * popa todavia fuera. Aqui, 112 bloques en unos 50 de agua: la misma proporcion.
 */
public final class PruebaLarga {
    private static final int LX = 13, LY = 10, LZ = 112, HIGH = LY + 15, COPIES = 3;
    public static final int TOP = -3, LENGTH = LZ;
    private static final int[] FUNNELS = {30, 46, 62, 78}, POLES = {14, 98};
    private static int tick, last, patience = 3000;
    private static final List<Hull> HULLS = new ArrayList<>();
    private static final int[][] WHOLE = new int[COPIES][LZ];
    private static final double[] TOUCH = new double[COPIES], STERN = new double[COPIES];

    private PruebaLarga() {
    }

    private static int half(int z) {
        int bow = LZ - 1 - z;
        return Math.min(6, Math.min(bow / 2 + 1, z + 3));
    }

    /** Cuatro chimeneas huecas y dos mastiles, uno con su cofa. */
    private static BlockState rigging(int x, int y, int z) {
        for (int at : FUNNELS) if (y < LY + 8 && Math.max(Math.abs(x - 6), Math.abs(z - at)) == 2 && Math.abs(x - 6) + Math.abs(z - at) < 4) return (y >= LY + 6 ? Blocks.BLACK_CONCRETE : Blocks.YELLOW_TERRACOTTA).defaultBlockState();
        for (int at : POLES) if (x == 6 && z == at || at == 98 && y == LY + 9 && Math.max(Math.abs(x - 6), Math.abs(z - at)) == 1) return Blocks.SPRUCE_LOG.defaultBlockState();
        return null;
    }

    private static BlockState shape(int x, int y, int z) {
        if (y >= LY) return rigging(x, y, z);
        int off = Math.abs(x - 6), w = half(z);
        if (off > w) return null;
        boolean shell = y == 0 || off == w || z == 0 || z == LZ - 1 || off > half(Math.max(0, z - 1)) || off > half(Math.min(LZ - 1, z + 1));
        boolean hatch = z % 14 >= 6 && z % 14 <= 7 && off < 2;
        if (!shell && !(z % 14 == 0 && y < LY - 1) && !((y == LY - 1 || y == 5) && !hatch)) return null;
        return ((x + 2 * y + 3 * z) % 5 == 0 ? Blocks.IRON_BLOCK : Blocks.DARK_OAK_PLANKS).defaultBlockState();
    }

    public static Hull launch(ServerLevel level, int x0) {
        Prueba.deep(level, x0, 0, x0 + 60, 190, TOP, true);
        return build(level, new BlockPos(x0 + 24, TOP - 6, 40), LX, HIGH, LZ, PruebaLarga::shape);
    }

    /** La mina, a una quinta parte de la proa y en una banda; y las puertas de los primeros mamparos, abiertas. */
    public static void damage(ServerLevel level, Hull h) {
        for (int x = 0; x < LX; x++) for (int y = 0; y < LY; y++) for (int z = 80; z < 100; z++) {
            if (x * x + (y - 3) * (y - 3) + (z - 90) * (z - 90) <= 20) level.setBlock(h.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
        for (int z : new int[]{98, 84, 70, 56, 42}) for (int x = 5; x < 8; x++) for (int y = 1; y < 4; y++) level.setBlock(h.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        // Las portillas que habian abierto para ventilar: en cuanto baja la proa, entra agua por ellas.
        for (int z = 44; z < 98; z += 4) for (int x : new int[]{0, 12}) level.setBlock(h.inPlot(x, 7, z), Blocks.AIR.defaultBlockState(), 3);
    }

    static boolean run(MinecraftServer server, ServerLevel level) {
        if (tick == 59 && patience > 0 && HULLS.stream().anyMatch(h -> ship(level, h) == null || ship(level, h).sim() == null)) {
            patience--;
            return false;
        }
        tick++;
        if (tick <= 2 * COPIES && tick % 2 == 1) {
            if (tick == 1) {
                log("--- barco mas largo que el fondo, como el Britannic ---");
                Config.OLEAJE.set(0.0);
            }
            HULLS.add(launch(level, 100 * (tick / 2)));
            return false;
        }
        if (tick == 2 * COPIES + 1) server.tickRateManager().requestGameToSprint(9000);
        if (tick == 120) for (int k = 0; k < COPIES; k++) {
            Hull h = HULLS.get(k);
            for (int z = 0; z < LZ; z++) WHOLE[k][z] = slab(level, h, z);
            log("a flote: " + ship(level, h).wreckState());
            damage(level, h);
        }
        if (tick <= 120) return false;
        boolean done = true;
        for (int k = 0; k < COPIES; k++) {
            Hull h = HULLS.get(k);
            Ship s = ship(level, h);
            if (s == null || s.sim() == null) continue;
            if (s.landings() > 0 && TOUCH[k] == 0) {
                TOUCH[k] = (tick - 120) / 20.0;
                STERN[k] = h.world(6, LY, 0).y - TOP;
                log("barco " + k + ": la proa toca fondo a los " + num(TOUCH[k]) + " s, con la popa " + num(STERN[k]) + " bloques sobre el mar y un cabeceo de " + num(h.trim()) + "; esfuerzo " + num(s.backbone().ratio()));
            }
            if (tick % 200 == 0) log("barco " + k + " a los " + (tick - 120) / 20 + " s: cabeceo " + num(h.trim()) + ", popa a " + num(h.world(6, LY, 0).y - TOP) + ", esfuerzo " + num(s.backbone().ratio()) + ", " + s.woundCount() + " grietas, " + s.wreckState());
            done &= s.isResting();
        }
        last = done ? last + 1 : 0;
        if (last < 100 && tick < 6000) return false;
        int touched = 0, hurt = 0;
        for (int k = 0; k < COPIES; k++) {
            Hull h = HULLS.get(k);
            Ship s = ship(level, h);
            StringBuilder text = new StringBuilder();
            double worst = 0;
            for (int part = 7; part >= 0; part--) {
                int before = 0, now = 0, cracked = 0;
                for (int z = part * 14; z < part * 14 + 14; z++) {
                    before += WHOLE[k][z];
                    now += slab(level, h, z);
                    for (int x = 0; x < LX; x++) for (int y = 0; y < LY; y++) if (s != null && s.woundAt(h.inPlot(x, y, z)) > 0.4f) cracked++;
                }
                double share = (cracked + Math.max(0, before - now)) / (double) Math.max(1, before);
                if (part >= 5) worst = Math.max(worst, share);
                text.append(part == 7 ? "" : ", ").append(Math.round(100 * share)).append('%');
            }
            log("barco " + k + ": casco roto o agrietado, de proa a popa: " + text + "; " + (s == null ? "" : s.wreckState()));
            if (TOUCH[k] > 0 && STERN[k] > 0) touched++;
            if (worst > 0.25) hurt++;
        }
        int bodies = 0, crumbs = 0, towers = 0, adrift = 0;
        for (ServerSubLevel b : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            Ship s = b.isRemoved() ? null : ShipManager.get(level, b);
            if (s == null) continue;
            if (!s.isTower()) {
                double blocks = 0;
                if (s.sim() != null) for (float v : s.sim().layout.solids.blocks) blocks += v;
                log("trozo de " + Math.round(blocks) + " bloques: " + s.wreckState());
                if (blocks > 300) bodies++;
                else crumbs++;
                continue;
            }
            towers++;
            if (b.boundingBox().maxY() > TOP - 15) adrift++;
            log("chimenea suelta: " + s.wreckState());
        }
        int fallen = 0, upright = 0;
        for (Hull h : HULLS) {
            Ship s = ship(level, h);
            if (s != null) fallen += s.felled();
            for (int at : FUNNELS) for (int y = LY + 1; y < LY + 8; y++) if (!level.getBlockState(h.inPlot(8, y, at)).isAir()) {
                upright++;
                break;
            }
        }
        log("trozos de barco al final: " + bodies + ", trocitos sueltos: " + crumbs + ", chimeneas sueltas: " + towers + ", caidas: " + fallen);
        check(touched == COPIES, "la proa toca fondo con la popa todavia fuera del agua: " + touched + " de " + COPIES);
        check(hurt == COPIES, "y se raja por la proa: " + hurt + " de " + COPIES);
        check(bodies <= 2 * COPIES, "lo demas del casco llega entero: " + bodies + " trozos entre " + COPIES + " barcos");
        check(upright == 0, "ninguna chimenea sigue en pie: " + upright + " de " + FUNNELS.length * COPIES);
        check(adrift == 0, "y todas acaban en el fondo: " + adrift + " a flote o a media agua");
        return true;
    }

    private static int slab(ServerLevel level, Hull h, int z) {
        int n = 0;
        for (int x = 0; x < LX; x++) for (int y = 0; y < LY; y++) if (!level.getBlockState(h.inPlot(x, y, z)).isAir()) n++;
        return n;
    }

    private static Ship ship(ServerLevel level, Hull h) {
        return ShipManager.get(level, h.body());
    }
}
