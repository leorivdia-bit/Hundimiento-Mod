package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Damage;
import com.leorivdia.hundimiento.ship.Ship;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.EnumMap;
import java.util.Map;

import static com.leorivdia.hundimiento.prueba.Prueba.WATER_TOP;
import static com.leorivdia.hundimiento.prueba.Prueba.box;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;
import static com.leorivdia.hundimiento.prueba.Prueba.ship;

/** Motores y calderas de Create bajo el agua, y las averias que se piden con la orden. */
final class PruebaMaquinas {
    private static final int[][] BOILERS = {{2, 9}, {8, 9}, {2, 15}, {8, 15}};
    private static final Map<Damage.Kind, Hull> STRUCK = new EnumMap<>(Damage.Kind.class);
    private static Hull engines, keg;
    private static final java.util.Set<Damage.Kind> ASKED = java.util.EnumSet.noneOf(Damage.Kind.class);
    private static double smoke;
    private static boolean blown, lost, quiet;

    private PruebaMaquinas() {
    }

    static void tick(ServerLevel level, int tick) {
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        if (tick == 1) {
            int y = WATER_TOP - 1, x = 2;
            for (Damage.Kind kind : Damage.Kind.values()) {
                boolean fire = kind == Damage.Kind.FUEGO;
                STRUCK.put(kind, build(level, fire ? new BlockPos(46, y, -86) : new BlockPos(x, y, -55), 9, 7, fire ? 20 : 35, (i, j, k) -> fire && j == 0 && i > 2 && i < 6 && k > 5 && k < 11 ? Blocks.NETHERRACK.defaultBlockState() : box(i, j, k, 9, 7, fire ? 20 : 35, planks)));
                x += 14;
            }
            // Barcaza con un barril de polvora junto al fuego.
            keg = build(level, new BlockPos(30, y, -90), 9, 7, 24, (i, j, k) -> j == 0 && i > 1 && i < 7 && k > 9 && k < 15 ? Blocks.NETHERRACK.defaultBlockState() : box(i, j, k, 9, 7, 24, planks));
            engines = build(level, new BlockPos(46, y, -112), 11, 9, 21, (i, j, k) -> box(i, j, k, 11, 9, 21, planks));
        }
        if (tick == 60) {
            place(level, 2, 1, 4, "create:creative_motor", null);
            CompoundTag fuel = new CompoundTag();
            fuel.putInt("BurnTime", 200_000);
            place(level, 8, 1, 4, "simulated:red_portable_engine", fuel);
            CompoundTag endless = new CompoundTag();
            endless.putBoolean("isCreative", true);
            for (int[] b : BOILERS) {
                place(level, b[0], 1, b[1], "create:blaze_burner", endless, "blaze", "kindled");
                place(level, b[0], 2, b[1], "create:fluid_tank", null);
                place(level, b[0], 3, b[1], "create:fluid_tank", null);
                boolean left = b[0] < 5;
                place(level, b[0] + (left ? 1 : -1), 3, b[1], "create:steam_whistle", null, "wall", "true", "facing", left ? "west" : "east");
            }
        }
        if (tick == 90) {
            BlockPos at = keg.inPlot(4, 1, 12);
            level.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
                barrel.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GUNPOWDER, 40));
            }
            for (int x = 3; x < 6; x += 2) for (int z = 11; z < 14; z += 2) level.setBlock(keg.inPlot(x, 1, z), Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
        }
        // Con el juego acelerado, a veces algun barco todavia no se ha terminado de estudiar: se vuelve a pedir.
        if (tick >= 100 && tick <= 160 && tick % 10 == 0) for (var e : STRUCK.entrySet()) {
            Vector3d p = e.getValue().world(e.getKey() == Damage.Kind.FUEGO ? 4.5 : -6, 2, 8);
            if (!ASKED.contains(e.getKey()) && Damage.strike(ship(level, e.getValue()), e.getKey(), new Vec3(p.x, p.y, p.z))) ASKED.add(e.getKey());
        }
        if (tick == 160) check(ASKED.size() == STRUCK.size(), "se pueden pedir todas las averias: " + ASKED);
        if (tick == 100) {
            check(Math.abs(speed(level, 2, 4)) > 1 && Math.abs(speed(level, 8, 4)) > 1, "en seco andan los motores: " + speed(level, 2, 4) + " y " + speed(level, 8, 4));
            check(heat(level) == BOILERS.length, "y calientan las calderas: " + heat(level));
            for (int x = 4; x < 7; x++) for (int z = 2; z < 19; z += 2) level.setBlock(engines.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), 3);
        }
        if (tick > 100 && !blown) {
            Ship s = com.leorivdia.hundimiento.ship.ShipManager.get(level, keg.body());
            if (s != null && s.blown() > 0) {
                blown = true;
                log("la polvora estalla a los " + num((tick - 90) / 20.0) + " s de rodearla el fuego: " + s.woundCount() + " bloques agrietados");
            }
        }
        if (tick > 100 && tick < 690 && tick % 10 == 0) {
            Ship s = ship(level, STRUCK.get(Damage.Kind.FUEGO));
            for (int r = 1; r <= s.sim().layout.roomCount; r++) smoke = Math.max(smoke, s.smokeIn(r));
        }
        // Si revientan muchas calderas el barco llega al fondo antes de tiempo y se aplasta: vale con haberlos visto parados.
        if (tick > 100 && speed(level, 2, 4) == 0 && speed(level, 8, 4) == 0) quiet = true;
        if (tick > 100 && tick < 690 && !lost && (Float.isNaN(speed(level, 2, 4)) || Float.isNaN(speed(level, 8, 4)))) {
            lost = true;
            Ship s = com.leorivdia.hundimiento.ship.ShipManager.get(level, engines.body());
            log("falta un motor en el tick " + tick + ": " + level.getBlockState(engines.inPlot(2, 1, 4)) + " y " + level.getBlockState(engines.inPlot(8, 1, 4)) + "; suelo " + level.getBlockState(engines.inPlot(2, 0, 4)) + "; " + (s == null ? "sin barco" : s.wreckState() + ", posado " + s.landings()));
        }
        if (tick == 690) {
            for (var e : STRUCK.entrySet()) {
                Ship s = ship(level, e.getValue());
                double water = s.sim().totalWater();
                log(e.getKey() + ": " + num(water) + " m3 dentro, " + s.woundCount() + " bloques agrietados, " + s.sim().layout.openingCount + " huecos");
                if (e.getKey() != Damage.Kind.FUEGO) check(water > 3, "la averia " + e.getKey() + " mete agua");
            }
            check(smoke > 0.1, "el fuego llena la bodega de humo: " + Math.round(100 * smoke) + "%");
            check(quiet, "bajo el agua los motores se paran: " + speed(level, 2, 4) + " y " + speed(level, 8, 4));
            int tanks = 0;
            for (int[] b : BOILERS) for (int y = 2; y < 4; y++) if (level.getBlockEntity(engines.inPlot(b[0], y, b[1])) instanceof FluidTankBlockEntity) tanks++;
            check(heat(level) == 0, "y las calderas se enfrian: " + heat(level));
            check(tanks < 2 * BOILERS.length, "alguna caldera caliente revienta con el agua fria: quedan " + tanks + " de " + 2 * BOILERS.length + " depositos");
            check(blown, "el fuego hace estallar un barril de polvora");
            Ship half = com.leorivdia.hundimiento.ship.ShipManager.get(level, keg.body());
            check(half == null || half.sim() == null || half.sim().totalWater() > 20, "y la barcaza hace agua: " + (half == null || half.sim() == null ? "deshecha" : num(half.sim().totalWater()) + " m3"));
            for (Hull h : STRUCK.values()) h.body().markRemoved();
            keg.body().markRemoved();
            engines.body().markRemoved();
        }
    }

    private static float speed(ServerLevel level, int x, int z) {
        return level.getBlockEntity(engines.inPlot(x, 1, z)) instanceof GeneratingKineticBlockEntity motor ? motor.getGeneratedSpeed() : Float.NaN;
    }

    /** Calderas que reciben calor. */
    private static int heat(ServerLevel level) {
        int hot = 0;
        for (int[] b : BOILERS) {
            FluidTankBlockEntity tank = level.getBlockEntity(engines.inPlot(b[0], 2, b[1])) instanceof FluidTankBlockEntity t ? t.getControllerBE() : null;
            if (tank != null && tank.boiler.isActive() && tank.boiler.activeHeat > 0) hot++;
        }
        return hot;
    }

    private static void place(ServerLevel level, int x, int y, int z, String id, CompoundTag tag, String... properties) {
        BlockState state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
        for (int k = 0; k < properties.length; k += 2) {
            Property<?> p = state.getBlock().getStateDefinition().getProperty(properties[k]);
            state = with(state, p, properties[k + 1]);
        }
        BlockPos at = engines.inPlot(x, y, z);
        level.setBlock(at, state, Block.UPDATE_ALL);
        BlockEntity be = level.getBlockEntity(at);
        if (tag != null && be != null) {
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
        }
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return property == null ? state : state.setValue(property, property.getValue(value).orElseThrow());
    }
}
