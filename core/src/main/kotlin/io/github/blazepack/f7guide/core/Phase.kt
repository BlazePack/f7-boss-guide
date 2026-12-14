package io.github.blazepack.f7guide.core

/** Boss phases of Floor 7. [WITHER_KING] only happens in Master Mode. */
enum class Phase(val label: String) {
    NONE("Not in boss"),
    MAXOR("P1 Maxor"),
    STORM("P2 Storm"),
    TERMINALS("P3 Terminals"),
    GOLDOR_CORE("P3 Goldor"),
    NECRON("P4 Necron"),
    WITHER_KING("P5 Wither King"),
    DONE("Cleared");

    companion object {
        /** "p1".."p5", "core", "none", "done" or the enum name. */
        fun parse(text: String): Phase? = when (text.lowercase()) {
            "p1", "maxor" -> MAXOR
            "p2", "storm" -> STORM
            "p3", "terms", "terminals" -> TERMINALS
            "core", "goldor" -> GOLDOR_CORE
            "p4", "necron" -> NECRON
            "p5", "king", "wk" -> WITHER_KING
            "none" -> NONE
            "done" -> DONE
            else -> entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
        }

        /**
         * Rough phase from the player's height, the same bands Odin uses.
         * Only a fallback: chat triggers are the source of truth because each floor of the
         * boss room is a separate height band and players can be mid-fall between them.
         */
        fun fromY(y: Double): Phase = when {
            y > 210 -> MAXOR
            y > 155 -> STORM
            y > 100 -> TERMINALS
            y > 45 -> NECRON
            else -> WITHER_KING
        }
    }
}

enum class ObjectiveKind { TERMINAL, DEVICE, LEVER }

enum class DungeonClass { ARCHER, BERSERK, HEALER, MAGE, TANK, UNKNOWN;

    companion object {
        fun parse(name: String): DungeonClass =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: UNKNOWN
    }
}
