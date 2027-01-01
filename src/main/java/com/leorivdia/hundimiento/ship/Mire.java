package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Furrow;
import com.leorivdia.hundimiento.core.Grip;
import com.leorivdia.hundimiento.core.Soil;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.wreck.Silt;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Un casco que llega a un fondo blando. No choca con un suelo duro: entra en el barro, que se opone cada vez mas, y se va parando mientras la arena
 * que habia en su sitio sale por los lados y por delante. Cuanto entra sale de la resistencia real de cada fondo, del peso del casco y de la velocidad
 * con la que llega: ver Soil. Si llega de punta, la punta se clava y el resto acaba de caer. En unos segundos esta quieto, y ya no se mueve nunca mas.
 */
final class Mire {
    private static final int MOST = 1400;
    /** Parte de la arena apartada que sale a los lados; el resto se aprieta debajo. */
    private static final double KEEP = 0.38;
    /** Lo que crece la resistencia por cada m/s: el barro agarra algo mas cuanto mas deprisa se le aparta. */
    private static final double DRAG = 0.1;
    /**
     * El motor de fisicas reparte el peso en cuatro partes a lo largo de cada paso, y los impulsos los da enteros al principio. Si se le quitara todo el
     * peso de golpe, el cuerpo subiria un pelo en cada paso, diez centimetros por segundo: basta con esta parte para que de media no se mueva.
     */
    static final double EVEN = 0.625;

    private final Ship ship;
    private final ServerLevel level;
    private final SeaFloor floor;
    private final Silt.Print print = new Silt.Print();
    private final Grip grip = new Grip();
    /** Puntos en los que se apoya: posicion en la parcela, altura del fondo sobre cada uno y los bloques de casco que representa. */
    private double[] px = new double[256], py = new double[256], pz = new double[256], bed = new double[256], rock = new double[256];
    private int points;
    private double each = 1;

    /** Peso bajo el agua que toca a cada columna, en kPa, alto del casco tal como descansa y cuantas veces mas de lo que pesa hay que frenar, por el agua que lleva dentro. */
    private double load, height = 1, heft = 1, give = 1;
    private byte[] soil = new byte[256];
    private static final Soil[] SOILS = Soil.values();
    /** Tick en el que se paro, o -1, y lo que lleva enterrado de media, sin contar los bordes. */
    private int stoppedAt = -1;
    private double sunk;
    private int area = 1;
    private int age, calm, hitAt = -1;
    private boolean slender, alongX, leaning;
    /** Parte del largo que toca fondo, y ticks que lleva medio en el aire sin caer. */
    private double reach;
    private int tired;
    private double deepest, moved;

    /** Altura del fondo que tenia encima cuando se cerro el mundo a mitad de hundirse, o NaN. */
    private final double known;
    private double top = Double.NaN;
    private double average = Double.NaN, roof = Double.NaN;

    Mire(Ship ship, double known) {
        this.ship = ship;
        this.known = known;
        if (!Double.isNaN(known)) {
            hitAt = 0;
            roof = known + 10;
        }
        this.level = ship.level();
        this.floor = SeaFloor.of(level);
        floor.enter(this);
        measure();
    }

    /** El fondo se mide segun lo que se le viene encima: un barco tendido se hunde una parte de su altura, sea grande o pequeno. */
    private void measure() {
        HullGrid g = ship.grid();
        slender = Math.max(g.nx, g.nz) > 1.5 * Math.min(g.nx, g.nz);
        alongX = g.nx >= g.nz;
        double[] shape = shape(g, ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0)));
        area = (int) shape[0];
        height = shape[1];
        give = Math.max(0.2, Math.min(1.8, Config.DEFORMACION.get()));
        double mass = ship.body.getMassTracker().getMass();
        load = Soil.load(height, mass / (area * height));
        heft = Math.max(1, area * height * Soil.MOVING / Math.max(1, mass));
        Hundimiento.LOG.info("El casco {} llega a un fondo blando: {} de alto, {} kPa, hay que frenar {} veces su peso", ship.body.getUniqueId(), Math.round(height), Math.round(load), Math.round(10 * heft) / 10.0);
    }

    /** Planta y alto medio de un casco apoyado en la cara que tiene mas abajo; nunca en un extremo, si es un barco alargado. */
    static double[] shape(HullGrid g, Vector3dc up) {
        double ax = Math.abs(up.x()), ay = Math.abs(up.y()), az = Math.abs(up.z());
        if (Math.max(g.nx, g.nz) > 1.5 * Math.min(g.nx, g.nz)) {
            if (g.nx >= g.nz) ax = 0;
            else az = 0;
        }
        int axis = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2;
        int[] size = {g.nx, g.ny, g.nz}, stride = {1, g.nx * g.nz, g.nx};
        int u = (axis + 1) % 3, v = (axis + 2) % 3, area = 0;
        double tall = 0;
        for (int b = 0; b < size[v]; b++) for (int a = 0; a < size[u]; a++) {
            int first = -1, last = -1;
            for (int t = 0; t < size[axis]; t++) {
                if (g.solid[a * stride[u] + b * stride[v] + t * stride[axis]] == 0) continue;
                if (first < 0) first = t;
                last = t;
            }
            if (first < 0) continue;
            area++;
            tall += last - first + 1;
        }
        area = Math.max(1, area);
        return new double[]{area, Math.max(1, Math.min(tall / area * 1.15, size[axis] - 2))};
    }

    /** Metros que tarda en pararlo este fondo, llegando de plano a esa velocidad. */
    double stopping(double speed) {
        double left = 0.5 * Soil.MOVING * height * speed * speed, depth = 0, rockAt = points == 0 ? 30 : Math.max(0.5, bed[points / 2] - rock[points / 2]);
        Soil kind = SOILS[soil[points / 2]];
        while (left > 0 && depth < rockAt) {
            depth += 0.1;
            left -= 0.1 * (kind.strength(depth) / give - 0.7 * load);
        }
        return depth;
    }

    /** Lo mas que este fondo puede empujar ahora mismo contra el casco, en kN: el barro cede antes de dar un golpe seco, y por eso casi ningun barco se parte en el. */
    double thrust(double speed) {
        Pose3dc pose = ship.body.logicalPose();
        Vector3d up = pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        double height = pose.position().y() - up.dot(pose.rotationPoint()), sum = 0;
        for (int i = 0; i < points; i++) {
            double under = bed[i] - height - px[i] * up.x - py[i] * up.y - pz[i] * up.z;
            if (under - bed[i] + rock[i] > -0.1) return Double.MAX_VALUE;
            if (under > -0.5) sum += SOILS[soil[i]].strength(under + 1) / give + Soil.FLOW * speed * speed;
        }
        return sum * each;
    }

    /**
     * Lo mismo, contando a cuanta agua esta. A las playas y a la plataforma llega la arena; a las llanuras hondas solo llega lo mas fino, que cae despacio durante siglos: lo que hay donde esta el
     * Titanic es barro blando (Best, Powrie y Hayward, 2000), aunque el mundo lo dibuje con arena.
     */
    static Soil soilOf(BlockState state, double water) {
        Soil s = soilOf(state);
        return (s == Soil.ARENA || s == Soil.TIERRA) && water > DEEP ? Soil.BARRO : s;
    }

    private static final double DEEP = 300;

    /** Que clase de fondo es un bloque. */
    static Soil soilOf(BlockState state) {
        if (state.getBlock() instanceof com.leorivdia.hundimiento.wreck.Sediment) state = state.getValue(com.leorivdia.hundimiento.wreck.Sediment.KIND).block.defaultBlockState();
        if (state.is(net.minecraft.world.level.block.Blocks.MUD) || state.is(net.minecraft.world.level.block.Blocks.MUDDY_MANGROVE_ROOTS) || state.is(net.minecraft.world.level.block.Blocks.SOUL_SAND) || state.is(net.minecraft.world.level.block.Blocks.SOUL_SOIL)) return Soil.BARRO;
        if (state.is(net.minecraft.world.level.block.Blocks.CLAY)) return Soil.ARCILLA;
        if (state.is(net.minecraft.world.level.block.Blocks.GRAVEL) || state.is(net.minecraft.world.level.block.Blocks.SUSPICIOUS_GRAVEL)) return Soil.GRAVA;
        return state.is(net.minecraft.tags.BlockTags.SAND) ? Soil.ARENA : Soil.TIERRA;
    }

    /** Al final no hay barro que valga: la arena que hubiera apartado vuelve a su sitio. */
    void stop() {
        floor.silt.lift(print);
        leave();
    }

    /** El barco desaparece o se cierra el mundo: el fondo se queda como esta. */
    void leave() {
        floor.leave(this);
    }

    /** Si ya se ha clavado en algo. */
    boolean touched() {
        return hitAt >= 0;
    }

    /** Lo mas alto del fondo en el que esta metido. */
    double crest() {
        return top;
    }

    double level() {
        return Double.isNaN(average) ? ship.body.boundingBox().minY() : average;
    }

    int sinceHit() {
        return hitAt < 0 ? 0 : age - hitAt;
    }

    double depth() {
        return deepest;
    }

    /**
     * Lo mas deprisa que puede ir todavia, en m/s. Un barco que da contra el fondo se para en unos segundos y no vuelve a moverse nunca: ni rebota, ni resbala fuera de su huella, ni
     * tiembla. El barro ya lo frena; esto es lo que garantiza que, pase lo que pase despues con su chapa o con la arena, el movimiento solo puede ir a menos.
     */
    double limit() {
        if (hitAt < 0) return Double.MAX_VALUE;
        if (stoppedAt >= 0 || bottomed()) return 0;
        // Lo que no esta apoyado sigue cayendo, tarde lo que tarde: solo se le quita velocidad cuando su peso ya descansa en lo que toca.
        double left = 1 - rested / 20 / span();
        return !balanced ? Math.max(4, hitSpeed) : left <= 0 ? 0 : Math.max(1, leaning ? Math.max(4, hitSpeed) : hitSpeed) * Math.min(1, 1.8 * left);
    }

    /** Si su centro de gravedad cae dentro de la zona en la que toca el fondo, y cuantos ticks lleva asi. */
    private boolean balanced;
    private double rested;

    boolean balanced() {
        return balanced;
    }

    /** Mira hasta donde llega, en cada direccion, lo que lo sostiene. Si por algun lado no pasa de su centro de gravedad, por ahi se cae. */
    private void balance(Vector3dc ex, Vector3dc ez) {
        Vector3dc com = ship.body.getMassTracker().getCenterOfMass();
        double least = Double.MAX_VALUE;
        if (points == 0 || com == null) least = -1;
        else for (int k = 0; k < 16; k++) {
            double c = Math.cos(k * Math.PI / 8), s = Math.sin(k * Math.PI / 8), most = -Double.MAX_VALUE;
            double nx = c * ex.x() + s * ez.x(), ny = c * ex.y() + s * ez.y(), nz = c * ex.z() + s * ez.z(), at = nx * com.x() + ny * com.y() + nz * com.z();
            for (int i = 0; i < points; i++) most = Math.max(most, nx * px[i] + ny * py[i] + nz * pz[i] - at);
            least = Math.min(least, most);
        }
        HullGrid g = ship.grid();
        double need = 0.06 * Math.min(g.nx, Math.min(g.ny, g.nz));
        balanced = least > (balanced ? 0.5 : 1) * Math.max(0.4, need);
    }

    /** Si ya no puede bajar mas: medio casco enterrado de media, o apoyado en la roca que hay debajo de la arena. */
    private boolean bottomed() {
        if (!balanced) return false;
        if (sunk > 0.5 * height) return true;
        int hard = 0;
        for (int i = 0; i < points; i++) if (firmly[i]) hard++;
        return !leaning && hard > 12 && hard * each > 0.12 * area;
    }

    private double since() {
        return (age - hitAt) / 20.0;
    }

    /** Segundos que tarda en quedarse quieto. Si se ha clavado de punta, los que tarda ademas en acostarse el resto, que caen desde mas alto cuanto mas largo es. */
    private double span() {
        double flat = 2 + 0.35 * Math.min(14, hitSpeed);
        return leaned ? flat + 1.6 * Math.sqrt(Math.max(ship.grid().nx, ship.grid().nz) / 4.9) : flat;
    }

    /** Si en algun momento ha estado clavado de punta. */
    private boolean leaned;

    /** Devuelve true cuando el pecio se ha quedado en su sitio para siempre. */
    boolean tick(boolean ready) {
        age++;
        if (stoppedAt >= 0) {
            // Ya esta. Solo falta que acabe lo que le estuviera pasando a su chapa.
            if (!ready && age - stoppedAt < 1200) return false;
            // Con el casco ya quieto, el fango sigue un rato entrando en los huecos que ha dejado debajo y alrededor del corte.
            if (age - stoppedAt < 200) {
                if (age % 8 == 0) press();
                return false;
            }
            Hundimiento.LOG.info("El pecio {} queda enterrado {} bloques por donde mas, sobre {} columnas, con {} de fondo apartados", ship.body.getUniqueId(), Math.round(10 * deepest) / 10.0, print.size(), Math.round(moved));
            floor.leave(this);
            return true;
        }
        double speed = pace();
        // Si la arena no se aparta a tiempo, el casco choca con ella bloque a bloque y el motor de fisicas se come el tick: apartarla cuesta mucho menos que no hacerlo.
        if (age % (speed > 0.5 ? 1 : stoppedAt < 0 || speed > 0.05 ? 2 : 40) == 0 || points == 0) press();
        if (points > 0 && hitAt < 0) {
            hitAt = age;
            hitSpeed = ship.motion().length();
            ship.sink();
        }
        if (hitAt < 0) return false;
        backwash();
        // Mientras lo lleva el calculo del golpe, que puede ir mas despacio que el juego, no cuenta: todavia esta llegando.
        rested = !balanced ? Math.max(0, rested - 2) : ship.led() ? rested : rested + 1;
        // El motor de fisicas hace temblar un poco a un casco enorme apoyado, sin moverlo del sitio: lo que cuenta es lo que avanza de verdad en dos segundos.
        if (age % 40 == 0) {
            drift = spot.isFinite() ? Math.max(was.distance(spot), wasFar.distance(spotFar)) / 2 : 1;
            spot.set(was);
            spotFar.set(wasFar);
        }
        calm = speed < 0.05 || drift < 0.05 && speed < 0.6 ? calm + 1 : 0;
        // Apoyado en cuatro puntos todavia le queda por asentarse, aunque ahora mismo parezca quieto.
        // Un barco largo clavado por la proa no se queda con la popa en el aire: el fondo va cediendo hasta que se tumba. Solo si es tan firme que no
        // hay manera, acaba quedandose de pie, como el acorazado Victoria.
        // Tampoco aguanta de pie medio barco corto que se ha clavado de punta, aunque el pico toque el fondo en casi media planta.
        leaning = slender && (reach < 0.45 || ship.steepness() > 0.4 && points * each < 0.5 * area);
        leaned |= leaning && age - hitAt < 100;
        tired = (leaning || !balanced) && speed < 0.8 ? tired + 1 : leaning ? tired : 0;
        boolean settled = balanced && (!leaning && points * each > 0.3 * area || calm > (leaning ? 2400 : 600));
        // O descansa en el fondo, o lleva un minuto entero sin moverse porque lo sostiene otra cosa, como la otra mitad del barco.
        if (ship.led() || (!balanced || rested < 20 * span()) && (calm < 50 || !settled || age - hitAt < 60) && calm < 1200) return false;
        stoppedAt = age;
        Hundimiento.LOG.info("El pecio {} se para {} s despues de tocar, con {} bloques bajo la arena de media y {} por donde mas, sobre {}, {}", ship.body.getUniqueId(), Math.round(10 * since()) / 10.0, Math.round(10 * sunk) / 10.0, Math.round(10 * deepest) / 10.0, points == 0 ? "nada" : SOILS[soil[points / 2]], balanced ? "bien apoyado" : "sostenido por otra cosa");
        return false;
    }

    /** Se queda donde esta ahora mismo. */
    void halt() {
        if (stoppedAt >= 0) return;
        press();
        stoppedAt = age;
        Hundimiento.LOG.info("El pecio {} queda donde lo ha dejado el golpe, {} s despues de tocar, con {} bloques bajo la arena de media y {} por donde mas", ship.body.getUniqueId(), Math.round(10 * since()) / 10.0, Math.round(10 * sunk) / 10.0, Math.round(10 * deepest) / 10.0);
    }

    /** Si el terreno que tiene debajo es tan empinado que resbala. */
    boolean slides() {
        return sliding && stoppedAt < 0;
    }

    /** Si ya esta parado en el fondo, aunque todavia se vaya enterrando poco a poco. */
    boolean stopped() {
        return stoppedAt >= 0;
    }

    private boolean[] firmly = new boolean[256];
    private final Vector3d was = new Vector3d(Double.NaN), wasFar = new Vector3d(), here = new Vector3d(), spot = new Vector3d(Double.NaN), spotFar = new Vector3d();
    private double drift = 1;

    /** Lo que se ha movido de verdad desde el tick anterior, en m/s, mirando su centro y un extremo. */
    private double pace() {
        HullGrid g = ship.grid();
        Pose3dc pose = ship.body.logicalPose();
        pose.transformPosition(here.set(g.ox + g.nx / 2.0, g.oy + g.ny / 2.0, g.oz + g.nz / 2.0));
        double d = was.isFinite() ? here.distance(was) : 1;
        was.set(here);
        pose.transformPosition(here.set(g.ox + g.nx, g.oy + g.ny / 2.0, g.oz + g.nz));
        d = Math.max(d, here.distance(wasFar));
        wasFar.set(here);
        return 20 * d;
    }

    private float[] low = new float[0], high = new float[0];
    private float[] crown = new float[0];
    /** Las columnas que pueden cortar el casco, y de cada una desde donde, hasta donde y a que altura tiene la arena. */
    private int[] column = new int[0];
    private double[] span = new double[0];
    private final Vector3d a = new Vector3d(), b = new Vector3d();

    /** Mira que columnas del fondo ocupa el casco ahora mismo, y aparta la arena que haya en ellas. */
    private void press() {
        HullGrid g = ship.grid();
        HullLayout l = ship.sim().layout;
        BoundingBox3dc box = ship.body.boundingBox();
        Pose3dc pose = ship.body.logicalPose();
        points = 0;
        int x0 = (int) Math.floor(box.minX()) - 2, z0 = (int) Math.floor(box.minZ()) - 2, w = (int) Math.ceil(box.maxX()) + 2 - x0, d = (int) Math.ceil(box.maxZ()) + 2 - z0;
        if (w <= 0 || d <= 0 || (long) w * d > 1_000_000) return;
        // Con el casco todavia lejos basta con mirar de vez en cuando.
        // Un casco muy clavado tiene la quilla muy por debajo de la arena: si se buscara el fondo desde ella, se empezaria ya dentro de la arena, cada
        // columna nueva saldria mas baja que la anterior y el barco se hundiria sin fin. Se busca siempre desde encima del fondo que ya se conoce.
        if (!Double.isNaN(average)) roof = Double.isNaN(roof) ? average + 10 : Math.max(roof, average + 10);
        double limit = Double.isNaN(roof) ? box.minY() + 14 : Math.max(box.minY() + 14, roof);
        floor.from(ship, limit);
        if (print.size() == 0) {
            double top = -1e9;
            for (int k = 0; k < 9; k++) {
                double h = floor.silt.top((int) (box.minX() + (0.1 + 0.4 * (k % 3)) * (box.maxX() - box.minX())), (int) (box.minZ() + (0.1 + 0.4 * (k / 3)) * (box.maxZ() - box.minZ())));
                if (!Double.isNaN(h)) top = Math.max(top, h);
            }
            if (box.minY() > top + 8) return;
        }
        if (low.length < w * d) {
            low = new float[w * d];
            high = new float[w * d];
            crown = new float[w * d];
        }
        java.util.Arrays.fill(low, 0, w * d, Float.NaN);
        java.util.Arrays.fill(high, 0, w * d, Float.NaN);
        // Cada columna del mundo es una recta en ejes del casco.
        pose.transformPositionInverse(a.set(0.5 + x0, 0, 0.5 + z0));
        pose.orientation().transformInverse(b.set(0, 1, 0));
        Vector3d ex = pose.orientation().transformInverse(new Vector3d(1, 0, 0)), ez = pose.orientation().transformInverse(new Vector3d(0, 0, 1));
        int found = 0, stride = 1, cells = 0;
        double ax = a.x - g.ox, ay = a.y - g.oy, az = a.z - g.oz, ux = b.x, uy = b.y, uz = b.z;
        if (column.length < w * d) {
            column = new int[w * d];
            span = new double[3 * w * d];
        }
        // Por donde entra y sale cada columna de la caja del casco: cambia lo mismo de una a la siguiente, asi que basta con ir sumando.
        double[] at0 = new double[3], di = new double[3], dj = new double[3], lo = new double[3], hi = new double[3];
        int axes = 0;
        boolean flat = false;
        for (int e = 0; e < 3; e++) {
            double s = e == 0 ? ax : e == 1 ? ay : az, t = e == 0 ? ux : e == 1 ? uy : uz, end = (e == 0 ? g.nx : e == 1 ? g.ny : g.nz) - 1;
            if (Math.abs(t) < 1e-9) {
                flat = true;
                continue;
            }
            at0[axes] = (1 - s) / t;
            di[axes] = -(e == 0 ? ex.x : e == 1 ? ex.y : ex.z) / t;
            dj[axes] = -(e == 0 ? ez.x : e == 1 ? ez.y : ez.z) / t;
            double across = (end - 1) / t;
            lo[axes] = Math.min(0, across);
            hi[axes++] = Math.max(0, across);
        }
        for (int k = 0; k < w * d; k++) {
            int i = k % w, j = k / w;
            double y0 = box.minY() - 0.5, y1 = limit;
            for (int e = 0; e < axes; e++) {
                double p = at0[e] + di[e] * i + dj[e] * j;
                y0 = Math.max(y0, p + lo[e]);
                y1 = Math.min(y1, p + hi[e]);
            }
            if (flat) for (int e = 0; e < 3; e++) {
                if (Math.abs(e == 0 ? ux : e == 1 ? uy : uz) >= 1e-9) continue;
                double s = e == 0 ? ax + ex.x * i + ez.x * j : e == 1 ? ay + ex.y * i + ez.y * j : az + ex.z * i + ez.z * j;
                if (s < 1 || s > (e == 0 ? g.nx : e == 1 ? g.ny : g.nz) - 1) y1 = -1e9;
            }
            if (y1 <= y0) continue;
            double top = floor.silt.top(x0 + i, z0 + j);
            if (Double.isNaN(top) || y0 > top + 3) continue;
            span[3 * cells] = y0;
            // Hasta por encima de lo que puede amontonarse a los lados: si el casco se queda por debajo, la arena le cae encima en vez de quedarse de pie como una pared.
            span[3 * cells + 1] = Math.min(y1, Math.max(top + 0.8, floor.silt.first(x0 + i, z0 + j) + Math.max(5, floor.silt.heap() + 1)));
            span[3 * cells + 2] = top;
            column[cells++] = k;
        }
        // Buscar por donde corta cada columna el casco es lo que mas cuesta, y cada una va por su cuenta: se reparten entre los nucleos.
        java.util.stream.IntStream all = java.util.stream.IntStream.range(0, cells);
        (cells > 600 ? all.parallel() : all).forEach(c -> {
            int k = column[c], i = k % w, j = k / w;
            double sx = ax + ex.x * i + ez.x * j, sy = ay + ex.y * i + ez.y * j, sz = az + ex.z * i + ez.z * j, y0 = span[3 * c] + 0.05, end = span[3 * c + 1], top = span[3 * c + 2];
            // El primer punto dentro del casco subiendo, y el ultimo bajando: lo de en medio da igual.
            int steps = end < y0 ? -1 : (int) ((end - y0) / 0.25), n0 = 0;
            while (n0 <= steps && !inside(g, l, sx + ux * (y0 + 0.25 * n0), sy + uy * (y0 + 0.25 * n0), sz + uz * (y0 + 0.25 * n0))) n0++;
            if (n0 > steps) return;
            int n1 = steps;
            while (n1 > n0 && !inside(g, l, sx + ux * (y0 + 0.25 * n1), sy + uy * (y0 + 0.25 * n1), sz + uz * (y0 + 0.25 * n1))) n1--;
            low[k] = (float) (y0 + 0.25 * n0 - 0.12);
            double to = y0 + 0.25 * n1;
            if (to < top - 0.45 || to < top && floor.silt.covers(x0 + i, z0 + j)) high[k] = (float) (to + 0.12);
            crown[k] = to < end - 0.5 ? (float) (to + 0.12) : Float.NaN;
        });
        // Los restos sueltos que hay debajo se apartan por turnos: mirarlos todos en cada tick se nota.
        int turn = cells > 2000 ? 4 : 1;
        for (int c = 0; c < cells; c++) {
            int k = column[c];
            boolean in = !Float.isNaN(low[k]);
            if (in) found++;
            if ((c + age) % turn == 0) clear(x0 + k % w, z0 + k / w, span[3 * c + 2], in ? low[k] + 1.5 : span[3 * c + 2] + 3);
        }
        if (found == 0) {
            if (print.size() > 0) floor.silt.lift(print);
            return;
        }
        BoundingBox3dc whole = ship.body.boundingBox();
        double water = ship.seaOver((whole.minX() + whole.maxX()) / 2, (whole.minZ() + whole.maxZ()) / 2) - whole.minY();
        Vector3d way = ship.motion();
        double pace = Math.hypot(way.x, way.z), lead = pace < 0.2 ? 0 : Math.min(1.2, 0.4 * pace) / pace;
        moved += floor.silt.press(print, x0, z0, w, d, low, high, crown, way.x * lead, way.z * lead, KEEP, stoppedAt >= 0 || sunk > 0.3 && pace < 1 && Math.abs(way.y) < 1 && !sliding && hitAt >= 0 && age - hitAt > 80);
        stride = Math.max(1, (found + MOST - 1) / MOST);
        each = stride;
        double sum = 0, into = 0;
        for (int k = 0, n = 0; k < w * d; k++) {
            if (Float.isNaN(low[k]) || n++ % stride != 0) continue;
            int i = k % w, j = k / w;
            double first = floor.silt.first(x0 + i, z0 + j);
            if (known > first) first = known;
            if (low[k] > first) continue;
            sum += first;
            if (points == px.length) {
                px = java.util.Arrays.copyOf(px, 2 * points);
                py = java.util.Arrays.copyOf(py, 2 * points);
                pz = java.util.Arrays.copyOf(pz, 2 * points);
                bed = java.util.Arrays.copyOf(bed, 2 * points);
                rock = java.util.Arrays.copyOf(rock, 2 * points);
                soil = java.util.Arrays.copyOf(soil, 2 * points);
                firmly = java.util.Arrays.copyOf(firmly, 2 * points);
            }
            px[points] = a.x + ex.x * i + ez.x * j + b.x * low[k];
            py[points] = a.y + ex.y * i + ez.y * j + b.y * low[k];
            pz[points] = a.z + ex.z * i + ez.z * j + b.z * low[k];
            rock[points] = floor.silt.firm(x0 + i, z0 + j);
            firmly[points] = low[k] < rock[points] + 0.15;
            soil[points] = (byte) soilOf(floor.kind(x0 + i, z0 + j), water).ordinal();
            into += first - low[k];
            bed[points++] = first;
            deepest = Math.max(deepest, first - low[k]);
        }
        double from = Double.MAX_VALUE, to = -Double.MAX_VALUE;
        top = points == 0 ? Double.NaN : -Double.MAX_VALUE;
        for (int i = 0; i < points; i++) {
            top = Math.max(top, bed[i]);
            double s = alongX ? px[i] : pz[i];
            from = Math.min(from, s);
            to = Math.max(to, s);
        }
        reach = points == 0 ? 0 : (to - from) / Math.max(1, (alongX ? g.nx : g.nz) - 2);
        average = points == 0 ? Double.NaN : sum / points;
        // De media en toda su planta, no solo donde toca: un barco apoyado en una loma todavia tiene mucho que bajar.
        sunk = points == 0 ? 0 : into * stride / Math.max(points * stride, 0.8 * area);
        // Hacia donde cae el terreno que tiene debajo.
        slide.set(0, 0, 0);
        if (points > 0 && found > 30) {
            // Toda su planta, y no solo donde toca: un casco que llega derecho a una cuesta apoya primero el canto de arriba, y con eso solo parecia que el fondo era llano.
            double n = 0, sx0 = 0, sz0 = 0, sh = 0, sxx = 0, szz = 0, sxz = 0, sxh = 0, szh = 0;
            for (int k = 0; k < 49; k++) {
                double i = (w - 1) * (0.5 + k % 7) / 7, j = (d - 1) * (0.5 + k / 7) / 7, h = floor.silt.first(x0 + (int) i, z0 + (int) j);
                if (Double.isNaN(h)) continue;
                i = (int) i;
                j = (int) j;
                n++;
                sx0 += i;
                sz0 += j;
                sh += h;
                sxx += i * i;
                szz += j * j;
                sxz += i * j;
                sxh += i * h;
                szh += j * h;
            }
            double a11 = sxx - sx0 * sx0 / n, a22 = szz - sz0 * sz0 / n, a12 = sxz - sx0 * sz0 / n, b1 = sxh - sx0 * sh / n, b2 = szh - sz0 * sh / n, det = a11 * a22 - a12 * a12;
            if (det > 1e-3 * a11 * a22 && a11 > 0 && a22 > 0) {
                double sx = (b1 * a22 - b2 * a12) / det, sz = (b2 * a11 - b1 * a12) / det, steep = Math.hypot(sx, sz);
                // Con menos de unos veintitres grados no arranca; una vez que resbala, la arena removida lo frena mucho menos y no para hasta que la
                // cuesta se suaviza. Asi bajo el Bismarck mas de un kilometro por la ladera en la que cayo.
                sliding = stoppedAt < 0 && steep > (sliding ? 0.22 : 0.42);
                if (sliding) slide.set(-sx / steep, 0, -sz / steep).mul(steep / Math.sqrt(1 + steep * steep));
            }
        }
        balance(ex, ez);
        if (pace > 0.3 || way.y < -0.3) dust(x0, z0, w, d);
    }

    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    /** Los restos sueltos que pilla debajo no lo sostienen: los aparta. */
    private void clear(int x, int z, double top, double until) {
        for (int y = (int) Math.floor(top + 0.01); y < until; y++) {
            if (!Rubble.isLoose(level, at.set(x, y, z))) continue;
            BlockState state = com.leorivdia.hundimiento.wreck.Scrap.origin(level, at, level.getBlockState(at));
            Rubble.pick(level, at);
            if (state.isAir() || !state.getFluidState().isEmpty()) continue;
            ship.litter().add(state);
            boolean wet = !level.getFluidState(at.above()).isEmpty() || !level.getFluidState(at.north()).isEmpty();
            level.setBlock(at, (wet ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Si un punto de la rejilla es casco o esta en una de sus salas. */
    static boolean inside(HullGrid g, HullLayout l, double x, double y, double z) {
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y), cz = (int) Math.floor(z);
        if (cx < 1 || cy < 1 || cz < 1 || cx >= g.nx - 1 || cy >= g.ny - 1 || cz >= g.nz - 1) return false;
        return g.solid[g.index(cx, cy, cz)] != 0 || l.roomAtBlock(cx + g.ox, cy + g.oy, cz + g.oz) != 0;
    }

    /** El barro que se levanta alrededor mientras entra. */
    private void dust(int x0, int z0, int w, int d) {
        int budget = 3;
        for (int tries = 0; tries < 30 && budget > 0; tries++) {
            int k = level.random.nextInt(w * d);
            if (Float.isNaN(low[k])) continue;
            int x = x0 + k % w + level.random.nextInt(9) - 4, z = z0 + k / w + level.random.nextInt(9) - 4;
            double top = floor.silt.top(x, z);
            if (Double.isNaN(top)) continue;
            BlockState kind = floor.kind(x, z);
            double fast = ship.motion().length();
            Seabed.cloud(level, new BlockPos(x, (int) Math.floor(top) - 1, z), kind, 1.5 + fast);
            // Cuanto mas grande es el barco, mas alta es la nube.
            Seabed.plume(level, x + 0.5, top, z + 0.5, 0, 0, kind, 1 + fast, billow(), 2);
            budget--;
        }
    }

    /** Parte del peso que tira de el ladera abajo, en el mundo. */
    private final Vector3d slide = new Vector3d(), tug = new Vector3d();
    private boolean sliding;

    private double billow() {
        return Math.max(1.8, Math.min(7, 0.9 + 0.045 * Math.max(ship.grid().nx, ship.grid().nz)));
    }

    /** A la velocidad que venia al tocar. */
    private double hitSpeed;

    /** El agua que bajaba detras del barco llega un instante despues, choca con el fondo y barre la arena hacia los lados. */
    private void backwash() {
        int since = age - hitAt;
        if (hitSpeed < 1.5 || since < 12 || since > 110 || since % 2 != 0) return;
        HullGrid g = ship.grid();
        Pose3dc pose = ship.body.logicalPose();
        double power = Math.min(1, hitSpeed / 8) * (1 - since / 130.0);
        Vector3d p = new Vector3d(), out = new Vector3d();
        for (int k = 0; k < 2; k++) {
            double side = level.random.nextBoolean() ? 1 : -1, t = level.random.nextDouble();
            p.set(g.ox + (alongX ? t * g.nx : side > 0 ? g.nx - 1 : 1), g.oy + 1, g.oz + (alongX ? side > 0 ? g.nz - 1 : 1 : t * g.nz));
            pose.transformPosition(p);
            pose.orientation().transform(out.set(alongX ? 0 : side, 0, alongX ? side : 0));
            out.y = 0;
            if (out.lengthSquared() < 0.05) continue;
            out.normalize();
            double x = p.x + 2 * out.x, z = p.z + 2 * out.z, top = floor.silt.top((int) Math.floor(x), (int) Math.floor(z));
            if (Double.isNaN(top) || p.y > top + 30) continue;
            Seabed.plume(level, x, top, z, out.x * 0.35 * power, out.z * 0.35 * power, floor.kind((int) Math.floor(x), (int) Math.floor(z)), 1, billow(), 2);
        }
    }

    private boolean held;
    private final double[] speed = new double[6], push = new double[6], inertia = new double[9];

    /** Suma al impulso de este paso lo que agarra el barro. Todo en ejes del casco; pull es lo que le da el peso en este paso. wreck si ya es un pecio: entonces pesa y tiene la inercia de un barco de verdad de su tamano, inundado. */
    void hold(boolean wreck, double mass, Matrix3dc inertiaTensor, Vector3dc com, Vector3dc up, Vector3dc linear, Vector3dc angular, double pull, Vector3d impulse, Vector3d torque, double dt) {
        grip.clear();
        Pose3dc pose = ship.body.logicalPose();
        double height = pose.position().y() - up.dot(pose.rotationPoint());
        // Un casco de pie, clavado por una punta, no se queda asi: el barro cede hacia los lados y acaba tumbandose.
        double upright = slender ? Math.max(0, Math.min(1, (Math.abs(alongX ? up.x() : up.z()) - 0.35) / 0.3)) : 0, firm = each * (1 - 0.5 * upright) / give, k = wreck ? heft : 1;
        boolean tipping = stoppedAt < 0 && !balanced;
        if (stoppedAt < 0 && (leaning || tipping)) firm *= Math.max(0.06, 1 / (1 + tired / 120.0));
        double capacity = 0;
        for (int i = 0; i < points; i++) {
            double under = bed[i] - height - px[i] * up.x() - py[i] * up.y() - pz[i] * up.z();
            if (under <= 0) continue;
            double stop = under - bed[i] + rock[i];
            // Debajo de la arena hay roca, y de ahi no pasa: el casco se queda apoyado encima.
            double holds = firm * SOILS[soil[i]].strength(under) + (stop > -0.1 ? each * 60 * load * Math.min(1, 2 * (stop + 0.1)) : 0);
            grip.add(px[i] - com.x(), py[i] - com.y(), pz[i] - com.z(), holds);
            capacity += holds;
        }
        if (grip.count == 0) {
            held = false;
            return;
        }
        // La velocidad que se lee al acabar un paso lleva dentro lo que ha caido en su ultimo tramo.
        double lag = held ? (1 - EVEN) * pull / mass : 0;
        held = true;
        speed[0] = linear.x() + lag * up.x();
        speed[1] = linear.y() + lag * up.y();
        speed[2] = linear.z() + lag * up.z();
        speed[3] = angular.x();
        speed[4] = angular.y();
        speed[5] = angular.z();
        double down = wreck ? load * area * dt : pull;
        push[0] = (wreck ? 0 : impulse.x) - down * up.x();
        push[1] = (wreck ? 0 : impulse.y) - down * up.y();
        push[2] = (wreck ? 0 : impulse.z) - down * up.z();
        if (stoppedAt < 0 && (slide.x != 0 || slide.z != 0) && age - hitAt < 1500) {
            pose.orientation().transformInverse(tug.set(slide));
            push[0] += down * tug.x;
            push[1] += down * tug.y;
            push[2] += down * tug.z;
        }
        push[3] = k * torque.x;
        push[4] = k * torque.y;
        push[5] = k * torque.z;
        if (wreck && slender && !ship.meantToCapsize()) {
            // Las maquinas, el lastre y el doble fondo van abajo, y arriba solo hay casetas ligeras: mientras se acuesta, su peso lo pone de pie.
            HullGrid g = ship.grid();
            double lever = 0.16 * Math.min(g.ny - 2, 1.5 * (alongX ? g.nz - 2 : g.nx - 2)) * down;
            if (alongX) push[3] += lever * up.z();
            else push[5] -= lever * up.x();
        }
        inertia[0] = inertiaTensor.m00();
        inertia[1] = inertiaTensor.m10();
        inertia[2] = inertiaTensor.m20();
        inertia[3] = inertiaTensor.m01();
        inertia[4] = inertiaTensor.m11();
        inertia[5] = inertiaTensor.m21();
        inertia[6] = inertiaTensor.m02();
        inertia[7] = inertiaTensor.m12();
        inertia[8] = inertiaTensor.m22();
        if (k != 1) for (int i = 0; i < 9; i++) inertia[i] *= k;
        // Resbalando no cuenta lo que podria aguantar la arena, sino lo que pesa el casco sobre ella: es rozamiento.
        // Un casco casi derecho, metido en el barro hasta media altura, no vuelca: los costados lo sujetan.
        grip.axle = slender && !tipping ? alongX ? 0 : 2 : -1;
        grip.stiff = 1 + 4 * Math.max(0, Math.min(1, (up.y() - 0.55) / 0.3));
        double across = sliding ? Math.max(0.02, Math.min(0.2, 0.28 * down / dt / Math.max(1, capacity))) : 0.6 - 0.48 * upright;
        if (!grip.solve(k * mass, inertia, up.x(), up.y(), up.z(), speed, push, DRAG, Soil.FLOW * each, across, dt)) return;
        if (k != 1) for (int i = 0; i < 9; i++) inertia[i] /= k;
        double[] v = grip.moved;
        impulse.set(mass * (v[0] - linear.x()) + EVEN * pull * up.x(), mass * (v[1] - linear.y()) + EVEN * pull * up.y(), mass * (v[2] - linear.z()) + EVEN * pull * up.z());
        double wx = v[3] - speed[3], wy = v[4] - speed[4], wz = v[5] - speed[5];
        torque.set(inertia[0] * wx + inertia[1] * wy + inertia[2] * wz, inertia[3] * wx + inertia[4] * wy + inertia[5] * wz, inertia[6] * wx + inertia[7] * wy + inertia[8] * wz);
    }

    /** Que hay debajo, para el registro. */
    static String report(Ship ship) {
        BoundingBox3dc box = ship.body.boundingBox();
        ServerLevel level = ship.level();
        SeaFloor floor = SeaFloor.of(level);
        floor.from(ship, box.minY() + 14);
        StringBuilder out = new StringBuilder("quilla a " + Math.round(10 * box.minY()) / 10.0 + ", fondo");
        for (int k = 0; k < 9; k++) {
            int x = (int) (box.minX() + (0.1 + 0.4 * (k % 3)) * (box.maxX() - box.minX())), z = (int) (box.minZ() + (0.1 + 0.4 * (k / 3)) * (box.maxZ() - box.minZ()));
            out.append(' ').append(Math.round(10 * floor.silt.top(x, z)) / 10.0).append('/').append(Math.round(10 * floor.silt.first(x, z)) / 10.0).append('/')
                    .append(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z));
        }
        return out.toString();
    }

    /** Parte de la planta de un pecio enterrado que tiene fondo justo debajo: si alguien se lo quita, vuelve a caer. */
    static double support(Ship ship) {
        HullGrid g = ship.grid();
        if (g == null || ship.sim() == null) return Double.NaN;
        BoundingBox3dc box = ship.body.boundingBox();
        Pose3dc pose = ship.body.logicalPose();
        ServerLevel level = ship.level();
        Vector3d p = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int held = 0, seen = 0;
        for (int k = 0; k < 900 && seen < 150; k++) {
            double x = Math.floor(box.minX() + level.random.nextDouble() * (box.maxX() - box.minX())) + 0.5, z = Math.floor(box.minZ() + level.random.nextDouble() * (box.maxZ() - box.minZ())) + 0.5;
            if (!level.isLoaded(at.set((int) Math.floor(x), 0, (int) Math.floor(z)))) return Double.NaN;
            for (double y = box.minY() - 0.3; y < box.minY() + 12; y += 0.4) {
                pose.transformPositionInverse(p.set(x, y, z));
                if (!inside(g, ship.sim().layout, p.x - g.ox, p.y - g.oy, p.z - g.oz)) continue;
                seen++;
                for (int m = 0; m < 2; m++) {
                    BlockState state = level.getBlockState(at.set((int) Math.floor(x), (int) Math.floor(y - 0.3) - m, (int) Math.floor(z)));
                    if (state.getCollisionShape(level, at).isEmpty()) continue;
                    held++;
                    break;
                }
                break;
            }
        }
        return seen < 20 ? Double.NaN : (double) held / seen;
    }

    /** Si un pecio parado tiene el centro de gravedad fuera de lo que lo sostiene. Los de antes de la 3.2.1 podian quedarse asi, tiesos en el aire. */
    static boolean topples(Ship ship) {
        HullGrid g = ship.grid();
        if (g == null || ship.sim() == null || ship.body.getMassTracker().getCenterOfMass() == null) return false;
        BoundingBox3dc box = ship.body.boundingBox();
        Pose3dc pose = ship.body.logicalPose();
        ServerLevel level = ship.level();
        Vector3d p = new Vector3d(), com = pose.transformPosition(new Vector3d(ship.body.getMassTracker().getCenterOfMass()));
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double[] most = new double[16];
        java.util.Arrays.fill(most, -Double.MAX_VALUE);
        int held = 0;
        for (int k = 0; k < 1500; k++) {
            double x = Math.floor(box.minX() + level.random.nextDouble() * (box.maxX() - box.minX())) + 0.5, z = Math.floor(box.minZ() + level.random.nextDouble() * (box.maxZ() - box.minZ())) + 0.5;
            if (!level.isLoaded(at.set((int) Math.floor(x), 0, (int) Math.floor(z)))) return false;
            for (double y = box.minY() - 0.3; y < box.maxY(); y += 0.5) {
                pose.transformPositionInverse(p.set(x, y, z));
                if (!inside(g, ship.sim().layout, p.x - g.ox, p.y - g.oy, p.z - g.oz)) continue;
                for (int m = 0; m < 2; m++) {
                    if (level.getBlockState(at.set((int) Math.floor(x), (int) Math.floor(y - 0.3) - m, (int) Math.floor(z))).getCollisionShape(level, at).isEmpty()) continue;
                    held++;
                    for (int d = 0; d < 16; d++) most[d] = Math.max(most[d], Math.cos(d * Math.PI / 8) * (x - com.x) + Math.sin(d * Math.PI / 8) * (z - com.z));
                    break;
                }
                break;
            }
        }
        if (held < 8) return true;
        for (double m : most) if (m < 0) return true;
        return false;
    }

    /** Columnas del fondo que ocupa. */
    int footprint() {
        return print.size();
    }
}
