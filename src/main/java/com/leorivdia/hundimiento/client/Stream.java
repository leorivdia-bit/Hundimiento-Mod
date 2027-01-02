package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;

/**
 * Agua que cae por un hueco. Sale solo por la parte del hueco que queda por debajo del agua de la que viene, por su borde mas bajo, y baja en una
 * cortina que sigue el casco hasta donde haya agua. Aparece y se apaga poco a poco: el caudal llega del servidor a saltos, y en un borde a ras del
 * mar cambia sin parar.
 */
final class Stream {
    static final int COLUMNS = 16, ROWS = 44;
    private static final double GRAVITY = 9.81;

    WaterPayload.Jet jet;
    private float goal, goalSpeed;
    private boolean stale;
    /** Caudal y velocidad que se dibujan. */
    float flow, speed;
    /** Cuanto se ve, de 0 a 1. */
    float strength;

    /** Puntos de la cortina en el mundo: columnas a lo ancho por filas a lo largo de la caida. */
    int columns, rows;
    final double[] x = new double[(COLUMNS + 1) * ROWS], y = new double[(COLUMNS + 1) * ROWS], z = new double[(COLUMNS + 1) * ROWS];
    /** Segundos de caida de cada fila, ultima fila y medio grosor de cada columna, y si acaba en agua. */
    final float[] time = new float[ROWS];
    final int[] last = new int[COLUMNS + 1];
    final double[] half = new double[COLUMNS + 1];
    /** Medio alto del agua en el propio hueco, y lo que su centro queda por encima del chorro ya contraido. */
    final double[] mouth = new double[COLUMNS + 1], above = new double[COLUMNS + 1];
    /** Metros en los que el agua que llena el hueco se estrecha hasta ser chorro: la vena contracta. */
    private static final double NECK = 0.7;
    double neck = NECK;
    private double pace;
    final boolean[] wet = new boolean[COLUMNS + 1];
    final Vector3d side = new Vector3d(), down = new Vector3d();
    double width;
    /** Donde esta, en la rejilla del barco, y la sala que recibe: ahi el agua puede no estar igual de alta en todas partes. */
    private ClientShip ship;
    /** Lo que cae, en bloques: si las dos aguas estan casi a la misma altura no hay cascada que valga. */
    double drop;
    long drawn;

    /** A que parte del ancho va cada columna, de 0 a 1: mas juntas hacia los cantos, que son redondos. */
    double share(int column) {
        double t = (double) column / columns, c = (1 - Math.cos(Math.PI * t)) / 2;
        return t + (c - t) * Math.min(1, 1.5 / Math.max(0.1, width));
    }

    static long key(WaterPayload.Jet j) {
        long k = j.axis() * 2L + (j.dir() > 0 ? 1 : 0);
        k = k * 2 + (j.crack() ? 1 : 0);
        k = k * 4093 + Math.round(j.x() * 4);
        k = k * 4093 + Math.round(j.y() * 4);
        return k * 4093 + Math.round(j.z() * 4);
    }

    /** Hacia donde sale, en los ejes del barco, si no es derecho por su cara. */
    private final Vector3d aim = new Vector3d();
    private boolean aimed;

    void feed(WaterPayload.Jet jet, @org.jetbrains.annotations.Nullable Vector3d way) {
        if (way != null && way.lengthSquared() > 1e-9) {
            way.normalize();
            if (aimed) aim.lerp(way, 0.3).normalize();
            else aim.set(way);
            aimed = true;
        } else aimed = false;
        this.jet = jet;
        goal = jet.flow();
        goalSpeed = Math.max(0.8f, Math.min(18, jet.speed()));
        if (speed == 0) speed = goalSpeed;
        stale = false;
    }

    void dry() {
        goal = 0;
    }

    /** La forma del barco ha cambiado: sus salas ya no se llaman igual hasta que llegue el agua siguiente. */
    void orphan() {
        stale = true;
        goal = 0;
    }

    /** Se acerca a lo que dice el servidor. Devuelve false cuando ya no queda nada que dibujar. */
    boolean settle(float seconds) {
        flow += (goal - flow) * (1 - (float) Math.exp(-seconds * (goal > flow ? 5 : 1.7)));
        speed += (goalSpeed - speed) * (1 - (float) Math.exp(-seconds * 3));
        return goal > 0 || flow > 0.004f;
    }

    boolean shown() {
        return rows > 1 && System.nanoTime() - drawn < 250_000_000L;
    }

    private static double WET;
    private static final double[] U = new double[12], V = new double[12], SX = new double[COLUMNS + 1], SY = new double[COLUMNS + 1], SZ = new double[COLUMNS + 1];
    private static final Vector3d[] SPEED = new Vector3d[COLUMNS + 1];
    private static final Vector3d N = new Vector3d(), T = new Vector3d(), P = new Vector3d(), TMP = new Vector3d();

    static {
        for (int i = 0; i <= COLUMNS; i++) SPEED[i] = new Vector3d();
    }

    /** Calcula la cortina de este momento. Devuelve false si por ese hueco no se ve caer nada. */
    boolean trace(ClientShip ship, Pose3dc pose, double distance) {
        if (stale) return shown();
        rows = 0;
        boolean crack = jet.crack();
        if (flow < (crack ? 0.004f : 0.015f)) return false;
        HullLayout l = ship.layout;
        boolean outside = jet.room() == 0;
        this.ship = ship;
        double top = ship.surfaceBeside(jet.from(), ship.running.openingOf(jet.from(), jet)), low = outside ? ship.sea : ship.surfaceBeside(jet.room(), ship.running.openingOf(jet.room(), jet));
        if (low > 1e8 || top < -1e8) return false;
        int axis = jet.axis(), n = WaterRenderer.corners(ship, pose, axis, jet.x(), jet.y(), jet.z(), jet.ex(), jet.ey(), jet.ez());
        double sign = jet.dir();
        pose.orientation().transform(N.set(axis == 0 ? sign : 0, axis == 1 ? sign : 0, axis == 2 ? sign : 0));
        // De una sala a la de al lado el agua se ve pasar por la puerta: no hace falta ninguna cascada.
        if (!crack && Math.abs(N.y) < 0.6 && ship.running.joined(jet.from(), jet.room()) || ship.running.fused(jet.from(), jet.room())) return false;
        // El mar que se mete por encima de la borda: mas abajo de la linea del agua la cubierta ya esta tapada por el propio mar, y solo se ve caer en esa linea.
        boolean brim = jet.from() == 0 && !crack && N.y < -0.3;
        if (brim) {
            if (Math.abs(N.y) > 0.9995) return false;
            double rim = -1e9;
            for (int k = 0; k < n; k++) rim = Math.max(rim, WaterRenderer.PY[k]);
            if (rim < top + 0.01) return false;
            WET = low;
            low = Math.max(low, top - 0.22);
        }
        // Si el agua no llega al techo del hueco entra como por una presa: baja en curva hasta dos tercios de su altura, y va mucho mas despacio que por un hueco tapado del todo.
        boolean free = false;
        double sill = 1e9;
        if (!brim && !crack && Math.abs(N.y) < 0.7) for (int k = 0; k < n; k++) {
            free |= WaterRenderer.PY[k] > top + 0.05;
            sill = Math.min(sill, WaterRenderer.PY[k]);
        }
        // Con el agua de dentro ya por encima del borde no hay chorro: el mar entra en rampa y se funde con ella.
        tongue = free && !outside && Math.abs(N.y) < 0.35 && low > sill + 0.12 && ship.running.pool(jet.room()) != null;
        // Por encima del agua de la que viene no sale nada, y por debajo de la que ya hay no se ve caer.
        n = WaterRenderer.level(n, top + (crack ? 0.3 : 0), -1);
        n = WaterRenderer.level(n, low + 0.03, 1);
        if (n < 3) return false;

        boolean flat = !brim && Math.abs(N.y) > 0.985;
        if (flat) {
            pose.orientation().transform(side.set(jet.ex() >= jet.ez() ? 1 : 0, 0, jet.ex() >= jet.ez() ? 0 : 1));
            side.y = 0;
        } else side.set(0, 1, 0).cross(N);
        side.normalize();
        side.cross(N, T);
        if (T.y > 0) T.negate();
        down.set(T);
        double x0 = WaterRenderer.PX[0], y0 = WaterRenderer.PY[0], z0 = WaterRenderer.PZ[0], a0 = 1e9, a1 = -1e9;
        for (int k = 0; k < n; k++) {
            double dx = WaterRenderer.PX[k] - x0, dy = WaterRenderer.PY[k] - y0, dz = WaterRenderer.PZ[k] - z0;
            U[k] = dx * side.x + dy * side.y + dz * side.z;
            V[k] = dx * T.x + dy * T.y + dz * T.z;
            a0 = Math.min(a0, U[k]);
            a1 = Math.max(a1, U[k]);
        }
        width = a1 - a0;
        if (width < 0.04) return false;
        columns = (int) Math.max(crack ? 4 : distance < 24 ? 6 : distance < 48 ? 4 : 2, Math.min(COLUMNS, Math.ceil(width / (distance < 16 ? 0.45 : distance < 24 ? 0.9 : distance < 48 ? 1.8 : 3.5))));
        // El grosor es el que hace falta para que pase ese caudal: un hueco que apenas rebosa da una lamina fina, y uno lleno, un chorro macizo.
        double deep = flow / (0.6 * speed * width), most = 0;
        for (int i = 0; i <= columns; i++) {
            double a = a0 + width * Math.max(0.01, Math.min(0.99, share(i))), b0 = 1e9, b1 = -1e9;
            for (int k = 0; k < n; k++) {
                int m = k + 1 == n ? 0 : k + 1;
                double p = U[k], q = U[m];
                if (p < a == q < a) continue;
                double b = V[k] + (V[m] - V[k]) * (a - p) / (q - p);
                b0 = Math.min(b0, b);
                b1 = Math.max(b1, b);
            }
            if (b1 < b0) b0 = b1 = 0;
            double e = free ? 0.7 * (b1 - b0) : Math.min(deep, b1 - b0), b = flat ? (b0 + b1) / 2 : brim ? b0 + e / 2 : b1 - e / 2;
            half[i] = Math.max(0.012, e / 2);
            mouth[i] = flat || brim ? half[i] : Math.max(half[i], (b1 - b0) / 2);
            above[i] = flat || brim ? 0 : b - (b0 + b1) / 2;
            most = Math.max(most, e);
            SX[i] = x0 + side.x * a + T.x * b;
            SY[i] = y0 + side.y * a + T.y * b;
            SZ[i] = z0 + side.z * a + T.z * b;
        }
        neck = free ? Math.max(NECK, 1.5 * most) : NECK;
        pace = free ? Math.min(speed, 1.1 * Math.sqrt(GRAVITY * Math.max(0.05, most))) : speed;
        if (crack) {
            // Por una costura sale un chorro fino a presion.
            double r = Math.max(0.04, Math.min(0.16, 0.5 * Math.sqrt(flow / speed)));
            double cx = (SX[0] + SX[columns]) / 2, cy = (SY[0] + SY[columns]) / 2, cz = (SZ[0] + SZ[columns]) / 2;
            width = 2 * r;
            for (int i = 0; i <= columns; i++) {
                double s = r * (2 * share(i) - 1);
                SX[i] = cx + side.x * s;
                SY[i] = cy + side.y * s;
                SZ[i] = cz + side.z * s;
                half[i] = mouth[i] = r;
                above[i] = 0;
            }
            most = 0.2;
        }
        // Lo que falta para que haya una lamina de verdad se ve como un velo que se va deshaciendo.
        if (brim) {
            // Corre hacia la parte seca, cuesta arriba, y cae de la altura del mar a la del agua que ya hay en cubierta.
            low = WET;
            N.set(-T.x, 0, -T.z);
            if (N.lengthSquared() < 1e-6) return false;
            N.normalize().mul(0.8).y = -0.35;
        }
        double highest = -1e9;
        for (int i = 0; i <= columns; i++) highest = Math.max(highest, SY[i] + half[i]);
        drop = Math.min(5, highest - low);
        float goal = (float) (Math.max(0, Math.min(1, (most - 0.004) / 0.05)) * (0.62 + 0.33 * Math.min(1, most / 0.5)) * Math.min(1, drop / 0.35));
        long now = System.nanoTime();
        double passed = Math.min(0.25, (now - drawn) / 1e9);
        // Si llevaba un rato sin verse, empieza de cero.
        if (passed >= 0.25) strength = 0;
        strength += (goal - strength) * (1 - (float) Math.exp(-Math.max(0.01, passed) * 6));
        drawn = now;
        if (strength < 0.03f) return false;
        crest = brim;
        if (tongue) slope(l, pose, top, low);
        else fall(l, pose, outside, outside ? -1e9 : low);
        return rows > 1;
    }

    /** Si es la rampa por la que el mar baja hasta el agua de la sala, y el medio alto que tiene en cada punto. */
    boolean tongue;
    final double[] thick = new double[(COLUMNS + 1) * ROWS];

    /** Si es el mar que pasa por encima de la borda. */
    private boolean crest;

    private void slope(HullLayout l, Pose3dc pose, double top, double low) {
        rows = 14;
        N.y = 0;
        N.normalize();
        double reach = 1.2 + 1.7 * Math.max(0, top - low);
        for (int k = 0; k < rows; k++) time[k] = (float) ((reach + 0.6) * k / (rows - 1) / Math.max(0.8, pace));
        for (int i = 0; i <= columns; i++) {
            last[i] = rows - 1;
            wet[i] = true;
            for (int k = 0; k < rows; k++) {
                double t = (reach + 0.6) * k / (rows - 1) - 0.6, f = Math.max(0, t / reach);
                f = f * f * (3 - 2 * f);
                P.set(SX[i] + N.x * t, top, SZ[i] + N.z * t);
                double here = Math.min(top, under(l, pose, low)), high = top - (top - here) * f, deep = Math.min(high - 0.01, here - 0.12 * (1 - f) - 0.02);
                put(i, k, P.x, (high + deep) / 2, P.z);
                thick[i * ROWS + k] = (high - deep) / 2;
            }
        }
    }

    /** Todas las columnas caen a la vez, cada una por su sitio: resbalan por escalones y paredes hasta llegar al agua. */
    private void fall(HullLayout l, Pose3dc pose, boolean outside, double low) {
        ClientLevel world = Minecraft.getInstance().level;
        if (aimed && !crest) {
            pose.orientation().transform(TMP.set(aim));
            if (TMP.dot(N) > 0.35) N.set(TMP);
        }
        for (int i = 0; i <= columns; i++) {
            SPEED[i].set(N).mul(pace);
            put(i, 0, SX[i], SY[i], SZ[i]);
            last[i] = -1;
            wet[i] = false;
        }
        time[0] = 0;
        double travelled = 0;
        rows = 1;
        for (int k = 1; k < ROWS; k++) {
            double fastest = 1;
            boolean going = false;
            for (int i = 0; i <= columns; i++) if (last[i] < 0) {
                going = true;
                fastest = Math.max(fastest, SPEED[i].length());
            }
            if (!going) break;
            double dt = Math.min(0.08, (outside ? 0.7 : 0.5) / fastest);
            time[k] = time[k - 1] + (float) dt;
            for (int i = 0; i <= columns; i++) {
                int from = i * ROWS + k - 1;
                P.set(x[from], y[from], z[from]);
                if (last[i] < 0) {
                    Vector3d v = SPEED[i];
                    v.y -= GRAVITY * dt;
                    // Al salir del hueco todavia atraviesa el grosor del casco.
                    if (outside) {
                        BlockPos at = BlockPos.containing(P.x, P.y, P.z);
                        if (!world.getFluidState(at).isEmpty()) {
                            wet[i] = true;
                            last[i] = k - 1;
                        } else if (travelled > 0.9 && !world.getBlockState(at).getCollisionShape(world, at).isEmpty()) last[i] = k - 1;
                    } else if (travelled > 0.9 && blocked(pose, l, P, v, dt, 1, 1)) {
                        if (!blocked(pose, l, P, v, dt, 1, 0)) {
                            v.y = 0;
                            v.x *= 0.96;
                            v.z *= 0.96;
                            if (v.x * v.x + v.z * v.z < 0.3) last[i] = k - 1;
                        } else if (!blocked(pose, l, P, v, dt, 0, 1)) {
                            v.x *= 0.05;
                            v.z *= 0.05;
                        } else last[i] = k - 1;
                    }
                    if (last[i] < 0) {
                        P.fma(dt, v);
                        double here = outside ? low : under(l, pose, low);
                        if (P.y <= here) {
                            P.y = here;
                            wet[i] = true;
                            last[i] = k;
                        }
                    }
                }
                put(i, k, P.x, P.y, P.z);
            }
            travelled += fastest * dt;
            rows = k + 1;
        }
        for (int i = 0; i <= columns; i++) if (last[i] < 0) last[i] = rows - 1;
        smooth(x);
        smooth(y);
        smooth(z);
    }

    /** Altura del agua que hay justo debajo de P. */
    private double under(HullLayout l, Pose3dc pose, double low) {
        if (ship.running.pool(jet.room()) == null) return low;
        pose.transformPositionInverse(TMP.set(P)).sub(l.ox, l.oy, l.oz);
        double here = ship.running.surfaceAt(jet.room(), TMP.x, TMP.y, TMP.z);
        return Double.isNaN(here) ? low : here;
    }

    /** Hacia donde va el agua al final de una columna, en bloques por segundo. */
    Vector3d heading(int column, Vector3d out) {
        int at = column * ROWS + last[column];
        if (last[column] == 0) return out.set(0, 0, 0);
        double dt = Math.max(1e-3, time[last[column]] - time[last[column] - 1]);
        return out.set(x[at] - x[at - 1], y[at] - y[at - 1], z[at] - z[at - 1]).div(dt);
    }

    private void put(int i, int k, double px, double py, double pz) {
        int at = i * ROWS + k;
        x[at] = px;
        y[at] = py;
        z[at] = pz;
    }

    /** Sin escalones: el agua no baja a saltos de un bloque. */
    private void smooth(double[] v) {
        for (int turn = 0; turn < 2; turn++) for (int i = 0; i <= columns; i++) {
            double before = v[i * ROWS];
            for (int k = 1; k < last[i]; k++) {
                int at = i * ROWS + k;
                double now = v[at];
                v[at] = 0.25 * before + 0.5 * now + 0.25 * v[at + 1];
                before = now;
            }
        }
    }

    private static boolean blocked(Pose3dc pose, HullLayout l, Vector3d p, Vector3d v, double dt, int horizontal, int vertical) {
        double reach = dt + 0.12 / Math.max(0.5, v.length());
        pose.transformPositionInverse(TMP.set(p.x + v.x * reach * horizontal, p.y + v.y * reach * vertical, p.z + v.z * reach * horizontal));
        return l.roomAtBlock((int) Math.floor(TMP.x), (int) Math.floor(TMP.y), (int) Math.floor(TMP.z)) == 0;
    }

    /** Punto en el que acaba una columna. */
    Vector3d end(int column, Vector3d out) {
        int at = column * ROWS + last[column];
        return out.set(x[at], y[at], z[at]);
    }
}
