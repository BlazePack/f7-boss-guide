package io.github.blazepack.f7guide

import com.mojang.brigadier.CommandDispatcher
import io.github.blazepack.f7guide.boot.GuideModule
import io.github.blazepack.f7guide.core.Phase
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * What the loader talks to. The loader creates it by name, so this class name and its no-argument
 * constructor must stay as they are.
 */
class GuideModuleImpl : GuideModule {
    override fun start(version: String) = F7GuideMod.start(version)

    override fun stop() = F7GuideMod.stop()

    override fun exportState(): Map<String, String> = mapOf(
        "phase" to F7GuideMod.tracker.phase.name,
        "section" to F7GuideMod.tracker.section.toString(),
    )

    override fun importState(state: Map<String, String>) {
        val phase = state["phase"]?.let { name -> Phase.entries.firstOrNull { it.name == name } } ?: return
        if (phase == Phase.NONE) return
        F7GuideMod.forcePhase(phase, state["section"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1)
    }

    override fun onChat(text: String) = F7GuideMod.handleChat(text, simulated = false)
    override fun onClientTick() = F7GuideMod.onClientTick()
    override fun onServerPing() = TickSource.onServerPing()
    override fun onJoin() = F7GuideMod.onJoin()
    override fun onDisconnect() = F7GuideMod.onDisconnect()

    override fun renderHud(graphics: GuiGraphicsExtractor, delta: DeltaTracker) = GuideHud.render(graphics, delta)
    override fun renderWorld(context: LevelRenderContext) = WorldRenderer.render(context)

    override fun commands(): CommandDispatcher<FabricClientCommandSource> = Commands.dispatcher
}
