package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.plate.Hulls;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Refit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Los bloques de la pestana, uno a uno y puestos como los pondria un jugador; y un barco hecho a mano, antes y despues de la remachadora. */
final class PruebaBloques {
    private static final int Y = 120, LZ = 46;
    private static final BlockPos SHIP = new BlockPos(100, Y + 6, 0);
    private static volatile Vector3d eye, look;
    private static volatile Prueba.Hull hull;

    private PruebaBloques() {
    }

    static BlockState of(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(Hundimiento.MOD_ID, id)).defaultBlockState();
    }

    /** Medio ancho del casco, como lo haria alguien a ojo: proa afilada, popa redonda y fondo curvo. */
    private static int half(int y, int z) {
        double bow = (LZ - 1 - z + 0.35 * y) / 17.0, stern = (z + 1 + 0.9 * y) / 13.0;
        double plan = Math.min(1, bow < 1 ? 1 - Math.pow(1 - Math.max(0, bow), 1.8) : 1) * Math.min(1, stern < 1 ? Math.sqrt(1 - Math.pow(1 - Math.max(0, stern), 2)) : 1);
        double deep = y >= 4 ? 1 : Math.sqrt(1 - Math.pow((4 - y) / 4.6, 2));
        return (int) Math.floor(6.5 * plan * deep + 0.3);
    }

    static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 7), w = half(y, z);
        boolean keel = z >= LZ - 1 + (y - 6) / 3 || z < (4 - y);
        if (y < 9) {
            if (off > w || keel) return null;
            boolean rim = y == 0 || off == w || off > half(y, Math.max(0, z - 1)) || off > half(y, Math.min(LZ - 1, z + 1)) || off > half(y - 1, z) || z + 1 >= LZ - 1 + (y - 6) / 3 || z - 1 < (4 - y) || z == 0 || z == LZ - 1;
            if (rim) return y == 5 && z % 4 == 1 && z > 8 && z < 38 && off == w ? of("plancha_conformada_portillo_black") : of(y < 3 ? "plancha_conformada_red" : y == 7 ? "plancha_conformada_filete" : y == 8 ? "plancha_conformada_white" : "plancha_conformada_black");
            return y == 8 ? of("cubierta_teca") : null;
        }
        if (y == 9 && off == half(8, z) && !keel && off > 0) return of("barandilla_blanca");
        if (z > 14 && z < 30 && off <= 3) {
            if (y < 11) return off == 3 || z == 15 || z == 29 ? of(y == 10 && z % 2 == 0 && off == 3 ? "plancha_ventana_white" : "plancha_remachada_white") : null;
            return y == 11 ? of("cubierta_pino") : null;
        }
        if (off == 0 && z == 22 && y > 11 && y < 18) return of(y > 15 ? "chimenea_negra" : "chimenea_ocre");
        if (off == 0 && z == 36 && y >= 9 && y < 24) return of(y < 18 ? "palo_ocre" : "palo_ocre_fino");
        return null;
    }

    private static void view(double ex, double ey, double ez, double lx, double ly, double lz) {
        eye = new Vector3d(ex, ey, ez);
        look = new Vector3d(lx, ly, lz);
    }

    private static void floor(ServerLevel level, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) level.setBlock(new BlockPos(x, Y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Todas las caras que dibuja el juego en el barco, con su color y su luz, para mirarlas despues una a una. */
    private static void faces(Minecraft mc) {
        java.io.File to = new java.io.File(mc.gameDirectory, "screenshots/caras.txt");
        try (java.io.PrintWriter out = new java.io.PrintWriter(to, java.nio.charset.StandardCharsets.UTF_8)) {
            net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(1);
            for (int x = -1; x < 16; x++) for (int y = -1; y < 12; y++) for (int z = -1; z <= LZ; z++) {
                BlockPos p = SHIP.offset(x, y, z);
                BlockState s = mc.level.getBlockState(p);
                if (!(s.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock)) continue;
                net.minecraft.client.resources.model.BakedModel m = mc.getBlockRenderer().getBlockModel(s);
                net.neoforged.neoforge.client.model.data.ModelData data = m.getModelData(mc.level, p, s, net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
                out.println("B " + x + " " + y + " " + z + " " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() + " " + s.getValues().values() + " luz " + Integer.toHexString(net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level, p)) + " lleno " + s.isCollisionShapeFullBlock(mc.level, p));
                for (int d = -1; d < 6; d++) {
                    net.minecraft.core.Direction side = d < 0 ? null : net.minecraft.core.Direction.from3DDataValue(d);
                    if (side != null && !Block.shouldRenderFace(s, mc.level, p, side, p.relative(side))) continue;
                    for (net.minecraft.client.renderer.block.model.BakedQuad q : m.getQuads(s, side, random, data, net.minecraft.client.renderer.RenderType.solid())) {
                        int[] v = q.getVertices();
                        int w = v.length / 4;
                        StringBuilder b = new StringBuilder("Q " + q.getDirection().get3DDataValue() + " " + d + " " + q.getSprite().contents().name().getPath());
                        for (int k = 0; k < 4; k++) b.append(String.format(java.util.Locale.ROOT, " %.4f %.4f %.4f %08x %x", x + Float.intBitsToFloat(v[k * w]), y + Float.intBitsToFloat(v[k * w + 1]), z + Float.intBitsToFloat(v[k * w + 2]), v[k * w + 3], v[k * w + 6]));
                        out.println(b);
                    }
                }
            }
        } catch (java.io.IOException e) {
            Hundimiento.LOG.warn("No se pueden guardar las caras", e);
        }
    }

    /** Bloque a bloque, de abajo arriba, como lo pondria un jugador: cada chapa curva las de al lado segun se pone. */
    private static void build(ServerLevel level, int from, int to) {
        long t = System.nanoTime(), worst = 0;
        int n = 0;
        for (int y = from; y < to; y++) for (int z = 0; z < LZ; z++) for (int x = 0; x < 15; x++) {
            BlockState s = shape(x, y, z);
            if (s == null) continue;
            BlockPos p = SHIP.offset(x, y, z);
            if (s.getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate) s = com.leorivdia.hundimiento.plate.ShapedPlate.fair(s, net.minecraft.core.Direction.SOUTH);
            boolean plate = s.getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate;
            long one = System.nanoTime();
            if (plate && y > 4 && y < 8 && !level.players().isEmpty()) {
                // Como lo hace un jugador: con el bloque en la mano y un clic en la cara de arriba del de debajo.
                var player = level.players().getFirst();
                var stack = new net.minecraft.world.item.ItemStack(s.getBlock());
                var hit = new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), net.minecraft.core.Direction.UP, level.getBlockState(p.below()).isAir() ? p : p.below(), false);
                var done = ((net.minecraft.world.item.BlockItem) stack.getItem()).place(new net.minecraft.world.item.context.BlockPlaceContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, hit) {
                });
                if (!done.consumesAction() || !level.getBlockState(p).is(s.getBlock())) Hundimiento.LOG.error("[prueba] FALLO: a mano no se pone {} en {} {} {}: {}", s.getBlock(), x, y, z, done);
                worst = Math.max(worst, System.nanoTime() - one);
                n++;
                continue;
            }
            level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (!plate) continue;
            Refit.live(level, p);
            worst = Math.max(worst, System.nanoTime() - one);
            n++;
        }
        Hundimiento.LOG.info("[prueba] {} chapas puestas de una en una en {} ms, la peor {} ms", n, (System.nanoTime() - t) / 1_000_000, worst / 1_000_000);
    }

    static boolean tick(Minecraft mc, int tick) {
        double sx = SHIP.getX(), sy = SHIP.getY();
        if (tick == 20) server(level -> {
            level.setDayTime(4000);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            floor(level, -2, 30, -2, 30);
            int k = 0;
            for (String id : Hulls.TAB) {
                BlockPos p = new BlockPos(2 * (k % 11), Y, 3 * (k / 11));
                level.setBlock(p, of(id), Block.UPDATE_ALL);
                if (of(id).isAir()) Hundimiento.LOG.error("[prueba] no existe {}", id);
                k++;
            }
            // Montoncitos como los de quien prueba: tres en ele, una pila, dos por dos y una fila.
            floor(level, 40, 66, -2, 14);
            String[] kinds = {"plancha_remachada_white", "plancha_remachada_black", "plancha_portillo_white", "amurada_blanca", "barandilla_blanca", "pluma_blanca"};
            for (int i = 0; i < kinds.length; i++) {
                BlockState s = of(kinds[i]);
                int x = 41 + 4 * i;
                for (int[] q : new int[][]{{0, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 1, 0}, {0, 0, 5}, {1, 0, 5}, {0, 0, 6}, {1, 0, 6}, {0, 0, 9}, {1, 0, 9}, {2, 0, 9}}) level.setBlock(new BlockPos(x + q[0], Y + q[1], q[2]), s, Block.UPDATE_ALL);
            }
            view(10, Y + 15, 29, 10, Y, 8);
        });
        if (eye == null) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 160) {
            shot(mc, "b0-todos");
            view(4, Y + 4, 8, 4, Y, 2);
        }
        if (tick == 200) {
            shot(mc, "b1-cerca-casco");
            view(15, Y + 4, 8, 15, Y, 2);
        }
        if (tick == 240) {
            shot(mc, "b2-cerca-casco");
            view(4, Y + 5, 20, 4, Y, 12);
        }
        if (tick == 280) {
            shot(mc, "b3-cerca-bordas");
            view(15, Y + 5, 20, 15, Y, 12);
        }
        if (tick == 320) {
            shot(mc, "b4-cerca-bordas");
            view(52, Y + 9, 18, 52, Y, 4);
        }
        if (tick == 360) {
            shot(mc, "b5-montones");
            view(45, Y + 3, 5, 43, Y + 0.5, 0);
        }
        if (tick == 400) {
            shot(mc, "b6-monton-cerca");
            view(sx + 30, sy + 10, 62, sx + 7, sy + 5, 30);
        }
        if (tick == 420) server(level -> build(level, 0, 4));
        if (tick == 460) {
            shot(mc, "c0-proa-cubos");
            view(sx + 30, sy + 8, -14, sx + 7, sy + 5, 12);
        }
        if (tick == 500) {
            shot(mc, "c1-popa-cubos");
            server(level -> {
                build(level, 4, 26);
            });
        }
        if (tick == 560) {
            shot(mc, "c2-popa-alisada");
            view(sx + 30, sy + 10, 62, sx + 7, sy + 5, 30);
        }
        if (tick == 600) {
            shot(mc, "c3-proa-alisada");
            view(sx + 19, sy + 3, 52, sx + 8, sy + 3, 40);
        }
        if (tick == 640) {
            shot(mc, "c4-proa-cerca");
            view(sx + 7, sy + 13, 44, sx + 7, sy + 9, 30);
        }
        if (tick == 680) {
            shot(mc, "c5-cubierta");
            view(sx + 7, sy + 5, 14, sx + 8, sy + 4, 36);
        }
        if (tick == 720) {
            shot(mc, "c6-por-dentro");
            faces(mc);
            view(sx + 20, sy + 7, 24, sx + 13, sy + 5, 20);
        }
        if (tick == 760) {
            shot(mc, "c7-costado");
            server(level -> {
                for (int z = 24; z < 27; z++) for (int y = 3; y < 5; y++) level.setBlock(SHIP.offset(7 + half(y, z), y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(SHIP.offset(7 + half(5, 40), 5, 40), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            view(sx + 24, sy + 5, 34, sx + 13, sy + 4, 30);
        }
        if (tick == 810) {
            shot(mc, "c8-huecos");
            server(level -> {
                int n = Refit.settle(level, SHIP.offset(7, 0, 20));
                Hundimiento.LOG.info("[prueba] repasadas: {}", n);
            });
            view(sx + 30, sy + 10, 62, sx + 7, sy + 5, 30);
        }
        if (tick == 870) shot(mc, "c9-de-vuelta");
        return tick > 880;
    }
}
