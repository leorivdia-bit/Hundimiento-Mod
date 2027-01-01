package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;

/**
 * Sable quita un barco del mundo en cuanto asoma a un trozo de mapa sin cargar. Uno grande que se va al fondo avanza mucho mientras cae, y desaparecia a
 * media bajada: mientras se hunde y hay alguien cerca, su zona se mantiene cargada hasta que se queda quieto.
 */
public final class Vigil {
    private static final SubLevelLoadingTicketType<Unit> SINKING = SubLevelLoadingTicketType.create(ResourceLocation.fromNamespaceAndPath(Hundimiento.MOD_ID, "hundiendose"), Unit.CODEC);
    private static final double NEAR = 700;

    /** Para las pruebas, que no tienen a nadie mirando. */
    public static boolean always;

    private Vigil() {
    }

    /** Se llama al arrancar: Sable tiene que conocer el tipo antes de leer el mundo. */
    public static void register() {
    }

    static boolean watched(Ship ship) {
        if (always) return true;
        var p = ship.body.logicalPose().position();
        for (var player : ship.level().players()) {
            double dx = player.getX() - p.x(), dz = player.getZ() - p.z();
            if (dx * dx + dz * dz < NEAR * NEAR) return true;
        }
        return false;
    }

    /**
     * Uno largo tampoco puede desaparecer mientras se mira: desde la proa, la popa queda muchas veces mas lejos de lo que se carga alrededor del jugador, y
     * Sable quitaria el barco entero. Ya cargado, se aguanta un poco mas lejos para que no vaya y venga.
     */
    static boolean beside(Ship ship, boolean kept) {
        var box = ship.body.boundingBox();
        if (Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) < 48) return false;
        if (always) return true;
        double far = kept ? 150 : 100;
        for (var player : ship.level().players()) {
            double dx = Math.max(0, Math.max(box.minX() - player.getX(), player.getX() - box.maxX())), dz = Math.max(0, Math.max(box.minZ() - player.getZ(), player.getZ() - box.maxZ()));
            if (dx * dx + dz * dz < far * far) return true;
        }
        return false;
    }

    static void set(Ship ship, boolean keep) {
        if (!(SubLevelContainer.getContainer(ship.level()) instanceof ServerSubLevelContainer container) || !(ship.body instanceof ServerSubLevel body)) return;
        if (keep) container.addForceLoadTicket(body, SINKING, Unit.INSTANCE);
        else container.removeForceLoadTicket(body, SINKING, Unit.INSTANCE);
    }
}
