package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.Phase
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.GuiGraphicsExtractor

/** Temporary on-screen readout of the tracker state. Replaced by the real guide HUD in Milestone 2. */
object DebugHud {
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val GOLD = 0xFFFFAA00.toInt()

    fun render(graphics: GuiGraphicsExtractor, @Suppress("UNUSED_PARAMETER") delta: DeltaTracker) {
        if (!F7GuideMod.config.debugHud || !F7GuideMod.active) return
        val tracker = F7GuideMod.tracker
        if (tracker.phase == Phase.NONE) return
        val font = F7GuideMod.mc.font
        val now = TickSource.now
        val ctx = F7GuideMod.context

        val lines = buildList {
            add("F7 Guide: ${tracker.phase.label}")
            add("${ctx.effectiveFloor ?: "?"} · ${ctx.myClass(F7GuideMod.myName())}" +
                (if (F7GuideMod.config.testMode) " · TEST" else "") +
                (if (Recorder.active) " · REC" else ""))
            if (tracker.section > 0) {
                add("Section ${tracker.section}: ${tracker.sectionDone}/${tracker.sectionTotal}" +
                    if (tracker.gateDestroyed) " (gate open)" else "")
            }
            tracker.goldorTicks.untilNext(now)?.let { add("Goldor moves in ${"%.1f".format(it / 20.0)}s") }
            tracker.stormPadTimer.remaining(now)?.let { add("Pad: ${"%.1f".format(it / 20.0)}s") }
            tracker.necronTimer.remaining(now)?.let { add("Necron: ${"%.1f".format(it / 20.0)}s") }
            if (tracker.phase == Phase.WITHER_KING) add("Dragons killed: ${tracker.dragonsKilled}")
        }

        lines.forEachIndexed { i, line ->
            graphics.text(font, line, 4, 4 + i * 10, if (i == 0) GOLD else WHITE, true)
        }
    }
}
