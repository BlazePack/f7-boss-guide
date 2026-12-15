package io.github.blazepack.f7guide.core.gear

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Reader

/** Reads gear sheets (assets/f7guide/gear/<class>.json). The format is described in the README. */
object SheetLoader {
    fun load(reader: Reader): GearSheet {
        val o = JsonParser.parseReader(reader).asJsonObject
        return GearSheet(
            clazz = o.str("class")!!.uppercase(),
            title = o.str("title") ?: o.str("class")!!,
            ready = o.get("ready")?.asBoolean ?: true,
            intro = o.strings("intro"),
            sections = o.arr("sections").map { s ->
                val so = s.asJsonObject
                GearSection(
                    id = so.str("id")!!,
                    title = so.str("title")!!,
                    entries = so.arr("entries").map { entry(it.asJsonObject) },
                    notes = so.strings("notes"),
                )
            },
            loadouts = o.arr("loadouts").map { l ->
                val lo = l.asJsonObject
                Loadout(lo.str("name")!!, lo.arr("entries").map { entry(it.asJsonObject) })
            },
            loadoutNotes = o.strings("loadoutNotes"),
            petRules = o.arr("petRules").map { r ->
                val ro = r.asJsonObject
                PetRule(ro.str("title")!!, ro.str("when") ?: "", ro.str("equip")!!, ro.str("heldItem"), ro.strings("except"))
            },
            petRuleNotes = o.strings("petRuleNotes"),
        )
    }

    private fun entry(o: JsonObject): GearEntry {
        val label = o.str("label")!!
        return GearEntry(
            id = o.str("id") ?: label.lowercase().replace(Regex("[^a-z0-9]+"), "_"),
            kind = EntryKind.valueOf((o.str("kind") ?: "item").uppercase()),
            label = label,
            ids = o.strings("ids") + listOfNotNull(o.str("itemId")),
            idSuffix = o.str("idSuffix"),
            pet = o.str("pet"),
            stat = o.str("stat")?.uppercase(),
            tier = Tier.parse(o.str("tier")),
            checks = o.arr("checks").map { check(it.asJsonObject) },
            steps = o.arr("steps").map { step(it.asJsonObject) },
            note = o.str("note"),
            optional = o.get("optional")?.asBoolean ?: false,
            icon = o.str("icon"),
            slot = o.str("slot"),
        )
    }

    private fun check(o: JsonObject): GearCheck {
        val type = CheckType.valueOf(o.str("type")!!.uppercase())
        val values = o.strings("values") + listOfNotNull(o.str("value"))
        return GearCheck(
            type = type,
            label = o.str("label") ?: values.firstOrNull()?.let(::prettyId) ?: type.name.lowercase(),
            values = values,
            steps = o.arr("steps").map { step(it.asJsonObject) },
            tier = Tier.parse(o.str("tier")),
            note = o.str("note"),
        )
    }

    private fun step(o: JsonObject): Step {
        val min = o.get("min")?.let { if (it.asJsonPrimitive.isNumber) it.asInt else GemQuality.rank(it.asString) } ?: 0
        return Step(min = min, tier = Tier.parse(o.str("tier")), label = o.str("label"), ids = o.strings("ids"))
    }

    /** "ultimate_soul_eater" -> "Soul Eater". */
    fun prettyId(id: String): String =
        id.removePrefix("ultimate_").split('_').joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
}

object GemQuality {
    private val order = listOf("ROUGH", "FLAWED", "FINE", "FLAWLESS", "PERFECT")

    /** 0 = empty slot, 1 = rough ... 5 = perfect. */
    fun rank(quality: String): Int = order.indexOf(quality.uppercase()) + 1

    fun name(rank: Int): String = order.getOrNull(rank - 1)?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Empty"
}

/**
 * Turns an item's SkyBlock custom data (converted from NBT to JSON) into an [ItemRecord].
 * Field names follow Hypixel's ExtraAttributes, as read by Odin and Skyblocker.
 */
object ItemParser {
    private val levelInName = Regex("""\[Lvl (\d+)]""")
    private val trackedInts = listOf("item_tier", "baseStatBoostPercentage", "stats_book", "rarity_upgrades", "hot_potato_count")

    fun parse(data: JsonObject, displayName: String, source: String = ""): ItemRecord? {
        val id = data.str("id")?.takeIf { it.isNotBlank() } ?: return null

        val enchants = data.getAsJsonObject("enchantments")?.entrySet()
            ?.mapNotNull { (k, v) -> v.intOrNull()?.let { k.lowercase() to it } }?.toMap() ?: emptyMap()

        val ints = trackedInts.mapNotNull { k -> data.get(k)?.intOrNull()?.let { k to it } }.toMap()

        val stars = maxOf(data.get("upgrade_level")?.intOrNull() ?: 0, data.get("dungeon_item_level")?.intOrNull() ?: 0)

        return ItemRecord(
            id = id,
            name = displayName,
            stars = stars,
            enchants = enchants,
            gems = data.getAsJsonObject("gems")?.let(::gems) ?: emptyMap(),
            reforge = data.str("modifier"),
            ints = ints,
            pet = if (id == "PET") pet(data, displayName) else null,
            source = source,
        )
    }

    /**
     * Gems come as `"JASPER_0": "PERFECT"`, `"JASPER_0": {"quality": "PERFECT"}`, or for universal
     * slots `"COMBAT_0": "FINE", "COMBAT_0_gem": "JASPER"`. `unlocked_slots` lists empty slots too.
     */
    private fun gems(o: JsonObject): Map<String, Gem> {
        val out = mutableMapOf<String, Gem>()
        fun typeOf(slot: String): String = o.str("${slot}_gem") ?: slot.substringBeforeLast('_')
        o.getAsJsonArray("unlocked_slots")?.forEach { el ->
            val slot = el.asString
            out[slot] = Gem(typeOf(slot), "")
        }
        for ((key, value) in o.entrySet()) {
            if (key == "unlocked_slots" || key.endsWith("_gem")) continue
            val quality = when {
                value.isJsonPrimitive -> value.asString
                value.isJsonObject -> value.asJsonObject.str("quality") ?: continue
                else -> continue
            }
            out[key] = Gem(typeOf(key), quality.uppercase())
        }
        return out
    }

    private fun pet(data: JsonObject, displayName: String): PetRecord? {
        val info = data.get("petInfo")?.let {
            runCatching { if (it.isJsonObject) it.asJsonObject else JsonParser.parseString(it.asString).asJsonObject }.getOrNull()
        } ?: return null
        val type = info.str("type") ?: return null
        val level = levelInName.find(displayName)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        return PetRecord(type, level, info.str("tier") ?: "", info.str("heldItem"))
    }

    private fun JsonElement.intOrNull(): Int? =
        runCatching { if (isJsonPrimitive && asJsonPrimitive.isNumber) asNumber.toInt() else asString.toIntOrNull() }.getOrNull()
}

internal fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
internal fun JsonObject.arr(key: String): JsonArray = getAsJsonArray(key) ?: JsonArray()
internal fun JsonObject.strings(key: String): List<String> = when (val e = get(key)) {
    null -> emptyList()
    is JsonArray -> e.map { it.asString }
    else -> listOf(e.asString)
}
