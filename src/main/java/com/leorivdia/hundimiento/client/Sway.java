package com.leorivdia.hundimiento.client;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Los faroles colgados de un barco inclinado: cuelgan a plomo, y por ellos se ve lo que esta escorado. */
final class Sway {
    /** Un barco: su parcela y como hay que girar lo que cuelga. No se modifica: lo leen los hilos que montan el dibujo. */
    private record Hull(long plot, Quaternionf turn) {
    }

    private static final class State {
        final Vector3f drawn = new Vector3f(0, -1, 0);
        List<SectionPos> sections = List.of();
        long looked = Long.MIN_VALUE / 2;
        long plot;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static volatile Hull[] all = {};
    /** Mas de esto y se saldrian por el techo. */
    private static final float MOST = (float) Math.toRadians(78);

    private Sway() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    static boolean hangs(BlockState state) {
        return state.getBlock() instanceof LanternBlock && state.getValue(LanternBlock.HANGING) || state.getBlock() instanceof ChainBlock && state.getValue(ChainBlock.AXIS) == Direction.Axis.Y;
    }

    static Quaternionfc at(int x, int z) {
        Hull[] list = all;
        if (list.length == 0) return null;
        long key = key(x, z);
        for (Hull h : list) if (h.plot == key) return h.turn;
        return null;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!STATES.isEmpty()) {
                STATES.clear();
                all = new Hull[0];
            }
            return;
        }
        long now = mc.level.getGameTime();
        if (now % 3 != 0) return;
        boolean changed = STATES.keySet().removeIf(id -> ClientShips.byId(id) == null);
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        for (ClientShip ship : ClientShips.all()) {
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            var box = body.boundingBox();
            double dx = Math.max(0, Math.max(box.minX() - eye.x, eye.x - box.maxX())), dy = Math.max(0, Math.max(box.minY() - eye.y, eye.y - box.maxY())), dz = Math.max(0, Math.max(box.minZ() - eye.z, eye.z - box.maxZ()));
            if (dx * dx + dy * dy + dz * dz > 72 * 72) continue;
            State s = STATES.computeIfAbsent(body.getUniqueId(), k -> new State());
            if (now - s.looked > 200) {
                s.looked = now;
                s.sections = look(body);
                BlockPos center = body.getPlot().getCenterBlock();
                s.plot = key(center.getX(), center.getZ());
            }
            if (s.sections.isEmpty()) continue;
            Vector3d down = body.logicalPose().orientation().transformInverse(new Vector3d(0, -1, 0));
            Vector3f fresh = new Vector3f((float) down.x, (float) down.y, (float) down.z);
            if (s.drawn.angle(fresh) < Math.toRadians(3)) continue;
            s.drawn.set(fresh);
            changed = true;
            for (SectionPos at : s.sections) mc.levelRenderer.setSectionDirty(at.x(), at.y(), at.z());
        }
        if (!changed) return;
        List<Hull> list = new ArrayList<>();
        for (State s : STATES.values()) {
            if (s.sections.isEmpty() || s.drawn.y < -0.9995f) continue;
            float tilt = (float) Math.acos(Math.max(-1, Math.min(1, -s.drawn.y)));
            // Del techo hacia la vertical de verdad. Boca abajo del todo no hay hacia donde: da igual el lado.
            Vector3f axis = new Vector3f(0, -1, 0).cross(s.drawn);
            if (axis.lengthSquared() < 1e-6f) axis.set(1, 0, 0);
            list.add(new Hull(s.plot, new Quaternionf().rotateAxis(Math.min(MOST, tilt), axis.normalize())));
        }
        all = list.toArray(new Hull[0]);
    }

    private static List<SectionPos> look(ClientSubLevel body) {
        List<SectionPos> out = new ArrayList<>();
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir() || !sections[i].maybeHas(Sway::hangs)) continue;
                out.add(SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(i)));
            }
        }
        return out;
    }
}
