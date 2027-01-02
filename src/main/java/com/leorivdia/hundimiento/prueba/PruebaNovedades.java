package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Doors;
import com.leorivdia.hundimiento.ship.Power;
import com.leorivdia.hundimiento.ship.Ship;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.joml.Vector3d;

import java.util.List;

import static com.leorivdia.hundimiento.prueba.Prueba.FLOOR;
import static com.leorivdia.hundimiento.prueba.Prueba.WATER_TOP;
import static com.leorivdia.hundimiento.prueba.Prueba.box;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;
import static com.leorivdia.hundimiento.prueba.Prueba.pool;

/** Navegar, quedarse sin energia, puertas con agua detras, bolsas de aire y salas que revientan. */
final class PruebaNovedades {
    private static final int TOP = 40;
    private static int tick;
    private static Hull runner, lab, wreck, bell, diver, stepped;
    private static double before, heel, drop;
    private static int dark, wounds;
    private static Vector3d bow;
    private static boolean counted, pocketed;
    private static int stopped;
    private static Hull slider;
    private static Vector3d landedAt, before200 = new Vector3d();

    private PruebaNovedades() {
    }

    static boolean run(MinecraftServer server, ServerLevel level) {
        tick++;
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
        if (tick == 1) {
            log("--- navegar, maquinas y puertas ---");
            pool(level, 0, -160, 60, -10);
            int y = WATER_TOP - 1;
            runner = build(level, new BlockPos(8, y, -150), 9, 7, 35, (i, j, k) -> j == 1 && i > 2 && i < 6 && k % 2 == 0 && k > 0 && k < 34 ? iron : box(i, j, k, 9, 7, 35, planks));
            lab = build(level, new BlockPos(40, y, -150), 9, 8, 27, (i, j, k) -> {
                if (k == 13 && i == 4 && (j == 1 || j == 2)) return Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, j == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                if (k == 13 && i > 0 && i < 8 && j > 0 && j < 7) return planks;
                if (j == 1 && k == 22 && (i == 2 || i == 6)) return Blocks.FURNACE.defaultBlockState();
                if (j == 1 && k == 5 && i == 2) return Blocks.SEA_LANTERN.defaultBlockState();
                return box(i, j, k, 9, 8, 27, planks);
            });
            deck = build(level, new BlockPos(30, WATER_TOP + 40, -120), 21, 2, 21, (i, j, k) -> j == 0 || i == 0 || i == 20 || k == 0 || k == 20 ? Blocks.WHITE_WOOL.defaultBlockState() : null);
            // Un casco cerrado con un palo gordo que baja hasta la quilla.
            stepped = build(level, new BlockPos(40, y, -60), 11, 22, 31, (i, j, k) -> (i == 5 || i == 6) && (k == 15 || k == 16) && j > 0 ? iron : j < 8 ? box(i, j, k, 11, 8, 31, planks) : null);
            PruebaMaquinas.tick(level, tick);
            server.tickRateManager().requestGameToSprint(1500);
            return false;
        }
        if (tick < 700) PruebaMaquinas.tick(level, tick);
        if (tick < 60) return false;
        var physics = SubLevelPhysicsSystem.require(level);
        if (tick > 690 && tick < 700) return false;
        if (tick <= 325) footing(level, physics);
        if (tick == 90) {
            for (int i = 4; i < 8; i++) for (int k = 14; k < 18; k++) if (i == 4 || i == 7 || k == 14 || k == 17) level.setBlock(stepped.inPlot(i, 7, k), Blocks.AIR.defaultBlockState(), 3);
            for (int i = 5; i < 7; i++) for (int k = 15; k < 17; k++) level.setBlock(stepped.inPlot(i, 1, k), Blocks.AIR.defaultBlockState(), 3);
        }
        if (tick == 150) {
            Ship mast = null, left = Prueba.ship(level, stepped);
            for (ServerSubLevel e : List.copyOf(dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels())) {
                Ship one = e == stepped.body() ? null : com.leorivdia.hundimiento.ship.ShipManager.get(level, e);
                if (one != null && one.family().equals(left.family())) mast = one;
            }
            int air = mast == null || mast.sim() == null ? 0 : (int) mast.sim().layout.totalRoomCells();
            check(mast != null && air < 100, "un palo que se suelta no se lleva el aire del barco: " + (mast == null ? "no se ha soltado" : air + " bloques de aire, " + mast.wreckState()));
            check(left != null && left.sim() != null && left.sim().layout.totalRoomCells() > 1000, "y el barco se queda con el suyo: " + (left == null ? "" : left.sim().layout.totalRoomCells()));
            if (mast != null) mast.body.markRemoved();
            stepped.body().markRemoved();
        }
        if (tick < 700) {
            var handle = physics.getPhysicsHandle(runner.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d()), w = handle.getAngularVelocity(new Vector3d());
            if (tick == 60) handle.addLinearAndAngularVelocity(new Vector3d(0, 0, 5).sub(v), new Vector3d());
            if (tick == 160) check(v.z > 2, "sin motor conserva la arrancada: de 5 a " + num(v.z) + " m/s en 5 s");
            if (tick == 161) handle.addLinearAndAngularVelocity(new Vector3d(3 - v.x, 0, -v.z), new Vector3d());
            if (tick == 200) check(Math.abs(v.x) < 0.5, "de costado apenas resbala: de 3 a " + num(v.x) + " m/s en 2 s");
            if (tick == 210) handle.addLinearAndAngularVelocity(new Vector3d(-v.x, 0, 4 - v.z), new Vector3d());
            if (tick > 210 && tick < 256) {
                // Se le hace girar a mano, como con el timon: la velocidad tiene que seguir a la proa.
                handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(0, 0.25 - w.y, 0));
                heel = Math.max(heel, Math.abs(runner.list()));
            }
            // Un rato corto: sin el freno de antes, en cinco segundos llegaria a la pared de la piscina.
            if (tick == 256) handle.addLinearAndAngularVelocity(new Vector3d(-v.x, 0, -v.z), new Vector3d());
            if (tick == 255) {
                bow = runner.body().logicalPose().orientation().transform(new Vector3d(0, 0, 1));
                double slip = Math.toDegrees(Math.acos(Math.min(1, (v.x * bow.x + v.z * bow.z) / Math.max(0.01, Math.hypot(v.x, v.z)))));
                log("tras girar " + num(Math.toDegrees(Math.atan2(bow.x, bow.z))) + " grados: va a " + num(Math.hypot(v.x, v.z)) + " m/s, derrapa " + num(slip) + " grados y se tumba " + num(heel));
                check(slip < 8 && Math.hypot(v.x, v.z) > 3, "al girar va por donde apunta la proa");
                check(heel > 0.3 && heel < 25, "se tumba un poco al girar: " + num(heel) + " grados");
            }
            // Y al acabar, se deja caer al mar desde doce metros.
            if (tick == 330) {
                Vector3d p = new Vector3d(runner.body().logicalPose().position());
                wounds = Prueba.ship(level, runner).woundCount();
                handle.addLinearAndAngularVelocity(new Vector3d(v).negate(), new Vector3d(w).negate());
                physics.getPipeline().teleport(runner.body(), p.add(0, 12, 0), runner.body().logicalPose().orientation());
            }
            if (tick > 330 && tick < 420) drop = Math.max(drop, -v.y);
            if (tick == 480) {
                int now = Prueba.ship(level, runner).woundCount();
                check(now > wounds + 5, "caer al mar a " + num(drop) + " m/s abre costuras: de " + wounds + " a " + now + " bloques agrietados");
            }
            Ship l = Prueba.ship(level, lab);
            BlockPos furnace = lab.inPlot(2, 1, 22), door = lab.inPlot(4, 1, 13);
            if (tick == 70) {
                for (int i : new int[]{2, 6}) {
                    AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) level.getBlockEntity(lab.inPlot(i, 1, 22));
                    f.setItem(0, new ItemStack(Items.RAW_IRON, 32));
                    f.setItem(1, new ItemStack(Items.COAL, 8));
                }
            }
            if (tick == 100) {
                check(level.getBlockState(furnace).getValue(AbstractFurnaceBlock.LIT), "el horno de a bordo funciona en seco");
                check(l.powerState() == Power.LIT, "con las maquinas en marcha hay luz");
                check(Doors.weight(level, door) < 1, "sin agua la puerta esta libre");
                for (int i = 2; i < 7; i++) for (int k = 19; k < 22; k += 2) level.setBlock(lab.inPlot(i, 0, k), Blocks.AIR.defaultBlockState(), 3);
            }
            if (dark == 0 && tick > 100 && l.powerState() == Power.DARK) dark = tick;
            if (tick == 690) {
                check(!level.getBlockState(furnace).getValue(AbstractFurnaceBlock.LIT) && Power.stopped(level, furnace), "el agua apaga el horno");
                AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) level.getBlockEntity(furnace);
                check(f.getItem(1).getCount() > 0 && f.getItem(0).getCount() > 0, "y dentro queda lo que habia: " + f.getItem(0) + ", " + f.getItem(1));
                check(dark > 0, "sin maquinas el barco se queda a oscuras a los " + num((dark - 100) / 20.0) + " s");
                check(Doors.weight(level, door) > 200, "el agua empuja la puerta con " + num(Doors.weight(level, door)) + " kg");
                runner.body().markRemoved();
                lab.body().markRemoved();
            }
            return false;
        }
        if (tick == 700) {
            log("--- aire atrapado y presion ---");
            deep(level, 60, -170, 110, -60);
            // Muchos camarotes con un hueco abajo, en hierro: se va al fondo con bolsas de aire en algunos.
            wreck = build(level, new BlockPos(66, TOP - 4, -160), 11, 6, 41, (i, j, k) -> {
                if (j == 0 && i % 5 != 0 && k % 5 == 2 && i % 5 == 2) return null;
                return j == 0 || j == 5 || i % 5 == 0 || k % 5 == 0 ? iron : null;
            });
            // Otro muy pesado, de madera y hierro, que se inunda solo por la proa: cae de punta y con mucho peso detras.
            diver = build(level, new BlockPos(79, TOP - 6, -168), 9, 9, 57, (i, j, k) -> {
                if (j == 0 && (k > 44 && k < 54 || k > 30 && k < 40) && i > 1 && i < 7) return null;
                return j == 0 || j == 8 || i == 0 || i == 8 || k % 14 == 0 ? (i + j + k) % 3 == 0 ? iron : planks : null;
            });
            // Y una sala de madera grande, cerrada y seca, que se lleva abajo a la fuerza.
            bell = build(level, new BlockPos(92, TOP - 6, -120), 13, 11, 21, (i, j, k) -> box(i, j, k, 13, 11, 21, planks));
            // Y una ladera de arena de unos treinta grados: lo que cae en ella no se queda colgado a media cuesta.
            slope(level);
            slider = build(level, new BlockPos(128, TOP - 4, -150), 11, 6, 27, (i, j, k) -> {
                if (j == 0 && i % 5 != 0 && k % 5 == 2 && i % 5 == 2) return null;
                return j == 0 || j == 5 || i % 5 == 0 || k % 5 == 0 ? iron : null;
            });
            server.tickRateManager().requestGameToSprint(3000);
            return false;
        }
        if (tick <= 760) return false;
        Ship w = Prueba.ship(level, wreck);
        if (tick > 760 && tick < 2000 && bell != null && !bell.body().isRemoved()) {
            Vector3d p = new Vector3d(bell.body().logicalPose().position());
            // Baja a tres metros por segundo hasta que cede.
            var handle = physics.getPhysicsHandle(bell.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            Ship b = Prueba.ship(level, bell);
            if (b != null && b.sim() != null && b.bursts() == 0 && p.y > FLOOR + 14) {
                handle.addLinearAndAngularVelocity(new Vector3d(-v.x, -3 - v.y, -v.z), handle.getAngularVelocity(new Vector3d()).negate());
                before = TOP - p.y;
            }
        }
        // A medio camino se le para en seco un buen rato, como con el baston de fisicas: al soltarlo tiene que seguir bajando.
        if (w != null && w.sunk() && w.landings() == 0 && stopped < 300 && TOP - wreck.body().logicalPose().position().y() > 16) {
            stopped++;
            var handle = physics.getPhysicsHandle(wreck.body());
            handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), handle.getAngularVelocity(new Vector3d()).negate());
            if (stopped == 300) log("parado quince segundos a " + num(TOP - wreck.body().logicalPose().position().y()) + " m y suelto otra vez");
        }
        FloodSim s = w == null ? null : w.sim();
        if (tick > 760 && !counted && s != null && TOP - wreck.body().logicalPose().position().y() > 30) {
            counted = true;
            int pockets = 0, full = 0;
            double air = 0, deepest = 0;
            for (int r = 1; r <= s.layout.roomCount; r++) {
                if (!s.vented[r] && s.airIn(r) > 0.03 * s.capacity(r)) {
                    pockets++;
                    air += s.airIn(r);
                    deepest = Math.max(deepest, s.gauge[r]);
                } else if (s.fill(r) > 0.97) full++;
            }
            log("cayendo a " + num(TOP - wreck.body().logicalPose().position().y()) + " m: " + pockets + " bolsas de aire con " + num(air) + " m3 a " + num(deepest) + " m de presion, " + full + " salas llenas de "
                    + s.layout.roomCount + ", hundido " + w.sunk());
            pocketed = pockets > 0;
        }
        Ship sl = Prueba.ship(level, slider);
        if (sl != null && landedAt == null && sl.landings() > 0) landedAt = new Vector3d(slider.body().logicalPose().position());
        if (sl != null && tick % 200 == 0) before200.set(slider.body().logicalPose().position());
        if (sl != null && tick % 100 == 0) log("en la ladera: x " + num(slider.body().logicalPose().position().x()) + ", " + sl.wreckState());
        Ship d = com.leorivdia.hundimiento.ship.ShipManager.get(level, diver.body());
        if (tick % 40 == 0 && d != null && d.sim() != null) log("de punta: cabeceo " + num(diver.trim()) + ", " + d.woundCount() + " bloques agrietados, " + d.wreckState());
        // Se espera a que el que cae de punta llegue abajo y se quede quieto.
        if (tick >= 2100 && (d == null || d.isResting() || tick >= 3400)) {
            check(d != null && d.landings() > 0, "el barco pesado que cae de punta llega al fondo: " + (d == null ? "" : d.woundCount() + " bloques agrietados, " + d.wreckState()));
            Ship b = Prueba.ship(level, bell);
            check(b.bursts() > 0, "una bodega de madera seca revienta por la presion a " + num(before) + " m de profundidad");
            log("pecio a " + num(TOP - wreck.body().logicalPose().position().y()) + " m, reventadas " + w.bursts());
            check(pocketed, "en algunos camarotes queda aire atrapado");
            double bottom = wreck.body().logicalPose().position().y();
            check(bottom < FLOOR + 14, "y el pecio llega al fondo aunque se le pare a medio camino: " + stopped + " ticks parado");
            Vector3d end = new Vector3d(slider.body().logicalPose().position());
            // O resbala, o se hunde en los cinco bloques de arena hasta clavarse en los escalones de la roca: las dos cosas son de verdad. Lo que no vale es quedarse colgado encima.
            check(landedAt != null && (end.x - landedAt.x > 3 || landedAt.y - end.y > 4), "en una ladera resbala cuesta abajo o llega a la roca: " + (landedAt == null ? "no llega" : num(end.x - landedAt.x) + " bloques, y baja " + num(landedAt.y - end.y)));
            double crept = Math.hypot(end.x - before200.x, end.z - before200.z);
            check(sl != null && crept < 0.3, "y acaba parandose: " + num(crept) + " bloques en los ultimos segundos, " + (sl == null ? "" : sl.wreckState()));
            bell.body().markRemoved();
            wreck.body().markRemoved();
            for (ServerSubLevel left : List.copyOf(dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels())) if (!left.isRemoved()) left.markRemoved();
            // La piscina de las pruebas siguientes es menos honda.
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = 59; x <= 111; x++) for (int z = -171; z <= -59; z++) for (int y = FLOOR; y <= TOP; y++) level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            return true;
        }
        return false;
    }

    private static Hull deck;
    private static Vector3d place;
    private static net.minecraft.world.entity.animal.Pig pig;

    /** Un cerdo en una cubierta: con quince grados se queda donde esta, y con treinta y seis se va cuesta abajo hasta la borda. */
    private static void footing(ServerLevel level, SubLevelPhysicsSystem physics) {
        if (tick == 72) {
            // Un trozo que cae al suelo se queda como chapa rota, y al picarlo vuelve a ser el bloque que era.
            BlockPos at = new BlockPos(20, WATER_TOP + 30, -100), up = at.above();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -1, -6), at.offset(6, -1, 6))) level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, 0, -7), at.offset(7, 0, 7))) if (Math.abs(p.getX() - at.getX()) == 6 || Math.abs(p.getZ() - at.getZ()) == 6) level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
            for (int k = 0; k < 2; k++) com.leorivdia.hundimiento.ship.Rubble.put(level, at, new com.leorivdia.hundimiento.wreck.Debris.Piece(BlockPos.ZERO, Blocks.RED_WOOL.defaultBlockState(), null), level.random);
            int found = 0;
            boolean back = true;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -40, -6), at.offset(6, 4, 6))) {
                BlockState s = level.getBlockState(p);
                if (!(s.getBlock() instanceof com.leorivdia.hundimiento.wreck.Scrap)) continue;
                found++;
                back &= Block.getDrops(s, level, p, level.getBlockEntity(p)).stream().anyMatch(i -> i.is(Items.RED_WOOL)) && com.leorivdia.hundimiento.wreck.Scrap.origin(level, p, s).is(Blocks.RED_WOOL);
            }
            check(found == 2 && back, "los trozos posados quedan como chapa rota y al picarlos vuelven a ser lana: " + found);
        }
        if (place == null) place = new Vector3d(deck.body().logicalPose().position());
        double tilt = tick < 180 ? Math.min(15, (tick - 60) * 0.5) : Math.min(36, 15 + (tick - 180) * 0.5);
        var handle = physics.getPhysicsHandle(deck.body());
        handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), handle.getAngularVelocity(new Vector3d()).negate());
        physics.getPipeline().teleport(deck.body(), place, new org.joml.Quaterniond().rotateZ(Math.toRadians(tilt)));
        if (tick == 70) {
            Vector3d p = deck.world(10, 1, 10);
            pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.goalSelector.removeAllGoals(g -> true);
            pig.moveTo(p.x, p.y + 0.3, p.z, 0, 0);
            level.addFreshEntity(pig);
        }
        if (pig == null || tick != 110 && tick != 175 && tick != 325) return;
        Vector3d in = deck.body().logicalPose().transformPositionInverse(new Vector3d(pig.getX(), pig.getY(), pig.getZ()));
        double x = in.x - deck.inPlot(0, 0, 0).getX();
        if (tick == 110) heldAt = x;
        if (tick == 175) check(Math.abs(x - heldAt) < 0.5, "en una cubierta inclinada 15 grados se aguanta de pie: se mueve " + num(x - heldAt));
        if (tick == 325) {
            check(Math.abs(x - heldAt) > 5, "y a 36 grados se resbala hasta la borda: " + num(x - heldAt) + " bloques");
            pig.discard();
            deck.body().markRemoved();
        }
    }

    private static double heldAt;

    private static void slope(ServerLevel level) {
        int x0 = 118, x1 = 172, z0 = -165, z1 = -108;
        for (int cx = x0 - 2 >> 4; cx <= x1 + 2 >> 4; cx++) for (int cz = z0 - 2 >> 4; cz <= z1 + 2 >> 4; cz++) level.setChunkForced(cx, cz, true);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x < x0 || x > x1 || z < z0 || z > z1;
            int high = FLOOR + 5 + (int) Math.max(0, 0.6 * (155 - x));
            for (int y = FLOOR; y <= TOP; y++) {
                level.setBlock(p.set(x, y, z), (wall || y < high - 5 ? Blocks.STONE : y < high ? Blocks.SAND : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    private static void deep(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (int cx = x0 - 2 >> 4; cx <= x1 + 2 >> 4; cx++) for (int cz = z0 - 2 >> 4; cz <= z1 + 2 >> 4; cz++) level.setChunkForced(cx, cz, true);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x < x0 || x > x1 || z < z0 || z > z1;
            for (int y = FLOOR; y <= TOP; y++) {
                level.setBlock(p.set(x, y, z), (wall ? Blocks.STONE : y < FLOOR + 5 ? Blocks.SAND : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }
}
