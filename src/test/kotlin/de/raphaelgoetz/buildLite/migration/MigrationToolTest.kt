package de.raphaelgoetz.buildLite.migration

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.sql.DriverManager
import java.util.UUID

class MigrationToolTest {

    @TempDir
    lateinit var temp: File

    private val server by lazy { File(temp, "server") }
    private val uuid = UUID.randomUUID()

    private fun file(path: String, content: String = path) = File(server, path).apply {
        parentFile.mkdirs()
        writeText(content)
    }

    private fun run(vararg args: String): Pair<Int, String> {
        val output = ByteArrayOutputStream()
        val code = runMigrationTool(args.toList() + listOf("--server", server.path), PrintStream(output))
        return code to output.toString()
    }

    @BeforeEach
    fun createServer() {
        file("server.properties", "level-name=lobby\n")
        file("plugins/build-lite/config.yml", "sql:\n  driver: \"org.sqlite.JDBC\"\n  url: \"jdbc:sqlite:data.db\" # comment\n")
        file("lobby/level.dat")
        file("$uuid/level.dat")
        file("$uuid/region/r.0.0.mca")

        DriverManager.getConnection("jdbc:sqlite:${File(server, "data.db").path}").use { connection ->
            connection.createStatement().use { it.execute("""CREATE TABLE worlds (uuid BINARY(16), name TEXT, "group" TEXT)""") }
            connection.prepareStatement("INSERT INTO worlds VALUES (?, 'city', 'maps')").use {
                it.setBytes(1, ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits).array())
                it.execute()
            }
        }
    }

    /** What Paper does when it loads the world. */
    private fun convert() {
        val target = File(server, "lobby/dimensions/minecraft/$uuid/region")
        target.mkdirs()
        File(server, "$uuid/region/r.0.0.mca").renameTo(File(target, "r.0.0.mca"))
        File(server, "$uuid").deleteRecursively()
    }

    @Test
    fun `reports pending worlds without complaining`() {
        val (code, output) = run("check")

        assertEquals(0, code, output)
        assertTrue("maps/city ($uuid): needs conversion" in output, output)
    }

    @Test
    fun `reports conflicts`() {
        file("lobby/dimensions/minecraft/$uuid/region/r.0.0.mca")

        val (code, output) = run("check")

        assertEquals(1, code)
        assertTrue("CONFLICT" in output, output)
    }

    @Test
    fun `backs up worlds, database and config`() {
        val (code, output) = run("backup")
        assertEquals(0, code, output)

        val backup = temp.listFiles()!!.single { it.name.startsWith("build-lite-backup-") }
        for (path in listOf("lobby/level.dat", "$uuid/region/r.0.0.mca", "data.db", "plugins/build-lite/config.yml")) {
            assertTrue(File(backup, path).isFile, path)
        }
    }

    @Test
    fun `refuses to back up a running server`() {
        val lock = file("lobby/session.lock")

        RandomAccessFile(lock, "rw").use { held ->
            held.channel.lock()
            assertEquals(2, run("backup").first)
        }
        assertEquals(0, run("backup").first)
    }

    @Test
    fun `verifies the conversion against the backup`() {
        run("backup")
        val backup = temp.listFiles()!!.single { it.name.startsWith("build-lite-backup-") }.path

        assertEquals(1, run("verify", "--backup", backup).first)
        convert()
        assertEquals(0, run("verify", "--backup", backup).first)

        File(server, "lobby/dimensions/minecraft/$uuid/region/r.0.0.mca").delete()
        val (code, output) = run("verify", "--backup", backup)
        assertEquals(1, code)
        assertTrue("maps/city lost 1 of 1 files" in output, output)
    }

    @Test
    fun `does not create a missing database`() {
        val database = File(server, "data.db").apply { delete() }

        assertEquals(2, run("check").first)
        assertFalse(database.exists())
    }

    @Test
    fun `explains itself on wrong usage`() {
        assertEquals(2, runMigrationTool(emptyList(), PrintStream(ByteArrayOutputStream())))
        assertEquals(2, run("check", "--nope", "x").first)
    }
}
