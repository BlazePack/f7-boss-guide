package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.BossEvent
import io.github.blazepack.f7guide.core.BossTracker
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.ObjectiveTable
import io.github.blazepack.f7guide.core.Phase
import io.github.blazepack.f7guide.core.RecordEntry
import io.github.blazepack.f7guide.core.RunContext
import io.github.blazepack.f7guide.gear.GearSheets
import io.github.blazepack.f7guide.gear.ItemScanner
import net.minecraft.client.Minecraft
import org.slf4j.LoggerFactory
import java.util.Locale

/**
 * The guide. This mod only reads chat, ticks and world state and only draws on screen.
 * It never clicks, moves, swaps items or sends packets for the player. See README "Rules".
 *
 * Fabric's entry point is the loader in `boot`, which forwards events here through
 * [GuideModuleImpl]; everything outside `boot` and `mixin` can be replaced live by `/f7guide update`.
 */
object F7GuideMod {
    const val MOD_ID = "f7guide"
    val logger = LoggerFactory.getLogger(MOD_ID)
    val mc: Minecraft get() = Minecraft.getInstance()

    lateinit var config: Config
        private set
    val tracker = BossTracker()
    val context = RunContext()
    lateinit var objectives: ObjectiveTable
        private set

    /** Version of this code (changes after a live update). */
    var version: String = "?"
        private set

    private var clientTick = 0L

    /** A screen to open on the next tick (opening one from a chat command would be closed by the chat screen). */
    var pendingScreen: (() -> Unit)? = null
    private var lastTickSourceServer = false

    /** On Hypixel, or anywhere when test mode is on. */
    val active: Boolean
        get() = config.testMode || (mc.currentServer?.ip?.lowercase(Locale.ROOT)?.contains("hypixel") == true)

    fun start(version: String) {
        this.version = version
        config = Config.load()
        objectives = WorldReader.loadObjectives()
        Guidance.init()
        GearSheets.reload()
        ItemScanner.load()
        applyOverrides()
        Commands.build()
        logger.info("F7 Boss Guide {} started ({} objectives)", version, objectives.all.size)
    }

    fun stop() {
        Recorder.stop()
        ItemScanner.save()
    }

    fun onJoin() {
        resetRun()
        context.reset()
    }

    fun onDisconnect() {
        Recorder.stop()
        ItemScanner.save()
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

    fun onClientTick() {
        TickSource.onClientTick()
        clientTick++
        pendingScreen?.let { open ->
            pendingScreen = null
            open()
        }
        ItemScanner.onClientTick()
        if (!active) return

        // If the tick source changes (server pings start or stop), running timers would jump.
        val server = TickSource.usingServerTicks
        if (server != lastTickSourceServer) {
            lastTickSourceServer = server
            tracker.goldorTicks.stop()
            tracker.stormPadTimer.stop()
            tracker.necronTimer.stop()
        }

        // Entering the F7/M7 boss room starts the guide right away, before (or without) Maxor's line.
        // Only above y=210, where nothing but the Maxor platform is in a Floor 7 run.
        val me = mc.player
        if (tracker.phase == Phase.NONE && context.isFloor7 && me != null && me.y > BOSS_ROOM_MIN_Y) {
            tracker.masterMode = context.isMasterMode
            tracker.syncFromY(me.y).forEach(::onBossEvent)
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

    private const val BOSS_ROOM_MIN_Y = 210.0

    fun myName(): String = mc.player?.gameProfile?.name() ?: ""

    fun statusText(): String = buildString {
        append("version=").append(version)
        append(", active=").append(active)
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
