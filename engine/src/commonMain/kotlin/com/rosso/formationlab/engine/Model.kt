package com.rosso.formationlab.engine

import kotlinx.serialization.Serializable

/** Body position of a jumper, which decides the top-down footprint and whether they take grips. */
@Serializable
enum class Stance(val title: String) {
    BELLY("Belly"),
    SIT("Head-up (sit)"),
    STAND("Head-up (stand)"),
    HEAD_DOWN("Head-down"),
    WINGSUIT("Wingsuit"),
    /** A canopy and its pilot seen from the front, the way canopy formations are drawn. */
    CRW("Canopy (CRW)"),
    /** A canopy seen from above, for flying next to wingsuits (XRW). */
    CANOPY_TOP("Canopy from above"),
    /** Flying on the back, belly to the sky. */
    BACK("Back"),
    /** A whole body seen from the side: used in side-view points, where the heading is the tilt of the body (0 = head up, 180 = head down). */
    FULL("Full length (side view)");

    /** Flying upright or inverted: seen from above as a compact round shape rather than a full body. */
    val vertical get() = this == SIT || this == STAND || this == HEAD_DOWN
}

/** How a jump is flown, which decides the body position of jumpers as they are added. */
@Serializable
enum class Flying(val title: String) {
    BELLY("Belly"), HEAD_UP("Head-up"), HEAD_DOWN("Head-down"), MIXED("Mixed"),
    WINGSUIT("Wingsuit flock"), CANOPY("Canopy (CRW)"), XRW("XRW");

    /** Horizontal flying: wingsuits and canopies travel across the sky and fly slots, not grips. */
    val horizontal get() = this == WINGSUIT || this == CANOPY || this == XRW

    /** Vertical flying: head-up, head-down or both, where formations can be stacked at different levels. */
    val vertical get() = this == HEAD_UP || this == HEAD_DOWN || this == MIXED

    /**
     * Body position of the n-th flyer on the jump, counting from 0. Mixed alternates head-up and
     * head-down. XRW starts with a canopy and adds wingsuits around it.
     */
    fun stance(n: Int): Stance = when (this) {
        BELLY -> Stance.BELLY
        HEAD_UP -> Stance.SIT
        HEAD_DOWN -> Stance.HEAD_DOWN
        MIXED -> if (n % 2 == 0) Stance.SIT else Stance.HEAD_DOWN
        WINGSUIT -> Stance.WINGSUIT
        CANOPY -> Stance.CRW
        XRW -> if (n % 3 == 0) Stance.CANOPY_TOP else Stance.WINGSUIT
    }
}

/** One position in the dive. A slot exists in every point; a person and an aircraft can be attached. */
@Serializable
data class Slot(
    val id: Int,
    val color: Int,
    val stance: Stance = Stance.BELLY,
    val personId: Int? = null,
    val aircraftId: Int? = null,
    /** Which seat of its plane the jumper sits in (see [Seating]); null if not seated yet. */
    val seat: Int? = null,
)

/**
 * Where a slot is in one point. Units are metres; heading is degrees clockwise from "up".
 * Arm length is a scale on the neutral arm; arm angle is degrees outward from straight ahead.
 */
@Serializable
data class Pose(
    val slotId: Int,
    val x: Double,
    val y: Double,
    val heading: Double = 0.0,
    val leftArm: Double = 1.0,
    val rightArm: Double = 1.0,
    val leftAngle: Double = 45.0,
    val rightAngle: Double = 45.0,
    /** Body position in this point only, when it differs from the slot's usual one (as in VFS and MFS). */
    val stance: Stance? = null,
    /** Height above the level of the formation, in metres (up is positive). Only shows in the side view. */
    val z: Double = 0.0,
    /** Which way this jumper turns on the way into this point: 0 the shorter way, 1 clockwise, -1 anticlockwise. */
    val turn: Int = 0,
)

/**
 * Jumpers who fly into a point as one piece: they keep their places relative to each other and the
 * piece turns about its own middle, as the pieces of a block move do. [turn] is the way the piece
 * turns: 0 the shorter way, 1 clockwise, -1 anticlockwise.
 */
@Serializable
data class Piece(val ids: List<Int>, val turn: Int = 0)

/** Where a point is looked at from. Most are seen from above; MFS also draws some from the side or from below. */
@Serializable
enum class View(val title: String) { TOP("From above"), SIDE("From the side"), BELOW("From below") }

@Serializable
data class Point(
    val name: String = "", val poses: List<Pose> = emptyList(), val view: View = View.TOP,
    /** The frame before exit: everyone in their seat, drawn inside the cabin of their plane. */
    val plane: Boolean = false,
    /** Groups that fly into this point as one piece. Nobody is in two. */
    val pieces: List<Piece> = emptyList(),
) {
    fun piece(slotId: Int): Piece? = pieces.firstOrNull { slotId in it.ids }
    fun pose(slotId: Int): Pose? = poses.firstOrNull { it.slotId == slotId }
}

@Serializable
data class Person(val id: Int, val name: String)

enum class DoorSide(val title: String) { LEFT("Left side"), RIGHT("Right side"), TAIL("Tail ramp") }

/**
 * A plane on the jump. The door is the opening jumpers exit through, in metres. Seating is a grid:
 * [abreast] jumpers across, rows running from the front (row 0) to the back. [doorAt] is how far
 * back the door sits along the cabin, from 0 (front) to 1 (rear).
 */
@Serializable
data class Aircraft(
    val id: Int,
    val name: String,
    val capacity: Int,
    val lead: Boolean = false,
    val doorWidth: Double = 1.2,
    val doorHeight: Double = 1.2,
    val abreast: Int = 2,
    val doorSide: DoorSide = DoorSide.LEFT,
    val doorAt: Double = 1.0,
    /** How many jumpers climb out and hang outside the door before the count to exit. */
    val floaters: Int = 0,
)

@Serializable
data class Jump(
    val format: Int = 1,
    val name: String = "Untitled",
    val slots: List<Slot> = emptyList(),
    val points: List<Point> = listOf(Point()),
    val roster: List<Person> = emptyList(),
    val aircraft: List<Aircraft> = emptyList(),
    val tunnelFt: Double? = null,
    /** Which load this jump is on, e.g. "Load 3" or "10:40". Jumps sharing a load are checked for people booked twice. */
    val load: String = "",
    /** How this jump is flown. New jumpers and groups are added to match. */
    val flying: Flying = Flying.BELLY,
) {
    fun slot(id: Int): Slot? = slots.firstOrNull { it.id == id }
    fun stanceOf(id: Int): Stance = slot(id)?.stance ?: Stance.BELLY

    /** How the jumper is flying in one particular point. */
    fun stanceOf(pose: Pose): Stance = pose.stance ?: stanceOf(pose.slotId)
    fun person(id: Int?): Person? = roster.firstOrNull { it.id == id }

    /** Short text drawn on the jumper: the slot number. */
    fun number(slotId: Int): String = slotId.toString()

    /** Name for lists and manifests: the assigned person, or "Slot n". */
    fun label(slotId: Int): String = person(slot(slotId)?.personId)?.name ?: "Slot $slotId"
}

val PALETTE: List<Int> = listOf(
    0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFDD835, 0xFF8E24AA, 0xFFFB8C00,
    0xFF00ACC1, 0xFFD81B60, 0xFF6D4C41, 0xFF546E7A, 0xFF7CB342, 0xFF3949AB,
).map { it.toInt() }
