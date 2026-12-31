package com.leorivdia.hundimiento.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.joml.Vector3d;

/** Tapar grietas a mano, como se calafateaban los barcos: con cera de abeja o con slime. Tambien vale cambiar el bloque. */
public final class Repairs {
    private Repairs() {
    }

    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!stack.is(Items.HONEYCOMB) && !stack.is(Items.SLIME_BALL) || !(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        Ship ship = ShipManager.at(level, pos);
        if (ship == null || ship.woundAt(pos) <= 0) return;
        // La pasta alcanza tambien a las juntas de alrededor.
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) ship.heal(near.immutable());
        stack.consume(1, event.getEntity());
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
        level.sendParticles(ParticleTypes.WAX_ON, p.x, p.y, p.z, 14, 0.7, 0.7, 0.7, 0.1);
        level.playSound(null, p.x, p.y, p.z, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 0.8f, 0.9f);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
