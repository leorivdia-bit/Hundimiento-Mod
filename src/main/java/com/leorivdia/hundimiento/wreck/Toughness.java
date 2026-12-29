package com.leorivdia.hundimiento.wreck;

import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Cuanto aguanta cada bloque. La energia que absorbe un casco al chocar es proporcional al material que se aplasta
 * (Minorsky, 1959); aqui cada bloque tiene la suya segun su dureza y su resistencia a explosiones. Solo hilo del servidor.
 */
public final class Toughness {
    public static final double UNBREAKABLE = 1e12;
    private static final Reference2DoubleOpenHashMap<BlockState> ENERGY = new Reference2DoubleOpenHashMap<>();

    static {
        ENERGY.defaultReturnValue(-1);
    }

    private Toughness() {
    }

    /** Energia, en kJ (toneladas por m2/s2), que hace falta para destrozar el bloque: tablones unos 300, hierro unos 1000. */
    public static double energy(BlockState state) {
        if (state.isAir()) return 0;
        double e = ENERGY.getDouble(state);
        if (e < 0) ENERGY.put(state, e = compute(state));
        return e;
    }

    private static double compute(BlockState state) {
        double hardness, bulk = 1;
        try {
            hardness = state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            double volume = 0;
            for (AABB box : shape.toAabbs()) volume += box.getXsize() * box.getYsize() * box.getZsize();
            bulk = Math.max(0.12, Math.min(1, volume));
        } catch (RuntimeException e) {
            hardness = 1;
        }
        if (hardness < 0) return UNBREAKABLE;
        double base = 0.5 * hardness + 0.5 * Math.min(30, state.getBlock().getExplosionResistance());
        double energy = 80 * Math.pow(base, 1.5) * bulk;
        if (isSoil(state)) energy = Math.max(energy, 150);
        if (isIce(state)) energy = Math.max(energy, 900);
        return Math.max(4, energy);
    }

    /** Tension que aguanta como parte del casco, en kPa. */
    public static double stress(BlockState state) {
        double e = energy(state);
        return e <= 4 ? 0 : 10000 * Math.sqrt(Math.min(e, 4000) / 1000);
    }

    /** Diferencia de presion que aguanta una pared de un bloque de grosor, en metros de agua. */
    public static double pressure(BlockState state) {
        if (state.getSoundType() == SoundType.GLASS) return state.getBlock().getExplosionResistance() > 1 ? 60 : 10;
        return 0.53 * Math.pow(energy(state), 0.75);
    }

    /** Terreno blando: se aparta y se amontona en lugar de romperse. */
    public static boolean isSoil(BlockState state) {
        return state.is(BlockTags.SAND) || state.is(BlockTags.DIRT) || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    public static boolean isIce(BlockState state) {
        return state.is(BlockTags.ICE) || state.getBlock() instanceof IceBlock;
    }

    public static boolean isSnow(BlockState state) {
        return state.getBlock() instanceof SnowLayerBlock;
    }

    /**
     * Si en un barco hace de chapa. Casi nadie construye un casco con bloques de hierro: se usa hormigon, terracota o piedra del color que toca, y tiene que
     * crujir y romperse como el acero al que representa. La madera, la lana, el cristal y la tierra no.
     */
    public static boolean isPlating(BlockState state) {
        if (isMetal(state)) return true;
        SoundType sound = state.getSoundType();
        if (sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.NETHER_WOOD || sound == SoundType.WOOL || sound == SoundType.GLASS
                || state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || state.is(BlockTags.WOOL) || isSoil(state) || isIce(state)) return false;
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE);
    }

    public static boolean isMetal(BlockState state) {
        SoundType sound = state.getSoundType();
        return sound == SoundType.METAL || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK || sound == SoundType.ANVIL
                || sound == SoundType.CHAIN || sound == SoundType.LANTERN;
    }
}
