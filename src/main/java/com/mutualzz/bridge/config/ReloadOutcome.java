package com.mutualzz.bridge.config;

import java.util.List;

public record ReloadOutcome(Kind kind, List<String> errors, List<String> warnings) {
  public enum Kind {
    INVALID,
    UNCHANGED,
    RECONNECTING,
    NO_TOKEN
  }
}
