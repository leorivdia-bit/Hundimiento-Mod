package com.leorivdia.hundimiento.plate;

import com.leorivdia.hundimiento.ship.Refit;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** La remachadora: alisa un casco hecho con bloques, de escalones a chapa en curva, y lo devuelve a bloques si se usa agachado. Tambien cambia la lana, el hormigon o la terracota de un casco por planchas del mismo color, sin tener que rehacer el barco. */
public final class Riveter extends Item {
    public Riveter(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockPos pos = context.getClickedPos();
        BlockState state = context.getLevel().getBlockState(pos);
        boolean hull = state.getBlock() instanceof HullBlock h && Hulls.shaped(h) != null;
        if (!hull && Refit.plate(state) == null) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        boolean back = context.isSecondaryUseActive();
        String said;
        int done;
        if (!hull) {
            // Lana, hormigon o terracota: primero se cambia por chapa; con otro clic se alisa.
            done = Refit.convert(level, pos, back ? 1 : Refit.MOST);
            said = "hecho";
        } else if (back) {
            done = Refit.square(level, pos);
            said = "recto";
        } else {
            done = Refit.smooth(level, pos);
            said = done > 0 ? "alisado" : "nada";
        }
        level.playSound(null, context.getClickLocation().x, context.getClickLocation().y, context.getClickLocation().z, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.6f, 1.5f);
        if (context.getPlayer() != null && (hull || done > 1)) context.getPlayer().displayClientMessage(Component.translatable("item.hundimiento.remachadora." + said, done), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.hundimiento.remachadora.uso").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.hundimiento.remachadora.agachado").withStyle(ChatFormatting.GRAY));
    }
}
