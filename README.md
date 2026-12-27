# SitakoRanks

> Animated Ranks, Virtual TextDisplay Nametags, Chat, Tablist, Scoreboard, In-Game Store & Vault Permission Engine for Paper 1.20.1.

**Version:** `1.0.0` · **Platform:** `Paper 1.20+` · **Java:** `17+` · **Source Files:** `45 main / 8 test`

---

## How It Works

Replaces LuckPerms, TAB, and nametag plugins in a single high-performance engine. Supports animated RGB gradients, custom resource-pack `<font:...>` bitmap badges (auto-stripped of `[]` brackets), ProtocolLib packet-based above-head `TextDisplay` nametags, smart-diff 10 FPS Tablist & Scoreboards, temporary timed ranks, secondary suffix ranks, Vault permissions/chat, coins, and an interactive `/store` GUI.

## Key Features

- Full Vault Permission & Chat provider with rank inheritance, per-player overrides, and live `/rank perm` GUI.
- Animated RGB ranks + automatic bracket-free rendering for custom `<font:...>` bitmap badges.
- ProtocolLib virtual packet `TextDisplay` nametags (zero server entities, zero jitter) + smart-diff Tablist & Scoreboard.
- Timed ranks, suffix ranks, built-in coin economy (`/coins`), in-game rank `/store`, and donor perk commands.

## Commands

| Command | Usage | Description |
| :--- | :--- | :--- |
| `/rank` | `/rank <set|reset|info|perms|perm|checkperm|list|reload>` | Manage player ranks, view rank info, and edit rank permissions live |
| `/sb` | `/sb toggle` | Toggle your sidebar scoreboard |
| `/pperm` | `/pperm <add|remove|clear|info|gui> [args]` | OP/Admin Per-Player Online & Offline Permission Manager |
| `/stafflist` | `/stafflist [gui]` | Roster and Manager for Online and Offline Staff |
| `/store` | `/store` | Open the official server rank store |
| `/coins` | `/coins <set|give|take|check|reset> <player> [amount]` | Manage player coins for the rank store (Online & Offline) |
| `/workbench` | `/workbench` | Open a virtual crafting table anywhere |
| `/enderchest` | `/enderchest` | Open your ender chest from anywhere |
| `/feed` | `/feed` | Restore your hunger bar |
| `/heal` | `/heal` | Restore full health and hunger |
| `/condense` | `/condense` | Automatically compact raw ingots and minerals into blocks |
| `/hat` | `/hat` | Wear the held item as a hat |
| `/near` | `/near` | Scan nearby players |

## Permissions

| Permission Node | Default | Description |
| :--- | :---: | :--- |
| `sitakoranks.admin` | `op` | Full administration permissions for SitakoRanks |
| `sitakoranks.store.use` | `true` | Allows opening the /store rank GUI |
| `sitakoranks.coins.admin` | `op` | Allows checking and modifying player coin balances |
| `sitakoranks.perks.workbench` | `op` | — |
| `sitakoranks.perks.enderchest` | `op` | — |
| `sitakoranks.perks.feed` | `op` | — |
| `sitakoranks.perks.heal` | `op` | — |
| `sitakoranks.perks.condense` | `op` | — |
| `sitakoranks.perks.hat` | `op` | — |
| `sitakoranks.perks.near` | `op` | — |
| `sitakoranks.chat.color` | `op` | Allows using color and formatting codes in chat |
| `sitakoranks.sb.toggle` | `true` | Allows toggling sidebar scoreboard visibility |
| `sitakoranks.bypass` | `op` | Allows bypassing rank hierarchy protection and changing own rank |

## Configuration & Integrations

- SQLite (`data.db` / WAL mode)
- Vault API
- Optional integrations: `Vault`, `SitakoEssentials`, `PlaceholderAPI`, `SitakoStream`, `ProtocolLib`
- `config.yml` sections: `animation`, `economy`, `chat`, `nametag`, `scoreboard`, `tablist`, `messages`

## Build & Installation

```bash
mvn clean package
```

1. Copy the compiled JAR from `target/` into your server's `plugins/` folder.
2. Restart the server to generate default configuration files.

---

*Part of the **TakoMC / Sitako** custom Minecraft plugin suite.*
