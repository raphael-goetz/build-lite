# Upgrading a server to Minecraft 26.3

This guide moves a build-lite server from Minecraft 1.21.9 – 1.21.11 to 26.3. It applies to 26.1 and 26.2 as well, since the big change happened in 26.1.

> [!WARNING]
> There is no way back other than a backup. Once a world was opened in 26.3, older versions can't load it anymore.

## What changed

Up to 1.21, every world had its own folder next to the main world. Since 26.1, all worlds are stored inside the main world:

| | Location of a build-lite world |
|---|---|
| 1.21.11 and older | `<uuid>/` |
| 26.1 and newer | `world/dimensions/minecraft/<uuid>/` |

build-lite looks at the version of your server and picks the matching storage format on its own. The same jar works on both, there is nothing to configure.

Paper converts a world the first time it is loaded. build-lite makes sure that this can't go wrong silently, and adds a tool and a command to do it for all worlds at once.

## Before you start

You need

- **Java 25.** Minecraft 26.1 and newer don't start with Java 21. Check with `java -version`.
- **Free disk space** for one full copy of your worlds.
- The new `build-lite-VERSION-all.jar` and, optionally, the script for your system: [`migrate-worlds.sh`](../scripts/migrate-worlds.sh) (Linux, macOS) or [`migrate-worlds.ps1`](../scripts/migrate-worlds.ps1) (Windows).

## Step by step

### 1. Stop the server and swap the plugin

Stop the server with `stop`. Delete the old build-lite jar from `plugins/` and put the new one there. Keep the `plugins/build-lite` folder and `worlds.db`.

### 2. Back up and check

Run this in the folder of your server:

```sh
sh migrate-worlds.sh prepare                                          # Linux, macOS
powershell -ExecutionPolicy Bypass -File migrate-worlds.ps1 prepare   # Windows
```

It copies all worlds, the database and the config to `build-lite-backup-<date>` *next to* your server's folder. Then it lists your worlds:

```
  maps/city (c6fc8e4d-…): needs conversion
  maps/harbour (8338ec04-…): needs conversion

No problems found.
```

If a world is reported as `CONFLICT`, see [below](#a-world-is-reported-as-conflict) before you continue.

### 3. Update Paper

Replace your server jar with [Paper 26.3](https://papermc.io/downloads/paper) and start the server with Java 25.

Paper now converts the main world. It shows a warning and waits 30 seconds before it begins, which is expected. Wait until the server says `Done`.

### 4. Convert the build-lite worlds

Run this in the console, or in game with the permission `build-lite.command.world.convert`:

```
convertworlds
```

It converts one world after the other and tells you about each. You could skip this, since a world is also converted when someone enters it. But this way you find out about problems now, and not in three months.

### 5. Verify

Stop the server once more and run

```sh
sh migrate-worlds.sh verify                                          # Linux, macOS
powershell -ExecutionPolicy Bypass -File migrate-worlds.ps1 verify   # Windows
```

This compares every world to the newest backup, and reports region files that are missing. If it ends with `All worlds are converted, and nothing from the backup is missing.`, start the server and have a look at a few worlds yourself. Keep the backup until you did.

## If something goes wrong

### Going back

1. Stop the server.
2. Move the main world (`world`, `world_nether`, `world_the_end`) and `worlds.db` out of the server's folder. Also move any `worlds.db-wal` and `worlds.db-shm`.
3. Copy the contents of `build-lite-backup-<date>` into the server's folder.
4. Put the old Paper jar back and start it with the Java version you used before.

### A world is reported as CONFLICT

The world has files in both the old and the new location. This happens when an older build-lite was already used on 26.x and created an empty world, or when old folders were copied back. build-lite refuses to load such a world rather than guessing which one is right.

Decide which one to keep and move the other one out of the server's folder. If an older build-lite was involved, the original is `<uuid>/`, and the empty one is `world/dimensions/minecraft/<uuid>/`.

### A world has lost its game rules

If `level.dat` was missing from an old world folder, there are no settings left to convert. The blocks are all there, and build-lite applies its defaults for new worlds.

### A world has no files, only a leftover database entry

The world was already gone before the upgrade. It doesn't show up in the menus and does no harm.

## Good to know

- **Importing worlds** works as before: put the world's folder next to the main world and use the migration menu. On 26.x, the menu also lists worlds of other plugins in `world/dimensions/minecraft/`. Only worlds that aren't loaded can be imported.
- **Exports** from 26.x are complete worlds in the new format. They open in 26.x, but not in 1.21.
- **Scripts that access world folders**, such as backups or map renderers, need the new paths.

## Without the scripts

The scripts only call the tool inside the plugin's jar. You can also use it directly:

```sh
java -jar plugins/build-lite-VERSION-all.jar check
java -jar plugins/build-lite-VERSION-all.jar backup --to /mnt/backups
java -jar plugins/build-lite-VERSION-all.jar verify --backup /mnt/backups/build-lite-backup-20261226-201538
```

It reads the name of the main world, the world container and the path of the database from your server's configs. It never changes or deletes a world. Only SQLite, the default, is supported as a database.
