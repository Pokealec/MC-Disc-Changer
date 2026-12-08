package com.example.discchanger;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/** The channel between server and client, used by the settings screen. */
public final class DiscNetwork {
    private static final String PROTOCOL = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DiscChangerMod.MODID, "main"), () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));

    private DiscNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(0, OpenScreenMessage.class, OpenScreenMessage::encode,
                OpenScreenMessage::decode, OpenScreenMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, CommandMessage.class, CommandMessage::encode,
                CommandMessage::decode, CommandMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
}
