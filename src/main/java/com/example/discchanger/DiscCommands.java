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
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.network.PacketDistributor;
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

/** Everything lives under /disc. Works without cheats, except /disc random. */
public final class DiscCommands {

    /** A space is required before the colon. */
    private static final Pattern ENDING = Pattern.compile(
            "\\s+:(persistent|stay|static|flow|change|dynamic)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern CHANCE = Pattern.compile("(.+?)\\s+(\\S+)");

    private DiscCommands() {}

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> disc = Commands.literal("disc")
                .then(listCommand("blacklist", true))
                .then(listCommand("whitelist", false))
                .then(Commands.literal("mod")
                        .executes(c -> listMods(c.getSource()))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests((c, builder) -> suggestMods(builder))
                                .executes(c -> modSetting(c.getSource(), StringArgumentType.getString(c, "input")))))
                .then(Commands.literal("random")
                        .requires(source -> source.hasPermission(2))
                        .executes(c -> random(c.getSource(), false))
                        .then(Commands.literal("all").executes(c -> random(c.getSource(), true))))
                .then(Commands.literal("clearodds").executes(c -> clearChances(c.getSource())))
                .then(Commands.literal("unlock").executes(c -> unlockAll(c.getSource())))
                .then(Commands.literal("lock").executes(c -> lockAll(c.getSource())))
                .then(Commands.literal("gui").executes(c -> gui(c.getSource())))
                .then(Commands.literal("help").executes(c -> help(c.getSource())))
                .then(Commands.literal("odds")
                        .then(Commands.argument("disc", StringArgumentType.greedyString())
                                .suggests((c, builder) -> suggestDiscs(builder))
                                .executes(c -> odds(c.getSource(), StringArgumentType.getString(c, "disc")))))
                .then(Commands.literal("undo").executes(c -> undo(c.getSource())))
                .then(Commands.literal("permissions")
                        .executes(c -> showPermissions(c.getSource()))
                        .then(Commands.literal("operators")
                                .requires(source -> source.hasPermission(2))
                                .executes(c -> setPermissions(c.getSource(), true)))
                        .then(Commands.literal("everyone")
                                .requires(source -> source.hasPermission(2))
                                .executes(c -> setPermissions(c.getSource(), false))));
        for (String word : new String[] {"reset", "simple"}) {
            disc.then(Commands.literal(word).executes(c -> reset(c.getSource(), word.equals("simple"))));
        }
        addFileCommands(disc);
        // "/disc <name> <percent or clear>". Words above take priority over disc names.
        disc.then(Commands.argument("input", StringArgumentType.greedyString())
                .executes(c -> discChance(c.getSource(), StringArgumentType.getString(c, "input"))));
        event.getDispatcher().register(disc);
    }

    /**
     * Older and extra spellings still work but are not registered, so only the standard
     * commands are suggested. They are rewritten just before running.
     */
    public static void redirectOldNames(CommandEvent event) {
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        String input = event.getParseResults().getReader().getString();
        String plain = input.startsWith("/") ? input.substring(1) : input;
        String rewritten = CommandAliases.rewrite(input);
        if (rewritten.equals(plain)) return;
        event.setParseResults(source.getServer().getCommands().getDispatcher().parse(rewritten, source));
    }

    /** Whether this source may change settings. Tells them if not. */
    static boolean allowed(CommandSourceStack source) {
        if (source.hasPermission(2)
                || !source.getServer().getGameRules().getBoolean(DiscBlacklist.OP_ONLY)) return true;
        source.sendFailure(Component.literal("Only operators can change disc settings here. You can still view them."));
        return false;
    }

    /** Opens the settings screen on the player's client. */
    private static int gui(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        DiscNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), OpenScreenMessage.create(source));
        return 1;
    }

    private static CompletableFuture<Suggestions> suggestDiscs(SuggestionsBuilder builder) {
        String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
        List<Item> all = DiscPool.all();
        for (Item item : all) {
            String label = DiscNames.label(item, all);
            if (label.toLowerCase(Locale.ROOT).startsWith(typed)) builder.suggest(label);
        }
        return builder.buildFuture();
    }

    /** "/disc odds cat": the chance that one Swapper use gives that disc. */
    private static int odds(CommandSourceStack source, String input) {
        List<Item> all = DiscPool.all();
        List<Item> found = DiscNames.find(input.trim(), all);
        if (found.isEmpty()) {
            source.sendFailure(Component.literal("No disc called \"" + input.trim() + "\"."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        double[] odds = data.odds(all, server.getGameRules().getBoolean(DiscBlacklist.RULE),
                server.getGameRules().getBoolean(DiscBlacklist.SIMPLE));
        // The secret disc is rolled first, so every other disc gets the rest.
        double rest = 1 - data.getSecretPercent() / 100;
        for (Item item : found) {
            double percent = odds[all.indexOf(item)] * 100 * rest;
            say(source, DiscNames.label(item, all) + ": " + format(Math.round(percent * 10000) / 10000.0) + "% per use"
                    + (data.isModDisabled(DiscBlacklist.modId(item)) ? " (its mod is disabled)" : "")
                    + (data.contains(item) ? " [blacklisted]" : ""));
        }
        return 1;
    }

    private static int help(CommandSourceStack source) {
        say(source, "== Music Disc Changer == (click a command to start typing it)");
        say(source, "Right-click a Disc Swapper to get a random disc. Crafting one blacklists the disc used.");
        String[][] lines = {
                {"/disc blacklist", "", "show the blacklist (click mods to open them)"},
                {"/disc whitelist", "", "show the whitelist"},
                {"/disc blacklist ", "<names>", "move discs, e.g. cat, strad. End with ' :stay' to lock, ' :flow' to unlock"},
                {"/disc whitelist ", "5", "give every whitelisted disc 5%. Also works on blacklist; 0 excludes"},
                {"/disc ", "<name> <percent|clear>", "one disc's chance"},
                {"/disc clearodds", "", "clear all disc percentages, not the lists (/disc clear does the same)"},
                {"/disc gui", "", "open the settings screen (a key can be set in Controls)"},
                {"/disc mod ", "<mod> <percent|clear|enable|disable|whitelist|blacklist|lock|unlock>", "per-mod chance, on/off, move, lock or unlock all its discs"},
                {"/disc lock", "", "lock every disc to its current list (/disc unlock undoes it)"},
                {"/disc unlock", "", "unlock every locked disc"},
                {"/disc odds ", "<name>", "the chance of getting a disc"},
                {"/disc reset", "", "reset everything. /disc simple: blacklisted discs less likely"},
                {"/disc export ", "[names] [file]", "save your settings to a file ('names' saves just a list of disc names)"},
                {"/disc import ", "<file> [static]", "load a saved file, replacing all settings (add 'static' to lock its lists)"},
                {"/disc undo", "", "undo the last bulk change (again to redo)"},
                {"/disc permissions ", "[operators|everyone]", "who may change settings"},
                {"/disc random", "", "operators only: give yourself a random disc ('all' includes the blacklist)"}};
        for (String[] line : lines) {
            String command = line[0];
            MutableComponent text = Component.literal(command + line[1]).withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to type this"))));
            text.append(Component.literal(" - " + line[2]).withStyle(ChatFormatting.GRAY));
            source.sendSuccess(() -> text, false);
        }
        return 1;
    }

    private static int lockAll(CommandSourceStack source) {
        if (!allowed(source)) return 0;
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        data.backup(source.getServer());
        int count = 0;
        for (Item item : DiscPool.all()) {
            if (data.isLocked(item)) continue;
            data.move(item, data.contains(item), Boolean.TRUE);
            count++;
        }
        customized(source);
        return say(source, count + " disc(s) locked to their lists. /disc undo reverts.");
    }

    private static int unlockAll(CommandSourceStack source) {
        if (!allowed(source)) return 0;
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        data.backup(source.getServer());
        int count = data.unlockAll();
        customized(source);
        return say(source, count + " disc(s) unlocked. /disc undo reverts.");
    }

    private static int undo(CommandSourceStack source) {
        if (!allowed(source)) return 0;
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        if (!data.hasBackup()) {
            source.sendFailure(Component.literal("Nothing to undo yet."));
            return 0;
        }
        if (!data.backupDiffers(server)) {
            source.sendFailure(Component.literal("Nothing to undo: the settings already match the last backup."));
            return 0;
        }
        long time = data.undo(server);
        return say(source, "Restored the settings from " + ago(time) + " (" + data.blacklistedCount()
                + " blacklisted, " + data.lockedCount() + " locked). Undo again to go back.");
    }

    private static String ago(long time) {
        if (time <= 0) return "an earlier time";
        long minutes = Math.max(0, (System.currentTimeMillis() - time) / 60000);
        if (minutes < 1) return "less than a minute ago";
        if (minutes < 60) return minutes + (minutes == 1 ? " minute ago" : " minutes ago");
        long hours = minutes / 60;
        if (hours < 48) return hours + (hours == 1 ? " hour ago" : " hours ago");
        return (hours / 24) + " days ago";
    }

    private static int showPermissions(CommandSourceStack source) {
        boolean opsOnly = source.getServer().getGameRules().getBoolean(DiscBlacklist.OP_ONLY);
        return say(source, "Disc settings can be changed by " + (opsOnly ? "operators only." : "everyone."));
    }

    private static int setPermissions(CommandSourceStack source, boolean opsOnly) {
        source.getServer().getGameRules().getRule(DiscBlacklist.OP_ONLY).set(opsOnly, source.getServer());
        return showPermissions(source);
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
            for (String action : new String[] {"enable", "disable", "whitelist", "blacklist", "lock", "unlock", "clear", "1", "5"}) {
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

    /** Plain "/disc mod": every mod with discs. Clicking one starts the command. */
    private static int listMods(CommandSourceStack source) {
        say(source, "Mods with discs (click one, then add a percent, clear, enable, disable, whitelist, blacklist, lock or unlock):");
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        discMods().forEach((id, name) -> {
            Double chance = data.getModChance(id);
            String state = (data.isModDisabled(id) ? " [disabled]" : "")
                    + (chance == null ? "" : " [" + format(chance) + "%]");
            Component line = Component.literal(id).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/disc mod " + id + " ")))
                    .append(Component.literal(" - " + name + state).withStyle(ChatFormatting.GRAY));
            source.sendSuccess(() -> line, false);
        });
        return 1;
    }

    /** "/disc mod <mod> <percent | clear | enable | disable>". */
    private static int modSetting(CommandSourceStack source, String input) {
        if (!allowed(source)) return 0;
        Matcher match = CHANCE.matcher(input.trim());
        if (!match.matches()) {
            source.sendFailure(Component.literal("Use /disc mod <mod> <percent, clear, enable, disable, whitelist, blacklist, lock or unlock>."));
            return 0;
        }
        String action = match.group(2).toLowerCase(Locale.ROOT);
        Double percent = number(action);
        boolean move = action.equals("whitelist") || action.equals("blacklist");
        boolean unlock = action.equals("unlock");
        boolean lock = action.equals("lock");
        if (!action.equals("clear") && !action.equals("enable") && !action.equals("disable") && !move && !unlock
                && !lock
                && (percent == null || !valid(percent))) {
            return badNumber(source);
        }
        DiscBlacklist data = DiscBlacklist.get(source.getServer());
        List<Item> all = DiscPool.all();
        for (String part : match.group(1).split(",")) {
            String name = part.trim();
            String mod = DiscNames.findMod(name, all);
            if (mod == null) {
                refuse(source, "No mod with discs called \"" + name + "\".");
                continue;
            }
            if (unlock) {
                data.backup(source.getServer());
                int unlocked = 0;
                for (Item item : all) {
                    if (DiscBlacklist.modId(item).equals(mod) && data.unlock(item)) unlocked++;
                }
                say(source, unlocked + " " + mod + " disc(s) unlocked. /disc undo reverts.");
            } else if (lock) {
                data.backup(source.getServer());
                int locked = 0;
                for (Item item : all) {
                    if (!DiscBlacklist.modId(item).equals(mod) || data.isLocked(item)) continue;
                    data.move(item, data.contains(item), Boolean.TRUE);
                    locked++;
                }
                say(source, locked + " " + mod + " disc(s) locked to their lists. /disc undo reverts.");
            } else if (move) {
                data.backup(source.getServer());
                int moved = 0;
                int locked = 0;
                for (Item item : all) {
                    if (!DiscBlacklist.modId(item).equals(mod)) continue;
                    if (data.move(item, action.equals("blacklist"), null)) moved++; else locked++;
                }
                say(source, moved + " " + mod + " disc(s) moved to the " + action + "."
                        + (locked > 0 ? " " + locked + " locked disc(s) stayed." : "") + " /disc undo reverts.");
            } else if (action.equals("enable") || action.equals("disable")) {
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
            source.sendFailure(Component.literal("No discs available. Try /disc random all."));
            return 0;
        }
        Item item = choices.get(player.getRandom().nextInt(choices.size()));
        ItemStack stack = new ItemStack(item);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        return say(source, "You got: " + DiscNames.label(item, all));
    }

    private static int handle(CommandSourceStack source, String input, boolean toBlacklist) {
        if (!allowed(source)) return 0;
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
                refuse(source, "No disc called \"" + name + "\". Put a space before endings like :stay.");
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
                    refuse(source, label + " is locked. Unlock it first (the lock box in the screen, or end with a space and :flow).");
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
        if (!allowed(source)) return 0;
        DiscBlacklist.get(source.getServer()).backup(source.getServer());
        DiscBlacklist.get(source.getServer()).clear();
        customized(source);
        return say(source, "Disc blacklist and all locks cleared. /disc undo brings them back.");
    }

    private static int toggle(CommandSourceStack source, boolean on) {
        if (!allowed(source)) return 0;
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
        if (!allowed(source)) return 0;
        DiscBlacklist.get(source.getServer()).backup(source.getServer());
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        data.resetAll();
        server.getGameRules().getRule(DiscBlacklist.RULE).set(true, server);
        server.getGameRules().getRule(DiscBlacklist.SIMPLE).set(simple, server);
        return say(source, "Disc settings reset. Simple mode " + (simple ? "on." : "off.") + " /disc undo reverts.");
    }

    /** Gives every disc currently on one list its own percentage. */
    private static int listChance(CommandSourceStack source, boolean blacklist, double percent) {
        if (!allowed(source)) return 0;
        DiscBlacklist.get(source.getServer()).backup(source.getServer());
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
        if (!allowed(source)) return 0;
        DiscBlacklist.get(source.getServer()).backup(source.getServer());
        DiscBlacklist.get(source.getServer()).clearOverrides();
        customized(source);
        return say(source, "All disc percentages are back to default. /disc undo reverts.");
    }

    /** "/disc cat, strad 5" or "/disc cat clear". */
    private static int discChance(CommandSourceStack source, String input) {
        if (!allowed(source)) return 0;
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
            if (found.isEmpty()) refuse(source, "No disc called \"" + name + "\".");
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

    /** Shown in red, and counted as a refusal by the settings screen. */
    private static void refuse(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
    }

    private static int say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
