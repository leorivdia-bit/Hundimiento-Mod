package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.ShipWater;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Achicar a mano: un cubo vacio saca un metro cubico de la sala y uno lleno lo devuelve. Agachado, el cubo funciona como siempre. */
public final class Buckets {
    private Buckets() {
    }

    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        boolean empty = stack.is(Items.BUCKET), full = stack.is(Items.WATER_BUCKET);
        Player player = event.getEntity();
        if (!empty && !full || player.isShiftKeyDown()) return;
        Level level = event.getLevel();
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1);
        double reach = player.blockInteractionRange();
        BlockHitResult solid = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double end = solid.getType() == HitResult.Type.MISS ? reach : Math.min(reach, solid.getLocation().distanceTo(eye));
        boolean aboard = !Double.isNaN(ShipWater.surfaceAt(level, eye.x, eye.y, eye.z));
        if (full) {
            if (!aboard) return;
            if (level instanceof ServerLevel server) {
                Ship ship = ShipManager.containing(server, eye);
                if (ship == null || !ship.pour(eye, 1)) return;
                player.setItemInHand(event.getHand(), player.hasInfiniteMaterials() ? stack : new ItemStack(Items.BUCKET));
                server.playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1, 1);
            }
            finish(event);
            return;
        }
        for (double d = 0; d <= end; d += 0.1) {
            Vec3 p = eye.add(look.scale(d));
            if (!ShipWater.isWet(level, p)) continue;
            if (level instanceof ServerLevel server) {
                Ship ship = ShipManager.containing(server, p);
                if (ship == null || !ship.take(p, 1)) return;
                player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(stack, player, new ItemStack(Items.WATER_BUCKET)));
                server.playSound(null, player.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1, 1);
            }
            finish(event);
            return;
        }
        if (!aboard) return;
        // En una sala seca bajo el nivel del mar, el cubo no debe llenarse con el mar que hay "detras" del barco.
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)
                && (container == null || !container.inBounds(hit.getBlockPos()))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    private static void finish(PlayerInteractEvent.RightClickItem event) {
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }
}
