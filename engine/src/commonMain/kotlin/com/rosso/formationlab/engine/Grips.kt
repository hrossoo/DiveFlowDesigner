package com.rosso.formationlab.engine

enum class HandState { GRIPPED, REACHABLE, FREE }

data class HandReport(val slotId: Int, val left: Boolean, val state: HandState, val hand: Vec)

object Grips {
    /** Places on [b] that another jumper's hand can hold. */
    fun holds(b: Pose, s: Stance): List<Vec> {
        // Legs, plus the feet of a head-down flyer, which are up where a hand can take them.
        val legs = Body.legs(b, s) + if (s == Stance.HEAD_DOWN) Body.feetUp(b) else emptyList()
        if (!Body.hasArms(s)) return legs
        return legs + listOf(Body.shoulder(b, s, true), Body.shoulder(b, s, false), Body.hand(b, s, true), Body.hand(b, s, false), Body.head(b, s))
    }

    /**
     * Places hand ([a], [left]) could go to take a grip: legs and shoulders of others, plus the
     * midpoint between two shoulders for a hand-to-hand grip (both jumpers pick the same midpoint).
     */
    private fun candidates(a: Pose, sa: Stance, left: Boolean, point: Point, jump: Jump): List<Vec> {
        val sh = Body.shoulder(a, sa, left)
        val out = ArrayList<Vec>()
        for (b in point.poses) {
            if (b.slotId == a.slotId) continue
            val sb = jump.stanceOf(b)
            out += Body.legs(b, sb)
            if (Body.hasArms(sb)) {
                for (side in listOf(true, false)) {
                    val other = Body.shoulder(b, sb, side)
                    out += other
                    val mid = (sh + other) * 0.5
                    if (Body.reach(b, sb, side, mid).ok) out += mid
                }
            }
        }
        return out.filter { Body.reach(a, sa, left, it).ok }
    }

    /**
     * Moves each hand of the given slots (all slots if null) onto the nearest grip it can reach,
     * if that is within [within] metres of where the hand is now.
     */
    fun autoGrip(jump: Jump, point: Point, ids: Set<Int>? = null, within: Double = Body.SNAP_RADIUS): Point = point.copy(
        poses = point.poses.map { a ->
            val s = jump.stanceOf(a)
            if ((ids != null && a.slotId !in ids) || !Body.hasArms(s)) return@map a
            var p = a
            for (left in listOf(true, false)) {
                val cur = Body.hand(a, s, left)
                val best = candidates(a, s, left, point, jump).minByOrNull { (it - cur).len() }
                if (best != null && (best - cur).len() <= within) {
                    p = Body.withHand(p, left, Body.reach(a, s, left, best))
                }
            }
            p
        }
    )

    /** Who is holding whom: pairs of slot ids (holder, held), one per hand that has a grip. */
    fun partners(jump: Jump, point: Point): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (a in point.poses) {
            val s = jump.stanceOf(a)
            if (!Body.hasArms(s)) continue
            for (left in listOf(true, false)) {
                val hand = Body.hand(a, s, left)
                point.poses.filter { it.slotId != a.slotId }
                    .map { b -> b to holds(b, jump.stanceOf(b)).minOf { (it - hand).len() } }
                    .filter { it.second <= Body.GRIP_TOL }
                    .minByOrNull { it.second }?.let { out += a.slotId to it.first.slotId }
            }
        }
        return out
    }

    /** For every hand: holding something, able to close the gap, or out of reach of everyone. */
    fun report(jump: Jump, point: Point): List<HandReport> {
        val out = ArrayList<HandReport>()
        for (a in point.poses) {
            val s = jump.stanceOf(a)
            if (!Body.hasArms(s)) continue
            for (left in listOf(true, false)) {
                val hand = Body.hand(a, s, left)
                val gripped = point.poses.any { b ->
                    b.slotId != a.slotId && holds(b, jump.stanceOf(b)).any { (it - hand).len() <= Body.GRIP_TOL }
                }
                val state = when {
                    gripped -> HandState.GRIPPED
                    candidates(a, s, left, point, jump).isNotEmpty() -> HandState.REACHABLE
                    else -> HandState.FREE
                }
                out += HandReport(a.slotId, left, state, hand)
            }
        }
        return out
    }
}
