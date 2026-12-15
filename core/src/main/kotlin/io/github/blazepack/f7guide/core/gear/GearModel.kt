package io.github.blazepack.f7guide.core.gear

/**
 * The gear checker's data: what each class needs for M7 (one JSON sheet per class, written by the
 * guide's author) and what the player has (records read from items they have shown the client).
 * No Minecraft types here, so it can be tested without the game.
 */

/** Progression tiers from the gear lists, cheapest first. */
enum class Tier(val label: String, val dot: String, val color: Int) {
    STARTER("Starter requirement", "🟢", 0xFF55FF55.toInt()),
    MAJOR("Major upgrade", "🟡", 0xFFFFFF55.toInt()),
    MINOR("Minor upgrade", "🟠", 0xFFFFAA00.toInt()),
    MAX("Max tangible damage", "🔴", 0xFFFF5555.toInt()),
    EXORBITANT("Exorbitant upgrade", "⚫", 0xFF8A8A9A.toInt());

    companion object {
        fun parse(s: String?): Tier? = s?.let { v -> entries.firstOrNull { it.name.equals(v, ignoreCase = true) } }
    }
}

/** One class's sheet. */
data class GearSheet(
    val clazz: String,
    val title: String,
    /** False while the author has not written this class's list yet. */
    val ready: Boolean,
    val intro: List<String>,
    val sections: List<GearSection>,
    val loadouts: List<Loadout>,
    val loadoutNotes: List<String>,
    val petRules: List<PetRule>,
    val petRuleNotes: List<String>,
)

data class GearSection(val id: String, val title: String, val entries: List<GearEntry>, val notes: List<String>)

enum class EntryKind { ITEM, PET, STAT, MANUAL, LADDER, INFO }

/**
 * One line of a list: an item, a pet, a stat threshold, something the player ticks by hand, or a
 * ladder of items where a higher one replaces a lower one (Master Skull tiers).
 */
data class GearEntry(
    val id: String,
    val kind: EntryKind,
    val label: String,
    /** Accepted SkyBlock item ids (any one of them). */
    val ids: List<String> = emptyList(),
    /** Accept any item whose id ends with this, e.g. "_ROD" for "any fishing rod". */
    val idSuffix: String? = null,
    /** Pet type for PET entries, as in petInfo ("BLACK_CAT"). */
    val pet: String? = null,
    /** Stat for STAT entries. */
    val stat: String? = null,
    /** The entry's own tier, when the list gives one. */
    val tier: Tier? = null,
    val checks: List<GearCheck> = emptyList(),
    /** Thresholds (STAT), levels to tick through (MANUAL) or items (LADDER). */
    val steps: List<Step> = emptyList(),
    val note: String? = null,
    val optional: Boolean = false,
    /** Vanilla item used as the icon, e.g. "bow". */
    val icon: String? = null,
    /** Loadout slot name ("Helmet", "Pet", ...). Only in loadouts. */
    val slot: String? = null,
)

enum class CheckType { STARS, ENCHANT, NO_ENCHANT, REFORGE, GEMS, ID_PREFIX, INT_AT_LEAST, NO_FLAG, PET_LEVEL, PET_ITEM, PET_RARITY }

/** One upgrade on an item ("Power 6 🟢 | 7 🟠"). */
data class GearCheck(
    val type: CheckType,
    val label: String,
    /** Enchant ids, reforge names, custom-data key, gem type, id prefix, pet item or rarity. */
    val values: List<String> = emptyList(),
    /** Levels of this upgrade. A check with no steps is plain yes/no and uses [tier]. */
    val steps: List<Step> = emptyList(),
    val tier: Tier? = null,
    val note: String? = null,
)

data class Step(
    val min: Int = 0,
    val tier: Tier? = null,
    val label: String? = null,
    /** LADDER steps: the item ids of this rung. */
    val ids: List<String> = emptyList(),
)

data class Loadout(val name: String, val entries: List<GearEntry>)

data class PetRule(val title: String, val whenText: String, val equip: String, val heldItem: String?, val except: List<String>)

/** What we know about one item the player owns. */
data class ItemRecord(
    val id: String,
    val name: String = "",
    val stars: Int = 0,
    val enchants: Map<String, Int> = emptyMap(),
    /** Gem slot -> (gem type, quality). Empty unlocked slots have quality "". */
    val gems: Map<String, Gem> = emptyMap(),
    val reforge: String? = null,
    /** Other integer custom data we check: item_tier, baseStatBoostPercentage, stats_book, ... */
    val ints: Map<String, Int> = emptyMap(),
    val pet: PetRecord? = null,
    /** Where it was seen ("Wardrobe", "Ender Chest", ...). Filled by the scanner. */
    val source: String = "",
)

data class Gem(val type: String, val quality: String)

data class PetRecord(val type: String, val level: Int, val rarity: String, val heldItem: String?)

/** Everything the checker knows about the player. */
data class PlayerGear(
    val items: List<ItemRecord>,
    val stats: Map<String, Int>,
    /** Manual entries: entry key -> how many steps the player ticked (1 = done for plain ones). */
    val manual: Map<String, Int>,
    /** The player's own loadouts, read from the /loadout menu. */
    val loadouts: List<PlayerLoadout> = emptyList(),
)

/** One of the player's loadouts as its tooltip in /loadout lists it: slot ("Helmet", "Pet", "Power Stone"...) -> text. */
data class PlayerLoadout(val name: String, val slots: Map<String, String>)

object Stats {
    const val CATACOMBS = "CATACOMBS"
    const val MAGICAL_POWER = "MAGICAL_POWER"
}
