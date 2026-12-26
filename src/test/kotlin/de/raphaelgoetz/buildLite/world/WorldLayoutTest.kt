package de.raphaelgoetz.buildLite.world

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class WorldLayoutTest {

    @TempDir
    lateinit var container: File

    private val legacy by lazy { LegacyWorldLayout(container, "world") }
    private val modern by lazy { DimensionWorldLayout(container, "world") }

    private fun file(path: String, content: String = path) = File(container, path).apply {
        parentFile.mkdirs()
        writeText(content)
    }

    @Test
    fun `picks the layout by server version`() {
        for (version in listOf("1.21.9", "1.21.11")) {
            assertTrue(worldLayoutFor(version, container, "world") is LegacyWorldLayout, version)
        }
        for (version in listOf("26.1", "26.1.2", "26.3", "26.4.1", "27.1")) {
            assertTrue(worldLayoutFor(version, container, "world") is DimensionWorldLayout, version)
        }
    }

    @Test
    fun `finds worlds in the old and the new location`() {
        file("a/level.dat")
        file("world/dimensions/minecraft/b/region/r.0.0.mca")

        assertEquals(File(container, "a"), modern.folderOf("a"))
        assertEquals(File(container, "world/dimensions/minecraft/b"), modern.folderOf("b"))
        assertNull(modern.folderOf("c"))
        assertTrue(modern.existingNames().containsAll(setOf("a", "b")))
        assertTrue(modern.needsConversion("a"))
        assertFalse(modern.needsConversion("b"))
        assertNull(legacy.folderOf("b"))
    }

    @Test
    fun `respects the configured main world`() {
        file("lobby/dimensions/minecraft/a/region/r.0.0.mca")

        assertEquals(File(container, "lobby/dimensions/minecraft/a"), DimensionWorldLayout(container, "lobby").folderOf("a"))
    }

    @Test
    fun `leaves worlds with level data to Paper`() {
        file("a/level.dat")
        file("a/region/r.0.0.mca")

        assertTrue(modern.prepareLoad("a"))

        assertTrue(File(container, "a/region/r.0.0.mca").isFile)
    }

    @Test
    fun `moves chunks itself if there is no level data`() {
        file("a/region/r.0.0.mca", "chunks")
        file("a/entities/r.0.0.mca")

        assertFalse(modern.prepareLoad("a"))

        assertEquals("chunks", File(container, "world/dimensions/minecraft/a/region/r.0.0.mca").readText())
        assertTrue(File(container, "world/dimensions/minecraft/a/entities/r.0.0.mca").isFile)
        assertFalse(modern.needsConversion("a"))
    }

    @Test
    fun `refuses to merge two versions of a world`() {
        file("a/level.dat")
        file("a/region/r.0.0.mca", "old")
        file("world/dimensions/minecraft/a/region/r.0.0.mca", "new")

        assertThrows(IOException::class.java) { modern.prepareLoad("a") }
        assertEquals("old", File(container, "a/region/r.0.0.mca").readText())
        assertEquals("new", File(container, "world/dimensions/minecraft/a/region/r.0.0.mca").readText())
    }

    @Test
    fun `continues an interrupted conversion`() {
        file("a/level.dat")
        file("a/region/r.1.0.mca")
        file("world/dimensions/minecraft/a/region/r.0.0.mca")

        modern.prepareLoad("a")

        assertTrue(modern.needsConversion("a"))
        assertEquals(2, modern.foldersOf("a").size)
    }

    @Test
    fun `adopting keeps level data only where Paper needs it`() {
        for (name in listOf("old", "older")) {
            file("$name/level.dat")
            file("$name/uid.dat")
            file("$name/region/r.0.0.mca")
        }

        modern.adopt("old", "a")
        legacy.adopt("older", "b")

        assertTrue(File(container, "a/level.dat").isFile)
        assertFalse(File(container, "a/uid.dat").exists())
        assertFalse(File(container, "b/level.dat").exists())
        assertTrue(File(container, "b/region/r.0.0.mca").isFile)
    }

    @Test
    fun `offers foreign worlds but never the main world`() {
        for (name in listOf("world", "world_nether", "world_the_end", "city")) file("$name/level.dat")
        file("plugins/config.yml")
        for (name in listOf("overworld", "the_nether", "the_end", "town")) {
            file("world/dimensions/minecraft/$name/region/r.0.0.mca")
        }

        assertEquals(listOf("city"), legacy.importableNames())
        assertEquals(listOf("city", "town"), modern.importableNames())
    }

    @Test
    fun `adopts a foreign dimension in place`() {
        file("world/dimensions/minecraft/town/region/r.0.0.mca")

        modern.adopt("town", "a")

        assertTrue(File(container, "world/dimensions/minecraft/a/region/r.0.0.mca").isFile)
        assertNull(modern.folderOf("town"))
    }

    @Test
    fun `exports a dimension as a complete world`() {
        file("world/level.dat")
        file("world/dimensions/minecraft/a/region/r.0.0.mca")
        file("world/dimensions/minecraft/a/data/minecraft/game_rules.dat")

        assertEquals(
            setOf(
                "level.dat",
                "data/minecraft/game_rules.dat",
                "dimensions/minecraft/overworld/region/r.0.0.mca",
                "dimensions/minecraft/overworld/data/minecraft/game_rules.dat",
            ),
            modern.exportEntries("a").map { it.path }.toSet()
        )
    }

    @Test
    fun `exports a legacy world as it is`() {
        for (name in listOf("level.dat", "session.lock", "meta.json", "region/r.0.0.mca")) file("a/$name")

        val expected = setOf("level.dat", "region/r.0.0.mca")
        assertEquals(expected, legacy.exportEntries("a").map { it.path }.toSet())
        assertEquals(expected, modern.exportEntries("a").map { it.path }.toSet())
    }
}
