package io.github.blazepack.f7guide.core.gear

import com.google.gson.JsonObject

/**
 * Reads a SkyBlock profile from the Hypixel API (`/v2/skyblock/profiles?uuid=...`), the way
 * profile viewers do: every item container, pets, Catacombs level and Magical Power.
 *
 * Item containers come as base64 gzipped NBT; the mod decodes that (it needs Minecraft's NBT
 * reader) and hands each one back here as JSON: `{"i": [ {"tag": {"ExtraAttributes": {...},
 * "display": {"Name": "..."}}}, ... ]}`.
 *
 * Level tables are from NotEnoughUpdates-REPO (MIT): constants/pets.json and leveling.json.
 */
object ProfileParser {
    /** Container path in the member's `inventory` object -> where it shows in the checker. */
    val containers: List<Pair<List<String>, String>> = listOf(
        listOf("inv_contents") to "Inventory",
        listOf("inv_armor") to "Worn armor",
        listOf("equipment_contents") to "Equipment",
        listOf("wardrobe_contents") to "Wardrobe",
        listOf("bag_contents", "talisman_bag") to "Accessory Bag",
        listOf("bag_contents", "quiver") to "Quiver",
        listOf("ender_chest_contents") to "Ender Chest",
        listOf("personal_vault_contents") to "Personal Vault",
    )

    /** The profile marked selected, else the first one; then the member for [uuid] (dashes optional). */
    fun selectedMember(response: JsonObject, uuid: String): JsonObject? {
        val id = uuid.replace("-", "").lowercase()
        val profiles = response.getAsJsonArray("profiles") ?: return null
        val profile = profiles.map { it.asJsonObject }.let { list -> list.firstOrNull { it.get("selected")?.asBoolean == true } ?: list.firstOrNull() }
            ?: return null
        return profile.getAsJsonObject("members")?.getAsJsonObject(id)
    }

    fun profileName(response: JsonObject): String? = response.getAsJsonArray("profiles")
        ?.map { it.asJsonObject }?.firstOrNull { it.get("selected")?.asBoolean == true }?.str("cute_name")

    /** Base64 data of every container (source label, data). Backpacks are numbered. Missing ones are skipped. */
    fun containerData(member: JsonObject): List<Pair<String, String>> {
        val inv = member.getAsJsonObject("inventory") ?: return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        for ((path, label) in containers) {
            var o: JsonObject? = inv
            for (p in path) o = o?.getAsJsonObject(p)
            o?.str("data")?.takeIf { it.isNotEmpty() }?.let { out += label to it }
        }
        inv.getAsJsonObject("backpack_contents")?.entrySet()?.sortedBy { it.key.toIntOrNull() ?: 0 }?.forEach { (_, v) ->
            v.asJsonObject.str("data")?.takeIf { it.isNotEmpty() }?.let { out += "Backpacks" to it }
        }
        return out
    }

    /** False when the player has turned off the Inventory API in their SkyBlock settings. */
    fun inventoryApiOn(member: JsonObject): Boolean = member.getAsJsonObject("inventory")?.getAsJsonObject("inv_contents") != null

    /** Items from one decoded container. */
    fun items(decoded: JsonObject, source: String): List<ItemRecord> =
        decoded.arr("i").mapNotNull { el ->
            val tag = el.takeIf { it.isJsonObject }?.asJsonObject?.getAsJsonObject("tag") ?: return@mapNotNull null
            val extra = tag.getAsJsonObject("ExtraAttributes") ?: return@mapNotNull null
            val name = tag.getAsJsonObject("display")?.str("Name")?.let(::strip) ?: ""
            ItemParser.parse(extra, name, source)
        }

    /**
     * Wardrobe, Equipment Wardrobe and saved loadouts (SkyBlock 0.26+), from the member's `loadout`
     * section, read the way SkyCrypt's backend does:
     *
     *     loadout.armor     = {"equipped_set": 2, "1": {"HELMET": {data}, "CHESTPLATE": ..., ...}, ...}
     *     loadout.equipment = {"equipped_set": 1, "1": {"EQUIPMENT_SLOT_1": {data}, ... "_4"}, ...}
     *     loadout.loadouts  = {"1": {"name", "armor_set_id", "equipment_set_id", "pet" (uuid), "power_stone", ...}}
     *
     * The equipped sets are the ones you're wearing (inv_armor / equipment_contents). [decode]
     * turns one base64 container into JSON (see [items]).
     */
    fun loadouts(member: JsonObject, decode: (String) -> JsonObject?): LoadoutData {
        val root = member.getAsJsonObject("loadout") ?: return LoadoutData(emptyList(), emptyList())
        fun one(o: JsonObject?, key: String, label: String): ItemRecord? =
            o?.getAsJsonObject(key)?.str("data")?.takeIf { it.isNotEmpty() }?.let(decode)?.let { items(it, label).firstOrNull() }

        val armorSets = sets(root.getAsJsonObject("armor")).mapValues { (_, o) ->
            ARMOR_KEYS.mapNotNull { (key, slot) -> one(o, key, "Wardrobe")?.let { slot to it } }.toMap()
        }
        val equipSets = sets(root.getAsJsonObject("equipment")).mapValues { (_, o) ->
            EQUIP_KEYS.mapNotNull { (key, slot) -> one(o, key, "Wardrobe")?.let { slot to it } }.toMap()
        }
        val armorOn = root.getAsJsonObject("armor")?.get("equipped_set")?.asInt
        val equipOn = root.getAsJsonObject("equipment")?.get("equipped_set")?.asInt

        // What you're wearing now, by slot, for the equipped sets.
        val inv = member.getAsJsonObject("inventory")
        fun worn(key: String, slots: List<String>, reversed: Boolean): Map<String, ItemRecord> {
            val data = inv?.getAsJsonObject(key)?.str("data")?.let(decode) ?: return emptyMap()
            val list = data.arr("i").map { el ->
                el.takeIf { it.isJsonObject }?.asJsonObject?.getAsJsonObject("tag")?.let { tag ->
                    tag.getAsJsonObject("ExtraAttributes")?.let { ItemParser.parse(it, tag.getAsJsonObject("display")?.str("Name")?.let(::strip) ?: "", "Worn") }
                }
            }.let { if (reversed) it.reversed() else it }
            return slots.zip(list).mapNotNull { (slot, item) -> item?.let { slot to it } }.toMap()
        }
        val wornArmor = worn("inv_armor", ARMOR_KEYS.map { it.second }, reversed = true) // boots first in the API
        val wornEquip = worn("equipment_contents", EQUIP_KEYS.map { it.second }, reversed = false)

        val petNames = member.getAsJsonObject("pets_data")?.arr("pets")?.mapNotNull { el ->
            val p = el.asJsonObject
            val uuid = p.str("uuid") ?: return@mapNotNull null
            val type = p.str("type") ?: return@mapNotNull null
            uuid to "[Lvl ${petLevel(type, p.str("tier") ?: "COMMON", p.get("exp")?.asDouble ?: 0.0)}] ${pretty(type)}"
        }?.toMap() ?: emptyMap()

        val saved = root.getAsJsonObject("loadouts")?.entrySet()
            ?.sortedBy { it.key.toIntOrNull() ?: 0 }
            ?.mapNotNull { (key, v) ->
                val o = v.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val armorId = o.get("armor_set_id")?.asInt
                val equipId = o.get("equipment_set_id")?.asInt
                val slots = linkedMapOf<String, String>()
                val armor = if (armorId != null && armorId == armorOn) wornArmor else armorId?.let { armorSets[it] }
                val equip = if (equipId != null && equipId == equipOn) wornEquip else equipId?.let { equipSets[it] }
                armor?.forEach { (slot, item) -> slots[slot] = item.name }
                equip?.forEach { (slot, item) -> slots[slot] = item.name }
                o.str("pet")?.let { petNames[it] }?.let { slots["Pet"] = it }
                o.str("power_stone")?.takeIf { it.isNotBlank() }?.let { slots["Power Stone"] = pretty(it) }
                val name = o.str("name")?.takeIf { it.isNotBlank() } ?: "Loadout $key"
                if (slots.isEmpty()) null else PlayerLoadout(name, slots)
            } ?: emptyList()

        val items = armorSets.values.flatMap { it.values } + equipSets.values.flatMap { it.values }
        return LoadoutData(items, saved)
    }

    class LoadoutData(val items: List<ItemRecord>, val loadouts: List<PlayerLoadout>)

    private val ARMOR_KEYS = listOf("HELMET" to "Helmet", "CHESTPLATE" to "Chestplate", "LEGGINGS" to "Leggings", "BOOTS" to "Boots")
    private val EQUIP_KEYS = listOf(
        "EQUIPMENT_SLOT_1" to "Necklace", "EQUIPMENT_SLOT_2" to "Cloak",
        "EQUIPMENT_SLOT_3" to "Belt", "EQUIPMENT_SLOT_4" to "Gloves/Bracelet",
    )

    /** Numbered sets of a `loadout.armor` / `loadout.equipment` object (skips "equipped_set"). */
    private fun sets(o: JsonObject?): Map<Int, JsonObject> =
        o?.entrySet()?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { id -> v.takeIf { it.isJsonObject }?.asJsonObject?.let { id to it } } }?.toMap()
            ?: emptyMap()

    private fun pretty(id: String) = id.split('_').joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

    fun pets(member: JsonObject): List<ItemRecord> =
        member.getAsJsonObject("pets_data")?.arr("pets")?.mapNotNull { el ->
            val p = el.asJsonObject
            val type = p.str("type") ?: return@mapNotNull null
            val tier = p.str("tier") ?: "COMMON"
            val exp = p.get("exp")?.asDouble ?: 0.0
            val level = petLevel(type, tier, exp)
            val name = "[Lvl $level] " + pretty(type)
            ItemRecord(id = "PET", name = name, pet = PetRecord(type, level, tier, p.str("heldItem")), source = "Pets")
        } ?: emptyList()

    fun catacombsLevel(member: JsonObject): Int? {
        val xp = member.getAsJsonObject("dungeons")?.getAsJsonObject("dungeon_types")?.getAsJsonObject("catacombs")
            ?.get("experience")?.asDouble ?: return null
        return catacombsLevel(xp)
    }

    fun catacombsLevel(xp: Double): Int {
        var total = 0.0
        var level = 0
        for (need in CATA_XP) {
            total += need
            if (xp < total) return level
            level++
        }
        // Past 50, every level is another 200M.
        return level + ((xp - total) / 200_000_000.0).toInt()
    }

    fun magicalPower(member: JsonObject): Int? =
        member.getAsJsonObject("accessory_bag_storage")?.get("highest_magical_power")?.asInt

    fun petLevel(type: String, tier: String, exp: Double): Int {
        val offset = RARITY_OFFSET[tier.uppercase()] ?: 0
        val maxLevel = if (type == "GOLDEN_DRAGON") 200 else 100
        var level = 1
        var total = 0.0
        var i = offset
        while (level < maxLevel) {
            val need = if (i < PET_XP.size) PET_XP[i] else PET_XP.last() // Golden Dragon: 1,886,700 per level past 100
            if (exp < total + need) break
            total += need
            level++
            i++
        }
        return level
    }

    private fun strip(s: String) = s.replace(Regex("§."), "")

    private val RARITY_OFFSET = mapOf(
        "COMMON" to 0, "UNCOMMON" to 6, "RARE" to 11, "EPIC" to 16, "LEGENDARY" to 20, "MYTHIC" to 20,
    )

    private val PET_XP = intArrayOf(
        100, 110, 120, 130, 145, 160, 175, 190, 210, 230, 250, 275, 300, 330, 360, 400, 440, 490, 540, 600, 660, 730, 800, 880,
        960, 1050, 1150, 1260, 1380, 1510, 1650, 1800, 1960, 2130, 2310, 2500, 2700, 2920, 3160, 3420, 3700, 4000, 4350, 4750,
        5200, 5700, 6300, 7000, 7800, 8700, 9700, 10800, 12000, 13300, 14700, 16200, 17800, 19500, 21300, 23200, 25200, 27400,
        29800, 32400, 35200, 38200, 41400, 44800, 48400, 52200, 56200, 60400, 64800, 69400, 74200, 79200, 84700, 90700, 97200,
        104200, 111700, 119700, 128200, 137200, 146700, 156700, 167700, 179700, 192700, 206700, 221700, 237700, 254700, 272700,
        291700, 311700, 333700, 357700, 383700, 411700, 441700, 476700, 516700, 561700, 611700, 666700, 726700, 791700, 861700,
        936700, 1016700, 1101700, 1191700, 1286700, 1386700, 1496700, 1616700, 1746700, 1886700,
    )

    private val CATA_XP = longArrayOf(
        50, 75, 110, 160, 230, 330, 470, 670, 950, 1340, 1890, 2665, 3760, 5260, 7380, 10300, 14400, 20000, 27600, 38000, 52500,
        71500, 97000, 132000, 180000, 243000, 328000, 445000, 600000, 800000, 1065000, 1410000, 1900000, 2500000, 3300000,
        4300000, 5600000, 7200000, 9200000, 12000000, 15000000, 19000000, 24000000, 30000000, 38000000, 48000000, 60000000,
        75000000, 93000000, 116250000,
    )
}
