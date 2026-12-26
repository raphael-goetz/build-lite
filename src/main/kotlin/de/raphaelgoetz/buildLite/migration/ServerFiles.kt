package de.raphaelgoetz.buildLite.migration

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.OverlappingFileLockException
import java.sql.DriverManager
import java.util.Properties
import java.util.UUID

data class RegisteredWorld(val uniqueId: UUID, val name: String, val group: String)

/** Finds everything the migration tool needs in the folder of a stopped server. */
class ServerFiles(val root: File) {

    val levelName: String = File(root, "server.properties").takeIf { it.isFile }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) }.getProperty("level-name") }
        ?.ifBlank { null }
        ?: "world"

    /** The folder with all worlds; the server's root unless bukkit.yml says otherwise. */
    val container: File = yamlValue(File(root, "bukkit.yml"), "world-container")?.let(::resolve) ?: root

    val pluginFolder = File(root, "plugins/build-lite")

    private val databaseUrl: String = yamlValue(File(pluginFolder, "config.yml"), "url") ?: "jdbc:sqlite:worlds.db"

    /** The SQLite file, or null if build-lite is configured to use another database. */
    val databaseFile: File? = databaseUrl.takeIf { it.startsWith(SQLITE_PREFIX) }
        ?.removePrefix(SQLITE_PREFIX)
        ?.substringBefore('?')
        ?.let(::resolve)

    /** The server keeps a lock on its main world for as long as it is running. */
    fun isRunning(): Boolean {
        val lock = File(container, "$levelName/session.lock")
        if (!lock.isFile) return false

        return RandomAccessFile(lock, "rw").use { file ->
            try {
                val acquired = file.channel.tryLock()
                acquired?.release()
                acquired == null
            } catch (_: OverlappingFileLockException) {
                true
            }
        }
    }

    fun registeredWorlds(): List<RegisteredWorld> {
        val file = databaseFile
            ?: throw MigrationException("Only SQLite databases are supported, but the config says $databaseUrl")
        // The driver would silently create an empty database.
        if (!file.isFile) throw MigrationException("There is no database at ${file.path}")

        return DriverManager.getConnection("$SQLITE_PREFIX${file.path}").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("""SELECT uuid, name, "group" FROM worlds ORDER BY "group", name""").use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(RegisteredWorld(rows.getObject(1).toUuid(), rows.getString(2), rows.getString(3)))
                        }
                    }
                }
            }
        }
    }

    private fun resolve(path: String): File = File(path).let { if (it.isAbsolute) it else File(root, path).normalize() }

    private companion object {
        const val SQLITE_PREFIX = "jdbc:sqlite:"
    }
}

/** Exposed stores UUIDs as 16 bytes in SQLite. */
private fun Any.toUuid(): UUID = when (this) {
    is ByteArray -> ByteBuffer.wrap(this).let { UUID(it.long, it.long) }
    else -> UUID.fromString(toString())
}

/** Just enough YAML to read a single, uniquely named string from the two configs we need. */
private fun yamlValue(file: File, key: String): String? {
    if (!file.isFile) return null
    val pattern = Regex("""^\s*$key:\s*(?:"([^"]*)"|'([^']*)'|([^#]*?))\s*(?:#.*)?$""")

    return file.readLines()
        .firstNotNullOfOrNull { pattern.matchEntire(it) }
        ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
}
