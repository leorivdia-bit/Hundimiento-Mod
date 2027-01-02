package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.wreck.Debris;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;

@Mod(value = Hundimiento.MOD_ID, dist = Dist.CLIENT)
public final class HundimientoClient {
    /** La pintura blanca de los techos. */
    private static final int CEILING = 0xFFFFFFFF;

    /** Abre y cierra el cuadro de averias. */
    private static final KeyMapping PANEL = new KeyMapping("key.hundimiento.panel", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_H, "key.categories.hundimiento");

    public HundimientoClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        ShipWater.client = ClientShips.WATER;
        modBus.addListener(HundimientoClient::registerShaders);
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(PANEL));
        modBus.addListener((RegisterGuiLayersEvent event) -> event.registerAboveAll(Hundimiento.id("panel"), Panel::render));
        modBus.addListener((RegisterGuiLayersEvent event) -> event.registerAboveAll(Hundimiento.id("puente"), Bridge::render));
        com.leorivdia.hundimiento.plate.Sheer.client = pos -> Loft.hull(pos).rise();
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(Debris.TYPE.get(), DebrisRenderer::new);
            event.registerBlockEntityRenderer(com.leorivdia.hundimiento.helm.HelmBlock.ENTITY.get(), WheelRenderer::new);
        });
        modBus.addListener((net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event) -> event.register(WheelRenderer.WHEEL));
        modBus.addListener((net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) -> event.getModels().replaceAll((id, model) -> id.id().equals(com.leorivdia.hundimiento.wreck.Scrap.BLOCK.getId()) ? new ScrapModel(model) : model));
        modBus.addListener((net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) -> {
            java.util.Set<net.minecraft.resources.ResourceLocation> bed = new java.util.HashSet<>();
            for (net.minecraft.world.level.block.Block soil : BedModel.SOILS) bed.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(soil));
            bed.add(com.leorivdia.hundimiento.wreck.Sediment.BLOCK.getId());
            event.getModels().replaceAll((id, model) -> bed.contains(id.id()) && !id.variant().equals("inventory") ? new BedModel(model) : model);
        });
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) -> event.register((state, level, pos, index) -> {
            net.minecraft.world.level.block.state.BlockState origin = level == null || pos == null ? state : com.leorivdia.hundimiento.wreck.Scrap.origin(level, pos, state);
            return origin == state ? -1 : event.getBlockColors().getColor(origin, level, pos, index);
        }, com.leorivdia.hundimiento.wreck.Scrap.BLOCK.get()));
        modBus.addListener((net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) -> {
            HullModel.begin();
            java.util.Map<net.minecraft.resources.ResourceLocation, com.leorivdia.hundimiento.plate.HullBlock> hulls = new java.util.HashMap<>();
            for (var b : com.leorivdia.hundimiento.plate.Hulls.ALL) hulls.put(b.getId(), b.get());
            // Cada plancha conformada tiene tres mil formas y un solo dibujo, que las sabe hacer todas.
            java.util.Map<net.minecraft.resources.ResourceLocation, com.leorivdia.hundimiento.plate.ShapedPlate> shaped = new java.util.HashMap<>();
            for (var b : com.leorivdia.hundimiento.plate.Hulls.SHAPED.values()) shaped.put(b.getId(), b.get());
            java.util.Map<com.leorivdia.hundimiento.plate.HullBlock, ShapedModel> drawn = new java.util.HashMap<>();
            java.util.Map<net.minecraft.resources.ResourceLocation, com.leorivdia.hundimiento.plate.TrimBlock> trim = new java.util.HashMap<>();
            for (var b : com.leorivdia.hundimiento.plate.Hulls.TRIM) trim.put(b.getId(), b.get());
            java.util.Map<net.minecraft.resources.ResourceLocation, java.util.function.UnaryOperator<net.minecraft.client.resources.model.BakedModel>> round = new java.util.HashMap<>();
            for (var b : com.leorivdia.hundimiento.plate.Hulls.FUNNEL) round.put(b.getId(), m -> new FunnelModel(m, b.get(), event.getTextureGetter()));
            for (var b : com.leorivdia.hundimiento.plate.Hulls.FITTING) round.put(b.getId(), m -> new FittingModel(m, b.get(), event.getTextureGetter()));
            round.put(com.leorivdia.hundimiento.plate.Hulls.ANCHOR.getId(), AnchorModel::new);
            event.getModels().replaceAll((id, model) -> {
                var piece = round.get(id.id());
                if (piece != null) return piece.apply(model);
                var thin = trim.get(id.id());
                if (thin != null) return new TrimModel(model, thin, event.getTextureGetter());
                var plate = shaped.get(id.id());
                if (plate != null) return drawn.computeIfAbsent(plate, b -> new ShapedModel(model, b, event.getTextureGetter()));
                var block = hulls.get(id.id());
                if (block == null) return model;
                return block.style.plated ? drawn.computeIfAbsent(block, b -> new ShapedModel(model, b, event.getTextureGetter())) : HullModel.of(model, block, event.getTextureGetter());
            });
        });
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) -> {
            java.util.List<net.neoforged.neoforge.registries.DeferredBlock<? extends com.leorivdia.hundimiento.plate.HullBlock>> all = new java.util.ArrayList<>(com.leorivdia.hundimiento.plate.Hulls.ALL);
            all.addAll(com.leorivdia.hundimiento.plate.Hulls.SHAPED.values());
            for (var b : all) {
                int tint = b.get().tint();
                event.register((state, level, pos, index) -> index == 0 ? tint : index == 1 ? CEILING : -1, b.get());
            }
        });
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) -> {
            java.util.List<net.neoforged.neoforge.registries.DeferredBlock<? extends com.leorivdia.hundimiento.plate.HullBlock>> all = new java.util.ArrayList<>(com.leorivdia.hundimiento.plate.Hulls.ALL);
            all.addAll(com.leorivdia.hundimiento.plate.Hulls.SHAPED.values());
            for (var b : all) {
                int tint = b.get().tint();
                event.register((stack, index) -> index == 0 ? tint : index == 1 ? CEILING : -1, b.get());
            }
        });
        com.leorivdia.hundimiento.plate.Outline.SEEN[0] = Silhouette::shape;
        ScrapModel.listen();
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> guard(() -> WaterRenderer.onRenderStage(event)));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> guard(() -> Flotsam.onRenderStage(event)));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> guard(() -> Aboard.onRenderStage(event)));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> guard(() -> Wake.onRenderStage(event)));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            guard(ClientShips::tick);
            guard(Effects::tick);
            guard(Droplets::tick);
            guard(Hidden::tick);
            guard(Flotsam::tick);
            guard(Foam::tick);
            guard(Echo::tick);
            guard(Flare::emit);
            guard(Tremble::tick);
            guard(Bends::tick);
            guard(Strains::tick);
            guard(Wounds::tick);
            guard(Patina::tick);
            guard(ScrapModel::tick);
            guard(Sway::tick);
            guard(Bridge::tick);
            LocalPlayer player = Minecraft.getInstance().player;
            while (PANEL.consumeClick()) if (player != null) player.connection.sendCommand("hundimiento panel");
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition event) -> guard(() -> Effects.onStep(event)));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity event) -> guard(() -> Effects.onStep(event)));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientShips.clear());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            Drawn.clear();
            Droplets.clear();
            Hidden.clear();
            Bridge.clear();
        });
        NeoForge.EVENT_BUS.addListener(Drawn::onFrame);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) -> guard(() -> Echo.onPlay(event)));
        NeoForge.EVENT_BUS.addListener(Bridge::onInput);
        NeoForge.EVENT_BUS.addListener(Haze::onFog);
        NeoForge.EVENT_BUS.addListener(Haze::onFogColor);
        NeoForge.EVENT_BUS.addListener(Tremble::onCamera);
        if ("cliente".equals(System.getProperty("hundimiento.prueba"))) PruebaCliente.start();
    }

    private static int failures;

    /** Un error al dibujar el agua no puede cerrarle el juego a nadie: se apunta en el registro y se sigue sin ella en ese fotograma. */
    private static void guard(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            if (++failures <= 10) Hundimiento.LOG.error("Error interno al dibujar", e);
        }
    }

    private static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("agua"),
                    WaterRenderer.SURFACE_FORMAT), shader -> WaterRenderer.waterShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("chorro"),
                    WaterRenderer.SURFACE_FORMAT), shader -> WaterRenderer.jetShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("humo"),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP), shader -> WaterRenderer.smokeShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("gota"),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP), shader -> WaterRenderer.dropShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("mancha"),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP), shader -> Flotsam.slickShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Hundimiento.id("estela"),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP), shader -> Wake.shader = shader);
        } catch (IOException e) {
            Hundimiento.LOG.error("No se pueden cargar los shaders del agua interior", e);
        }
    }
}
