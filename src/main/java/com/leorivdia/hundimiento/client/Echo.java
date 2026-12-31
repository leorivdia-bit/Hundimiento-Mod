package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Lo que tarda el ruido en llegar. Por el aire va a unos 340 metros por segundo: una explosion a trescientos metros se ve casi un segundo antes de oirse. Por
 * el agua va cuatro veces mas deprisa. Y con la cabeza bajo el agua solo se oyen los graves de lo que suena fuera.
 */
public final class Echo {
    private static final double AIR = 343, WATER = 1480;
    private static final Set<SoundInstance> LATE = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Lo mira tambien el hilo del sonido. */
    private static volatile boolean under;
    private static long ready;
    private static int filter;
    private static boolean broken;

    private Echo() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        under = mc.level != null && Config.SONIDO.get() && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER;
        if (mc.level == null) LATE.clear();
    }

    static void onPlay(PlaySoundEvent event) {
        SoundInstance s = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.level == null || !Config.SONIDO.get()) return;
        if (LATE.remove(s) || s.isRelative() || s.isLooping() || s instanceof TickableSoundInstance || !loud(s)) return;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        double far = ear.distanceTo(new Vec3(s.getX(), s.getY(), s.getZ()));
        boolean wet = under && mc.level.getFluidState(BlockPos.containing(s.getX(), s.getY(), s.getZ())).is(FluidTags.WATER);
        int late = (int) Math.round(20 * far / (wet ? WATER : AIR));
        if (late < 2 || far > 2000) return;
        LATE.add(s);
        event.setSound(null);
        mc.getSoundManager().playDelayed(s, late);
    }

    /** Solo lo que se oye de lejos: explosiones, truenos y los ruidos grandes de los barcos. */
    private static boolean loud(SoundInstance s) {
        String name = s.getLocation().getPath();
        if (name.contains("explode") || name.contains("explosion") || name.contains("thunder")) return true;
        return s.getLocation().getNamespace().equals(Hundimiento.MOD_ID) && !name.contains("agua") && !name.contains("burbuja");
    }

    /** Desde el hilo del sonido, justo antes de que empiece a sonar: bajo el agua se le quitan los agudos. */
    public static void muffle(int source, boolean relative) {
        if (broken) return;
        try {
            long context = ALC10.alcGetCurrentContext();
            if (context == 0) return;
            if (context != ready) {
                ready = context;
                filter = 0;
                if (ModList.get().isLoaded("sound_physics_remastered") || !ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(context), "ALC_EXT_EFX")) return;
                filter = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 0.8f);
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, 0.10f);
            }
            if (filter == 0) return;
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, under && !relative ? filter : EXTEfx.AL_FILTER_NULL);
            if (AL10.alGetError() != AL10.AL_NO_ERROR) broken = true;
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            Hundimiento.LOG.warn("No se puede apagar el sonido bajo el agua", e);
        }
    }
}
