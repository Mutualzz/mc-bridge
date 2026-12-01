package com.mutualzz.bridge.setup;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mutualzz.bridge.MutualzzBridgePlugin;
import com.mutualzz.bridge.config.ReloadOutcome;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.UUID;

public final class SetupSession {
    private static final Gson GSON = new Gson();
    private static final long POLL_INTERVAL_TICKS = 20L * 3;

    private final MutualzzBridgePlugin plugin;
    private final UUID requesterUuid;
    private final String code;
    private final String serverId;

    private WebSocketClient socket;
    private int pollTask = -1;
    private boolean finished = false;

    public SetupSession(MutualzzBridgePlugin plugin, CommandSender requester, String code, String serverId) {
        this.plugin = plugin;
        this.requesterUuid = requester instanceof Player player ? player.getUniqueId() : null;
        this.code = code;
        this.serverId = serverId;
    }

    public void start(String hubUrl) {
        try {
            socket = new WebSocketClient(URI.create(hubUrl)) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                }

                @Override
                public void onMessage(String message) {
                    Bukkit.getScheduler().runTask(plugin, () -> handleMessage(message));
                }

                @Override
                public void onClose(int closeCode, String reason, boolean remote) {
                    Bukkit.getScheduler().runTask(plugin, () -> onClosed(reason));
                }

                @Override
                public void onError(Exception exception) {
                    plugin.getLogger().warning("Setup connection error: " + exception.getMessage());
                }
            };
            socket.connect();
        } catch (Exception exception) {
            fail("Could not reach the Mutualzz hub: " + exception.getMessage());
        }
    }

    public void cancel() {
        finished = true;
        stopPolling();
        if (socket != null) {
            socket.close();
        }
    }

    private void handleMessage(String raw) {
        if (finished) {
            return;
        }
        JsonObject payload;
        try {
            payload = GSON.fromJson(raw, JsonObject.class);
        } catch (Exception exception) {
            return;
        }
        if (payload == null || !payload.has("op")) {
            return;
        }
        JsonObject data = payload.has("d") && payload.get("d").isJsonObject()
                ? payload.getAsJsonObject("d")
                : new JsonObject();

        switch (payload.get("op").getAsString()) {
            case "hello" -> sendSetup();
            case "setup_code" -> onSetupCode(data);
            case "setup_result" -> onSetupResult(data);
            case "error" -> fail(string(data, "message", "The hub refused the setup"));
            default -> {
            }
        }
    }

    private void sendSetup() {
        JsonObject data = new JsonObject();
        data.addProperty("serverId", serverId);
        if (code != null) {
            data.addProperty("code", code);
        }
        send("setup", data);
    }

    private void onSetupCode(JsonObject data) {
        String setupCode = string(data, "code", "");
        tell(Component.text("[Mutualzz] Your setup code is ", NamedTextColor.YELLOW)
                .append(Component.text(setupCode, NamedTextColor.WHITE)
                        .clickEvent(ClickEvent.copyToClipboard(setupCode))
                        .hoverEvent(HoverEvent.showText(Component.text("Click to copy", NamedTextColor.GRAY))))
                .append(Component.text(
                        ". Enter it in Mutualzz → your space → Space Settings → Minecraft Bridge → Set up a server within 10 minutes.",
                        NamedTextColor.YELLOW)));
        stopPolling();
        pollTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(
                plugin,
                () -> send("setup_poll", new JsonObject()),
                POLL_INTERVAL_TICKS,
                POLL_INTERVAL_TICKS);
    }

    private void onSetupResult(JsonObject data) {
        boolean ok = data.has("ok") && data.get("ok").getAsBoolean();
        if (!ok) {
            fail(string(data, "message", "Setup failed"));
            return;
        }

        String token = string(data, "token", "");
        String pairedServerId = string(data, "serverId", serverId);
        String bridgeName = string(data, "bridgeName", "your bridge");

        finished = true;
        stopPolling();
        socket.close();

        plugin.getConfig().set("token", token);
        plugin.getConfig().set("serverId", pairedServerId);
        plugin.saveConfig();
        ReloadOutcome outcome = plugin.reloadBridge();
        if (outcome.kind() == ReloadOutcome.Kind.RECONNECTING) {
            Player requester = requesterUuid != null ? Bukkit.getPlayer(requesterUuid) : null;
            plugin.notifyWhenConnected(requester != null ? requester : Bukkit.getConsoleSender());
        }
        plugin.clearSetupSession(this);

        if (outcome.kind() == ReloadOutcome.Kind.INVALID) {
            tell(Component.text(
                    "[Mutualzz] Paired with " + bridgeName + " as \"" + pairedServerId
                            + "\" and saved config.yml, but it has other errors. Fix them and run /mzreload.",
                    NamedTextColor.YELLOW));
            outcome.errors().forEach(error -> tell(Component.text("  - " + error, NamedTextColor.RED)));
            return;
        }

        tell(Component.text(
                "[Mutualzz] Paired with " + bridgeName + " as \"" + pairedServerId
                        + "\". config.yml is saved and the bridge is connecting.",
                NamedTextColor.GREEN));
    }

    private void onClosed(String reason) {
        stopPolling();
        if (finished) {
            return;
        }
        String detail = reason == null || reason.isBlank() ? "" : ": " + reason;
        fail("The setup connection closed" + detail);
    }

    private void fail(String message) {
        if (finished) {
            return;
        }
        finished = true;
        stopPolling();
        if (socket != null) {
            socket.close();
        }
        plugin.clearSetupSession(this);
        tell(Component.text("[Mutualzz] " + message, NamedTextColor.RED));
    }

    private void stopPolling() {
        if (pollTask != -1) {
            Bukkit.getScheduler().cancelTask(pollTask);
            pollTask = -1;
        }
    }

    private void send(String op, JsonObject data) {
        if (socket == null || !socket.isOpen()) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("op", op);
        payload.add("d", data);
        socket.send(GSON.toJson(payload));
    }

    private void tell(Component message) {
        Bukkit.getConsoleSender().sendMessage(message);
        Player player = requesterUuid != null ? Bukkit.getPlayer(requesterUuid) : null;
        if (player != null) {
            player.sendMessage(message);
        }
    }

    private static String string(JsonObject data, String key, String fallback) {
        return data.has(key) && !data.get(key).isJsonNull() ? data.get(key).getAsString() : fallback;
    }
}
