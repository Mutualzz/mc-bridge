package com.mutualzz.bridge.commands;

import com.mutualzz.bridge.MutualzzBridgePlugin;
import com.mutualzz.bridge.config.ReloadOutcome;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public final class ReloadCommand implements CommandExecutor {
    private final MutualzzBridgePlugin plugin;

    public ReloadCommand(MutualzzBridgePlugin plugin) {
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
        ReloadOutcome outcome = plugin.reloadBridge();
        report(sender, outcome);
        if (outcome.kind() == ReloadOutcome.Kind.RECONNECTING) {
            plugin.notifyWhenConnected(sender);
        }
        return true;
    }

    public static void report(CommandSender sender, ReloadOutcome outcome) {
        outcome.warnings().forEach(warning ->
                sender.sendMessage(Component.text("[Mutualzz] " + warning, NamedTextColor.YELLOW)));

        switch (outcome.kind()) {
            case INVALID -> {
                sender.sendMessage(Component.text(
                        "[Mutualzz] config.yml has errors, so nothing changed:", NamedTextColor.RED));
                outcome.errors().forEach(error ->
                        sender.sendMessage(Component.text("  - " + error, NamedTextColor.RED)));
            }
            case UNCHANGED -> sender.sendMessage(Component.text(
                    "[Mutualzz] Reloaded config.yml. The connection settings didn't change, so the bridge stays connected."
                            + " Other settings are changed in Mutualzz.",
                    NamedTextColor.GREEN));
            case RECONNECTING -> sender.sendMessage(Component.text(
                    "[Mutualzz] Reloaded config.yml. The connection settings changed, so the bridge is reconnecting"
                            + " and players in Mutualzz voice need to /mzvoice join again.",
                    NamedTextColor.GREEN));
            case NO_TOKEN -> sender.sendMessage(Component.text(
                    "[Mutualzz] Reloaded config.yml. No token is set yet; run /mzsetup to pair this server.",
                    NamedTextColor.YELLOW));
        }
    }
}
