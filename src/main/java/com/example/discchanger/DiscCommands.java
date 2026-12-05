package com.example.discchanger;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** List commands work without cheats. /discrandom needs operator permission. */
public final class DiscCommands {
    private static final String[] RESET_COMMANDS = {
            "disc", "disclists", "disclist", "discchange", "discchanger", "discswap", "discswapper", "discswitch"};
    private static final String[] LIST_WORDS = {"list", "show", "display"};

    /** A space is required before the colon. */
    private static final Pattern ENDING = Pattern.compile(
            "\\s+:(persistent|stay|static|flow|change|dynamic)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern CHANCE = Pattern.compile("(.+?)\\s+(\\S+)");

    private DiscCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(listCommand("discblacklist", true));
        event.getDispatcher().register(listCommand("discwhitelist", false));
        event.getDispatcher().register(Commands.literal("disc")
                .then(Commands.literal("clear").executes(c -> clearChances(c.getSource())))
                .then(Commands.argument("input", StringArgumentType.greedyString())
                        .executes(c -> discChance(c.getSource(), StringArgumentType.getString(c, "input")))));
        for (String name : RESET_COMMANDS) {
            LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal(name);
            for (String word : new String[] {"reset", "default", "normal", "simple"}) {
                command.then(Commands.literal(word)
                        .executes(c -> reset(c.getSource(), word.equals("simple"))));
            }
            addFileCommands(command);
            event.getDispatcher().register(command);
        }
        event.getDispatcher().register(Commands.literal("discmod")
                .executes(c -> listMods(c.getSource()))
                .then(Commands.argument("input", StringArgumentType.greedyString())
                        .suggests((c, builder) -> suggestMods(builder))
                        .executes(c -> modSetting(c.getSource(), StringArgumentType.getString(c, "input")))));
        event.getDispatcher().register(Commands.literal("discrandom")
                .requires(source -> source.hasPermission(2))
                .executes(c -> random(c.getSource(), false))
                .then(Commands.literal("all").executes(c -> random(c.getSource(), true))));
    }

    private static void addFileCommands(LiteralArgumentBuilder<CommandSourceStack> command) {
        command.then(Commands.literal("export")
                .executes(c -> DiscFiles.export(c.getSource(), "disclists", false))
                .then(Commands.literal("names")
                        .executes(c -> DiscFiles.export(c.getSource(), "discnames", true))
                        .then(Commands.argument("file", StringArgumentType.word())
                                .executes(c -> DiscFiles.export(c.getSource(),
                                        StringArgumentType.getString(c, "file"), true))))
                .then(Commands.argument("file", StringArgumentType.word())
                        .executes(c -> DiscFiles.export(c.getSource(),
                                StringArgumentType.getString(c, "file"), false))));
        var file = Commands.argument("file", StringArgumentType.word())
                .executes(c -> DiscFiles.load(c.getSource(), StringArgumentType.getString(c, "file"), false));
        for (String word : new String[] {"static", "stay", "persistent"}) {
            file.then(Commands.literal(word)
                    .executes(c -> DiscFiles.load(c.getSource(), StringArgumentType.getString(c, "file"), true)));
        }
        command.then(Commands.literal("import").then(file));
    }

    /** Mod IDs that have discs, with their display names. */
    private static Map<String, String> discMods() {
        Map<String, String> mods = new TreeMap<>();
        for (Item item : DiscPool.all()) mods.put(DiscBlacklist.modId(item), DiscNames.modName(item));
        return mods;
    }

    /** Suggests mod IDs first, then actions once a mod has been typed. */
    private static CompletableFuture<Suggestions> suggestMods(SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        Map<String, String> mods = discMods();
        int space = typed.lastIndexOf(' ');
        int comma = typed.lastIndexOf(',');
        String before = space < 0 ? "" : typed.substring(0, space).trim();
        boolean wantsAction = space > comma && !before.isEmpty() && !before.endsWith(",");
        int start = wantsAction ? space + 1 : comma + 1;
        while (start < typed.length() && typed.charAt(start) == ' ') start++;
        String partial = typed.substring(start).toLowerCase(Locale.ROOT);
        SuggestionsBuilder offset = builder.createOffset(builder.getStart() + start);
        if (wantsAction) {
            for (String action : new String[] {"enable", "disable", "clear", "1", "5"}) {
                if (action.startsWith(partial)) offset.suggest(action);
            }
        } else {
            mods.forEach((id, name) -> {
                if (id.startsWith(partial) || name.toLowerCase(Locale.ROOT).startsWith(partial)) {
                    offset.suggest(id, Component.literal(name));
                }
            });
        }
        return offset.buildFuture();
    }

    /** Plain "/discmod": every mod with discs. Clicking one starts the command. */
    private static int listMods(CommandSourceStack source) {
        say(source, "Mods with discs (click one, then add a percent, clear, enable or disable):");
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        discMods().forEach((id, name) -> {
            Double chance = data.getModChance(id);
            String state = (data.isModDisabled(id) ? " [disabled]" : "")
                    + (chance == null ? "" : " [" + format(chance) + "%]");
            Component line = Component.literal(id).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/discmod " + id + " ")))
                    .append(Component.literal(" - " + name + state).withStyle(ChatFormatting.GRAY));
            source.sendSuccess(() -> line, false);
        });
        return 1;
    }

    /** "/discmod <mod> <percent | clear | enable | disable>". */
    private static int modSetting(CommandSourceStack source, String input) {
        Matcher match = CHANCE.matcher(input.trim());
        if (!match.matches()) {
            source.sendFailure(Component.literal("Use /discmod <mod> <percent, clear, enable or disable>."));
            return 0;
        }
        String action = match.group(2).toLowerCase(Locale.ROOT);
        Double percent = number(action);
        if (!action.equals("clear") && !action.equals("enable") && !action.equals("disable")
                && (percent == null || !valid(percent))) {
            return badNumber(source);
        }
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        List<Item> all = DiscPool.all();
        for (String part : match.group(1).split(",")) {
            String name = part.trim();
            String mod = DiscNames.findMod(name, all);
            if (mod == null) {
                say(source, "No mod with discs called \"" + name + "\".");
                continue;
            }
            if (action.equals("enable") || action.equals("disable")) {
                data.setModDisabled(mod, action.equals("disable"));
                say(source, mod + " discs " + action + "d.");
            } else {
                data.setModChance(mod, percent);
                say(source, mod + " disc chance: " + (percent == null ? "default" : format(percent) + "% each"));
            }
            customized(source);
        }
        return 1;
    }

    /** Both list commands accept the same words. Settings and clear are shared. */
    private static LiteralArgumentBuilder<CommandSourceStack> listCommand(String name, boolean blacklist) {
        LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal(name)
                .executes(c -> DiscListView.overview(c.getSource(), blacklist, 1))
                .then(Commands.literal("on").executes(c -> toggle(c.getSource(), true)))
                .then(Commands.literal("off").executes(c -> toggle(c.getSource(), false)))
                .then(Commands.literal("clear").executes(c -> clear(c.getSource())))
                .then(Commands.literal("exclude").executes(c -> listChance(c.getSource(), blacklist, 0.0)));
        // Targets of the clickable links in the list display.
        command.then(Commands.literal("page")
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(c -> DiscListView.overview(c.getSource(), blacklist,
                                IntegerArgumentType.getInteger(c, "page")))));
        command.then(Commands.literal("view")
                .then(Commands.argument("mod", StringArgumentType.word())
                        .executes(c -> DiscListView.mod(c.getSource(), blacklist,
                                StringArgumentType.getString(c, "mod"), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(c -> DiscListView.mod(c.getSource(), blacklist,
                                        StringArgumentType.getString(c, "mod"),
                                        IntegerArgumentType.getInteger(c, "page"))))));
        for (String word : LIST_WORDS) {
            command.then(Commands.literal(word).executes(c -> DiscListView.overview(c.getSource(), blacklist, 1)));
        }
        return command.then(Commands.argument("input", StringArgumentType.greedyString())
                .executes(c -> handle(c.getSource(), StringArgumentType.getString(c, "input"), blacklist)));
    }

    private static int random(CommandSourceStack source, boolean ignoreLists) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        List<Item> all = DiscPool.all();
        List<Item> choices = all.stream()
                .filter(item -> !data.isModDisabled(DiscBlacklist.modId(item)))
                .filter(item -> ignoreLists || !data.contains(item))
                .toList();
        if (choices.isEmpty()) {
            source.sendFailure(Component.literal("No discs available. Try /discrandom all."));
            return 0;
        }
        Item item = choices.get(player.getRandom().nextInt(choices.size()));
        ItemStack stack = new ItemStack(item);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        return say(source, "You got: " + DiscNames.label(item, all));
    }

    private static int handle(CommandSourceStack source, String input, boolean toBlacklist) {
        String text = input.trim();
        DiscBlacklist data = DiscBlacklist.get(source.getServer());

        Double general = number(text);
        if (general != null) {
            return valid(general) ? listChance(source, toBlacklist, general) : badNumber(source);
        }

        // The secret disc has its own chance and never follows the general percentage.
        String[] words = text.split("\\s+");
        if (words[0].equalsIgnoreCase("rickroll")) {
            Double percent = toBlacklist ? Double.valueOf(0) : Double.valueOf(DiscBlacklist.DEFAULT_SECRET_PERCENT);
            if (words.length > 1) percent = number(words[1]);
            if (words.length > 2 || percent == null || !valid(percent)) return badNumber(source);
            data.setSecretPercent(percent);
            customized(source);
            return say(source, "Secret disc chance: " + format(percent) + "%");
        }

        Boolean lock = null;
        Matcher ending = ENDING.matcher(text);
        if (ending.find()) {
            String word = ending.group(1).toLowerCase(Locale.ROOT);
            lock = word.equals("persistent") || word.equals("stay") || word.equals("static");
            text = text.substring(0, ending.start());
        }

        List<Item> all = DiscPool.all();
        String list = toBlacklist ? "blacklist" : "whitelist";
        for (String part : text.split(",")) {
            String name = part.trim();
            if (name.isEmpty()) continue;
            List<Item> found = DiscNames.find(name, all);
            if (found.isEmpty()) {
                say(source, "No disc called \"" + name + "\". Put a space before endings like :stay.");
                continue;
            }
            if (found.size() > 1) {
                say(source, "Several discs are called \"" + name + "\", so all " + found.size() + " are included.");
            }
            for (Item item : found) {
                String label = DiscNames.label(item, all);
                if (data.move(item, toBlacklist, lock)) {
                    customized(source);
                    String note = lock == null ? "" : lock ? " (locked)" : " (unlocked)";
                    say(source, label + " is on the " + list + note + ".");
                } else {
                    say(source, label + " is locked. End with a space and :flow or :persistent to move it.");
                }
            }
        }
        return 1;
    }

    private static Double number(String text) {
        try {
            return Double.valueOf(text.replace("%", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean valid(double value) {
        return value == 0 || (value >= 0.0001 && value <= 100);
    }

    private static int badNumber(CommandSourceStack source) {
        source.sendFailure(Component.literal("Use 0, or a number from 0.0001 to 100."));
        return 0;
    }

    private static int clear(CommandSourceStack source) {
        DiscBlacklist.get(source.getServer()).clear();
        customized(source);
        return say(source, "Disc blacklist and all locks cleared.");
    }

    private static int toggle(CommandSourceStack source, boolean on) {
        MinecraftServer server = source.getServer();
        server.getGameRules().getRule(DiscBlacklist.RULE).set(on, server);
        customized(source);
        return say(source, "Disc blacklist " + (on ? "on." : "off. Results are fully random."));
    }

    /** Any settings change by command leaves simple mode. */
    private static void customized(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        server.getGameRules().getRule(DiscBlacklist.SIMPLE).set(false, server);
    }

    private static int reset(CommandSourceStack source, boolean simple) {
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        data.resetAll();
        server.getGameRules().getRule(DiscBlacklist.RULE).set(true, server);
        server.getGameRules().getRule(DiscBlacklist.SIMPLE).set(simple, server);
        return say(source, "Disc settings reset. Simple mode " + (simple ? "on." : "off."));
    }

    /** Gives every disc currently on one list its own percentage. */
    private static int listChance(CommandSourceStack source, boolean blacklist, double percent) {
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        int count = 0;
        for (Item item : DiscPool.all()) {
            if (data.contains(item) == blacklist) {
                // Zero is already the blacklist default, so don't pin it to the disc.
                data.setOverride(item, blacklist && percent == 0 ? null : percent);
                count++;
            }
        }
        customized(source);
        return say(source, count + (blacklist ? " blacklisted" : " whitelisted")
                + " disc(s) set to " + format(percent) + "% each.");
    }

    private static int clearChances(CommandSourceStack source) {
        DiscBlacklist.get(source.getServer()).clearOverrides();
        customized(source);
        return say(source, "All disc percentages are back to default.");
    }

    /** "/disc cat, strad 5" or "/disc cat clear". */
    private static int discChance(CommandSourceStack source, String input) {
        Matcher match = CHANCE.matcher(input.trim());
        if (!match.matches()) {
            source.sendFailure(Component.literal("Use /disc <name> <percent or clear>."));
            return 0;
        }
        Double percent = null;
        if (!match.group(2).equalsIgnoreCase("clear")) {
            percent = number(match.group(2));
            if (percent == null || !valid(percent)) return badNumber(source);
        }
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        List<Item> all = DiscPool.all();
        String result = percent == null ? "default" : format(percent) + "%";
        for (String part : match.group(1).split(",")) {
            String name = part.trim();
            if (name.isEmpty()) continue;
            if (name.equalsIgnoreCase("rickroll")) {
                data.setSecretPercent(percent == null ? DiscBlacklist.DEFAULT_SECRET_PERCENT : percent);
                customized(source);
                say(source, "Secret disc chance: " + result);
                continue;
            }
            List<Item> found = DiscNames.find(name, all);
            if (found.isEmpty()) say(source, "No disc called \"" + name + "\".");
            if (found.size() > 1) say(source, "Several discs are called \"" + name + "\", so all are included.");
            for (Item item : found) {
                data.setOverride(item, percent);
                customized(source);
                say(source, DiscNames.label(item, all) + " chance: " + result);
            }
        }
        return 1;
    }

    private static String format(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static int say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
