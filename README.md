<div align="center">

<img width="760" src="https://art.maximjsx.com/api/banner?title=build-lite&subtitle=Build%20management%20for%20Paper&font=pixel&scene=mountains&theme=grass&width=1000&height=300" alt="build-lite">

**A minimal build-management tool, managing worlds, events and players for an enjoyable building session.**

[![Release](https://img.shields.io/github/v/release/raphael-goetz/build-lite?style=flat&color=4d7c0f&label=release)](https://github.com/raphael-goetz/build-lite/releases/latest)
[![Paper](https://img.shields.io/badge/Paper-1.21.9%20--%2026.3-65a30d?style=flat)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%20%7C%2025-84cc16?style=flat&logo=openjdk&logoColor=white)](https://adoptium.net)
[![Docs](https://img.shields.io/badge/docs-GitBook-365314?style=flat&logo=gitbook&logoColor=white)](https://build-lite.gitbook.io/build-lite/)

<a href="https://github.com/raphael-goetz/build-lite/releases/latest"><img height="52" src="https://art.maximjsx.com/api/button?text=Download&icon=download&color=65a30d&height=52" alt="Download"></a>

</div>

> [!WARNING]
> This plugin manipulates the server extensively (physics, entity spawning, raids, block events). It is only made for a better level-designing experience and shouldn't be used for other things.

## What it does

- Create and manage worlds in groups, with a void or chessboard generator
- Changes world physics and many Minecraft events so nothing breaks or spawns while you build
- Each world has a status, its own spawn, credits for the builders and favorites
- Build mode decides who can change a world; night mode and review mode on top
- Warps, reviews and banners from in-game menus
- Tracks build time per player and skips AFK time
- Exports worlds as `.tar.gz` and serves them over a small HTTP server

Every world carries one of six states, set when it is created and changeable later: Not Started, Planning, Under Construction, Review Required, Finished, Archived.

## Commands

| Command | Permission | |
|---|---|---|
| `/worlds` | `build-lite.command.menu.worlds` | World menu: create, enter, edit, migrate, delete |
| `/warps` | `build-lite.command.menu.warps` | Warps in the current world |
| `/reviews` | `build-lite.command.menu.reviews` | Reviews of the current world |
| `/players` | `build-lite.command.menu.players` | The other players online |
| `/banner` | `build-lite.command.menu.banner` | Banner editor |
| `/fly <0-10>` | `build-lite.command.player.fly` | Fly speed |
| `/buildtime` | `build-lite.buildtime.admin` | Build time per player: today, 7 days, 30 days, all time |
| `/convertworlds` | `build-lite.command.world.convert` | Converts all worlds to the storage format of Minecraft 26.1 and newer |

Entering a world needs `build-lite.world.enter.<group>.<name>`, with `*` for a whole group or every world. All permissions and commands are in the [docs](https://build-lite.gitbook.io/build-lite/permissions).

## Installation

Needs a Paper server:

| Minecraft | Java |
|---|---|
| 1.21.9 – 1.21.11 | 21 |
| 26.1 – 26.3 | 25 |

The same jar works on all of them. Coming from 1.21? Follow the [upgrade guide](docs/UPGRADE-26.3.md) first, since Minecraft 26.1 moved all worlds to a new place.

1. Download `build-lite-VERSION-all.jar` from the [latest release](https://github.com/raphael-goetz/build-lite/releases/latest) into `plugins/`.
2. Start the server once, then adjust `plugins/build-lite/config.yml`:

```yaml
http:
  hasServer: true      # serve world exports over HTTP
  port: 8080
  host: "127.0.0.1"
location:              # where players spawn
  x: 0.5
  y: 100
  z: 0.5
  yaw: 0.0
  pitch: 0.0
sql:
  driver: "org.sqlite.JDBC"
  url: "jdbc:sqlite:worlds.db"
build-time:
  afkThresholdSeconds: 180
  tickIntervalSeconds: 20
```

[Configuration](https://build-lite.gitbook.io/build-lite/configuration) | [Importing worlds](https://build-lite.gitbook.io/build-lite/import-worlds) | [Exporting worlds](https://build-lite.gitbook.io/build-lite/export-worlds)

<div align="center">
<br>
<sub>Built on <a href="https://github.com/raphael-goetz/astralis">Astralis</a> | <a href="https://build-lite.gitbook.io/build-lite/">Documentation</a> | Made by <a href="https://github.com/raphael-goetz">Raphael Goetz</a></sub>
</div>
