package de.raphaelgoetz.buildLite.world

import de.raphaelgoetz.astralis.event.listen
import de.raphaelgoetz.astralis.event.unregister
import de.raphaelgoetz.astralis.schedule.doLater
import de.raphaelgoetz.astralis.text.sendText
import de.raphaelgoetz.astralis.ux.color.Colorization
import de.raphaelgoetz.buildLite.PREFIX
import de.raphaelgoetz.buildLite.cache.CacheReview
import de.raphaelgoetz.buildLite.config.toJson
import de.raphaelgoetz.buildLite.config.toMeta
import de.raphaelgoetz.buildLite.buildLiteInstance
import de.raphaelgoetz.buildLite.sql.RecordWorld
import de.raphaelgoetz.buildLite.sql.deleteSqlPlayerCredits
import de.raphaelgoetz.buildLite.sql.deleteSqlPlayerFavorite
import de.raphaelgoetz.buildLite.sql.deleteSqlPlayerLocation
import de.raphaelgoetz.buildLite.sql.deleteSqlPlayerWarps
import de.raphaelgoetz.buildLite.sql.deleteSqlWorld
import de.raphaelgoetz.buildLite.sql.getSqlPlayerReviews
import de.raphaelgoetz.buildLite.sql.getSqlWorld
import de.raphaelgoetz.buildLite.sql.types.WorldGenerator
import de.raphaelgoetz.buildLite.sql.types.toGenerator

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.WorldCreator
import org.bukkit.entity.Player
import org.bukkit.event.world.WorldLoadEvent
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

object WorldLoader {

    /** Returns false if the world failed to load/create, e.g. because Paper's
     * on-disk world migration hit a conflict. Callers must not assume a
     * [WorldLoadEvent] will follow when this returns false. */
    fun lazyLoad(loadableWorld: LoadableWorld, generator: WorldGenerator): Boolean {
        if (Bukkit.getWorld(loadableWorld.uniqueId.toString()) != null) return true
        val creator = WorldCreator(loadableWorld.uniqueId.toString())
        creator.generator(generator.toGenerator())

        return try {
            val keepsSettings = worldLayout.prepareLoad(loadableWorld.uniqueId.toString())
            val world = creator.createWorld()
            if (!keepsSettings) world?.applyBuildSettings()
            world != null
        } catch (ex: Exception) {
            Bukkit.getLogger()
                .warning("Could not create/load world '${loadableWorld.uniqueId}': ${ex.message}")
            false
        }
    }

    /** For a [LoadableLocation] tagged with [OVERWORLD_UUID] -- the vanilla
     * overworld is always loaded and isn't tracked in SqlWorld, so it needs its
     * own teleport path instead of going through the custom-world machinery. */
    fun lazyTeleportOverworld(loadableLocation: LoadableLocation, player: Player) {
        val overworld = Bukkit.getWorld("world") ?: return
        player.teleportAsync(loadableLocation.toLocation(overworld))
        player.sendText("$PREFIX You entered the world: Overworld") {
            color = Colorization.LIME
        }
    }

    fun lazyTeleport(loadableLocation: LoadableLocation, generator: WorldGenerator, player: Player) {
        val world = Bukkit.getWorld(loadableLocation.worldUuid.toString())
        val record = getSqlWorld(loadableLocation.worldUuid)

        if (world != null) {
            val location = loadableLocation.toLocation(world)
            player.teleportAsync(location)
            player.sendText("$PREFIX You entered the world: ${record.name}") {
                color = Colorization.LIME
            }
            return
        }

        val listener = listen<WorldLoadEvent> { event ->
            if (event.world.name != loadableLocation.worldUuid.toString()) {
                return@listen
            }

            CacheReview.loadWorld(event.world, getSqlPlayerReviews(loadableLocation.worldUuid))
            val world = event.world
            val location = loadableLocation.toLocation(world)
            player.teleportAsync(location)
            player.sendText("$PREFIX You entered the world: ${record.name}") {
                color = Colorization.LIME
            }
        }

        if (!lazyLoad(LoadableWorld(loadableLocation.worldUuid), generator)) {
            listener.unregister()
            player.sendText("$PREFIX Failed to load the world: ${record.name}") {
                color = Colorization.RED
            }
            return
        }

        doLater(5) {
            listener.unregister()
        }
    }

    fun lazyUnload(world: World) {
        for (player in world.players) {
            player.teleportAsync(buildLiteInstance().spawnLocation)
            player.sendText("$PREFIX Your current world has been unloaded. You've been teleported back to the servers spawn.") {
                color = Colorization.RED
            }
        }

        CacheReview.unloadWorld(world)
        Bukkit.unloadWorld(world, true)
    }

    fun lazyDelete(record: RecordWorld) {

        val nullableWorld = Bukkit.getWorld(record.uniqueId.toString())
        nullableWorld?.let { world ->
            for (player in world.players) {
                player.sendText("$PREFIX Your current world has been deleted. You've been teleported back to the servers spawn.") {
                    color = Colorization.RED
                }
                player.teleportAsync(buildLiteInstance().spawnLocation)
            }

            Bukkit.unloadWorld(world, false)
        }

        record.deleteSqlPlayerFavorite()
        record.deleteSqlPlayerCredits()
        record.deleteSqlPlayerWarps()
        record.deleteSqlPlayerLocation()
        record.deleteSqlWorld()

        worldLayout.foldersOf(record.uniqueId.toString()).forEach { it.deleteFilesInsideFolder() }
    }

    fun lazyExport(record: RecordWorld) {
        val world = Bukkit.getWorlds().firstOrNull { it.name == record.uniqueId.toString() }

        if (world != null) {
            lazyUnload(world)

            // Players are teleported out asynchronously, and the world can only be unloaded once
            // they are gone. So give it a moment, and try again if that was still the case.
            doLater(5) {
                val remaining = Bukkit.getWorld(record.uniqueId.toString())
                if (remaining != null && !Bukkit.unloadWorld(remaining, true)) {
                    Bukkit.getLogger().warning("Could not export world '${record.uniqueId}': it is still in use.")
                    return@doLater
                }
                exportWorldFolder(record)
            }
        } else {
            // World not loaded, export immediately
            exportWorldFolder(record)
        }
    }

}

private fun File.deleteFilesInsideFolder() {
    if (!this.isDirectory) {
        if (!this.delete()) {
            Bukkit.getLogger().warning("Could not delete file: ${this.absolutePath}")
        }
        return
    }

    for (content in this.listFiles() ?: emptyArray()) {
        content.deleteFilesInsideFolder()
    }

    if (!this.delete()) {
        Bukkit.getLogger().warning("Could not delete directory: ${this.absolutePath}")
    }
}

fun createTarGz(entries: List<ExportEntry>, metaJson: String, outputFile: File) {
    FileOutputStream(outputFile).use { fos ->
        GzipCompressorOutputStream(fos).use { gzos ->
            TarArchiveOutputStream(gzos).use { tarOut ->
                tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_GNU)

                val meta = metaJson.toByteArray()
                tarOut.putArchiveEntry(TarArchiveEntry("meta.json").apply { size = meta.size.toLong() })
                tarOut.write(meta)
                tarOut.closeArchiveEntry()

                for (entry in entries) {
                    tarOut.putArchiveEntry(TarArchiveEntry(entry.file, entry.path))
                    FileInputStream(entry.file).use { it.copyTo(tarOut) }
                    tarOut.closeArchiveEntry()
                }
            }
        }
    }
}

private fun exportWorldFolder(record: RecordWorld) {
    val entries = worldLayout.exportEntries(record.uniqueId.toString())
    if (entries.isEmpty()) {
        Bukkit.getLogger().warning("Could not export world '${record.uniqueId}': it has no files.")
        return
    }

    val result = File(Bukkit.getPluginsFolder(), "build-lite/export/${record.uniqueId}.tar.gz")
    result.parentFile.mkdirs()

    try {
        createTarGz(entries, record.toMeta().toJson(), result)
    } catch (ex: IOException) {
        result.delete()
        Bukkit.getLogger().warning("Could not export world '${record.uniqueId}': ${ex.message}")
    }
}
