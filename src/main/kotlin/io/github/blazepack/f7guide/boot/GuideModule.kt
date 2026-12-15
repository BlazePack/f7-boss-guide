package io.github.blazepack.f7guide.boot

import com.mojang.brigadier.CommandDispatcher
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * The line between the loader (this `boot` package and the mixins, loaded once by Fabric) and the
 * guide itself (everything else, swappable while the game runs with `/f7guide update`).
 *
 * The loader owns every Fabric registration and forwards each event to the current module, so a
 * new module can replace the old one without anything left pointing at old code.
 *
 * Changing this interface, anything else in `boot`, the mixins or fabric.mod.json makes the next
 * update a restart-only one (see [ShellCheck]). Keep it small and stable.
 */
interface GuideModule {
    /** Load config and data. Called once, before any event. [version] is the version of this module's code. */
    fun start(version: String)

    /** Release files and anything else the module holds. No more events arrive after this. */
    fun stop()

    /** A little state (boss phase etc.) to hand to the next module on a live update. */
    fun exportState(): Map<String, String>
    fun importState(state: Map<String, String>)

    fun onChat(text: String)
    fun onClientTick()
    fun onServerPing()
    fun onJoin()
    fun onDisconnect()

    fun renderHud(graphics: GuiGraphicsExtractor, delta: DeltaTracker)
    fun renderWorld(context: LevelRenderContext)

    /** The module's own `/f7guide ...` command tree, rooted at the literal "f7guide". */
    fun commands(): CommandDispatcher<FabricClientCommandSource>
}
