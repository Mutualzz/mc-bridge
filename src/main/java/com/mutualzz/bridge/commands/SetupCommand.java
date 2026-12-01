package com.mutualzz.bridge.commands;

import com.mutualzz.bridge.MutualzzBridgePlugin;
import com.mutualzz.bridge.config.ConfigCheck;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class SetupCommand implements CommandExecutor, TabCompleter {
    private static final Pattern SETUP_CODE = Pattern.compile("^[A-Z0-9]{6}$");
    private static final String USAGE = "Usage: /mzsetup <code> [serverId], /mzsetup new [serverId] or /mzsetup cancel";

    private final MutualzzBridgePlugin plugin;

    public SetupCommand(MutualzzBridgePlugin plugin) {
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
        String first = args.length > 0 ? args[0] : "new";

        if (first.equalsIgnoreCase("cancel")) {
            boolean cancelled = plugin.cancelSetupSession();
            sender.sendMessage(Component.text(
                    cancelled ? "[Mutualzz] Setup cancelled." : "[Mutualzz] No setup is running.",
                    NamedTextColor.YELLOW));
            return true;
        }

        boolean fromGame = first.equalsIgnoreCase("new");
        String code = fromGame ? null : first.toUpperCase(Locale.ROOT);
        if (code != null && !SETUP_CODE.matcher(code).matches()) {
            sender.sendMessage(Component.text(USAGE, NamedTextColor.RED));
            return true;
        }

        String serverId = args.length > 1
                ? args[1].toLowerCase(Locale.ROOT)
                : plugin.getConfig().getString("serverId", "survival");
        if (serverId == null || !ConfigCheck.SERVER_ID.matcher(serverId).matches()) {
            sender.sendMessage(Component.text(
                    "[Mutualzz] The server ID can only use letters, numbers, _ and - (up to 64).",
                    NamedTextColor.RED));
            return true;
        }

        plugin.startSetupSession(sender, code, serverId);
        sender.sendMessage(Component.text(
                fromGame
                        ? "[Mutualzz] Asking the hub for a setup code…"
                        : "[Mutualzz] Pairing this server as \"" + serverId + "\"…",
                NamedTextColor.YELLOW));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (args.length == 1 && OperatorOnly.allowed(sender)) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            return List.of("new", "cancel").stream()
                    .filter(option -> option.startsWith(typed))
                    .toList();
        }
        return List.of();
    }
}
