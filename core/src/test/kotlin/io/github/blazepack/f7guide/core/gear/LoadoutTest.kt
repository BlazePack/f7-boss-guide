package io.github.blazepack.f7guide.core.gear

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class LoadoutTest {
    private val lore = listOf(
        "Helmet: Ancient Golden Sadan Head ✪✪✪✪✪➊",
        "Chestplate: ✿ Ancient Necron's Chestplate ✪✪✪✪✪➍",
        "Leggings: ✿ Ancient Necron's Leggings ✪✪✪✪✪➍",
        "Boots: ✿ Ancient Maxor's Boots ✪✪✪✪✪➍",
        "",
        "Necklace: ⚚ Waxed Bone Necklace ✪✪✪✪✪",
        "Gloves/Bracelet: Strengthened Soulweaver Gloves ✪✪✪✪✪",
        "",
        "Pet: [Lvl 100] Ender Dragon ✦",
        "Power Stone: Silky",
        "",
        "Right-click to edit",
    )

    @Test
    fun `parses a loadout tooltip`() {
        val l = assertNotNull(LoadoutParser.parse("Dungeons", lore))
        assertEquals("Dungeons", l.name)
        assertEquals("Silky", l.slots["Power Stone"])
        assertEquals("ancient necron's chestplate", LoadoutParser.clean(l.slots["Chestplate"]!!))
        assertEquals("[lvl 100] ender dragon", LoadoutParser.clean(l.slots["Pet"]!!))
        assertNull(LoadoutParser.parse("Close", listOf("Click to close")))
    }

    @Test
    fun `matches pieces by name against owned items`() {
        fun e(slot: String, ids: List<String>, checks: List<GearCheck> = emptyList()) =
            GearEntry(id = slot, kind = EntryKind.ITEM, label = slot, ids = ids, checks = checks, slot = slot)
        val stars = GearCheck(CheckType.STARS, "Stars", steps = listOf(Step(10, null, "10★")))
        val rec = Loadout("Clear", listOf(
            e("Chestplate", listOf("POWER_WITHER_CHESTPLATE"), listOf(stars)),
            e("Boots", listOf("SPEED_WITHER_BOOTS"), listOf(stars)),
            e("Helmet", listOf("DIAMOND_NECRON_HEAD")),
        ))
        val sheet = GearSheet("HEALER", "Healer", true, emptyList(), emptyList(), listOf(rec), emptyList(), emptyList(), emptyList())
        val items = listOf(
            ItemRecord("POWER_WITHER_CHESTPLATE", "Ancient Necron's Chestplate ✪✪✪✪✪➍", stars = 9),
            ItemRecord("SPEED_WITHER_BOOTS", "Ancient Maxor's Boots ✪✪✪✪✪➎", stars = 10),
            ItemRecord("DIAMOND_NECRON_HEAD", "Ancient Diamond Necron Head ✪✪✪✪✪➎", stars = 10),
        )
        val mine = LoadoutParser.parse("Dungeons", lore)!!
        val report = GearEvaluator.evaluate(sheet, PlayerGear(items, emptyMap(), emptyMap(), listOf(mine)))
        val r = report.loadouts.single()
        assertEquals("Dungeons", r.mine?.name)
        val byId = r.entries.associateBy { it.entry.id }
        assertTrue(byId["Chestplate"]!!.owned)
        assertFalse(byId["Chestplate"]!!.complete) // 9 stars < 10
        assertTrue(byId["Boots"]!!.complete)
        assertFalse(byId["Helmet"]!!.owned) // the loadout uses a Golden Sadan Head, not the Necron head
    }

    @Test
    fun `pet from text when the pet itself was never seen`() {
        val p = assertNotNull(LoadoutParser.petFromText("[Lvl 100] Ender Dragon ✦"))
        assertEquals("ENDER_DRAGON", p.pet!!.type)
        assertEquals(100, p.pet!!.level)
    }
}
