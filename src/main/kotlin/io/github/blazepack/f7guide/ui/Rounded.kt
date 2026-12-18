package io.github.blazepack.f7guide.ui

import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import io.github.blazepack.f7guide.boot.UiPipelines
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import org.joml.Vector2f
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Anti-aliased rounded rectangles, outlines, gradients and soft shadows for the GUI, drawn with a
 * signed-distance shader (pipelines in boot/UiPipelines.kt).
 *
 * Adapted from Odin (https://github.com/odtheking/Odin, RoundedRect.kt and RoundedRectRenderer.kt),
 * BSD-3-Clause; see licenses/Odin-BSD-3-Clause.txt.
 */
fun GuiGraphicsExtractor.roundedRect(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, radius: Float = 0f) =
    Rounded.emit(this, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), color, color, color, color, radius, 0f, false)

/** A vertical gradient (top colour to bottom colour). */
fun GuiGraphicsExtractor.roundedGradientV(x0: Number, y0: Number, x1: Number, y1: Number, top: Int, bottom: Int, radius: Float = 0f) =
    Rounded.emit(this, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), top, top, bottom, bottom, radius, 0f, false)

/** A horizontal gradient (left colour to right colour). */
fun GuiGraphicsExtractor.roundedGradientH(x0: Number, y0: Number, x1: Number, y1: Number, left: Int, right: Int, radius: Float = 0f) =
    Rounded.emit(this, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), left, right, right, left, radius, 0f, false)

fun GuiGraphicsExtractor.roundedOutline(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, width: Float, radius: Float = 0f) {
    if (width <= 0f) return
    Rounded.emit(this, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), color, color, color, color, radius, width, false)
}

fun GuiGraphicsExtractor.roundedShadow(x0: Number, y0: Number, x1: Number, y1: Number, color: Int, blur: Float, radius: Float = 0f) {
    if (blur <= 0f) return
    Rounded.emit(this, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), color, color, color, color, radius, blur, true)
}

fun GuiGraphicsExtractor.circle(cx: Number, cy: Number, radius: Float, color: Int) =
    roundedRect(cx.toFloat() - radius, cy.toFloat() - radius, cx.toFloat() + radius, cy.toFloat() + radius, color, radius)

object Rounded {
    private const val AA_PADDING = 2f
    private const val HALF_EXTENT_SCALE = 8f
    private const val RADIUS_SCALE = 4f
    private const val MAX_RADIUS = 255f / RADIUS_SCALE
    private const val ALPHA_MASK = 0xFF shl 24
    private val NO_TEXTURE: TextureSetup = TextureSetup.noTexture()

    private var cachedPose: Matrix3x2f? = null

    fun emit(
        g: GuiGraphicsExtractor,
        x0: Float, y0: Float, x1: Float, y1: Float,
        tl: Int, tr: Int, br: Int, bl: Int,
        radius: Float, edgeWidth: Float, shadow: Boolean,
    ) {
        if ((tl or tr or br or bl) and ALPHA_MASK == 0) return
        val left = min(x0, x1)
        val top = min(y0, y1)
        val right = max(x0, x1)
        val bottom = max(y0, y1)
        val halfW = (right - left) * 0.5f
        val halfH = (bottom - top) * 0.5f
        if (halfW <= 0f || halfH <= 0f) return

        val padding = AA_PADDING + if (shadow) edgeWidth else 0f
        val pose = snapshot(g.pose())
        val scissor = g.scissorStack.peek()
        val qx0 = floor(left - padding).toInt()
        val qy0 = floor(top - padding).toInt()
        val qx1 = ceil(right + padding).toInt()
        val qy1 = ceil(bottom + padding).toInt()
        val quad = transformOutward(ScreenRectangle(qx0, qy0, qx1 - qx0, qy1 - qy0), pose)
        val bounds = if (scissor != null) scissor.intersection(quad) else quad

        val r = (radius.coerceIn(0f, MAX_RADIUS) * RADIUS_SCALE).roundToInt().coerceIn(0, 255)
        val packed = r or (r shl 8)
        g.guiRenderState.addGuiElement(
            Element(
                pose, qx0.toFloat(), qy0.toFloat(), qx1.toFloat(), qy1.toFloat(),
                (left + right) * 0.5f, (top + bottom) * 0.5f,
                tl, tr, br, bl, fixed(halfW), fixed(halfH), packed, packed, edgeWidth,
                if (shadow) UiPipelines.ROUND_RECT_SHADOW else UiPipelines.ROUND_RECT, scissor, bounds,
            ),
        )
    }

    private val corner = Vector2f()

    /** Screen-space bounds of [r] after [pose] (Odin's Scissor.kt). */
    private fun transformOutward(r: ScreenRectangle, pose: Matrix3x2fc): ScreenRectangle {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for ((px, py) in listOf(r.left() to r.top(), r.right() to r.top(), r.right() to r.bottom(), r.left() to r.bottom())) {
            pose.transformPosition(px.toFloat(), py.toFloat(), corner)
            minX = min(minX, corner.x); maxX = max(maxX, corner.x)
            minY = min(minY, corner.y); maxY = max(maxY, corner.y)
        }
        val left = floor(minX).toInt()
        val top = floor(minY).toInt()
        return ScreenRectangle(left, top, ceil(maxX).toInt() - left, ceil(maxY).toInt() - top)
    }

    private fun snapshot(current: Matrix3x2fc): Matrix3x2f {
        val cached = cachedPose
        if (cached != null && cached.equals(current, 0f)) return cached
        return Matrix3x2f(current).also { cachedPose = it }
    }

    private fun fixed(v: Float): Int = (v * HALF_EXTENT_SCALE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())

    private class Element(
        private val pose: Matrix3x2fc,
        private val x0: Float, private val y0: Float, private val x1: Float, private val y1: Float,
        private val cx: Float, private val cy: Float,
        private val tl: Int, private val tr: Int, private val br: Int, private val bl: Int,
        private val halfW: Int, private val halfH: Int,
        private val radiiTop: Int, private val radiiBottom: Int,
        private val edgeWidth: Float,
        private val pipeline: RenderPipeline,
        private val scissorArea: ScreenRectangle?,
        private val bounds: ScreenRectangle?,
    ) : GuiElementRenderState {
        override fun pipeline() = pipeline
        override fun textureSetup(): TextureSetup = NO_TEXTURE
        override fun scissorArea() = scissorArea
        override fun bounds() = bounds

        override fun buildVertices(consumer: VertexConsumer) {
            vertex(consumer, x0, y0, tl)
            vertex(consumer, x0, y1, bl)
            vertex(consumer, x1, y1, br)
            vertex(consumer, x1, y0, tr)
        }

        private fun vertex(consumer: VertexConsumer, x: Float, y: Float, color: Int) {
            consumer.addVertexWith2DPose(pose, x, y)
                .setColor(color)
                .setUv(x - cx, y - cy)
                .setUv1(halfW, halfH)
                .setUv2(radiiTop, radiiBottom)
                .setLineWidth(edgeWidth)
        }
    }
}
