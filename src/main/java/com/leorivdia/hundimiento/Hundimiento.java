package com.leorivdia.hundimiento;

import com.leorivdia.hundimiento.client.ClientShips;
import com.leorivdia.hundimiento.net.BendPayload;
import com.leorivdia.hundimiento.net.StrainPayload;
import com.leorivdia.hundimiento.net.LayoutPayload;
import com.leorivdia.hundimiento.net.PanelPayload;
import com.leorivdia.hundimiento.net.PatinaPayload;
import com.leorivdia.hundimiento.net.FlotsamPayload;
import com.leorivdia.hundimiento.net.SiltPayload;
import com.leorivdia.hundimiento.net.SmokePayload;
import com.leorivdia.hundimiento.net.StatePayload;
import com.leorivdia.hundimiento.net.WaterPayload;
import com.leorivdia.hundimiento.net.WoundsPayload;
import com.leorivdia.hundimiento.net.DrawnPayload;
import com.leorivdia.hundimiento.client.Drawn;
import com.leorivdia.hundimiento.ship.Splitting;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Blasts;
import com.leorivdia.hundimiento.ship.Buckets;
import com.leorivdia.hundimiento.ship.Doors;
import com.leorivdia.hundimiento.ship.Repairs;
import com.leorivdia.hundimiento.ship.Stale;
import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Sediment;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

@Mod(Hundimiento.MOD_ID)
public final class Hundimiento {
    public static final String MOD_ID = "hundimiento";
    public static final Logger LOG = LogUtils.getLogger();

    public Hundimiento(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SERVER);
        ShipWater.server = ShipManager.WATER;
        modBus.addListener(Hundimiento::registerPayloads);
        Debris.TYPES.register(modBus);
        com.leorivdia.hundimiento.wreck.Scrap.BLOCK.getId();
        Sediment.BLOCKS.register(modBus);
        com.leorivdia.hundimiento.wreck.Scrap.ENTITIES.register(modBus);
        com.leorivdia.hundimiento.ship.Vigil.register();
        com.leorivdia.hundimiento.helm.HelmBlock.register(modBus);
        com.leorivdia.hundimiento.plate.Hulls.register(modBus);
        NeoForge.EVENT_BUS.addListener(ShipManager::onLevelTick);
        NeoForge.EVENT_BUS.addListener(ShipManager::onPhysicsTick);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Meter::onStart);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Meter::onEnd);
        NeoForge.EVENT_BUS.addListener(ShipManager::onServerStarting);
        NeoForge.EVENT_BUS.addListener(ShipManager::onServerStopping);
        NeoForge.EVENT_BUS.addListener(ShipManager::onServerStopped);
        NeoForge.EVENT_BUS.addListener(Commands::register);
        NeoForge.EVENT_BUS.addListener(Commands::tickPanel);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Footing::onTick);
        NeoForge.EVENT_BUS.addListener(Buckets::onUse);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Spill::onDrops);
        NeoForge.EVENT_BUS.addListener(Repairs::onUse);
        NeoForge.EVENT_BUS.addListener(Doors::onUse);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Refit::onPlace);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Refit::onBreak);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Refit::onTick);
        NeoForge.EVENT_BUS.addListener(com.leorivdia.hundimiento.ship.Refit::onServerTick);
        NeoForge.EVENT_BUS.addListener(Stale::onBreathe);
        NeoForge.EVENT_BUS.addListener(Blasts::onExplosion);
        NeoForge.EVENT_BUS.addListener(Blasts::onLevelTick);
        SubLevelHeatMapManager.addSplitListener(ShipManager::onSplit);
        if (System.getProperty("hundimiento.prueba") != null) Prueba.start();
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("10");
        registrar.playToClient(LayoutPayload.TYPE, LayoutPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(PanelPayload.TYPE, PanelPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(FlotsamPayload.TYPE, FlotsamPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(SiltPayload.TYPE, SiltPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(com.leorivdia.hundimiento.net.SeaPayload.TYPE, com.leorivdia.hundimiento.net.SeaPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(com.leorivdia.hundimiento.net.FlarePayload.TYPE, com.leorivdia.hundimiento.net.FlarePayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(SmokePayload.TYPE, SmokePayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(StatePayload.TYPE, StatePayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(PatinaPayload.TYPE, PatinaPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(StrainPayload.TYPE, StrainPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(BendPayload.TYPE, BendPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playToClient(WoundsPayload.TYPE, WoundsPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
        registrar.playBidirectional(DrawnPayload.TYPE, DrawnPayload.CODEC, new DirectionalPayloadHandler<>((payload, context) -> Drawn.receive(payload),
                (payload, context) -> Splitting.drawn(context.player().getUUID(), payload.ticket())));
        registrar.playToClient(com.leorivdia.hundimiento.net.BridgePayload.TYPE, com.leorivdia.hundimiento.net.BridgePayload.CODEC, (payload, context) -> com.leorivdia.hundimiento.client.Bridge.receive(payload));
        registrar.playToServer(com.leorivdia.hundimiento.net.HelmPayload.TYPE, com.leorivdia.hundimiento.net.HelmPayload.CODEC, (payload, context) -> {
            if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) com.leorivdia.hundimiento.ship.Helms.receive(player, payload);
        });
        registrar.playToClient(WaterPayload.TYPE, WaterPayload.CODEC, (payload, context) -> ClientShips.receive(payload));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
