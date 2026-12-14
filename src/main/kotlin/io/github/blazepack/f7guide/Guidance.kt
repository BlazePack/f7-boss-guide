package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.BossEvent
import io.github.blazepack.f7guide.core.DataLoader
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.Guide
import io.github.blazepack.f7guide.core.GuideView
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
            is BossEvent.PhaseChanged -> if (event.to == Phase.NONE) reset()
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
        val v = guide.view(clazz, tracker, progress, player.x, player.y, player.z)
        view = v

        val key = v.current?.key
        if (key != lastStepKey) {
            lastStepKey = key
            v.current?.let { announce(it) }
        }
    }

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
