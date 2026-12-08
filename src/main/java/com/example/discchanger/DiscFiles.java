package com.example.discchanger;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Text file export and import, kept in config/discchanger/lists. */
public final class DiscFiles {
    private DiscFiles() {}

    private record DiscLine(boolean black, boolean locked, Double chance) {}

    private record ModLine(boolean disabled, Double chance) {}

    private static Path path(String name) {
        return FMLPaths.CONFIGDIR.get().resolve("discchanger").resolve("lists").resolve(name + ".txt");
    }

    /** Names (without .txt) of the files in the lists folder. */
    public static List<String> list() {
        try (java.util.stream.Stream<Path> stream = Files.list(path("x").getParent())) {
            return stream.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".txt"))
                    .map(name -> name.substring(0, name.length() - 4))
                    .sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Map<String, List<Item>> byMod(List<Item> all) {
        Map<String, List<Item>> mods = new TreeMap<>();
        for (Item item : all) mods.computeIfAbsent(DiscBlacklist.modId(item), key -> new ArrayList<>()).add(item);
        return mods;
    }

    public static int export(CommandSourceStack source, String name, boolean namesOnly) {
        if (!DiscCommands.allowed(source)) return 0;
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        List<Item> all = DiscPool.all();
        Map<String, List<Item>> mods = byMod(all);
        List<String> out = new ArrayList<>();
        if (namesOnly) {
            out.add("# Disc names by mod. Reference only: this file can't be imported.");
            out.add("");
            mods.values().forEach(items -> {
                out.add("== " + DiscNames.modName(items.get(0)) + " ==");
                items.stream().map(DiscNames::shortName).sorted().forEach(out::add);
                out.add("");
            });
        } else {
            out.add("# Music Disc Changer settings. Lines starting with # are ignored.");
            out.add("");
            out.add("[settings]");
            out.add("blacklist = " + server.getGameRules().getBoolean(DiscBlacklist.RULE));
            out.add("simple = " + server.getGameRules().getBoolean(DiscBlacklist.SIMPLE));
            out.add("secret = " + data.getSecretPercent());
            out.add("");
            out.add("# mod = enabled or disabled, chance=percent");
            out.add("[mods]");
            Set<String> ids = new TreeSet<>(mods.keySet());
            ids.addAll(data.configuredMods());
            for (String id : ids) {
                Double chance = data.getModChance(id);
                out.add(id + " = " + (data.isModDisabled(id) ? "disabled" : "enabled")
                        + (chance == null ? "" : ", chance=" + chance));
            }
            out.add("");
            out.add("# disc = whitelist or blacklist, locked, chance=percent");
            out.add("[discs]");
            mods.values().forEach(items -> {
                out.add("");
                out.add("# " + DiscNames.modName(items.get(0)));
                for (Item item : items) {
                    Double chance = data.getOverride(item);
                    out.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)
                            + " = " + (data.contains(item) ? "blacklist" : "whitelist")
                            + (data.isLocked(item) ? ", locked" : "")
                            + (chance == null ? "" : ", chance=" + chance));
                }
            });
        }
        Path file = path(name);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return fail(source, "Export failed: " + e.getMessage());
        }
        return say(source, "Saved config/discchanger/lists/" + name + ".txt (replaces any file of that name).");
    }

    /** Reads the whole file first, so a bad line changes nothing. */
    public static int load(CommandSourceStack source, String name, boolean makeStatic) {
        if (!DiscCommands.allowed(source)) return 0;
        Map<String, String> settings = new LinkedHashMap<>();
        Map<String, ModLine> modLines = new LinkedHashMap<>();
        Map<String, DiscLine> discLines = new LinkedHashMap<>();
        List<String> lines;
        try {
            lines = Files.readAllLines(path(name), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return fail(source, "Could not read config/discchanger/lists/" + name + ".txt");
        }
        if (lines.stream().anyMatch(text -> text.trim().startsWith("=="))) {
            return fail(source, "That file is a names-only export, a reference list that can't be imported."
                    + " Use a settings export instead.");
        }
        String section = "";
        for (int number = 1; number <= lines.size(); number++) {
            String line = lines.get(number - 1).replace("\uFEFF", "").trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.equals("[settings]") || line.equals("[mods]") || line.equals("[discs]")) {
                section = line;
                continue;
            }
            String[] pair = line.split("=", 2);
            if (pair.length != 2 || section.isEmpty()) return bad(source, number);
            String key = pair[0].trim();
            String value = pair[1].trim().toLowerCase(java.util.Locale.ROOT);
            if (section.equals("[settings]")) {
                boolean flag = value.equals("true") || value.equals("false");
                if (key.equals("secret") ? percent(value) == null
                        : !(flag && (key.equals("blacklist") || key.equals("simple")))) {
                    return bad(source, number);
                }
                settings.put(key, value);
                continue;
            }
            boolean isMod = section.equals("[mods]");
            String[] parts = value.split(",");
            String state = parts[0].trim();
            if (isMod ? !(state.equals("enabled") || state.equals("disabled"))
                    : !(state.equals("whitelist") || state.equals("blacklist"))) {
                return bad(source, number);
            }
            boolean locked = false;
            Double chance = null;
            for (int i = 1; i < parts.length; i++) {
                String part = parts[i].trim();
                if (!isMod && part.equals("locked")) {
                    locked = true;
                } else if (part.startsWith("chance=") && percent(part.substring(7)) != null) {
                    chance = percent(part.substring(7));
                } else {
                    return bad(source, number);
                }
            }
            if (isMod) modLines.put(key, new ModLine(state.equals("disabled"), chance));
            else discLines.put(key, new DiscLine(state.equals("blacklist"), locked, chance));
        }
        if (discLines.isEmpty() && modLines.isEmpty() && settings.isEmpty()) {
            return fail(source, "That file has nothing to import. A names-only export can't be imported.");
        }

        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        // Everything previous is replaced. Discs not in the file end up whitelisted.
        data.backup(server);
        data.resetAll();
        modLines.forEach((mod, entry) -> {
            data.setModDisabled(mod, entry.disabled());
            data.setModChance(mod, entry.chance());
        });
        int applied = 0;
        for (Item item : DiscPool.all()) {
            DiscLine entry = discLines.get(
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString());
            if (entry == null) continue;
            data.move(item, entry.black(), entry.locked() || makeStatic ? Boolean.TRUE : null);
            data.setOverride(item, entry.chance());
            applied++;
        }
        data.setSecretPercent(settings.containsKey("secret")
                ? percent(settings.get("secret")) : DiscBlacklist.DEFAULT_SECRET_PERCENT);
        server.getGameRules().getRule(DiscBlacklist.RULE)
                .set(!"false".equals(settings.get("blacklist")), server);
        server.getGameRules().getRule(DiscBlacklist.SIMPLE)
                .set("true".equals(settings.get("simple")), server);
        return say(source, "Imported " + applied + " disc(s)" + (makeStatic ? " as static" : "")
                + ", skipped " + (discLines.size() - applied) + " not found. /disc undo reverts.");
    }

    private static Double percent(String text) {
        try {
            double value = Double.parseDouble(text.trim());
            return value >= 0 && value <= 100 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int bad(CommandSourceStack source, int line) {
        return fail(source, "Import stopped: line " + line + " is not valid. Nothing was changed.");
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
        return 0;
    }

    private static int say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
