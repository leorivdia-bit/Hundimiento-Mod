package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que hace el agua dentro de un barco, visto de cerca: goteras bajo las salas inundadas, muebles sueltos que se mecen a flote, aceite en la de las
 * maquinas, remolinos sobre los huecos por los que se va y la raya sucia que deja en las paredes al bajar. Es solo dibujo: no cambia ningun bloque.
 */
final class Aboard {
    private static final double[] PLANE = new double[4];

    private final ClientShip ship;
    /** Salas con maquinas: el agua se les llena de aceite. */
    private boolean[] oily = new boolean[0];
    private HullLayout known;

    Aboard(ClientShip ship) {
        this.ship = ship;
    }

    boolean oily(int room) {
        return room < oily.length && oily[room];
    }

    void tick(ClientLevel level, ClientSubLevel body, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        if (l.roomCount == 0) return;
        if (known != l) adopt(level, l);
        long now = level.getGameTime();
        if (now % 10 == 0) tides(l);
        var box = body.boundingBox();
        double dx = Math.max(0, Math.max(box.minX() - ear.x, ear.x - box.maxX())), dy = Math.max(0, Math.max(box.minY() - ear.y, ear.y - box.maxY())), dz = Math.max(0, Math.max(box.minZ() - ear.z, ear.z - box.maxZ()));
        if (dx * dx + dy * dy + dz * dz > 40 * 40 || !ship.watched || !Config.PARTICULAS.get()) {
            adrift.clear();
            return;
        }
        leaks(level, pose, ear);
        whirl(level, pose, ear);
        drift(level, pose, ear);
    }

    private void adopt(ClientLevel level, HullLayout l) {
        known = l;
        oily = new boolean[l.roomCount + 1];
        adrift.clear();
        // Una sala tiene aceite si hay maquinas en ella. Se miran todas y siempre salen las mismas: si se buscaran al azar, el aceite apareceria y desapareceria.
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int cx = l.ox >> 4; cx <= l.ox + l.nx >> 4; cx++) for (int cz = l.oz >> 4; cz <= l.oz + l.nz >> 4; cz++) {
            var chunk = level.getChunkSource().getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            if (!(chunk instanceof net.minecraft.world.level.chunk.LevelChunk full)) continue;
            for (BlockPos p : full.getBlockEntities().keySet()) {
                if (!machine(full.getBlockState(p))) continue;
                for (Direction d : Direction.values()) {
                    int r = l.roomAtBlock(p.getX() + d.getStepX(), p.getY() + d.getStepY(), p.getZ() + d.getStepZ());
                    if (r > 0 && r < oily.length) oily[r] = true;
                }
            }
        }
        retide(l);
    }

    private static boolean machine(BlockState state) {
        if (state.isAir()) return false;
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return name.contains("furnace") || name.contains("smoker") || name.contains("burner") || name.contains("engine") || name.contains("boiler") || name.contains("fluid_tank") || name.contains("gearbox") || name.contains("cogwheel");
    }

    /** Una celda al azar de una sala. */
    private static boolean cell(HullLayout l, int r, RandomSource random, BlockPos.MutableBlockPos out) {
        int bricks = l.brickStart[r + 1] - l.brickStart[r];
        if (bricks <= 0) return false;
        int b = l.brickStart[r] + random.nextInt(bricks);
        out.set(l.ox + (int) (l.bx[b] + random.nextGaussian() * Math.sqrt(l.cxx[b])), l.oy + (int) (l.by[b] + random.nextGaussian() * Math.sqrt(l.cyy[b])), l.oz + (int) (l.bz[b] + random.nextGaussian() * Math.sqrt(l.czz[b])));
        return l.roomAtBlock(out.getX(), out.getY(), out.getZ()) == r;
    }

    // ---------------------------------------------------------------- goteras

    /** Bajo una cubierta con agua encima, el techo gotea antes de que entre nada. */
    private void leaks(ClientLevel level, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        RandomSource random = level.random;
        if (ship.up.y < 0.5) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Vector3d p = new Vector3d();
        for (int k = 0; k < 10; k++) {
            int r = 1 + random.nextInt(l.roomCount);
            if (ship.sim.water[r] > 0.7 * l.roomCells[r] || !cell(l, r, random, at)) continue;
            int n = 0;
            while (n++ < 12 && l.roomAtBlock(at.getX(), at.getY(), at.getZ()) == r) at.move(0, 1, 0);
            int over = 0;
            BlockPos ceiling = at.immutable();
            for (int up = 1; up <= 2 && over == 0; up++) over = l.roomAtBlock(at.getX(), at.getY() + up, at.getZ());
            if (over == 0 || over == r || ship.sim.water[over] < 0.5) continue;
            double x = ceiling.getX() + random.nextDouble(), z = ceiling.getZ() + random.nextDouble();
            pose.transformPosition(p.set(x, ceiling.getY() - 0.06, z));
            // Solo si de verdad tiene agua justo encima.
            if (ship.sim.level[over] < p.y + 1.1 || p.distanceSquared(ear.x, ear.y, ear.z) > 20 * 20) continue;
            level.addParticle(ParticleTypes.FALLING_WATER, p.x, p.y, p.z, 0, 0, 0);
            if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.DRIPPING_WATER, p.x + 0.2, p.y, p.z, 0, 0, 0);
            if (random.nextInt(5) == 0) level.playLocalSound(p.x, p.y - 1.5, p.z, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.BLOCKS, (float) (0.5 * Config.VOLUMEN.get()), 0.8f + 0.4f * random.nextFloat(), false);
        }
    }

    // ---------------------------------------------------------------- remolinos

    /** Donde el agua se va por un hueco del suelo da vueltas, mas deprisa cuanto mas cerca. */
    private void whirl(ClientLevel level, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        long now = level.getGameTime();
        Vector3d p = new Vector3d(), n = new Vector3d();
        int budget = 24;
        for (WaterPayload.Jet jet : ship.jets) {
            if (budget <= 0) return;
            if (jet.crack() || jet.flow() < 0.8f || jet.from() == 0 || jet.from() > l.roomCount) continue;
            pose.orientation().transform(n.set(jet.axis() == 0 ? jet.dir() : 0, jet.axis() == 1 ? jet.dir() : 0, jet.axis() == 2 ? jet.dir() : 0));
            if (Math.abs(n.y) < 0.6) continue;
            pose.transformPosition(p.set(l.ox + jet.x(), l.oy + jet.y(), l.oz + jet.z()));
            double top = ship.sim.level[jet.from()], over = top - p.y;
            if (over < 0.25 || over > 3.5 || ship.sim.water[jet.from()] >= 0.99 * l.roomCells[jet.from()] || p.distanceSquared(ear.x, ear.y, ear.z) > 24 * 24) continue;
            for (int k = 0; k < 3; k++, budget--) {
                double part = level.random.nextDouble(), reach = 0.25 + 1.5 * part, turn = now * 0.22 / (0.35 + part) + k * 2.09 + 5 * part;
                level.addParticle(k == 0 ? ParticleTypes.BUBBLE_POP : ParticleTypes.SPLASH, p.x + Math.cos(turn) * reach, top + 0.02 - 0.18 * (1 - part), p.z + Math.sin(turn) * reach, -Math.sin(turn) * 0.05, 0, Math.cos(turn) * 0.05);
            }
        }
    }

    // ---------------------------------------------------------------- muebles a flote

    private static final int MOST = 48;
    private final List<Loose> adrift = new ArrayList<>();

    /** Algo que flota dentro. La posicion va en la parcela, para que se mueva con el barco. */
    private static final class Loose {
        final BlockState state;
        final float length, thick, width, turn, spin;
        final double phase;
        double x, y, z, vx, vz;
        int room, age, dry;

        Loose(BlockState state, float length, float thick, float width, RandomSource random) {
            this.state = state;
            this.length = length;
            this.thick = thick;
            this.width = width;
            turn = random.nextFloat() * 6.28f;
            spin = (random.nextFloat() - 0.5f) * 0.006f;
            phase = random.nextDouble() * 6.28;
        }
    }

    private double surface(int room, double x, double y, double z) {
        HullLayout l = ship.layout;
        double s = ship.running.surfaceAt(room, x - l.ox, y - l.oy, z - l.oz);
        if (Double.isNaN(s)) return ship.sim.water[room] > 0.5 ? ship.sim.surfaceOver(room, x - l.ox, y - l.oy, z - l.oz) : Double.NaN;
        return s < -1e8 ? Double.NaN : s;
    }

    private void drift(ClientLevel level, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        RandomSource random = level.random;
        Vector3d p = new Vector3d();
        if (adrift.size() < MOST && level.getGameTime() % 2 == 0) {
            int r = 1 + random.nextInt(l.roomCount);
            double fill = ship.sim.water[r] / Math.max(1, l.roomCells[r]);
            if (fill > 0.06 && fill < 0.97 && l.roomCells[r] >= 20 && ship.sim.water[r] > 4) spawn(level, pose, ear, r, random);
        }
        for (var it = adrift.iterator(); it.hasNext(); ) {
            Loose q = it.next();
            q.age++;
            double s = surface(q.room, q.x, q.y, q.z);
            // Cuando se va el agua, se quedan un rato en el suelo.
            if (Double.isNaN(s)) {
                if (++q.dry > 400) it.remove();
                continue;
            }
            pose.transformPosition(p.set(q.x, q.y, q.z));
            Vec3 push = Vec3.ZERO;
            Vector3d flow = ship.running.flowAt(q.room, q.x - l.ox, q.y - l.oy, q.z - l.oz);
            if (flow != null) {
                pose.orientation().transform(flow);
                push = new Vec3(flow.x, 0, flow.z).scale(0.05);
            }
            q.vx += (push.x - q.vx) * 0.08 + (random.nextDouble() - 0.5) * 0.0012;
            q.vz += (push.z - q.vz) * 0.08 + (random.nextDouble() - 0.5) * 0.0012;
            double speed = Math.hypot(q.vx, q.vz);
            if (speed > 0.2) {
                q.vx *= 0.2 / speed;
                q.vz *= 0.2 / speed;
            }
            pose.transformPositionInverse(p.set(p.x + q.vx, s, p.z + q.vz));
            if (l.roomAtBlock((int) Math.floor(p.x), (int) Math.floor(p.y - 0.1), (int) Math.floor(p.z)) == q.room && l.roomAtBlock((int) Math.floor(p.x), (int) Math.floor(p.y + 0.15), (int) Math.floor(p.z)) == q.room) {
                q.x = p.x;
                q.y = p.y;
                q.z = p.z;
                q.dry = 0;
            } else {
                // Topa con la pared y vuelve.
                q.vx *= -0.6;
                q.vz *= -0.6;
                if (++q.dry > 200) it.remove();
            }
        }
    }

    private void spawn(ClientLevel level, Pose3dc pose, Vec3 ear, int r, RandomSource random) {
        HullLayout l = ship.layout;
        int here = 0;
        for (Loose q : adrift) if (q.room == r) here++;
        if (here >= Math.min(16, 2 + l.roomCells[r] / 25)) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 6; k++) {
            if (!cell(l, r, random, at)) continue;
            double x = at.getX() + 0.5, z = at.getZ() + 0.5, s = surface(r, x, at.getY() + 0.5, z);
            if (Double.isNaN(s)) return;
            Vector3d p = pose.transformPosition(new Vector3d(x, at.getY() + 0.5, z));
            if (p.distanceSquared(ear.x, ear.y, ear.z) > 32 * 32) continue;
            pose.transformPositionInverse(p.set(p.x, s, p.z));
            if (l.roomAtBlock((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)) != r) continue;
            Loose q = thing(level, l, r, random);
            if (q == null) return;
            q.x = p.x;
            q.y = p.y;
            q.z = p.z;
            q.room = r;
            adrift.add(q);
            return;
        }
    }

    /** Que flota en esa sala: segun los muebles que tenga. */
    private static @Nullable Loose thing(ClientLevel level, HullLayout l, int r, RandomSource random) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 40; k++) {
            if (!cell(l, r, random, at)) continue;
            Direction d = Direction.getRandom(random);
            for (int n = 0; n < 6 && level.getBlockState(at).isAir(); n++) at.move(d);
            BlockState s = level.getBlockState(at);
            if (s.isAir()) continue;
            String name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            if (name.contains("barrel")) return new Loose(s.getBlock().defaultBlockState(), 0.8f, 0.8f, 0.8f, random);
            if (name.contains("bookshelf")) return new Loose(Blocks.WHITE_WOOL.defaultBlockState(), 0.34f, 0.07f, 0.26f, random);
            if (s.is(BlockTags.BEDS)) return new Loose(Blocks.WHITE_WOOL.defaultBlockState(), 0.7f, 0.2f, 0.45f, random);
            if (s.is(BlockTags.WOOL_CARPETS)) return new Loose(s.getBlock().defaultBlockState(), 0.9f, 0.6f, 0.7f, random);
            if (name.contains("chest") || name.contains("crafting") || name.contains("lectern") || name.contains("loom")) return new Loose(Blocks.OAK_PLANKS.defaultBlockState(), 0.6f, 0.45f, 0.45f, random);
            if (s.is(BlockTags.WOODEN_STAIRS) || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.PLANKS)) {
                if (s.getRenderShape() != RenderShape.MODEL) continue;
                BlockState wood = s.is(BlockTags.PLANKS) ? s : Blocks.SPRUCE_PLANKS.defaultBlockState();
                return new Loose(wood, 0.6f + 0.8f * random.nextFloat(), 0.09f, 0.2f + 0.2f * random.nextFloat(), random);
            }
        }
        return null;
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || !Config.PARTICULAS.get()) return;
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = null;
        PoseStack stack = new PoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vector3d p = new Vector3d();
        for (ClientShip ship : ClientShips.all()) {
            if (ship.aboard.adrift.isEmpty() || ship.layout == null) continue;
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            Pose3dc pose = body.renderPose(partial);
            if (buffers == null) buffers = mc.renderBuffers().bufferSource();
            for (Loose q : ship.aboard.adrift) {
                pose.transformPosition(p.set(q.x, q.y, q.z));
                if (p.distanceSquared(camera.x, camera.y, camera.z) > 36 * 36) continue;
                double t = (q.age + partial) * 0.05, bob = q.dry > 0 ? 0 : 0.03 * Math.sin(t * 1.4 + q.phase);
                stack.pushPose();
                stack.translate(p.x - camera.x, p.y - camera.y + bob - q.thick * 0.12, p.z - camera.z);
                stack.mulPose(Axis.YP.rotation(q.turn + q.spin * (q.age + partial)));
                stack.mulPose(Axis.XP.rotation((float) (0.09 * Math.sin(t * 1.1 + q.phase))));
                stack.mulPose(Axis.ZP.rotation((float) (0.07 * Math.cos(t * 0.9 + q.phase * 1.7))));
                stack.scale(q.length, q.thick, q.width);
                stack.translate(-0.5, -0.5, -0.5);
                HullLayout l = ship.layout;
                int light = WaterRenderer.light(mc, body, l, q.x - l.ox, q.y - l.oy + 0.3, q.z - l.oz);
                mc.getBlockRenderer().renderSingleBlock(q.state, stack, buffers, light, OverlayTexture.NO_OVERLAY);
                stack.popPose();
            }
        }
        if (buffers == null) return;
        RenderSystem.getModelViewStack().pushMatrix().set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        buffers.endBatch();
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    // ---------------------------------------------------------------- la marca que deja el agua

    /** Hasta donde llego el agua en las salas de un barco que ya la ha soltado. Lo leen los hilos que preparan el dibujo; no cambia nunca. */
    static final class Tide {
        final long plot;
        final HullLayout layout;
        /** De cada sala, el plano de la superficie mas alta: normal y distancia, en ejes de la rejilla. null si no tiene marca. */
        final float[][] planes;

        Tide(long plot, HullLayout layout, float[][] planes) {
            this.plot = plot;
            this.layout = layout;
            this.planes = planes;
        }

        /** El plano que ensucia la cara de un bloque que da a esa celda, o null. */
        float @Nullable [] at(int x, int y, int z) {
            int r = layout.roomAtBlock(x, y, z);
            return r == 0 || r >= planes.length ? null : planes[r];
        }

        /** Lo que queda un punto por debajo de la marca; negativo si esta por encima. */
        double under(float[] plane, double x, double y, double z) {
            return plane[3] - plane[0] * (x - layout.ox) - plane[1] * (y - layout.oy) - plane[2] * (z - layout.oz);
        }
    }

    private static volatile Tide[] marked = {};
    private float[][] highest = new float[0][], shown = new float[0][];
    private double[] peak = new double[0];
    private HullLayout measured;
    private boolean stained;

    static @Nullable Tide tide(int x, int z) {
        Tide[] list = marked;
        if (list.length == 0) return null;
        long key = (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
        for (Tide t : list) if (t.plot == key) return t;
        return null;
    }

    private void tides(HullLayout l) {
        if (highest.length != l.roomCount + 1) return;
        boolean changed = false;
        for (int r = 1; r <= l.roomCount; r++) {
            double fill = ship.sim.water[r] / Math.max(1, l.roomCells[r]);
            if (fill > peak[r] + 0.01) {
                peak[r] = fill;
                ship.sim.plane(r, PLANE);
                highest[r] = new float[]{(float) PLANE[0], (float) PLANE[1], (float) PLANE[2], fill > 0.985 ? 1e6f : (float) PLANE[3]};
            } else if (highest[r] != null && shown[r] != highest[r] && fill < peak[r] - 0.1 && peak[r] > 0.06) {
                shown[r] = highest[r];
                changed = true;
                // Las paredes de esa sala hay que volver a dibujarlas.
                for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                    int x = l.ox + (int) l.bx[b], y = l.oy + (int) l.by[b], z = l.oz + (int) l.bz[b];
                    for (int s = 0; s < 8; s++) Wounds.redraw(x + ((s & 1) == 0 ? -5 : 5) >> 4, y + ((s & 2) == 0 ? -5 : 5) >> 4, z + ((s & 4) == 0 ? -5 : 5) >> 4);
                }
            }
        }
        if (changed) publish(l);
    }

    private void publish(HullLayout l) {
        List<Tide> all = new ArrayList<>();
        long key = (long) (l.ox + 8 >> 11) << 32 | l.oz + 8 >> 11 & 0xFFFFFFFFL;
        for (Tide t : marked) if (t.plot != key) all.add(t);
        stained = false;
        for (float[] p : shown) stained |= p != null;
        if (stained) all.add(new Tide(key, l, shown.clone()));
        marked = all.toArray(new Tide[0]);
    }

    /** La forma de las salas ha cambiado: las marcas pasan a las de ahora. */
    private void retide(HullLayout l) {
        float[][] high = new float[l.roomCount + 1][], seen = new float[l.roomCount + 1][];
        double[] top = new double[l.roomCount + 1];
        if (measured != null) for (int r = 1; r <= l.roomCount; r++) {
            int i = l.sample[r], layer = l.nx * l.nz, rest = i % layer;
            int old = measured.roomAtBlock(l.ox + rest % l.nx, l.oy + i / layer, l.oz + rest / l.nx);
            if (old == 0 || old >= highest.length || highest[old] == null) continue;
            high[r] = moved(highest[old], measured, l);
            if (shown[old] != null) seen[r] = shown[old] == highest[old] ? high[r] : moved(shown[old], measured, l);
            top[r] = peak[old];
        }
        measured = l;
        highest = high;
        shown = seen;
        peak = top;
        if (stained) publish(l);
    }

    private static float[] moved(float[] p, HullLayout from, HullLayout to) {
        return new float[]{p[0], p[1], p[2], p[3] + p[0] * (from.ox - to.ox) + p[1] * (from.oy - to.oy) + p[2] * (from.oz - to.oz)};
    }

    static void clear() {
        marked = new Tide[0];
    }
}
