package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.gear.GearScreen
import io.github.blazepack.f7guide.ui.Colors.alpha
import io.github.blazepack.f7guide.ui.circle
import io.github.blazepack.f7guide.ui.roundedGradientH
import io.github.blazepack.f7guide.ui.roundedOutline
import io.github.blazepack.f7guide.ui.roundedRect
import io.github.blazepack.f7guide.ui.roundedShadow
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * A small card in the top-left corner while you're inside an F7 or M7 run: which floor, and which
 * class you're playing. Hidden everywhere else.
 */
object DungeonHud {
    const val HEIGHT = 34

    /** True while the card is on screen, so the guide panel can sit under it. */
    fun visible(): Boolean {
        if (!F7GuideMod.config.dungeonHud || !F7GuideMod.active) return false
        val ctx = F7GuideMod.context
        return ctx.isFloor7 && (ctx.inDungeon || ctx.floorOverride != null)
    }

    /** Moved by the player (/f7guide dungeonhud move)? Otherwise it sits top-left. */
    fun moved(): Boolean = F7GuideMod.config.dungeonHudX != null && F7GuideMod.config.dungeonHudY != null

    fun width(floor: String, clazz: DungeonClass): Int {
        val font = F7GuideMod.mc.font
        return maxOf(font.width(floorText(floor)), font.width(classText(clazz)) + 9) + 46
    }

    /** Top-left corner on screen, kept inside it. */
    fun position(w: Int): Pair<Int, Int> {
        val win = F7GuideMod.mc.window
        val c = F7GuideMod.config
        val x = (c.dungeonHudX ?: 6).coerceIn(0, maxOf(0, win.guiScaledWidth - w))
        val y = (c.dungeonHudY ?: 6).coerceIn(0, maxOf(0, win.guiScaledHeight - HEIGHT))
        return x to y
    }

    private fun floorText(floor: String) = if (floor.startsWith("M")) "Master Mode 7" else "Floor 7"
    private fun classText(clazz: DungeonClass) =
        if (clazz != DungeonClass.UNKNOWN) clazz.name.lowercase().replaceFirstChar { it.uppercase() } else "Class not picked yet"

    fun render(g: GuiGraphicsExtractor) {
        if (!visible() || F7GuideMod.mc.gui.screen() is HudEditScreen) return
        val ctx = F7GuideMod.context
        val floor = ctx.effectiveFloor ?: return
        val clazz = ctx.myClass(F7GuideMod.myName())
        val w = width(floor, clazz)
        val (x, y) = position(w)
        draw(g, x, y, floor, clazz)
    }

    fun draw(g: GuiGraphicsExtractor, x: Int, y: Int, floor: String, clazz: DungeonClass) {
        val font = F7GuideMod.mc.font
        val known = clazz != DungeonClass.UNKNOWN
        val accent = if (known) GearScreen.accent(clazz) else 0xFF94A3B8.toInt()
        val floorText = floorText(floor)
        val classText = classText(clazz)
        val w = width(floor, clazz)
        val h = HEIGHT

        g.roundedShadow(x, y, x + w, y + h, 0x66000000, 8f, 8f)
        g.roundedRect(x, y, x + w, y + h, 0xE6121620.toInt(), 8f)
        g.roundedGradientH(x, y, x + w, y + h, alpha(accent, 0x30), alpha(accent, 0x00), 8f)
        g.roundedOutline(x, y, x + w, y + h, alpha(accent, 0x55), 1f, 8f)

        // Floor badge
        val badge = floor.uppercase()
        g.circle(x + 17, y + 17, 11f, alpha(accent, 0x40))
        g.text(font, badge, x + 17 - font.width(badge) / 2, y + 13, 0xFFFFFFFF.toInt(), false)

        g.text(font, floorText, x + 34, y + 7, 0xFFE9EDF5.toInt(), false)
        g.circle(x + 37, y + 23.5f, 2.5f, accent)
        g.text(font, classText, x + 43, y + 20, if (known) accent else 0xFF8C95A8.toInt(), false)
    }
}
