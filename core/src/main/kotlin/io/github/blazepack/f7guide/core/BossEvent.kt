package io.github.blazepack.f7guide.core

/** What the tracker noticed. The mod layer turns these into HUD, waypoint and alert updates. */
sealed interface BossEvent {
    data class PhaseChanged(val from: Phase, val to: Phase) : BossEvent
    data class SectionStarted(val section: Int) : BossEvent
    data class ObjectiveCompleted(
        val player: String,
        val kind: ObjectiveKind,
        val section: Int,
        val done: Int,
        val total: Int,
    ) : BossEvent
    data class GateDestroyed(val section: Int) : BossEvent
    data object StormPadCall : BossEvent
    /** A crystal went onto a Maxor plate; [rounds] counts how many times both plates have been filled. */
    data class CrystalPlaced(val placed: Int, val rounds: Int) : BossEvent
    data object GoldorTickStart : BossEvent
    data object NecronTimerStart : BossEvent
    data object DragonKilled : BossEvent
}
