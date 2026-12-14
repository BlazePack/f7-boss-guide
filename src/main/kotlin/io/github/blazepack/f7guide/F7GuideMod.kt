package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.BossEvent
import io.github.blazepack.f7guide.core.BossTracker
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.ObjectiveTable
import io.github.blazepack.f7guide.core.Phase
import io.github.blazepack.f7guide.core.RecordEntry
import io.github.blazepack.f7guide.core.RunContext
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory
import java.util.Locale

/**
 * Entry point. This mod only reads chat, ticks and world state and only draws on screen.
 * It never clicks, moves, swaps items or sends packets for the player. See README "Rules".
 */
object F7GuideMod : ClientModInitializer {
    const val MOD_ID = "f7guide"
    val logger = LoggerFactory.getLogger(MOD_ID)
    val mc: Minecraft get() = Minecraft.getInstance()

    lateinit var config: Config
        private set
    val tracker = BossTracker()
    val context = RunContext()
    lateinit var objectives: ObjectiveTable
        private set

    private var clientTick = 0L
    private var lastTickSourceServer = false

    /** On Hypixel, or anywhere when test mode is on. */
    val active: Boolean
        get() = config.testMode || (mc.currentServer?.ip?.lowercase(Locale.ROOT)?.contains("hypixel") == true)

    override fun onInitializeClient() {
        config = Config.load()
        objectives = WorldReader.loadObjectives()
        Guidance.init()
        applyOverrides()

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (!overlay) handleChat(message.string, simulated = false)
        }

        ClientTickEvents.END_CLIENT_TICK.register { _ -> onClientTick() }

        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            resetRun()
            context.reset()
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> Recorder.stop() }

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.SLEEP,
            Identifier.fromNamespaceAndPath(MOD_ID, "guide_hud"),
            GuideHud::render,
        )
        WorldRenderer.register()

        Commands.register()
        logger.info("F7 Boss Guide loaded ({} objectives)", objectives.all.size)
    }

    fun handleChat(line: String, simulated: Boolean) {
        if (!active && !simulated) return
        val now = TickSource.now
        if (Recorder.active) Recorder.write(RecordEntry.Chat(now, if (simulated) "[SIM] $line" else line))

        val wasIdle = tracker.phase == Phase.NONE
        context.floor?.let { tracker.masterMode = context.isMasterMode }
        val events = tracker.onChat(line, now)
        if (wasIdle && tracker.phase == Phase.MAXOR && config.recordRuns && !Recorder.active) {
            Recorder.start("boss start")
        }
        events.forEach(::onBossEvent)
    }

    private fun onBossEvent(event: BossEvent) {
        logger.info("[boss] {} (phase={}, section={})", event, tracker.phase, tracker.section)
        Guidance.onBossEvent(event)
        if (event is BossEvent.PhaseChanged && event.to == Phase.DONE && Recorder.active) {
            mc.execute { Recorder.stop()?.let { logger.info("Saved recording {}", it) } }
        }
    }

    private fun onClientTick() {
        TickSource.onClientTick()
        clientTick++
        if (!active) return

        // If the tick source changes (server pings start or stop), running timers would jump.
        val server = TickSource.usingServerTicks
        if (server != lastTickSourceServer) {
            lastTickSourceServer = server
            tracker.goldorTicks.stop()
            tracker.stormPadTimer.stop()
            tracker.necronTimer.stop()
        }

        Guidance.tick()

        if (clientTick % 20 == 0L) {
            context.updateScoreboard(WorldReader.sidebarLines())
            context.updateTabList(WorldReader.tabLines())
            val player = mc.player
            if (player != null && Recorder.active) {
                Recorder.write(RecordEntry.Pos(TickSource.now, player.x, player.y, player.z))
            }
        }
    }

    fun resetRun() {
        tracker.reset()
        Guidance.reset()
    }

    fun forcePhase(phase: Phase, section: Int) {
        tracker.forcePhase(phase, section).forEach(::onBossEvent)
        if (Recorder.active) Recorder.write(RecordEntry.Note(TickSource.now, "forced phase ${phase.name} section $section"))
    }

    fun applyOverrides() {
        context.classOverride = config.classOverride?.let { DungeonClass.parse(it) }?.takeIf { it != DungeonClass.UNKNOWN }
        context.floorOverride = config.floorOverride
    }

    fun myName(): String = mc.player?.gameProfile?.name() ?: ""

    fun statusText(): String = buildString {
        append("active=").append(active)
        append(", testMode=").append(config.testMode)
        append(", server=").append(mc.currentServer?.ip ?: "singleplayer")
        append("\nfloor=").append(context.effectiveFloor ?: "?")
        append(", class=").append(context.myClass(myName()))
        append(", party=").append(context.party().size)
        append("\nphase=").append(tracker.phase.label)
        if (tracker.section > 0) append(", section=${tracker.section} (${tracker.sectionDone}/${tracker.sectionTotal})")
        append("\nticks=").append(if (TickSource.usingServerTicks) "server" else "client")
        append(", recording=").append(Recorder.file?.fileName ?: "off")
    }

    fun positionText(): String {
        val p = mc.player ?: return "No player."
        val nearest = objectives.nearest(p.x, p.y, p.z)
        val dist = nearest?.let { Math.sqrt(it.pos.distSq(p.x, p.y, p.z)) }
        return "You: %.1f, %.1f, %.1f".format(p.x, p.y, p.z) +
            (nearest?.let { "\nNearest objective: ${it.id} at ${it.pos} (%.1f blocks)".format(dist) } ?: "")
    }
}
