package io.github.blazepack.f7guide.core

/** What the HUD and the world renderer should show right now. */
data class GuideView(
    val clazz: DungeonClass,
    val phase: Phase,
    val section: Int,
    val current: StratStep?,
    val upcoming: List<StratStep>,
    val done: List<StratStep>,
)

/**
 * Picks "your next step" from a strat pack. Pure logic: the mod feeds in the tracker state,
 * finished objectives and the player's position each tick.
 */
class Guide(var pack: StratPack, private val objectives: ObjectiveTable) {
    private val finished = mutableSetOf<String>()
    private val skipped = mutableSetOf<String>()

    /** Teammates who Spirit Leaped to you in the current phase. */
    var leapsToMe = 0
        private set

    fun reset() {
        finished.clear()
        skipped.clear()
        leapsToMe = 0
    }

    /** What ends a HOLD step; the player picks it (/f7guide holduntil). */
    var holdUntil: HoldUntil = HoldUntil.LEAPS

    /**
     * A teammate Spirit Leaped onto you. Only counts while your current step is a HOLD and you are
     * on its spot: players also teleport onto you when the party enters the boss room, and those
     * must not count. Returns whether it counted.
     */
    fun onLeapToMe(current: StratStep?, px: Double, py: Double, pz: Double): Boolean {
        if (current == null || current.action != StepAction.HOLD) return false
        val pos = current.pos ?: return false
        if (pos.distSq(px, py, pz) > current.radius * current.radius) return false
        leapsToMe++
        return true
    }

    /** Progress of a HOLD step as (done, needed) for the chosen [holdUntil]. */
    fun holdProgress(step: StratStep, tracker: BossTracker): Pair<Int, Int> = when (holdUntil) {
        HoldUntil.LEAPS -> minOf(leapsToMe, step.leaps) to step.leaps
        HoldUntil.CRYSTALS -> minOf(tracker.crystalRounds, step.crystalRounds) to step.crystalRounds
    }

    /** Leap counts are per phase. */
    fun onPhaseChanged() {
        leapsToMe = 0
    }

    /** Manually skip the current step (/f7guide skip). */
    fun skip(step: StratStep) {
        skipped += step.key
    }

    fun positionOf(step: StratStep): BlockPos3? =
        step.pos ?: step.target?.let { id -> objectives.all.firstOrNull { it.id == id }?.pos }

    fun view(
        clazz: DungeonClass,
        tracker: BossTracker,
        progress: ObjectiveProgress,
        px: Double, py: Double, pz: Double,
    ): GuideView {
        val phase = tracker.phase
        val section = if (phase == Phase.TERMINALS) tracker.section else 0
        val steps = pack.stepsFor(clazz, phase, section)

        // Mark steps whose own condition is met.
        for (step in steps) {
            if (step.key in finished) continue
            val met = when (step.action) {
                StepAction.OBJECTIVE -> step.target?.let(progress::isDone) ?: false
                StepAction.GOTO -> step.pos?.let { it.distSq(px, py, pz) <= step.radius * step.radius } ?: false
                StepAction.HOLD -> holdProgress(step, tracker).let { (done, needed) -> needed > 0 && done >= needed }
                StepAction.DIG -> step.areas.isNotEmpty() && py < step.areas.minOf { it.minY }
                else -> false
            }
            if (met) finished += step.key
        }

        // A leap/swap/info step is done once any later step is done, or we reached the next place to be.
        for ((i, step) in steps.withIndex()) {
            if (step.key in finished || step.action == StepAction.OBJECTIVE ||
                step.action == StepAction.GOTO || step.action == StepAction.HOLD || step.action == StepAction.DIG
            ) continue
            val later = steps.drop(i + 1)
            val laterDone = later.any { it.key in finished || it.key in skipped }
            val nextPos = later.firstNotNullOfOrNull { positionOf(it) }
            val arrived = nextPos != null && nextPos.distSq(px, py, pz) <= ARRIVED_RADIUS * ARRIVED_RADIUS
            if (laterDone || arrived) finished += step.key
        }

        val isDone = { s: StratStep -> s.key in finished || s.key in skipped }
        val remaining = steps.filterNot(isDone)
        return GuideView(
            clazz = clazz,
            phase = phase,
            section = section,
            current = remaining.firstOrNull(),
            upcoming = remaining.drop(1),
            done = steps.filter(isDone),
        )
    }

    companion object {
        const val ARRIVED_RADIUS = 6.0
    }
}
