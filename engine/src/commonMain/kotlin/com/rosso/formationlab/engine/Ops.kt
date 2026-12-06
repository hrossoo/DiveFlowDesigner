package com.rosso.formationlab.engine

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tan

enum class Block(val title: String, val fixedCount: Int? = null, val horizontal: Boolean = false) {
    STAR("Star"), DONUT("Donut"), DIAMOND("Diamond", 4), ZIPPER("Zipper"), LINE("Line"),

    // Slot formations for wingsuits and canopies: everyone faces the same way and holds a place.
    VEE("Vee", horizontal = true), ECHELON("Echelon", horizontal = true), ABREAST("Line abreast", horizontal = true),
    STACK("Stack", horizontal = true), WEDGE("Wedge", horizontal = true), FLOCK_DIAMOND("Diamond", horizontal = true),
}

fun snapAngle(deg: Double, step: Double = 15.0): Double = normDeg((deg / step).roundToInt() * step)

object Ops {
    /** Half the distance between a head-up and a head-down flyer on the same level, so each head is level with the other's chest. */
    const val HEAD_AT_CHEST = 0.49

    /** Layouts for the ready-made groups, centred on [c], sized so neutral arms of that body position meet. */
    fun blockPoses(block: Block, n: Int, c: Vec = Vec.ZERO, stance: Stance = Stance.BELLY): List<Pose> {
        val count = block.fixedCount ?: n
        // Where a neutral right hand sits: metres forward and metres out to the side.
        val hand = Body.hand(Pose(0, 0.0, 0.0), stance, left = false)
        val handF = -hand.y
        val handR = hand.x
        fun ring(r: Double, turn: Double) = (0 until count).map { i ->
            val th = 360.0 * i / count
            val p = c + Vec(0.0, -r).rotate(th)
            Pose(0, p.x, p.y, normDeg(th + turn))
        }
        // Slot spacing for horizontal flying: sideways and front-to-back (top-to-bottom for canopies from the front).
        val (dx, dy) = when (stance) {
            Stance.CRW -> 3.4 to 3.3
            Stance.CANOPY_TOP -> 4.2 to 3.6
            else -> 2.8 to 2.6
        }
        fun slot(col: Double, row: Double) = Pose(0, c.x + col * dx, c.y + row * dy)
        /** Rows of the given sizes, each centred, from the front (or the top) backward. */
        fun rows(sizes: List<Int>): List<Pose> {
            val out = ArrayList<Pose>()
            val depth = (sizes.size - 1) / 2.0
            sizes.forEachIndexed { r, size -> for (k in 0 until size) if (out.size < count) out += slot(k - (size - 1) / 2.0, r - depth) }
            return out
        }
        return when (block) {
            Block.VEE -> (0 until count).map { i -> val row = (i + 1) / 2; slot(if (i % 2 == 1) -row.toDouble() else row.toDouble(), row - (count / 2) / 2.0) }
            Block.ECHELON -> (0 until count).map { slot(it - (count - 1) / 2.0, it - (count - 1) / 2.0) }
            Block.ABREAST -> (0 until count).map { slot(it - (count - 1) / 2.0, 0.0) }
            Block.STACK -> (0 until count).map { slot(0.0, it - (count - 1) / 2.0) }
            Block.WEDGE -> rows(generateSequence(1) { it + 1 }.take(count).toList())
            Block.FLOCK_DIAMOND -> {
                // Rows grow to the widest row and shrink again: 4 is 1-2-1, 9 is 1-2-3-2-1.
                var widest = 1
                while (widest * widest < count) widest++
                rows((1..widest).toList() + (widest - 1 downTo 1).toList())
            }
            Block.STAR -> ring(if (count < 3) handF else handF + handR / tan(PI / count), 180.0)
            Block.DONUT -> ring(max(0.9, count * 0.33), 90.0)
            Block.DIAMOND -> listOf(Vec(0.0, -1.15), Vec(-0.8, 0.0), Vec(0.8, 0.0), Vec(0.0, 1.15))
                .map { Pose(0, c.x + it.x, c.y + it.y) }
            Block.ZIPPER -> (0 until count).map { Pose(0, c.x + (it - (count - 1) / 2.0) * 0.8, c.y, if (it % 2 == 0) 0.0 else 180.0) }
            Block.LINE -> (0 until count).map { Pose(0, c.x + (it - (count - 1) / 2.0) * 2 * handR, c.y) }
        }
    }

    /** Adds new slots with the given poses (slot ids are assigned here) to every point. */
    fun addPoses(jump: Jump, poses: List<Pose>, stance: Stance = Stance.BELLY, colors: List<Int>? = null, stances: List<Stance>? = null): Pair<Jump, List<Int>> {
        var next = (jump.slots.maxOfOrNull { it.id } ?: 0) + 1
        val placed = poses.map { it.copy(slotId = next++) }
        val slots = placed.mapIndexed { i, p ->
            Slot(p.slotId, colors?.getOrNull(i) ?: PALETTE[(p.slotId - 1) % PALETTE.size], stances?.getOrNull(i) ?: stance)
        }
        val points = jump.points.map { it.copy(poses = it.poses + placed) }
        return jump.copy(slots = jump.slots + slots, points = points) to placed.map { it.slotId }
    }

    fun addBlock(jump: Jump, block: Block, n: Int, c: Vec = Vec.ZERO, stance: Stance = Stance.BELLY): Pair<Jump, List<Int>> {
        val (j, ids) = addPoses(jump, blockPoses(block, n, c, stance), stance)
        val set = ids.toSet()
        return j.copy(points = j.points.map { Grips.autoGrip(j, it, set) }) to ids
    }

    /** Adds a ready-made group flown the way the jump is flown; on a mixed jump head-up and head-down alternate. */
    fun addBlock(jump: Jump, block: Block, n: Int, c: Vec, flying: Flying): Pair<Jump, List<Int>> {
        val poses = blockPoses(block, n, c, flying.stance(0))
        val (j, ids) = addPoses(jump, poses, stances = poses.indices.map { flying.stance(jump.slots.size + it) })
        val set = ids.toSet()
        return j.copy(points = j.points.map { Grips.autoGrip(j, it, set) }) to ids
    }

    fun removeSlots(jump: Jump, ids: Set<Int>): Jump = jump.copy(
        slots = jump.slots.filter { it.id !in ids },
        points = jump.points.map { pt ->
            pt.copy(
                poses = pt.poses.filter { it.slotId !in ids },
                pieces = pt.pieces.map { it.copy(ids = it.ids.filter { id -> id !in ids }) }.filter { it.ids.size >= 2 },
            )
        },
    )

    private fun editPoint(jump: Jump, index: Int, f: (Point) -> Point): Jump =
        jump.copy(points = jump.points.mapIndexed { i, p -> if (i == index) f(p) else p })

    private fun editPoses(jump: Jump, index: Int, ids: Set<Int>, f: (Pose) -> Pose): Jump =
        editPoint(jump, index) { pt -> pt.copy(poses = pt.poses.map { if (it.slotId in ids) f(it) else it }) }

    fun move(jump: Jump, index: Int, ids: Set<Int>, d: Vec): Jump =
        editPoses(jump, index, ids) { it.copy(x = it.x + d.x, y = it.y + d.y) }

    /**
     * A stacked flock: [n] flyers in a wall of rows one above the other, as wingsuit formations are
     * flown and judged against a grid from behind. From above, each lower row sits a little further
     * back so the rows can be told apart.
     */
    fun stackPoses(n: Int, across: Double = 3.2, up: Double = 2.6): List<Pose> {
        var cols = 1
        while (cols * (cols + 1) < n) cols++
        val rows = (n + cols - 1) / cols
        return (0 until n).map { i ->
            val row = i / cols
            val inRow = if (row == rows - 1) n - row * cols else cols
            Pose(0, (i % cols - (inRow - 1) / 2.0) * across, (row - (rows - 1) / 2.0) * 1.4, z = ((rows - 1) / 2.0 - row) * up)
        }
    }

    /** A drag made in the side view: across the screen moves sideways, up the screen moves to a higher level. */
    fun moveSide(jump: Jump, index: Int, ids: Set<Int>, d: Vec): Jump =
        editPoses(jump, index, ids) { it.copy(x = it.x + d.x, z = it.z - d.y) }

    /**
     * The point as seen from the side, by someone standing at the bottom edge of the top view:
     * left and right stay as they are, and height replaces depth. Everyone is drawn full length,
     * upright if they fly head-up, upside down if head-down, lying flat otherwise. People further
     * away come first, so nearer ones are drawn over them.
     */
    fun sideView(jump: Jump, point: Point): Point = joinHands(jump, point, point.copy(
        view = View.SIDE,
        poses = point.poses.sortedBy { it.y }.map { p ->
            val own = jump.stanceOf(p)
            // Wingsuits and canopies keep their own shape: this is the flock seen from behind.
            if (own == Stance.WINGSUIT || own == Stance.CRW || own == Stance.CANOPY_TOP) return@map Pose(p.slotId, p.x, -p.z, 0.0, stance = own)
            val turn = when (own) {
                Stance.SIT, Stance.STAND -> 0.0
                Stance.HEAD_DOWN -> 180.0
                Stance.BACK -> 270.0
                else -> 90.0
            }
            // Head-up and head-down flyers on the same level fly with their heads at each other's
            // chest, not waist to waist: the head-down flyer sits higher and the head-up one lower.
            val drop = when (own) {
                Stance.SIT, Stance.STAND -> HEAD_AT_CHEST
                Stance.HEAD_DOWN -> -HEAD_AT_CHEST
                else -> 0.0
            }
            Pose(p.slotId, p.x, -p.z + drop, turn, stance = Stance.FULL)
        },
    ))

    /**
     * In the side view, brings together the hands of people who hold each other in the formation,
     * so a grip still looks like a grip from the side. Two people holding each other meet hand to
     * hand, halfway; someone holding a person who is not holding back reaches for the nearest part
     * of them. A hand that cannot reach stays where it is.
     */
    private fun joinHands(jump: Jump, from: Point, side: Point): Point {
        val links = Grips.partners(jump, from)
        if (links.isEmpty()) return side
        val poses = side.poses.associateBy { it.slotId }.toMutableMap()
        val busy = HashSet<Pair<Int, Boolean>>()
        fun full(id: Int) = poses[id]?.takeIf { it.stance == Stance.FULL }
        /** The free hand of [id] whose shoulder is nearest to [to]. */
        fun hand(id: Int, to: Vec): Boolean? = full(id)?.let { p ->
            listOf(true, false).filter { (id to it) !in busy }.minByOrNull { (Body.shoulder(p, Stance.FULL, it) - to).len() }
        }
        fun put(id: Int, left: Boolean, at: Vec): Boolean {
            val p = full(id) ?: return false
            val reach = Body.reach(p, Stance.FULL, left, at)
            if (!reach.ok) return false
            poses[id] = Body.withHand(p, left, reach); busy += id to left
            return true
        }
        val done = HashSet<Pair<Int, Int>>()
        for ((a, b) in links) {
            if ((a to b) in done) continue
            val pa = full(a) ?: continue
            val pb = full(b) ?: continue
            val mutual = (b to a) in links
            val ha = hand(a, Body.pos(pb)) ?: continue
            if (mutual) {
                val hb = hand(b, Body.pos(pa))
                if (hb != null) {
                    val mid = (Body.shoulder(pa, Stance.FULL, ha) + Body.shoulder(pb, Stance.FULL, hb)) * 0.5
                    if (Body.reach(pa, Stance.FULL, ha, mid).ok && Body.reach(pb, Stance.FULL, hb, mid).ok) {
                        put(a, ha, mid); put(b, hb, mid)
                        done += a to b; done += b to a
                        continue
                    }
                }
            }
            // Reach for the nearest part of the other person that this hand can get to.
            val from0 = Body.shoulder(pa, Stance.FULL, ha)
            Grips.holds(pb, Stance.FULL).sortedBy { (it - from0).len() }.firstOrNull { Body.reach(pa, Stance.FULL, ha, it).ok }?.let { put(a, ha, it) }
            done += a to b
        }
        return side.copy(poses = side.poses.map { poses.getValue(it.slotId) })
    }

    /**
     * Adjusts a drag so the result is tidy. With [grid], the jumper being held ([anchor]) lands on
     * the nearest grid crossing. With [grip], if a hand ends up close to something it could hold
     * (or someone else's hand ends up close to a dragged jumper), the dragged group shifts so the
     * hand sits exactly on the grip. Returns the movement to apply instead of [d].
     */
    fun snapDrag(jump: Jump, index: Int, ids: Set<Int>, anchor: Int?, d: Vec, grid: Double?, grip: Boolean): Vec {
        var out = d
        val pt = jump.points[index]
        if (grid != null && anchor != null) pt.pose(anchor)?.let { a ->
            out = Vec(((a.x + d.x) / grid).roundToInt() * grid - a.x, ((a.y + d.y) / grid).roundToInt() * grid - a.y)
        }
        if (grip) {
            val moved = move(jump, index, ids, out).points[index]
            var best: Vec? = null
            var bestLen = Body.DRAG_SNAP
            fun consider(v: Vec) { if (v.len() < bestLen) { bestLen = v.len(); best = v } }
            for (m in moved.poses.filter { it.slotId in ids }) for (o in moved.poses.filter { it.slotId !in ids }) {
                val sm = jump.stanceOf(m); val so = jump.stanceOf(o)
                if (Body.hasArms(sm)) for (left in listOf(true, false)) {
                    val h = Body.hand(m, sm, left)
                    Grips.holds(o, so).forEach { consider(it - h) }
                }
                if (Body.hasArms(so)) for (left in listOf(true, false)) {
                    val h = Body.hand(o, so, left)
                    Grips.holds(m, sm).forEach { consider(h - it) }
                }
            }
            best?.let { out += it }
        }
        return out
    }

    fun centroid(point: Point, ids: Set<Int>): Vec {
        val ps = point.poses.filter { it.slotId in ids }
        if (ps.isEmpty()) return Vec.ZERO
        return Vec(ps.sumOf { it.x } / ps.size, ps.sumOf { it.y } / ps.size)
    }

    /** Turns the selection as one piece about its centre. */
    fun rotate(jump: Jump, index: Int, ids: Set<Int>, deg: Double): Jump {
        val c = centroid(jump.points[index], ids)
        return editPoses(jump, index, ids) {
            val p = c + (Body.pos(it) - c).rotate(deg)
            it.copy(x = p.x, y = p.y, heading = normDeg(it.heading + deg))
        }
    }

    /** Rounds each selected jumper's heading to the nearest [step] degrees. */
    /**
     * Puts one hand of a jumper as near to [target] as a real arm allows. With [snap], a hand that
     * ends up close to something it can hold lands exactly on it.
     */
    fun reachHand(jump: Jump, index: Int, slotId: Int, left: Boolean, target: Vec, snap: Boolean): Jump = editPoint(jump, index) { pt ->
        val a = pt.pose(slotId) ?: return@editPoint pt
        val s = jump.stanceOf(a)
        if (!Body.hasArms(s)) return@editPoint pt
        val raw = Body.reach(a, s, left, target)
        var reach = Reach(raw.scale.coerceIn(Body.MIN_ARM, Body.MAX_ARM), raw.angle.coerceIn(-40.0, 170.0), true)
        if (snap) {
            val hand = Body.hand(Body.withHand(a, left, reach), s, left)
            pt.poses.filter { it.slotId != slotId }.flatMap { Grips.holds(it, jump.stanceOf(it)) }
                .filter { (it - hand).len() <= Body.DRAG_SNAP && Body.reach(a, s, left, it).ok }
                .minByOrNull { (it - hand).len() }?.let { reach = Body.reach(a, s, left, it) }
        }
        pt.copy(poses = pt.poses.map { if (it.slotId == slotId) Body.withHand(it, left, reach) else it })
    }

    fun snapHeadings(jump: Jump, index: Int, ids: Set<Int>, step: Double = 15.0): Jump =
        editPoses(jump, index, ids) { it.copy(heading = snapAngle(it.heading, step)) }

    fun setArms(jump: Jump, index: Int, ids: Set<Int>, left: Double?, right: Double?): Jump =
        editPoses(jump, index, ids) {
            it.copy(
                leftArm = (left ?: it.leftArm).coerceIn(Body.MIN_ARM, Body.MAX_ARM),
                rightArm = (right ?: it.rightArm).coerceIn(Body.MIN_ARM, Body.MAX_ARM),
            )
        }

    fun autoGrip(jump: Jump, index: Int, ids: Set<Int>?): Jump = editPoint(jump, index) { Grips.autoGrip(jump, it, ids) }

    /**
     * Sets how the given jumpers fly. With [index], only in that point (they return to their usual
     * position elsewhere); without, for the whole jump.
     */
    fun setStance(jump: Jump, index: Int?, ids: Set<Int>, stance: Stance): Jump =
        if (index != null) editPoses(jump, index, ids) { it.copy(stance = stance.takeIf { s -> s != jump.stanceOf(it.slotId) }) }
        else editSlots(jump, ids) { it.copy(stance = stance) }.let { j ->
            j.copy(points = j.points.map { pt -> pt.copy(poses = pt.poses.map { if (it.slotId in ids) it.copy(stance = null) else it }) })
        }

    fun editSlots(jump: Jump, ids: Set<Int>, f: (Slot) -> Slot): Jump =
        jump.copy(slots = jump.slots.map { if (it.id in ids) f(it) else it })

    /** Adds a new point after [index], starting as a copy of it. */
    fun addPoint(jump: Jump, index: Int): Jump {
        val copy = jump.points[index].copy(name = "")
        return jump.copy(points = jump.points.toMutableList().apply { add(index + 1, copy) })
    }

    fun removePoint(jump: Jump, index: Int): Jump =
        if (jump.points.size <= 1) jump else jump.copy(points = jump.points.filterIndexed { i, _ -> i != index })

    fun renamePoint(jump: Jump, index: Int, name: String): Jump = editPoint(jump, index) { it.copy(name = name) }

    fun setView(jump: Jump, index: Int, view: View): Jump = editPoint(jump, index) { it.copy(view = view) }

    /**
     * Repeats the selected section around [center] so the formation has [sections] matching parts.
     * With [mirror], every other part is a mirror image. Copies follow the source through every point.
     */
    fun symmetrize(jump: Jump, ids: Set<Int>, sections: Int, mirror: Boolean, center: Vec = Vec.ZERO): Pair<Jump, List<Int>> {
        require(sections in 2..10) { "sections must be 2..10" }
        val sources = jump.slots.filter { it.id in ids }
        var next = (jump.slots.maxOfOrNull { it.id } ?: 0) + 1
        val newSlots = ArrayList<Slot>()
        val copies = ArrayList<Triple<Int, Int, Int>>() // source id, new id, section
        for (k in 1 until sections) for (s in sources) {
            newSlots += s.copy(id = next, personId = null)
            copies += Triple(s.id, next, k)
            next++
        }
        val points = jump.points.map { pt ->
            pt.copy(poses = pt.poses + copies.mapNotNull { (src, id, k) ->
                val p = pt.pose(src) ?: return@mapNotNull null
                val flip = mirror && k % 2 == 1
                var v = Body.pos(p) - center
                var h = p.heading
                if (flip) { v = Vec(-v.x, v.y); h = -h }
                v = center + v.rotate(360.0 * k / sections)
                val turned = p.copy(slotId = id, x = v.x, y = v.y, heading = normDeg(h + 360.0 * k / sections))
                if (flip) turned.copy(leftArm = p.rightArm, rightArm = p.leftArm, leftAngle = p.rightAngle, rightAngle = p.leftAngle) else turned
            })
        }
        return jump.copy(slots = jump.slots + newSlots, points = points) to copies.map { it.second }
    }

    /** A turn of [d] degrees (the shorter way), changed to go the way [turn] asks: a full circle if there is nothing to turn. */
    private fun turned(d: Double, turn: Int): Double = when {
        turn > 0 -> if (d > 1e-6) d else d + 360
        turn < 0 -> if (d < -1e-6) d else d - 360
        else -> d
    }

    /** How a piece gets from one point to the next: from middle [c0] to middle [c1], turning [theta] degrees. */
    private class Motion(val c0: Vec, val c1: Vec, val theta: Double)

    private fun motion(a: Point, b: Point, piece: Piece): Motion? {
        val pairs = piece.ids.mapNotNull { id -> a.pose(id)?.let { p -> b.pose(id)?.let { q -> p to q } } }
        if (pairs.isEmpty()) return null
        fun middle(ps: List<Pose>) = Vec(ps.sumOf { it.x } / ps.size, ps.sumOf { it.y } / ps.size)
        val c0 = middle(pairs.map { it.first }); val c1 = middle(pairs.map { it.second })
        // The turn that best carries where everyone was (around the middle) onto where they end up.
        var cross = 0.0; var dot = 0.0
        for ((p, q) in pairs) { val u = Body.pos(p) - c0; val v = Body.pos(q) - c1; cross += u.x * v.y - u.y * v.x; dot += u.dot(v) }
        val shorter = if (kotlin.math.hypot(cross, dot) < 1e-6) normDeg(pairs[0].second.heading - pairs[0].first.heading)
        else kotlin.math.atan2(cross, dot) * 180 / PI
        return Motion(c0, c1, turned(shorter, piece.turn))
    }

    /**
     * The picture part-way between two points, for animating the transition. Each jumper flies
     * straight to their next place, turning the way their pose in [b] asks. Jumpers in one of [b]'s
     * pieces instead move with the piece: its middle flies straight and the piece turns about it.
     */
    fun interpolate(a: Point, b: Point, t: Double): Point {
        val motions = b.pieces.associateWith { motion(a, b, it) }
        return a.copy(
            poses = a.poses.map { p ->
                val q = b.pose(p.slotId) ?: return@map p
                fun mix(u: Double, v: Double) = u + (v - u) * t
                val m = b.piece(p.slotId)?.let { motions[it] }
                val at: Vec
                val heading: Double
                if (m != null) {
                    val arm = Body.pos(p) - m.c0
                    // Where turning with the piece alone would leave this jumper; any difference is flown out along the way.
                    val rigidEnd = m.c1 + arm.rotate(m.theta)
                    at = m.c0 + (m.c1 - m.c0) * t + arm.rotate(m.theta * t) + (Body.pos(q) - rigidEnd) * t
                    heading = p.heading + m.theta * t + normDeg(q.heading - (p.heading + m.theta)) * t
                } else {
                    at = Vec(mix(p.x, q.x), mix(p.y, q.y))
                    heading = p.heading + turned(normDeg(q.heading - p.heading), q.turn) * t
                }
                p.copy(
                    x = at.x, y = at.y, z = mix(p.z, q.z), heading = normDeg(heading),
                    leftArm = mix(p.leftArm, q.leftArm), rightArm = mix(p.rightArm, q.rightArm),
                    leftAngle = mix(p.leftAngle, q.leftAngle), rightAngle = mix(p.rightAngle, q.rightAngle),
                    stance = if (t < 0.5) p.stance else q.stance,
                )
            }
        )
    }

    /**
     * Sets which way the given jumpers turn on the way into a point (0 the shorter way, 1 clockwise,
     * -1 anticlockwise). For someone in a piece, it is the piece that is told.
     */
    fun setTurn(jump: Jump, index: Int, ids: Set<Int>, turn: Int): Jump = editPoint(jump, index) { pt ->
        pt.copy(
            pieces = pt.pieces.map { if (it.ids.any { id -> id in ids }) it.copy(turn = turn) else it },
            poses = pt.poses.map { if (it.slotId in ids && pt.piece(it.slotId) == null) it.copy(turn = turn) else it },
        )
    }

    /** The way the given jumpers turn into the point, if they all turn the same way; otherwise null. */
    fun turnOf(point: Point, ids: Set<Int>): Int? =
        point.poses.filter { it.slotId in ids }.map { point.piece(it.slotId)?.turn ?: it.turn }.distinct().singleOrNull()

    /** Makes the given jumpers fly into the point as one piece, taking them out of any piece they were in. */
    fun makePiece(jump: Jump, index: Int, ids: Set<Int>): Jump = editPoint(jump, index) { pt ->
        val rest = pt.pieces.map { it.copy(ids = it.ids.filter { id -> id !in ids }) }.filter { it.ids.size >= 2 }
        if (ids.size < 2) pt.copy(pieces = rest) else pt.copy(pieces = rest + Piece(ids.sorted()))
    }

    /** Breaks up every piece that any of the given jumpers is in. */
    fun splitPieces(jump: Jump, index: Int, ids: Set<Int>): Jump =
        editPoint(jump, index) { pt -> pt.copy(pieces = pt.pieces.filter { it.ids.none { id -> id in ids } }) }

    /** Slots whose centre lies inside the closed polygon [path]. */
    fun inside(point: Point, path: List<Vec>): Set<Int> = point.poses.filter { p ->
        var odd = false
        var j = path.size - 1
        for (i in path.indices) {
            val a = path[i]; val b = path[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) odd = !odd
            j = i
        }
        odd
    }.map { it.slotId }.toSet()

    fun hit(point: Point, at: Vec): Int? = point.poses.lastOrNull { (Body.pos(it) - at).len() <= Body.HIT_RADIUS }?.slotId
}

/** Unlimited undo and redo over immutable snapshots. */
class History<T>(initial: T) {
    private val past = ArrayList<T>()
    private val future = ArrayList<T>()
    var current: T = initial
        private set
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun push(next: T) {
        if (next == current) return
        past += current
        current = next
        future.clear()
    }

    fun undo() {
        if (past.isEmpty()) return
        future += current
        current = past.removeAt(past.size - 1)
    }

    fun redo() {
        if (future.isEmpty()) return
        past += current
        current = future.removeAt(future.size - 1)
    }
}
