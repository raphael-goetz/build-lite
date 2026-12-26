package de.raphaelgoetz.buildLite.world

import org.bukkit.Bukkit

/** The [WorldLayout] of the server version build-lite is running on. */
val worldLayout: WorldLayout by lazy {
    worldLayoutFor(
        minecraftVersion = Bukkit.getMinecraftVersion(),
        container = Bukkit.getWorldContainer(),
        // The first world is always the main one, however it is called in server.properties.
        levelName = Bukkit.getWorlds().first().name,
    )
}
