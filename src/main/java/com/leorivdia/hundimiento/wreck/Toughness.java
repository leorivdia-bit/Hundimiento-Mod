package com.leorivdia.hundimiento.wreck;

import com.leorivdia.hundimiento.core.Wear;
import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
     * Si en un barco hace de chapa. Casi nadie construye un casco con bloques de hierro: se usa lana, hormigon, terracota o piedra del color que toca, y tiene
     * que crujir y sonar como el acero al que representa. La madera, el cristal y la tierra no.
     */
    public static boolean isPlating(BlockState state) {
        if (isMetal(state)) return true;
        int kind = kind(state);
        if (kind == Wear.WOOD || kind == Wear.GLASS || isSoil(state) || isIce(state)) return false;
        return state.is(BlockTags.WOOL) || state.is(BlockTags.MINEABLE_WITH_PICKAXE);
    }

    /** De que hace en un barco, para saber como se arana y como se rompe: chapa, madera, cristal o piedra, con los numeros de Wear. La lana y el hormigon de un casco son chapa pintada. */
    public static int kind(BlockState state) {
        SoundType sound = state.getSoundType();
        if (sound == SoundType.GLASS) return Wear.GLASS;
        if (sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.NETHER_WOOD || sound == SoundType.LADDER || sound == SoundType.HANGING_SIGN
                || state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS)) return Wear.WOOD;
        if (isSoil(state) || isIce(state)) return Wear.STONE;
        if (sound == SoundType.STONE || sound == SoundType.DEEPSLATE || sound == SoundType.TUFF || sound == SoundType.BASALT || sound == SoundType.DEEPSLATE_BRICKS || sound == SoundType.NETHER_BRICKS) {
            String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            if (name.contains("stone") || name.contains("brick") || name.contains("deepslate") || name.contains("granite") || name.contains("diorite") || name.contains("andesite") || name.contains("tuff") || name.contains("basalt")
                    || name.contains("prismarine") || name.contains("quartz")) return Wear.STONE;
        }
        return Wear.METAL;
    }

    public static boolean isMetal(BlockState state) {
        SoundType sound = state.getSoundType();
        return sound == SoundType.METAL || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK || sound == SoundType.ANVIL
                || sound == SoundType.CHAIN || sound == SoundType.LANTERN;
    }
}
