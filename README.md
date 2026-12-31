# GeyserCommandsYML

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/hero.png"><img src="showcase/svg/hero.svg" width="100%" alt="GeyserCommandsYML gives Bedrock players your command list as chat suggestions."></picture>

Controls which commands Bedrock players (joining through [Geyser](https://geysermc.org)) see in their command
suggestions. Bedrock's suggestion list gets long and messy with a full Java server's command tree. GeyserCommandsYML
lets you show Bedrock players a short, curated list instead.

It only hides suggestions. It never blocks a command: use permissions for that. A command is never suggested to a
player who lacks its permission, or if the server does not have it.

## Which file to use

There are two builds. Use **one** of them on a server, never both.

| Where Geyser runs | Use | Install it in |
| --- | --- | --- |
| Paper or Spigot server, with Geyser-Spigot or Floodgate | `GeyserCommandsYML-<version>.jar` (the plugin) | `plugins/` |
| Geyser-Velocity (proxy) | `GeyserCommandsYML-Extension-<version>.jar` | `plugins/Geyser-Velocity/extensions/` |
| Geyser-BungeeCord (proxy) | `GeyserCommandsYML-Extension-<version>.jar` | `plugins/Geyser-BungeeCord/extensions/` |
| Geyser Standalone | `GeyserCommandsYML-Extension-<version>.jar` | the `extensions/` folder next to Geyser's config |

The extension also runs inside Geyser-Spigot (`plugins/Geyser-Spigot/extensions/`), but on a Paper server the
plugin is the better choice: it supports LuckPerms group lists and updates players' lists right away.

The extension is the answer to BungeeCord (issue #1) and Geyser Standalone (issue #2) support. **Only Geyser-Spigot
has been tested so far**, on a local test server: the extension loads there and its commands work. Geyser-BungeeCord,
Geyser-Velocity and Geyser Standalone load extensions through the same code path in Geyser, but they have not been run
with this extension, and what a Bedrock player sees on any of them has not been checked with a Bedrock client.

> **Do not install both the plugin and the extension on one server.** Both register `/geysercommands` and both
> filter the same list. The plugin logs a warning if it finds the extension.

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/mechanic.png"><img src="showcase/svg/mechanic.svg" width="100%" alt="The bedrock-commands list in commands.yml becomes the suggestion rows a Bedrock player sees after joining."></picture>

### Plugin vs extension

| | Plugin (Paper/Spigot) | Extension (any Geyser) |
| --- | --- | --- |
| Modes `yml`, `all`, `off` | yes | yes |
| LuckPerms group lists | yes | no (the section is kept but ignored) |
| `/geysercommands reload` updates online players | right away | the next time the server sends its command list (rejoin, server switch, permission change) |
| How it filters | removes commands from the Java command tree before it is sent | removes commands from the list Geyser is about to send to Bedrock |

**Extension limitation:** Geyser merges Java commands that have the same arguments and description into one
Bedrock command with aliases. Almost every plugin command falls into one such group. The extension reaches into
that group to filter single commands. That relies on Geyser internals that are not part of its API (tested with
Geyser 2.13.0). If a future Geyser changes them, the extension logs a warning and falls back to keeping or hiding
each merged group as a whole.

## Requirements

- Plugin: Paper or Spigot 26.4+ with Java 21+, plus Floodgate or Geyser-Spigot (either is enough to detect Bedrock
  players; on a backend behind a Geyser proxy, Floodgate is the one you have). LuckPerms is optional.
- Extension: Geyser 2.13.0 or newer.

## Configuration

Both builds use the same file formats, so you can copy `config.yml` and `commands.yml` between them. The plugin
keeps them in `plugins/GeyserCommandsYML/`. The extension keeps them in its data folder, for example
`plugins/Geyser-Velocity/extensions/geysercommands/`.

### config.yml

| Key | Default | Meaning |
| --- | --- | --- |
| `debug` | `false` | Logs, for each Bedrock player, which commands were kept and which `commands.yml` entries were not sent. |
| `bedrock-tab-complete` | `yml` | `yml`: only commands listed in `commands.yml`. `all`: every command the player may use, minus namespaced duplicates (`essentials:spawn` when `spawn` exists) and the ignore list; `commands.yml` entries are always kept. `off`: change nothing. |
| `bedrock-tab-complete-ignore` | `[]` | Only for `all`. Commands to hide. Matched against the full name, so write `namespace:command` to hide a namespaced one that has no plain version. |
| `bstats` | `true` | Plugin only. Anonymous usage statistics. |
| `reload-permission` | `geysercommands.reload` | Plugin only. Also the permission of `/geysercommands` itself, so every subcommand needs it. |
| `add-permission`, `list-permission`, `remove-permission` | `geysercommands.add` / `.list` / `.remove` | Plugin only, optional. |

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/modes.png"><img src="showcase/svg/modes.svg" width="100%" alt="The bedrock-tab-complete modes: yml keeps only commands.yml entries the player may use, all keeps everything permitted minus namespaced duplicates and the ignore list, off changes nothing. The filter only removes."></picture>

### commands.yml

```yaml
bedrock-commands:
  - "spawn"
  - "home"
  - "//wand"   # a command whose name starts with / (WorldEdit) needs both slashes

# Plugin with LuckPerms only
bedrock-commands-by-group:
  vip:
    - "fly"
  staff:
    - "vanish"
```

Write commands the way players type them, with or without the leading slash. Case and surrounding spaces do not
matter.

### LuckPerms group lists (plugin only)

With LuckPerms installed, a player's list is `bedrock-commands` plus the lists of every group they are in,
including groups they get through inheritance (a `vip` group that inherits `default` gets both lists). Group
membership follows LuckPerms contexts, for example world-specific groups.

- In `yml` mode a group entry is shown only if the player has permission for it, like any other entry.
- In `all` mode group entries are kept even if they are namespaced duplicates or on the ignore list.
- Without LuckPerms the section is ignored and the plugin behaves exactly as without it.
- When you change a player's groups, LuckPerms resends their command list by itself (its
  `update-client-command-list` option, on by default), and the plugin applies the new groups. If you turned that
  option off, run `/geysercommands reload`.

Group lists use the LuckPerms API rather than `group.<name>` permission checks, because a player with the `*`
permission passes every such check and would get every group's list.

## Commands

| Command | Permission | What it does |
| --- | --- | --- |
| `/geysercommands add <command> [group]` | `geysercommands.add` | Adds a command to `commands.yml`. With a group (plugin only), adds it to that group's list. |
| `/geysercommands remove <command> [group]` | `geysercommands.remove` | Removes a command (every spelling of it). |
| `/geysercommands list` | `geysercommands.list` | Shows the global list and the group lists. |
| `/geysercommands reload` | `geysercommands.reload` | Reloads both files. The plugin also resends the command list to online Bedrock players. |

Aliases on the plugin: `/gcyml`, `/geysercommandsyml`. The extension's commands are registered by Geyser under
its id, `/geysercommands`. The plugin's `add` and `remove` keep the comments in `commands.yml`. The extension
rewrites the file and its comments are lost.

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/compare.png"><img src="showcase/svg/compare.svg" width="100%" alt="A Bedrock player's default command suggestions are replaced by the commands listed in commands.yml."></picture>

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/admin.png"><img src="showcase/svg/admin.svg" width="100%" alt="The /geysercommands add, list, remove and reload subcommands, each gated by its own permission node."></picture>

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/setup.png"><img src="showcase/svg/setup.svg" width="100%" alt="Install the plugin or the Geyser extension, pick a tab-complete mode and list commands, then reload to update online Bedrock players instantly."></picture>

## Tested environments

- ✅ **Paper 26.4.1** (`runServer` test server) with Java 21+
- ✅ **Geyser 2.13.0** — plugin via Geyser-Spigot; extension loaded and exercised on Geyser-Spigot
- ✅ **Floodgate 2.2.5** — softdepend detector (or Geyser-Spigot; either is enough)

<picture><source media="(prefers-reduced-motion: reduce)" srcset="showcase/still/tested.png"><img src="showcase/svg/tested.svg" width="100%" alt="Runs on Paper 26.4.1 with Geyser 2.13.0 and Floodgate 2.2.5; the extension has been tested on Geyser-Spigot so far."></picture>

## Building

```sh
gradle build
```

- Plugin: `build/libs/GeyserCommandsYML-<version>.jar`
- Extension: `geyser-extension/build/libs/GeyserCommandsYML-Extension-<version>.jar`

Modules: the root project is the Paper plugin, `core` holds the shared Bukkit-free logic (filter, parsing), and
`geyser-extension` is the Geyser extension.

`gradle runServer` starts a local Paper test server with Geyser, Floodgate and LuckPerms. `-PnoLuckPerms` leaves
LuckPerms out. `-PextensionSmokeTest` leaves the plugin out, so you can test the extension in
`run/plugins/Geyser-Spigot/extensions/`.

## Assets

The animated panels above are built with [Blockstage](https://github.com/thelabcorner/Blockstage). Sources live in `examples/geysercommandsyml/` there; generated WebP, SVG, stills and Markdown (GitHub/Modrinth variants) are in [showcase/](showcase/), with per-panel sizes and loop checks in `showcase/report.json`.
