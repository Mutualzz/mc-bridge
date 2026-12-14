package com.mutualzz.bridge.listeners;

import com.google.gson.JsonObject;
import com.mutualzz.bridge.MutualzzBridgePlugin;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.plugin.Plugin;

public final class PrisonEventListener implements Listener {
  private static final String PRISON_PLUGIN = "Prison";
  private static final String EVENT_PACKAGE = "com.mutualzz.prison.api.event.";

  private final MutualzzBridgePlugin plugin;

  private PrisonEventListener(MutualzzBridgePlugin plugin) {
    this.plugin = plugin;
  }

  public static void registerIfPresent(MutualzzBridgePlugin plugin) {
    Plugin prison = plugin.getServer().getPluginManager().getPlugin(PRISON_PLUGIN);
    if (prison == null || !prison.isEnabled())
      return;

    ClassLoader prisonClassLoader = prison.getClass().getClassLoader();
    PrisonEventListener listener = new PrisonEventListener(plugin);
    int registered = 0;
    if (listener.register(prisonClassLoader, "PrisonPrestigeEvent", listener::onPrestige))
      registered++;
    if (listener.register(prisonClassLoader, "PrisonRankUpEvent", listener::onRankUp))
      registered++;
    if (listener.register(prisonClassLoader, "PrisonEnchantUpgradeEvent", listener::onEnchantUpgrade))
      registered++;
    if (registered > 0)
      plugin.getLogger().info("Sending prison milestones to Mutualzz");
  }

  private boolean register(ClassLoader prisonClassLoader, String className, Consumer<Event> handler) {
    try {
      Class<? extends Event> eventClass = Class.forName(EVENT_PACKAGE + className, true, prisonClassLoader)
          .asSubclass(Event.class);
      plugin.getServer().getPluginManager().registerEvent(eventClass, this, EventPriority.MONITOR,
          (ignored, event) -> {
            if (eventClass.isInstance(event))
              handler.accept(event);
          }, plugin);
      return true;
    } catch (ClassNotFoundException | ClassCastException | LinkageError exception) {
      plugin.getLogger().warning("Prison is installed but has no " + className + ", skipping it");
      return false;
    }
  }

  private void onPrestige(Event event) {
    int prestige = readInt(event, "getToPrestige");
    JsonObject details = details("prestige");
    details.addProperty("prestige", prestige);
    send(event, "reached [Prestige " + prestige + "]", details);
  }

  private void onRankUp(Event event) {
    if (!readBoolean(event, "isLastRank"))
      return;
    String rank = readString(event, "getToRank");
    int prestige = readInt(event, "getPrestige");
    JsonObject details = details("rank");
    details.addProperty("rank", rank);
    details.addProperty("prestige", prestige);
    send(event, prestige > 0
        ? "reached [Rank " + rank + "] at prestige " + prestige
        : "reached [Rank " + rank + "]", details);
  }

  private void onEnchantUpgrade(Event event) {
    if (!readBoolean(event, "isMaxed"))
      return;
    String enchant = readString(event, "getEnchantName");
    int level = readInt(event, "getToLevel");
    JsonObject details = details("enchant");
    details.addProperty("enchant", enchant);
    details.addProperty("level", level);
    send(event, "maxed [" + enchant + "] (level " + level + ")", details);
  }

  private static JsonObject details(String type) {
    JsonObject details = new JsonObject();
    details.addProperty("type", type);
    return details;
  }

  private void send(Event event, String action, JsonObject details) {
    if (!(event instanceof PlayerEvent playerEvent))
      return;
    var client = plugin.getBridgeClient();
    if (client == null || !client.isReady())
      return;
    Player player = playerEvent.getPlayer();
    client.sendGameEvent("prison", player.getUniqueId(), player.getName(), player.getName() + " " + action,
        "prison", details);
  }

  private Object read(Event event, String getter) {
    try {
      return event.getClass().getMethod(getter).invoke(event);
    } catch (ReflectiveOperationException exception) {
      plugin.getLogger().log(Level.WARNING, "Couldn't read " + getter + " from " + event.getEventName(), exception);
      return null;
    }
  }

  private int readInt(Event event, String getter) {
    return read(event, getter) instanceof Number number ? number.intValue() : 0;
  }

  private boolean readBoolean(Event event, String getter) {
    return Boolean.TRUE.equals(read(event, getter));
  }

  private String readString(Event event, String getter) {
    Object value = read(event, getter);
    return value == null ? "" : value.toString();
  }
}
