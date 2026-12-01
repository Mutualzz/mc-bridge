package com.mutualzz.bridge.commands;

import com.mutualzz.bridge.BridgeSocketClient;
import com.mutualzz.bridge.MutualzzBridgePlugin;
import com.mutualzz.bridge.config.BridgeSettings;
import com.mutualzz.bridge.config.ServerFeatures;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public final class StatusCommand implements CommandExecutor {
    private final MutualzzBridgePlugin plugin;

    public StatusCommand(MutualzzBridgePlugin plugin) {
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
        sender.sendMessage(Component.text("[Mutualzz] Bridge status", NamedTextColor.AQUA));

        BridgeSettings settings = plugin.getSettings();
        if (settings == null) {
            line(sender, "Connection", Component.text(
                    "Not started: config.yml has errors. Run /mzreload to see them.", NamedTextColor.RED));
            plugin.getConfigErrors().forEach(error ->
                    sender.sendMessage(Component.text("  - " + error, NamedTextColor.RED)));
            return true;
        }

        BridgeSocketClient client = plugin.getBridgeClient();
        line(sender, "Connection", connection(settings, client));
        line(sender, "Server ID", Component.text(settings.serverId(), NamedTextColor.WHITE));
        if (client != null && client.getBridgeName() != null) {
            line(sender, "Bridge", Component.text(client.getBridgeName(), NamedTextColor.WHITE));
        }
        line(sender, "Hub", Component.text(settings.hubUrl(), NamedTextColor.WHITE));
        ServerFeatures features = client != null ? client.getFeatures() : null;
        if (features == null) {
            line(sender, "Features", Component.text("Set in Mutualzz, sent once connected", NamedTextColor.GRAY));
        } else {
            line(sender, "Inventory sync", toggle(features.inventorySync()));
            line(sender, "Remote moderation", toggle(features.remoteModeration()));
            line(sender, "Remote inventory editing", toggle(features.remoteInventoryEdit()));
        }
        if (plugin.isSetupRunning()) {
            line(sender, "Setup", Component.text("Running (/mzsetup cancel to stop)", NamedTextColor.YELLOW));
        }
        if (client != null && client.getLastError() != null) {
            line(sender, "Last error", Component.text(
                    client.getLastError() + " (" + timeAgo(client.getLastErrorAt()) + ")", NamedTextColor.RED));
        }
        return true;
    }

    private static Component connection(BridgeSettings settings, BridgeSocketClient client) {
        if (!settings.hasToken()) {
            return Component.text("Not paired. Run /mzsetup.", NamedTextColor.YELLOW);
        }
        if (client == null) {
            return Component.text("Not started", NamedTextColor.RED);
        }
        if (client.hasStopped()) {
            return Component.text("Stopped (see last error)", NamedTextColor.RED);
        }
        if (client.isReady()) {
            long pingMs = client.getPingMs();
            String ping = pingMs >= 0 ? " (ping " + pingMs + " ms)" : "";
            return Component.text("Connected" + ping, NamedTextColor.GREEN);
        }
        return Component.text("Connecting…", NamedTextColor.YELLOW);
    }

    private static Component toggle(boolean enabled) {
        return enabled
                ? Component.text("on", NamedTextColor.GREEN)
                : Component.text("off", NamedTextColor.GRAY);
    }

    private static void line(CommandSender sender, String name, Component value) {
        sender.sendMessage(Component.text("  " + name + ": ", NamedTextColor.GRAY).append(value));
    }

    private static String timeAgo(long timestamp) {
        long seconds = Math.max(0, (System.currentTimeMillis() - timestamp) / 1000);
        if (seconds < 60) {
            return seconds + "s ago";
        }
        if (seconds < 3600) {
            return (seconds / 60) + "m ago";
        }
        if (seconds < 86400) {
            return (seconds / 3600) + "h ago";
        }
        return (seconds / 86400) + "d ago";
    }
}
