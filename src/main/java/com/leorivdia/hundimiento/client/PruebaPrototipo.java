package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Banco;
import com.leorivdia.hundimiento.core.Hide;
import com.leorivdia.hundimiento.core.Sheets;
import com.leorivdia.hundimiento.core.Shell;
import com.leorivdia.hundimiento.core.Steel;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Yard;
import com.leorivdia.hundimiento.plate.Hulls;
import com.leorivdia.hundimiento.prueba.Prueba;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/**
 * Tres pruebas de estructura dentro del juego, fotograma a fotograma: un costado que se abolla sin romperse, otro que se rasga, y un trozo de casco con dos cubiertas que se viene
 * abajo. Se construyen con bloques; lo que se ve despues es la chapa calculada.
 */
final class PruebaPrototipo {
    private static final int Y = 100;

    private record View(String name, double[] eye, double[] look) {
    }

    /** Un fotograma: las caras de cada bloque, y como va, para el registro. */
    private record Take(Map<BlockPos, List<Sheath.Face>> faces, String note) {
    }

    private interface Script {
        void run(Show show) throws InterruptedException;
    }

    private static final class Show {
        final String name;
        final int lx, ly, lz;
        final Prueba.Shape shape;
        final double[] origin;
        final Script script;
        final View[] views;
        final BlockingQueue<Take> takes = new ArrayBlockingQueue<>(2);
        volatile Prueba.Hull hull;
        volatile boolean done;
        final List<int[]> homes = new ArrayList<>();
        /** Lo que empuja, para que se vea: centro y radio, o null. */
        double[] rock;

        Show(String name, int lx, int ly, int lz, double[] origin, Prueba.Shape shape, Script script, View... views) {
            this.name = name;
            this.lx = lx;
            this.ly = ly;
            this.lz = lz;
            this.origin = origin;
            this.shape = shape;
            this.script = script;
            this.views = views;
            for (int y = 1; y < ly; y++) for (int z = 0; z < lz; z++) for (int x = 0; x < lx; x++) if (shape.at(x, y, z) != null) homes.add(new int[]{x, y, z});
        }

        void take(Shell b, Yard y, String note) throws InterruptedException {
            takes.put(new Take(faces(this, b, y), note));
        }

        void take(Banco b, String note) throws InterruptedException {
            takes.put(new Take(faces(this, b), note));
        }
    }

    private static final double[] SIDE = {0.4, 1, 1};
    private static final View NEAR = new View("borde", new double[]{1.0, 3.7, -1.6}, new double[]{3.0, 2.7, 1.4});
    private static final View OUT = new View("fuera", new double[]{0.6, 4.6, -3.6}, new double[]{3.4, 2.7, 1.2}), IN = new View("dentro", new double[]{0.4, 4.6, 5.2}, new double[]{3.0, 2.7, 1.3});

    private static BlockState wall() {
        return Hulls.get(Hulls.Style.REMACHADA, DyeColor.LIGHT_GRAY).defaultBlockState();
    }

    private static final Show[] SHOWS = {
            new Show("p1-abollar", 8, 6, 5, SIDE, (x, y, z) -> y == 0 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : z == 1 ? wall() : null, PruebaPrototipo::dent, OUT, IN, NEAR),
            new Show("p2-rasgar", 8, 6, 5, SIDE, (x, y, z) -> y == 0 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : z == 1 ? wall() : null, PruebaPrototipo::tear, OUT, IN, NEAR),
            new Show("p3-colapso", 6, 7, 8, new double[]{1.3, 1, 1.3}, (x, y, z) -> y == 0 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : (z == 1 || z == 6) && x > 0 && x < 5 || y == 3 && x == 1 ? wall() : null, PruebaPrototipo::fall,
                    new View("costado", new double[]{-2.4, 5.4, -2.6}, new double[]{2.8, 2.9, 3.6}), new View("abierto", new double[]{-3.6, 4.2, 5.6}, new double[]{2.8, 2.9, 3.4}))};

    private static int act = 1, frame, mark, view;
    private static Take now;
    private static boolean shown;

    private PruebaPrototipo() {
    }

    static boolean tick(Minecraft mc, int tick) {
        // Con la masa de verdad: es la prueba de referencia.
        if (tick == 1) System.setProperty("masa", "1");
        if (tick == 20) server(level -> {
            level.setDayTime(2600);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            for (int k = 0; k < SHOWS.length; k++) {
                Show s = SHOWS[k];
                int at = 60 * k;
                for (int x = -14; x < 26; x++) for (int z = -16; z < 26; z++) level.setBlock(new BlockPos(at + x, Y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                s.hull = Prueba.build(level, new BlockPos(at, Y, 0), s.lx, s.ly, s.lz, s.shape);
            }
        });
        if (tick == 60) for (Show s : SHOWS) {
            // Una detras de otra: cada calculo usa todos los hilos que puede.
            if (s == SHOWS[act]) start(s);
        }
        if (tick < 100) return false;
        if (act >= SHOWS.length) return true;
        Show s = SHOWS[act];
        if (!shown) {
            // Antes de nada, los bloques tal como se construyen.
            if (mark == 0) {
                mark = tick;
                server(level -> look(level, s, 0));
            }
            if (tick - mark == 25) shot(mc, s.name + "-000-bloques");
            if (tick - mark < 30) return false;
            shown = true;
            mark = 0;
        }
        if (now == null) {
            now = s.takes.poll();
            if (now == null) {
                if (!s.done) return tick > 40_000;
                act++;
                frame = mark = 0;
                shown = false;
                if (act < SHOWS.length) start(SHOWS[act]);
                return act >= SHOWS.length;
            }
            Sheath.put(s.hull.inPlot(0, 0, 0), now.faces);
            Hundimiento.LOG.info("[prueba] {} {}: {}", s.name, frame, now.note);
            view = 0;
            mark = tick;
            server(level -> look(level, s, 0));
            return false;
        }
        if (tick - mark < 9) return false;
        shot(mc, String.format("%s-%s-%03d", s.name, s.views[view].name, frame));
        mark = tick;
        if (++view < s.views.length) {
            int v = view;
            server(level -> look(level, s, v));
            return false;
        }
        now = null;
        frame++;
        return false;
    }

    private static void look(net.minecraft.server.level.ServerLevel level, Show s, int v) {
        View w = s.views[v];
        aim(level, s.hull.world(w.eye[0], w.eye[1], w.eye[2]), s.hull.world(w.look[0], w.look[1], w.look[2]));
    }

    private static void start(Show s) {
        Thread t = new Thread(() -> {
            long from = System.nanoTime();
            try {
                s.script.run(s);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                Hundimiento.LOG.error("[prueba] {} no ha podido calcularse", s.name, e);
            }
            Hundimiento.LOG.info("[prueba] {} en {} s", s.name, (System.nanoTime() - from) / 1_000_000_000);
            s.done = true;
        }, s.name);
        t.setDaemon(true);
        t.start();
    }

    // ---------------------------------------------------------------- las tres pruebas

    private static Banco.Ram ball(double[] c) {
        return (x, y, z, out) -> {
            double dx = x - c[0], dy = y - c[1], dz = z - c[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            out[0] = dx / d;
            out[1] = dy / d;
            out[2] = dz / d;
            return c[3] - d;
        };
    }

    private static String note(Banco b, double cm, double force) {
        return String.format(java.util.Locale.ROOT, "%.0f cm, %.1f MN, %d uniones rotas, %d trozos sueltos", cm, force / 1e6, b.cuts(), b.shards().size());
    }

    /** Aprieta hasta deep metros sacando un fotograma cada every. */
    private static double push(Show s, Banco b, double[] rock, double from, double deep, double every, double speed) throws InterruptedException {
        double next = from + every, force = 0;
        int steps = 0;
        while (from < deep) {
            force += b.advance(2, ball(rock), 0, 0, speed, 0.3)[2];
            steps++;
            from += speed * b.f.step;
            rock[2] += speed * b.f.step;
            if (from < next) continue;
            s.take(b, note(b, 100 * from, force / steps));
            force = steps = 0;
            next += every;
        }
        return from;
    }

    private static void dent(Show s) throws InterruptedException {
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        double[] rock = {2.95, 1.9, b.size / 2 - 1.1, 1.1};
        s.rock = rock;
        s.take(b, "sin tocar");
        push(s, b, rock, 0, 0.28, 0.04, 1.2);
        // Se retira: vuelve lo elastico y queda la abolladura.
        double until = b.f.time + 0.12;
        while (b.f.time < until) b.advance(25, null);
        s.rock = null;
        s.take(b, note(b, 28, 0));
    }

    /** La roca entra 80 cm en el costado y corre 1,8 m a lo largo. Con laminas, la masa y el acero de verdad. */
    private static void tear(Show s) throws InterruptedException {
        Yard y = Yard.side(Steel.MILD, 0.075);
        Shell b = y.build();
        b.tears = b.contact = true;
        b.speed = new double[b.m];
        Yard.fasten(b, 7.2, 4.8, 1.35);
        double[] rock = {1.95, 1.9, -0.75, 0.75};
        s.rock = rock;
        s.take(b, y, "sin tocar");
        double speed = 2, went = 0, work = 0, next = 0.04;
        double[] force = new double[3];
        while (went < 2.6) {
            boolean slide = went > 0.8;
            b.advance(0, () -> System.arraycopy(b.press(ball(rock), slide ? speed : 0, 0, slide ? 0 : speed, 0.3), 0, force, 0, 3));
            double go = speed * b.step;
            work += force[slide ? 0 : 2] * go;
            rock[slide ? 0 : 2] += go;
            went += go;
            if (went < next) continue;
            next += slide ? 0.1 : 0.04;
            double all = Shell.sum(b.spent) + b.rubbed + b.struck + b.knocked + Shell.sum(b.sandy) + b.kinetic();
            s.take(b, y, String.format(java.util.Locale.ROOT, "recorrido %.0f cm, %.1f MN, %d nudos abiertos, %.1f m de grieta, %d perdidos, energia %.3f MJ (%+.2f %%)", 100 * went, Math.sqrt(force[0] * force[0] + force[2] * force[2]) / 1e6, b.splits, b.cracked(), b.spoils, work / 1e6, 100 * (all / work - 1)));
        }
        s.rock = null;
        double until = b.time + 0.1;
        while (b.time < until) b.advance(20, null);
        s.take(b, y, "sin la roca");
    }

    private static void fall(Show s) throws InterruptedException {
        Banco b = Banco.hold(Steel.MILD.fine(), 3);
        b.ground(0);
        s.take(b, "sin tocar");
        double top = 34 * b.size, down = 0, speed = 1.5, next = 0.06, force = 0;
        int steps = 0;
        while (down < 1.6) {
            double level = top - down;
            force -= b.advance(2, (x, y, z, out) -> {
                out[0] = out[2] = 0;
                out[1] = -1;
                return y - (level + 0.06 * (z - 2.7));
            }, 0, -speed, 0, 0.3)[1];
            steps++;
            down += speed * b.f.step;
            if (down < next) continue;
            s.take(b, note(b, 100 * down, force / steps));
            force = steps = 0;
            next += 0.06;
        }
        for (int k = 0; k < 4; k++) {
            double until = b.f.time + 0.12;
            while (b.f.time < until) b.advance(2, null);
            s.take(b, "sin el peso " + note(b, 0, 0));
        }
    }

    // ---------------------------------------------------------------- la malla

    private static TextureAtlasSprite[] skin, plain;

    /** La malla repartida entre los bloques: cada cara va con el que tiene mas cerca. */
    private static Map<BlockPos, List<Sheath.Face>> faces(Show s, Banco b) {
        BlockPos corner = s.hull.inPlot(0, 0, 0);
        Map<BlockPos, List<Sheath.Face>> out = homes(s, corner);
        // Los costados miran a z, y su cara de fuera es la que da al lado contrario del barco.
        b.sheets(3).build((node, kind, at, n, map) -> paint(s, out, corner, b.part[node], b.f.cz[node] > 1 ? kind == Sheets.FRONT : kind == Sheets.BACK, kind, 0, at, n, map));
        if (s.rock != null) stone(s, out, corner);
        return out;
    }

    /** Lo mismo con laminas. La cara de fuera mira hacia donde viene la roca, a z negativa. */
    private static Map<BlockPos, List<Sheath.Face>> faces(Show s, Shell b, Yard y) {
        BlockPos corner = s.hull.inPlot(0, 0, 0);
        Map<BlockPos, List<Sheath.Face>> out = homes(s, corner);
        new Hide(b, 2).build((e, kind, at, n, map) -> paint(s, out, corner, y.part[e], kind == Sheets.BACK, kind, b.stretched(e), at, n, map));
        if (s.rock != null) stone(s, out, corner);
        return out;
    }

    private static Map<BlockPos, List<Sheath.Face>> homes(Show s, BlockPos corner) {
        if (skin == null) {
            var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            TextureAtlasSprite[] a = new TextureAtlasSprite[18], c = new TextureAtlasSprite[18];
            for (int i = 0; i < 18; i++) {
                a[i] = atlas.apply(Hundimiento.id("block/chapa/remachada" + i / 9 + "_" + i % 9));
                c[i] = atlas.apply(Hundimiento.id("block/chapa/soldada" + i / 9 + "_" + i % 9));
            }
            plain = c;
            skin = a;
        }
        Map<BlockPos, List<Sheath.Face>> out = new HashMap<>();
        for (int[] h : s.homes) out.put(corner.offset(h[0], h[1], h[2]), new ArrayList<>());
        return out;
    }

    private static void paint(Show s, Map<BlockPos, List<Sheath.Face>> out, BlockPos corner, int part, boolean sea, int kind, double worn, double[] at, double[] n, double[] map) {
            boolean shell = part == Banco.SHELL, outer = shell && sea;
            float[] uv = new float[8];
            double u0 = (map[0] + map[4]) / 2, v0 = (map[1] + map[5]) / 2, fu = Math.floor(u0), fv = Math.floor(v0);
            // El mismo trozo de plancha que ensenaban los bloques en ese sitio: los remaches no pueden moverse al empezar.
            int ax = (corner.getX() & 2047) + (int) Math.floor(u0 + s.origin[0]), ay = corner.getY() + 2048 + (int) Math.floor(v0 + s.origin[1]);
            if (outer) {
                fu = Math.floor(u0 + s.origin[0]) - s.origin[0];
                fv = Math.floor(v0 + s.origin[1]) - s.origin[1];
            }
            int col = Math.floorMod(ax + 4 * (ay >> 1), 9), row = 1 - (ay & 1);
            TextureAtlasSprite art = (outer ? skin : plain)[outer ? col + 9 * row : 4];
            for (int i = 0; i < 4; i++) {
                uv[2 * i] = (float) Math.max(0, Math.min(1, map[2 * i] - fu));
                uv[2 * i + 1] = (float) Math.max(0, Math.min(1, 1 - (map[2 * i + 1] - fv)));
            }
            double rust = 0.35 * Strain.hash(Math.round(6 * u0), Math.round(6 * v0), 3 + part) + 0.65 * Strain.hash((long) Math.floor(1.7 * u0), (long) Math.floor(1.7 * v0), 5 + part);
            int color = kind == Sheets.TORN ? 0xE8E6E0 : outer ? worn(worn) : shell ? mix(0x9FA594, 0x948D78, rust) : mix(0x9A9F90, 0x8E7A62, rust);
            add(s, out, corner, at, uv, art, color, n);
    }

    /** La pintura aguanta poco: con un tres por ciento de estiramiento se cuartea y con un quince ya se ve el acero. */
    private static int worn(double stretch) {
        int paint = 0xFF000000 | com.leorivdia.hundimiento.plate.Hulls.get(com.leorivdia.hundimiento.plate.Hulls.Style.REMACHADA, DyeColor.LIGHT_GRAY).tint(), primer = 0x9A7258, bare = 0xD2D4D2;
        double a = Math.max(0, Math.min(1, (stretch - 0.02) / 0.05)), c = Math.max(0, Math.min(1, (stretch - 0.08) / 0.10));
        return mix(mix(paint & 0xFFFFFF, primer, 0.75 * a), bare, c);
    }

    /** La roca, para que se vea quien empuja. */
    private static void stone(Show s, Map<BlockPos, List<Sheath.Face>> out, BlockPos corner) {
        TextureAtlasSprite art = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/stone"));
        double[] c = s.rock.clone();
        int n = 14;
        for (int a = 0; a < n; a++) for (int b = 0; b < 2 * n; b++) {
            double[] at = new double[12], mid = new double[3];
            int[][] order = {{a, b}, {a, b + 1}, {a + 1, b + 1}, {a + 1, b}};
            for (int k = 0; k < 4; k++) {
                double up = Math.PI * order[k][0] / n, turn = Math.PI * order[k][1] / n;
                double[] d = {Math.sin(up) * Math.cos(turn), Math.cos(up), Math.sin(up) * Math.sin(turn)};
                for (int q = 0; q < 3; q++) {
                    at[3 * k + q] = c[q] + (c[3] - 0.015) * d[q];
                    mid[q] += d[q] / 4;
                }
            }
            double l = Math.sqrt(mid[0] * mid[0] + mid[1] * mid[1] + mid[2] * mid[2]);
            float u = (b & 3) / 4f, v = (a & 3) / 4f;
            add(s, out, corner, at, new float[]{u, v, u + 0.25f, v, u + 0.25f, v + 0.25f, u, v + 0.25f}, art, 0x9C968C, new double[]{mid[0] / l, mid[1] / l, mid[2] / l});
        }
    }

    private static void add(Show s, Map<BlockPos, List<Sheath.Face>> out, BlockPos corner, double[] at, float[] uv, TextureAtlasSprite art, int color, double[] n) {
        double mx = s.origin[0], my = s.origin[1], mz = s.origin[2];
        for (int i = 0; i < 4; i++) {
            mx += at[3 * i] / 4;
            my += at[3 * i + 1] / 4;
            mz += at[3 * i + 2] / 4;
        }
        int[] best = null;
        double near = 1e9;
        for (int[] h : s.homes) {
            double d = Math.abs(h[0] + 0.5 - mx) + Math.abs(h[1] + 0.5 - my) + Math.abs(h[2] + 0.5 - mz);
            if (d < near) {
                near = d;
                best = h;
            }
        }
        float[] p = new float[12];
        for (int i = 0; i < 12; i++) p[i] = (float) (at[i] + s.origin[i % 3] - best[i % 3]);
        out.get(corner.offset(best[0], best[1], best[2])).add(new Sheath.Face(p, uv, art, color, (float) n[0], (float) n[1], (float) n[2]));
    }

    private static int mix(int a, int b, double t) {
        int out = 0;
        for (int s = 0; s < 24; s += 8) out |= (int) ((a >> s & 255) * (1 - t) + (b >> s & 255) * t) << s;
        return out;
    }
}
