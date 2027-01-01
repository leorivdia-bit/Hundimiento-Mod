package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que un barco va perdiendo desde que desaparece bajo el agua hasta que se queda quieto. Un casco entero y lleno baja casi intacto; medio barco que
 * baja con la rotura por delante, como la popa del Titanic, se va deshaciendo: el agua se mete por el extremo abierto y le arranca las chapas, y el aire
 * que le queda dentro revienta. Al llegar al fondo, el agua que lleva dentro sale por los costados, y la que bajaba detras le cae encima.
 */
final class Ruin {
    /** Parte del casco que puede llegar a perder por el camino. */
    private static final double MOST = 0.05;
    /** Bloques que tiene que tener para que le pase todo esto. A un bote no. */
    private static final int SMALL = 300;

    private final Ship ship;
    private double lost;
    /** Planchas que le ha arrancado el agua al caer: unas pocas, las que el corte dejo a medio soltar. El acero que aguanto la rotura aguanta tambien el agua. */
    private int peeled;
    private long next, slamAt = -1, suckUntil = -1;
    private double hit;
    private int slumps;
    private boolean under;

    Ruin(Ship ship) {
        this.ship = ship;
    }

    /** Bloques que se le han arrancado mientras caia. */
    int lost() {
        return (int) lost;
    }

    void tick(long now) {
        if (Config.DEFORMACION.get() <= 0 || ship.isTower() || ship.sim() == null || ship.body.isRemoved()) return;
        if (slamAt >= 0 && now >= slamAt) {
            slamAt = -1;
            downblast(hit);
            slumps = 4;
        }
        if (toOpen > 0 && now % 2 == 0) burst(hit);
        // Las cubiertas del corte no caen de una vez: van cediendo.
        if (slumps > 0 && now % 9 == 0 && !ship.isMoulding()) {
            slumps--;
            ship.plating().slump(Math.min(0.65, 0.065 * hit));
            ship.groan(1);
        }
        if (!ship.sunk()) {
            under = false;
            return;
        }
        if (!under) {
            under = true;
            suckUntil = now + 80;
        }
        if (now < suckUntil && now % 2 == 0) suck();
        if (ship.landings() == 0 && now >= next) {
            double speed = ship.motion().length();
            next = now + 8 + ship.level().random.nextInt(Math.max(4, (int) (160 / Math.max(2, speed))));
            if (speed > 3 && blocks() > SMALL) peel(speed);
        }
    }

    // ---------------------------------------------------------------- al partirse

    /** Por el corte asoman las cubiertas y los costados desgarrados, y lo que iba suelto cerca, como las calderas, se va al fondo por su cuenta. */
    void tear() {
        Vector3d[] end = ship.torn();
        HullGrid g = ship.grid();
        if (end == null || g == null || ship.sim() == null || blocks() < SMALL) return;
        RandomSource random = ship.level().random;
        boolean alongX = ship.sim().alongX;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d cut = pose.transformPositionInverse(new Vector3d(end[0])), way = pose.orientation().transformInverse(new Vector3d(end[1]));
        int at = (int) Math.floor(alongX ? cut.x : cut.z), into = (alongX ? way.x : way.z) > 0 ? -1 : 1, cross = alongX ? g.nz : g.nx;
        for (int k = 0, done = ship.plating().moulded() ? 99 : 0; k < 40 && done < Math.min(6, 1 + cross / 6); k++) {
            BlockPos from = spot(g, alongX, at + into * (1 + random.nextInt(4)), random);
            if (from == null || !ship.isWall(from)) continue;
            // Una plancha de cubierta o de costado, segun lo que haya.
            Direction.Axis flat = ship.isWall(from.above()) || ship.isWall(from.below()) ? alongX ? Direction.Axis.Z : Direction.Axis.X : Direction.Axis.Y;
            if (rip(from, flat, 3 + random.nextInt(3), 2 + random.nextInt(2), new Vector3d(end[1]).mul(0.8 + random.nextDouble()).add(0, -0.3, 0))) done++;
        }
        int loose = 0;
        for (int k = 0; k < 500 && loose < 10; k++) {
            BlockPos p = spot(g, alongX, at + into * random.nextInt(8), random);
            if (p == null || !heavy(ship.level().getBlockState(p))) continue;
            loose++;
            Breaker.launch(ship, List.of(p), ship.motion().fma(1.5 + random.nextDouble(), end[1]), random);
        }
        ship.hurt();
    }

    private static BlockPos spot(HullGrid g, boolean alongX, int along, RandomSource random) {
        int x = alongX ? along : g.ox + random.nextInt(g.nx), z = alongX ? g.oz + random.nextInt(g.nz) : along;
        BlockPos p = new BlockPos(x, g.oy + random.nextInt(g.ny), z);
        int i = g.indexOfBlock(p.getX(), p.getY(), p.getZ());
        return i < 0 || g.solid[i] == 0 ? null : p;
    }

    private static boolean heavy(BlockState state) {
        return state.getBlock() instanceof AbstractFurnaceBlock || state.is(BlockTags.ANVIL) || state.is(BlockTags.CAULDRONS);
    }

    // ---------------------------------------------------------------- mientras cae

    /** El agua que entra por el extremo abierto levanta las chapas del borde y se las lleva. Si baja con el extremo cerrado por delante, resbala por fuera. */
    private void peel(double speed) {
        Vector3d[] end = ship.torn();
        HullGrid g = ship.grid();
        if (end == null || g == null || ship.isHinged() || lost > MOST * blocks() || peeled >= Math.min(5, 1 + Math.min(g.nx, g.nz) / 8)) return;
        double face = ship.motion().dot(end[1]) / Math.max(0.1, speed);
        if (face < -0.3) return;
        RandomSource random = ship.level().random;
        boolean alongX = ship.sim().alongX;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d cut = pose.transformPositionInverse(new Vector3d(end[0])), way = pose.orientation().transformInverse(new Vector3d(end[1]));
        int at = (int) Math.floor(alongX ? cut.x : cut.z), into = (alongX ? way.x : way.z) > 0 ? -1 : 1;
        // Se va comiendo el casco desde el borde hacia dentro.
        int deep = 3;
        for (int k = 0; k < 6; k++) {
            Direction side = random.nextInt(3) == 0 ? Direction.UP : alongX ? random.nextBoolean() ? Direction.NORTH : Direction.SOUTH : random.nextBoolean() ? Direction.EAST : Direction.WEST;
            BlockPos p = skin(g, alongX, at + into * random.nextInt(deep), side, 0.25 + 0.7 * random.nextDouble(), random);
            if (p == null) continue;
            Vector3d out = pose.orientation().transform(new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ()));
            if (rip(p, side.getAxis(), 3 + random.nextInt(4), 2 + random.nextInt(3), ship.motion().mul(0.35).fma(2 + 1.5 * random.nextDouble(), out).add(0, 1, 0))) {
                Vector3d w = pose.transformPosition(new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5));
                peeled++;
                next += 60;
                boolean metal = ship.isMetal();
                ship.level().playSound(null, w.x, w.y, w.z, metal ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 2, 0.5f);
                return;
            }
        }
    }

    /** La primera chapa que se encuentra entrando por ese lado, en un corte del barco y a esa parte de su altura. */
    private BlockPos skin(HullGrid g, boolean alongX, int along, Direction side, double part, RandomSource random) {
        int up = g.oy + (int) (part * g.ny), cross = alongX ? g.oz + random.nextInt(g.nz) : g.ox + random.nextInt(g.nx);
        BlockPos.MutableBlockPos p = switch (side.getAxis()) {
            case Y -> new BlockPos.MutableBlockPos(alongX ? along : cross, g.oy + g.ny - 1, alongX ? cross : along);
            case X -> new BlockPos.MutableBlockPos(side.getStepX() > 0 ? g.ox + g.nx - 1 : g.ox, up, along);
            case Z -> new BlockPos.MutableBlockPos(along, up, side.getStepZ() > 0 ? g.oz + g.nz - 1 : g.oz);
        };
        Direction in = side.getOpposite();
        for (int k = 0; k < Math.max(g.ny, Math.min(g.nx, g.nz)); k++, p.move(in)) {
            if (g.indexOfBlock(p.getX(), p.getY(), p.getZ()) < 0) continue;
            if (ship.isWall(p)) return p.immutable();
        }
        return null;
    }

    /** Arranca una plancha: las chapas de un mismo plano, alrededor de una, y no lo que tengan detras. */
    boolean rip(BlockPos center, Direction.Axis axis, int long_, int tall, Vector3d velocity) {
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        List<BlockPos> cells = new ArrayList<>();
        boolean turn = random.nextBoolean() && axis == Direction.Axis.Y;
        int a0 = -(turn ? tall : long_) / 2, b0 = -(turn ? long_ : tall) / 2;
        for (int a = a0; a <= -a0; a++) for (int b = b0; b <= -b0; b++) {
            if (cells.size() >= Debris.MAX_PIECES) break;
            // Las esquinas suelen quedarse agarradas.
            if (Math.abs(a) == -a0 && Math.abs(b) == -b0 && random.nextInt(3) > 0) continue;
            BlockPos p = axis == Direction.Axis.X ? center.offset(0, b, a) : axis == Direction.Axis.Z ? center.offset(a, b, 0) : center.offset(a, 0, b);
            BlockState state = level.getBlockState(p);
            if (!ship.isWall(p) || state.hasBlockEntity() || Toughness.energy(state) >= Toughness.UNBREAKABLE) continue;
            cells.add(p);
        }
        if (cells.size() < 2) return false;
        lost += cells.size();
        // Los bordes se quedan doblados hacia donde ha tirado el agua.
        Vector3d pull = ship.body.logicalPose().orientation().transformInverse(new Vector3d(velocity));
        double side = axis == Direction.Axis.X ? pull.x : axis == Direction.Axis.Y ? pull.y : pull.z;
        Breaker.launch(ship, cells, velocity, random);
        for (Direction d : Direction.values()) {
            BlockPos p = center.relative(d, 2);
            if (ship.isWall(p)) ship.setWound(p, Math.max(0.5f, ship.woundAt(p)));
        }
        Breaker.dropLoose(ship, cells, velocity, random);
        // Cada hueco, una sola vez y a la medida de lo que falta: con un rizo de mas por cada plancha, el borde de un barco que bajaba un kilometro acababa hecho un nido.
        ship.plating().edges(cells, new Vector3d(axis == Direction.Axis.X ? Math.signum(side) : 0, axis == Direction.Axis.Y ? Math.signum(side) : 0, axis == Direction.Axis.Z ? Math.signum(side) : 0), 0.5 + 0.3 * random.nextDouble());
        return true;
    }

    private double blocks() {
        double n = 0;
        for (float b : ship.sim().layout.solids.blocks) n += b;
        return Math.max(1, n);
    }

    /** Lo tocado que llega al fondo: por debajo de uno si ha bajado entero, y hasta 1.6 si ha ido reventando y perdiendo chapas. */
    double frail() {
        if (ship.sim() == null) return 1;
        double torn = Math.min(1, lost / (0.03 * blocks())), blown = Math.min(1, ship.bursts() / 8.0);
        return 0.85 + 0.75 * (0.6 * torn + 0.4 * blown);
    }

    /** Al irse a pique arrastra hacia abajo a quien este justo encima. */
    private void suck() {
        BoundingBox3dc box = ship.body.boundingBox();
        double speed = -ship.motion().y, size = Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ());
        if (speed < 0.6 || size < 16) return;
        double top = ship.seaOver((box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2);
        if (box.maxY() > top + 1 || box.maxY() < top - 12) return;
        double pull = Math.min(0.09, 0.02 + 0.012 * speed);
        for (Entity e : ship.level().getEntities((Entity) null, new AABB(box.minX() - 1, box.maxY() - 1, box.minZ() - 1, box.maxX() + 1, top + 1, box.maxZ() + 1))) {
            if (!e.isInWater() || e.isSpectator() || e instanceof Debris || e instanceof Player p && p.getAbilities().flying) continue;
            e.push(0, -pull, 0);
            e.hurtMarked = true;
        }
    }

    // ---------------------------------------------------------------- al llegar al fondo

    /** El golpe contra el fondo. */
    void strike(double speed) {
        if (Config.DEFORMACION.get() <= 0 || ship.isTower() || speed < 3 || slamAt >= 0 || ship.sim() == null || blocks() < SMALL) return;
        hit = speed;
        slamAt = ship.level().getGameTime() + 30 + ship.level().random.nextInt(30);
        toOpen = Math.max(0, (int) Math.min(7, (speed - 2) * (ship.sim().alongX ? ship.sim().layout.solids.maxX - ship.sim().layout.solids.minX : ship.sim().layout.solids.maxZ - ship.sim().layout.solids.minZ) / 90.0 + ship.level().random.nextDouble()));
        tries = 12 * toOpen;
    }

    /** Costados que todavia tiene que abrir el agua de dentro, y sitios en los que aun puede probar. Van de uno en uno: abrirlos todos en el mismo instante se notaba. */
    private int toOpen, tries;

    /** El casco se para de golpe y el agua de dentro no: sale por los costados, cerca del fondo, y los abre hacia fuera. */
    private void burst(double speed) {
        HullGrid g = ship.grid();
        if (g == null) return;
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        boolean alongX = ship.sim().alongX;
        SolidBricks s = ship.sim().layout.solids;
        int first = alongX ? g.ox + s.minX : g.oz + s.minZ, length = Math.max(1, alongX ? s.maxX - s.minX : s.maxZ - s.minZ);
        Pose3dc pose = ship.body.logicalPose();
        SeaFloor floor = SeaFloor.of(level);
        int opened = 0;
        for (int k = 0; k < 6 && tries > 0 && opened == 0; k++) {
            tries--;
            Direction side = alongX ? random.nextBoolean() ? Direction.NORTH : Direction.SOUTH : random.nextBoolean() ? Direction.EAST : Direction.WEST;
            BlockPos p = skin(g, alongX, first + random.nextInt(length), side, 0.1 + 0.4 * random.nextDouble(), random);
            if (p == null) continue;
            int room = ship.roomAt(p.relative(side.getOpposite()));
            if (room == 0 || ship.sim().fill(room) < 0.6) continue;
            Vector3d w = pose.transformPosition(new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)),
                    out = pose.orientation().transform(new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ()));
            double top = floor.silt.top((int) Math.floor(w.x), (int) Math.floor(w.z));
            // Lo que ya esta bajo la arena no puede abrirse.
            if (!Double.isNaN(top) && w.y < top + 1 || w.y > (Double.isNaN(top) ? w.y : top + 14)) continue;
            if (!rip(p, side.getAxis(), 3 + random.nextInt(4), 2 + random.nextInt(3), new Vector3d(out).mul(2 + 0.4 * speed).add(0, 0.5, 0))) continue;
            opened++;
            if (!Double.isNaN(top)) Seabed.plume(level, w.x + 2 * out.x, top, w.z + 2 * out.z, 0.3 * out.x, 0.3 * out.z, floor.kind((int) Math.floor(w.x), (int) Math.floor(w.z)), 1.5, 3, 4);
        }
        toOpen = tries <= 0 ? 0 : toOpen - opened;
    }

    /** Un barco arrastra detras una columna de agua que sigue bajando cuando el ya se ha parado: le cae encima y hunde techos y cubiertas. */
    private void downblast(double speed) {
        HullGrid g = ship.grid();
        if (g == null || ship.sim() == null || ship.upright() < 0.55) return;
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        boolean alongX = ship.sim().alongX;
        SolidBricks s = ship.sim().layout.solids;
        int first = alongX ? g.ox + s.minX : g.oz + s.minZ, length = Math.max(1, alongX ? s.maxX - s.minX : s.maxZ - s.minZ);
        int want = (int) Math.min(12, 1 + (speed - 2) * length / 60.0), sunken = 0;
        for (int k = 0; k < 10 * want && sunken < want; k++) {
            BlockPos p = skin(g, alongX, first + random.nextInt(length), Direction.UP, 1, random);
            if (p == null || ship.roomAt(p.below()) == 0) continue;
            // Una hondonada suave: el centro baja mas que los bordes.
            int reach = 2 + random.nextInt(2);
            ship.plating().push(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, new Vector3d(0, -1, 0), reach + 1.5, 0.5 + 0.12 * speed);
            sunken++;
        }
        ship.jolt(1.4 * speed);
        Vector3d q = ship.somewhere(random);
        level.playSound(null, q.x, q.y, q.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.5f, 0.5f);
        ship.groan(2);
        ship.hurt();
        if (sunken > 0) Hundimiento.LOG.info("El agua que bajaba detras hunde {} techos de {}", sunken, ship.body.getUniqueId());
    }
}
