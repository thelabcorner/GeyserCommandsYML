package dev.xhue.geyserCommandsYML.core;

import java.util.List;
import java.util.Map;

/**
 * Writes {@link CommandLists} as commands.yml text. The Geyser extension uses this for add and remove, because it has
 * no comment-preserving YAML library. Comments that an admin added to the file are not kept.
 */
public final class CommandsYamlWriter {

    private static final String NL = "\n";

    private CommandsYamlWriter() {
    }

    public static String write(CommandLists lists) {
        StringBuilder out = new StringBuilder();
        out.append("# GeyserCommandsYML - commands Bedrock players see in command suggestions").append(NL);
        out.append("# This file was rewritten by /geysercommands add or remove, so earlier comments are gone.").append(NL);
        out.append("# Write commands as players type them, with or without the leading slash.").append(NL);
        out.append(NL);
        writeList(out, CommandLists.GLOBAL_KEY, lists.global(), "");

        if (lists.hasGroupLists()) {
            out.append(NL);
            out.append("# Extra commands for members of a LuckPerms group (Paper plugin only).").append(NL);
            out.append(CommandLists.BY_GROUP_KEY).append(':').append(NL);
            for (Map.Entry<String, List<String>> group : lists.byGroup().entrySet()) {
                writeList(out, quote(group.getKey()), group.getValue(), "  ");
            }
        }
        return out.toString();
    }

    private static void writeList(StringBuilder out, String key, List<String> entries, String indent) {
        out.append(indent).append(key).append(':');
        if (entries.isEmpty()) {
            out.append(" []").append(NL);
            return;
        }
        out.append(NL);
        for (String entry : entries) {
            out.append(indent).append("  - ").append(quote(entry)).append(NL);
        }
    }

    /** YAML double-quoted scalar. Escapes backslashes, quotes and control characters. */
    static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\x%02x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
