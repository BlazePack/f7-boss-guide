package io.github.blazepack.f7guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RunContextAndRecordingTest {
    @Test
    fun `floor and classes come from scoreboard and tab list`() {
        val ctx = RunContext()
        ctx.updateScoreboard(listOf("§eSKYBLOCK", " §7⏣ §cThe Catacombs §7(M7)"))
        assertEquals("M7", ctx.floor)
        assertTrue(ctx.isFloor7)
        assertTrue(ctx.isMasterMode)

        ctx.updateTabList(listOf("§8[§r420§8] §bBlazePack §7(§bMage L§7)", "[300] Tanky (Tank XXX)"))
        assertEquals(DungeonClass.MAGE, ctx.myClass("BlazePack"))
        assertEquals(DungeonClass.TANK, ctx.classOf("Tanky"))

        ctx.updateTabList(listOf("[420] BlazePack (DEAD)"))
        assertEquals(DungeonClass.MAGE, ctx.myClass("BlazePack"), "dead players keep their class")
    }

    @Test
    fun `overrides win for practice servers`() {
        val ctx = RunContext()
        assertFalse(ctx.isFloor7)
        ctx.floorOverride = "F7"
        ctx.classOverride = DungeonClass.HEALER
        assertTrue(ctx.isFloor7)
        assertFalse(ctx.isMasterMode)
        assertEquals(DungeonClass.HEALER, ctx.myClass("anyone"))
    }

    @Test
    fun `force phase jumps to a section`() {
        val t = BossTracker()
        t.forcePhase(Phase.TERMINALS, 3)
        assertEquals(3, t.section)
        assertEquals(7, t.sectionTotal)
        assertEquals(Phase.TERMINALS, Phase.parse("p3"))
        assertEquals(Phase.GOLDOR_CORE, Phase.parse("core"))
    }

    @Test
    fun `recording round trips`() {
        val entries = listOf(
            RecordEntry.Chat(5, "a\tb"),
            RecordEntry.Pos(6, 1.0, 2.5, -3.25),
            RecordEntry.Note(7, "hello"),
        )
        val parsed = entries.map { Recording.parse(Recording.format(it)) }
        assertEquals(RecordEntry.Chat(5, "a b"), parsed[0])
        assertEquals(entries[1], parsed[1])
        assertEquals(entries[2], parsed[2])
    }

    @Test
    fun `synthetic recording replays into a full run`() {
        val lines = javaClass.getResource("/recordings/f7-synthetic.log")!!.readText().lineSequence()
        val tracker = BossTracker()
        val events = Recording.replay(lines, tracker)
        val phases = events.mapNotNull { (it.second as? BossEvent.PhaseChanged)?.to }
        assertEquals(
            listOf(Phase.MAXOR, Phase.STORM, Phase.TERMINALS, Phase.GOLDOR_CORE, Phase.NECRON, Phase.DONE),
            phases,
        )
        // The copied party-chat line must not count.
        assertEquals(7, events.count { it.second is BossEvent.ObjectiveCompleted })
    }

    @Test
    fun `nearest objective`() {
        val table = ObjectiveTable(
            listOf(
                Objective("S1.T1", 1, ObjectiveKind.TERMINAL, BlockPos3(111, 113, 73)),
                Objective("S1.DEV", 1, ObjectiveKind.DEVICE, BlockPos3(110, 121, 91)),
            )
        )
        assertEquals("S1.DEV", table.nearest(109.0, 121.0, 90.0)!!.id)
    }

    @Test
    fun `class from ranked tab lines and from the sidebar`() {
        val ctx = RunContext()
        ctx.updateTabList(listOf("§8[§r420§8] §b[MVP§c+§b] §bBlazePack §6♲ §7(§bHealer XLII§7)"))
        kotlin.test.assertEquals(DungeonClass.HEALER, ctx.classOf("BlazePack"))
        val ctx2 = RunContext()
        ctx2.updateScoreboard(listOf("The Catacombs (F7)", "§e[H] §bchromheart §7[Lv35]", "[M] Other 1,234❤"))
        kotlin.test.assertEquals(DungeonClass.HEALER, ctx2.classOf("chromheart"))
        kotlin.test.assertEquals(DungeonClass.MAGE, ctx2.classOf("Other"))
        kotlin.test.assertTrue(ctx2.inDungeon)
    }
}
