package io.github.blazepack.f7guide.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuideTest {
    private val resources = File("../src/main/resources/assets/f7guide")
    private val table = resources.resolve("data/goldor_objectives.json").reader().use(DataLoader::objectives)
    private val pack = resources.resolve("strats/default.json").reader().use(DataLoader::stratPack)

    @Test
    fun `every objective target in the default pack exists`() {
        val ids = table.all.map { it.id }.toSet()
        val missing = pack.steps.mapNotNull { it.target }.filterNot { it in ids }
        assertTrue(missing.isEmpty(), "unknown targets: $missing")
    }

    @Test
    fun `every class has a route for every terminal section`() {
        for (clazz in DungeonClass.entries - DungeonClass.UNKNOWN) {
            for (section in 1..4) {
                assertTrue(pack.stepsFor(clazz, Phase.TERMINALS, section).isNotEmpty(), "$clazz S$section")
            }
        }
    }

    @Test
    fun `objective table has 4 + 5 + 4 + 4 terminals`() {
        val terms = table.all.filter { it.kind == ObjectiveKind.TERMINAL }.groupingBy { it.section }.eachCount()
        assertEquals(mapOf(1 to 4, 2 to 5, 3 to 4, 4 to 4), terms)
    }

    @Test
    fun `tank walks through S1`() {
        val tracker = BossTracker()
        tracker.onChat("[BOSS] Storm: I should have known that I stood no chance.", 0)
        val progress = ObjectiveProgress(table)
        val guide = Guide(pack, table)
        val t2 = table.all.first { it.id == "S1.T2" }.pos

        // Far away: first step is the leap.
        var view = guide.view(DungeonClass.TANK, tracker, progress, 0.0, 0.0, 0.0)
        assertEquals(StepAction.LEAP, view.current!!.action)

        // Arriving near Terminal 2 completes the leap.
        view = guide.view(DungeonClass.TANK, tracker, progress, t2.x + 1.0, t2.y.toDouble(), t2.z + 1.0)
        assertEquals("S1.T2", view.current!!.target)
        assertEquals(listOf("S1.T1"), view.upcoming.map { it.target })

        // Chat says the tank did a terminal right there.
        tracker.onChat("Tanky activated a terminal! (1/7)", 10)
        assertEquals("S1.T2", progress.markNearest(ObjectiveKind.TERMINAL, t2.x + 1.0, t2.y.toDouble(), t2.z + 1.0)!!.id)
        view = guide.view(DungeonClass.TANK, tracker, progress, t2.x + 1.0, t2.y.toDouble(), t2.z + 1.0)
        assertEquals("S1.T1", view.current!!.target)

        progress.markDone("S1.T1")
        view = guide.view(DungeonClass.TANK, tracker, progress, 0.0, 0.0, 0.0)
        assertNull(view.current)
    }

    @Test
    fun `predev during storm is tracked`() {
        val tracker = BossTracker()
        tracker.onChat("[BOSS] Storm: Pathetic Maxor, just like expected.", 0)
        val events = tracker.onChat("Healy completed a device! (1/7)", 5)
        assertEquals(1, events.size)
        assertEquals(Phase.STORM, tracker.phase)
    }

    @Test
    fun `mark nearest ignores far objectives`() {
        val progress = ObjectiveProgress(table)
        assertNull(progress.markNearest(ObjectiveKind.LEVER, 0.0, 0.0, 0.0))
    }
}
