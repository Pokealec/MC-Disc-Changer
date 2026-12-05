package com.example.discchanger;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;

/** Client only. Shows Minecraft's link prompt, then opens the default browser. */
final class SecretLink {
    private static final String URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";

    private SecretLink() {}

    static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(new ConfirmLinkScreen(confirmed -> {
            if (confirmed) Util.getPlatform().openUri(URL);
            minecraft.setScreen(null);
        }, URL, true));
    }
}
