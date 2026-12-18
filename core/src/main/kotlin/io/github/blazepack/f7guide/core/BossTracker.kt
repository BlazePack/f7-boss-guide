package io.github.blazepack.f7guide.core

/**
 * State machine for the F7/M7 boss, driven only by chat lines and server ticks.
 * No Minecraft types here so it can be tested and replayed from logs.
 */
class BossTracker(var masterMode: Boolean = false) {
    var phase: Phase = Phase.NONE
        private set

    /** Goldor terminal section, 1..4. 0 outside of terminals. */
    var section: Int = 0
        private set

    var sectionDone: Int = 0
        private set
    var sectionTotal: Int = 0
        private set
    var gateDestroyed: Boolean = false
        private set

    val goldorTicks = PeriodicTimer(GOLDOR_TICK_PERIOD)
    val stormPadTimer = CountdownTimer()
    val necronTimer = CountdownTimer()

    var dragonsKilled: Int = 0
        private set

    /** Maxor: how many times both Energy Crystals have been placed ("2/2 ... active"). */
    var crystalRounds: Int = 0
        private set

    fun reset() {
        phase = Phase.NONE
        section = 0
        sectionDone = 0
        sectionTotal = 0
        gateDestroyed = false
        dragonsKilled = 0
        crystalRounds = 0
        goldorTicks.stop()
        stormPadTimer.stop()
        necronTimer.stop()
    }

    /** Feed one chat line (colour codes allowed). [tick] is the current server tick. */
    fun onChat(raw: String, tick: Long): List<BossEvent> {
        val line = ChatTriggers.strip(raw).trim()
        val events = mutableListOf<BossEvent>()

        when {
            ChatTriggers.MAXOR_START.matches(line) -> {
                reset()
                setPhase(Phase.MAXOR, events)
            }
            ChatTriggers.STORM_START.matches(line) -> {
                setPhase(Phase.STORM, events)
                stormPadTimer.start(tick, STORM_PAD_TICKS)
            }
            ChatTriggers.STORM_PAD_CALL.matches(line) -> events += BossEvent.StormPadCall
            ChatTriggers.CRYSTALS_ACTIVE.matches(line) && phase == Phase.MAXOR -> {
                val placed = ChatTriggers.CRYSTALS_ACTIVE.matchEntire(line)!!.groups["placed"]!!.value.toInt()
                if (placed == 2) crystalRounds++
                events += BossEvent.CrystalPlaced(placed, crystalRounds)
            }
            ChatTriggers.STORM_DEAD.matches(line) -> {
                setPhase(Phase.TERMINALS, events)
                startSection(1, events)
            }
            ChatTriggers.GOLDOR_START.matches(line) -> {
                goldorTicks.start(tick)
                events += BossEvent.GoldorTickStart
            }
            ChatTriggers.GATE_DESTROYED.matches(line) -> {
                gateDestroyed = true
                events += BossEvent.GateDestroyed(section)
            }
            ChatTriggers.CORE_OPENING.matches(line) -> {
                section = 0
                setPhase(Phase.GOLDOR_CORE, events)
            }
            ChatTriggers.NECRON_START.matches(line) -> {
                goldorTicks.stop()
                setPhase(Phase.NECRON, events)
            }
            ChatTriggers.NECRON_TIMER.matches(line) -> {
                necronTimer.start(tick, NECRON_TIMER_TICKS)
                events += BossEvent.NecronTimerStart
            }
            ChatTriggers.NECRON_DEAD.matches(line) ->
                setPhase(if (masterMode) Phase.WITHER_KING else Phase.DONE, events)
            ChatTriggers.WITHER_KING_START.matches(line) -> setPhase(Phase.WITHER_KING, events)
            ChatTriggers.DRAGON_KILLED.matches(line) -> {
                dragonsKilled++
                events += BossEvent.DragonKilled
            }
            else -> ChatTriggers.OBJECTIVE_DONE.matchEntire(line)?.let { onObjective(it, events) }
        }
        return events
    }

    /** Test mode: jump straight to a phase (and section for terminals), e.g. on a practice server. */
    fun forcePhase(to: Phase, forcedSection: Int = 1): List<BossEvent> {
        val events = mutableListOf<BossEvent>()
        setPhase(to, events)
        if (to == Phase.TERMINALS) startSection(forcedSection.coerceIn(1, 4), events) else section = 0
        return events
    }

    /** Fallback when we joined mid-fight or missed a line (e.g. after a reconnect). */
    fun syncFromY(y: Double): List<BossEvent> {
        if (phase != Phase.NONE) return emptyList()
        val events = mutableListOf<BossEvent>()
        setPhase(Phase.fromY(y), events)
        return events
    }

    private fun onObjective(match: MatchResult, events: MutableList<BossEvent>) {
        // Predev (healer doing the S1 device during Storm) counts too.
        if (phase != Phase.TERMINALS && phase != Phase.STORM) return
        val groups = match.groups
        val kind = when (groups["kind"]!!.value) {
            "device" -> ObjectiveKind.DEVICE
            "lever" -> ObjectiveKind.LEVER
            else -> ObjectiveKind.TERMINAL
        }
        val done = groups["done"]!!.value.toInt()
        val total = groups["total"]!!.value.toInt()
        sectionDone = done
        sectionTotal = total
        events += BossEvent.ObjectiveCompleted(groups["name"]!!.value, kind, section, done, total)

        // A full count means the section is finished; the next section starts right away
        // (its gate still has to be broken before you can walk through).
        if (phase == Phase.TERMINALS && done == total && section < 4) startSection(section + 1, events)
    }

    private fun startSection(n: Int, events: MutableList<BossEvent>) {
        section = n
        sectionDone = 0
        sectionTotal = SECTION_TOTALS[n - 1]
        gateDestroyed = false
        events += BossEvent.SectionStarted(n)
    }

    private fun setPhase(to: Phase, events: MutableList<BossEvent>) {
        if (to == phase) return
        events += BossEvent.PhaseChanged(phase, to)
        phase = to
    }

    companion object {
        /** Objectives per section: 4 terminals (5 in S2) + 1 device + 2 levers. */
        val SECTION_TOTALS = intArrayOf(7, 8, 7, 7)
        const val GOLDOR_TICK_PERIOD = 60L
        const val STORM_PAD_TICKS = 20L
        const val NECRON_TIMER_TICKS = 60L
    }
}
