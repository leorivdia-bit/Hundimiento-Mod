package com.leorivdia.hundimiento.plate;

import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/** Un bloque de casco: de que clase es, de que color va pintado y el tono exacto con el que se tine su dibujo. */
public class HullBlock extends Block {
    public final Hulls.Style style;
    public final @Nullable DyeColor dye;
    /** El color que se ve de lejos, en rojo, verde y azul. */
    public final int paint;

    /** Lo que lleva encima de la chapa. */
    public enum Mark {
        NONE, STRIPE, PORT
    }

    public final Mark mark;

    /** Si su hueco es una ventana cuadrada y no un ojo de buey. */
    public boolean square() {
        return false;
    }

    HullBlock(Properties properties, Hulls.Style style, @Nullable DyeColor dye, int paint) {
        this(properties, style, dye, paint, Mark.NONE);
    }

    HullBlock(Properties properties, Hulls.Style style, @Nullable DyeColor dye, int paint, Mark mark) {
        super(properties);
        this.mark = mark;
        this.style = style;
        this.dye = dye;
        this.paint = paint;
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context, java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        if (style == Hulls.Style.REMACHADA && !(this instanceof FunnelBlock)) lines.add(net.minecraft.network.chat.Component.translatable("block.hundimiento.chapa.plana").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** La pintura oscura brilla mas de lo que su color da: lleva un dibujo aparte, mas apagado de base y con sitio para los reflejos. */
    public boolean dark() {
        return style.plated && 0.3 * (paint >> 16 & 255) + 0.59 * (paint >> 8 & 255) + 0.11 * (paint & 255) < 80;
    }

    /** El dibujo es gris claro, y no blanco: el tinte va algo por encima para que el resultado sea el color. */
    public int tint() {
        // Sin pasarse por ningun canal: un blanco calido que se recorta se queda en blanco a secas.
        int out = 0, most = Math.max(paint & 255, Math.max(paint >> 8 & 255, paint >> 16 & 255));
        double up = Math.min(dark() ? 1.8 : style.plated ? 1.147 : 1.25, 255.0 / Math.max(1, most));
        for (int s = 0; s < 24; s += 8) out |= (int) ((paint >> s & 255) * up) << s;
        return 0xFF000000 | out;
    }

    /** El forro no se hace sombra a si mismo: en un costado curvo, cada plancha que asoma mancharia de negro a la de al lado. */
    @Override
    protected float getShadeBrightness(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos) {
        return this instanceof ShapedPlate ? 1 : super.getShadeBrightness(state, level, pos);
    }

    /** Entre dos chapas no hay nada que ver, sean planas o curvas. */
    @Override
    protected boolean skipRendering(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.state.BlockState beside, net.minecraft.core.Direction side) {
        return style.plated && beside.getBlock() instanceof HullBlock h && h.style.plated || super.skipRendering(state, beside, side);
    }
}
