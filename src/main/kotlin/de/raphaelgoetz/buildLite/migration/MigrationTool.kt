package de.raphaelgoetz.buildLite.migration

import de.raphaelgoetz.buildLite.world.DimensionWorldLayout
import de.raphaelgoetz.buildLite.world.childDirectories
import de.raphaelgoetz.buildLite.world.chunkFiles
import de.raphaelgoetz.buildLite.world.hasChunks
import de.raphaelgoetz.buildLite.world.hasLevelData
import java.io.File
import java.io.PrintStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess

class MigrationException(message: String) : Exception(message)

enum class WorldStatus(val text: String) {
    PENDING("needs conversion"),
    CONVERTED("converted"),
    CONFLICT("CONFLICT: exists in the old and the new location"),
    MISSING("no files, only a leftover database entry"),
}

/**
 * Accompanies a server through the update to Minecraft 26.1 or newer. Runs on its own, while the
 * server is stopped, and never changes or deletes a world: the conversion itself is up to Paper.
 */
class MigrationTool(private val server: ServerFiles, private val out: PrintStream = System.out) {

    private val layout = DimensionWorldLayout(server.container, server.levelName)

    fun statusOf(world: RegisteredWorld): WorldStatus {
        val name = world.uniqueId.toString()
        return when {
            layout.conflictOf(name) != null -> WorldStatus.CONFLICT
            layout.needsConversion(name) -> WorldStatus.PENDING
            layout.folderOf(name) != null -> WorldStatus.CONVERTED
            else -> WorldStatus.MISSING
        }
    }

    /** Prints the state of all registered worlds. Returns false if there is something to fix. */
    fun check(): Boolean {
        val statuses = printStatuses()
        val problems = statuses.count { it == WorldStatus.CONFLICT }

        out.println()
        out.println(if (problems == 0) "No problems found." else "$problems world(s) need attention, see above.")
        return problems == 0
    }

    /** Copies all worlds, the database and the plugin's config into a new folder in [target]. */
    fun backup(target: File, now: LocalDateTime = LocalDateTime.now()): File {
        requireStopped()

        val destination = File(target, "build-lite-backup-${now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}")
        if (destination.exists()) throw MigrationException("${destination.path} already exists")

        val sources = backupSources()
        val size = sources.sumOf { source -> source.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        if (!target.isDirectory && !target.mkdirs()) throw MigrationException("Could not create ${target.path}")
        if (target.usableSpace < size) {
            throw MigrationException("The backup needs ${size / MEBIBYTE} MiB, but ${target.path} only has ${target.usableSpace / MEBIBYTE} MiB left")
        }

        for (source in sources) {
            out.println("Copying ${source.path}")
            val copy = File(destination, backupPath(source))
            source.copyRecursively(copy)
            if (source.contentSizes() != copy.contentSizes()) {
                throw MigrationException("The copy of ${source.path} is incomplete, do not use this backup")
            }
        }

        out.println()
        out.println("Backed up ${size / MEBIBYTE} MiB to ${destination.path}")
        return destination
    }

    /** Checks that every world was converted, and that no chunk file of the [backup] got lost. */
    fun verify(backup: File?): Boolean {
        var success = printStatuses().none { it == WorldStatus.PENDING || it == WorldStatus.CONFLICT }

        if (backup != null) {
            if (!backup.isDirectory) throw MigrationException("There is no backup at ${backup.path}")
            val before = DimensionWorldLayout(backup, server.levelName)

            for (world in server.registeredWorlds()) {
                val name = world.uniqueId.toString()
                val expected = before.folderOf(name)?.chunkFiles().orEmpty()
                val lost = expected - layout.folderOf(name)?.chunkFiles().orEmpty().toSet()
                if (lost.isEmpty()) continue

                success = false
                out.println("${world.group}/${world.name} lost ${lost.size} of ${expected.size} files: ${lost.take(3)}")
            }
        }

        out.println()
        out.println(if (success) "All worlds are converted" + (if (backup != null) ", and nothing from the backup is missing." else ".") else "The migration is not complete, see above.")
        return success
    }

    private fun printStatuses(): List<WorldStatus> {
        out.println("Worlds in ${server.container.path}, main world '${server.levelName}':")
        return server.registeredWorlds().map { world ->
            statusOf(world).also { out.println("  ${world.group}/${world.name} (${world.uniqueId}): ${it.text}") }
        }
    }

    private fun requireStopped() {
        if (server.isRunning()) throw MigrationException("The server is still running, stop it first")
    }

    private fun backupSources(): List<File> {
        val worlds = server.container.childDirectories()
            .filter { it.name == server.levelName || it.hasLevelData() || it.hasChunks() }
        // SQLite may keep recent changes in files next to the database.
        val database = server.databaseFile
            ?.let { file -> listOf("", "-wal", "-shm").map { File(file.path + it) } }
            .orEmpty()

        return (worlds + database + File(server.pluginFolder, "config.yml")).filter { it.exists() }
    }

    /** Worlds go to the top of the backup, everything else keeps its place in the server folder. */
    private fun backupPath(source: File): String = when {
        source.parentFile == server.container -> source.name
        source.startsWith(server.root) -> source.relativeTo(server.root).path
        else -> source.name
    }

    private companion object {
        const val MEBIBYTE = 1024 * 1024
    }
}

private fun File.contentSizes(): Map<String, Long> = walkTopDown()
    .filter { it.isFile }
    .associate { it.relativeTo(this).path to it.length() }

private const val USAGE = """Usage: java -jar build-lite-VERSION-all.jar <command> [options]

Run this in the folder of your server, while the server is stopped.

  check                    show which worlds need to be converted
  backup [--to <folder>]   copy all worlds, the database and the config (default: next to the server)
  verify [--backup <dir>]  check that all worlds were converted, and compare them to a backup

  --server <folder>        the server's folder, if it is not the current one
"""

fun main(args: Array<String>) {
    // There is no logging backend outside of the server, and SLF4J would complain about that.
    System.setProperty("slf4j.internal.verbosity", "ERROR")
    exitProcess(runMigrationTool(args.toList()))
}

/** Returns the exit code: 0 if all is well, 1 if there are problems, 2 if the tool could not run. */
fun runMigrationTool(args: List<String>, out: PrintStream = System.out): Int {
    val options = args.drop(1).chunked(2)
    val known = setOf("--server", "--to", "--backup")
    if (args.isEmpty() || options.any { it.size != 2 || it[0] !in known }) {
        out.println(USAGE)
        return 2
    }

    fun option(name: String) = options.lastOrNull { it[0] == name }?.let { File(it[1]).absoluteFile.normalize() }

    return try {
        val root = option("--server") ?: File("").absoluteFile
        val tool = MigrationTool(ServerFiles(root), out)

        when (args.first()) {
            "check" -> if (tool.check()) 0 else 1
            "backup" -> {
                tool.backup(option("--to") ?: root.parentFile ?: root)
                0
            }

            "verify" -> if (tool.verify(option("--backup"))) 0 else 1
            else -> {
                out.println(USAGE)
                2
            }
        }
    } catch (ex: MigrationException) {
        out.println("Error: ${ex.message}")
        2
    }
}
