package de.raphaelgoetz.buildLite.world

import de.raphaelgoetz.buildLite.buildLiteInstance
import de.raphaelgoetz.buildLite.sql.RecordWorld
import de.raphaelgoetz.buildLite.sql.getAllSqlWorlds
import org.bukkit.Bukkit

/**
 * Converts all registered worlds to the server's [WorldLayout] at once.
 *
 * Worlds are converted when someone enters them anyway. Doing it in one go after an upgrade
 * surfaces broken worlds right away, while the backup is still around.
 */
object WorldConverter {

    private var running = false

    data class Result(val converted: Int, val failed: List<RecordWorld>)

    /** Returns the number of worlds that will be converted, or null if a run is in progress. */
    fun convertAll(onProgress: (String) -> Unit, onDone: (Result) -> Unit): Int? {
        if (running) return null

        val pending = getAllSqlWorlds().filter { worldLayout.needsConversion(it.uniqueId.toString()) }
        running = true
        convertNext(ArrayDeque(pending), Result(0, emptyList()), onProgress, onDone)
        return pending.size
    }

    // One world per run, with a pause in between, so that the server keeps ticking.
    private fun convertNext(
        pending: ArrayDeque<RecordWorld>,
        result: Result,
        onProgress: (String) -> Unit,
        onDone: (Result) -> Unit,
    ) {
        Bukkit.getScheduler().runTaskLater(buildLiteInstance(), Runnable {
            val record = pending.removeFirstOrNull()
            if (record == null) {
                running = false
                onDone(result)
                return@Runnable
            }

            val success = convert(record)
            onProgress("${if (success) "Converted" else "FAILED to convert"} ${record.group}/${record.name} (${record.uniqueId})")

            val next = if (success) result.copy(converted = result.converted + 1) else result.copy(failed = result.failed + record)
            convertNext(pending, next, onProgress, onDone)
        }, PAUSE_TICKS)
    }

    private fun convert(record: RecordWorld): Boolean {
        val name = record.uniqueId.toString()
        if (!WorldLoader.lazyLoad(LoadableWorld(record.uniqueId), record.generator)) return false

        val world = Bukkit.getWorld(name) ?: return false
        if (world.players.isEmpty()) Bukkit.unloadWorld(world, true)
        return !worldLayout.needsConversion(name)
    }

    private const val PAUSE_TICKS = 5L
}
