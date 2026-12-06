package com.rosso.formationlab.engine

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Big-way vertical formations, laid out the way record attempts are built.
 *
 * - The **base** is a round in the middle.
 * - **Pods** turn the base into the inner formation: a first stinger docks between each two base
 *   flyers, and a second stinger, third stinger and pod closer arc round from it to the next first
 *   stinger. An 8-way base with its pods is the "inner 40".
 * - A **spine** runs straight out from the inner formation. The first flyer on it docks on the
 *   inner formation; spines are built in opposite pairs, so those two are cross partners with the
 *   inner formation between them.
 * - **Ribs** are the lines of flyers that dock on a spine and curve away from it, all to the same
 *   side. Each spine flyer carries one rib.
 *
 * Flyers are placed in build order: base, then each pod (first, second, third stinger, closer),
 * then each spine from the inside out with every spine flyer followed by its rib.
 */
object BigWay {
    const val MAX_SPINES = 16
    const val MAX_RIBS = 8
    const val MAX_RIB_LENGTH = 8

    /**
     * [crowded] is true when the ribs are too long to fit before the next spine. [grips] lists who
     * takes a grip on whom, as places in [poses], from the inside of the formation outward.
     */
    class Plan(val poses: List<Pose>, val crowded: Boolean, val grips: List<Pair<Int, Int>>)

    /**
     * How long each rib on a spine is, from the inside out. The innermost is one shorter and the
     * outermost one longer than [ribLength], which keeps the rows across a spine even: the
     * outermost row has no spine flyer in it, and the innermost has the least room.
     */
    fun ribSizes(ribs: Int, ribLength: Int): List<Int> = List(ribs) { k ->
        when {
            ribs == 1 -> ribLength
            k == 0 -> max(1, ribLength - 1)
            k == ribs - 1 -> ribLength + 1
            else -> ribLength
        }
    }

    fun count(base: Int, pods: Boolean, spines: Int, ribs: Int, ribLength: Int): Int =
        base + (if (pods && base >= 3) base * 4 else 0) + spines * (ribs + ribSizes(ribs, ribLength).sum())

    fun poses(base: Int, pods: Boolean, spines: Int, ribs: Int, ribLength: Int, stance: Stance, c: Vec = Vec.ZERO): List<Pose> =
        plan(base, pods, spines, ribs, ribLength, stance, c).poses

    /** From one flyer to the next along any line: arms out to the side, hand to hand. */
    const val LINK = 1.5

    fun plan(base: Int, pods: Boolean, spines: Int, ribs: Int, ribLength: Int, stance: Stance, c: Vec = Vec.ZERO): Plan {
        val radius = if (base < 3) LINK / 2 else LINK / (2 * sin(PI / base))
        val slice = 360.0 / max(base, 1)
        val spots = ArrayList<Vec>()                 // where each flyer is, relative to the centre
        val grips = ArrayList<Pair<Int, Int>>()
        fun polar(r: Double, deg: Double) = Vec(0.0, -r).rotate(deg)

        // The base: a round, each flyer gripping the next.
        for (i in 0 until base) { spots += polar(radius, i * slice); if (base > 1) grips += i to (i + 1) % base }
        var edge = radius                            // how far out the inner formation reaches where spines dock

        val podded = pods && base >= 3
        if (podded) {
            // A pod, in the proportions record organisers draw it: the first stinger sits between two
            // base flyers; the second stinger goes straight out from it, the third is the tip over
            // the base flyer, and the closer comes back in to the next first stinger. Distances are
            // in base radii, angles in parts of the gap between two base flyers.
            val shape = listOf(1.39 to -0.5, 2.1 to -0.34, 2.4 to 0.0, 2.05 to 0.38)
            edge = radius * 2.4
            for (j in 0 until base) {
                val first = spots.size
                shape.forEach { (r, a) -> spots += polar(radius * r, (j + 1 + a) * slice) }
                grips += first to j
                for (i in 1..3) grips += (first + i) to (first + i - 1)
                grips += (first + 3) to (base + 4 * ((j + 1) % base))
            }
        }

        var crowded = false
        if (spines > 0 && ribs > 0) {
            val dock = edge + LINK * 0.9
            // Spines point at pod tips when there is one for each; otherwise they are spread evenly.
            val onPods = podded && spines <= base
            fun angle(k: Int) = if (onPods) (k * base.toDouble() / spines).roundToInt() * slice else 360.0 * k / spines + (if (base >= 3) slice / 2 else 0.0)
            // Opposite spines are built together: they are cross partners.
            val order = if (spines % 2 == 0) (0 until spines / 2).flatMap { listOf(it, it + spines / 2) } else (0 until spines).toList()
            val sizes = ribSizes(ribs, ribLength)
            val inner = spots.size
            val owner = ArrayList<Int>()             // which spine each outer flyer belongs to
            for (k in order) {
                val th = angle(k)
                // Steps in this spine's own frame: [out] links away from the centre, [cw] links clockwise.
                fun step(from: Vec, out: Double, cw: Double) = from + Vec(cw * LINK, -out * LINK).rotate(th)
                // A spine flyer has two followers behind it: the next spine flyer to one side, and the
                // first flyer of its rib almost straight behind. The rib then runs off the other way,
                // drifting outward. So the spine leans one way while its ribs sweep the other.
                var spine = spots.size
                spots += polar(dock, th); owner += k
                (0 until inner).minByOrNull { (spots[it] - spots[spine]).len() }?.let { grips += spine to it }
                for (row in 0 until ribs) {
                    var next = -1
                    if (row < ribs - 1) { spots += step(spots[spine], 0.84, -0.47); owner += k; next = spots.lastIndex; grips += next to spine }
                    for (m in 0 until sizes[row]) {
                        val from = if (m == 0) spine else spots.lastIndex
                        spots += if (m == 0) step(spots[spine], 0.82, 0.2) else step(spots[from], 0.28, 0.9)
                        owner += k
                        grips += spots.lastIndex to from
                    }
                    if (next >= 0) spine = next
                }
            }
            // Too long: a rib runs into the next spine, or into the inner formation.
            crowded = (inner until spots.size).any { a ->
                (0 until spots.size).any { b -> b != a && (b < inner || owner[b - inner] != owner[a - inner]) && (spots[a] - spots[b]).len() < 0.8 }
            }
        }

        // Turn everyone so their arms run along their own line: across the direction from the flyer
        // they grip to the flyer who grips them, facing whichever way is closer to the centre.
        val poses = spots.indices.map { i ->
            val before = grips.firstOrNull { it.first == i }?.second
            val after = grips.firstOrNull { it.second == i && it.first != before }?.first
            val line = (after?.let { spots[it] } ?: spots[i]) - (before?.let { spots[it] } ?: spots[i])
            var face = Vec(-line.y, line.x)
            if (face.len() < 1e-9) face = spots[i] * -1.0
            if (face.dot(spots[i]) > 0) face = face * -1.0
            Pose(0, c.x + spots[i].x, c.y + spots[i].y, normDeg(kotlin.math.atan2(face.x, -face.y) * 180 / PI), leftAngle = 90.0, rightAngle = 90.0)
        }
        return Plan(poses, crowded, grips)
    }

    /**
     * Puts one hand of the flyer at [who] on the flyer at [on]: on a hand if one is in reach,
     * otherwise on a shoulder. Uses a hand that is not holding anything yet. Returns the pose unchanged if nothing is in reach.
     */
    private fun grip(poses: List<Pose>, who: Int, on: Int, stance: Stance, busy: MutableSet<Pair<Int, Boolean>>): Pose {
        val a = poses[who]; val b = poses[on]
        val places = listOf(Body.hand(b, stance, true), Body.hand(b, stance, false), Body.shoulder(b, stance, true), Body.shoulder(b, stance, false))
        var best: Triple<Boolean, Reach, Double>? = null
        for (left in listOf(true, false)) {
            if ((who to left) in busy) continue
            for (place in places) {
                val reach = Body.reach(a, stance, left, place)
                val far = (place - Body.shoulder(a, stance, left)).len()
                if (reach.ok && (best == null || far < best!!.third)) best = Triple(left, reach, far)
            }
        }
        val found = best ?: return a
        busy += who to found.first
        return Body.withHand(a, found.first, found.second)
    }

    /** A new jump holding one big-way formation, with the grips taken in build order. */
    fun jump(name: String, flying: Flying, base: Int, pods: Boolean, spines: Int, ribs: Int, ribLength: Int): Jump {
        val stance = flying.stance(0)
        val plan = plan(base, pods, spines, ribs, ribLength, stance)
        val poses = plan.poses.toMutableList()
        val busy = HashSet<Pair<Int, Boolean>>()
        for ((who, on) in plan.grips) poses[who] = grip(poses, who, on, stance, busy)
        return Ops.addPoses(Jump(name = name, flying = flying), poses, stance).first
    }
}
