package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.TickClock

/** Mod-side holder for the [TickClock]; the ping mixin calls in from the network handler. */
object TickSource {
    private val clock = TickClock()

    @JvmStatic
    fun onServerPing() = synchronized(clock) { clock.onServerPing() }

    fun onClientTick() = synchronized(clock) { clock.onClientTick() }

    val usingServerTicks: Boolean get() = synchronized(clock) { clock.usingServerTicks }

    /**
     * The tick used by every timer. Switching sources mid-fight would jump the value,
     * so the mod resets timers when the source changes (see [F7GuideMod]).
     */
    val now: Long get() = synchronized(clock) { clock.now }
}
