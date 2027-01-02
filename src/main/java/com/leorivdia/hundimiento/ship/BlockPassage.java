package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.HullGrid;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WaterloggedTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Por que caras deja pasar el agua cada bloque. Se calcula una vez por estado. */
public final class BlockPassage {
    /** Mismo orden que HullGrid: -x, +x, -y, +y, -z, +z. */
    private static final Direction[] ORDER = {
            Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
    private static final Reference2IntOpenHashMap<BlockState> CACHE = new Reference2IntOpenHashMap<>();

    static {
        CACHE.defaultReturnValue(-1);
    }

    /** Trampillas y tapas con huecos a la vista. */
    public static final net.minecraft.tags.TagKey<Block> GRATE = net.minecraft.tags.BlockTags.create(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.leorivdia.hundimiento.Hundimiento.MOD_ID, "rejillas"));

    private BlockPassage() {
    }

    /** Solo desde el hilo del servidor. */
    public static byte of(BlockState state) {
        if (state.isAir()) return HullGrid.OPEN;
        int cached = CACHE.getInt(state);
        if (cached < 0) {
            cached = compute(state) & 0xFF;
            CACHE.put(state, cached);
        }
        return (byte) cached;
    }

    private static int compute(BlockState state) {
        Block block = state.getBlock();
        // Las rejillas de cobre son un bloque entero, pero llenas de agujeros.
        if (block instanceof WaterloggedTransparentBlock) return HullGrid.OPEN;
        // Una trampilla que se ve llena de agujeros no es estanca: el agua cuela por ellos, este abierta o cerrada.
        if (state.is(GRATE)) return HullGrid.OPEN | HullGrid.DOOR;
        // Una plancha conformada es la pared del barco, por mucho que su cara vaya en cuesta.
        if (block instanceof com.leorivdia.hundimiento.plate.ShapedPlate) return 0;
        VoxelShape shape;
        try {
            shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            // Bloques cuya forma depende del mundo: se decide por si tapan la vista.
            return state.canOcclude() ? 0 : HullGrid.OPEN;
        }
        if (shape.isEmpty()) return HullGrid.OPEN;
        if (Block.isShapeFullBlock(shape)) return 0;
        // Los cristales finos son ventanas estancas; las rejas no.
        if (block instanceof IronBarsBlock && BuiltInRegistries.BLOCK.getKey(block).getPath().contains("glass")) return 0;
        int mask = 0;
        for (int d = 0; d < 6; d++) {
            if (!Block.isFaceFull(shape, ORDER[d])) mask |= 1 << d;
        }
        if (mask != 0 && (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock)) {
            mask |= HullGrid.DOOR;
        }
        return mask;
    }
}
