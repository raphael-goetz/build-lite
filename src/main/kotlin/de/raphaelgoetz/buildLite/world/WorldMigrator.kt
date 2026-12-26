package de.raphaelgoetz.buildLite.world

import de.raphaelgoetz.buildLite.sql.isSqlWorld
import org.bukkit.Bukkit
import org.bukkit.generator.ChunkGenerator
import java.io.IOException
import java.util.UUID

object WorldMigrator {

    /** Returns true only if the foreign world was found, renamed, and loaded
     * successfully. Callers must not persist a world record for a migration
     * that returns false. */
    fun migrate(
        oldName: String,
        newUuid: UUID,
        generator: ChunkGenerator,
    ): Boolean {
        if (Bukkit.getWorld(oldName) != null) {
            Bukkit.getLogger().warning("Could not migrate world '$oldName': it is still loaded.")
            return false
        }

        try {
            worldLayout.adopt(oldName, newUuid.toString())
        } catch (ex: IOException) {
            Bukkit.getLogger().warning("Could not migrate world '$oldName': ${ex.message}")
            return false
        }

        return try {
            worldLayout.prepareLoad(newUuid.toString())
            WorldCreator.create(newUuid.toString(), generator)
            true
        } catch (ex: Exception) {
            Bukkit.getLogger().warning("Could not create migrated world '$newUuid': ${ex.message}")
            false
        }
    }

    fun detect(): List<String> = worldLayout.importableNames().filterNot { it.isSqlWorld() }
}
