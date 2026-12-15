package io.github.blazepack.f7guide.core.gear

import com.google.gson.JsonParser
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GearTest {
    private val dir = File("../src/main/resources/assets/f7guide/gear")
    private val healer = dir.resolve("healer.json").reader().use(SheetLoader::load)

    private fun record(json: String, name: String = "") = ItemParser.parse(JsonParser.parseString(json).asJsonObject, name)!!

    private fun gear(vararg items: ItemRecord, stats: Map<String, Int> = emptyMap(), manual: Map<String, Int> = emptyMap()) =
        PlayerGear(items.toList(), stats, manual)

    private fun entry(report: GearReport, id: String) =
        (report.sections.flatMap { it.entries } ).first { it.entry.id == id }

    @Test
    fun `every class sheet loads`() {
        for (name in listOf("archer", "berserk", "healer", "mage", "tank")) {
            val sheet = dir.resolve("$name.json").reader().use(SheetLoader::load)
            assertEquals(name.uppercase(), sheet.clazz)
        }
        assertTrue(healer.ready)
        assertEquals(listOf("general", "weapons", "armor", "equipment", "pets", "talismans", "misc"), healer.sections.map { it.id })
        assertEquals(listOf("Clear", "Relic Set", "P3 Set"), healer.loadouts.map { it.name })
        assertEquals(4, healer.petRules.size)
    }

    @Test
    fun `entry ids are unique in a sheet`() {
        val ids = healer.sections.flatMap { s -> s.entries.map { it.id } }
        assertEquals(ids.size, ids.toSet().size, "duplicate ids: ${ids.groupBy { it }.filterValues { it.size > 1 }.keys}")
    }

    @Test
    fun `reads Hypixel custom data`() {
        // Trimmed from the Dark Claymore sample in Skyblocker's ItemUtilsTest.
        val r = record(
            """{"rarity_upgrades":1,"hot_potato_count":15,"gems":{"JASPER_0":{"uuid":"x","quality":"PERFECT"},"JASPER_1":"FLAWLESS","unlocked_slots":["JASPER_0","JASPER_1","COMBAT_0"],"COMBAT_0":"FINE","COMBAT_0_gem":"JASPER"},
               "modifier":"withered","upgrade_level":10,"id":"DARK_CLAYMORE","enchantments":{"lethality":6,"ultimate_chimera":5}}""",
        )
        assertEquals("DARK_CLAYMORE", r.id)
        assertEquals(10, r.stars)
        assertEquals(6, r.enchants["lethality"])
        assertEquals("withered", r.reforge)
        assertEquals(Gem("JASPER", "PERFECT"), r.gems["JASPER_0"])
        assertEquals(Gem("JASPER", "FLAWLESS"), r.gems["JASPER_1"])
        assertEquals(Gem("JASPER", "FINE"), r.gems["COMBAT_0"])
        assertEquals(1, r.ints["rarity_upgrades"])
    }

    @Test
    fun `items without a SkyBlock id are skipped`() {
        assertNull(ItemParser.parse(JsonParser.parseString("{}").asJsonObject, "Glass Pane"))
    }

    @Test
    fun `reads pets from petInfo and the name`() {
        val r = record(
            """{"id":"PET","petInfo":"{\"type\":\"BLACK_CAT\",\"active\":false,\"exp\":2.5E7,\"tier\":\"LEGENDARY\",\"heldItem\":\"UNALLOYED_SPEED\"}"}""",
            "[Lvl 100] Black Cat",
        )
        assertEquals(PetRecord("BLACK_CAT", 100, "LEGENDARY", "UNALLOYED_SPEED"), r.pet)
    }

    @Test
    fun `nothing scanned means nothing owned`() {
        val report = GearEvaluator.evaluate(healer, gear())
        assertFalse(entry(report, "terminator").owned)
        val (met, total) = report.tierTotals[Tier.STARTER]!!
        assertEquals(0, met)
        assertTrue(total > 20)
    }

    @Test
    fun `terminator upgrades are judged step by step`() {
        val term = record("""{"id":"TERMINATOR","modifier":"precise","upgrade_level":7,"enchantments":{"ultimate_soul_eater":5,"power":7,"overload":5,"toxophilite":1}}""")
        val r = entry(GearEvaluator.evaluate(healer, gear(term)), "terminator")
        assertTrue(r.owned)
        val byLabel = r.checks.associateBy { it.check.label }
        assertEquals(listOf(true, false), byLabel["Stars"]!!.met)
        assertEquals(listOf(true, true), byLabel["Power"]!!.met)
        assertEquals(listOf(true, false), byLabel["Toxophilite"]!!.met)
        assertTrue(byLabel["Precise"]!!.fullyMet)
        // Precise has no tier in the list, so it counts with the item (starter).
        assertTrue(r.goals.all { it.tier != null })
    }

    @Test
    fun `best copy wins when there are several`() {
        val bad = record("""{"id":"TERMINATOR","upgrade_level":0}""").copy(source = "Ender Chest")
        val good = record("""{"id":"TERMINATOR","modifier":"precise","upgrade_level":10,"enchantments":{"power":7}}""").copy(source = "Wardrobe")
        val r = entry(GearEvaluator.evaluate(healer, gear(bad, good)), "terminator")
        assertEquals("Wardrobe", r.match?.source)
    }

    @Test
    fun `last breath flags forbidden upgrades`() {
        val lb = record("""{"id":"LAST_BREATH","upgrade_level":5,"stats_book":120,"enchantments":{"toxophilite":2,"flame":1,"ultimate_reiterate":1,"power":6}}""")
        val r = entry(GearEvaluator.evaluate(healer, gear(lb)), "last_breath")
        val violated = r.checks.filter { it.violated }.map { it.check.label }
        assertEquals(listOf("NO Toxophilite*", "NO Book of Stats*"), violated)
        assertFalse(r.complete)
        assertTrue(r.checks.first { it.check.label == "Duplex" }.met[0], "old Reiterate id counts as Duplex")
    }

    @Test
    fun `jasper quality ladder`() {
        val head = record("""{"id":"DIAMOND_NECRON_HEAD","upgrade_level":8,"gems":{"JASPER_0":"PERFECT","JASPER_1":"FLAWLESS","unlocked_slots":["JASPER_0","JASPER_1"]}}""")
        val r = entry(GearEvaluator.evaluate(healer, gear(head)), "necron_head")
        assertEquals(listOf(true, false), r.checks.first { it.check.label == "Jaspers" }.met)
        val empty = record("""{"id":"DIAMOND_NECRON_HEAD","gems":{"unlocked_slots":["JASPER_0"]}}""")
        val r2 = entry(GearEvaluator.evaluate(healer, gear(empty)), "necron_head")
        assertEquals(listOf(false, false), r2.checks.first { it.check.label == "Jaspers" }.met)
    }

    @Test
    fun `fragged equipment and reforges`() {
        val belt = record("""{"id":"STARRED_ADAPTIVE_BELT","modifier":"blended","upgrade_level":8}""")
        val r = entry(GearEvaluator.evaluate(healer, gear(belt)), "adaptive_belt")
        val byLabel = r.checks.associateBy { it.check.label }
        assertTrue(byLabel["Fragged"]!!.fullyMet)
        assertTrue(byLabel["Blended/Bloodshot"]!!.fullyMet)
        assertFalse(byLabel["Bloodshot Belt"]!!.fullyMet)
        assertEquals(listOf(true, true, false), byLabel["Stars"]!!.met)
    }

    @Test
    fun `pets need level and pet item`() {
        val cat = record("""{"id":"PET","petInfo":"{\"type\":\"BLACK_CAT\",\"tier\":\"LEGENDARY\"}"}""", "[Lvl 100] Black Cat")
        val r = entry(GearEvaluator.evaluate(healer, gear(cat)), "black_cat")
        assertTrue(r.owned)
        assertEquals(listOf(true), r.checks.first { it.check.label == "Level" }.met)
        assertEquals(listOf(false), r.checks.first { it.check.label == "Unalloyed Speed" }.met)
    }

    @Test
    fun `stats, ladders and manual ticks`() {
        val skull = record("""{"id":"MASTER_SKULL_TIER_6"}""")
        val report = GearEvaluator.evaluate(
            healer,
            gear(skull, stats = mapOf(Stats.MAGICAL_POWER to 1450), manual = mapOf("HEALER:attributes" to 1, "HEALER:beacon" to 1)),
        )
        assertEquals(listOf(true, true, false), entry(report, "mp").stepsMet)
        assertEquals(listOf(true, true, false), entry(report, "master_skull").stepsMet)
        assertEquals(listOf(true, false), entry(report, "attributes").stepsMet)
        assertTrue(entry(report, "beacon").complete)
        assertFalse(entry(report, "cata").owned, "cata unknown until the tab list shows it")
    }

    @Test
    fun `any fishing rod`() {
        val rod = record("""{"id":"STARTER_LAVA_ROD"}""")
        assertTrue(entry(GearEvaluator.evaluate(healer, gear(rod)), "fishing_rod").owned)
    }

    @Test
    fun `archer sheet loads and checks a spiritual terminator`() {
        val archer = dir.resolve("archer.json").reader().use(SheetLoader::load)
        assertTrue(archer.ready)
        assertEquals(7, archer.loadouts.size)
        val ids = archer.sections.map { it.id }
        assertEquals(listOf("general", "weapons", "armor", "equipment", "pets", "talismans", "misc"), ids)
        val term = ItemRecord(
            "TERMINATOR", "Spiritual Terminator", stars = 10, reforge = "spiritual",
            enchants = mapOf("ultimate_duplex" to 5, "power" to 7, "gravity" to 6, "overload" to 5, "piercing" to 1, "toxophilite" to 1),
        )
        val report = GearEvaluator.evaluate(archer, PlayerGear(listOf(term), emptyMap(), emptyMap()))
        val spiritual = report.sections.first { it.section.id == "weapons" }.entries.first { it.entry.id == "spiritual_term" }
        assertTrue(spiritual.owned)
        // Everything green is met; snipe/vicious/toxo 10 are higher tiers.
        assertTrue(spiritual.goals.filter { it.tier == Tier.STARTER }.all { it.met })
        assertTrue(spiritual.goals.any { !it.met })
    }
}
