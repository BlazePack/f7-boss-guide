package io.github.blazepack.f7guide.core

/**
 * Which terminals, devices and levers are done. Chat only says who did one and what kind,
 * so (like Skyblocker) we mark the nearest unfinished objective of that kind to that player.
 */
class ObjectiveProgress(private val table: ObjectiveTable) {
    private val done = linkedSetOf<String>()

    val completed: Set<String> get() = done

    fun isDone(id: String) = id in done

    fun reset() = done.clear()

    fun markDone(id: String) {
        done += id
    }

    /**
     * Marks the nearest unfinished objective of [kind] to ([x], [y], [z]) within [maxDistance] blocks.
     * Any section is allowed so early work (predev, pre 4) is tracked too.
     */
    fun markNearest(kind: ObjectiveKind, x: Double, y: Double, z: Double, maxDistance: Double = 10.0): Objective? {
        val candidates = table.all.filter { it.kind == kind && it.id !in done }
        val nearest = table.nearest(x, y, z, candidates) ?: return null
        if (nearest.pos.distSq(x, y, z) > maxDistance * maxDistance) return null
        done += nearest.id
        return nearest
    }

    /** When a section's count is full, everything in it is done even if we missed a message. */
    fun completeSection(section: Int) {
        table.inSection(section).forEach { done += it.id }
    }
}
