package com.leorivdia.hundimiento;

import net.minecraft.sounds.SoundEvent;

/** Los sonidos propios del mod. Estan hechos con numeros, no grabados: chapas que vibran, metal que agarra y suelta, aire por una rendija. */
public final class Sounds {
    /** Metal que resbala sobre roca o sobre otro casco. */
    public static final SoundEvent SCRAPE = of("chirrido");
    /** Un golpe que no rompe nada, y uno que deja la chapa cantando. */
    public static final SoundEvent THUD = of("golpe_sordo"), CLANG = of("golpe_fuerte");
    /** El casco que trabaja, de metal o de madera. */
    public static final SoundEvent GROAN = of("gemido"), WOOD_GROAN = of("madera_gime");
    /** Chapa que se rasga y tablas que parten. */
    public static final SoundEvent TEAR = of("rasgado"), SPLINTER = of("astillas");
    /** Aire que sale por una rendija, y agua fria sobre metal al rojo. */
    public static final SoundEvent WHISTLE = of("silbido"), STEAM = of("vapor");
    /** Lo que se oye bajo el agua cuando revienta algo grande. */
    public static final SoundEvent BOOM = of("estruendo");
    /** Todo lo que habia suelto a bordo, contra el mamparo. */
    public static final SoundEvent CRASH = of("trastos");

    /** La campana del telegrafo de maquinas, la bocina, y las maquinas en marcha. */
    public static final SoundEvent TELEGRAPH = of("telegrafo"), HORN = of("bocina"), ENGINE = of("maquinas");

    private Sounds() {
    }

    private static SoundEvent of(String name) {
        return SoundEvent.createVariableRangeEvent(Hundimiento.id(name));
    }
}
