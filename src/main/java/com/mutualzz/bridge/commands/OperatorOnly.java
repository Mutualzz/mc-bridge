package com.mutualzz.bridge.commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;

public final class OperatorOnly {
    private OperatorOnly() {
    }

    public static boolean allowed(CommandSender sender) {
        if (sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender) {
            return true;
        }
        return sender instanceof Player player && player.isOp();
    }

    public static boolean check(CommandSender sender) {
        if (allowed(sender)) {
            return true;
        }
        sender.sendMessage(Component.text(
                "[Mutualzz] Only server operators and the console can use this command.", NamedTextColor.RED));
        return false;
    }
}
