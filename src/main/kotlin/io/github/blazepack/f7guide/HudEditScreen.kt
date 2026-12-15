package io.github.blazepack.f7guide

import com.mojang.blaze3d.platform.InputConstants
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.gear.GearScreen
import io.github.blazepack.f7guide.ui.roundedOutline
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * Move the floor + class card: press on it, drag, and let go to drop it.
 * Arrow keys nudge it by a pixel, R puts it back top-left, Esc closes. Saved on every drop.
 */
class HudEditScreen : Screen(Component.literal("Move dungeon card")) {
    private var held = false
    private var grabX = 0
    private var grabY = 0

    private fun sample(): Pair<String, DungeonClass> {
        val ctx = F7GuideMod.context
        val floor = ctx.effectiveFloor?.takeIf { ctx.isFloor7 } ?: "M7"
        val clazz = ctx.myClass(F7GuideMod.myName()).takeIf { it != DungeonClass.UNKNOWN }
            ?: GearScreen.favorite() ?: DungeonClass.UNKNOWN
        return floor to clazz
    }

    override fun isPauseScreen() = false

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val (floor, clazz) = sample()
        val w = DungeonHud.width(floor, clazz)
        if (held) {
            F7GuideMod.config.dungeonHudX = mouseX - grabX
            F7GuideMod.config.dungeonHudY = mouseY - grabY
        }
        val (x, y) = DungeonHud.position(w)
        DungeonHud.draw(graphics, x, y, floor, clazz)
        val over = mouseX in x until x + w && mouseY in y until y + DungeonHud.HEIGHT
        if (held || over) graphics.roundedOutline(x - 1, y - 1, x + w + 1, y + DungeonHud.HEIGHT + 1, if (held) 0xFFFFFFFF.toInt() else 0x88FFFFFF.toInt(), 1f, 9f)

        val lines = listOf(
            if (held) "Let go to drop it here" else "Drag the card to move it",
            "Arrow keys: nudge  -  R: reset to top-left  -  Esc: done",
        )
        lines.forEachIndexed { i, l ->
            val font = F7GuideMod.mc.font
            val tw = font.width(l)
            graphics.text(font, l, (width - tw) / 2, height / 2 - 10 + i * 12, if (i == 0) 0xFFFFFFFF.toInt() else 0xFFA0A8B8.toInt(), true)
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick)
        val (floor, clazz) = sample()
        val w = DungeonHud.width(floor, clazz)
        val (x, y) = DungeonHud.position(w)
        val mx = event.x().toInt()
        val my = event.y().toInt()
        if (mx in x until x + w && my in y until y + DungeonHud.HEIGHT) {
            held = true
            grabX = mx - x
            grabY = my - y
        }
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (held && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            held = false
            val (floor, clazz) = sample()
            val (x, y) = DungeonHud.position(DungeonHud.width(floor, clazz))
            save(x, y)
            return true
        }
        return super.mouseReleased(event)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val c = F7GuideMod.config
        val (floor, clazz) = sample()
        val (x, y) = DungeonHud.position(DungeonHud.width(floor, clazz))
        when (event.key()) {
            InputConstants.KEY_LEFT -> save(x - 1, y)
            InputConstants.KEY_RIGHT -> save(x + 1, y)
            InputConstants.KEY_UP -> save(x, y - 1)
            InputConstants.KEY_DOWN -> save(x, y + 1)
            InputConstants.KEY_R -> {
                held = false
                c.dungeonHudX = null
                c.dungeonHudY = null
                c.save()
            }
            else -> return super.keyPressed(event)
        }
        return true
    }

    private fun save(x: Int, y: Int) {
        F7GuideMod.config.dungeonHudX = x
        F7GuideMod.config.dungeonHudY = y
        F7GuideMod.config.save()
    }

    override fun removed() {
        if (held) {
            held = false
            F7GuideMod.config.save()
        }
        super.removed()
    }
}
