package io.github.blazepack.f7guide

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import io.github.blazepack.f7guide.core.BlockPos3
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.locale.Language
import net.minecraft.network.chat.FormattedText
import net.minecraft.util.LightCoordsUtil
import net.minecraft.world.phys.Vec3

/**
 * Draws the guide in the world: a box and a tall marker on your current target, dim boxes on
 * later targets, a floating label, and (opt-in) a line from you to the target.
 *
 * Everything is depth tested: nothing is drawn through walls. Line drawing follows Odin's
 * RenderUtils (BSD-3-Clause).
 */
object WorldRenderer {
    private const val CURRENT = 0xFF55FF55.toInt()
    private const val UPCOMING = 0xFFAAAAAA.toInt()
    private const val LINE = 0xFFFFFF55.toInt()
    /** Areas (e.g. where to dig down) get their own colour so they never look like a target block. */
    private const val AREA = 0xFF55FFFF.toInt()
    private const val BEAM_HEIGHT = 30.0

    fun render(context: LevelRenderContext) {
        if (!F7GuideMod.active) return
        val view = Guidance.view ?: return
        val current = view.current ?: return
        val guide = Guidance.guide

        if (F7GuideMod.config.showUpcoming) {
            for (step in view.upcoming.take(3)) {
                guide.positionOf(step)?.let { box(context, it, UPCOMING, 2f) }
            }
        }

        current.area?.let { area ->
            box(context, area.minX.toDouble(), area.minY.toDouble(), area.minZ.toDouble(),
                area.maxX + 1.0, area.maxY + 1.0, area.maxZ + 1.0, AREA, 4f)
            label(context, current.label, Vec3((area.minX + area.maxX + 1) / 2.0, area.maxY + 2.2, (area.minZ + area.maxZ + 1) / 2.0))
        }

        val pos = guide.positionOf(current) ?: return
        box(context, pos, CURRENT, 4f)
        val cx = pos.x + 0.5
        val cz = pos.z + 0.5
        lines(context, listOf(Vec3(cx, pos.y + 1.0, cz), Vec3(cx, pos.y + 1.0 + BEAM_HEIGHT, cz)), CURRENT, 3f)
        label(context, current.label, Vec3(cx, pos.y + 2.2, cz))

        if (F7GuideMod.config.lineToTarget) {
            val player = F7GuideMod.mc.player ?: return
            lines(context, listOf(Vec3(player.x, player.y + 0.1, player.z), Vec3(cx, pos.y + 0.5, cz)), LINE, 2f)
        }
    }

    private fun camera(): Vec3 = F7GuideMod.mc.gameRenderer.mainCamera().position()

    private fun box(context: LevelRenderContext, pos: BlockPos3, rgba: Int, width: Float) =
        box(context, pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(), pos.x + 1.0, pos.y + 1.0, pos.z + 1.0, rgba, width)

    private fun box(
        context: LevelRenderContext,
        minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double,
        rgba: Int, width: Float,
    ) {
        val cam = camera()
        val e = 0.02
        val x0 = (minX - e - cam.x).toFloat()
        val y0 = (minY - e - cam.y).toFloat()
        val z0 = (minZ - e - cam.z).toFloat()
        val x1 = (maxX + e - cam.x).toFloat()
        val y1 = (maxY + e - cam.y).toFloat()
        val z1 = (maxZ + e - cam.z).toFloat()
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.LINES) { pose, buffer ->
            line(pose, buffer, x0, y0, z0, x1, y0, z0, rgba, width)
            line(pose, buffer, x1, y0, z0, x1, y0, z1, rgba, width)
            line(pose, buffer, x1, y0, z1, x0, y0, z1, rgba, width)
            line(pose, buffer, x0, y0, z1, x0, y0, z0, rgba, width)
            line(pose, buffer, x0, y1, z0, x1, y1, z0, rgba, width)
            line(pose, buffer, x1, y1, z0, x1, y1, z1, rgba, width)
            line(pose, buffer, x1, y1, z1, x0, y1, z1, rgba, width)
            line(pose, buffer, x0, y1, z1, x0, y1, z0, rgba, width)
            line(pose, buffer, x0, y0, z0, x0, y1, z0, rgba, width)
            line(pose, buffer, x1, y0, z0, x1, y1, z0, rgba, width)
            line(pose, buffer, x1, y0, z1, x1, y1, z1, rgba, width)
            line(pose, buffer, x0, y0, z1, x0, y1, z1, rgba, width)
        }
    }

    private fun lines(context: LevelRenderContext, points: List<Vec3>, rgba: Int, width: Float) {
        if (points.size < 2) return
        val cam = camera()
        val rel = points.map { Triple((it.x - cam.x).toFloat(), (it.y - cam.y).toFloat(), (it.z - cam.z).toFloat()) }
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.LINES) { pose, buffer ->
            for (i in 0 until rel.size - 1) {
                val (ax, ay, az) = rel[i]
                val (bx, by, bz) = rel[i + 1]
                line(pose, buffer, ax, ay, az, bx, by, bz, rgba, width)
            }
        }
    }

    private fun line(
        pose: PoseStack.Pose, buffer: VertexConsumer,
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        rgba: Int, width: Float,
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        buffer.addVertex(pose, x0, y0, z0).setColor(rgba).setNormal(pose, dx, dy, dz).setLineWidth(width)
        buffer.addVertex(pose, x1, y1, z1).setColor(rgba).setNormal(pose, dx, dy, dz).setLineWidth(width)
    }

    private fun label(context: LevelRenderContext, text: String, pos: Vec3) {
        val mc = F7GuideMod.mc
        val scale = 0.025f * 1.5f
        val ordered = Language.getInstance().getVisualOrder(FormattedText.of(text))
        val x = -mc.font.width(text).toFloat() / 2f
        val poseStack = context.poseStack()
        poseStack.pushPose()
        poseStack.last().pose()
            .translate(pos.toVector3f())
            .translate(camera().toVector3f().negate())
            .rotate(mc.gameRenderer.mainCamera().rotation())
            .scale(scale, -scale, scale)
        context.submitNodeCollector().submitText(
            poseStack, x, 0f, ordered, true, Font.DisplayMode.POLYGON_OFFSET, LightCoordsUtil.FULL_BRIGHT, -1, 0, 0,
        )
        poseStack.popPose()
    }
}
