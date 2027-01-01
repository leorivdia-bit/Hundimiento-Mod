package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.helm.HelmBlock;
import com.leorivdia.hundimiento.net.BridgePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;

/**
 * El gobierno de un barco. El telegrafo pide marcha y las maquinas la dan a su ritmo; la pala gira despacio, y el barco responde como los de verdad: primero
 * no pasa nada, luego empieza a caer y luego cuesta pararlo. El giro sigue el modelo de Nomoto, el que se usa para los pilotos automaticos, con los numeros
 * de las pruebas de mar del Titanic: circulos de unas cuatro esloras y media con todo el timon metido.
 */
final class Helm {
    /** Pala maxima en grados; K y T de Nomoto en esloras. */
    static final double MOST = 35, GAIN = 0.75, LAG = 0.9;
    /** Que parte de la velocidad maxima da cada orden: parado, poca, media y toda. */
    private static final double[] SHARE = {0, 0.35, 0.65, 1};

    private final Ship ship;
    private @Nullable BlockPos wheel;
    /** Hacia donde queda la proa, en ejes del barco. */
    private Direction bow = Direction.NORTH;
    private int order;
    /** Lo que dan las maquinas, de -1 a 1; la pala y a donde se la quiere llevar, en grados, positivo a estribor. */
    private double power, rudder, wanted;
    private double turning, bite, speed, top;
    private final Vector3d screw = new Vector3d();
    @Nullable UUID captain;
    private boolean alive = true, changed;
    final Steam steam;
    private long horn = -1000;
    private long sent;

    Helm(Ship ship, CompoundTag data) {
        this.ship = ship;
        steam = new Steam(ship, data);
        if (!data.contains("puente")) return;
        CompoundTag tag = data.getCompound("puente");
        wheel = BlockPos.of(tag.getLong("rueda")).offset(ship.body.getPlot().getCenterBlock());
        bow = Direction.from3DDataValue(tag.getByte("proa"));
        order = tag.getByte("orden");
        power = tag.getDouble("maquinas");
        rudder = wanted = tag.getDouble("pala");
    }

    /** La proa, si el barco tiene rueda; si no, null. */
    @Nullable Direction bow() {
        return wheel == null ? null : bow;
    }

    void save(CompoundTag data) {
        steam.save(data);
        if (wheel == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putLong("rueda", wheel.subtract(ship.body.getPlot().getCenterBlock()).asLong());
        tag.putByte("proa", (byte) bow.get3DDataValue());
        tag.putByte("orden", (byte) order);
        tag.putDouble("maquinas", power);
        tag.putDouble("pala", rudder);
        data.put("puente", tag);
    }

    /** Alguien coge la rueda. */
    void take(ServerPlayer player, BlockPos at, BlockState state) {
        wheel = at.immutable();
        bow = state.getValue(HelmBlock.FACING);
        SolidBricks s = ship.sim().layout.solids;
        // La proa va a lo largo del barco: un timon puesto de lado no hace que navegue de costado.
        boolean along = s.maxX - s.minX > s.maxZ - s.minZ;
        double lx = s.maxX - s.minX + 1, lz = s.maxZ - s.minZ + 1;
        if (Math.max(lx, lz) > 1.4 * Math.min(lx, lz) && bow.getAxis() != (along ? Direction.Axis.X : Direction.Axis.Z)) bow = along ? Direction.EAST : Direction.SOUTH;
        captain = player.getUUID();
        changed = true;
    }

    void leave() {
        captain = null;
        changed = true;
    }

    void order(int order, double rudder) {
        order = Math.max(-3, Math.min(3, order));
        wanted = MOST * Math.max(-1, Math.min(1, rudder));
        if (order != this.order) {
            this.order = order;
            changed = true;
            Vector3d p = at();
            if (p != null) ship.level().playSound(null, p.x, p.y, p.z, Sounds.TELEGRAPH, SoundSource.BLOCKS, 1, 1);
        }
    }

    void horn(long now) {
        if (now - horn < 50 || !alive || sunk()) return;
        horn = now;
        List<Vector3d> mouths = ship.funnels();
        Vector3d p = mouths.isEmpty() ? at() : mouths.getFirst();
        if (p == null || ShipWater.isUnder(ship.level(), p.x, p.y, p.z)) return;
        // Cuanto mas grande el barco, mas grave y mas lejos se oye.
        double length = ship.hull();
        ship.level().playSound(null, p.x, p.y, p.z, Sounds.HORN, SoundSource.BLOCKS, (float) Math.min(16, 4 + 0.05 * length), (float) Math.max(0.55, Math.min(1.7, 1.75 - 0.28 * Math.log(Math.max(8, length) / 8))));
        for (Vector3d m : mouths) for (int k = 0; k < 14; k++) ship.level().sendParticles(ParticleTypes.CLOUD, m.x, m.y - 0.5, m.z, 0, 0.12 * (ship.level().random.nextDouble() - 0.5), 0.35, 0.12 * (ship.level().random.nextDouble() - 0.5), 1);
    }

    private @Nullable Vector3d at() {
        return wheel == null ? null : ship.body.logicalPose().transformPosition(new Vector3d(wheel.getX() + 0.5, wheel.getY() + 0.8, wheel.getZ() + 0.5));
    }

    @Nullable BlockPos wheel() {
        return wheel;
    }

    private boolean sunk() {
        return ship.sunk() || ship.isPiece();
    }

    /** Velocidad que alcanza un barco de esa eslora a toda maquina, en m/s: la de los de verdad segun su numero de Froude, hasta unos veintitres nudos. */
    static double fastest(double length) {
        return Config.MAQUINAS.get() * Math.min(11.8, 0.27 * Math.sqrt(9.81 * Math.max(6, length)));
    }

    boolean running() {
        return wheel != null && (Math.abs(power) > 0.01 || order != 0) || Math.abs(turning) > 1e-3 && captain != null;
    }

    double power() {
        return power;
    }

    double rudder() {
        return rudder;
    }

    void tick(ServerLevel level, long now) {
        steam.tick(level, now, wheel == null ? 0 : Math.abs(power), ship.motorised());
        if (wheel == null) return;
        if (now % 10 == 0 && level.isLoaded(wheel) && !(level.getBlockState(wheel).getBlock() instanceof HelmBlock)) {
            wheel = null;
            order = 0;
            power = 0;
            captain = null;
            changed = true;
            tell(now);
            return;
        }
        boolean was = alive;
        alive = !sunk() && !ship.dark();
        if (was != alive) changed = true;
        // Las maquinas tardan mas en coger marcha cuanto mas grandes son; con agua en ellas se paran.
        double goal = alive ? Math.signum(order) * Math.min(steam.limit(), SHARE[Math.abs(order)]) : 0, length = ship.hull(), pace = 0.05 / (alive ? 2.5 + 0.045 * length : 3);
        power += Math.max(-pace, Math.min(pace, goal - power));
        // La pala, a unos dos grados y medio por segundo en un transatlantico; en uno pequeno, mucho mas viva.
        double hand = 0.05 * Math.max(2.4, 12 - 0.11 * length);
        if (alive || captain != null) rudder += Math.max(-hand, Math.min(hand, wanted - rudder));
        if (now % 5 == 0) smoke(level, now);
        if (changed || now - sent >= (captain != null ? 4 : 20) && (steam.pressure() > 0.5 && now - sent > 60 || Math.abs(power) > 0.01 || Math.abs(rudder - wanted) > 0.1 || captain != null)) tell(now);
    }

    /** Lo que echan las chimeneas a toda marcha. */
    private void smoke(ServerLevel level, long now) {
        double fire = Math.max(Math.abs(power), Math.min(1, steam.pressure() / 15) * 0.5);
        if (fire < 0.05 || now % 10 == 5 && fire < 0.5) return;
        for (Vector3d m : ship.funnels()) {
            if (ShipWater.isUnder(level, m.x, m.y, m.z)) continue;
            for (ServerPlayer p : level.players()) if (p.distanceToSqr(m.x, m.y, m.z) < 200 * 200)
                level.sendParticles(p, Math.abs(power) > 0.8 ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE, true, m.x + level.random.nextDouble() - 0.5, m.y, m.z + level.random.nextDouble() - 0.5, 0, 0.01 * (level.random.nextDouble() - 0.5), 0.06 + 0.03 * Math.abs(power), 0.01 * (level.random.nextDouble() - 0.5), 1);
        }
    }

    private void tell(long now) {
        changed = false;
        sent = now;
        int id = -1;
        ServerPlayer who = captain == null ? null : ship.level().getServer().getPlayerList().getPlayer(captain);
        if (who != null) id = who.getId();
        BridgePayload payload = new BridgePayload(ship.body.getUniqueId(), wheel == null ? BlockPos.ZERO.asLong() : wheel.asLong(), (byte) bow.get3DDataValue(), (byte) order, (float) power, (float) rudder, alive, (float) bite, id,
                (float) (screw.x - ship.sim().layout.ox), (float) (screw.y - ship.sim().layout.oy), (float) (screw.z - ship.sim().layout.oz), (float) top,
                (float) steam.pressure(), (float) steam.water(), (float) Math.min(999, steam.minutes()), (byte) (ship.motorised() ? 0 : steam.trouble()));
        for (UUID each : ship.body.getTrackingPlayers()) {
            ServerPlayer p = ship.level().getServer().getPlayerList().getPlayer(each);
            if (p != null) PacketDistributor.sendToPlayer(p, payload);
        }
    }

    /**
     * El empuje y el giro en un paso de fisica, en ejes del barco. resist da lo que frena el agua a esa velocidad: a toda maquina el barco se queda en la que le
     * toca por su eslora, y arranca y se para con la inercia que tiene.
     */
    void push(double mass, double weight, Matrix3dc inertia, double cx, double cy, double cz, Vector3d linear, Vector3d angular, Vector3d up, double dt, java.util.function.DoubleUnaryOperator resist, Vector3d impulse, Vector3d torque) {
        if (wheel == null || Math.abs(power) < 0.004 && captain == null && Math.abs(turning) < 1e-4) return;
        var l = ship.sim().layout;
        SolidBricks s = l.solids;
        Vector3d ahead = new Vector3d(bow.getStepX(), 0, bow.getStepZ());
        ahead.fma(-ahead.dot(up), up);
        if (ahead.lengthSquared() < 0.25) return;
        ahead.normalize();
        // La helice, bajo la popa.
        boolean x = bow.getAxis() == Direction.Axis.X;
        double stern = x ? bow.getStepX() > 0 ? s.minX : s.maxX + 1 : bow.getStepZ() > 0 ? s.minZ : s.maxZ + 1, deep = s.minY + Math.min(3, 0.12 * (s.maxY - s.minY + 1));
        screw.set(l.ox + (x ? stern : (s.minX + s.maxX + 1) / 2.0), l.oy + deep, l.oz + (x ? (s.minZ + s.maxZ + 1) / 2.0 : stern));
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(screw));
        double under = 0, reach = Math.max(0.6, 0.05 * Math.min(s.maxX - s.minX, s.maxZ - s.minZ));
        for (int k = -1; k <= 1; k++) if (p.y + k * reach < ship.seaOver(p.x, p.z)) under += 1 / 3.0;
        bite += (under - bite) * Math.min(1, 4 * dt);
        double length = ship.hull(), v = linear.dot(ahead);
        speed = v;
        top = fastest(length);
        double go = Math.abs(power) * top * (power < 0 ? 0.6 : 1), way = Math.signum(power);
        if (go > 0.01) {
            // Parado, una helice empuja mas que a su marcha; y frenando, tambien.
            double slip = Math.max(0, 1 - v * way / go), thrust = resist.applyAsDouble(go) * (1 + 0.6 * Math.min(1.5, slip)) * bite;
            thrust = Math.min(thrust, 0.12 * weight);
            if (v * way < go * 1.02) impulse.fma(way * thrust * dt, ahead);
        }
        // El timon solo gobierna con agua que le pase por delante: la que trae el barco y la que le echa la helice.
        double flow = v + (power > 0 ? 0.3 * go * bite : 0), held = under > 0 ? bite : 0;
        double goal = -GAIN * Math.toRadians(rudder) * flow / length * held, lag = LAG * length / Math.max(1.2, Math.abs(v));
        turning += (goal - turning) * Math.min(1, dt / lag);
        if (held < 0.1 || Math.abs(flow) < 0.05 && Math.abs(turning) < 1e-3) {
            turning *= 1 - Math.min(1, dt);
            return;
        }
        double off = turning - angular.dot(up), most = 0.05 * weight * length * dt * Math.min(1, 0.2 + Math.abs(flow) / 3);
        Vector3d twist = inertia.transform(new Vector3d(up).mul(off * Math.min(1, 1.6 * dt)));
        if (twist.length() > most) twist.normalize(most);
        if (twist.isFinite()) torque.add(twist);
    }
}
