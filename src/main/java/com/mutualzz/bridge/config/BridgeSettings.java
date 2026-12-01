package com.mutualzz.bridge.config;

import java.util.Set;

public record BridgeSettings(String hubUrl, String token, String serverId) {
  private static final Set<String> PLACEHOLDER_TOKENS = Set.of("mz_bridge_your_token_here", "YOUR_TOKEN_HERE");

  public boolean hasToken() {
    return !token.isBlank() && !PLACEHOLDER_TOKENS.contains(token);
  }

  public boolean sameConnection(BridgeSettings other) {
    return other != null
        && hubUrl.equals(other.hubUrl)
        && token.equals(other.token)
        && serverId.equals(other.serverId);
  }
}
