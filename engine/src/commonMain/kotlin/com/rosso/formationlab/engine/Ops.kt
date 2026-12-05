package com.rosso.formationlab.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

enum class Block(val title: String, val fixedCount: Int? = null) {
    STAR("Star"), DONUT("Donut"), DIAMOND("Diamond", 4), ZIPPER("Zipper"), LINE("Line")
}

fun snapAngle(deg: Double, step: Double = 15.0): Double = normDeg((deg / step).roundToInt() * step)

object Ops {
    private val handF = 0.45 + Body.ARM * cos(PI / 4)
    private val handR = 0.25 + Body.ARM * sin(PI / 4)

    /** Belly-jumper layouts for the ready-made groups, centred on [c]. */
    fun blockPoses(block: Block, n: Int, c: Vec = Vec.ZERO): List<Pose> {
        val count = block.fixedCount ?: n
        fun ring(r: Double, turn: Double) = (0 until count).map { i ->
            val th = 360.0 * i / count
            val p = c + Vec(0.0, -r).rotate(th)
            Pose(0, p.x, p.y, normDeg(th + turn))
        }
        return when (block) {
            Block.STAR -> ring(if (count < 3) handF else handF + handR / tan(PI / count), 180.0)
            Block.DONUT -> ring(max(0.9, count * 0.33), 90.0)
            Block.DIAMOND -> listOf(Vec(0.0, -1.15), Vec(-0.8, 0.0), Vec(0.8, 0.0), Vec(0.0, 1.15))
                .map { Pose(0, c.x + it.x, c.y + it.y) }
            Block.ZIPPER -> (0 until count).map { Pose(0, c.x + (it - (count - 1) / 2.0) * 0.8, c.y, if (it % 2 == 0) 0.0 else 180.0) }
            Block.LINE -> (0 until count).map { Pose(0, c.x + (it - (count - 1) / 2.0) * 2 * handR, c.y) }
        }
    }

    /** Adds new slots with the given poses (slot ids are assigned here) to every point. */
    fun addPoses(jump: Jump, poses: List<Pose>, stance: Stance = Stance.BELLY, colors: List<Int>? = null): Pair<Jump, List<Int>> {
        var next = (jump.slots.maxOfOrNull { it.id } ?: 0) + 1
        val placed = poses.map { it.copy(slotId = next++) }
        val slots = placed.mapIndexed { i, p ->
            Slot(p.slotId, colors?.getOrNull(i) ?: PALETTE[(p.slotId - 1) % PALETTE.size], stance)
        }
        val points = jump.points.map { it.copy(poses = it.poses + placed) }
        return jump.copy(slots = jump.slots + slots, points = points) to placed.map { it.slotId }
    }

    fun addBlock(jump: Jump, block: Block, n: Int, c: Vec = Vec.ZERO): Pair<Jump, List<Int>> {
        val (j, ids) = addPoses(jump, blockPoses(block, n, c))
        val set = ids.toSet()
        return j.copy(points = j.points.map { Grips.autoGrip(j, it, set) }) to ids
    }

    fun removeSlots(jump: Jump, ids: Set<Int>): Jump = jump.copy(
        slots = jump.slots.filter { it.id !in ids },
        points = jump.points.map { pt -> pt.copy(poses = pt.poses.filter { it.slotId !in ids }) },
    )

    private fun editPoint(jump: Jump, index: Int, f: (Point) -> Point): Jump =
        jump.copy(points = jump.points.mapIndexed { i, p -> if (i == index) f(p) else p })

    private fun editPoses(jump: Jump, index: Int, ids: Set<Int>, f: (Pose) -> Pose): Jump =
        editPoint(jump, index) { pt -> pt.copy(poses = pt.poses.map { if (it.slotId in ids) f(it) else it }) }

    fun move(jump: Jump, index: Int, ids: Set<Int>, d: Vec): Jump =
        editPoses(jump, index, ids) { it.copy(x = it.x + d.x, y = it.y + d.y) }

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

    /** The picture part-way between two points, for animating the transition. */
    fun interpolate(a: Point, b: Point, t: Double): Point = a.copy(
        poses = a.poses.map { p ->
            val q = b.pose(p.slotId) ?: return@map p
            fun mix(u: Double, v: Double) = u + (v - u) * t
            p.copy(
                x = mix(p.x, q.x), y = mix(p.y, q.y),
                heading = normDeg(p.heading + normDeg(q.heading - p.heading) * t),
                leftArm = mix(p.leftArm, q.leftArm), rightArm = mix(p.rightArm, q.rightArm),
                leftAngle = mix(p.leftAngle, q.leftAngle), rightAngle = mix(p.rightAngle, q.rightAngle),
            )
        }
    )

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
