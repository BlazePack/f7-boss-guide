package io.github.blazepack.f7guide

import com.google.gson.GsonBuilder
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files

/** Settings, saved to config/f7guide.json. Edited with /f7guide commands for now; a settings screen comes later. */
class Config {
    /** Run outside Hypixel (practice servers such as single-player boss replicas). */
    var testMode: Boolean = false

    /** Record every boss run to f7guide/recordings/. */
    var recordRuns: Boolean = false

    /** Force your class, e.g. "MAGE". Null = read from the tab list. */
    var classOverride: String? = null

    /** Force the floor, e.g. "F7" or "M7". Null = read from the scoreboard. */
    var floorOverride: String? = null

    /** Show the debug readout. */
    var debugHud: Boolean = true

    companion object {
        private val gson = GsonBuilder().setPrettyPrinting().create()
        private val path = FabricLoader.getInstance().configDir.resolve("f7guide.json")

        fun load(): Config = try {
            if (Files.exists(path)) gson.fromJson(Files.readString(path), Config::class.java) ?: Config() else Config()
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not read {}, using defaults", path, e)
            Config()
        }
    }

    fun save() {
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, gson.toJson(this))
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not save {}", path, e)
        }
    }
}
