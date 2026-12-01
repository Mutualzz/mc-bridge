package com.mutualzz.bridge.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class ConfigCheck {
  public static final String DEFAULT_HUB_URL = "wss://bridge.mutualzz.com";
  public static final Pattern SERVER_ID = Pattern.compile("^[a-z0-9_-]{1,64}$");

  private static final Set<String> KNOWN_KEYS = Set.of("hubUrl", "token", "serverId");
  private static final Set<String> MOVED_KEYS = Set.of(
      "inventorySync",
      "remoteModeration",
      "banCommand",
      "unbanCommand",
      "remoteInventoryEdit");

  private ConfigCheck() {
  }

  public record Result(BridgeSettings settings, List<String> errors, List<String> warnings) {
    public boolean ok() {
      return errors.isEmpty();
    }
  }

  public static Result read(File file) {
    List<String> errors = new ArrayList<>();
    List<String> warnings = new ArrayList<>();

    YamlConfiguration yaml = new YamlConfiguration();
    if (file.exists()) {
      try {
        yaml.load(file);
      } catch (IOException | InvalidConfigurationException exception) {
        errors.add("config.yml is not valid YAML: " + firstLine(exception.getMessage()));
        return new Result(null, errors, warnings);
      }
    }

    for (String key : yaml.getKeys(false)) {
      if (MOVED_KEYS.contains(key)) {
        warnings.add(key + " is now set in Mutualzz (Space Settings → Minecraft Bridge → this server's card)."
            + " The line in config.yml is ignored and can be deleted.");
      } else if (!KNOWN_KEYS.contains(key)) {
        warnings.add("Unknown setting \"" + key + "\" is ignored. Check the spelling.");
      }
    }

    String hubUrl = text(yaml, "hubUrl", DEFAULT_HUB_URL, errors);
    if (!isWebSocketUrl(hubUrl)) {
      errors.add("hubUrl must be a ws:// or wss:// address (the default is " + DEFAULT_HUB_URL + ").");
    }

    String token = text(yaml, "token", "", errors).trim();

    String serverId = text(yaml, "serverId", "survival", errors);
    if (!SERVER_ID.matcher(serverId).matches()) {
      errors.add("serverId can only use lowercase letters, numbers, _ and - (up to 64), got \"" + serverId + "\".");
    }

    BridgeSettings settings = new BridgeSettings(hubUrl.trim(), token, serverId);
    return new Result(errors.isEmpty() ? settings : null, errors, warnings);
  }

  private static String text(YamlConfiguration yaml, String key, String fallback, List<String> errors) {
    Object value = yaml.get(key);
    if (value == null) {
      return fallback;
    }
    if (value instanceof String || value instanceof Number) {
      return String.valueOf(value);
    }
    errors.add(key + " must be text, got " + describe(value) + ".");
    return fallback;
  }

  private static boolean isWebSocketUrl(String value) {
    try {
      URI uri = URI.create(value.trim());
      String scheme = uri.getScheme();
      return ("ws".equalsIgnoreCase(scheme) || "wss".equalsIgnoreCase(scheme)) && uri.getHost() != null;
    } catch (IllegalArgumentException exception) {
      return false;
    }
  }

  private static String describe(Object value) {
    if (value instanceof org.bukkit.configuration.ConfigurationSection) {
      return "a section";
    }
    if (value instanceof List<?>) {
      return "a list";
    }
    return "\"" + value + "\"";
  }

  private static String firstLine(String message) {
    if (message == null || message.isBlank()) {
      return "unknown error";
    }
    String trimmed = message.trim();
    int newline = trimmed.indexOf('\n');
    return newline == -1 ? trimmed : trimmed.substring(0, newline).trim();
  }
}
