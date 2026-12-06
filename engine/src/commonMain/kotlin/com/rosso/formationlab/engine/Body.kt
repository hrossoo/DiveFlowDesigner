package com.rosso.formationlab.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

data class Vec(val x: Double, val y: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Double) = Vec(x * k, y * k)
    fun len() = hypot(x, y)
    fun dot(o: Vec) = x * o.x + y * o.y
    fun rotate(deg: Double): Vec {
        val r = deg * PI / 180
        return Vec(x * cos(r) - y * sin(r), x * sin(r) + y * cos(r))
    }

    companion object {
        val ZERO = Vec(0.0, 0.0)
    }
}

/** A number with a fixed count of decimals, e.g. fixed(1.4249, 2) = "1.42". Works the same on every platform. */
fun fixed(v: Double, decimals: Int): String {
    val scale = 10.0.pow(decimals).toLong()
    val n = (abs(v) * scale).roundToLong()
    val whole = (n / scale).toString()
    val sign = if (v < 0 && n != 0L) "-" else ""
    return if (decimals == 0) sign + whole else sign + whole + "." + (n % scale).toString().padStart(decimals, '0')
}

fun normDeg(d: Double): Double {
    var a = d % 360.0
    if (a > 180.0) a -= 360.0
    if (a <= -180.0) a += 360.0
    return a
}

/** Body dimensions in metres, seen from above. */
object Body {
    const val ARM = 0.6
    const val MIN_ARM = 0.4
    const val MAX_ARM = 1.5
    const val GRIP_TOL = 0.18
    const val SNAP_RADIUS = 0.7
    /** How close a dragged hand must come to a grip before the jumper jumps onto it. */
    const val DRAG_SNAP = 0.3
    /** Spacing of the snap grid, in metres. */
    const val GRID = 0.25
    const val HIT_RADIUS = 0.6

    /** Belly or back: lying flat, seen full length from above. */
    fun flat(s: Stance) = s == Stance.BELLY || s == Stance.BACK || s == Stance.FULL

    fun hasArms(s: Stance) = flat(s) || s.vertical

    private fun shoulderF(s: Stance) = if (flat(s)) 0.45 else 0.0
    private fun shoulderR(s: Stance) = if (flat(s)) 0.25 else 0.22

    fun pos(p: Pose) = Vec(p.x, p.y)
    fun fwd(p: Pose): Vec = Vec(0.0, -1.0).rotate(p.heading)
    fun right(p: Pose): Vec = Vec(1.0, 0.0).rotate(p.heading)

    /** A point given as metres forward and metres to the jumper's right. */
    fun at(p: Pose, f: Double, r: Double): Vec = pos(p) + fwd(p) * f + right(p) * r

    fun shoulder(p: Pose, s: Stance, left: Boolean): Vec =
        at(p, shoulderF(s), if (left) -shoulderR(s) else shoulderR(s))

    fun hand(p: Pose, s: Stance, left: Boolean): Vec {
        val scale = if (left) p.leftArm else p.rightArm
        val a = (if (left) p.leftAngle else p.rightAngle) * PI / 180
        val outward = right(p) * (if (left) -1.0 else 1.0)
        return shoulder(p, s, left) + (fwd(p) * cos(a) + outward * sin(a)) * (ARM * scale)
    }

    fun head(p: Pose, s: Stance): Vec = at(p, if (flat(s)) 0.72 else 0.0, 0.0)

    /** What a foot grip takes hold of: the feet of a head-down flyer, the ankles of a flat one, the knees of a sit flyer. */
    fun feet(p: Pose, s: Stance): List<Vec> = when {
        s == Stance.HEAD_DOWN -> feetUp(p)
        flat(s) -> legs(p, s).let { listOf(it[1], it[3]) }
        else -> legs(p, s)
    }

    /** Feet of a head-down flyer, which are what you see from above. Left first. */
    fun feetUp(p: Pose): List<Vec> = listOf(at(p, 0.1, -0.13), at(p, 0.1, 0.13))

    /** Knee then ankle for each leg, left first. Empty for stances with no legs to grip. */
    fun legs(p: Pose, s: Stance): List<Vec> = when (s) {
        Stance.BELLY, Stance.BACK, Stance.FULL -> listOf(at(p, -0.45, -0.25), at(p, -0.9, -0.3), at(p, -0.45, 0.25), at(p, -0.9, 0.3))
        Stance.SIT -> listOf(at(p, 0.4, -0.18), at(p, 0.4, 0.18))
        else -> emptyList()
    }

    /** Outline polygon for stances drawn as a shape rather than a body. */
    fun outline(p: Pose, s: Stance): List<Vec> = when (s) {
        Stance.WINGSUIT -> listOf(at(p, 0.85, 0.0), at(p, 0.15, 0.95), at(p, -0.9, 0.4), at(p, -0.9, -0.4), at(p, 0.15, -0.95))
        // Front view: the canopy sits above the pilot, who hangs at the pose's own position.
        Stance.CRW -> listOf(at(p, 2.85, -1.6), at(p, 2.85, 1.6), at(p, 2.4, 1.6), at(p, 2.4, -1.6))
        // Top view: the wing with the pilot just ahead of its leading edge.
        Stance.CANOPY_TOP -> listOf(at(p, 0.6, -1.5), at(p, 0.6, 1.5), at(p, -0.6, 1.5), at(p, -0.6, -1.5))
        else -> emptyList()
    }

    /** Every point that counts toward how much room the jumper takes. */
    fun extent(p: Pose, s: Stance): List<Vec> = when (s) {
        Stance.WINGSUIT -> outline(p, s)
        Stance.CRW -> outline(p, s) + listOf(at(p, -0.9, -0.25), at(p, -0.9, 0.25))
        Stance.CANOPY_TOP -> outline(p, s) + at(p, 1.15, 0.0)
        else -> listOf(head(p, s), hand(p, s, true), hand(p, s, false)) + legs(p, s) +
            listOf(at(p, 0.3, 0.0), at(p, -0.3, 0.0), at(p, 0.0, 0.3), at(p, 0.0, -0.3))
    }

    /** Arm settings that put the hand on [target], with whether a real arm could do it. */
    fun reach(p: Pose, s: Stance, left: Boolean, target: Vec): Reach {
        val v = target - shoulder(p, s, left)
        val outward = right(p) * (if (left) -1.0 else 1.0)
        val angle = atan2(v.dot(outward), v.dot(fwd(p))) * 180 / PI
        val scale = v.len() / ARM
        val ok = scale in MIN_ARM..MAX_ARM && angle in -40.0..170.0
        return Reach(scale, angle, ok)
    }

    fun withHand(p: Pose, left: Boolean, r: Reach): Pose =
        if (left) p.copy(leftArm = r.scale, leftAngle = r.angle) else p.copy(rightArm = r.scale, rightAngle = r.angle)
}

data class Reach(val scale: Double, val angle: Double, val ok: Boolean)
