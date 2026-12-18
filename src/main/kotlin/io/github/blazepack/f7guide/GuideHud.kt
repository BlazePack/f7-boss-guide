package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.Phase
import io.github.blazepack.f7guide.core.StepAction
import io.github.blazepack.f7guide.core.StratStep
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.GuiGraphicsExtractor

/** The per-class checklist in the top-left corner: now, next, then. */
object GuideHud {
    private const val GOLD = 0xFFFFAA00.toInt()
    private const val GREEN = 0xFF55FF55.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val GRAY = 0xFFAAAAAA.toInt()

    fun render(graphics: GuiGraphicsExtractor, delta: DeltaTracker) {
        if (F7GuideMod.config.debugHud) DebugHud.render(graphics, delta)
        DungeonHud.render(graphics)
        if (!F7GuideMod.active) return
        val view = Guidance.view ?: return
        val font = F7GuideMod.mc.font
        val x = 4
        var y = if (F7GuideMod.config.debugHud) 90 else if (DungeonHud.visible() && !DungeonHud.moved()) 6 + DungeonHud.HEIGHT + 6 else 4

        val where = if (view.phase == Phase.TERMINALS) "${view.phase.label} · S${view.section}" else view.phase.label
        graphics.text(font, "F7 Guide · ${view.clazz.name.lowercase().replaceFirstChar { it.uppercase() }} · $where", x, y, GOLD, true)
        y += 12

        val current = view.current
        if (current == null) {
            graphics.text(font, "✔ Your part is done here", x, y, GREEN, true)
            return
        }
        graphics.text(font, "▶ " + describe(current), x, y, WHITE, true)
        y += 11
        for (step in view.upcoming.take(3)) {
            graphics.text(font, "  then " + describe(step), x, y, GRAY, true)
            y += 10
        }
    }

    private fun describe(step: StratStep): String = when (step.action) {
        StepAction.LEAP -> step.label + (Guidance.leapTargetName(step)?.let { " ($it)" } ?: "")
        StepAction.OBJECTIVE, StepAction.GOTO -> step.label + distanceText(step)
        StepAction.HOLD -> {
            val parts = buildList {
                if (step.leaps > 0) add("leaps ${minOf(Guidance.guide.leapsToMe, step.leaps)}/${step.leaps}")
                if (step.crystalRounds > 0) add("crystals ${minOf(F7GuideMod.tracker.crystalRounds, step.crystalRounds)}/${step.crystalRounds}")
            }
            "${step.label} · ${parts.joinToString(" or ")}${distanceText(step)}"
        }
        else -> step.label
    }

    private fun distanceText(step: StratStep): String {
        val pos = Guidance.guide.positionOf(step) ?: return ""
        val p = F7GuideMod.mc.player ?: return ""
        return " · %.0fm".format(Math.sqrt(pos.distSq(p.x, p.y, p.z)))
    }
}
