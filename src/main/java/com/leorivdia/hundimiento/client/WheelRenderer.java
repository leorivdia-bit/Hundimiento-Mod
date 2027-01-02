package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.helm.HelmBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.data.ModelData;

/** La rueda del timon, que gira con la pala. */
final class WheelRenderer implements BlockEntityRenderer<HelmBlock.Wheel> {
    static final ModelResourceLocation WHEEL = ModelResourceLocation.standalone(Hundimiento.id("block/timon_rueda"));

    WheelRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(HelmBlock.Wheel wheel, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Bridge.State s = Bridge.at(wheel.getBlockPos());
        float turn = s == null ? 0 : Mth.lerp(partial, s.oldRudder, s.rudder) * 13;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - wheel.getBlockState().getValue(HelmBlock.FACING).toYRot()));
        // El eje de la rueda.
        pose.translate(0, 11 / 16.0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-turn));
        pose.translate(-0.5, -11 / 16.0, -0.5);
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        dispatcher.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), wheel.getBlockState(), Minecraft.getInstance().getModelManager().getModel(WHEEL), 1, 1, 1, light, overlay, ModelData.EMPTY, RenderType.cutout());
        pose.popPose();
    }
}
