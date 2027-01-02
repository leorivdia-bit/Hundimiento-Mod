package com.leorivdia.hundimiento.core;

/**
 * Lo que un golpe le hace a una chapa antes de romperla. Un roce la arana y le salta la pintura; uno mas fuerte la abolla; y uno que casi puede con ella
 * le arranca un trozo. Aqui se decide la forma: cuanto se hunde cada esquina y que pedazos le faltan. Lo usan el dibujo y las pruebas.
 *
 * Todo lo de un bloque cabe en un numero: way es hacia donde lo han empujado, de 0 a 5 como las direcciones del juego (abajo, arriba, norte, sur, oeste, este);
 * axis, el eje por el que ha pasado el roce, 1 x, 2 y, 3 z; scrape, lo marcado que esta el roce, de 0 a 7; soot, el hollin, de 0 a 7; level, el dano, de 0 a 100;
 * age, lo oxidado que esta ya el metal al aire, de 0 a 7; y kind, de que esta hecho.
 */
public final class Wear {
    public static final int METAL = 0, WOOD = 1, GLASS = 2, STONE = 3;
    /** Desde que dano le falta un trozo a cada material. A una chapa no se le caen trozos cuadrados: se abolla, se arruga y se rasga, y eso lo pone Strain. */
    private static final int[] BITES = {1000, 1000, 1000, 55};

    private Wear() {
    }

    public static int pack(int way, int axis, int scrape, int soot, int level, int age, int kind) {
        return way & 7 | (axis & 3) << 3 | (scrape & 7) << 5 | (soot & 7) << 8 | (level & 127) << 11 | (age & 7) << 18 | (kind & 3) << 21 | 1 << 23;
    }

    /** El color de la pintura ajena que se le ha pegado, de los del mapa; 0 si ninguna. */
    public static int smear(int w) {
        return w >>> 24 & 63;
    }

    public static int way(int w) {
        return w & 7;
    }

    public static int axis(int w) {
        return w >> 3 & 3;
    }

    public static int scrape(int w) {
        return w >> 5 & 7;
    }

    public static int soot(int w) {
        return w >> 8 & 7;
    }

    public static int level(int w) {
        return w >> 11 & 127;
    }

    public static int age(int w) {
        return w >> 18 & 7;
    }

    public static int kind(int w) {
        return w >> 21 & 3;
    }

    /** Lo que hay apuntado de un bloque, cero si esta sano y NOTHING si ahi no hay bloque. */
    public interface Map {
        int at(int x, int y, int z);
    }

    public static final int NOTHING = -1;

    private static final int[][] STEP = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    /** Lo que se abolla cada material: la madera se astilla y el cristal se raja, no se hunden. */
    private static final double[] SOFT = {0.62, 0.1, 0, 0.08};

    /** Lo que se hunde una esquina de la rejilla, y en out[3] el hollin que le toca, de 0 a 1. Solo depende de los ocho bloques que la comparten, asi que la chapa no se separa. */
    public static void corner(Map map, int x, int y, int z, double[] out) {
        double dx = 0, dy = 0, dz = 0, soot = 0;
        int solid = 0;
        boolean metal = false;
        for (int c = 0; c < 8; c++) {
            int w = map.at(x - (c & 1), y - (c >> 1 & 1), z - (c >> 2));
            if (w != NOTHING) solid++;
            if (w <= 0) continue;
            soot += soot(w);
            int way = way(w);
            if (way > 5) continue;
            metal |= kind(w) == METAL;
            double deep = SOFT[kind(w)] * Math.pow(level(w) / 100.0, 0.85);
            dx += deep * STEP[way][0];
            dy += deep * STEP[way][1];
            dz += deep * STEP[way][2];
        }
        double size = Math.sqrt(dx * dx + dy * dy + dz * dz), k = size < 1e-6 ? 0 : metal ? Math.min(0.30, 0.3 * size) / size * (0.9 + 0.2 * Strain.hash(x, y, z)) : Math.min(0.42, 0.4 * size) / size * (0.55 + 0.9 * Strain.hash(x, y, z));
        out[0] = k * dx;
        out[1] = k * dy;
        out[2] = k * dz;
        // Repartido entre los bloques que hay: el borde de un hueco sale tan negro como lo que lo rodea.
        out[3] = Math.min(1, soot / (7.0 * Math.max(1, Math.min(4, solid))));
    }

    // ---------------------------------------------------------------- trozos que faltan

    public static final long WHOLE = -1L;

    /**
     * Los sesenta y cuatro pedazos de un bloque que siguen en su sitio, con el bit x + 4 z + 16 y a uno. Lo roido va suave de un bloque a otro: el boquete
     * no se corta en seco en la junta, y al vecino sano le falta el borde.
     */
    public static long carve(Map map, int x, int y, int z, int kind) {
        int from = BITES[kind], w = map.at(x, y, z), way = w > 0 ? way(w) : 7, most = w > 0 ? level(w) : 0;
        if (from > 100) return WHOLE;
        // El borde de un hueco queda desgarrado aunque el bloque este poco tocado.
        if (way < 6 && most >= 12) for (int side = 0; side < 6; side++) if (side >> 1 != way >> 1 && map.at(x + STEP[side][0], y + STEP[side][1], z + STEP[side][2]) == NOTHING) most = Math.max(most, from);
        // Sin golpe propio, manda el del vecino mas castigado.
        if (way > 5 || most < from) for (int side = 0; side < 6; side++) {
            int o = map.at(x + STEP[side][0], y + STEP[side][1], z + STEP[side][2]);
            if (o <= 0 || way(o) > 5 || way(o) >> 1 == side >> 1 || level(o) <= most) continue;
            most = level(o);
            if (way > 5) way = way(o);
        }
        if (way > 5 || most < from) return WHOLE;
        int axis = way < 2 ? 1 : way < 4 ? 2 : 0, u = axis == 0 ? 2 : 0, v = axis == 1 ? 2 : 1, own = w > 0 ? level(w) : 0;
        double[] near = new double[9];
        int[] at = new int[3];
        for (int b = -1; b <= 1; b++) for (int a = -1; a <= 1; a++) {
            at[axis] = 0;
            at[u] = a;
            at[v] = b;
            int o = a == 0 && b == 0 ? w : map.at(x + at[0], y + at[1], z + at[2]);
            near[4 + a + 3 * b] = o == NOTHING ? own < 12 ? 0 : 95 + 0.5 * own : o <= 0 ? 0 : level(o);
        }
        // La veta de la madera va a lo largo: se parte en astillas de distinto largo.
        boolean across = kind == WOOD && axis == 1 && Strain.hash(x >> 2, y, z >> 2) < 0.5;
        long out = 0;
        int left = 0;
        for (int i = 0; i < 64; i++) {
            at[0] = i & 3;
            at[2] = i >> 2 & 3;
            at[1] = i >> 4;
            double a = (at[u] - 1.5) / 4, b = (at[v] - 1.5) / 4, fa = Math.abs(a), fb = Math.abs(b);
            int sa = a < 0 ? -1 : 1, sb = b < 0 ? -3 : 3;
            double here = (1 - fb) * ((1 - fa) * near[4] + fa * near[4 + sa]) + fb * ((1 - fa) * near[4 + sb] + fa * near[4 + sa + sb]), much = (here - from) / (100.0 - from);
            if (kind == WOOD) much += 0.5 * (Strain.hash((across ? 4L * z + at[2] : 4L * x + at[0]) >> 1, 4L * (axis == 1 ? (across ? x : z) : y) + (axis == 1 ? across ? at[0] : at[2] : at[1]), 77) - 0.5) * Math.min(1, 3 * Math.max(0, much));
            // Lo hondo que esta contando desde la cara que ha recibido el golpe.
            int deep = (way & 1) == 1 ? at[axis] : 3 - at[axis];
            double cut = much <= 0 ? 0 : 3.1 * Math.pow(much, 0.8) + 1.9 * much * (Strain.hash(4L * x + at[0], 4L * y + at[1], 4L * z + at[2]) - 0.25);
            if (deep + 0.35 < cut) continue;
            out |= 1L << i;
            left++;
        }
        // Nunca desaparece entero: para eso ya se rompe. Queda por lo menos lo de detras.
        if (left < 12) for (int i = 0; i < 64; i++) {
            at[0] = i & 3;
            at[2] = i >> 2 & 3;
            at[1] = i >> 4;
            if (((way & 1) == 1 ? at[axis] : 3 - at[axis]) == 3 && Strain.hash(4L * x + at[0], 4L * y + at[1], 4L * z + at[2] + 5) < 0.8) out |= 1L << i;
        }
        return out;
    }

    /**
     * Las caritas que miran hacia un lado, cada una en un numero: capa, contando desde la cara, mas 4 u mas 16 v. u y v son los otros dos ejes, en orden x, y, z.
     * No se juntan entre si: asi los bordes rotos pueden ir torcidos sin que se abran rendijas.
     */
    public static int[] faces(long cells, int side) {
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0, u = axis == 0 ? 1 : 0, v = axis == 2 ? 1 : 2, n = 0;
        int[] out = new int[64], at = new int[3];
        for (int layer = 0; layer < 4; layer++) for (int b = 0; b < 4; b++) for (int a = 0; a < 4; a++) {
            at[axis] = (side & 1) == 1 ? 3 - layer : layer;
            at[u] = a;
            at[v] = b;
            if (has(cells, at) && (layer == 0 || !has(cells, at[0] + STEP[side][0], at[1] + STEP[side][1], at[2] + STEP[side][2]))) out[n++] = layer + 4 * a + 16 * b;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** Lo torcido que va el borde roto en un punto de la rejilla de cuartos de bloque, en bloques. En la piel del bloque solo se mueve a lo largo de ella, para no separarse del vecino. */
    public static double jag(int x, int y, int z, int i, int j, int k, int axis) {
        int at = axis == 0 ? i : axis == 1 ? j : k;
        return at == 0 || at == 4 ? 0 : 0.17 * (Strain.hash(4L * x + i + 131L * axis, 4L * y + j, 4L * z + k) - 0.5);
    }

    private static boolean has(long cells, int[] at) {
        return has(cells, at[0], at[1], at[2]);
    }

    private static boolean has(long cells, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < 4 && y < 4 && z < 4 && (cells >> (x + 4 * z + 16 * y) & 1) != 0;
    }

    /** Si a un bloque le falta algo por ese lado: entonces hay que dibujar la cara de su vecino, que ahora se ve. */
    public static boolean open(long cells, int side) {
        if (cells == WHOLE) return false;
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        int[] at = new int[3];
        for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) {
            at[axis] = (side & 1) == 1 ? 3 : 0;
            at[axis == 0 ? 1 : 0] = a;
            at[axis == 2 ? 1 : 2] = b;
            if (!has(cells, at)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- colores

    /** El metal recien aranado brilla; en el mar se apaga en minutos, se vuelve naranja y al cabo de un rato pardo. La madera al aire es clara y se va agrisando. */
    public static int bare(int kind, int age) {
        double t = age / 7.0;
        return switch (kind) {
            case WOOD -> blend(0xD9BC8C, 0x8D8371, t);
            case GLASS -> 0xE6F0F0;
            case STONE -> blend(0xCFCBC2, 0x9A948A, t);
            default -> t < 0.3 ? blend(0x9A9B98, 0x897C6D, t / 0.3) : t < 0.6 ? blend(0x897C6D, 0x8A5636, (t - 0.3) / 0.3) : blend(0x8A5636, 0x5F3B29, (t - 0.6) / 0.4);
        };
    }

    /** La pintura rozada, sin llegar al metal: a medio camino entre su color y el de debajo. */
    public static int scuffed(int own, int kind, int age) {
        return blend(own, bare(kind, age), 0.42);
    }

    /** Un color ahumado: el hollin es casi negro y algo pardo. */
    public static int smoke(int color, double soot) {
        return blend(color, 0x17130F, Math.min(0.93, soot));
    }

    public static int blend(int a, int b, double t) {
        int out = 0;
        for (int s = 0; s < 24; s += 8) out |= (int) Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return out;
    }
}
