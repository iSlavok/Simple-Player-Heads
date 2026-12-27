package online.slavok.heads.config

import net.peanuuutz.tomlkt.Toml
import org.slf4j.LoggerFactory
import java.io.File

/**
 * Loads and persists the mod config. A missing file is created with the defaults, a readable one
 * is rewritten so that options added by an update appear in it. A file that cannot be read or
 * parsed is never overwritten: the defaults are used in memory until the next start.
 */
class ConfigManager(private val configFile: File) {
    var config: Config = Config()
        private set

    private var unreadable = false

    init {
        load()
    }

    private fun load() {
        if (configFile.exists()) {
            try {
                config = Toml.decodeFromString(Config.serializer(), configFile.readText())
            } catch (e: Exception) {
                unreadable = true
                LOGGER.error(
                    "Could not read {}. Using the default settings; the file is left as it is. " +
                        "Fix or delete it and restart.",
                    configFile.absolutePath, e,
                )
                return
            }
        }
        save()
    }

    /** Replaces the active config and persists it to disk, unless the file there could not be read. */
    fun save(newConfig: Config = config) {
        config = newConfig
        if (unreadable) {
            LOGGER.error(
                "Not saving the settings: {} could not be read and would be overwritten.",
                configFile.absolutePath,
            )
            return
        }
        try {
            configFile.parentFile?.mkdirs()
            configFile.writeText(Toml.encodeToString(Config.serializer(), config))
        } catch (e: Exception) {
            LOGGER.error("Failed to write {}", configFile.absolutePath, e)
        }
    }

    private companion object {
        val LOGGER: org.slf4j.Logger = LoggerFactory.getLogger("simple-player-heads")
    }
}
