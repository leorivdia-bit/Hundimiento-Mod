package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Mould;
import com.leorivdia.hundimiento.core.Soil;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Un casco que se parte, resuelto con el armazon. La viga del barco dice cuando no aguanta mas y por donde; aqui se calcula como se abre la chapa de esa parte del casco mientras las
 * dos mitades giran, y por donde se rasga de verdad. De ahi salen los bordes del corte y de que lado queda cada bloque.
 */
final class Rupture {
    /** Un casco que cede no puede esperar: mientras dura, que son unos segundos, coge la mitad del procesador. Lo del fondo, en cambio, se calcula de antemano y sin prisa. */
    private static final java.util.concurrent.ForkJoinPool POOL = new java.util.concurrent.ForkJoinPool(Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 2)), pool -> {
        var thread = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        thread.setName("Hundimiento, rotura " + thread.getPoolIndex());
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.setDaemon(true);
        return thread;
    }, null, false);

    private final Ship ship;
    final HullGrid box;
    final boolean alongX;
    /** Rebanadas de la ventana, contadas en la rejilla. */
    final int from, to;
    private final CompletableFuture<Mould.Result> job;
    private final long asked = System.nanoTime();
    private Mould.@Nullable Result result;

    private Rupture(Ship ship, HullGrid box, boolean alongX, int from, int to, CompletableFuture<Mould.Result> job) {
        this.ship = ship;
        this.box = box;
        this.alongX = alongX;
        this.from = from;
        this.to = to;
        this.job = job;
    }

    /** slice es la rebanada en coordenadas de la parcela. */
    static @Nullable Rupture start(Ship ship, boolean alongX, int slice, boolean fromTop, int length) {
        HullGrid g = ship.grid();
        if (g == null || !Config.ARMAZON.get()) return null;
        int at = slice - (alongX ? g.ox : g.oz), wide = Math.max(8, Math.min(30, length / 7)), low = at - wide, high = at + wide;
        Mould.Hull hull = Moulding.copy(ship, g);
        int all = Moulding.count(hull);
        if (all < 200) return null;
        double bulk = Mould.bulk(hull) * Math.min(1, 2.2 * wide / Math.max(1, length));
        // Las cubiertas pesan hacia abajo, aunque el barco este inclinado.
        org.joml.Vector3d up = ship.body.logicalPose().orientation().transformInverse(new org.joml.Vector3d(0, 1, 0));
        Mould.Fall fall = new Mould.Fall(new double[]{up.x, up.y, up.z}, new double[3], new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, 5, null);
        int axis = alongX ? 0 : 2;
        return new Rupture(ship, g, alongX, low, high, CompletableFuture.supplyAsync(() -> new Mould(hull, fall, 0, axis, low, high).rip(fromTop ? 1 : -1, 3.2), POOL));
    }

    /** Si alguien acelera el tiempo del mundo, el calculo no puede quedarse atras: se le espera. */
    static boolean rushed(net.minecraft.server.level.ServerLevel level) {
        return level.getServer().tickRateManager().isSprinting();
    }

    boolean ready() {
        return job.isDone() || rushed(ship.level());
    }

    /** Pone los bloques donde han quedado. Devuelve null si el calculo no ha salido bien. */
    Mould.@Nullable Result finish() {
        try {
            result = job.join();
        } catch (RuntimeException e) {
            Hundimiento.LOG.error("No se ha podido calcular como se parte {}", ship.body.getUniqueId(), e);
            return null;
        }
        long now = System.nanoTime();
        Moulding.apply(ship, box, result);
        ship.plating().mould(result.casts, java.util.List.of());
        Hundimiento.LOG.info("El armazon parte {}: {} s calculados en {} s; {} MJ en rasgar y doblar, {} uniones rotas de {}, {} trozos; {} con {} grados; {} bloques cambian de sitio, {} se pierden; puesto en {} ms", ship.body.getUniqueId(), Math.round(10 * result.seconds) / 10.0,
                Math.round((now - asked) / 1e8) / 10.0, Math.round(result.work / 1e6), result.cuts, result.bonds, result.pieces, result.severed ? "suelto" : "todavia unido", Math.round(result.angle), result.moves.size(), result.lost.length, (System.nanoTime() - now) / 1_000_000);
        return result;
    }

    /** Lo que se dobla antes de soltarse del todo, en radianes. */
    double angle() {
        return Math.toRadians(Math.max(8, Math.min(30, result.angle + 3)));
    }

    /** 1 si esa celda queda en la mitad de coordenadas bajas, 2 en la otra, y 0 si no entra en la cuenta. */
    int side(int x, int y, int z) {
        int i = result == null ? -1 : box.indexOfBlock(x, y, z);
        return i < 0 ? 0 : result.sides[i];
    }
}
