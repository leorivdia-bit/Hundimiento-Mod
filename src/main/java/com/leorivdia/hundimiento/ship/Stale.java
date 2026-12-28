package com.leorivdia.hundimiento.ship;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** El aire viciado de una bolsa: se avisa, luego marea y al final ahoga igual que el agua. */
public final class Stale {
    private static final double HEAVY = 0.45, FOUL = 0.22, GONE = 0.06;
    /** Hasta que tick no puede respirar cada jugador, y el ultimo aviso que ha recibido. */
    private static final Map<UUID, Integer> CHOKING = new HashMap<>(), TOLD = new HashMap<>();

    private Stale() {
    }

    /** Se llama una vez por segundo mientras el jugador respira de una bolsa cerrada. fresh es lo que queda de aire bueno, de 0 a 1. */
    static void breathe(ServerPlayer player, double fresh) {
        int stage = fresh < GONE ? 3 : fresh < FOUL ? 2 : fresh < HEAVY ? 1 : 0;
        Integer before = TOLD.put(player.getUUID(), stage);
        if (stage > 0 && (before == null || before < stage)) {
            player.displayClientMessage(Component.translatable("hundimiento.aire." + stage), true);
        }
        if (stage >= 1) player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 60, 0, true, false));
        if (stage >= 2) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0, true, false));
            if (player.tickCount % 100 < 20) player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0, true, false));
            player.serverLevel().sendParticles(ParticleTypes.POOF, player.getX(), player.getEyeY(), player.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
        }
        if (stage == 3) CHOKING.put(player.getUUID(), player.tickCount + 25);
    }

    /** Dentro del humo de un incendio: escuecen los ojos, se tose y se acaba la respiracion. */
    static void smoke(ServerPlayer player, double thick) {
        if (TOLD.getOrDefault(player.getUUID(), 0) != 4) player.displayClientMessage(Component.translatable("hundimiento.humo"), true);
        TOLD.put(player.getUUID(), 4);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0, true, false));
        if (thick > 0.35) CHOKING.put(player.getUUID(), player.tickCount + 25);
    }

    public static void onBreathe(LivingBreatheEvent event) {
        if (CHOKING.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) return;
        Integer until = CHOKING.get(player.getUUID());
        if (until == null) return;
        if (player.tickCount > until || until - player.tickCount > 100) CHOKING.remove(player.getUUID());
        else event.setCanBreathe(false);
    }

    static void clear() {
        CHOKING.clear();
        TOLD.clear();
    }
}
