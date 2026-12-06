package com.rosso.formationlab.engine

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.tan

/**
 * Big-way vertical formations, laid out the way record attempts are built: a round base in the
 * middle, "spines" running straight out from it (the first stinger docks on the base, the second
 * on the first, and so on), and "ribs" that dock on the side of a spine.
 *
 * Spines come in pairs that run side by side, and the ribs of a pair dock on the sides that face
 * each other, so they fill the space between the two spines. With an odd number of spines the last
 * one has no partner and its ribs go on its clockwise side.
 */
object BigWay {
    const val MAX_BASE = 60
    const val MAX_SPINES = 16
    const val MAX_LENGTH = 10

    /** How many people a formation takes. Each spine has [length] stingers and [ribs] ribs (one rib per stinger at most). */
    fun count(base: Int, spines: Int, length: Int, ribs: Int): Int = base + spines * (length + min(ribs, length))

    /**
     * Places everyone, facing the centre: the base first, then each spine from the base outward
     * followed by its ribs, also from the base outward.
     */
    fun poses(base: Int, spines: Int, length: Int, ribs: Int, stance: Stance, c: Vec = Vec.ZERO): List<Pose> {
        val hand = Body.hand(Pose(0, 0.0, 0.0), stance, left = false)
        val handF = -hand.y
        val handR = hand.x
        val radius = if (base < 3) handF + 0.4 else handF + handR / tan(PI / base)
        val step = 1.15              // from one stinger to the next, along the spine
        val side = 2 * handR         // from a stinger to its rib: side by side with hands meeting
        val out = ArrayList<Pose>(Ops.blockPoses(Block.STAR, base, c, stance))
        if (spines <= 0 || length <= 0) return out

        // Spines are grouped in pairs, and the groups are spread evenly around the base. The two
        // spines of a pair run side by side with room for one rib from each between them, so every
        // row across a pair reads stinger, rib, rib, stinger, linked hand to hand.
        val groups = (spines + 1) / 2
        for (i in 0 until spines) {
            val th = 360.0 * (i / 2) / groups
            val alone = i == spines - 1 && spines % 2 == 1
            // Sideways place of this spine within its group, and the side its ribs dock on (+1 is clockwise).
            val lane = when { alone -> -0.5 * side; i % 2 == 0 -> -1.5 * side; else -> 1.5 * side }
            val toward = if (i % 2 == 0) 1.0 else -1.0
            fun at(k: Int, sideways: Double): Pose {
                val p = c + Vec(sideways, -(radius + step * (k + 1))).rotate(th)
                return Pose(0, p.x, p.y, normDeg(th + 180))
            }
            for (k in 0 until length) out += at(k, lane)
            for (k in 0 until min(ribs, length)) out += at(k, lane + toward * side)
        }
        return out
    }

    /** A new jump holding one big-way formation, with grips closed where hands meet. */
    fun jump(name: String, flying: Flying, base: Int, spines: Int, length: Int, ribs: Int): Jump {
        val stance = flying.stance(0)
        val (j, ids) = Ops.addPoses(Jump(name = name, flying = flying), poses(base, spines, length, ribs, stance), stance)
        val set = ids.toSet()
        return j.copy(points = j.points.map { Grips.autoGrip(j, it, set) })
    }
}
