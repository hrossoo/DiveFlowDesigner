package com.rosso.formationlab.engine

/**
 * Builds exact formation layouts from a short description, so pool pictures can be written down
 * by hand and still come out with every grip closed in our own body model.
 *
 * A description has two parts:
 *  - rough: one "x,y,heading" per jumper, read off a reference diagram in any consistent unit
 *    (x to the right, y down, heading in degrees clockwise from "up"). It only needs to be close.
 *    A fourth field sets the body position for that jumper in this picture: b belly, k back,
 *    u head-up (sit), s stand, d head-down, p full length seen from the side (heading 0 is head
 *    up, 180 head down). Example: "120,80,90,d".
 *  - grips: who holds whom, e.g. "1h2 3l1 4a3 2f4": jumper 1 hand-to-hand with 2, jumper 3 takes a
 *    leg of 1, jumper 4 takes an arm of 3, jumper 2 takes a foot of 4. "1c2" is a hand of 1 on
 *    the head of 2. Repeat a grip ("1h2 1h2") when both hands are used.
 *
 * The solver picks the nearest free hand for each grip, slides the jumpers just enough for every
 * grip to be within reach, then sets the arms so the hands land exactly on what they hold.
 */
object Shapes {
    class Result(val poses: List<Pose>, val problems: List<String>)

    private class Grip(val i: Int, val left: Boolean, val kind: Char, val j: Int, val jLeft: Boolean, val leg: Int)

    private val letters = mapOf('b' to Stance.BELLY, 'k' to Stance.BACK, 'u' to Stance.SIT, 's' to Stance.STAND, 'd' to Stance.HEAD_DOWN, 'p' to Stance.FULL)

    fun solve(rough: String, grips: String, unitsPerMetre: Double = 60.0, default: Stance = Stance.BELLY): Result {
        val tokens = rough.trim().split(Regex("\\s+")).map { it.split(',') }
        // Body position of each jumper in this picture; set on the pose only where the description names one.
        val named = tokens.map { t -> t.getOrNull(3)?.firstOrNull()?.let { letters[it] } }
        val stances = named.map { it ?: default }
        val start = tokens.mapIndexed { n, t -> Pose(n + 1, t[0].toDouble() / unitsPerMetre, t[1].toDouble() / unitsPerMetre, normDeg(t[2].toDouble()), stance = named[n]) }
        val poses = start.toMutableList()
        val problems = ArrayList<String>()

        // Decide which hand (and which leg or arm) each grip uses: the nearest free one.
        val used = HashSet<Pair<Int, Boolean>>()
        val resolved = grips.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.mapNotNull { g ->
            val m = Regex("^(\\d+)([hlafc])(\\d+)$").matchEntire(g) ?: run { problems += "cannot read grip \"$g\""; return@mapNotNull null }
            val i = m.groupValues[1].toInt() - 1; val kind = m.groupValues[2][0]; val j = m.groupValues[3].toInt() - 1
            if (i !in poses.indices || j !in poses.indices || i == j) { problems += "grip \"$g\" names a jumper that is not there"; return@mapNotNull null }
            val a = poses[i]; val b = poses[j]
            var best: Grip? = null
            var bestD = Double.MAX_VALUE
            for (left in listOf(true, false)) {
                if ((i to left) in used) continue
                val hand = Body.hand(a, stances[i], left)
                when (kind) {
                    'h' -> for (jl in listOf(true, false)) {
                        if ((j to jl) in used) continue
                        val d = (Body.hand(b, stances[j], jl) - hand).len()
                        if (d < bestD) { bestD = d; best = Grip(i, left, kind, j, jl, 0) }
                    }
                    'l', 'f' -> (if (kind == 'l') Body.legs(b, stances[j]).ifEmpty { Body.feet(b, stances[j]) } else Body.feet(b, stances[j])).forEachIndexed { k, p -> val d = (p - hand).len(); if (d < bestD) { bestD = d; best = Grip(i, left, kind, j, false, k) } }
                    'c' -> { val d = (Body.head(b, stances[j]) - hand).len(); if (d < bestD) { bestD = d; best = Grip(i, left, kind, j, false, 0) } }
                    else -> for (jl in listOf(true, false)) {
                        val d = (Body.shoulder(b, stances[j], jl) - hand).len()
                        if (d < bestD) { bestD = d; best = Grip(i, left, kind, j, jl, 0) }
                    }
                }
            }
            best?.also { used += it.i to it.left; if (it.kind == 'h') used += it.j to it.jLeft } ?: run { problems += "no free hand for grip \"$g\""; null }
        }

        /** What the hand goes to. A leg grip takes whichever knee or ankle is nearest to the gripping shoulder right now. */
        fun target(g: Grip, on: Pose): Vec = when (g.kind) {
            'l', 'f' -> Body.shoulder(poses[g.i], stances[g.i], g.left).let { from ->
                (if (g.kind == 'l') Body.legs(on, stances[g.j]).ifEmpty { Body.feet(on, stances[g.j]) } else Body.feet(on, stances[g.j])).minByOrNull { (it - from).len() } ?: Body.pos(on)
            }
            'c' -> Body.head(on, stances[g.j])
            else -> Body.shoulder(on, stances[g.j], g.jLeft) // for a hand grip this is the other shoulder; the hands meet half-way
        }

        // Slide the jumpers only as far as needed for each grip to be within a real arm's reach:
        // a grip already in reach leaves the described layout alone. Bodies move, never turn.
        val near = Body.ARM * 0.75
        val far = Body.ARM * 1.35
        repeat(500) {
            for (g in resolved) {
                val a = poses[g.i]; val b = poses[g.j]
                val d = target(g, b) - Body.shoulder(a, stances[g.i], g.left)
                val len = d.len()
                if (len < 1e-9) continue
                val (lo, hi) = if (g.kind == 'h') 2 * near to 2 * far else near to far
                val want = len.coerceIn(lo, hi)
                if (want == len) continue
                val move = d * ((1 - want / len) * 0.25)
                poses[g.i] = a.copy(x = a.x + move.x, y = a.y + move.y)
                poses[g.j] = b.copy(x = b.x - move.x, y = b.y - move.y)
            }
            // A light pull back toward the description keeps the whole picture from drifting.
            for (n in poses.indices) poses[n] = poses[n].copy(x = poses[n].x + (start[n].x - poses[n].x) * 0.01, y = poses[n].y + (start[n].y - poses[n].y) * 0.01)
        }

        // Put the hands exactly on what they hold.
        for (g in resolved) {
            val a = poses[g.i]; val b = poses[g.j]
            val name = "${g.i + 1}${g.kind}${g.j + 1}"
            if (g.kind == 'h') {
                val mid = (Body.shoulder(a, stances[g.i], g.left) + Body.shoulder(b, stances[g.j], g.jLeft)) * 0.5
                val ra = Body.reach(a, stances[g.i], g.left, mid); val rb = Body.reach(b, stances[g.j], g.jLeft, mid)
                if (!ra.ok || !rb.ok) problems += "grip $name is out of reach"
                poses[g.i] = Body.withHand(poses[g.i], g.left, ra)
                poses[g.j] = Body.withHand(poses[g.j], g.jLeft, rb)
            } else {
                val r = Body.reach(a, stances[g.i], g.left, target(g, b))
                // A hand on someone's head may reach across the body, so only the distance matters there.
                val fine = r.ok || (g.kind == 'c' && r.scale in Body.MIN_ARM..Body.MAX_ARM)
                if (!fine) problems += "grip $name is out of reach"
                poses[g.i] = Body.withHand(poses[g.i], g.left, r)
            }
        }

        val cx = poses.sumOf { it.x } / poses.size
        val cy = poses.sumOf { it.y } / poses.size
        return Result(poses.map { it.copy(x = it.x - cx, y = it.y - cy) }, problems)
    }
}
