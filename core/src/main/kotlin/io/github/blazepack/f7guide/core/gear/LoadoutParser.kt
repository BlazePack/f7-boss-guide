package io.github.blazepack.f7guide.core.gear

/**
 * Reads a loadout from its tooltip in the /loadout menu (SkyBlock 0.26+), e.g.
 *
 *     Dungeons
 *     Helmet: Ancient Golden Sadan Head ✪✪✪✪✪➊
 *     ...
 *     Gloves/Bracelet: Strengthened Soulweaver Gloves ✪✪✪✪✪
 *     Pet: [Lvl 100] Ender Dragon ✦
 *     Power Stone: Silky
 *
 * The Hypixel API doesn't include loadouts (or the wardrobe) any more, so this is the only source.
 */
object LoadoutParser {
    val SLOTS = listOf(
        "Helmet", "Chestplate", "Leggings", "Boots", "Necklace", "Cloak", "Belt", "Gloves/Bracelet",
        "Pet", "HOTM", "HOTF", "Power Stone", "Tuning Template Slot", "Favored Bait",
    )
    private val ARMOR = setOf("Helmet", "Chestplate", "Leggings", "Boots")

    /** null when the tooltip isn't a loadout (needs at least one armor line). */
    fun parse(name: String, lore: List<String>): PlayerLoadout? {
        val slots = linkedMapOf<String, String>()
        for (line in lore) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val key = line.substring(0, i).trim()
            if (key in SLOTS && key !in slots) slots[key] = line.substring(i + 1).trim()
        }
        if (slots.keys.none { it in ARMOR }) return null
        return PlayerLoadout(name.trim(), slots)
    }

    /** "✿ Ancient Necron's Chestplate ✪✪✪✪✪➍" -> "ancient necron's chestplate". Keeps [Lvl N] on pets. */
    fun clean(s: String): String = s
        .filter { it.isLetter() && it.code < 0x2000 || it.isDigit() && it.code < 128 || it in " '-[]" }
        .replace(Regex("""\s+"""), " ")
        .trim()
        .lowercase()

    /** "[Lvl 100] Ender Dragon ✦" -> a pet record (rarity and held item unknown). */
    fun petFromText(text: String): ItemRecord? {
        val m = Regex("""\[Lvl (\d+)]\s*(.+)""").find(text) ?: return null
        val type = clean(m.groupValues[2]).uppercase().replace(' ', '_').replace("'", "")
        if (type.isEmpty()) return null
        return ItemRecord(id = "PET", name = text, pet = PetRecord(type, m.groupValues[1].toInt(), "", null), source = "Loadouts")
    }
}
