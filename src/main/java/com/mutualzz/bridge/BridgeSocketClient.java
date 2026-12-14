package com.mutualzz.bridge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mutualzz.bridge.config.BridgeSettings;
import com.mutualzz.bridge.config.ServerFeatures;
import com.mutualzz.bridge.inventory.InventoryEditor;
import com.mutualzz.bridge.inventory.InventorySnapshot;
import com.mutualzz.bridge.inventory.InventoryWatcher;
import com.mutualzz.bridge.moderation.RemoteModeration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * WebSocket client to the Mutualzz hub.
 * Speaks only the Mutualzz bridge protocol
 */
public final class BridgeSocketClient {
  private static final Gson GSON = new Gson();

  private final MutualzzBridgePlugin plugin;
  private final String hubUrl;
  private final String token;
  private final String serverId;
  private volatile ServerFeatures features = ServerFeatures.DISABLED;
  private volatile boolean featuresReceived = false;
  private final AtomicBoolean intentionalClose = new AtomicBoolean(false);
  private volatile boolean stopped = false;
  private volatile String bridgeName;
  private volatile long pingMs = -1;
  private volatile long heartbeatSentAt = -1;
  private volatile String lastError;
  private volatile long lastErrorAt = -1;

  private WebSocketClient socket;
  private int heartbeatTask = -1;
  private int statusTask = -1;
  private int reconnectTask = -1;
  private long heartbeatIntervalMs = 15_000;
  private volatile boolean identified = false;
  private final List<String> voiceRooms = new CopyOnWriteArrayList<>();
  private final InventoryWatcher inventoryWatcher;
  private volatile RemoteModeration moderation;
  private final Deque<String> appliedEdits = new ArrayDeque<>();
  private final Map<String, UUID> settingsRequests = new HashMap<>();

  private static final long STATUS_INTERVAL_TICKS = 20L * 30; // 30 seconds
  private static final int SERVER_REMOVED_CLOSE_CODE = 4010;
  private static final int TOKEN_REVOKED_CLOSE_CODE = 4011;

  public BridgeSocketClient(MutualzzBridgePlugin plugin, BridgeSettings settings) {
    this.plugin = plugin;
    this.hubUrl = settings.hubUrl();
    this.token = settings.token();
    this.serverId = settings.serverId();
    this.inventoryWatcher = new InventoryWatcher(plugin, this);
    this.moderation = new RemoteModeration(plugin, features);
  }

  public boolean isInventorySyncEnabled() {
    return features.inventorySync();
  }

  public ServerFeatures getFeatures() {
    return featuresReceived ? features : null;
  }

  private void applyFeatures(ServerFeatures next) {
    boolean wasSyncing = features.inventorySync();
    features = next;
    featuresReceived = true;
    moderation = new RemoteModeration(plugin, next);

    if (wasSyncing && !next.inventorySync()) {
      inventoryWatcher.stop();
    } else if (!wasSyncing && next.inventorySync() && isReady()) {
      inventoryWatcher.start();
    }
  }

  public boolean hasStopped() {
    return stopped;
  }

  public String getBridgeName() {
    return bridgeName;
  }

  public long getPingMs() {
    return pingMs;
  }

  public String getLastError() {
    return lastError;
  }

  public long getLastErrorAt() {
    return lastErrorAt;
  }

  private void recordError(String message) {
    lastError = message;
    lastErrorAt = System.currentTimeMillis();
  }

  public void connect() {
    intentionalClose.set(false);
    try {
      socket = new WebSocketClient(URI.create(hubUrl)) {
        @Override
        public void onOpen(ServerHandshake handshake) {
          plugin.getLogger().info("Connected to Mutualzz hub");
        }

        @Override
        public void onMessage(String message) {
          Bukkit.getScheduler().runTask(plugin, () -> handleMessage(message));
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
          identified = false;
          pingMs = -1;
          heartbeatSentAt = -1;
          stopHeartbeat();
          stopStatusReports();
          inventoryWatcher.stop();
          if (intentionalClose.get()) {
            return;
          }
          if (code == SERVER_REMOVED_CLOSE_CODE) {
            stopWithMessage("This server was removed from the Mutualzz bridge. Run /mzsetup to pair it again.");
            return;
          }
          if (code == TOKEN_REVOKED_CLOSE_CODE) {
            stopWithMessage(
                "The Mutualzz bridge token was replaced. Run /mzsetup, or put the new token in config.yml and run /mzreload.");
            return;
          }
          String closeDetail = reason == null || reason.isBlank() ? "" : ": " + reason;
          recordError("Disconnected (" + code + ")" + closeDetail);
          plugin.getLogger().warning(
              "Disconnected from Mutualzz hub (" + code + "): " + reason);
          Bukkit.getScheduler().runTask(plugin, () -> plugin.reportConnection(false,
              "Couldn't connect to Mutualzz (" + code + closeDetail + "). Retrying every 5 seconds; /mzstatus shows the last error."));
          if (!intentionalClose.get()) {
            scheduleReconnect();
          }
        }

        @Override
        public void onError(Exception exception) {
          recordError("Connection error: " + exception.getMessage());
          plugin.getLogger().severe("Bridge socket error: " + exception.getMessage());
        }
      };
      socket.connect();
    } catch (Exception exception) {
      recordError("Failed to connect: " + exception.getMessage());
      plugin.getLogger().severe("Failed to connect: " + exception.getMessage());
      scheduleReconnect();
    }
  }

  private void stopWithMessage(String message) {
    stopped = true;
    recordError(message);
    plugin.getLogger().warning(message);
    Bukkit.getScheduler().runTask(plugin, () -> plugin.reportConnection(false, message));
  }

  private void replaceVoiceRooms(JsonObject data) {
    List<String> names = new ArrayList<>();
    if (data.has("voiceRooms") && data.get("voiceRooms").isJsonArray()) {
      data.getAsJsonArray("voiceRooms").forEach(element -> {
        if (element.isJsonPrimitive()) {
          String name = element.getAsString();
          if (name != null && !name.isBlank() && !names.contains(name)) {
            names.add(name);
          }
        }
      });
    }
    if (names.isEmpty()) {
      names.add("default");
    }
    voiceRooms.clear();
    voiceRooms.addAll(names);
  }

  public void sendSettingsUpdate(JsonObject settings, UUID requesterUuid) {
    String requestId = UUID.randomUUID().toString();
    settingsRequests.put(requestId, requesterUuid);
    JsonObject data = new JsonObject();
    data.addProperty("requestId", requestId);
    data.add("settings", settings);
    sendRaw("settings_update", data);
  }

  private void onSettingsResult(JsonObject data) {
    String requestId = string(data, "requestId", "");
    if (!settingsRequests.containsKey(requestId)) {
      return;
    }
    UUID requesterUuid = settingsRequests.remove(requestId);
    boolean ok = bool(data, "ok");
    if (ok) {
      applyFeatures(ServerFeatures.fromJson(object(data, "settings")));
    }
    Component message = ok
        ? Component.text("[Mutualzz] Saved. " + describeFeatures(), NamedTextColor.GREEN)
        : Component.text("[Mutualzz] " + string(data, "message", "Couldn't save the setting"), NamedTextColor.RED);
    Bukkit.getConsoleSender().sendMessage(message);
    Player requester = requesterUuid != null ? Bukkit.getPlayer(requesterUuid) : null;
    if (requester != null) {
      requester.sendMessage(message);
    }
  }

  public void shutdown() {
    intentionalClose.set(true);
    stopHeartbeat();
    stopStatusReports();
    inventoryWatcher.stop();
    if (reconnectTask != -1) {
      Bukkit.getScheduler().cancelTask(reconnectTask);
      reconnectTask = -1;
    }
    if (socket != null) {
      socket.close();
    }
  }

  public boolean isReady() {
    return identified && socket != null && socket.isOpen();
  }

  /** Bound Mutualzz voice room keys for tab-complete. */
  public List<String> getVoiceRooms() {
    if (voiceRooms.isEmpty()) {
      return List.of("default");
    }
    return Collections.unmodifiableList(new ArrayList<>(voiceRooms));
  }

  public void sendChat(UUID uuid, String name, String content) {
    send("chat", Map.of(
        "uuid", uuid.toString(),
        "name", name,
        "content", content));
  }

  public void sendJoin(UUID uuid, String name) {
    send("join", Map.of(
        "uuid", uuid.toString(),
        "name", name));
  }

  public void sendLeave(UUID uuid, String name) {
    send("leave", Map.of(
        "uuid", uuid.toString(),
        "name", name));
  }

  public void sendGameEvent(String kind, UUID uuid, String name, String message, JsonObject advancement) {
    sendGameEvent(kind, uuid, name, message, "advancement", advancement);
  }

  public void sendGameEvent(String kind, UUID uuid, String name, String message, String detailsKey,
      JsonObject details) {
    JsonObject data = new JsonObject();
    data.addProperty("kind", kind);
    data.addProperty("uuid", uuid.toString());
    data.addProperty("name", name);
    data.addProperty("message", message);
    if (details != null)
      data.add(detailsKey, details);
    sendRaw("game_event", data);
  }

  public void sendInventory(JsonObject snapshot) {
    sendRaw("inventory", snapshot);
  }

  private void syncOnlinePlayers() {
    for (var player : Bukkit.getOnlinePlayers()) {
      sendJoin(player.getUniqueId(), player.getName());
    }
  }

  public void sendLink(UUID uuid, String name, String code) {
    JsonObject d = new JsonObject();
    d.addProperty("uuid", uuid.toString());
    d.addProperty("name", name);
    if (code != null && !code.isBlank()) {
      d.addProperty("code", code);
    }
    sendRaw("link", d);
  }

  public void sendVoiceJoin(UUID uuid, String name, String room) {
    JsonObject d = new JsonObject();
    d.addProperty("uuid", uuid.toString());
    d.addProperty("name", name);
    d.addProperty("room", room == null || room.isBlank() ? "default" : room);
    sendRaw("voice_join", d);
  }

  public void sendVoiceLeave(UUID uuid, String name) {
    send("voice_leave", Map.of(
        "uuid", uuid.toString(),
        "name", name));
  }

  public void sendVoiceState(UUID uuid, String name, boolean selfMute, boolean selfDeaf) {
    JsonObject d = new JsonObject();
    d.addProperty("uuid", uuid.toString());
    d.addProperty("name", name);
    d.addProperty("selfMute", selfMute);
    d.addProperty("selfDeaf", selfDeaf);
    sendRaw("voice_state", d);
  }

  private void send(String op, Map<String, String> data) {
    JsonObject d = new JsonObject();
    data.forEach(d::addProperty);
    sendRaw(op, d);
  }

  private void sendRaw(String op, JsonObject d) {
    if (socket == null || !socket.isOpen())
      return;
    JsonObject payload = new JsonObject();
    payload.addProperty("op", op);
    payload.add("d", d);
    socket.send(GSON.toJson(payload));
  }

  private void handleMessage(String raw) {
    JsonObject payload;
    try {
      payload = GSON.fromJson(raw, JsonObject.class);
    } catch (Exception e) {
      return;
    }
    if (payload == null || !payload.has("op"))
      return;

    String op = payload.get("op").getAsString();
    JsonObject d = object(payload, "d");

    switch (op) {
      case "hello" -> {
        if (d.has("heartbeatInterval")) {
          heartbeatIntervalMs = d.get("heartbeatInterval").getAsLong();
        }
        sendIdentify();
      }
      case "ready" -> {
        applyFeatures(ServerFeatures.fromJson(object(d, "settings")));
        identified = true;
        bridgeName = string(d, "bridgeName", null);
        replaceVoiceRooms(d);
        startHeartbeat();
        startStatusReports();
        if (features.inventorySync()) {
          inventoryWatcher.start();
        }
        plugin.getLogger().info(
            "Identified with Mutualzz (bridgeId="
                + string(d, "bridgeId", "?")
                + ", rooms=" + voiceRooms
                + ", " + describeFeatures() + ")");
        plugin.reportConnection(true, "Connected to "
            + (bridgeName != null ? bridgeName : "Mutualzz")
            + " as \"" + serverId + "\".");
        syncOnlinePlayers();
      }
      case "heartbeat_ack" -> {
        long sentAt = heartbeatSentAt;
        if (sentAt != -1) {
          pingMs = System.currentTimeMillis() - sentAt;
          heartbeatSentAt = -1;
        }
      }
      case "settings" -> {
        applyFeatures(ServerFeatures.fromJson(d));
        plugin.getLogger().info("Bridge settings updated from Mutualzz (" + describeFeatures() + ")");
      }
      case "settings_result" -> onSettingsResult(d);
      case "voice_rooms" -> replaceVoiceRooms(d);
      case "dispatch" -> handleDispatch(payload);
      case "error" -> {
        String message = "Hub error [" + string(d, "code", "unknown") + "]: " + string(d, "message", "");
        recordError(message);
        plugin.getLogger().warning(message);
        if (!identified) {
          plugin.reportConnection(false, "Mutualzz refused the connection: " + string(d, "message", "unknown error"));
        }
      }
      default -> {
      }
    }
  }

  private void sendIdentify() {
    JsonObject d = new JsonObject();
    d.addProperty("token", token);
    d.addProperty("serverId", serverId);
    sendRaw("identify", d);
  }

  public String describeFeatures() {
    return "inventorySync=" + features.inventorySync()
        + ", remoteModeration=" + features.remoteModeration()
        + ", remoteInventoryEdit=" + features.remoteInventoryEdit();
  }

  private void handleDispatch(JsonObject payload) {
    String type = string(payload, "t", "");
    JsonObject d = object(payload, "d");

    switch (type) {
      case "CHAT" -> onChat(d);
      case "VOICE_JOIN", "VOICE_LEAVE" -> onVoiceAnnounce(d, "VOICE_JOIN".equals(type));
      case "LINK_RESULT" -> onLinkResult(d);
      case "VOICE_RESULT" -> onVoiceResult(d);
      case "INVENTORY_WATCH" -> onInventoryWatch(d);
      case "MODERATE" -> onModerate(d);
      case "INVENTORY_EDIT_BATCH" -> onInventoryEditBatch(d);
      default -> {
      }
    }
  }

  private void onChat(JsonObject d) {
    String prefix = switch (string(d, "source", "unknown")) {
      case "discord" -> "Discord";
      case "app" -> "Mutualzz";
      default -> "Bridge";
    };
    Bukkit.broadcast(Component.text()
        .append(Component.text("[" + prefix + "] ", NamedTextColor.AQUA))
        .append(Component.text(string(d, "name", "Unknown") + ": ", NamedTextColor.GRAY))
        .append(Component.text(string(d, "content", ""), NamedTextColor.WHITE))
        .build());
  }

  private void onVoiceAnnounce(JsonObject d, boolean joining) {
    Bukkit.broadcast(Component.text(
        voiceAnnouncement(string(d, "name", "Someone"), joining, string(d, "channelName", "")),
        NamedTextColor.GRAY));
  }

  private void onLinkResult(JsonObject d) {
    boolean ok = bool(d, "ok");
    String message = d.has("code")
        ? "Your link code is " + string(d, "code", "")
            + " — enter it in Mutualzz within 10 minutes"
        : string(d, "message", ok ? "Account linked!" : "Link failed");
    plugin.getLogger().info("Link result: " + message);

    sendToPlayerOrEveryone(uuid(d, "minecraftUuid"), resultMessage(message, ok));
  }

  private void onVoiceResult(JsonObject d) {
    boolean ok = bool(d, "ok");
    String message = string(d, "message", ok ? "Voice updated" : "Voice failed");
    plugin.getLogger().info("Voice result: " + message);

    UUID playerUuid = uuid(d, "uuid");
    Player target = sendToPlayerOrEveryone(playerUuid, resultMessage(message, ok));

    String action = string(d, "action", "");
    boolean joining = "join".equals(action);
    boolean leaving = "leave".equals(action);
    String channelName = string(d, "channelName", "");

    if (ok && target != null && (joining || leaving)) {
      Component announce = Component.text(
          voiceAnnouncement(target.getName(), joining, channelName),
          NamedTextColor.GRAY);
      for (Player online : Bukkit.getOnlinePlayers()) {
        if (!online.getUniqueId().equals(target.getUniqueId())) {
          online.sendMessage(announce);
        }
      }
    }

    var voiceChannel = plugin.getVoiceChannel();
    if (voiceChannel == null || playerUuid == null) {
      return;
    }

    if (ok && joining && target != null && d.has("audioWsUrl") && d.has("audioToken")) {
      voiceChannel.sendJoin(
          target,
          string(d, "audioWsUrl", ""),
          string(d, "audioToken", ""),
          string(d, "userId", null),
          string(d, "room", "default"),
          channelName);
    } else if (leaving) {
      voiceChannel.sendLeave(playerUuid);
    }
  }

  private void onInventoryWatch(JsonObject d) {
    if (!features.inventorySync() || !serverId.equals(string(d, "serverId", ""))) {
      return;
    }
    UUID playerUuid = uuid(d, "uuid");
    if (playerUuid != null) {
      inventoryWatcher.watch(playerUuid);
    }
  }

  private void onModerate(JsonObject d) {
    if (!serverId.equals(string(d, "serverId", ""))) {
      return;
    }
    var result = moderation.handle(
        string(d, "action", ""),
        uuid(d, "uuid"),
        string(d, "name", null),
        string(d, "reason", ""));

    JsonObject reply = new JsonObject();
    reply.addProperty("requestId", string(d, "requestId", ""));
    reply.addProperty("ok", result.ok());
    reply.addProperty("message", result.message());
    sendRaw("moderation_result", reply);
  }

  private void onInventoryEditBatch(JsonObject d) {
    if (!serverId.equals(string(d, "serverId", ""))) {
      return;
    }

    UUID playerUuid = uuid(d, "uuid");
    Player player = playerUuid != null ? Bukkit.getPlayer(playerUuid) : null;
    JsonArray edits = d.has("edits") && d.get("edits").isJsonArray()
        ? d.getAsJsonArray("edits")
        : new JsonArray();

    JsonArray results = new JsonArray();
    boolean failed = false;

    for (JsonElement element : edits) {
      if (!element.isJsonObject()) {
        continue;
      }
      JsonObject edit = element.getAsJsonObject();
      String editId = string(edit, "editId", "");
      JsonObject op = object(edit, "op");

      InventoryEditor.Result result;
      boolean remoteInventoryEdit = features.remoteInventoryEdit();
      if (!remoteInventoryEdit) {
        result = new InventoryEditor.Result(false, "Inventory editing is disabled on this server");
      } else if (player == null) {
        result = new InventoryEditor.Result(false, "Player is not online");
      } else if (appliedEdits.contains(editId)) {
        result = new InventoryEditor.Result(true, "Already applied");
      } else if (failed) {
        result = new InventoryEditor.Result(false, "An earlier edit failed");
      } else {
        result = InventoryEditor.apply(player, op, object(edit, "expected"));
        if (result.ok()) {
          rememberAppliedEdit(editId);
        } else {
          failed = true;
        }
      }

      JsonObject entry = new JsonObject();
      entry.addProperty("editId", editId);
      entry.addProperty("ok", result.ok());
      entry.addProperty("message", result.message());
      results.add(entry);
      plugin.getLogger().info("Remote inventory edit " + editId
          + " (" + string(op, "kind", "?") + "): " + result.message());
    }

    JsonObject reply = new JsonObject();
    reply.addProperty("batchId", string(d, "batchId", ""));
    reply.addProperty("retry", features.remoteInventoryEdit() && player == null);
    reply.add("results", results);
    if (player != null) {
      reply.add("inventory", InventorySnapshot.of(player));
    }
    sendRaw("inventory_edit_results", reply);
  }

  private void rememberAppliedEdit(String editId) {
    appliedEdits.addLast(editId);
    if (appliedEdits.size() > 200) {
      appliedEdits.removeFirst();
    }
  }

  private static Component resultMessage(String message, boolean ok) {
    return Component.text("[Mutualzz] " + message, ok ? NamedTextColor.GREEN : NamedTextColor.RED);
  }

  private static String voiceAnnouncement(String name, boolean joining, String channelName) {
    String channelLabel = channelName.isBlank() ? "Mutualzz voice" : "#" + channelName;
    return "[Mutualzz] " + name + (joining ? " joined " : " left ") + channelLabel;
  }

  private static Player sendToPlayerOrEveryone(UUID playerUuid, Component message) {
    Player target = playerUuid != null ? Bukkit.getPlayer(playerUuid) : null;
    if (target != null) {
      target.sendMessage(message);
    } else {
      Bukkit.getOnlinePlayers().forEach(player -> player.sendMessage(message));
    }
    return target;
  }

  private static JsonObject object(JsonObject parent, String key) {
    return parent.has(key) && parent.get(key).isJsonObject()
        ? parent.getAsJsonObject(key)
        : new JsonObject();
  }

  private static String string(JsonObject d, String key, String fallback) {
    return d.has(key) && !d.get(key).isJsonNull() ? d.get(key).getAsString() : fallback;
  }

  private static boolean bool(JsonObject d, String key) {
    return d.has(key) && !d.get(key).isJsonNull() && d.get(key).getAsBoolean();
  }

  private static UUID uuid(JsonObject d, String key) {
    String value = string(d, key, null);
    if (value == null) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  public InventoryWatcher getInventoryWatcher() {
    return inventoryWatcher;
  }

  private void startHeartbeat() {
    stopHeartbeat();
    heartbeatTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(
        plugin,
        () -> {
          if (socket != null && socket.isOpen()) {
            JsonObject payload = new JsonObject();
            payload.addProperty("op", "heartbeat");
            payload.add("d", new JsonObject());
            heartbeatSentAt = System.currentTimeMillis();
            socket.send(GSON.toJson(payload));
          }
        },
        heartbeatIntervalMs / 50,
        heartbeatIntervalMs / 50);
  }

  private void stopHeartbeat() {
    if (heartbeatTask != -1) {
      Bukkit.getScheduler().cancelTask(heartbeatTask);
      heartbeatTask = -1;
    }
  }

  private void startStatusReports() {
    stopStatusReports();
    statusTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
      if (isReady()) {
        sendRaw("server_status", ServerStatus.collect());
      }
    }, 20L, STATUS_INTERVAL_TICKS);
  }

  private void stopStatusReports() {
    if (statusTask != -1) {
      Bukkit.getScheduler().cancelTask(statusTask);
      statusTask = -1;
    }
  }

  private void scheduleReconnect() {
    if (intentionalClose.get())
      return;
    if (reconnectTask != -1)
      return;
    reconnectTask = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> {
      reconnectTask = -1;
      if (!intentionalClose.get()) {
        plugin.getLogger().info("Reconnecting to Mutualzz hub…");
        connect();
      }
    }, 20L * 5); // 5 seconds
  }
}
