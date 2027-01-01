package com.leorivdia.hundimiento.plate;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.helm.HelmBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Los bloques de casco del mod, de todas las epocas, y su pestana del inventario. */
public final class Hulls {
    /** De que hace cada bloque en el armazon: ver Mould. */
    public enum Role {
        STEEL_RIVETED, STEEL_WELDED, BULKHEAD, DOUBLE_BOTTOM, STEEL_DECK, ALUMINIUM, GRP, CARBON, TIMBER, COPPERED, SAIL, CONTAINER
    }

    /** Como es un dibujo: su nombre, si va en dieciseis colores, el color que lleva si no, si sus piezas van a rompejuntas, como suena y de que hace. */
    public enum Style {
        REMACHADA("plancha_remachada", "casco", true, 0, true, SoundType.METAL, Role.STEEL_RIVETED),
        SOLDADA("plancha_soldada", "soldada", true, 0, true, SoundType.METAL, Role.STEEL_WELDED),
        MAMPARO("mamparo", "mamparo", false, 0xCDD0C8, false, SoundType.METAL, Role.BULKHEAD),
        MAMPARO_VERDE("mamparo_verde", "mamparo", false, 0x8FA892, false, SoundType.METAL, Role.BULKHEAD),
        MAMPARO_CORRUGADO("mamparo_corrugado", "corrugado", false, 0xC4BEAA, false, SoundType.METAL, Role.BULKHEAD),
        DOBLE_FONDO("doble_fondo", "doble_fondo", false, 0x7A3E31, false, SoundType.NETHERITE_BLOCK, Role.DOUBLE_BOTTOM),
        CUBIERTA_ACERO("cubierta_acero", "cubierta", false, 0x707476, true, SoundType.METAL, Role.STEEL_DECK),
        CUBIERTA_ACERO_ROJA("cubierta_acero_roja", "cubierta", false, 0x7E3A2E, true, SoundType.METAL, Role.STEEL_DECK),
        CUBIERTA_VERDE("cubierta_antideslizante_verde", "antideslizante", false, 0x36684E, true, SoundType.METAL, Role.STEEL_DECK),
        CUBIERTA_GRIS("cubierta_antideslizante_gris", "antideslizante", false, 0x6A6E72, true, SoundType.METAL, Role.STEEL_DECK),
        CUBIERTA_ROJA("cubierta_antideslizante_roja", "antideslizante", false, 0x8A3B2C, true, SoundType.METAL, Role.STEEL_DECK),
        CUBIERTA_AZUL("cubierta_antideslizante_azul", "antideslizante", false, 0x2F5C86, true, SoundType.METAL, Role.STEEL_DECK),
        TECA("cubierta_teca", "teca", false, 0x9A7749, true, SoundType.WOOD, Role.STEEL_DECK),
        TECA_VIEJA("cubierta_teca_vieja", "teca", false, 0x9A948A, true, SoundType.WOOD, Role.STEEL_DECK),
        TECA_SINTETICA("cubierta_teca_sintetica", "teca_sintetica", false, 0x968C7E, false, SoundType.WOOD, Role.GRP),
        CUBIERTA_PINO("cubierta_pino", "cubierta_pino", false, 0xA5824F, false, SoundType.WOOD, Role.TIMBER),
        TABLAZON("tablazon_roble", "tablazon", false, 0x8A5C36, false, SoundType.WOOD, Role.TIMBER),
        TABLAZON_NEGRA("tablazon_embreada", "tablazon", false, 0x2C2622, false, SoundType.WOOD, Role.TIMBER),
        TABLAZON_OCRE("tablazon_ocre", "tablazon", false, 0xC08A3A, false, SoundType.WOOD, Role.TIMBER),
        TABLAZON_BLANCA("tablazon_blanca", "tablazon", false, 0xF2E7CF, false, SoundType.WOOD, Role.TIMBER),
        TINGLADILLO("tingladillo_roble", "tingladillo", false, 0xA07042, false, SoundType.WOOD, Role.TIMBER),
        TINGLADILLO_BLANCO("tingladillo_blanco", "tingladillo", false, 0xF2E7CF, false, SoundType.WOOD, Role.TIMBER),
        TINGLADILLO_AZUL("tingladillo_azul", "tingladillo", false, 0x34587E, false, SoundType.WOOD, Role.TIMBER),
        TINGLADILLO_VERDE("tingladillo_verde", "tingladillo", false, 0x3E6A4C, false, SoundType.WOOD, Role.TIMBER),
        COBRE("forro_cobre", "cobre", false, 0xB86842, false, SoundType.COPPER, Role.COPPERED),
        COBRE_VIEJO("forro_cobre_viejo", "cobre", false, 0x5E8E78, false, SoundType.COPPER, Role.COPPERED),
        ALUMINIO("aluminio_naval", "aluminio", false, 0xBCC2C8, true, SoundType.METAL, Role.ALUMINIUM),
        FIBRA("fibra", "fibra", true, 0, false, SoundType.CALCITE, Role.GRP),
        CARBONO("fibra_carbono", "carbono", false, 0x3A3C42, false, SoundType.CALCITE, Role.CARBON),
        CONTENEDOR("contenedor", "contenedor", true, 0, false, SoundType.METAL, Role.CONTAINER),
        VELA("vela", "vela", true, 0, false, SoundType.WOOL, Role.SAIL);

        public final String id, art;
        public final boolean dyed, staggered;
        /** Si sus planchas son distintas unas de otras y van una traca por fuera y la siguiente por dentro. */
        public final boolean plated;
        final int paint;
        final SoundType sound;
        public final Role role;

        Style(String id, String art, boolean dyed, int paint, boolean staggered, SoundType sound, Role role) {
            this.id = id;
            this.art = art;
            this.dyed = dyed;
            this.paint = paint;
            this.staggered = staggered;
            this.plated = art.equals("casco");
            this.sound = sound;
            this.role = role;
        }
    }

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hundimiento.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Hundimiento.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Hundimiento.MOD_ID);
    private static final Map<Style, Map<DyeColor, DeferredBlock<HullBlock>>> DYED = new EnumMap<>(Style.class);
    private static final Map<Style, DeferredBlock<HullBlock>> PLAIN = new EnumMap<>(Style.class);
    public static final List<DeferredBlock<HullBlock>> ALL = new ArrayList<>();
    /** Planchas curvadas en frio, a la forma del casco. Cada una tiene mas de tres mil formas: solo en los colores de una obra viva y una obra muerta. */
    public enum Marked {
        BLACK("black", DyeColor.BLACK, HullBlock.Mark.NONE), WHITE("white", DyeColor.WHITE, HullBlock.Mark.NONE), RED("red", DyeColor.RED, HullBlock.Mark.NONE), YELLOW("yellow", DyeColor.YELLOW, HullBlock.Mark.NONE),
        GRAY("gray", DyeColor.GRAY, HullBlock.Mark.NONE), LIGHT_GRAY("light_gray", DyeColor.LIGHT_GRAY, HullBlock.Mark.NONE), BLUE("blue", DyeColor.BLUE, HullBlock.Mark.NONE), GREEN("green", DyeColor.GREEN, HullBlock.Mark.NONE),
        STRIPE("filete", DyeColor.BLACK, HullBlock.Mark.STRIPE), PORT_BLACK("portillo_black", DyeColor.BLACK, HullBlock.Mark.PORT), PORT_WHITE("portillo_white", DyeColor.WHITE, HullBlock.Mark.PORT),
        /** Como un ojo de buey en todo, pero cuadrada: la ventana de un salon o de un puente. */
        WINDOW_WHITE("ventana_white", DyeColor.WHITE, HullBlock.Mark.PORT);

        public final String id;
        final DyeColor dye;
        final HullBlock.Mark mark;

        Marked(String id, DyeColor dye, HullBlock.Mark mark) {
            this.id = id;
            this.dye = dye;
            this.mark = mark;
        }
    }

    /** Regalas, barandillas y palos. */
    public static final List<DeferredBlock<TrimBlock>> TRIM = new ArrayList<>();
    public static final DeferredBlock<net.minecraft.world.level.block.TransparentBlock> WINDOW;
    public static final DeferredBlock<AnchorBlock> ANCHOR;
    public static final List<DeferredBlock<FunnelBlock>> FUNNEL = new ArrayList<>();
    public static final List<DeferredBlock<FittingBlock>> FITTING = new ArrayList<>();

    /** Losas y escaleras de las chapas y las maderas que mas se usan: con ellas se hacen botes, casetas, brazolas y todo lo que no llega a un bloque. */
    public static final List<String> CUT = List.of("plancha_blanca", "plancha_negra", "plancha_roja", "plancha_gris", "plancha_crema", "teca", "tingladillo_blanco");

    public static final Map<Marked, DeferredBlock<ShapedPlate>> SHAPED = new EnumMap<>(Marked.class);

    private static BlockBehaviour.Properties plating(DyeColor dye) {
        return BlockBehaviour.Properties.of().mapColor(dye.getMapColor()).sound(SoundType.METAL).strength(3, 6).requiresCorrectToolForDrops();
    }

    private static final List<DeferredItem<BlockItem>> SHOWN = new ArrayList<>();
    public static final DeferredItem<Riveter> RIVETER = ITEMS.registerItem("remachadora", Riveter::new, new Item.Properties().stacksTo(1));

    /** Pintura de barco, y no de lana: el rojo de los fondos, el crema de las chimeneas, el blanco roto. */
    public static int paint(DyeColor dye) {
        return switch (dye) {
            case WHITE -> 0xF6EAD0;
            case ORANGE -> 0xC4622A;
            case MAGENTA -> 0x9C3E84;
            case LIGHT_BLUE -> 0x5E9CC4;
            case YELLOW -> 0xD8A068;
            case LIME -> 0x6FA23A;
            case PINK -> 0xD48C98;
            case GRAY -> 0x4C5054;
            case LIGHT_GRAY -> 0xB6B2A6;
            case CYAN -> 0x2C7884;
            case PURPLE -> 0x5E3A7C;
            case BLUE -> 0x24406E;
            case BROWN -> 0x5C4030;
            case GREEN -> 0x3A5A38;
            case RED -> 0x8E4A36;
            case BLACK -> 0x373635;
        };
    }

    static {
        for (Style s : Style.values()) {
            if (s.dyed) for (DyeColor dye : ORDER()) DYED.computeIfAbsent(s, k -> new EnumMap<>(DyeColor.class)).put(dye, add(s, dye, s.id + "_" + dye.getName(), paint(dye)));
            else PLAIN.put(s, add(s, null, s.id, s.paint));
        }
        // La traca con el filete dorado y las planchas con su portillo, planas y conformadas.
        for (Marked m : Marked.values()) {
            if (m.mark != HullBlock.Mark.NONE) {
                DeferredBlock<HullBlock> flat = BLOCKS.registerBlock("plancha_" + m.id, q -> m.mark == HullBlock.Mark.PORT ? new PortBlock(q, Style.REMACHADA, m.dye, paint(m.dye), m == Marked.WINDOW_WHITE) : new HullBlock(q, Style.REMACHADA, m.dye, paint(m.dye), m.mark), m.mark == HullBlock.Mark.PORT ? plating(m.dye).noOcclusion() : plating(m.dye));
                ALL.add(flat);
                SHOWN.add(ITEMS.registerSimpleBlockItem(flat));
            }
            DeferredBlock<ShapedPlate> block = BLOCKS.registerBlock("plancha_conformada_" + m.id, q -> m.mark == HullBlock.Mark.PORT ? new ShapedPort(q, Style.REMACHADA, m.dye, paint(m.dye), m == Marked.WINDOW_WHITE) : new ShapedPlate(q, Style.REMACHADA, m.dye, paint(m.dye), m.mark), plating(m.dye).noOcclusion().dynamicShape());
            SHAPED.put(m, block);
            SHOWN.add(ITEMS.registerSimpleBlockItem(block));
        }
        for (Object[] t : new Object[][]{{"regala_blanca", TrimBlock.Kind.RAIL_CAP, paint(DyeColor.WHITE)}, {"regala_negra", TrimBlock.Kind.RAIL_CAP, paint(DyeColor.BLACK)}, {"amurada_blanca", TrimBlock.Kind.BULWARK, paint(DyeColor.WHITE)}, {"barandilla_blanca", TrimBlock.Kind.RAILING, 0xF6EAD0},
                {"palo_ocre", TrimBlock.Kind.MAST, 0xB98C58}, {"palo_ocre_fino", TrimBlock.Kind.TOPMAST, 0x8A6238}, {"palo_blanco", TrimBlock.Kind.MAST, 0xF6EAD0}, {"palo_blanco_fino", TrimBlock.Kind.STANCHION, 0xF6EAD0}, {"pluma_blanca", TrimBlock.Kind.BOOM, 0xF6EAD0}}) {
            DeferredBlock<TrimBlock> block = BLOCKS.registerBlock((String) t[0], q -> new TrimBlock(q, (TrimBlock.Kind) t[1], (Integer) t[2]), BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(2, 5).noOcclusion().dynamicShape());
            TRIM.add(block);
            SHOWN.add(ITEMS.registerSimpleBlockItem(block));
        }
        for (String id : CUT) {
            boolean wood = id.equals("teca") || id.startsWith("tingladillo");
            BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(wood ? MapColor.WOOD : MapColor.METAL).sound(wood ? SoundType.WOOD : SoundType.METAL).strength(wood ? 2.2f : 3, wood ? 3 : 6);
            SHOWN.add(ITEMS.registerSimpleBlockItem(BLOCKS.registerBlock(id + "_losa", net.minecraft.world.level.block.SlabBlock::new, p)));
            SHOWN.add(ITEMS.registerSimpleBlockItem(BLOCKS.registerBlock(id + "_escalera", q -> new net.minecraft.world.level.block.StairBlock(net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState(), q), p)));
        }
        WINDOW = BLOCKS.registerBlock("ventana_blanca", net.minecraft.world.level.block.TransparentBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).sound(SoundType.GLASS).strength(1, 2).noOcclusion());
        SHOWN.add(ITEMS.registerSimpleBlockItem(WINDOW));
        ANCHOR = BLOCKS.registerBlock("ancla", AnchorBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.ANVIL).strength(4, 8).noOcclusion());
        SHOWN.add(ITEMS.registerSimpleBlockItem(ANCHOR));
        for (Object[] t : new Object[][]{{"chimenea_ocre", DyeColor.YELLOW, paint(DyeColor.YELLOW)}, {"chimenea_negra", DyeColor.BLACK, paint(DyeColor.BLACK)}, {"chimenea_roja", DyeColor.RED, 0xB23A2A}, {"chimenea_blanca", DyeColor.WHITE, paint(DyeColor.WHITE)}, {"chimenea_gris", DyeColor.GRAY, paint(DyeColor.GRAY)}}) {
            DeferredBlock<FunnelBlock> block = BLOCKS.registerBlock((String) t[0], q -> new FunnelBlock(q, (DyeColor) t[1], (Integer) t[2]), plating((DyeColor) t[1]).noOcclusion().dynamicShape());
            FUNNEL.add(block);
            SHOWN.add(ITEMS.registerSimpleBlockItem(block));
        }
        for (Object[] t : new Object[][]{{"manguerote_blanco", FittingBlock.Kind.COWL, 0xF6EAD0}, {"bita_negra", FittingBlock.Kind.BOLLARD, 0x26262A}, {"cabrestante_negro", FittingBlock.Kind.CAPSTAN, 0x2C2C30}, {"cadena_ancla", FittingBlock.Kind.CABLE, 0x35322F}, {"molinete_negro", FittingBlock.Kind.WINDLASS, 0x2C2C30}, {"cofa_ocre", FittingBlock.Kind.NEST, paint(DyeColor.WHITE)}, {"helice_tres", FittingBlock.Kind.SCREW_3, 0xB08A48}, {"helice_cuatro", FittingBlock.Kind.SCREW_4, 0xB08A48}}) {
            DeferredBlock<FittingBlock> block = BLOCKS.registerBlock((String) t[0], q -> new FittingBlock(q, (FittingBlock.Kind) t[1], (Integer) t[2]), BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3, 6).noOcclusion());
            FITTING.add(block);
            SHOWN.add(ITEMS.registerSimpleBlockItem(block));
        }
        TABS.register("barcos", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.hundimiento")).icon(() -> HelmBlock.ITEM.get().getDefaultInstance()).displayItems((where, out) -> {
            out.accept(HelmBlock.ITEM.get());
            out.accept(HelmBlock.BOILER_ITEM.get());
            out.accept(HelmBlock.ENGINE_ITEM.get());
            out.accept(RIVETER.get());
            for (String id : Hulls.TAB) out.accept(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Hundimiento.MOD_ID, id)));
        }).build());
    }

    /**
     * Lo que se ensena en la pestana, en el orden en que se construye un barco. Lo demas sigue existiendo, para los mundos que lo tengan puesto, pero no estorba: eran variantes casi iguales, o
     * piezas que ya pone sola la remachadora.
     */
    public static final List<String> TAB = List.of(
            // El casco: se curva solo al ponerlo
            "plancha_conformada_black", "plancha_conformada_white", "plancha_conformada_red", "plancha_conformada_gray", "plancha_conformada_light_gray", "plancha_conformada_blue", "plancha_conformada_green", "plancha_conformada_yellow",
            "plancha_conformada_filete", "plancha_conformada_portillo_black", "plancha_conformada_portillo_white", "plancha_conformada_ventana_white",
            // Casetas y paredes: chapa que no se curva nunca
            "plancha_remachada_white", "plancha_remachada_black", "plancha_remachada_red", "plancha_remachada_gray", "plancha_remachada_light_gray", "plancha_remachada_blue", "plancha_remachada_green", "plancha_remachada_yellow",
            "plancha_portillo_white", "plancha_portillo_black", "plancha_ventana_white",
            "plancha_blanca_losa", "plancha_blanca_escalera", "plancha_negra_losa", "plancha_negra_escalera", "plancha_roja_losa", "plancha_roja_escalera", "plancha_gris_losa", "plancha_gris_escalera",
            // Cubiertas y mamparos
            "cubierta_teca", "cubierta_pino", "cubierta_acero", "cubierta_acero_roja", "cubierta_antideslizante_verde", "teca_losa", "teca_escalera", "mamparo", "doble_fondo",
            // Barcos de madera y de vela
            "tablazon_roble", "tablazon_embreada", "tablazon_blanca", "tingladillo_roble", "tingladillo_blanco", "tingladillo_blanco_losa", "tingladillo_blanco_escalera", "forro_cobre", "vela_white",
            // Bordas, palos y gruas
            "barandilla_blanca", "amurada_blanca", "regala_blanca", "palo_ocre", "palo_ocre_fino", "palo_blanco", "palo_blanco_fino", "pluma_blanca",
            // Chimeneas
            "chimenea_ocre", "chimenea_negra", "chimenea_roja", "chimenea_blanca",
            // Pertrechos
            "ancla", "cadena_ancla", "molinete_negro", "cabrestante_negro", "bita_negra", "manguerote_blanco", "cofa_ocre", "helice_tres", "helice_cuatro", "contenedor_red", "contenedor_blue", "contenedor_orange");

    /** La plancha en curva de ese color y esa clase, o null si no la hay. */
    public static @Nullable ShapedPlate shaped(HullBlock flat) {
        if (flat instanceof ShapedPlate s) return s;
        if (flat.style != Style.REMACHADA || flat instanceof FunnelBlock) return null;
        for (Map.Entry<Marked, DeferredBlock<ShapedPlate>> e : SHAPED.entrySet()) if (e.getKey().dye == flat.dye && e.getKey().mark == flat.mark && (e.getKey() == Marked.WINDOW_WHITE) == flat.square()) return e.getValue().get();
        return null;
    }

    /** El bloque recto del que sale una plancha en curva. */
    public static HullBlock straight(ShapedPlate plate) {
        if (plate.mark == HullBlock.Mark.NONE) return get(Style.REMACHADA, plate.dye);
        for (DeferredBlock<HullBlock> b : ALL) if (b.get().mark == plate.mark && b.get().dye == plate.dye && b.get().square() == plate.square()) return b.get();
        return get(Style.REMACHADA, plate.dye);
    }

    private Hulls() {
    }

    /** De claro a oscuro y luego los colores, como se escogen al pintar un barco. */
    private static DyeColor[] ORDER() {
        return new DyeColor[]{DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK, DyeColor.BROWN, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK};
    }

    private static DeferredBlock<HullBlock> add(Style s, @Nullable DyeColor dye, String id, int paint) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(dye != null ? dye.getMapColor() : s.sound == SoundType.WOOD ? MapColor.WOOD : MapColor.METAL).sound(s.sound);
        if (s.sound == SoundType.WOOD || s.sound == SoundType.WOOL) p.strength(s.sound == SoundType.WOOL ? 0.8f : 2.2f, 3).ignitedByLava();
        else p.strength(3, 6).requiresCorrectToolForDrops();
        DeferredBlock<HullBlock> block = BLOCKS.registerBlock(id, q -> new HullBlock(q, s, dye, paint), p);
        ALL.add(block);
        SHOWN.add(ITEMS.registerSimpleBlockItem(block));
        return block;
    }

    public static HullBlock get(Style s, @Nullable DyeColor dye) {
        return s.dyed ? DYED.get(s).get(dye == null ? DyeColor.WHITE : dye).get() : PLAIN.get(s).get();
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
    }
}
