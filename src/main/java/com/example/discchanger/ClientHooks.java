package com.example.discchanger;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Client only: the /rickroll command, the settings key and opening the settings screen. */
final class ClientHooks {
    /** The chat screen closes right after a command runs, so the link prompt waits for the next tick. */
    private static boolean pending;
    private static KeyMapping openKey;

    private ClientHooks() {}

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ClientHooks::registerCommands);
        MinecraftForge.EVENT_BUS.addListener(ClientHooks::tick);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ClientHooks::registerKeys);
    }

    static void open(OpenScreenMessage message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof DiscScreen screen) screen.update(message);
        else if (minecraft.screen instanceof FilesScreen files) files.update(message);
        else minecraft.setScreen(new DiscScreen(message));
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        // Not bound to any key until the player chooses one.
        openKey = new KeyMapping("key.discchanger.gui", InputConstants.UNKNOWN.getValue(),
                "key.categories.discchanger");
        event.register(openKey);
    }

    private static void registerCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal("rickroll")
                .executes(c -> {
                    pending = true;
                    return 1;
                });
        event.getDispatcher().register(command);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (pending && minecraft.screen == null) {
            pending = false;
            SecretLink.open();
        }
        if (openKey != null) {
            while (openKey.consumeClick()) {
                if (minecraft.player != null && minecraft.screen == null) {
                    minecraft.player.connection.sendCommand("disc gui");
                }
            }
        }
    }
}
