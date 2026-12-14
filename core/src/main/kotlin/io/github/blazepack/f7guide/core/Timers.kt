package io.github.blazepack.f7guide.core

/** Counts server ticks, not wall-clock time, so lag spikes do not drift the timers. */
class CountdownTimer {
    private var endTick: Long = -1

    val running: Boolean get() = endTick >= 0

    fun start(nowTick: Long, durationTicks: Long) {
        endTick = nowTick + durationTicks
    }

    fun stop() {
        endTick = -1
    }

    /** Ticks left, or null when not running or finished. */
    fun remaining(nowTick: Long): Long? =
        if (!running) null else (endTick - nowTick).takeIf { it > 0 }
}

/** Repeating timer, e.g. Goldor moving every 60 ticks (3 s) after his first line. */
class PeriodicTimer(private val periodTicks: Long) {
    private var startTick: Long = -1

    val running: Boolean get() = startTick >= 0

    fun start(nowTick: Long) {
        startTick = nowTick
    }

    fun stop() {
        startTick = -1
    }

    /** Ticks until the next beat (1..period), or null when not running. */
    fun untilNext(nowTick: Long): Long? {
        if (!running) return null
        val elapsed = (nowTick - startTick).coerceAtLeast(0)
        return periodTicks - (elapsed % periodTicks)
    }
}
