package com.rosso.formationlab.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/** A kind of jump plane, with typical figures. [approximate] marks figures that are estimates. */
data class PlaneType(
    val name: String,
    val jumpers: Int,
    val doorWidth: Double,
    val doorHeight: Double,
    val abreast: Int,
    val doorSide: DoorSide,
    val doorAt: Double,
    val approximate: Boolean = false,
) {
    fun toAircraft(id: Int, name: String = this.name, lead: Boolean = false) =
        Aircraft(id, name, jumpers, lead, doorWidth, doorHeight, abreast, doorSide, doorAt)
}

object Planes {
    const val INCH = 0.0254

    /** Typical jump-plane figures. Doors and loads vary between individual aircraft and conversions. */
    val TYPES: List<PlaneType> = listOf(
        // Sourced: Twin Otter cargo door 56 x 50 in (De Havilland, Kenn Borek); Caravan cargo door 49 x 50 in.
        PlaneType("DHC-6 Twin Otter", 22, 1.42, 1.27, 2, DoorSide.LEFT, 1.0),
        PlaneType("Cessna 208 Caravan", 14, 1.24, 1.27, 2, DoorSide.LEFT, 1.0),
        // Everything below is approximate: door figures are estimates or unconfirmed, loads are typical.
        PlaneType("Cessna 208B Grand Caravan", 17, 1.24, 1.27, 2, DoorSide.LEFT, 1.0, approximate = true),
        PlaneType("Cessna 182", 4, 0.9, 1.0, 1, DoorSide.RIGHT, 0.0, approximate = true),
        PlaneType("Cessna 206", 5, 1.1, 1.0, 2, DoorSide.RIGHT, 1.0, approximate = true),
        PlaneType("PAC 750XL", 17, 1.25, 1.15, 2, DoorSide.LEFT, 1.0, approximate = true),
        PlaneType("Pilatus PC-6 Porter", 10, 1.58, 1.04, 2, DoorSide.RIGHT, 0.5, approximate = true),
        PlaneType("Quest Kodiak 100", 14, 1.25, 1.25, 2, DoorSide.LEFT, 1.0, approximate = true),
        PlaneType("Let L-410", 18, 1.25, 1.46, 2, DoorSide.LEFT, 1.0, approximate = true),
        // King Air 90: 0.69 x 1.30 m is the standard airstair door from a spec listing; no jump-door figure found.
        PlaneType("Beechcraft King Air 90", 14, 0.69, 1.3, 2, DoorSide.LEFT, 1.0, approximate = true),
        // Beech 99: no jump-door figure found. This is the cargo door from one listing (53.5 x 51.5 in);
        // another source says 50 x 50 in. Load of 18 is from a single for-sale ad.
        PlaneType("Beechcraft 99", 18, 1.36, 1.31, 2, DoorSide.LEFT, 1.0, approximate = true),
        PlaneType("Antonov An-2", 12, 0.8, 1.4, 2, DoorSide.LEFT, 1.0, approximate = true),
        // Skyvan: rear door described as the size of the 6 ft 6 in square hold; a military operator's sheet
        // gives the ramp door as 1.98 m wide x 1.62 m high. Three abreast is sourced; loads quoted run 18 to 23.
        PlaneType("Short SC.7 Skyvan", 22, 1.98, 1.98, 3, DoorSide.TAIL, 1.0, approximate = true),
        PlaneType("CASA C-212", 28, 1.7, 1.8, 3, DoorSide.TAIL, 1.0, approximate = true),
    )

    fun describeDoor(w: Double, h: Double): String =
        "${fixed(w, 2)} x ${fixed(h, 2)} m (${(w / INCH).roundToInt()} x ${(h / INCH).roundToInt()} in)"
}

/** Where jumpers sit in a plane. Seats are numbered across each row, front row first. */
object Seating {
    fun rows(a: Aircraft): Int = (a.capacity + a.abreast - 1) / a.abreast
    fun row(a: Aircraft, seat: Int) = seat / a.abreast
    fun col(a: Aircraft, seat: Int) = seat % a.abreast

    /** The seat a slot occupies, by seat number, for one plane. */
    fun occupants(jump: Jump, aircraftId: Int): Map<Int, Slot> =
        jump.slots.filter { it.aircraftId == aircraftId && it.seat != null }.associateBy { it.seat!! }

    fun unseated(jump: Jump, aircraftId: Int): List<Slot> = jump.slots.filter { it.aircraftId == aircraftId && it.seat == null }

    /**
     * Puts a slot in a seat of its own plane (null stands them up). If someone is already there,
     * the two swap, so a seat never holds two jumpers.
     */
    fun seat(jump: Jump, slotId: Int, seat: Int?): Jump {
        val mover = jump.slot(slotId) ?: return jump
        val plane = jump.aircraft.firstOrNull { it.id == mover.aircraftId } ?: return jump
        if (seat != null && seat !in 0 until plane.capacity) return jump
        return jump.copy(slots = jump.slots.map {
            when {
                it.id == slotId -> it.copy(seat = seat)
                seat != null && it.aircraftId == plane.id && it.seat == seat -> it.copy(seat = mover.seat)
                else -> it
            }
        })
    }

    private fun doorDistance(a: Aircraft, seat: Int): Int {
        val (dr, dc) = doorSeat(a)
        return abs(row(a, seat) - dr) * 10 + abs(col(a, seat) - dc)
    }

    /** Seats everyone on the plane who is standing: free seats nearest the door go first, to the lowest slot numbers. */
    fun autoSeat(jump: Jump, aircraftId: Int): Jump {
        val plane = jump.aircraft.firstOrNull { it.id == aircraftId } ?: return jump
        val taken = occupants(jump, aircraftId).keys
        val free = (0 until plane.capacity).filter { it !in taken }.sortedBy { doorDistance(plane, it) }.iterator()
        val give = unseated(jump, aircraftId).sortedBy { it.id }.mapNotNull { s -> if (free.hasNext()) s.id to free.next() else null }.toMap()
        return jump.copy(slots = jump.slots.map { s -> give[s.id]?.let { s.copy(seat = it) } ?: s })
    }

    fun clear(jump: Jump, aircraftId: Int): Jump =
        jump.copy(slots = jump.slots.map { if (it.aircraftId == aircraftId) it.copy(seat = null) else it })

    /** Row and column of the seat right by the door. */
    fun doorSeat(a: Aircraft): Pair<Int, Int> = when (a.doorSide) {
        DoorSide.TAIL -> rows(a) - 1 to (a.abreast - 1) / 2
        DoorSide.LEFT -> (a.doorAt * (rows(a) - 1)).roundToInt() to 0
        DoorSide.RIGHT -> (a.doorAt * (rows(a) - 1)).roundToInt() to a.abreast - 1
    }

    /** Seated jumpers, nearest the door first: a rough guide to who can get out in what order. */
    fun exitOrder(jump: Jump, aircraftId: Int): List<Slot> {
        val plane = jump.aircraft.firstOrNull { it.id == aircraftId } ?: return emptyList()
        return occupants(jump, aircraftId).values.sortedWith(compareBy({ doorDistance(plane, it.seat!!) }, { it.id }))
    }
}

/**
 * The frame before exit: the planes side by side, seen from above with the nose at the top, and
 * everyone sitting in their seat. It is kept as the first point of the jump, so playing the dive
 * starts in the plane.
 */
object Boarding {
    /** One seat, in metres. */
    const val SEAT = 0.8
    private const val WALL = 0.25
    private const val NOSE = 1.0
    private const val GAP = 1.5
    const val NAME = "In the plane"

    /** A plane's cabin in the frame: its top-left corner and size, in metres. */
    class Cabin(val aircraft: Aircraft, val corner: Vec, val width: Double, val length: Double) {
        fun seat(n: Int): Vec = Vec(
            corner.x + WALL + (Seating.col(aircraft, n) + 0.5) * SEAT,
            corner.y + NOSE + (Seating.row(aircraft, n) + 0.5) * SEAT,
        )
    }

    fun cabins(jump: Jump): List<Cabin> {
        val sizes = jump.aircraft.map { a -> (a.abreast * SEAT + 2 * WALL) to (Seating.rows(a) * SEAT + NOSE + WALL) }
        var x = -(sizes.sumOf { it.first } + GAP * (sizes.size - 1)) / 2
        return jump.aircraft.mapIndexed { i, a ->
            Cabin(a, Vec(x, -sizes[i].second / 2), sizes[i].first, sizes[i].second).also { x += sizes[i].first + GAP }
        }
    }

    /**
     * Makes the first point the plane frame. Anyone not yet on a plane goes on the first one with
     * room, everyone without a seat gets the free seat nearest the door, and each jumper is put on
     * their seat, sitting and facing the tail. With no planes on the jump, the frame is removed.
     */
    fun apply(jump: Jump): Jump {
        val rest = jump.points.filter { !it.plane }
        if (jump.aircraft.isEmpty() || rest.isEmpty()) return if (rest.isEmpty()) jump else jump.copy(points = rest)
        // Fill planes in order with the people who have none.
        val room = jump.aircraft.associate { a -> a.id to a.capacity - jump.slots.count { it.aircraftId == a.id } }.toMutableMap()
        var loaded = jump.copy(slots = jump.slots.map { s ->
            if (s.aircraftId != null) return@map s
            val a = jump.aircraft.firstOrNull { (room[it.id] ?: 0) > 0 } ?: return@map s
            room[a.id] = room.getValue(a.id) - 1
            s.copy(aircraftId = a.id)
        })
        for (a in loaded.aircraft) loaded = Seating.autoSeat(loaded, a.id)
        val cabins = cabins(loaded)
        // People with no seat (the planes are full) wait in a line under the planes.
        val bottom = cabins.maxOf { it.corner.y + it.length } + 1.2
        var waiting = 0
        val standing = loaded.slots.count { s -> s.seat == null || cabins.none { it.aircraft.id == s.aircraftId } }
        val poses = loaded.slots.map { s ->
            val cabin = cabins.firstOrNull { it.aircraft.id == s.aircraftId }
            val at = if (cabin != null && s.seat != null) cabin.seat(s.seat) else Vec((waiting++ - (standing - 1) / 2.0) * SEAT, bottom)
            Pose(s.id, at.x, at.y, 180.0, 0.5, 0.5, 20.0, 20.0, stance = Stance.SIT)
        }
        return loaded.copy(points = listOf(Point(NAME, poses, plane = true)) + rest)
    }
}
