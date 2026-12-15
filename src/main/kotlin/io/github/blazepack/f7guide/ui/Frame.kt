package io.github.blazepack.f7guide.ui

import io.github.blazepack.f7guide.F7GuideMod
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.math.min

/**
 * One pass over a screen's layout. The same layout code runs twice: to draw (with [g]) and, when
 * the mouse is clicked, to find what is under the pointer (with no [g]). Clicks therefore never
 * depend on what happened to be drawn last frame.
 */
class Frame(private val g: GuiGraphicsExtractor?, val mx: Int, val my: Int) {
    val painting: Boolean get() = g != null
    val font: Font get() = F7GuideMod.mc.font

    class Hit(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val action: () -> Unit)

    val hits = mutableListOf<Hit>()
    private val clips = ArrayDeque<IntArray>()
    private val deferred = mutableListOf<(GuiGraphicsExtractor) -> Unit>()

    // -------------------------------------------------------------- geometry

    private fun clipped(x0: Int, y0: Int, x1: Int, y1: Int): IntArray? {
        val c = clips.lastOrNull() ?: return intArrayOf(x0, y0, x1, y1)
        val r = intArrayOf(max(x0, c[0]), max(y0, c[1]), min(x1, c[2]), min(y1, c[3]))
        return if (r[0] < r[2] && r[1] < r[3]) r else null
    }

    /** Mouse inside the box (and inside the current clip). */
    fun hover(x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        val r = clipped(x0, y0, x1, y1) ?: return false
        return mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3]
    }

    /** Makes the box clickable. Later boxes win over earlier ones. */
    fun onClick(x0: Int, y0: Int, x1: Int, y1: Int, action: () -> Unit) {
        val r = clipped(x0, y0, x1, y1) ?: return
        hits += Hit(r[0], r[1], r[2], r[3], action)
    }

    fun clip(x0: Int, y0: Int, x1: Int, y1: Int, block: () -> Unit) {
        clips.addLast(intArrayOf(x0, y0, x1, y1))
        g?.enableScissor(x0, y0, x1, y1)
        try {
            block()
        } finally {
            g?.disableScissor()
            clips.removeLast()
        }
    }

    // -------------------------------------------------------------- drawing (no-ops when not painting)

    fun rect(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, radius: Float = 0f) {
        g?.roundedRect(x0, y0, x1, y1, color, radius)
    }

    fun gradientV(x0: Number, y0: Number, x1: Number, y1: Number, top: Int, bottom: Int, radius: Float = 0f) {
        g?.roundedGradientV(x0, y0, x1, y1, top, bottom, radius)
    }

    fun gradientH(x0: Number, y0: Number, x1: Number, y1: Number, left: Int, right: Int, radius: Float = 0f) {
        g?.roundedGradientH(x0, y0, x1, y1, left, right, radius)
    }

    fun outline(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, width: Float = 1f, radius: Float = 0f) {
        g?.roundedOutline(x0, y0, x1, y1, color, width, radius)
    }

    fun shadow(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, blur: Float, radius: Float = 0f) {
        g?.roundedShadow(x0, y0, x1, y1, color, blur, radius)
    }

    fun circle(cx: Number, cy: Number, radius: Float, color: Int) {
        g?.circle(cx, cy, radius, color)
    }

    fun text(s: String, x: Int, y: Int, color: Int, shadow: Boolean = false) {
        g?.text(font, s, x, y, color, shadow)
    }

    fun textCentered(s: String, cx: Int, y: Int, color: Int) = text(s, cx - width(s) / 2, y, color)

    fun textScaled(s: String, x: Float, y: Float, scale: Float, color: Int) {
        val gg = g ?: return
        gg.pose().pushMatrix()
        gg.pose().translate(x, y)
        gg.pose().scale(scale, scale)
        gg.text(font, s, 0, 0, color, false)
        gg.pose().popMatrix()
    }

    fun item(stack: ItemStack, x: Int, y: Int, scale: Float = 1f) {
        val gg = g ?: return
        if (scale == 1f) {
            gg.item(stack, x, y)
            return
        }
        gg.pose().pushMatrix()
        gg.pose().translate(x.toFloat(), y.toFloat())
        gg.pose().scale(scale, scale)
        gg.item(stack, 0, 0)
        gg.pose().popMatrix()
    }

    /** Draw on top of everything else, after the main pass (tooltips). */
    fun overlay(draw: (GuiGraphicsExtractor) -> Unit) {
        if (g != null) deferred += draw
    }

    fun flush() {
        val gg = g ?: return
        if (deferred.isEmpty()) return
        gg.nextStratum()
        deferred.forEach { it(gg) }
        deferred.clear()
    }

    // -------------------------------------------------------------- text helpers

    fun width(s: String) = font.width(s)

    fun ellipsize(s: String, max: Int): String {
        if (width(s) <= max) return s
        var t = s
        while (t.isNotEmpty() && width("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    fun wrap(s: String, max: Int): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in s.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (width(next) > max && line.isNotEmpty()) {
                out += line
                line = word
            } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }
}

/** Colour helpers. Colours are ARGB ints. */
object Colors {
    fun alpha(color: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (color and 0xFFFFFF)

    fun alpha(color: Int, a: Float): Int = alpha(color, (a * 255).toInt())

    fun lerp(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val x = (a ushr shift) and 0xFF
            val y = (b ushr shift) and 0xFF
            return (x + (y - x) * k).toInt() and 0xFF
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
