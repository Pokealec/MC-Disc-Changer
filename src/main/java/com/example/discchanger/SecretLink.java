package com.example.discchanger;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;

import java.time.LocalDate;
import java.time.Month;

/** Client only. Shows Minecraft's link prompt, then opens the default browser. */
final class SecretLink {
    private static final String URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&autoplay=1";

    /** The usual link, or the April Fools one on April 1st. Autoplay is always added. */
    private static String link() {
        LocalDate today = LocalDate.now();
        if (today.getMonth() != Month.APRIL || today.getDayOfMonth() != 1) return URL;
        String url = DiscConfig.APRIL_FOOLS_URL.get();
        return url.contains("autoplay=") ? url : url + (url.contains("?") ? "&" : "?") + "autoplay=1";
    }

    private SecretLink() {}

    static void open() {
        String url = link();
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(new ConfirmLinkScreen(confirmed -> {
            if (confirmed) Util.getPlatform().openUri(url);
            minecraft.setScreen(null);
        }, url, true));
    }
}
