package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.BossEvent
import io.github.blazepack.f7guide.core.DataLoader
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.Guide
import io.github.blazepack.f7guide.core.GuideView
import io.github.blazepack.f7guide.core.HoldUntil
import io.github.blazepack.f7guide.core.ObjectiveProgress
import io.github.blazepack.f7guide.core.Phase
import io.github.blazepack.f7guide.core.StepAction
import io.github.blazepack.f7guide.core.StratPack
import io.github.blazepack.f7guide.core.StratStep
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files

/**
 * Glue between the tracker and the guide: resolves who finished what, recomputes
 * "your next step" every tick and fires alerts when it changes.
 */
object Guidance {
    lateinit var progress: ObjectiveProgress
        private set
    lateinit var guide: Guide
        private set

    @Volatile
    var view: GuideView? = null
        private set
    private var lastStepKey: String? = null

    /** Put your own pack here to override the built-in one (same format as assets/f7guide/strats/default.json). */
    private val userPackPath get() = FabricLoader.getInstance().configDir.resolve("f7guide-strat.json")

    fun init() {
        progress = ObjectiveProgress(F7GuideMod.objectives)
        guide = Guide(loadPack(), F7GuideMod.objectives)
        applyConfig()
    }

    fun applyConfig() {
        guide.holdUntil = HoldUntil.entries.firstOrNull { it.name.equals(F7GuideMod.config.holdUntil, ignoreCase = true) }
            ?: HoldUntil.LEAPS
    }

    fun loadPack(): StratPack {
        val path = userPackPath
        if (Files.exists(path)) {
            try {
                return Files.newBufferedReader(path).use(DataLoader::stratPack).also {
                    F7GuideMod.logger.info("Loaded strat pack '{}' from {}", it.name, path)
                }
            } catch (e: Exception) {
                F7GuideMod.logger.warn("Bad strat pack at {}, using the default", path, e)
            }
        }
        val stream = Guidance::class.java.getResourceAsStream("/assets/f7guide/strats/default.json")
            ?: error("default strat pack missing from the jar")
        return stream.reader().use(DataLoader::stratPack)
    }

    fun reloadPack(): String {
        guide.pack = loadPack()
        guide.reset()
        lastStepKey = null
        return guide.pack.name
    }

    fun reset() {
        progress.reset()
        guide.reset()
        leapWatch.clear()
        view = null
        lastStepKey = null
    }

    fun onBossEvent(event: BossEvent) {
        when (event) {
            is BossEvent.ObjectiveCompleted -> {
                val player = F7GuideMod.mc.level?.players()?.firstOrNull { it.gameProfile.name() == event.player }
                if (player != null) progress.markNearest(event.kind, player.x, player.y, player.z)
            }
            // Whatever we missed in a finished section is done now.
            is BossEvent.SectionStarted -> if (event.section > 1) progress.completeSection(event.section - 1)
            is BossEvent.GateDestroyed -> Alerts.show("§aGate open", "Section ${event.section} done", sound = false)
            is BossEvent.PhaseChanged -> {
                guide.onPhaseChanged()
                leapWatch.clear()
                if (event.to == Phase.NONE) reset()
            }
            else -> {}
        }
    }

    fun skipCurrent(): StratStep? {
        val step = view?.current ?: return null
        guide.skip(step)
        return step
    }

    fun tick() {
        val tracker = F7GuideMod.tracker
        val player = F7GuideMod.mc.player
        val clazz = F7GuideMod.context.myClass(F7GuideMod.myName())
        if (!F7GuideMod.config.guide || player == null || tracker.phase == Phase.NONE || clazz == DungeonClass.UNKNOWN) {
            view = null
            return
        }
        watchLeapsToMe(player.x, player.y, player.z)
        val v = guide.view(clazz, tracker, progress, player.x, player.y, player.z)
        view = v

        val key = v.current?.key
        if (key != lastStepKey) {
            lastStepKey = key
            v.current?.let { announce(it) }
        }
    }

    /** Last seen position of each teammate, to spot a Spirit Leap (a jump of many blocks in one tick). */
    private val leapWatch = HashMap<String, DoubleArray>()

    /**
     * Counts teammates who Spirit Leap to you: a player whose position jumps more than
     * [LEAP_MIN_JUMP] blocks in one tick and lands within [LEAP_LAND_RADIUS] of you.
     * Reads entity positions only.
     */
    private fun watchLeapsToMe(px: Double, py: Double, pz: Double) {
        val level = F7GuideMod.mc.level ?: return
        val me = F7GuideMod.myName()
        val seen = HashSet<String>()
        for (other in level.players()) {
            val name = other.gameProfile.name()
            if (name == me) continue
            seen += name
            val last = leapWatch[name]
            if (last != null) {
                val jx = other.x - last[0]
                val jy = other.y - last[1]
                val jz = other.z - last[2]
                val jumped = jx * jx + jy * jy + jz * jz > LEAP_MIN_JUMP * LEAP_MIN_JUMP
                val dx = other.x - px
                val dy = other.y - py
                val dz = other.z - pz
                val landedOnMe = dx * dx + dy * dy + dz * dz <= LEAP_LAND_RADIUS * LEAP_LAND_RADIUS
                if (jumped && landedOnMe && guide.onLeapToMe(view?.current, px, py, pz)) {
                    F7GuideMod.logger.info("{} leaped to you ({} this phase)", name, guide.leapsToMe)
                }
                last[0] = other.x; last[1] = other.y; last[2] = other.z
            } else {
                leapWatch[name] = doubleArrayOf(other.x, other.y, other.z)
            }
        }
        leapWatch.keys.retainAll(seen)
    }

    private const val LEAP_MIN_JUMP = 8.0
    private const val LEAP_LAND_RADIUS = 3.0

    private fun announce(step: StratStep) {
        when (step.action) {
            StepAction.SWAP -> Alerts.show("§e${step.item ?: "Swap"}", step.label)
            StepAction.LEAP -> Alerts.show("§b${step.label}", leapTargetName(step)?.let { "→ $it" })
            else -> Alerts.show("§6${step.label}", null)
        }
    }

    /** Name of the teammate with the class to leap to, if known from the tab list. */
    fun leapTargetName(step: StratStep): String? {
        val target = step.leapTo ?: return null
        return F7GuideMod.context.party().entries.firstOrNull { it.value == target && it.key != F7GuideMod.myName() }?.key
    }
}
