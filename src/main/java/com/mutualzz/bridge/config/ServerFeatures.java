package com.mutualzz.bridge.config;

import com.google.gson.JsonObject;

import java.util.regex.Pattern;

public record ServerFeatures(
    boolean inventorySync,
    boolean remoteModeration,
    boolean remoteInventoryEdit,
    String banCommand,
    String unbanCommand) {
  public static final String DEFAULT_BAN_COMMAND = "ban {name} {reason}";
  public static final String DEFAULT_UNBAN_COMMAND = "pardon {name}";
  public static final ServerFeatures DISABLED =
      new ServerFeatures(false, false, false, DEFAULT_BAN_COMMAND, DEFAULT_UNBAN_COMMAND);

  private static final Pattern BAN_COMMAND = Pattern.compile(
      "^(?:[a-z0-9_.-]+:)?(?:ban|tempban|pardon|unban|ipban|banip|ban-ip|tempbanip|pardon-ip|unbanip|ipunban)(?:\\s|$)",
      Pattern.CASE_INSENSITIVE);
  private static final int MAX_COMMAND = 200;

  public static boolean isAllowedCommand(String command) {
    return command != null
        && command.length() <= MAX_COMMAND
        && command.contains("{name}")
        && !command.matches(".*[\\p{Cntrl}§].*")
        && BAN_COMMAND.matcher(command).find();
  }

  public static ServerFeatures fromJson(JsonObject data) {
    if (data == null) {
      return DISABLED;
    }
    return new ServerFeatures(
        flag(data, "inventorySync"),
        flag(data, "remoteModeration"),
        flag(data, "remoteInventoryEdit"),
        command(data, "banCommand", DEFAULT_BAN_COMMAND),
        command(data, "unbanCommand", DEFAULT_UNBAN_COMMAND));
  }

  private static boolean flag(JsonObject data, String key) {
    return data.has(key) && data.get(key).isJsonPrimitive() && data.get(key).getAsBoolean();
  }

  private static String command(JsonObject data, String key, String fallback) {
    if (!data.has(key) || !data.get(key).isJsonPrimitive()) {
      return fallback;
    }
    return data.get(key).getAsString().trim();
  }
}
