package io.github.blazepack.f7guide.core

/**
 * Picks the tick source for timers. Hypixel sends a ping packet every server tick, so counting
 * pings gives lag-proof timers. Some servers ping far less often (a practice server was measured
 * at roughly one ping per 10 ticks), which would make every timer run 10x slow. So server ticks
 * are only trusted while pings keep pace with client ticks over the last [WINDOW] client ticks.
 */
class TickClock {
    private var serverTicks = 0L
    private var clientTicks = 0L

    private var windowStartClient = 0L
    private var windowPings = 0
    private var lastPingClient = Long.MIN_VALUE / 2

    /** Result of the last full window; starts false until one window proves the server pings every tick. */
    var usingServerTicks: Boolean = false
        private set

    fun onServerPing() {
        serverTicks++
        windowPings++
        lastPingClient = clientTicks
    }

    fun onClientTick() {
        clientTicks++
        if (clientTicks - windowStartClient >= WINDOW) {
            usingServerTicks = windowPings >= WINDOW * MIN_RATIO
            windowStartClient = clientTicks
            windowPings = 0
        }
        // Pings stopped entirely (e.g. left the server): fall back right away.
        if (clientTicks - lastPingClient > WINDOW) usingServerTicks = false
    }

    val now: Long get() = if (usingServerTicks) serverTicks else clientTicks

    companion object {
        const val WINDOW = 40
        /** Lag can drop a few client ticks' worth of pings; 75% still counts as "every tick". */
        const val MIN_RATIO = 0.75
    }
}
