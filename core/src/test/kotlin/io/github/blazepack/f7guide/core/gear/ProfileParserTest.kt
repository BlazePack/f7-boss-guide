package io.github.blazepack.f7guide.core.gear

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProfileParserTest {
    private val uuid = "0123456789abcdef0123456789abcdef"

    private val response = JsonParser.parseString(
        """
        {"success":true,"profiles":[
          {"cute_name":"Apple","selected":false,"members":{"$uuid":{}}},
          {"cute_name":"Mango","selected":true,"members":{"$uuid":{
            "inventory":{
              "inv_contents":{"type":0,"data":"AAA"},
              "wardrobe_contents":{"type":0,"data":"BBB"},
              "bag_contents":{"talisman_bag":{"type":0,"data":"CCC"}},
              "backpack_contents":{"1":{"type":0,"data":"E1"},"0":{"type":0,"data":"E0"}}
            },
            "pets_data":{"pets":[
              {"type":"GOLDEN_DRAGON","exp":2.2E8,"tier":"LEGENDARY","heldItem":"UNALLOYED_SPEED"},
              {"type":"BLACK_CAT","exp":25353230.0,"tier":"LEGENDARY","heldItem":null},
              {"type":"PHOENIX","exp":0.0,"tier":"EPIC"}
            ]},
            "dungeons":{"dungeon_types":{"catacombs":{"experience":569809640.0}}},
            "accessory_bag_storage":{"highest_magical_power":1432}
          }}}
        ]}
        """,
    ).asJsonObject

    @Test
    fun `picks the selected profile and reads containers`() {
        val m = assertNotNull(ProfileParser.selectedMember(response, "01234567-89ab-cdef-0123-456789abcdef"))
        assertEquals("Mango", ProfileParser.profileName(response))
        assertTrue(ProfileParser.inventoryApiOn(m))
        assertEquals(
            listOf("Inventory" to "AAA", "Wardrobe" to "BBB", "Accessory Bag" to "CCC", "Backpacks" to "E0", "Backpacks" to "E1"),
            ProfileParser.containerData(m),
        )
        assertEquals(1432, ProfileParser.magicalPower(m))
    }

    @Test
    fun `pets get levels from exp`() {
        val m = ProfileParser.selectedMember(response, uuid)!!
        val pets = ProfileParser.pets(m).associateBy { it.pet!!.type }
        assertEquals(200, pets["GOLDEN_DRAGON"]!!.pet!!.level)
        assertEquals("UNALLOYED_SPEED", pets["GOLDEN_DRAGON"]!!.pet!!.heldItem)
        assertEquals(100, pets["BLACK_CAT"]!!.pet!!.level)
        assertEquals(1, pets["PHOENIX"]!!.pet!!.level)
        assertEquals("[Lvl 100] Black Cat", pets["BLACK_CAT"]!!.name)
    }

    @Test
    fun `pet level thresholds`() {
        assertEquals(99, ProfileParser.petLevel("BLACK_CAT", "LEGENDARY", 25353229.0))
        assertEquals(100, ProfileParser.petLevel("BLACK_CAT", "LEGENDARY", 25353230.0))
        assertEquals(100, ProfileParser.petLevel("GOLDEN_DRAGON", "LEGENDARY", 25353230.0))
        assertEquals(101, ProfileParser.petLevel("GOLDEN_DRAGON", "LEGENDARY", 25353230.0 + 1886700))
    }

    @Test
    fun `catacombs level`() {
        assertEquals(0, ProfileParser.catacombsLevel(49.0))
        assertEquals(1, ProfileParser.catacombsLevel(50.0))
        assertEquals(50, ProfileParser.catacombsLevel(569809640.0))
        assertEquals(49, ProfileParser.catacombsLevel(569809639.0))
        assertEquals(51, ProfileParser.catacombsLevel(769809640.0))
        val m = ProfileParser.selectedMember(response, uuid)!!
        assertEquals(50, ProfileParser.catacombsLevel(m))
    }

    @Test
    fun `items from a decoded container`() {
        val decoded = JsonParser.parseString(
            """{"i":[{},{"id":261,"Count":1,"tag":{"display":{"Name":"§6Precise Terminator §6✪✪✪✪✪"},"ExtraAttributes":{"id":"TERMINATOR","modifier":"precise","upgrade_level":5,"enchantments":{"power":6}}}}]}""",
        ).asJsonObject
        val items = ProfileParser.items(decoded, "Wardrobe")
        assertEquals(1, items.size)
        assertEquals("TERMINATOR", items[0].id)
        assertEquals("Precise Terminator ✪✪✪✪✪", items[0].name)
        assertEquals("Wardrobe", items[0].source)
    }

    @Test
    fun `inventory api off`() {
        val off = JsonParser.parseString("""{"profiles":[{"selected":true,"members":{"$uuid":{"pets_data":{"pets":[]}}}}]}""").asJsonObject
        assertFalse(ProfileParser.inventoryApiOn(ProfileParser.selectedMember(off, uuid)!!))
    }
}
