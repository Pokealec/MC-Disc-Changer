package com.example.discchanger;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Chat display of the lists: one mod per line, with links to each mod's discs. */
public final class DiscListView {
    private static final int PER_PAGE = 8;

    private DiscListView() {}

    private record Entry(Item item, boolean black, double percent) {}

    /** Every disc with its current list and chance, grouped by mod ID. */
    private static Map<String, List<Entry>> collect(MinecraftServer server, List<Item> all) {
        DiscBlacklist data = DiscBlacklist.get(server);
        double[] odds = data.odds(all, server.getGameRules().getBoolean(DiscBlacklist.RULE),
                server.getGameRules().getBoolean(DiscBlacklist.SIMPLE));
        Map<String, List<Entry>> mods = new TreeMap<>();
        for (int i = 0; i < all.size(); i++) {
            Item item = all.get(i);
            mods.computeIfAbsent(BuiltInRegistries.ITEM.getKey(item).getNamespace(), key -> new ArrayList<>())
                    .add(new Entry(item, data.contains(item), odds[i] * 100));
        }
        return mods;
    }

    public static int overview(CommandSourceStack source, boolean blacklist, int page) {
        List<Item> all = DiscPool.all();
        Map<String, List<Entry>> shown = new LinkedHashMap<>();
        collect(source.getServer(), all).forEach((id, entries) -> {
            if (entries.stream().anyMatch(e -> e.black() == blacklist)) shown.put(id, entries);
        });
        String title = blacklist ? "Disc Blacklist" : "Disc Whitelist";
        double secret = DiscBlacklist.get(source.getServer()).getSecretPercent();
        if (secret != DiscBlacklist.DEFAULT_SECRET_PERCENT) {
            send(source, Component.literal("Rickroll Disc chance is " + BigDecimal.valueOf(secret)
                            .stripTrailingZeros().toPlainString() + "%, not the default. ")
                    .withStyle(ChatFormatting.RED)
                    .append(link("[reset]", "/disc rickroll clear", "Restore the default chance", ChatFormatting.AQUA)));
        }
        if (shown.isEmpty()) return send(source, header(source, title).append(": none"));

        List<String> ids = new ArrayList<>(shown.keySet());
        int pages = (ids.size() + PER_PAGE - 1) / PER_PAGE;
        int current = Math.min(page, pages);
        send(source, header(source, title));
        for (String id : ids.subList((current - 1) * PER_PAGE, Math.min(current * PER_PAGE, ids.size()))) {
            List<Entry> entries = shown.get(id);
            long black = entries.stream().filter(Entry::black).count();
            long white = entries.size() - black;
            boolean disabled = DiscBlacklist.get(source.getServer()).isModDisabled(id);
            String status = disabled ? "disabled" : black == 0 ? "all available" : white == 0 ? "all blacklisted" : "partial";
            MutableComponent line = Component.literal(modName(entries)).withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(" (" + status + ")").withStyle(ChatFormatting.GRAY));
            if (white > 0) line.append(" ").append(link("[whitelist " + white + "]",
                    "/disc whitelist view " + id, "Show whitelisted discs", ChatFormatting.GREEN));
            if (black > 0) line.append(" ").append(link("[blacklist " + black + "]",
                    "/disc blacklist view " + id, "Show blacklisted discs", ChatFormatting.RED));
            boolean same = entries.stream().map(e -> percent(e.percent())).distinct().count() == 1;
            line.append(Component.literal(" " + (same ? percent(entries.get(0).percent()) + " each" : "Mixed %"))
                    .withStyle(ChatFormatting.AQUA));
            send(source, line);
        }
        String base = (blacklist ? "/disc blacklist" : "/disc whitelist") + " page ";
        return send(source, pager(base, current, pages));
    }

    public static int mod(CommandSourceStack source, boolean blacklist, String id, int page) {
        List<Item> all = DiscPool.all();
        List<Entry> entries = new ArrayList<>(collect(source.getServer(), all).getOrDefault(id, List.of()));
        entries.removeIf(e -> e.black() != blacklist);
        String list = blacklist ? "blacklist" : "whitelist";
        String command = "/disc " + list;
        if (entries.isEmpty()) {
            send(source, Component.literal("No discs from " + id + " are on the " + list + "."));
            return send(source, link("[back]", command, "All mods", ChatFormatting.AQUA));
        }
        entries.sort(Comparator.comparing((Entry e) -> DiscNames.shortName(e.item()), String.CASE_INSENSITIVE_ORDER));

        int pages = (entries.size() + PER_PAGE - 1) / PER_PAGE;
        int current = Math.min(page, pages);
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        send(source, header(source, modName(entries) + " " + list + " (" + entries.size() + ")"));
        for (Entry e : entries.subList((current - 1) * PER_PAGE, Math.min(current * PER_PAGE, entries.size()))) {
            MutableComponent line = Component.literal(" " + DiscNames.label(e.item(), all))
                    .append(Component.literal("  " + percent(e.percent())).withStyle(ChatFormatting.AQUA));
            if (data.isLocked(e.item())) line.append(Component.literal(" [locked]").withStyle(ChatFormatting.GRAY));
            send(source, line);
        }
        return send(source, pager(command + " view " + id + " ", current, pages)
                .append(" ").append(link("[back]", command, "All mods", ChatFormatting.AQUA)));
    }

    private static MutableComponent header(CommandSourceStack source, String title) {
        MinecraftServer server = source.getServer();
        String mode = !server.getGameRules().getBoolean(DiscBlacklist.RULE) ? " (blacklist off)"
                : server.getGameRules().getBoolean(DiscBlacklist.SIMPLE) ? " (simple mode)" : "";
        return Component.literal("== " + title + mode + " ==").withStyle(ChatFormatting.GOLD);
    }

    private static MutableComponent pager(String base, int page, int pages) {
        MutableComponent line = Component.empty();
        if (page > 1) line.append(link("[< previous page]", base + (page - 1), "Page " + (page - 1),
                ChatFormatting.AQUA)).append(" ");
        line.append("Page " + page + "/" + pages);
        if (page < pages) line.append(" ").append(link("[next page >]", base + (page + 1), "Page " + (page + 1),
                ChatFormatting.AQUA));
        return line;
    }

    private static MutableComponent link(String text, String command, String hover, ChatFormatting color) {
        return Component.literal(text).withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    private static String modName(List<Entry> entries) {
        String name = DiscNames.modName(entries.get(0).item());
        return name.equals("MC") ? "Minecraft (MC)" : name;
    }

    private static String percent(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    private static int send(CommandSourceStack source, Component text) {
        source.sendSuccess(() -> text, false);
        return 1;
    }
}
