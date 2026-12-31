package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Dos barcos que se rozan, una sala ahogada en humo que se abre, una puerta apuntalada y otra no, y una escotilla que salta por el aire de debajo. */
final class PruebaRoces {
    private static final int TOP = Prueba.FLOOR + 26;
    private static volatile Hull red, white, oven, plain, braced, bell;
    private static volatile Vector3d eye = new Vector3d(60, TOP + 16, 40), look = new Vector3d(30, TOP, 40);
    private static volatile boolean broke, held = true, popped, opened;
    private static int lit = -1;

    private PruebaRoces() {
    }

    private static BlockState door(boolean lower) {
        return Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, lower ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
    }

    private static Hull cell(ServerLevel level, int x, int z, boolean prop) {
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
        return Prueba.build(level, new BlockPos(x, TOP - 3, z), 9, 8, 25, (i, j, k) -> {
            if (k == 12 && i == 4 && (j == 1 || j == 2)) return door(j == 1);
            if (k == 12 && i > 0 && i < 8 && j > 0 && j < 7) return planks;
            if (prop && i == 4 && (k == 11 || k == 10) && (j == 1 || j == 2)) return k == 10 && j == 1 ? planks : Blocks.OAK_FENCE.defaultBlockState();
            if (j == 1 && k > 2 && k < 9 && i > 1 && i < 7 && !(prop && i == 4)) return iron;
            return Prueba.box(i, j, k, 9, 8, 25, planks);
        });
    }

    private static void drive(ServerLevel level, Hull h, double x, double z) {
        var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(h.body());
        Vector3d v = handle.getLinearVelocity(new Vector3d()), w = handle.getAngularVelocity(new Vector3d());
        handle.addLinearAndAngularVelocity(new Vector3d(x - v.x, 0, z - v.z), new Vector3d(0, -w.y, 0));
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOFIRETICK).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 110, 120, TOP, true);
            red = Prueba.build(level, new BlockPos(16, TOP - 3, 20), 9, 8, 40, (x, y, z) -> Prueba.box(x, y, z, 9, 8, 40, Blocks.RED_WOOL.defaultBlockState()));
            white = Prueba.build(level, new BlockPos(27, TOP - 3, 20), 9, 8, 40, (x, y, z) -> Prueba.box(x, y, z, 9, 8, 40, Blocks.WHITE_WOOL.defaultBlockState()));
            oven = Prueba.build(level, new BlockPos(60, TOP - 2, 20), 9, 12, 13, (i, j, k) -> k == 0 && i == 4 && (j == 6 || j == 7) ? door(j == 6) : j == 5 && i > 0 && i < 8 && k > 0 && k < 12 ? Blocks.NETHERRACK.defaultBlockState()
                    : Prueba.box(i, j, k, 9, 12, 13, Blocks.WHITE_WOOL.defaultBlockState()));
            plain = cell(level, 80, 20, false);
            braced = cell(level, 94, 20, true);
            bell = Prueba.build(level, new BlockPos(60, TOP - 3, 60), 9, 11, 15, (i, j, k) -> i == 4 && j == 10 && k == 7 ? Blocks.SPRUCE_TRAPDOOR.defaultBlockState() : j == 1 && i > 0 && i < 8 && k > 0 && k < 14 ? Blocks.IRON_BLOCK.defaultBlockState()
                    : Prueba.box(i, j, k, 9, 11, 15, Blocks.OAK_PLANKS.defaultBlockState()));
        });
        if (bell == null || tick < 100) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick >= 120 && tick < 260) server(level -> {
            drive(level, red, 0, 0);
            drive(level, white, -0.7, tick < 190 ? 4 : -4);
        });
        if (tick == 262) server(level -> {
            Vector3d p = white.world(0, 5, 20);
            look = p;
            eye = new Vector3d(p.x - 1, p.y + 2, p.z).add(-7, 0, 5);
        });
        if (tick >= 262 && tick < 330) server(level -> {
            drive(level, red, -3, 0);
            drive(level, white, 2, 0);
        });
        if (tick == 335) server(level -> {
            Vector3d p = white.world(0, 5.5, 22);
            look = p;
            eye = new Vector3d(p.x - 7, p.y + 1.5, p.z + 4);
        });
        if (tick == 360) shot(mc, "r1-pintura-roja-en-el-blanco");
        if (tick == 362) server(level -> {
            Vector3d p = red.world(9, 5.5, 22);
            look = p;
            eye = new Vector3d(p.x + 7, p.y + 1.5, p.z + 4);
        });
        if (tick == 390) shot(mc, "r2-pintura-blanca-en-el-rojo");
        // La sala que se ahoga.
        if (tick == 392) server(level -> {
            for (int i = 1; i < 8; i++) for (int k = 1; k < 12; k++) if ((i + k) % 2 == 0) level.setBlock(oven.inPlot(i, 6, k), Blocks.FIRE.defaultBlockState(), 3);
            Vector3d p = oven.world(4.5, 7, 0);
            look = p;
            eye = new Vector3d(p.x + 9, p.y + 3, p.z - 12);
        });
        if (tick > 392 && tick % 100 == 0 && lit < 0) server(level -> {
            Ship s = ShipManager.get(level, oven.body());
            if (s != null) Hundimiento.LOG.info("[prueba] horno: {}", s.smoke().report());
        });
        if (tick == 1500) {
            lit = 0;
            server(level -> {
                for (int j = 6; j < 8; j++) {
                    BlockPos at = oven.inPlot(4, j, 0);
                    level.setBlock(at, level.getBlockState(at).setValue(BlockStateProperties.OPEN, true), Block.UPDATE_ALL);
                }
            });
        }
        if (lit >= 0) {
            lit++;
            for (int k = 4; k <= 60; k += 7) if (lit == k) shot(mc, "r3-llamarada-" + k);
            if (lit == 70) server(level -> Hundimiento.LOG.info("[prueba] llamaradas: {}, {}", ShipManager.get(level, oven.body()).smoke().flares, ShipManager.get(level, oven.body()).smoke().report()));
        }
        // Las puertas y la escotilla, a la vez.
        if (tick == 400) server(level -> {
            for (Hull h : new Hull[]{plain, braced}) for (int i = 2; i < 7; i++) for (int k = 16; k < 22; k += 2) level.setBlock(h.inPlot(i, 0, k), Blocks.AIR.defaultBlockState(), 3);
            for (int i = 1; i < 8; i++) for (int k = 3; k < 12; k += 3) for (int j = 0; j < 2; j++) if (k != 6) level.setBlock(bell.inPlot(i, j, k), Blocks.AIR.defaultBlockState(), 3);
        });
        if (tick > 400 && tick < 700 && tick % 20 == 0) server(level -> Hundimiento.LOG.info("[prueba] campana: {}", ShipManager.get(level, bell.body()).roomReport()));
        if (tick > 400 && tick % 5 == 0) server(level -> {
            if (!broke && !level.getBlockState(plain.inPlot(4, 1, 12)).is(Blocks.OAK_DOOR)) {
                broke = true;
                Hundimiento.LOG.info("[prueba] la puerta sin apuntalar cede a los {} s", (tick - 400) / 20.0);
            }
            if (held && !level.getBlockState(braced.inPlot(4, 1, 12)).is(Blocks.OAK_DOOR)) {
                held = false;
                Hundimiento.LOG.info("[prueba] la puerta apuntalada cede a los {} s", (tick - 400) / 20.0);
            }
            if (!popped && !level.getBlockState(bell.inPlot(4, 10, 7)).is(Blocks.SPRUCE_TRAPDOOR)) {
                popped = true;
                Hundimiento.LOG.info("[prueba] la escotilla salta a los {} s", (tick - 400) / 20.0);
            }
        });
        if (tick == 1600) {
            server(level -> Hundimiento.LOG.info("[prueba] a los 60 s: puerta suelta rota {}, apuntalada entera {}, escotilla saltada {}; {}", broke, held, popped, ShipManager.get(level, bell.body()).roomReport()));
        }
        return tick > 1640;
    }
}
