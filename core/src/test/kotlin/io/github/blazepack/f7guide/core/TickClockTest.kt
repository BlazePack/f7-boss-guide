package io.github.blazepack.f7guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TickClockTest {
    private fun run(clock: TickClock, clientTicks: Int, pingEvery: Int?) {
        for (i in 1..clientTicks) {
            if (pingEvery != null && i % pingEvery == 0) clock.onServerPing()
            clock.onClientTick()
        }
    }

    @Test
    fun `hypixel style pings every tick use server ticks`() {
        val c = TickClock()
        run(c, 100, 1)
        assertTrue(c.usingServerTicks)
        assertEquals(100, c.now)
    }

    @Test
    fun `slow pings like the practice server use client ticks`() {
        val c = TickClock()
        run(c, 200, 10)
        assertFalse(c.usingServerTicks)
        assertEquals(200, c.now)
    }

    @Test
    fun `no pings use client ticks`() {
        val c = TickClock()
        run(c, 100, null)
        assertFalse(c.usingServerTicks)
    }

    @Test
    fun `pings stopping falls back`() {
        val c = TickClock()
        run(c, 80, 1)
        assertTrue(c.usingServerTicks)
        run(c, 50, null)
        assertFalse(c.usingServerTicks)
    }
}
