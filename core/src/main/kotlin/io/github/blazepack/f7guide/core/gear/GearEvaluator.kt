package io.github.blazepack.f7guide.core.gear

/** How one upgrade on the best matching item stands. */
data class CheckResult(
    val check: GearCheck,
    /** What the item has: stars, enchant level, gem rank, pet level... null for yes/no checks. */
    val value: Int?,
    /** One flag per step; for a check without steps, a single flag. */
    val met: List<Boolean>,
) {
    val fullyMet: Boolean get() = met.all { it }
    val anyMet: Boolean get() = met.any { it }

    /** A "NO ..." rule that the item breaks. */
    val violated: Boolean get() = (check.type == CheckType.NO_ENCHANT || check.type == CheckType.NO_FLAG) && !fullyMet
}

data class EntryResult(
    val entry: GearEntry,
    /** The item or pet that matched best, if any. */
    val match: ItemRecord?,
    val owned: Boolean,
    val checks: List<CheckResult>,
    /** STAT: the stat's value; MANUAL: steps ticked; LADDER: highest rung owned (1-based, 0 = none). */
    val value: Int?,
    /** STAT, MANUAL and LADDER: one flag per step. */
    val stepsMet: List<Boolean>,
    val goals: List<Goal>,
) {
    /** Everything on this line is done. */
    val complete: Boolean get() = goals.isNotEmpty() && goals.all { it.met } && checks.none { it.violated }
}

/** One thing to have or do, at a tier (null = the list gives no tier). */
data class Goal(val tier: Tier?, val met: Boolean)

data class SectionResult(val section: GearSection, val entries: List<EntryResult>)

data class LoadoutResult(
    val loadout: Loadout,
    val entries: List<EntryResult>,
    /** The player's loadout that matches this one best; null = none read yet (entries then judge any owned item). */
    val mine: PlayerLoadout? = null,
)

data class GearReport(
    val sheet: GearSheet,
    val sections: List<SectionResult>,
    val loadouts: List<LoadoutResult>,
) {
    /** Met and total goals per tier, over the gear list (not loadouts), leaving out optional lines. */
    val tierTotals: Map<Tier?, Pair<Int, Int>> by lazy {
        val goals = sections.flatMap { s -> s.entries.filterNot { it.entry.optional }.flatMap { it.goals } }
        goals.groupBy { it.tier }.mapValues { (_, g) -> g.count { it.met } to g.size }
    }
}

object GearEvaluator {
    fun manualKey(sheet: GearSheet, entry: GearEntry) = "${sheet.clazz}:${entry.id}"

    fun evaluate(sheet: GearSheet, gear: PlayerGear): GearReport = GearReport(
        sheet = sheet,
        sections = sheet.sections.map { s -> SectionResult(s, s.entries.map { evaluate(sheet, it, gear) }) },
        loadouts = sheet.loadouts.map { l ->
            if (gear.loadouts.isEmpty()) LoadoutResult(l, l.entries.map { evaluate(sheet, it, gear) })
            else gear.loadouts.map { matchLoadout(sheet, l, it, gear) }
                .maxWith(compareBy<LoadoutResult>({ r -> r.entries.count { it.complete } }, { r -> r.entries.count { it.owned } }))
        },
    )

    fun evaluate(sheet: GearSheet, entry: GearEntry, gear: PlayerGear): EntryResult = when (entry.kind) {
        EntryKind.ITEM, EntryKind.PET -> owned(entry, gear)
        EntryKind.STAT -> {
            val v = entry.stat?.let { gear.stats[it] }
            val met = entry.steps.map { v != null && v >= it.min }
            EntryResult(entry, null, v != null, emptyList(), v, met, stepGoals(entry, met))
        }
        EntryKind.MANUAL -> {
            val ticked = gear.manual[manualKey(sheet, entry)] ?: 0
            val met = if (entry.steps.isEmpty()) listOf(ticked >= 1) else entry.steps.indices.map { it < ticked }
            val goals = if (entry.steps.isEmpty()) listOf(Goal(entry.tier, met[0])) else stepGoals(entry, met)
            EntryResult(entry, null, ticked > 0, emptyList(), ticked, met, goals)
        }
        EntryKind.LADDER -> {
            val ownedIds = gear.items.map { it.id }.toSet()
            val top = entry.steps.indexOfLast { step -> step.ids.any { it in ownedIds } } + 1
            val match = entry.steps.getOrNull(top - 1)?.let { step -> gear.items.firstOrNull { it.id in step.ids } }
            val met = entry.steps.indices.map { it < top }
            EntryResult(entry, match, top > 0, emptyList(), top, met, stepGoals(entry, met))
        }
        EntryKind.INFO -> EntryResult(entry, null, false, emptyList(), null, emptyList(), emptyList())
    }

    /**
     * Judge a recommended loadout against one of the player's: each piece is looked up by its name
     * among the items we've seen (that gives its stars, reforge and so on).
     */
    fun matchLoadout(sheet: GearSheet, rec: Loadout, mine: PlayerLoadout, gear: PlayerGear): LoadoutResult {
        val entries = rec.entries.map { entry ->
            val text = entry.slot?.let { mine.slots[it] }
            when {
                entry.kind == EntryKind.INFO -> evaluate(sheet, entry, gear)
                text == null -> evaluate(sheet, entry, gear.copy(items = emptyList()))
                entry.kind == EntryKind.PET -> {
                    val want = LoadoutParser.clean(text)
                    val pets = gear.items.filter { it.pet != null && LoadoutParser.clean(it.name) == want }
                    evaluate(sheet, entry, gear.copy(items = pets.ifEmpty { listOfNotNull(LoadoutParser.petFromText(text)) }))
                }
                else -> {
                    val want = LoadoutParser.clean(text)
                    evaluate(sheet, entry, gear.copy(items = gear.items.filter { it.pet == null && LoadoutParser.clean(it.name) == want }))
                }
            }
        }
        return LoadoutResult(rec, entries, mine)
    }

    private fun stepGoals(entry: GearEntry, met: List<Boolean>): List<Goal> =
        entry.steps.mapIndexed { i, s -> Goal(s.tier ?: entry.tier, met[i]) }

    private fun candidates(entry: GearEntry, gear: PlayerGear): List<ItemRecord> = when (entry.kind) {
        EntryKind.PET -> gear.items.filter { it.pet != null && it.pet.type.equals(entry.pet, ignoreCase = true) }
        else -> gear.items.filter { item ->
            item.id in entry.ids || (entry.idSuffix != null && item.id.endsWith(entry.idSuffix))
        }
    }

    private fun owned(entry: GearEntry, gear: PlayerGear): EntryResult {
        val options = candidates(entry, gear)
        // Several copies (an old Terminator in the ender chest, the real one in the wardrobe): judge the best.
        val best = options.map { it to entry.checks.map { c -> check(c, it) } }
            .maxWithOrNull(compareBy<Pair<ItemRecord, List<CheckResult>>>(
                { (_, r) -> r.count { it.violated }.unaryMinus() },
                { (_, r) -> r.sumOf { c -> c.met.count { it } } },
                { (item, _) -> item.stars },
                { (item, _) -> item.pet?.level ?: 0 },
            ))
        val match = best?.first
        val results = best?.second ?: entry.checks.map { CheckResult(it, null, if (it.steps.isEmpty()) listOf(false) else it.steps.map { false }) }

        val goals = mutableListOf<Goal>()
        for (r in results) {
            if (r.check.steps.isEmpty()) {
                if (!r.violated && r.check.type != CheckType.NO_ENCHANT && r.check.type != CheckType.NO_FLAG) goals += Goal(r.check.tier, r.met[0])
            } else {
                r.check.steps.forEachIndexed { i, s -> goals += Goal(s.tier ?: r.check.tier, r.met[i]) }
            }
        }
        // Having the item at all counts at the entry's tier, or else at the lowest tier of its upgrades.
        // Upgrades the list gives no tier for ("Precise", "Lvl 100") are part of the item, so they share that tier.
        val ownTier = entry.tier ?: goals.mapNotNull { it.tier }.minOrNull()
        val all = listOf(Goal(ownTier, match != null)) + goals.map { if (it.tier == null) it.copy(tier = ownTier) else it }
        return EntryResult(entry, match, match != null, results, null, emptyList(), all)
    }

    fun check(c: GearCheck, item: ItemRecord): CheckResult {
        fun steps(value: Int?): CheckResult =
            CheckResult(c, value, if (c.steps.isEmpty()) listOf((value ?: 0) > 0) else c.steps.map { value != null && value >= it.min })

        fun flag(ok: Boolean) = CheckResult(c, null, listOf(ok))

        return when (c.type) {
            CheckType.STARS -> steps(item.stars)
            CheckType.ENCHANT -> steps(c.values.maxOfOrNull { item.enchants[it.lowercase()] ?: 0 } ?: 0)
            CheckType.NO_ENCHANT -> flag(c.values.none { (item.enchants[it.lowercase()] ?: 0) > 0 })
            CheckType.NO_FLAG -> flag(c.values.none { item.ints.containsKey(it) })
            CheckType.REFORGE -> flag(item.reforge != null && c.values.any { norm(it) == norm(item.reforge) })
            CheckType.ID_PREFIX -> flag(c.values.any { item.id.startsWith(it) })
            CheckType.INT_AT_LEAST -> steps(c.values.firstOrNull()?.let { item.ints[it] })
            CheckType.GEMS -> {
                val slots = item.gems.values.filter { g -> c.values.any { it.equals(g.type, ignoreCase = true) } }
                steps(if (slots.isEmpty()) 0 else slots.minOf { if (it.quality.isEmpty()) 0 else GemQuality.rank(it.quality) })
            }
            CheckType.PET_LEVEL -> steps(item.pet?.level)
            CheckType.PET_ITEM -> flag(item.pet?.heldItem?.let { held -> c.values.any { held.equals(it, true) || held.endsWith("_$it", true) } } == true)
            CheckType.PET_RARITY -> flag(c.values.any { it.equals(item.pet?.rarity, ignoreCase = true) })
        }
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetter() }
}
