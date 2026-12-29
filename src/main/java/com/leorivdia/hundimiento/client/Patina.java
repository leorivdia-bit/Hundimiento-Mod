package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.net.PatinaPayload;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El color de los pecios. Cada material envejece como en el fondo del mar: la pintura se apaga y le salen manchas de oxido, que crecen pixel a pixel
 * hasta cubrirla; el rojo de la obra viva, que lleva veneno contra los bichos, aguanta mucho mas; la madera se oscurece y se llena de limo; el cobre se
 * pone verde, el oro no cambia, y en todo lo que mira hacia arriba se va posando el lodo. Cada bloque empieza a su hora, para que no se note el cambio.
 */
public final class Patina {
    /** Pasos que da un trozo desde que se hunde hasta el final. */
    private static final int STEPS = 96, STAGES = 16;

    private static final class Wreck {
        final long plot;
        float age, pace;
        long since;
        final Direction up;
        int[] drawn = new int[0];

        Wreck(long plot, float age, float pace, Direction up, long since) {
            this.plot = plot;
            this.age = age;
            this.pace = pace;
            this.up = up;
            this.since = since;
        }

        float now(long time) {
            return Math.max(0, Math.min(1, age + pace * (time - since)));
        }
    }

    /** Como envejece un material: que manchas le salen, de que color, a que ritmo y como queda el color de debajo. */
    private record Coat(boolean rust, int tint, float rate, float most, int fade) {
    }

    private static final Coat NONE = new Coat(false, 0, 0, 0, 0xFFFFFF), PAINT = new Coat(true, 0xFFFFFF, 1, 0.86f, 0xB4AAA0), RED = new Coat(true, 0xF0E0D8, 0.55f, 0.5f, 0xB09C94),
            WHITE = new Coat(true, 0xFFF4E8, 0.7f, 0.5f, 0xBEB6A4), WOOD = new Coat(false, 0x6A6348, 0.9f, 0.9f, 0x7C7260), COPPER = new Coat(false, 0x7FCBAA, 1.1f, 1, 0xA8B8A8),
            GLASS = new Coat(false, 0x8E9482, 0.5f, 0.5f, 0xFFFFFF), CLOTH = new Coat(false, 0x77705C, 1, 0.8f, 0x807868), SILT = new Coat(false, 0xB9AC88, 1.2f, 0.85f, 0xFFFFFF);

    private static final Map<UUID, Wreck> WRECKS = new HashMap<>();
    private static final Map<UUID, PatinaPayload> WAITING = new HashMap<>();
    private static final Map<Block, Coat> COATS = new ConcurrentHashMap<>();
    private static volatile Wreck[] all = {};
    private static volatile long time;
    private static TextureAtlasSprite[][] rust, slime;
    private static Object atlas;
    private static int cursor;

    private Patina() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    // ---------------------------------------------------------------- que barcos y cuanto

    static void receive(PatinaPayload p) {
        WAITING.put(p.ship(), p);
        tick();
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        time = mc.level.getGameTime();
        for (var it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            PatinaPayload p = it.next().getValue();
            ClientShip ship = ClientShips.byId(p.ship());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            it.remove();
            BlockPos center = body.getPlot().getCenterBlock();
            Wreck old = WRECKS.get(p.ship()), fresh = new Wreck(key(center.getX(), center.getZ()), p.age(), p.pace(), Direction.from3DDataValue(p.up()), time);
            if (old != null && old.up == fresh.up) fresh.drawn = old.drawn;
            WRECKS.put(p.ship(), fresh);
            all = WRECKS.values().toArray(new Wreck[0]);
        }
        if (all.length == 0) return;
        // Un trozo cada vez, y cada uno a su hora.
        int budget = 2;
        for (var e : WRECKS.entrySet()) {
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            Wreck w = e.getValue();
            BoundingBox3ic box = body.getPlot().getBoundingBox();
            int x0 = box.minX() >> 4, y0 = box.minY() >> 4, z0 = box.minZ() >> 4, nx = (box.maxX() >> 4) - x0 + 1, ny = (box.maxY() >> 4) - y0 + 1, nz = (box.maxZ() >> 4) - z0 + 1, n = nx * ny * nz;
            if (w.drawn.length != n) w.drawn = new int[n];
            float age = w.now(time);
            for (int k = 0; k < Math.min(n, 40) && budget > 0; k++) {
                int i = Math.floorMod(cursor++, n), step = age <= 0 ? 0 : (int) (age * STEPS + (hash(i, n, 7) & 255) / 256f);
                if (w.drawn[i] == step) continue;
                w.drawn[i] = step;
                budget--;
                mc.levelRenderer.setSectionDirty(x0 + i % nx, y0 + i / nx % ny, z0 + i / nx / ny);
            }
        }
    }

    static void clear() {
        WRECKS.clear();
        WAITING.clear();
        all = new Wreck[0];
    }

    // ---------------------------------------------------------------- como se ve un bloque

    /** El aspecto de un bloque de un pecio. Uno por hilo. */
    static final class Look {
        private float age;
        private Coat coat;
        private Direction up;
        private int x, y, z;
        private float late;

        /** Devuelve false si ese bloque no cambia de aspecto. */
        boolean start(BlockState state, BlockPos pos) {
            Wreck[] list = all;
            if (list.length == 0) return false;
            long key = key(pos.getX(), pos.getZ());
            for (Wreck w : list) {
                if (w.plot != key) continue;
                age = w.now(time);
                if (age <= 0) return false;
                coat = COATS.computeIfAbsent(state.getBlock(), b -> classify(b, state, pos));
                if (coat == NONE) return false;
                up = w.up;
                x = pos.getX();
                y = pos.getY();
                z = pos.getZ();
                // Unas zonas empiezan antes que otras, sin saltos entre bloques vecinos.
                late = 0.36f * blot(pos, 7, 5) + 0.3f * blot(pos.offset(91, 37, 53), 3.3f, 4.1f);
                return true;
            }
            return false;
        }

        /** Por lo que se multiplica el color de debajo: la pintura se apaga. */
        int fade() {
            float t = Math.max(0, Math.min(1, age * 1.3f - late));
            int out = 0;
            for (int s = 0; s < 24; s += 8) out |= Math.round(255 + ((coat.fade >> s & 255) - 255) * t) << s;
            return out;
        }

        /** Las manchas que le tocan a esa cara, o null si todavia ninguna. */
        TextureAtlasSprite sprite(Direction face) {
            Coat c = face == up && coat != GLASS ? SILT : coat;
            float cover = Math.min(c.most, (age * 1.6f - late) * c.rate);
            int stage = (int) (cover * STAGES) - 1;
            if (stage < 0 || !sprites()) return null;
            TextureAtlasSprite[][] set = c.rust ? rust : slime;
            return set[tile(face)][Math.min(STAGES - 1, stage)];
        }

        /** Que trozo del dibujo le toca: abarca cuatro por cuatro bloques, para que las manchas pasen de uno a otro. */
        private int tile(Direction face) {
            int u = switch (face) {
                case NORTH -> -x;
                case SOUTH, UP, DOWN -> x;
                case WEST -> z;
                case EAST -> -z;
            }, v = switch (face) {
                case UP -> z;
                case DOWN -> -z;
                default -> -y;
            };
            return (v & 3) * 4 + (u & 3);
        }

        int tint(Direction face) {
            return face == up && coat != GLASS ? SILT.tint : coat.tint;
        }
    }

    private static boolean sprites() {
        TextureAtlas blocks = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        if (atlas == blocks && rust != null && rust[0][0] == blocks.getSprite(Hundimiento.id("block/patina/oxido0_00"))) return true;
        synchronized (Patina.class) {
            TextureAtlasSprite[][] r = load(blocks, "oxido", 16), s = load(blocks, "limo", 16);
            slime = s;
            rust = r;
            atlas = blocks;
        }
        return true;
    }

    private static TextureAtlasSprite[][] load(TextureAtlas blocks, String name, int variants) {
        TextureAtlasSprite[][] out = new TextureAtlasSprite[variants][STAGES];
        for (int v = 0; v < variants; v++) for (int k = 0; k < STAGES; k++) out[v][k] = blocks.getSprite(Hundimiento.id("block/patina/" + name + v + String.format("_%02d", k)));
        return out;
    }

    /** De que haria las veces ese bloque en un barco de verdad: la lana y el hormigon de un casco son chapa pintada. */
    private static Coat classify(Block block, BlockState state, BlockPos pos) {
        if (state.isAir() || !state.getFluidState().isEmpty() && state.liquid()) return NONE;
        SoundType sound = state.getSoundType();
        String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (Toughness.isSoil(state) || name.contains("coral") || name.contains("kelp") || name.contains("seagrass") || name.contains("sediment") || sound == SoundType.GRASS || sound == SoundType.WET_GRASS) return NONE;
        if (name.contains("gold") || name.contains("brass") || name.contains("rose_quartz")) return NONE;
        if (block instanceof WeatheringCopper || name.contains("copper") || sound == SoundType.COPPER) return COPPER;
        if (sound == SoundType.GLASS) return GLASS;
        if (name.contains("carpet") || state.is(BlockTags.BEDS) || state.is(BlockTags.BANNERS)) return CLOTH;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.NETHER_WOOD) return WOOD;
        MapColor color = block.defaultMapColor();
        int c = color.col, r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        if (r > 1.6 * g && r > 1.6 * b) return RED;
        if (Math.min(r, Math.min(g, b)) > 150) return WHITE;
        return PAINT;
    }

    private static float blot(BlockPos p, float wide, float tall) {
        float x = p.getX() / wide, y = p.getY() / tall, z = p.getZ() / wide;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        float fx = x - ix, fy = y - iy, fz = z - iz, out = 0;
        for (int c = 0; c < 8; c++) {
            int i = c & 1, j = c >> 1 & 1, k = c >> 2;
            out += (hash(ix + i, iy + j, iz + k) >>> 8 & 255) / 255f * (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fy : fy) * (k == 0 ? 1 - fz : fz);
        }
        return out;
    }

    private static int hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h = (h ^ h >>> 15) * 0x5bd1e995;
        return h ^ h >>> 13;
    }
}
