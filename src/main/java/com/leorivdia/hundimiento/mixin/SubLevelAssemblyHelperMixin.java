package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.SeaGap;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public abstract class SubLevelAssemblyHelperMixin {
    /** Al montar un barco en el agua, el mar cierra el hueco que deja; al desmontarlo, sus salas secas no aparecen inundadas. */
    @WrapMethod(method = "moveBlocks")
    private static void hundimiento$closeTheSea(ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform, Iterable<BlockPos> blocks, Operation<Void> original) {
        SeaGap.around(level, transform, blocks, () -> original.call(level, transform, blocks));
    }
}
