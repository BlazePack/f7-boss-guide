package io.github.blazepack.f7guide.core

/**
 * Who and where we are: floor from the scoreboard, classes from the tab list.
 * Manual overrides win, so the mod can be tested on practice servers that do not
 * show Hypixel's scoreboard or tab list.
 */
class RunContext {
    var floor: String? = null
        private set
    var classOverride: DungeonClass? = null
    var floorOverride: String? = null

    private val partyClasses = mutableMapOf<String, DungeonClass>()

    val effectiveFloor: String? get() = floorOverride ?: floor
    val isFloor7: Boolean get() = effectiveFloor?.let { it == "F7" || it == "M7" } ?: false
    val isMasterMode: Boolean get() = effectiveFloor?.startsWith("M") ?: false

    fun party(): Map<String, DungeonClass> = partyClasses.toMap()

    fun classOf(player: String): DungeonClass = partyClasses[player] ?: DungeonClass.UNKNOWN

    fun myClass(myName: String): DungeonClass = classOverride ?: classOf(myName)

    /** Feed the sidebar lines (colour codes allowed). */
    fun updateScoreboard(lines: List<String>) {
        var found = false
        for (raw in lines) {
            val line = ChatTriggers.strip(raw).trim()
            FLOOR.find(line)?.let {
                floor = it.groupValues[1]
                found = true
            }
            // Party lines show each player's class letter; the tab list may be slower or hidden.
            ChatTriggers.SIDEBAR_PLAYER.find(line)?.let { m ->
                val clazz = LETTERS[m.groupValues[1]] ?: return@let
                partyClasses.putIfAbsent(m.groupValues[2], clazz)
            }
        }
        inDungeon = found
    }

    /** The sidebar shows a Catacombs floor right now (you're inside a dungeon). */
    var inDungeon: Boolean = false
        private set

    /** Feed the tab list lines (colour codes allowed). */
    fun updateTabList(lines: List<String>) {
        for (raw in lines) {
            val m = ChatTriggers.TAB_PLAYER.find(ChatTriggers.strip(raw).trim()) ?: continue
            val clazz = DungeonClass.parse(m.groupValues[3])
            // "DEAD" shows in place of the class while a player is dead; keep the last known class.
            if (clazz != DungeonClass.UNKNOWN) partyClasses[m.groupValues[2]] = clazz
        }
    }

    fun reset() {
        floor = null
        inDungeon = false
        partyClasses.clear()
    }

    companion object {
        private val LETTERS = mapOf(
            "M" to DungeonClass.MAGE, "B" to DungeonClass.BERSERK, "A" to DungeonClass.ARCHER,
            "H" to DungeonClass.HEALER, "T" to DungeonClass.TANK,
        )
        val FLOOR = Regex("""The Catacombs \((\w+)\)$""")
    }
}
