package io.github.blazepack.f7guide.boot

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.vertex.VertexFormat
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier

/**
 * Render pipelines for smooth, anti-aliased rounded rectangles and soft shadows in the GUI.
 *
 * They live in the loader because pipelines and their shaders (assets/f7guide/shaders) are wired
 * into Minecraft once; a live update can't bring new ones. The drawing code that uses them is in
 * the swappable guide (ui/Rounded.kt).
 *
 * Adapted from Odin (https://github.com/odtheking/Odin, CustomRenderPipelines.kt and
 * RoundedRectRenderer.kt), BSD-3-Clause; see licenses/Odin-BSD-3-Clause.txt.
 */
object UiPipelines {
    @JvmField
    val FORMAT: VertexFormat = VertexFormat.builder(0)
        .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
        .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
        .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
        .addAttribute(DefaultVertexFormat.UV1_SEMANTIC_NAME, GpuFormat.RG16_SINT)
        .addAttribute(DefaultVertexFormat.UV2_SEMANTIC_NAME, GpuFormat.RG16_SINT)
        .addAttribute(DefaultVertexFormat.LINE_WIDTH_SEMANTIC_NAME, GpuFormat.R32_FLOAT)
        .build()

    @JvmField
    val ROUND_RECT: RenderPipeline = roundRect("round_rect")

    @JvmField
    val ROUND_RECT_SHADOW: RenderPipeline = roundRect("round_rect_shadow")

    private fun roundRect(name: String): RenderPipeline = RenderPipelines.register(
        RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(Boot.MOD_ID, "pipeline/$name"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Boot.MOD_ID, "core/$name"))
            .withVertexShader(Identifier.fromNamespaceAndPath(Boot.MOD_ID, "core/round_rect"))
            .withVertexBinding(0, FORMAT)
            .build()
    )

    /** Touch the pipelines so they are registered during startup. */
    fun init() {
        ROUND_RECT.hashCode()
        ROUND_RECT_SHADOW.hashCode()
    }
}
