package io.github.blazepack.f7guide.core

/** What a strat step asks the player to do. */
enum class StepAction {
    /** Do a terminal, device or lever ([StratStep.target] is an objective id such as "S1.T2"). */
    OBJECTIVE,

    /** Walk to a spot ([StratStep.pos]). Done when you get within [StratStep.radius]. */
    GOTO,

    /** Leap to a teammate of class [StratStep.leapTo]. Done when a later step starts or you arrive. */
    LEAP,

    /** Put on / switch to an item ([StratStep.item]). Reminder only. */
    SWAP,

    /** Anything else ("Break the gate", "DPS Goldor"). */
    INFO,

    /**
     * Stand on a spot ([StratStep.pos]) until the [HoldUntil] condition the player picked is met:
     * [StratStep.leaps] teammates have Spirit Leaped onto you, or both Maxor crystals have been
     * placed [StratStep.crystalRounds] times.
     */
    HOLD,

    /**
     * Mine through the highlighted [StratStep.areas] (e.g. dig down from Maxor into Storm).
     * Done once you are below the lowest area, i.e. you dropped through.
     */
    DIG,
}

/** What ends a [StepAction.HOLD] step. A player setting, not part of the strat pack. */
enum class HoldUntil { LEAPS, CRYSTALS }

/** A block area, both corners included (any two opposite corners, in any order). */
data class Area(val a: BlockPos3, val b: BlockPos3) {
    val minX get() = minOf(a.x, b.x)
    val minY get() = minOf(a.y, b.y)
    val minZ get() = minOf(a.z, b.z)
    val maxX get() = maxOf(a.x, b.x)
    val maxY get() = maxOf(a.y, b.y)
    val maxZ get() = maxOf(a.z, b.z)
}

/**
 * One instruction for one class. Steps are ordered by [order] inside a (phase, section) slot;
 * section is 0 outside the terminal phase.
 */
data class StratStep(
    val clazz: DungeonClass,
    val phase: Phase,
    val section: Int,
    val order: Int,
    val action: StepAction,
    val label: String,
    val target: String? = null,
    val pos: BlockPos3? = null,
    val radius: Double = 3.0,
    val leapTo: DungeonClass? = null,
    val item: String? = null,
    /** HOLD: how many teammate leaps to you end the step ([HoldUntil.LEAPS]). */
    val leaps: Int = 0,
    /** HOLD: how many times both Maxor crystals must be placed ([HoldUntil.CRYSTALS]). */
    val crystalRounds: Int = 0,
    /** Areas to highlight in their own colour (e.g. where to dig). */
    val areas: List<Area> = emptyList(),
    /**
     * Last phase this step belongs to. A route can span phases ("MAXOR..STORM") when the player
     * moves on by their own progress rather than the boss's, like the healer digging into Storm
     * while Maxor is still alive.
     */
    val phaseEnd: Phase = phase,
) {
    val key: String get() = "${clazz.name}:${phase.name}:$section:$order"
}

data class StratPack(val id: String, val name: String, val steps: List<StratStep>) {
    fun stepsFor(clazz: DungeonClass, phase: Phase, section: Int): List<StratStep> =
        steps.filter { it.clazz == clazz && phase.ordinal in it.phase.ordinal..it.phaseEnd.ordinal && it.section == section }
            .sortedBy { it.order }
}
