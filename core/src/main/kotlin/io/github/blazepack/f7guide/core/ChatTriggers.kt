package io.github.blazepack.f7guide.core

/**
 * Exact boss chat lines (colour codes already stripped). Taken from what Odin and Skyblocker
 * match today; see the research doc for sources. Keep every pattern anchored so that a player
 * typing the same words in party chat ("Party > name: ...") never matches.
 */
object ChatTriggers {
    // Hypixel: "WELL! WELL! WELL! LOOK WHO'S HERE!"; mc.strad.dev: "WELL WELL WELL, LOOK WHO'S HERE!"
    val MAXOR_START = Regex("""^\[BOSS] Maxor: WELL!? WELL!? WELL!?,? LOOK WHO'S HERE!$""")
    /** Maxor: "1/2 Energy Crystals are now active!" then "2/2 ..." each time both plates are filled. */
    val CRYSTALS_ACTIVE = Regex("""^(?<placed>[12])/2 Energy Crystals are now active!$""")
    val STORM_START = Regex("""^\[BOSS] Storm: Pathetic Maxor, just like expected\.$""")
    val STORM_PAD_CALL = Regex("""^\[BOSS] Storm: (ENERGY HEED MY CALL|THUNDER LET ME BE YOUR CATALYST)!$""")
    val STORM_DEAD = Regex("""^\[BOSS] Storm: I should have known that I (?:stood|stand) no chance\.$""")
    val GOLDOR_START = Regex("""^\[BOSS] Goldor: Who dares trespass into my domain\?$""")
    // Hypixel: "X activated a terminal! (1/7)", "X completed a device! (5/7)"; mc.strad.dev drops the "!" and says "activated a device".
    val OBJECTIVE_DONE = Regex("""^(?<name>\w{1,16}) (?:activated|completed) a (?<kind>terminal|lever|device)!? \((?<done>\d)/(?<total>\d)\)$""")
    val GATE_DESTROYED = Regex("""^The gate has been destroyed!$""")
    val CORE_OPENING = Regex("""^The Core entrance is opening!$""")
    val NECRON_START = Regex("""^\[BOSS] Necron: You went further than any human before, congratulations\.$""")
    val NECRON_TIMER = Regex("""^\[BOSS] Necron: I'm afraid,? your journey ends now\.$""")
    val NECRON_DEAD = Regex("""^\[BOSS] Necron: All this, for nothing\.\.\.$""")
    val WITHER_KING_START = Regex("""^\[BOSS] Wither[ -]King: You\.\.\. again\?$""")
    val DRAGON_KILLED = Regex("""^\[BOSS] Wither[ -]King: (Oh, this one hurts!|I have more of those\.|My soul is disposable\.)$""")

    /** Tab list entry, e.g. "[420] BlazePack (Mage L)". Group 2 = name, group 3 = class. */
    val TAB_PLAYER = Regex("""^\[(\d+)] (?:\[\w+] )*(\w+) .*?\((\w+)(?: (\w+))*\)$""")

    private val COLOR_CODE = Regex("§.")
    fun strip(text: String): String = text.replace(COLOR_CODE, "")
}
