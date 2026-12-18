package io.github.blazepack.f7guide.boot

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.renderpearl.api.pipeline.BlendFunction
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.CompareOp
import com.mojang.renderpearl.api.pipeline.DepthStencilState
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.rendertype.LayeringTransform
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.resources.Identifier

/**
 * See-through, depth-tested quads for filling the blocks to mine.
 *
 * Vanilla's debugFilledBox() is a triangle-strip render type, so plain quads sent to it come out
 * as broken triangles; this pipeline takes quads (4 vertices per face). It lives in the loader
 * because pipelines are wired into Minecraft once; a live update can't bring new ones.
 *
 * Adapted from Odin (https://github.com/odtheking/Odin, CustomRenderPipelines.kt and
 * CustomRenderType.kt), BSD-3-Clause; see licenses/Odin-BSD-3-Clause.txt.
 */
object WorldPipelines {
    @JvmField
    val QUADS_TRANSLUCENT_PIPELINE: RenderPipeline = RenderPipelines.register(
        RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withDepthStencilState(DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
            .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withLocation(Identifier.fromNamespaceAndPath(Boot.MOD_ID, "pipeline/quads_translucent"))
            .build()
    )

    @JvmField
    val QUADS_TRANSLUCENT: RenderType = RenderType.create(
        "f7guide_quads_translucent",
        RenderSetup.builder(QUADS_TRANSLUCENT_PIPELINE)
            .setOitPipelines(RenderPipelines.OIT_DEBUG_FILLED_BOX)
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
            .sortOnUpload()
            .createRenderSetup()
    )

    /** Touch the pipeline so it is registered during startup. */
    fun init() {
        QUADS_TRANSLUCENT.hashCode()
    }
}
