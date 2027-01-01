package com.leorivdia.hundimiento.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Los cofres, las camas y los carteles de un pecio se dibujan aparte de los demas bloques: aqui se les apaga el color igual que al resto. */
public record WornBuffers(MultiBufferSource source, int tint) implements MultiBufferSource {
    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return new Worn(source.getBuffer(type), tint >> 16 & 255, tint >> 8 & 255, tint & 255);
    }

    private record Worn(VertexConsumer out, int r, int g, int b) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            out.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            out.setColor(red * r / 255, green * g / 255, blue * b / 255, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(x, y, z);
            return this;
        }
    }
}
