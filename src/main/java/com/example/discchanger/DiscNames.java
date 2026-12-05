package com.example.discchanger;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Short disc names for commands, such as "cat", with the mod name added when shared. */
public final class DiscNames {
    private DiscNames() {}

    private static ResourceLocation key(Item item) {
        return ForgeRegistries.ITEMS.getKey(item);
    }

    public static String shortName(Item item) {
        return key(item).getPath().replaceFirst("^(music_disc_|music_disk_|record_|disc_)", "");
    }

    public static String modName(Item item) {
        String id = key(item).getNamespace();
        if (id.equals("minecraft")) return "MC";
        return ModList.get().getModContainerById(id)
                .map(mod -> mod.getModInfo().getDisplayName()).orElse(id);
    }

    public static String label(Item item, List<Item> all) {
        String name = shortName(item);
        boolean shared = all.stream().filter(other -> shortName(other).equals(name)).count() > 1;
        return shared ? name + " " + modName(item) : name;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "");
    }

    /** The mod ID matching a mod ID or mod name, among mods that have discs. Null if none. */
    public static String findMod(String input, List<Item> all) {
        String wanted = normalize(input);
        for (Item item : all) {
            String id = key(item).getNamespace();
            if (wanted.equals(normalize(id)) || wanted.equals(normalize(modName(item)))) return id;
        }
        return null;
    }

    /** All discs matching "name", "name mod" or a full item ID. */
    public static List<Item> find(String input, List<Item> all) {
        String wanted = normalize(input);
        List<Item> found = new ArrayList<>();
        for (Item item : all) {
            String name = shortName(item);
            if (wanted.equals(normalize(name))
                    || wanted.equals(normalize(name + modName(item)))
                    || wanted.equals(normalize(name + key(item).getNamespace()))
                    || wanted.equals(normalize(key(item).toString()))) {
                found.add(item);
            }
        }
        return found;
    }
}
