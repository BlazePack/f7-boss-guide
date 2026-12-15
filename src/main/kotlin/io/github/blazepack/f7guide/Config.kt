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
    var debugHud: Boolean = false

    /** Show the per-class guide (HUD panel, target box, labels). */
    var guide: Boolean = true

    /**
     * What ends a "stand here" (HOLD) step, e.g. the healer's spot in Maxor: "LEAPS" (the second
     * Spirit Leap onto you) or "CRYSTALS" (both crystals placed for the second time).
     */
    var holdUntil: String = "LEAPS"

    /** Dim boxes on your later targets in this section. */
    var showUpcoming: Boolean = true

    /** Title + sound when your next step changes. */
    var alerts: Boolean = true

    /** Floor + class card in the corner while inside F7/M7. */
    var dungeonHud: Boolean = true

    /** Where the floor + class card sits (top-left corner, GUI pixels). Null = top-left of the screen. */
    var dungeonHudX: Int? = null
    var dungeonHudY: Int? = null

    /** Class the gear checker opens on, e.g. "HEALER". Null = the class you play (or Healer). */
    var favoriteClass: String? = null

    /**
     * Developer testing only: the mod author's own Hypixel development key. Hypixel's policy forbids
     * public mods asking players for keys, so players leave this empty and use the proxy (apiUrl).
     */
    var apiKey: String? = null

    /**
     * Where profile requests go. Default: the mod's own proxy (needs no key). With apiKey set and
     * this left at a Hypixel or default value, requests go straight to api.hypixel.net instead.
     */
    var apiUrl: String = PROXY_URL

    /** Gear checker lines you tick by hand ("HEALER:beacon" -> steps ticked). */
    var gearTicks: MutableMap<String, Int> = mutableMapOf()

    companion object {
        const val PROXY_URL = "https://m7guide.dev/"
        const val HYPIXEL_URL = "https://api.hypixel.net/v2/"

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
