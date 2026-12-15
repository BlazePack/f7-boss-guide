package io.github.blazepack.f7guide.gear

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.mojang.serialization.JsonOps
import io.github.blazepack.f7guide.F7GuideMod
import io.github.blazepack.f7guide.WorldReader
import io.github.blazepack.f7guide.core.gear.ItemParser
import io.github.blazepack.f7guide.core.gear.ItemRecord
import io.github.blazepack.f7guide.core.gear.LoadoutParser
import io.github.blazepack.f7guide.core.gear.PlayerLoadout
import io.github.blazepack.f7guide.core.gear.PlayerGear
import io.github.blazepack.f7guide.core.gear.Stats
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.NbtOps
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import java.nio.file.Files

/**
 * Remembers the SkyBlock items the player has shown the client: their inventory and armor all the
 * time, and the contents of storage menus (wardrobe, pets, accessory bag, ender chest, backpacks...)
 * whenever the player opens one. Read-only: it never clicks, opens menus or sends anything.
 *
 * Kept in config/f7guide-items.json so the checker still knows your pets after a restart.
 */
object ItemScanner {
    /** Storage menus worth remembering, by window title. Anything else (shops, the auction house) is ignored. */
    enum class Source(val label: String, val hint: String, val title: Regex?) {
        INVENTORY("Inventory", "always read", null),
        ARMOR("Worn armor", "always read", null),
        LOADOUTS("Loadouts", "read from the profile API, or open /loadout", Regex("""^(\(\d+/\d+\)\s*)?Loadouts""")),
        WARDROBE("Wardrobe", "read from the profile API, or open /wardrobe and /eq", Regex("""(Armor|Equipment) Sets|^Wardrobe""")),
        EQUIPMENT("Equipment", "open Your Equipment and Stats", Regex("""Your Equipment""")),
        ACCESSORIES("Accessory Bag", "open your Accessory Bag (every page)", Regex("""^Accessory Bag""")),
        PETS("Pets", "open /pets (every page)", Regex("""^(\(\d+/\d+\)\s*)?Pets""")),
        ENDER_CHEST("Ender Chest", "open your Ender Chest pages", Regex("""Ender Chest""")),
        BACKPACK("Backpacks", "open your backpacks", Regex("""Backpack""")),
        QUIVER("Quiver", "open your Quiver", Regex("""^Quiver""")),
        VAULT("Personal Vault", "open your Personal Vault", Regex("""^Personal Vault""")),
        ;

        companion object {
            fun forTitle(title: String): Source? = entries.firstOrNull { it.title?.containsMatchIn(title) == true }
            fun forLabel(label: String): Source? = entries.firstOrNull { it.label == label }
        }
    }

    /** One menu page (or the inventory) as last seen. */
    class Scan(var source: String = "", var title: String = "", var at: Long = 0, var items: List<ItemRecord> = emptyList())

    class Cache {
        var scans: MutableMap<String, Scan> = linkedMapOf()
        var stats: MutableMap<String, Int> = mutableMapOf()
        /** The player's loadouts by name, from the /loadout menu. */
        var loadouts: MutableMap<String, PlayerLoadout> = linkedMapOf()
    }

    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val path = FabricLoader.getInstance().configDir.resolve("f7guide-items.json")

    var cache = Cache()
        private set

    /** Goes up whenever what we know changes, so the screen can re-check. */
    var revision = 0
        private set

    private var dirty = false
    private var ticks = 0L

    private val magicalPower = Regex("""^\s*Magical Power:?\s*([\d,]+)""")
    private val catacombs = Regex("""Catacombs (\d+)""")

    fun load() {
        cache = try {
            if (Files.exists(path)) gson.fromJson(Files.readString(path), Cache::class.java) ?: Cache() else Cache()
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not read {}, starting a fresh item cache", path, e)
            Cache()
        }
        // Gson leaves fields null when the file lacks them.
        @Suppress("SENSELESS_COMPARISON")
        if (cache.scans == null) cache.scans = linkedMapOf()
        @Suppress("SENSELESS_COMPARISON")
        if (cache.stats == null) cache.stats = mutableMapOf()
        @Suppress("SENSELESS_COMPARISON")
        if (cache.loadouts == null) cache.loadouts = linkedMapOf()
        revision++
    }

    fun save() {
        if (!dirty) return
        dirty = false
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, gson.toJson(cache))
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not save {}", path, e)
        }
    }

    fun clear() {
        cache = Cache()
        dirty = true
        revision++
        save()
    }

    /**
     * Take in what the profile API returned (see [ProfileApi]). Menu scans of the same kinds are
     * dropped, so items you sold don't linger.
     */
    fun putApi(byLabel: Map<String, List<ItemRecord>>, stats: Map<String, Int>, loadouts: List<PlayerLoadout> = emptyList()) {
        val now = System.currentTimeMillis()
        // Replace old API data, and menu scans of the kinds the API just sent. Kinds the API
        // didn't send (e.g. Inventory API off) keep whatever the menus showed.
        val sent = byLabel.keys.mapNotNull { Source.forLabel(it)?.name }.toSet()
        cache.scans.entries.removeIf { it.key.startsWith("api:") || it.value.source in sent }
        for ((label, items) in byLabel) {
            val source = Source.forLabel(label) ?: continue
            cache.scans["api:$label"] = Scan(source.name, "Profile API", now, items)
        }
        cache.stats.putAll(stats)
        if (loadouts.isNotEmpty()) {
            cache.loadouts = loadouts.associateByTo(linkedMapOf()) { it.name }
            cache.scans["api:Loadouts"] = Scan(Source.LOADOUTS.name, "Profile API", now, emptyList())
        }
        dirty = true
        revision++
        save()
    }

    fun gear(manual: Map<String, Int>) = PlayerGear(cache.scans.values.flatMap { it.items }, cache.stats, manual, cache.loadouts.values.toList())

    /** When each kind of storage was last seen (null = never). */
    /** How many SkyBlock items we hold for this source, and whether any came from the API. */
    fun count(source: Source): Pair<Int, Boolean> {
        val scans = cache.scans.filter { it.value.source == source.name }
        return scans.values.sumOf { it.items.size } to scans.keys.any { it.startsWith("api:") }
    }

    fun lastSeen(source: Source): Long? = cache.scans.values.filter { it.source == source.name }.maxOfOrNull { it.at }

    fun onClientTick() {
        ticks++
        if (ticks % 10 != 0L) return
        val mc = F7GuideMod.mc
        val player = mc.player ?: return
        if (!F7GuideMod.active) return

        val inv = player.inventory
        put("inventory", Source.INVENTORY, "Inventory", (0 until inv.containerSize).map { inv.getItem(it) })
        put("armor", Source.ARMOR, "Armor", listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET).map { player.getItemBySlot(it) })

        val screen = mc.gui.screen()
        if (screen is AbstractContainerScreen<*>) {
            val title = screen.title.string
            val stacks = screen.menu.slots.filter { it.container !is Inventory }.map { it.item }
            // Only your own menus: a profile viewer of someone else would show their numbers.
            if (title.startsWith("Accessory Bag") || title.startsWith("Your Equipment")) readMagicalPower(stacks.flatMap { lore(it) })
            val source = Source.forTitle(title)
            if (source == Source.LOADOUTS) readLoadouts(screen.menu.slots.filter { it.container !is Inventory }.map { it.item })
            // Menus fill in a few ticks after they open; wait until something with a SkyBlock id shows up.
            if (source != null) put("menu:$title", source, title, stacks, onlyIfAny = true)
        }

        if (ticks % 40 == 0L) readTab(WorldReader.tabLines())
        if (ticks % 200 == 0L) save()
    }

    private fun put(key: String, source: Source, title: String, stacks: List<ItemStack>, onlyIfAny: Boolean = false) {
        val records = stacks.mapNotNull { record(it, source) }
        if (onlyIfAny && records.isEmpty()) return
        val old = cache.scans[key]
        if (old != null && old.items == records) return
        cache.scans[key] = Scan(source.name, title, System.currentTimeMillis(), records)
        dirty = true
        revision++
    }

    private fun record(stack: ItemStack, source: Source): ItemRecord? {
        if (stack.isEmpty) return null
        val tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
        if (tag.isEmpty) return null
        val json = NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, tag) as? JsonObject ?: return null
        return ItemParser.parse(json, strip(stack.hoverName.string), source.label)
    }

    private fun lore(stack: ItemStack): List<String> =
        if (stack.isEmpty) emptyList() else stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).styledLines().map { strip(it.string) }

    private fun readLoadouts(stacks: List<ItemStack>) {
        for (stack in stacks) {
            if (stack.isEmpty) continue
            val l = LoadoutParser.parse(strip(stack.hoverName.string), lore(stack)) ?: continue
            if (cache.loadouts[l.name] == l) continue
            cache.loadouts[l.name] = l
            dirty = true
            revision++
        }
    }

    private fun readMagicalPower(lines: List<String>) {
        for (line in lines) {
            magicalPower.find(line)?.let { setStat(Stats.MAGICAL_POWER, it.groupValues[1].replace(",", "").toIntOrNull()) }
        }
    }

    /** The tab list's Dungeons widget shows "Catacombs 42: ..." for you only. */
    private fun readTab(lines: List<String>) {
        for (line in lines) {
            catacombs.find(strip(line))?.let { setStat(Stats.CATACOMBS, it.groupValues[1].toIntOrNull()) }
        }
        readMagicalPower(lines.map(::strip))
    }

    private fun setStat(key: String, value: Int?) {
        if (value == null || cache.stats[key] == value) return
        cache.stats[key] = value
        dirty = true
        revision++
    }

    private fun strip(s: String): String = ChatFormatting.stripFormatting(s) ?: s
}
