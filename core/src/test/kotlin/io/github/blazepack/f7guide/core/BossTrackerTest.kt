package io.github.blazepack.f7guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

class BossTrackerTest {
    private fun objectives(tracker: BossTracker, total: Int, tick: Long = 0) {
        for (i in 1..total) tracker.onChat("Player$i activated a terminal! ($i/$total)", tick)
    }

    @Test
    fun `full F7 run walks through every phase`() {
        val t = BossTracker(masterMode = false)
        t.onChat("§4[BOSS] Maxor§r§c: §r§cWELL! WELL! WELL! LOOK WHO'S HERE!", 0)
        assertEquals(Phase.MAXOR, t.phase)

        t.onChat("[BOSS] Storm: Pathetic Maxor, just like expected.", 100)
        assertEquals(Phase.STORM, t.phase)

        t.onChat("[BOSS] Storm: I should have known that I stood no chance.", 200)
        assertEquals(Phase.TERMINALS, t.phase)
        assertEquals(1, t.section)
        assertEquals(7, t.sectionTotal)

        objectives(t, 7)
        assertEquals(2, t.section)
        assertEquals(8, t.sectionTotal)
        objectives(t, 8)
        assertEquals(3, t.section)
        objectives(t, 7)
        assertEquals(4, t.section)
        objectives(t, 7)
        assertEquals(4, t.section, "section stays at 4 until the core opens")

        t.onChat("The Core entrance is opening!", 300)
        assertEquals(Phase.GOLDOR_CORE, t.phase)

        t.onChat("[BOSS] Necron: You went further than any human before, congratulations.", 400)
        assertEquals(Phase.NECRON, t.phase)

        t.onChat("[BOSS] Necron: All this, for nothing...", 500)
        assertEquals(Phase.DONE, t.phase)
    }

    @Test
    fun `master mode continues into Wither King`() {
        val t = BossTracker(masterMode = true)
        t.onChat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", 0)
        t.onChat("[BOSS] Necron: All this, for nothing...", 10)
        assertEquals(Phase.WITHER_KING, t.phase)
        t.onChat("[BOSS] Wither King: Oh, this one hurts!", 20)
        t.onChat("[BOSS] Wither King: My soul is disposable.", 30)
        assertEquals(2, t.dragonsKilled)
    }

    @Test
    fun `objective message reports kind and player`() {
        val t = BossTracker()
        t.onChat("[BOSS] Storm: I should have known that I stood no chance.", 0)
        val events = t.onChat("BlazePack completed a device! (3/7)", 5)
        val done = events.single() as BossEvent.ObjectiveCompleted
        assertEquals("BlazePack", done.player)
        assertEquals(ObjectiveKind.DEVICE, done.kind)
        assertEquals(1, done.section)
        assertEquals(3, t.sectionDone)

        val lever = t.onChat("Someone activated a lever! (4/7)", 6).single() as BossEvent.ObjectiveCompleted
        assertEquals(ObjectiveKind.LEVER, lever.kind)
    }

    @Test
    fun `party chat copying a boss line is ignored`() {
        val t = BossTracker()
        t.onChat("Party > [MVP+] Troll: [BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", 0)
        assertEquals(Phase.NONE, t.phase)
        t.onChat("Party > Troll: Troll activated a terminal! (7/7)", 0)
        assertEquals(0, t.section)
    }

    @Test
    fun `objective lines outside terminals and storm do nothing`() {
        val t = BossTracker()
        assertTrue(t.onChat("Bob activated a terminal! (1/7)", 0).isEmpty())
    }

    @Test
    fun `goldor ticks every 60 server ticks`() {
        val t = BossTracker()
        t.onChat("[BOSS] Goldor: Who dares trespass into my domain?", 1000)
        assertEquals(60, t.goldorTicks.untilNext(1000))
        assertEquals(1, t.goldorTicks.untilNext(1059))
        assertEquals(60, t.goldorTicks.untilNext(1060))
    }

    @Test
    fun `countdown ends`() {
        val c = CountdownTimer()
        c.start(10, 20)
        assertEquals(5, c.remaining(25))
        assertNull(c.remaining(30))
    }

    @Test
    fun `y fallback only when phase unknown`() {
        val t = BossTracker()
        t.syncFromY(120.0)
        assertEquals(Phase.TERMINALS, t.phase)
        t.syncFromY(220.0)
        assertEquals(Phase.TERMINALS, t.phase)
    }

    @Test
    fun `tab list parses class`() {
        val m = ChatTriggers.TAB_PLAYER.find("[420] BlazePack (Mage L)")!!
        assertEquals("BlazePack", m.groupValues[2])
        assertEquals(DungeonClass.MAGE, DungeonClass.parse(m.groupValues[3]))
    }

    @Test
    fun `mc strad dev practice server lines are recognised`() {
        val t = BossTracker(masterMode = true)
        t.onChat("[BOSS] Maxor: WELL WELL WELL, LOOK WHO'S HERE!", 0)
        assertEquals(Phase.MAXOR, t.phase)
        t.onChat("[BOSS] Storm: Pathetic Maxor, just like expected.", 100)
        t.onChat("[BOSS] Storm: I should have known that I stand no chance.", 200)
        assertEquals(Phase.TERMINALS, t.phase)
        t.onChat("Player1 activated a terminal (1/7)", 210)
        t.onChat("Player2 activated a device (2/7)", 220)
        assertEquals(2, t.sectionDone)
        t.onChat("[BOSS] Wither-King: You... again?", 300)
        assertEquals(Phase.WITHER_KING, t.phase)
    }
}
