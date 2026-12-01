<div align="center">

# Mutualzz is developed at [git.mutualzz.com](https://git.mutualzz.com/mutualzz/mc-bridge)

**GitHub is a read-only mirror. Issues and pull requests opened on GitHub are not monitored.**

Sign in with your GitHub account. No new password needed.

</div>

# Mutualzz Bridge (server plugin)

Connects your **Paper** Minecraft server to **Mutualzz** — chat, account linking, and voice presence with Discord and the Mutualzz app.

**One plugin jar** supports **Paper/Spigot 1.18.2 through current** (including Paper 26.x). In-game mic/speakers still need a **Mutualzz Voice** client jar matching the player’s **Minecraft version and loader** (Fabric, NeoForge, or Forge).

Players can:

- Link their Mutualzz account (`/mzlink`)
- Share chat with Discord / the Mutualzz app
- Join Mutualzz voice from in-game (`/mzvoice`)

In-game **mic and speakers** need the [Mutualzz Voice](https://git.mutualzz.com/mutualzz/mc-voice) mod on each player’s client — the jar must match their **MC version + loader** (Fabric / NeoForge / Forge). Presence-only voice works without the mod.

The plugin talks to **Mutualzz’s hosted bridge hub**. You do not run your own hub.

---

## License & redistribution

Source is available for transparency and **community contributions**. That is **not** permission to redistribute builds.

**You may:**

- Install official builds on your Paper server and connect them to Mutualzz with your bridge token
- Fork the repo and open pull requests — contributors get credit (see [`CONTRIBUTING.md`](https://git.mutualzz.com/mutualzz/mc-bridge/src/branch/master/CONTRIBUTING.md))

**You may not** (without written permission from Mutualzz):

- Re-upload or share general-purpose jars / unofficial builds
- Publish it on Modrinth, CurseForge, GitHub Releases, or any other site for others to install
- Run or sell a third-party “Mutualzz-compatible” hub

See [`LICENSE`](https://git.mutualzz.com/mutualzz/mc-bridge/src/branch/master/LICENSE). Contact [mutualzz.com](https://mutualzz.com) for partnership rights.

---

## What you need

|          |                                                                                                            |
| -------- | ---------------------------------------------------------------------------------------------------------- |
| Server   | **Paper (or compatible) 1.18.2+** — tested focus: 1.18.2, 1.21.x, 26.x                                     |
| Java     | **17+** (Paper’s requirement for that MC line; newer Paper needs 21/25)                                    |
| Mutualzz | A **space** with Manage Space permission, and a bridge created under **Space Settings → Minecraft Bridge** |
| Optional | Discord linked in Mutualzz; voice rooms bound to this server                                               |

---

## Install (server owners)

### 1. Create a bridge in Mutualzz

1. Open Mutualzz → open the space → **Space Settings → Minecraft Bridge**.
2. Create a bridge.
3. Choose a **server ID** (e.g. `survival`). It names this server in Mutualzz, where you connect Discord channels and voice rooms to it.

### 2. Add the plugin

1. Download the official bridge jar from [Modrinth](https://modrinth.com) or the [official release](https://git.mutualzz.com/mutualzz/mutualzz/releases) titled **Mutualzz Minecraft v…** (tag `minecraft-v…`) — not unofficial mirrors. The same release includes the Voice mod jar(s) for supported client versions.
2. Drop `mutualzz-bridge-*.jar` into your server’s `plugins` folder.
3. Start (or restart) the server once. Without a token the plugin stays idle and asks you to run `/mzsetup`.

### 3. Pair the server with `/mzsetup`

Either way works; both write `token` and `serverId` into `config.yml` and connect right away, no restart:

- **Code from Mutualzz:** in **Space Settings → Minecraft Bridge**, click **Set up a server**, then **Generate code**, and run `/mzsetup <code> [serverId]` in the server console (or in-game as an operator) within 10 minutes.
- **Code from the server:** run `/mzsetup new [serverId]` in the console. It prints a code; enter it under **Set up a server** in Mutualzz within 10 minutes.

Without `[serverId]`, the `serverId` already in `config.yml` is used. Each paired server gets its own token, so pairing a second server doesn't disconnect the first. **Get a New Token** in Mutualzz still revokes every token of the bridge and disconnects every server.

### Or configure by hand

Edit `plugins/MutualzzBridge/config.yml`:

```yaml
# Official Mutualzz hub — leave this as-is
hubUrl: wss://bridge.mutualzz.com

# Paste the token from Mutualzz settings
token: mz_bridge_your_token_here

# Same ID you use when binding Discord / voice in Mutualzz
serverId: survival
```

That's the whole file. Everything else is set in Mutualzz (see "Server settings" below).

### 4. Finish setup in Mutualzz

1. If you edited `config.yml` by hand, run `/mzreload` (no restart needed).
2. In Mutualzz, open **Space Settings → Minecraft Bridge** for this space:
   - Link Discord (if you use it)
   - Bind chat / voice rooms to this `serverId`
3. You’re done on the server side.

### 5. Players

1. Join the Minecraft server.
2. Run `/mzlink` and enter the code from Mutualzz (or `/mzlink <code>`).
3. Voice: `/mzvoice join` or `/mzvoice join <room>` — leave with `/mzvoice leave`.
4. For **hearing people in-game**, install the [Mutualzz Voice](https://git.mutualzz.com/mutualzz/mc-voice) jar for **your Minecraft version and loader** (Fabric needs Fabric API + Amecs on 26.1.2; NeoForge/Forge do not).

In-game voice defaults use **Alt** (not Ctrl) — e.g. **Alt+O** settings, **Alt+M** mute, hold **V** for push-to-talk. Full list: [Mutualzz Voice controls](https://git.mutualzz.com/mutualzz/mc-voice#controls).

---

## Commands

| Command                      | Who     | What it does                                  |
| ---------------------------- | ------- | --------------------------------------------- |
| `/mzlink`                    | Players | Start linking to Mutualzz                     |
| `/mzlink <code>`             | Players | Finish linking with a code from Mutualzz      |
| `/mzvoice join [room]`       | Players | Join Mutualzz voice (`default` if no room)    |
| `/mzvoice leave`             | Players | Leave Mutualzz voice                          |
| `/mzsetup <code> [serverId]` | Ops     | Pair this server using a code from Mutualzz   |
| `/mzsetup new [serverId]`    | Ops     | Get a code to enter in Mutualzz               |
| `/mzsetup cancel`            | Ops     | Stop a running setup                          |
| `/mzreload`                  | Ops     | Reload `config.yml`, no restart               |
| `/mzstatus`                  | Ops     | Show connection, server ID, ping and features |
| `/mzsettings`                | Ops     | Show or change this server's bridge settings  |

Permissions:

- `mutualzz.bridge.link` (everyone)
- `mutualzz.bridge.voice` (everyone)
- `mutualzz.bridge.admin` (operators): `/mzsetup`, `/mzreload`, `/mzstatus` and `/mzsettings`

`/mzreload` checks `config.yml` first. If something is wrong (broken YAML, a value of the wrong type, an invalid `serverId` or `hubUrl`), it lists the problems and keeps running on the old settings. Unknown keys, like a misspelled setting, are reported but don't stop the reload.

Changing `hubUrl`, `token` or `serverId` reconnects, so players in Mutualzz voice need to `/mzvoice join` again. If none of them changed, the bridge stays connected.

`/mzsetup`, `/mzreload`, `/mzstatus` and `/mzsettings` only work for server operators and the console, even if a permission plugin grants `mutualzz.bridge.admin` to someone else.

---

## Server settings

Inventory sync, remote moderation, the ban/unban commands and remote inventory editing are stored in Mutualzz. Space admins change them in **Space Settings → Minecraft Bridge**, on this server's card, and server operators can change them in game:

- `/mzsettings` shows the current values.
- `/mzsettings inventorySync|remoteModeration|remoteInventoryEdit on|off` turns a feature on or off.
- `/mzsettings banCommand|unbanCommand <command>` changes a ban command, e.g. `/mzsettings banCommand litebans:ban {name} {reason}`.

Changes from either side reach the other right away, no `/mzreload` needed. A server that's offline gets them when it next connects. Until the plugin has connected once, all of them are off.

Older configs that still have these keys keep working: the plugin ignores the lines and logs a reminder that they can be deleted. Remote inventory editing keeps the value your server last reported; the others start from the defaults below.

---

## Inventory sync

With **Inventory sync** on (the default), the plugin sends each player's inventory and ender chest to Mutualzz:

- when they leave the server,
- every few minutes while they're online,
- live while someone is viewing it in Mutualzz.

This applies to **every player on the server**, including players without a Mutualzz account. Space admins of the connected space can view any player's saved inventory; players can view their own after `/mzlink`. Snapshots are deleted when the bridge is deleted.

To stop it, turn **Inventory sync** off on the server's card in Mutualzz.

## Remote moderation

With **Remote moderation** on, admins of the connected Mutualzz space can kick and ban players on this server from the app. Off by default.

Bans run the **Ban command** / **Unban command** (default `ban {name} {reason}` / `pardon {name}`) as the console, so ban plugins (EssentialsX, LiteBans, …) keep working. Change them if your plugin uses different ones. `{name}` and `{reason}` are filled in. Only ban and unban commands are accepted (`ban`, `tempban`, `pardon`, `unban` and the IP variants, optionally with a plugin prefix like `litebans:ban`); the plugin refuses anything else, so the setting can't be used to run other console commands. Every remote command is written to the server log.

Servers that were offline when a ban or unban happened catch up the next time they connect. If you turn remote moderation on later, bans made in Mutualzz while it was off are applied right away.

## Remote inventory editing

With **Remote inventory editing** on, space admins can give, remove, move and change the amount of items in player inventories from the app — also for offline players (applied when they next join). Off by default.

Every edit is checked against the slot's current state when it's applied: items the server already knew are compared byte for byte, and items created by an earlier edit in the same queue are compared by item type. If the inventory changed in the meantime, that edit and every later one are rejected instead of applied, so items can't be duplicated. Queued edits for offline players are applied together, in order, in a single tick when they join. Every edit is written to the server log.

## Checklist

- [ ] Official plugin jar in `plugins/`
- [ ] Paired with `/mzsetup`, or `config.yml` has `hubUrl: wss://bridge.mutualzz.com`, your `token`, and `serverId`
- [ ] `/mzreload` run after editing config by hand
- [ ] Bridge shows connected in Mutualzz
- [ ] Discord / voice rooms bound to this `serverId` (if you use them)
- [ ] Server settings (inventory sync, moderation, inventory editing) checked on the server's card in Mutualzz
- [ ] Players linked with `/mzlink`
- [ ] (Optional) Players installed Mutualzz Voice **for their MC version + loader** for in-game audio

---

## Troubleshooting

- **Something looks broken** — Run `/mzstatus`. It shows whether the bridge is connected, the ping, which features are on and the last error.
- **`/mzreload` says config.yml has errors** — Fix the listed lines. The bridge keeps running on the old settings until the file is valid.
- **`/mzsetup` says the code is invalid** — Codes last 10 minutes and work once. Generate a new one.
- **Log says the server was removed from the bridge** — A space admin removed it in Mutualzz. The plugin stops reconnecting. Run `/mzsetup` to pair it again.
- **Log says the bridge token was replaced** — Someone used Get a New Token in Mutualzz, which disconnects every server. Run `/mzsetup`, or put the new token in `config.yml` and run `/mzreload`.
- **Bridge won’t connect** — Check the token is correct and the server can reach `wss://bridge.mutualzz.com` (outbound WebSocket).
- **Plugin disables on enable** — Server is older than **1.18.2**.
- **Chat doesn’t appear in Discord** — Bind the Discord channel to this bridge’s `serverId` in Mutualzz.
- `/mzvoice` **says not linked** — Player needs `/mzlink` first.
- **Joined voice but silent in Minecraft** — Expected without Mutualzz Voice, or with a jar that doesn’t match the client’s MC version + loader.
- **Wrong** `serverId` — Must match what you set when binding rooms in Mutualzz.
