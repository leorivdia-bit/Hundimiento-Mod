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

    /** Hasta donde se calcula la chapa, en grados: con ocho, la cubierta de un barco grande se abre ya cuatro metros y la grieta baja por el costado. */
    private static final double TURNS = 8;

    private final Ship ship;
    final HullGrid box;
    final boolean alongX;
    private final boolean fromTop;
    /** Rebanadas de la ventana, contadas en la rejilla. */
    final int from, to;
    private final CompletableFuture<Mould.Result> job;
    private final long asked = System.nanoTime();
    /** Lo que abultaba el casco: si desde entonces ha perdido un buen trozo, lo calculado ya no es de este barco. */
    private final double volume;
    /** Si se esta calculando por si acaso, despacio. */
    private final boolean quiet;
    private Mould.@Nullable Result result;
    /** Como va la grieta mientras se calcula, y lo ultimo que se ha ensenado. */
    private final java.util.concurrent.atomic.AtomicReference<Mould.Result> stage;
    private java.util.List<com.leorivdia.hundimiento.core.Strain.Cast> shown = java.util.List.of();
    private int stages;

    private Rupture(Ship ship, HullGrid box, boolean alongX, boolean fromTop, int from, int to, CompletableFuture<Mould.Result> job, java.util.concurrent.atomic.AtomicReference<Mould.Result> stage, boolean quiet) {
        this.quiet = quiet;
        this.stage = stage;
        volume = ship.volume();
        this.ship = ship;
        this.box = box;
        this.alongX = alongX;
        this.fromTop = fromTop;
        this.from = from;
        this.to = to;
        this.job = job;
    }

    /** slice es la rebanada en coordenadas de la parcela. */
    static @Nullable Rupture start(Ship ship, boolean alongX, int slice, boolean fromTop, int length, boolean quiet) {
        HullGrid g = ship.grid();
        if (g == null || !Config.ARMAZON.get()) return null;
        int at = slice - (alongX ? g.ox : g.oz), wide = Math.max(8, Math.min(10, length / 7)), low = at - wide, high = at + wide;
        Mould.Hull hull = Moulding.copy(ship, g);
        int all = Moulding.count(hull);
        if (all < 200) return null;
        double bulk = Mould.bulk(hull) * Math.min(1, 2.2 * wide / Math.max(1, length));
        // Las cubiertas pesan hacia abajo, aunque el barco este inclinado.
        org.joml.Vector3d up = ship.body.logicalPose().orientation().transformInverse(new org.joml.Vector3d(0, 1, 0));
        Mould.Fall fall = new Mould.Fall(new double[]{up.x, up.y, up.z}, new double[3], new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, 5, null);
        int axis = alongX ? 0 : 2;
        var stage = new java.util.concurrent.atomic.AtomicReference<Mould.Result>();
        return new Rupture(ship, g, alongX, fromTop, low, high, CompletableFuture.supplyAsync(() -> {
            Thread me = Thread.currentThread();
            int was = me.getPriority();
            if (quiet) me.setPriority(Thread.MIN_PRIORITY);
            try {
                Mould m = new Mould(hull, fall, 0, axis, low, high);
                m.quiet = quiet;
                return m.rip(fromTop ? 1 : -1, TURNS, quiet ? null : stage::set);
            } finally {
                me.setPriority(was);
            }
        }, POOL), stage, quiet);
    }

    /** Si alguien acelera el tiempo del mundo, el calculo no puede quedarse atras: se le espera. */
    static boolean rushed(net.minecraft.server.level.ServerLevel level) {
        return level.getServer().tickRateManager().isSprinting();
    }

    /** Si lo calculado vale todavia: el mismo casco, por el mismo sitio y hacia el mismo lado. */
    boolean serves(Ship now, boolean alongX, int slice, boolean fromTop) {
        return now.grid() == box && Math.abs(now.volume() - volume) < 0.01 * volume && this.alongX == alongX && this.fromTop == fromTop && Math.abs((from + to) / 2 - (slice - (alongX ? box.ox : box.oz))) <= 3;
    }

    /** Si se puede echar mano de lo que ya hay: lo que va despacio, solo cuando esta acabado. */
    boolean handy() {
        return !quiet || job.isDone();
    }

    boolean ready() {
        return job.isDone() || rushed(ship.level());
    }

    /** La grieta se ve desde el primer momento y va corriendo por el casco segun se calcula: los bloques no se mueven hasta el final. */
    void tear() {
        Mould.Result now = stage.getAndSet(null);
        if (now == null || result != null || job.isDone() || now.casts.isEmpty()) return;
        ship.plating().mould(now.casts, shown);
        shown = now.casts;
        if (stages++ == 0) Hundimiento.LOG.info("La grieta de {} se empieza a ver a los {} s", ship.body.getUniqueId(), Math.round((System.nanoTime() - asked) / 1e7) / 100.0);
    }

    private Moulding.@Nullable Laying laying;
    private double waited;

    /** Si esta colocando los bloques en su sitio nuevo, a escondidas. */
    boolean laying() {
        return laying != null;
    }

    /** Se cierra el mundo o el barco desaparece: lo que falte, ahora mismo. */
    void hurry() {
        if (laying == null) return;
        laying.work(Long.MAX_VALUE / 4);
        show();
    }

    private void show() {
        Splitting.hide(ship.body, false);
        ship.plating().mould(result.casts, shown);
        laying = null;
    }

    /**
     * Pone los bloques donde han quedado, un poco en cada tick y sin que se vea; con todos en su sitio se ensena a la vez el casco ya rasgado. Devuelve 0 si todavia falta, 1 cuando
     * esta, y -1 si el calculo no ha salido bien.
     */
    int finish() {
        if (result == null) {
            try {
                result = job.join();
            } catch (RuntimeException e) {
                Hundimiento.LOG.error("No se ha podido calcular como se parte {}", ship.body.getUniqueId(), e);
                return -1;
            }
            waited = Math.round((System.nanoTime() - asked) / 1e8) / 10.0;
            laying = new Moulding.Laying(ship, box, result);
            Splitting.hide(ship.body, true);
        }
        Meter.watch();
        Moulding.Laying l = laying;
        if (l == null) return -1;
        if (!l.work(rushed(ship.level()) ? Long.MAX_VALUE / 4 : Meter.room(4, 18))) return 0;
        show();
        Hundimiento.LOG.info("El armazon parte {}: {} s calculados en {} s; {} MJ en rasgar y doblar, {} uniones rotas de {}, {} trozos; {} con {} grados; {} bloques cambian de sitio, {} se pierden; puesto en {} ms, {} ticks", ship.body.getUniqueId(), Math.round(10 * result.seconds) / 10.0,
                waited, Math.round(result.work / 1e6), result.cuts, result.bonds, result.pieces, result.severed ? "suelto" : "todavia unido", Math.round(result.angle), result.moves.size(), result.lost.length, l.nanos() / 1_000_000, l.turns());
        return 1;
    }

    /** Lo que se dobla antes de soltarse del todo, en radianes. */
    double angle() {
        return Math.toRadians(result.severed ? 8 : 24);
    }

    /** 1 si esa celda queda en la mitad de coordenadas bajas, 2 en la otra, y 0 si no entra en la cuenta. */
    int side(int x, int y, int z) {
        int i = result == null ? -1 : box.indexOfBlock(x, y, z);
        return i < 0 ? 0 : result.sides[i];
    }
}
