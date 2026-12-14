package io.github.blazepack.f7guide.core

data class BlockPos3(val x: Int, val y: Int, val z: Int) {
    fun distSq(px: Double, py: Double, pz: Double): Double {
        val dx = x + 0.5 - px
        val dy = y + 0.5 - py
        val dz = z + 0.5 - pz
        return dx * dx + dy * dy + dz * dz
    }

    override fun toString() = "$x, $y, $z"
}

/** A terminal, device or lever in a Goldor section, e.g. id "S2.T5", "S1.DEV", "S3.L2". */
data class Objective(val id: String, val section: Int, val kind: ObjectiveKind, val pos: BlockPos3)

class ObjectiveTable(val all: List<Objective>) {
    fun inSection(section: Int) = all.filter { it.section == section }

    fun nearest(x: Double, y: Double, z: Double, candidates: List<Objective> = all): Objective? =
        candidates.minByOrNull { it.pos.distSq(x, y, z) }
}
