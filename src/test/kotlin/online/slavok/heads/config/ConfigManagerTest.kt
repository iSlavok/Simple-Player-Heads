package online.slavok.heads.config

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ConfigManagerTest {
    @TempDir
    lateinit var folder: File

    private val file get() = File(folder, "simple-player-heads.toml")

    @Test
    fun `a missing file is created with the defaults`() {
        assertEquals(Config(), ConfigManager(file).config)
        assertTrue(file.readText().contains("playerKillLooting"))
    }

    @Test
    fun `a readable file keeps its values and gains new options`() {
        file.writeText("selfKill = false\n")

        val manager = ConfigManager(file)

        assertEquals(Config(selfKill = false), manager.config)
        val written = file.readText()
        assertTrue(written.contains("selfKill = false"), written)
        assertTrue(written.contains("otherDeaths = true"), written)
        assertTrue(written.contains("looting3 = 1.0"), written)
    }

    private fun assertLeftAlone(content: ByteArray) {
        file.writeBytes(content)

        val manager = ConfigManager(file)

        assertEquals(Config(), manager.config)
        assertArrayEquals(content, file.readBytes())
        // The config screen saves through the same manager.
        manager.save(Config(playerKill = false))
        assertEquals(Config(playerKill = false), manager.config)
        assertArrayEquals(content, file.readBytes())
    }

    @Test
    fun `a file with a syntax error is left alone`() =
        assertLeftAlone("selfKill = false\n[playerKillLooting\n".toByteArray())

    @Test
    fun `a value of the wrong type is left alone`() =
        assertLeftAlone("selfKill = \"nope\"\n".toByteArray())

    @Test
    fun `an unknown option is left alone`() =
        assertLeftAlone("selfKil = false\n".toByteArray())

    @Test
    fun `an unreadable path is not replaced`() {
        assertTrue(file.mkdir())

        val manager = ConfigManager(file)
        manager.save()

        assertEquals(Config(), manager.config)
        assertTrue(file.isDirectory)
    }
}
