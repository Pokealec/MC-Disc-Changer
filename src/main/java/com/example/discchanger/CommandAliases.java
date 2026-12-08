package com.example.discchanger;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Extra spellings that still work but are not registered as commands, so they never show up
 * as suggestions. Each is rewritten to the one standard command before it runs.
 */
final class CommandAliases {
    /** The only older command names still accepted. Not registered, so never suggested. */
    private static final Map<String, String> OLD_NAMES = Map.of(
            "discblacklist", "disc blacklist", "discwhitelist", "disc whitelist");
    private static final Set<String> LIST_WORDS = Set.of("list", "show", "display");

    private CommandAliases() {}

    /** The standard form of a command line, or the same text if it is already standard. */
    static String rewrite(String input) {
        String text = input.startsWith("/") ? input.substring(1) : input;
        int space = text.indexOf(' ');
        String first = space < 0 ? text : text.substring(0, space);
        String mapped = OLD_NAMES.get(first);
        if (mapped != null) text = mapped + (space < 0 ? "" : text.substring(space));

        String[] words = text.trim().split("\\s+");
        if (words.length < 2 || !words[0].equals("disc")) return text;
        String second = words[1].toLowerCase(Locale.ROOT);
        if (words.length == 2 && second.equals("clear")) return "disc clearodds";
        if (words.length == 2 && (second.equals("default") || second.equals("normal"))) return "disc reset";
        if (words.length == 3 && (second.equals("blacklist") || second.equals("whitelist"))
                && LIST_WORDS.contains(words[2].toLowerCase(Locale.ROOT))) {
            return "disc " + second;
        }
        return text;
    }
}
