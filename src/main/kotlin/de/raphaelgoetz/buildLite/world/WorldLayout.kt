package de.raphaelgoetz.buildLite.world

import java.io.File
import java.io.IOException

private const val LEVEL_DATA = "level.dat"
private const val OLD_LEVEL_DATA = "level.dat_old"
private const val LEGACY_UID = "uid.dat"

/** The directories that hold a world's actual content, in every Minecraft version. */
private val CHUNK_DIRECTORIES = listOf("region", "entities", "poi")

/** A file that goes into a world export, and the path it gets inside the archive. */
data class ExportEntry(val file: File, val path: String)

/**
 * Where worlds live on disk. Minecraft 26.1 moved every world into the main world's
 * `dimensions` folder, so this differs per server version; see [worldLayoutFor].
 *
 * Deliberately free of Bukkit calls: the offline migration tool uses it as well.
 */
sealed class WorldLayout(protected val container: File, protected val levelName: String) {

    /** Names of everything that could be a world. Meant for lookups, may contain other folders. */
    abstract fun existingNames(): Set<String>

    /** The folder currently holding the world, or null if there is none. */
    abstract fun folderOf(name: String): File?

    /** Every folder belonging to the world; more than one after an interrupted conversion. */
    abstract fun foldersOf(name: String): List<File>

    /**
     * Must run right before Bukkit loads the world. Throws if loading would lose data. Returns false
     * if the world has no settings of its own (game rules, difficulty), so they have to be set again.
     */
    @Throws(IOException::class)
    abstract fun prepareLoad(name: String): Boolean

    /** True if the world still has to be converted to this layout. */
    abstract fun needsConversion(name: String): Boolean

    /** Names of worlds that could be imported, whether or not build-lite already knows them. */
    abstract fun importableNames(): List<String>

    /** Renames a foreign world, so that it can be loaded as [newName]. */
    @Throws(IOException::class)
    abstract fun adopt(oldName: String, newName: String)

    /** The files of the world, laid out so that the archive is a complete world folder. */
    abstract fun exportEntries(name: String): List<ExportEntry>

    protected fun legacyFolder(name: String) = File(container, name)

    protected fun legacyImportableNames(): List<String> = container.childDirectories()
        .filter { it.name != levelName && it.name != "${levelName}_nether" && it.name != "${levelName}_the_end" }
        .filter { it.hasLevelData() }
        .map { it.name }

    protected fun rename(source: File, target: File) {
        if (target.exists() || !source.renameTo(target)) {
            throw IOException("Could not rename ${source.absolutePath} to ${target.absolutePath}")
        }
    }
}

/** Up to 1.21.11: every world is a complete world folder of its own, next to the main world. */
class LegacyWorldLayout(container: File, levelName: String) : WorldLayout(container, levelName) {

    override fun existingNames(): Set<String> = container.childDirectories().mapTo(mutableSetOf()) { it.name }

    override fun folderOf(name: String): File? = legacyFolder(name).takeIf { it.isDirectory }

    override fun foldersOf(name: String): List<File> = listOfNotNull(folderOf(name))

    override fun prepareLoad(name: String): Boolean = true

    override fun needsConversion(name: String): Boolean = false

    override fun importableNames(): List<String> = legacyImportableNames()

    override fun adopt(oldName: String, newName: String) {
        val folder = folderOf(oldName) ?: throw IOException("There is no world folder named $oldName")

        // Without these the server creates fresh level data instead of keeping foreign settings.
        for (file in listOf(LEVEL_DATA, OLD_LEVEL_DATA, LEGACY_UID)) File(folder, file).delete()
        rename(folder, legacyFolder(newName))
    }

    override fun exportEntries(name: String): List<ExportEntry> = folderOf(name)?.exportTree().orEmpty()
}

/**
 * Since 26.1: worlds are dimensions of the main world, in `<level>/dimensions/minecraft/<name>`.
 *
 * Paper converts a legacy folder on its own when the world is loaded, but only if that folder has
 * a `level.dat`. Otherwise it ignores the folder and generates an empty world. [prepareLoad]
 * covers that case.
 */
class DimensionWorldLayout(container: File, levelName: String) : WorldLayout(container, levelName) {

    private val levelFolder = File(container, levelName)
    private val dimensions = File(levelFolder, "dimensions/minecraft")

    private fun dimensionFolder(name: String) = File(dimensions, name)

    override fun existingNames(): Set<String> =
        (container.childDirectories() + dimensions.childDirectories()).mapTo(mutableSetOf()) { it.name }

    override fun folderOf(name: String): File? {
        val legacy = legacyFolder(name)
        val dimension = dimensionFolder(name)
        if (needsConversion(name)) return legacy
        return listOf(dimension, legacy).firstOrNull { it.isDirectory }
    }

    override fun foldersOf(name: String): List<File> =
        listOf(dimensionFolder(name), legacyFolder(name)).filter { it.isDirectory }

    override fun needsConversion(name: String): Boolean =
        legacyFolder(name).let { it.hasLevelData() || it.hasChunks() }

    /** A file that exists in both the legacy and the new folder, which makes a conversion impossible. */
    fun conflictOf(name: String): String? =
        legacyFolder(name).chunkFiles().firstOrNull { File(dimensionFolder(name), it).exists() }

    override fun prepareLoad(name: String): Boolean {
        val legacy = legacyFolder(name)
        val dimension = dimensionFolder(name)
        if (!needsConversion(name)) return true

        // Paper would move half of the files before it notices, so check up front.
        val conflict = conflictOf(name)
        if (conflict != null) {
            throw IOException(
                "World '$name' exists in both ${legacy.path} and ${dimension.path} (e.g. $conflict). " +
                    "Move the outdated folder away, then load the world again."
            )
        }
        if (legacy.hasLevelData()) return true

        for (path in legacy.chunkFiles()) {
            val target = File(dimension, path)
            target.parentFile.mkdirs()
            rename(File(legacy, path), target)
        }
        return false
    }

    override fun importableNames(): List<String> {
        val foreignDimensions = dimensions.childDirectories()
            .map { it.name }
            .filter { it !in VANILLA_DIMENSIONS }
        return (legacyImportableNames() + foreignDimensions).distinct()
    }

    override fun adopt(oldName: String, newName: String) {
        val folder = folderOf(oldName) ?: throw IOException("There is no world folder named $oldName")

        if (folder.parentFile == dimensions) {
            rename(folder, dimensionFolder(newName))
            return
        }

        // level.dat has to stay: without it Paper would not convert the folder.
        File(folder, LEGACY_UID).delete()
        rename(folder, legacyFolder(newName))
    }

    override fun exportEntries(name: String): List<ExportEntry> {
        val folder = folderOf(name) ?: return emptyList()
        if (folder.parentFile != dimensions) return folder.exportTree()

        // A dimension folder alone can't be opened. Rebuild a full world around it, with the
        // exported world as its overworld.
        val level = ExportEntry(File(levelFolder, LEVEL_DATA), LEVEL_DATA)
        val shared = SHARED_DATA
            .map { ExportEntry(File(folder, "data/minecraft/$it"), "data/minecraft/$it") }
        val dimension = folder.exportTree().map { it.copy(path = "dimensions/minecraft/overworld/${it.path}") }

        return (listOf(level) + shared).filter { it.file.isFile } + dimension
    }

    private companion object {
        val VANILLA_DIMENSIONS = setOf("overworld", "the_nether", "the_end")

        /** Paper keeps these per dimension, Vanilla reads them from the world's root data folder. */
        val SHARED_DATA = listOf(
            "game_rules.dat", "scheduled_events.dat", "wandering_trader.dat", "weather.dat", "world_gen_settings.dat"
        )
    }
}

/** Picks the layout for a Minecraft version such as `1.21.11` or `26.3`. */
fun worldLayoutFor(minecraftVersion: String, container: File, levelName: String): WorldLayout {
    val major = minecraftVersion.substringBefore('.').toIntOrNull()
        ?: throw IllegalArgumentException("Unknown Minecraft version: $minecraftVersion")

    // Mojang went from 1.21.11 straight to 26.1, which is also the release that moved the worlds.
    return if (major >= 26) DimensionWorldLayout(container, levelName) else LegacyWorldLayout(container, levelName)
}

internal fun File.childDirectories(): List<File> = listFiles { file -> file.isDirectory }?.toList().orEmpty()

internal fun File.hasLevelData(): Boolean = File(this, LEVEL_DATA).isFile || File(this, OLD_LEVEL_DATA).isFile

internal fun File.hasChunks(): Boolean = chunkFiles().isNotEmpty()

/** Relative paths of all region, entity and poi files. */
internal fun File.chunkFiles(): List<String> = CHUNK_DIRECTORIES.flatMap { directory ->
    File(this, directory).listFiles { file -> file.isFile }?.map { "$directory/${it.name}" }.orEmpty()
}

private fun File.exportTree(): List<ExportEntry> = walkTopDown()
    .filter { it.isFile }
    .map { ExportEntry(it, it.relativeTo(this).invariantSeparatorsPath) }
    // session.lock is locked by the server, meta.json gets written fresh for every export
    .filter { it.path != "session.lock" && it.path != "meta.json" && it.path != ".isWorldFolder" }
    .toList()
