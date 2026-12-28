package com.leorivdia.hundimiento;

import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(Hundimiento.MOD_ID)
public class Hundimiento {
    public static final String MOD_ID = "hundimiento";

    public Hundimiento() {
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(MOD_ID).executes(this::status));
    }

    /** Fase 0: confirma que el mod carga y que ve a los demas. */
    private int status(CommandContext<CommandSourceStack> context) {
        String message = "Hundimiento " + version(MOD_ID)
                + " | Sable " + version("sable")
                + " | Create " + version("create")
                + " | Aeronautics " + version("aeronautics");
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static String version(String modId) {
        return ModList.get().getModContainerById(modId)
                .map(mod -> mod.getModInfo().getVersion().toString())
                .orElse("no encontrado");
    }
}
