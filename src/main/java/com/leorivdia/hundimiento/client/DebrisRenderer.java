package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.wreck.Debris;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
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
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;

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
        for (Debris.Piece p : debris.pieces()) {
            if (p.state().getRenderShape() == RenderShape.INVISIBLE) continue;
            stack.pushPose();
            stack.translate(p.offset().getX(), p.offset().getY(), p.offset().getZ());
            blocks.renderSingleBlock(p.state(), stack, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, (RenderType) null);
            stack.popPose();
        }
        stack.popPose();
        super.render(debris, yaw, partial, stack, buffers, light);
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
