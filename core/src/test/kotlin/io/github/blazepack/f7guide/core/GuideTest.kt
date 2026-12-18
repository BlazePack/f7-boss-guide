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

    @Test
    fun `healer holds for two leaps on the spot, then gets the dig area`() {
        val tracker = BossTracker()
        tracker.onChat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", 0)
        val progress = ObjectiveProgress(table)
        val guide = Guide(pack, table)
        val view = { x: Double, z: Double -> guide.view(DungeonClass.HEALER, tracker, progress, x, 224.0, z) }

        // Boss entry: you are on the start pad and the party teleports onto you. Not leaps.
        var v = view(74.8, 16.7)
        assertEquals(StepAction.HOLD, v.current!!.action)
        assertEquals(BlockPos3(50, 224, 39), v.current!!.pos)
        assertEquals(false, guide.onLeapToMe(v.current, 74.8, 221.0, 16.7))
        assertEquals(false, guide.onLeapToMe(v.current, 74.8, 221.0, 16.7))
        assertEquals(StepAction.HOLD, view(74.8, 16.7).current!!.action, "entry teleports must not end the hold")

        // On the spot: two real leaps.
        v = view(50.5, 39.5)
        assertTrue(guide.onLeapToMe(v.current, 50.5, 224.0, 39.5))
        assertEquals(StepAction.HOLD, view(50.5, 39.5).current!!.action, "one leap is not enough")
        assertTrue(guide.onLeapToMe(v.current, 50.5, 224.0, 39.5))
        assertEquals(listOf(Area(BlockPos3(78, 220, 36), BlockPos3(69, 220, 49))), view(50.5, 39.5).current!!.areas)

        guide.onPhaseChanged()
        assertEquals(0, guide.leapsToMe)
    }

    @Test
    fun `healer hold can end on the second crystal round instead`() {
        val tracker = BossTracker()
        tracker.onChat("[BOSS] Maxor: WELL WELL WELL, LOOK WHO'S HERE!", 0)
        val progress = ObjectiveProgress(table)
        val guide = Guide(pack, table).apply { holdUntil = HoldUntil.CRYSTALS }
        val view = { guide.view(DungeonClass.HEALER, tracker, progress, 50.5, 224.0, 39.5) }

        // Leaps don't matter in this mode.
        guide.onLeapToMe(view().current, 50.5, 224.0, 39.5)
        guide.onLeapToMe(view().current, 50.5, 224.0, 39.5)
        assertEquals(StepAction.HOLD, view().current!!.action)

        tracker.onChat("1/2 Energy Crystals are now active!", 10)
        tracker.onChat("2/2 Energy Crystals are now active!", 20)
        assertEquals(1, tracker.crystalRounds)
        assertEquals(StepAction.HOLD, view().current!!.action, "first round is not enough")
        tracker.onChat("§a1§a/2 Energy Crystals are now active!", 30)
        tracker.onChat("§a2§a/2 Energy Crystals are now active!", 40)
        assertEquals(2, tracker.crystalRounds)
        assertEquals(StepAction.DIG, view().current!!.action)
    }

    @Test
    fun `healer route carries on into Storm at the healer's own pace`() {
        val tracker = BossTracker()
        tracker.onChat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", 0)
        val progress = ObjectiveProgress(table)
        val guide = Guide(pack, table)
        val at = { x: Double, y: Double, z: Double -> guide.view(DungeonClass.HEALER, tracker, progress, x, y, z) }

        at(50.5, 224.0, 39.5).current.let { guide.onLeapToMe(it, 50.5, 224.0, 39.5); guide.onLeapToMe(it, 50.5, 224.0, 39.5) }
        assertEquals("Mine down here into Storm", at(73.5, 221.0, 42.5).current!!.label)

        // Dropped through the Maxor floor while Maxor is still alive: the Storm dig shows.
        var v = at(73.5, 200.0, 42.5)
        assertEquals(Phase.MAXOR, tracker.phase)
        assertEquals(2, v.current!!.areas.size, "tunnel + shaft")
        assertEquals(147, v.current!!.areas.minOf { it.minY })

        // Storm starting doesn't reset the route.
        tracker.onChat("[BOSS] Storm: Pathetic Maxor, just like expected.", 100)
        v = at(19.5, 167.0, 72.5)
        assertEquals(2, v.current!!.areas.size)

        // Fell out of the bottom of the shaft: go to the arrows device.
        v = at(12.5, 140.0, 72.5)
        assertEquals(BlockPos3(3, 119, 77), v.current!!.pos)
        assertEquals("Go here to set up the arrows device", v.current!!.label)
    }
}
