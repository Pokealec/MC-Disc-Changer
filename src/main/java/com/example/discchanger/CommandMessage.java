package com.example.discchanger;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server: a /disc command typed by the settings screen. It runs with the player's own
 * permissions, so the operator-only setting applies exactly as if they had typed it.
 */
public final class CommandMessage {
    private static final int MAX_LENGTH = 4000;

    private final String command;

    public CommandMessage(String command) {
        this.command = command;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(command, MAX_LENGTH);
    }

    public static CommandMessage decode(FriendlyByteBuf buf) {
        return new CommandMessage(buf.readUtf(MAX_LENGTH));
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !command.startsWith("disc ") || command.contains("\n")) return;
            // The command's messages go to the screen instead of chat.
            Capture capture = new Capture();
            CommandSourceStack source = player.createCommandSourceStack().withSource(capture);
            player.server.getCommands().performPrefixedCommand(source, command);
            DiscNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    OpenScreenMessage.create(player.createCommandSourceStack(), capture.text(), capture.failed()));
        });
        ctx.setPacketHandled(true);
    }

    /** Collects what a command says. Errors arrive in red, as sendFailure makes them. */
    private static final class Capture implements CommandSource {
        private final List<String> messages = new ArrayList<>();
        private final List<String> failures = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component message) {
            TextColor color = message.getStyle().getColor();
            boolean red = color != null && color.equals(TextColor.fromLegacyFormat(ChatFormatting.RED));
            (red ? failures : messages).add(message.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }

        boolean failed() {
            return !failures.isEmpty();
        }

        /** Errors win over normal messages. */
        String text() {
            return String.join(" ", failed() ? failures : messages);
        }
    }
}
