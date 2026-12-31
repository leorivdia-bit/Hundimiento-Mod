package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;
import static com.leorivdia.hundimiento.prueba.PruebaLana.TOP;

/** Una helice de Create Aeronautics en marcha bajo la quilla, vista desde el agua. */
final class PruebaHelice {
    private static volatile Prueba.Hull hull;
    private static double from;

    private PruebaHelice() {
    }

    static boolean tick(Minecraft mc, int tick) {
        switch (tick) {
            case 20 -> server(level -> {
                level.setDayTime(3000);
                Config.OLEAJE.set(0.0);
                // El motor va por fuera, y bajo el agua se pararia.
                Config.SIN_ENERGIA.set(false);
                Prueba.deep(level, 0, 0, 60, 90, TOP, true);
                hull = Prueba.build(level, new BlockPos(25, TOP - 1, 15), 9, 6, 21, (x, y, z) -> x == 0 || x == 8 || y == 0 || z == 0 || z == 20 ? Blocks.OAK_PLANKS.defaultBlockState() : null);
                aim(level, new Vector3d(44, TOP + 8, 4), new Vector3d(29, TOP, 24));
            });
            case 300 -> server(level -> {
                level.setBlock(hull.inPlot(4, -1, 1), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
                put(level, 4, -2, 1, "create:creative_motor");
                put(level, 4, -2, 0, "aeronautics:wooden_propeller");
                from = hull.body().logicalPose().position().z();
            });
            case 380 -> server(PruebaHelice::follow);
            case 420 -> shot(mc, "h01-helice-bajo-el-agua");
            case 425 -> server(PruebaHelice::follow);
            case 460 -> {
                shot(mc, "h02-helice-bajo-el-agua");
                server(level -> Hundimiento.LOG.info("[prueba] la helice ha movido el barco {} bloques", hull.body().logicalPose().position().z() - from));
            }
            case 465 -> server(level -> aim(level, hull.world(13, 11, -9), hull.world(4.5, 1, -2)));
            case 520 -> shot(mc, "h03-la-popa-desde-arriba");
            default -> {
            }
        }
        return tick > 540;
    }

    private static void follow(ServerLevel level) {
        level.players().forEach(p -> p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000)));
        aim(level, hull.world(10.5, -2.6, -3), hull.world(4.5, -1.6, -1.5));
    }

    private static void put(ServerLevel level, int x, int y, int z, String id) {
        BlockPos at = hull.inPlot(x, y, z);
        level.setBlock(at, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH), Block.UPDATE_ALL);
        BlockEntity be = level.getBlockEntity(at);
        if (be == null || !id.endsWith("motor")) return;
        CompoundTag tag = new CompoundTag();
        tag.putInt("ScrollValue", 128);
        be.loadWithComponents(tag, level.registryAccess());
        be.setChanged();
        level.sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), Block.UPDATE_ALL);
    }
}
