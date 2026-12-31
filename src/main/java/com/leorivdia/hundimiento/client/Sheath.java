package com.leorivdia.hundimiento.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La chapa de verdad: donde un casco se ha roto o doblado, en vez de sus cubos se dibuja la lamina que ha salido del calculo, con su espesor, sus cuadernas y sus bordes rotos. Va
 * dentro de los mismos trozos de mundo que los bloques, asi que le llegan la luz, las sombras y los shaders como a cualquier otro.
 */
public final class Sheath {
    /** Una cara: cuatro esquinas contadas desde el bloque al que pertenece, su sitio en el dibujo, su color y hacia donde mira. */
    public record Face(float[] at, float[] map, TextureAtlasSprite art, int color, float nx, float ny, float nz) {
    }

    private record Shape(Long2ObjectOpenHashMap<Face[]> blocks) {
    }

    private static final Map<Long, Shape> KNOWN = new HashMap<>();
    /** Lo leen los hilos que preparan los trozos: se cambia entero. */
    private static volatile Map<Long, Shape> all = Map.of();

    private Sheath() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    /** Lo que se dibuja en vez de ese bloque, o null si sigue siendo un cubo. */
    public static Face[] at(BlockPos pos) {
        Map<Long, Shape> now = all;
        if (now.isEmpty()) return null;
        Shape s = now.get(key(pos.getX(), pos.getZ()));
        return s == null ? null : s.blocks.get(pos.asLong());
    }

    /** Cambia la chapa de un barco. Las posiciones, en su parcela. */
    static void put(BlockPos center, Map<BlockPos, List<Face>> blocks) {
        long key = key(center.getX(), center.getZ());
        Long2ObjectOpenHashMap<Face[]> fresh = new Long2ObjectOpenHashMap<>();
        blocks.forEach((p, list) -> fresh.put(p.asLong(), list.toArray(new Face[0])));
        LongOpenHashSet dirty = new LongOpenHashSet();
        Shape old = KNOWN.put(key, new Shape(fresh));
        if (old != null) old.blocks.keySet().forEach((long p) -> dirty.add(SectionPos.blockToSection(p)));
        fresh.keySet().forEach((long p) -> dirty.add(SectionPos.blockToSection(p)));
        all = Map.copyOf(KNOWN);
        dirty.forEach((long s) -> Minecraft.getInstance().levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s)));
    }

    static void clear() {
        KNOWN.clear();
        all = Map.of();
    }

    public static void draw(Face[] faces, BlockAndTintGetter level, BlockPos pos, PoseStack.Pose pose, VertexConsumer out) {
        int[] light = new int[6];
        int best = 0;
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            next.setWithOffset(pos, d);
            boolean shut = level.getBlockState(next).isSolidRender(level, next);
            light[d.get3DDataValue()] = shut ? -1 : LevelRenderer.getLightColor(level, next);
            if (!shut) best = brighter(best, light[d.get3DDataValue()]);
        }
        for (Face f : faces) {
            Direction d = Direction.getNearest(f.nx, f.ny, f.nz);
            int l = light[d.get3DDataValue()] < 0 ? best : light[d.get3DDataValue()];
            float shade = level.getShade(d, true);
            int r = (int) (shade * (f.color >> 16 & 255)), g = (int) (shade * (f.color >> 8 & 255)), b = (int) (shade * (f.color & 255));
            for (int c = 0; c < 4; c++) out.addVertex(pose, f.at[3 * c], f.at[3 * c + 1], f.at[3 * c + 2]).setColor(r, g, b, 255).setUv(f.art.getU(f.map[2 * c]), f.art.getV(f.map[2 * c + 1])).setLight(l).setNormal(pose, f.nx, f.ny, f.nz);
        }
    }

    private static int brighter(int a, int b) {
        return Math.max(a >> 16, b >> 16) << 16 | Math.max(a & 0xFFFF, b & 0xFFFF);
    }
}
