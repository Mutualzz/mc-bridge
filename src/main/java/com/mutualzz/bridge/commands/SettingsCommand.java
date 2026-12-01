package com.mutualzz.bridge.commands;

import com.google.gson.JsonObject;
import com.mutualzz.bridge.BridgeSocketClient;
import com.mutualzz.bridge.MutualzzBridgePlugin;
import com.mutualzz.bridge.config.ServerFeatures;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public final class SettingsCommand implements CommandExecutor, TabCompleter {
    private static final List<String> TOGGLES = List.of("inventorySync", "remoteModeration", "remoteInventoryEdit");
    private static final List<String> COMMANDS = List.of("banCommand", "unbanCommand");
    private static final Map<String, Boolean> SWITCH_WORDS = Map.of(
            "on", true,
            "true", true,
            "enable", true,
            "off", false,
            "false", false,
            "disable", false);
    private static final String USAGE =
            "Usage: /mzsettings, /mzsettings <inventorySync|remoteModeration|remoteInventoryEdit> <on|off>"
                    + " or /mzsettings <banCommand|unbanCommand> <command>";

    private final MutualzzBridgePlugin plugin;

    public SettingsCommand(MutualzzBridgePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!OperatorOnly.check(sender)) {
            return true;
        }

        BridgeSocketClient client = plugin.getBridgeClient();
        if (client == null || !client.isReady()) {
            sender.sendMessage(Component.text(
                    "[Mutualzz] The bridge isn't connected. Settings can be changed once /mzstatus says Connected.",
                    NamedTextColor.RED));
            return true;
        }

        if (args.length == 0) {
            showSettings(sender, client.getFeatures());
            return true;
        }

        String key = matchKey(args[0]);
        if (key == null || args.length < 2) {
            sender.sendMessage(Component.text(USAGE, NamedTextColor.RED));
            return true;
        }

        JsonObject patch = new JsonObject();
        if (TOGGLES.contains(key)) {
            Boolean enabled = SWITCH_WORDS.get(args[1].toLowerCase(Locale.ROOT));
            if (enabled == null || args.length > 2) {
                sender.sendMessage(Component.text(
                        "[Mutualzz] Use on or off, like /mzsettings " + key + " on.", NamedTextColor.RED));
                return true;
            }
            patch.addProperty(key, enabled);
        } else {
            String banCommand = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
            if (banCommand.startsWith("/")) {
                banCommand = banCommand.substring(1);
            }
            if (!ServerFeatures.isAllowedCommand(banCommand)) {
                sender.sendMessage(Component.text(
                        "[Mutualzz] The command must contain {name} and start with a ban or unban command"
                                + " (ban, tempban, pardon, unban, their IP variants, or e.g. litebans:ban).",
                        NamedTextColor.RED));
                return true;
            }
            patch.addProperty(key, banCommand);
        }

        client.sendSettingsUpdate(patch, sender instanceof Player player ? player.getUniqueId() : null);
        sender.sendMessage(Component.text("[Mutualzz] Saving…", NamedTextColor.YELLOW));
        return true;
    }

    private static void showSettings(CommandSender sender, ServerFeatures features) {
        sender.sendMessage(Component.text("[Mutualzz] Bridge settings", NamedTextColor.AQUA));
        if (features == null) {
            sender.sendMessage(Component.text("  Not received from Mutualzz yet.", NamedTextColor.GRAY));
            return;
        }
        line(sender, "inventorySync", toggle(features.inventorySync()));
        line(sender, "remoteModeration", toggle(features.remoteModeration()));
        line(sender, "banCommand", Component.text(features.banCommand(), NamedTextColor.WHITE));
        line(sender, "unbanCommand", Component.text(features.unbanCommand(), NamedTextColor.WHITE));
        line(sender, "remoteInventoryEdit", toggle(features.remoteInventoryEdit()));
        sender.sendMessage(Component.text(USAGE, NamedTextColor.GRAY));
    }

    private static Component toggle(boolean enabled) {
        return enabled
                ? Component.text("on", NamedTextColor.GREEN)
                : Component.text("off", NamedTextColor.GRAY);
    }

    private static void line(CommandSender sender, String name, Component value) {
        sender.sendMessage(Component.text("  " + name + ": ", NamedTextColor.GRAY).append(value));
    }

    private static String matchKey(String typed) {
        for (String key : TOGGLES) {
            if (key.equalsIgnoreCase(typed)) {
                return key;
            }
        }
        for (String key : COMMANDS) {
            if (key.equalsIgnoreCase(typed)) {
                return key;
            }
        }
        return null;
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!OperatorOnly.allowed(sender)) {
            return List.of();
        }
        if (args.length == 1) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            return Stream.concat(TOGGLES.stream(), COMMANDS.stream())
                    .filter(key -> key.toLowerCase(Locale.ROOT).startsWith(typed))
                    .toList();
        }
        if (args.length == 2) {
            String key = matchKey(args[0]);
            if (key == null) {
                return List.of();
            }
            if (TOGGLES.contains(key)) {
                String typed = args[1].toLowerCase(Locale.ROOT);
                return List.of("on", "off").stream()
                        .filter(word -> word.startsWith(typed))
                        .toList();
            }
            BridgeSocketClient client = plugin.getBridgeClient();
            ServerFeatures features = client != null ? client.getFeatures() : null;
            if (features != null) {
                return List.of("banCommand".equals(key) ? features.banCommand() : features.unbanCommand());
            }
        }
        return List.of();
    }
}
