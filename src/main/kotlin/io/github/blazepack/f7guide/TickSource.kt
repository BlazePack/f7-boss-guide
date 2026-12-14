package io.github.blazepack.f7guide

/**
 * Server ticks when the server sends a ping every tick (Hypixel does), client ticks otherwise.
 * Practice servers may not send pings, so we fall back after 2 seconds without one.
 */
object TickSource {
    @Volatile
    private var serverTicks = 0L
    private var clientTicks = 0L
    private var lastPingClientTick = Long.MIN_VALUE / 2

    @JvmStatic
    fun onServerPing() {
        serverTicks++
        lastPingClientTick = clientTicks
    }

    fun onClientTick() {
        clientTicks++
    }

    val usingServerTicks: Boolean get() = clientTicks - lastPingClientTick <= 40

    /**
     * The tick used by every timer. Switching sources mid-fight would jump the value,
     * so the mod resets timers when the source changes (see [F7GuideMod]).
     */
    val now: Long get() = if (usingServerTicks) serverTicks else clientTicks
}
