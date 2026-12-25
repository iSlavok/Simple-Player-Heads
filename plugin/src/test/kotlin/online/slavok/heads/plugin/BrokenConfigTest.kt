package online.slavok.heads.plugin

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.io.File

class BrokenConfigTest {
    @BeforeEach fun setUp() { MockBukkit.mock() }
    @AfterEach fun tearDown() { MockBukkit.unmock() }

    @Test
    fun `a config that cannot be parsed is left alone`() {
        val plugin = MockBukkit.load(SimplePlayerHeadsPlugin::class.java)
        val file = File(plugin.dataFolder, "config.yml")
        val broken = "selfKill: [false\n".toByteArray()
        file.writeBytes(broken)

        plugin.reloadConfig()
        plugin.server.pluginManager.disablePlugin(plugin)
        plugin.server.pluginManager.enablePlugin(plugin)

        assertTrue(plugin.isEnabled)
        assertArrayEquals(broken, file.readBytes())
    }
}
