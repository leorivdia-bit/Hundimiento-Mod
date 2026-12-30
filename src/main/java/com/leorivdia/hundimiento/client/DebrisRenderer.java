package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Wear;
import com.leorivdia.hundimiento.wreck.Debris;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** Dibuja los trozos arrancados con los mismos modelos de bloque del juego. */
final class DebrisRenderer extends EntityRenderer<Debris> {
    private final BlockRenderDispatcher blocks;

    DebrisRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
        shadowRadius = 0.4f;
    }

    @Override
    public void render(Debris debris, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        if (debris.pieces().isEmpty()) return;
        float cx = 0, cy = 0, cz = 0;
        for (Debris.Piece p : debris.pieces()) {
            cx += p.offset().getX();
            cy += p.offset().getY();
            cz += p.offset().getZ();
        }
        int n = debris.pieces().size();
        stack.pushPose();
        stack.translate(0, 0.5, 0);
        stack.mulPose(new Quaternionf(debris.shownBefore).slerp(debris.shown, partial));
        stack.translate(-cx / n - 0.5f, -cy / n - 0.5f, -cz / n - 0.5f);
        if (!(debris.drawing instanceof Torn)) debris.drawing = tear(debris);
        Torn torn = (Torn) debris.drawing;
        boolean near = entityRenderDispatcher.distanceToSqr(debris) < 44 * 44;
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (int i = 0; i < n; i++) {
            Debris.Piece p = debris.pieces().get(i);
            if (p.state().getRenderShape() == RenderShape.INVISIBLE) continue;
            stack.pushPose();
            stack.translate(p.offset().getX(), p.offset().getY(), p.offset().getZ());
            // De lejos no se distingue, y con muchos trozos a la vez costaria.
            List<Warp.Shard> shards = !near || i >= torn.pieces.size() ? null : torn.pieces.get(i);
            if (shards != null) {
                for (Warp.Shard s : shards) {
                    float g = Math.min(1, s.glow());
                    out.putBulkData(stack.last(), s.quad(), new float[]{g, g, g, g}, 1, 1, 1, 1, new int[]{light, light, light, light}, OverlayTexture.NO_OVERLAY, true);
                }
                stack.popPose();
                continue;
            }
            blocks.renderSingleBlock(p.state(), stack, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, (RenderType) null);
            stack.popPose();
        }
        stack.popPose();
        super.render(debris, yaw, partial, stack, buffers, light);
    }

    /** El dibujo de cada bloque del trozo, o null si se dibuja con el modelo del juego. */
    private record Torn(List<List<Warp.Shard>> pieces) {
    }

    /** Un trozo de casco no son cubos: es chapa rota, con los bordes desgarrados y doblada hacia donde fue el golpe. */
    private Torn tear(Debris debris) {
        java.util.Map<Long, BlockState> all = new java.util.HashMap<>();
        for (Debris.Piece p : debris.pieces()) all.put(p.offset().asLong(), p.state());
        // Un sitio inventado, distinto para cada trozo, para que no salgan todos iguales.
        int far = 16 * (debris.getUUID().hashCode() & 0xFFFF), way = debris.getUUID().hashCode() >>> 16 & 0x7FFF;
        Wear.Map map = (x, y, z) -> {
            BlockState state = all.get(BlockPos.asLong(x - far, y, z));
            if (state == null) return Wear.NOTHING;
            double luck = Strain.hash(x, y, z);
            return Wear.pack(way % 6, 0, 0, 0, (int) (30 + 58 * luck), 0, Wounds.kind(state));
        };
        List<List<Warp.Shard>> out = new ArrayList<>();
        for (Debris.Piece p : debris.pieces()) out.add(Warp.get().shard(p.state(), p.offset().offset(far, 0, 0), map, blocks.getBlockModel(p.state()), net.minecraft.util.RandomSource.create(42)));
        return new Torn(out);
    }

    /** Un trozo pegado a una pared quedaria negro: se toma la luz mas clara de alrededor. */
    @Override
    protected int getBlockLightLevel(Debris debris, BlockPos pos) {
        return brightest(debris, pos, LightLayer.BLOCK);
    }

    @Override
    protected int getSkyLightLevel(Debris debris, BlockPos pos) {
        return brightest(debris, pos, LightLayer.SKY);
    }

    private static int brightest(Debris debris, BlockPos pos, LightLayer layer) {
        int light = debris.level().getBrightness(layer, pos);
        for (Direction d : Direction.values()) light = Math.max(light, debris.level().getBrightness(layer, pos.relative(d)) - 1);
        return light;
    }

    @Override
    public ResourceLocation getTextureLocation(Debris debris) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
