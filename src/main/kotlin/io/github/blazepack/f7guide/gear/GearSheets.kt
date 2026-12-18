package io.github.blazepack.f7guide.gear

import io.github.blazepack.f7guide.F7GuideMod
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.gear.GearSheet
import io.github.blazepack.f7guide.core.gear.SheetLoader
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files

/**
 * One gear sheet per class, from assets/f7guide/gear/<class>.json. A file with the same name in
 * config/f7guide/gear/ replaces the bundled one, so a list can be edited without rebuilding.
 */
object GearSheets {
    val classes = listOf(DungeonClass.HEALER, DungeonClass.MAGE, DungeonClass.BERSERK, DungeonClass.ARCHER, DungeonClass.TANK)

    private val overrideDir = FabricLoader.getInstance().configDir.resolve("f7guide/gear")
    private var sheets: Map<DungeonClass, GearSheet> = emptyMap()

    fun reload(): Int {
        sheets = classes.mapNotNull { clazz -> load(clazz)?.let { clazz to it } }.toMap()
        return sheets.size
    }

    operator fun get(clazz: DungeonClass): GearSheet? = sheets[clazz]

    private fun load(clazz: DungeonClass): GearSheet? {
        val name = clazz.name.lowercase() + ".json"
        try {
            val override = overrideDir.resolve(name)
            if (Files.exists(override)) return Files.newBufferedReader(override).use(SheetLoader::load)
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not read {}/{}, using the bundled list", overrideDir, name, e)
        }
        val stream = GearSheets::class.java.getResourceAsStream("/assets/f7guide/gear/$name") ?: return null
        return try {
            stream.reader().use(SheetLoader::load)
        } catch (e: Exception) {
            F7GuideMod.logger.error("Bundled gear list {} is broken", name, e)
            null
        }
    }
}
