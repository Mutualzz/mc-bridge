package com.mutualzz.bridge;

import com.mutualzz.bridge.commands.LinkCommand;
import com.mutualzz.bridge.commands.ReloadCommand;
import com.mutualzz.bridge.commands.SettingsCommand;
import com.mutualzz.bridge.commands.SetupCommand;
import com.mutualzz.bridge.commands.StatusCommand;
import com.mutualzz.bridge.commands.VoiceCommand;
import com.mutualzz.bridge.listeners.GameEventListener;
import com.mutualzz.bridge.listeners.PrisonEventListener;
import com.mutualzz.bridge.listeners.InventoryChangeListener;
import com.mutualzz.bridge.listeners.LegacyChatListener;
import com.mutualzz.bridge.listeners.PaperChatListener;
import com.mutualzz.bridge.listeners.PlayerConnectionListener;
import com.mutualzz.bridge.config.BridgeSettings;
import com.mutualzz.bridge.config.ConfigCheck;
import com.mutualzz.bridge.config.ReloadOutcome;
import com.mutualzz.bridge.setup.SetupSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.UUID;

public final class MutualzzBridgePlugin extends JavaPlugin {
  private BridgeSocketClient bridgeClient;
  private BridgeSettings settings;
  private List<String> configErrors = List.of();
  private boolean connectNoticePending = false;
  private UUID connectNoticePlayer;
  private VoicePluginChannel voiceChannel;
  private SetupSession setupSession;

  @Override
  public void onEnable() {
    saveDefaultConfig();

    if (!ServerCompat.meetsMinimumMinecraft()) {
      getLogger().severe(
          "Mutualzz Bridge requires Minecraft/Paper 1.18.2 or newer (detected "
              + ServerCompat.describeMinecraftVersion()
              + "). Disabling.");
      getServer().getPluginManager().disablePlugin(this);
      return;
    }

    voiceChannel = new VoicePluginChannel(this);
    voiceChannel.register();

    getServer().getPluginManager().registerEvents(new PlayerConnectionListener(this), this);
    getServer().getPluginManager().registerEvents(new GameEventListener(this), this);
    PrisonEventListener.registerIfPresent(this);
    if (ServerCompat.hasInventorySlotChangeEvent()) {
      getServer().getPluginManager().registerEvents(new InventoryChangeListener(this), this);
    }
    registerChatListener();

    var link = getCommand("mzlink");
    if (link != null) {
      link.setExecutor(new LinkCommand(this));
    }

    var voice = getCommand("mzvoice");
    if (voice != null) {
      VoiceCommand voiceCommand = new VoiceCommand(this);
      voice.setExecutor(voiceCommand);
      voice.setTabCompleter(voiceCommand);
    }

    var setup = getCommand("mzsetup");
    if (setup != null) {
      SetupCommand setupCommand = new SetupCommand(this);
      setup.setExecutor(setupCommand);
      setup.setTabCompleter(setupCommand);
    }

    var reload = getCommand("mzreload");
    if (reload != null) {
      reload.setExecutor(new ReloadCommand(this));
    }

    var status = getCommand("mzstatus");
    if (status != null) {
      status.setExecutor(new StatusCommand(this));
    }

    var settingsCommand = getCommand("mzsettings");
    if (settingsCommand != null) {
      SettingsCommand executor = new SettingsCommand(this);
      settingsCommand.setExecutor(executor);
      settingsCommand.setTabCompleter(executor);
    }

    ConfigCheck.Result check = ConfigCheck.read(configFile());
    check.warnings().forEach(warning -> getLogger().warning(warning));
    if (!check.ok()) {
      configErrors = check.errors();
      check.errors().forEach(error -> getLogger().severe(error));
      getLogger().severe("config.yml has errors, so the bridge is not started. Fix them and run /mzreload.");
      return;
    }
    settings = check.settings();
    startBridge();
  }

  private File configFile() {
    return new File(getDataFolder(), "config.yml");
  }

  private boolean startBridge() {
    if (!settings.hasToken()) {
      getLogger().warning(
          "No bridge token in config.yml yet. Run /mzsetup in the console to pair this server with your Mutualzz space.");
      return false;
    }

    bridgeClient = new BridgeSocketClient(this, settings);
    bridgeClient.connect();

    getLogger().info(
        "Mutualzz Bridge started (serverId="
            + settings.serverId()
            + ", mc="
            + ServerCompat.describeMinecraftVersion()
            + ")");
    return true;
  }

  public ReloadOutcome reloadBridge() {
    ConfigCheck.Result check = ConfigCheck.read(configFile());
    if (!check.ok()) {
      return new ReloadOutcome(ReloadOutcome.Kind.INVALID, check.errors(), check.warnings());
    }

    reloadConfig();
    BridgeSettings previous = settings;
    settings = check.settings();
    configErrors = List.of();

    if (bridgeClient != null && !bridgeClient.hasStopped() && settings.sameConnection(previous)) {
      return new ReloadOutcome(ReloadOutcome.Kind.UNCHANGED, List.of(), check.warnings());
    }

    if (bridgeClient != null) {
      bridgeClient.shutdown();
      bridgeClient = null;
    }
    ReloadOutcome.Kind kind = startBridge() ? ReloadOutcome.Kind.RECONNECTING : ReloadOutcome.Kind.NO_TOKEN;
    return new ReloadOutcome(kind, List.of(), check.warnings());
  }

  public String getHubUrl() {
    return settings != null ? settings.hubUrl() : ConfigCheck.DEFAULT_HUB_URL;
  }

  public BridgeSettings getSettings() {
    return settings;
  }

  public List<String> getConfigErrors() {
    return configErrors;
  }

  public void notifyWhenConnected(CommandSender sender) {
    connectNoticePending = true;
    connectNoticePlayer = sender instanceof Player player ? player.getUniqueId() : null;
  }

  public void reportConnection(boolean connected, String text) {
    if (!connectNoticePending) {
      return;
    }
    connectNoticePending = false;
    Component message = Component.text("[Mutualzz] " + text, connected ? NamedTextColor.GREEN : NamedTextColor.RED);
    Bukkit.getConsoleSender().sendMessage(message);
    Player player = connectNoticePlayer != null ? Bukkit.getPlayer(connectNoticePlayer) : null;
    if (player != null) {
      player.sendMessage(message);
    }
    connectNoticePlayer = null;
  }

  public boolean isSetupRunning() {
    return setupSession != null;
  }

  public void startSetupSession(CommandSender requester, String code, String serverId) {
    cancelSetupSession();
    setupSession = new SetupSession(this, requester, code, serverId);
    setupSession.start(getHubUrl());
  }

  public boolean cancelSetupSession() {
    if (setupSession == null) {
      return false;
    }
    setupSession.cancel();
    setupSession = null;
    return true;
  }

  public void clearSetupSession(SetupSession session) {
    if (setupSession == session) {
      setupSession = null;
    }
  }

  private void registerChatListener() {
    if (ServerCompat.hasPaperAsyncChat()) {
      getServer().getPluginManager().registerEvents(new PaperChatListener(this), this);
      getLogger().info("Chat bridge: Paper AsyncChatEvent");
    } else {
      getServer().getPluginManager().registerEvents(new LegacyChatListener(this), this);
      getLogger().info("Chat bridge: Bukkit AsyncPlayerChatEvent (legacy)");
    }
  }

  @Override
  public void onDisable() {
    cancelSetupSession();
    if (bridgeClient != null) {
      bridgeClient.shutdown();
    }
    if (voiceChannel != null) {
      voiceChannel.unregister();
    }
  }

  public BridgeSocketClient getBridgeClient() {
    return bridgeClient;
  }

  public VoicePluginChannel getVoiceChannel() {
    return voiceChannel;
  }
}
