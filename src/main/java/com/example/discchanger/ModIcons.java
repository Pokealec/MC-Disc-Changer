package com.example.discchanger;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Client only. Each mod's own logo, read from its jar, when it has one. */
final class ModIcons {
    private static final Map<String, Logo> CACHE = new HashMap<>();

    private ModIcons() {}

    record Logo(ResourceLocation texture, int width, int height) {
        /** Draws the logo to fit inside a square of the given size, keeping its proportions. */
        void draw(GuiGraphics graphics, int x, int y, int size) {
            double scale = (double) size / Math.max(width, height);
            int w = Math.max(1, (int) Math.round(width * scale));
            int h = Math.max(1, (int) Math.round(height * scale));
            graphics.blit(texture, x + (size - w) / 2, y + (size - h) / 2, w, h, 0, 0, width, height, width, height);
        }
    }

    /** Null if the mod has no usable logo. */
    static Logo logo(String modId) {
        if (!CACHE.containsKey(modId)) CACHE.put(modId, load(modId));
        return CACHE.get(modId);
    }

    private static Logo load(String modId) {
        if (modId.equals("minecraft")) return null;
        try {
            IModInfo info = ModList.get().getModContainerById(modId).map(c -> c.getModInfo()).orElse(null);
            if (info == null) return null;
            Optional<String> file = info.getLogoFile();
            if (file.isEmpty()) return null;
            Path path = info.getOwningFile().getFile().findResource(file.get());
            try (InputStream in = Files.newInputStream(path)) {
                NativeImage image = NativeImage.read(in);
                DynamicTexture texture = new DynamicTexture(image);
                ResourceLocation id = new ResourceLocation(DiscChangerMod.MODID, "modlogo/" + modId);
                Minecraft.getInstance().getTextureManager().register(id, texture);
                texture.setFilter(true, false);
                return new Logo(id, image.getWidth(), image.getHeight());
            }
        } catch (Exception | LinkageError e) {
            return null;
        }
    }
}
