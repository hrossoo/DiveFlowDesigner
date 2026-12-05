package com.rosso.formationlab.engine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Room a point takes up, and whether it fits a wind tunnel. */
object Space {
    val TUNNELS_FT = listOf(12.0, 14.0, 16.0, 17.0, 32.0)
    const val FT = 0.3048

    data class Circle(val center: Vec, val radius: Double)

    /** Smallest circle (to a close approximation) around every jumper in the point. */
    fun enclosing(jump: Jump, point: Point): Circle {
        val pts = point.poses.flatMap { Body.extent(it, jump.stanceOf(it.slotId)) }
        if (pts.isEmpty()) return Circle(Vec.ZERO, 0.0)
        var c = Vec(pts.sumOf { it.x } / pts.size, pts.sumOf { it.y } / pts.size)
        for (i in 1..400) {
            val far = pts.maxByOrNull { (it - c).len() }!!
            c += (far - c) * (1.0 / (i + 1))
        }
        return Circle(c, pts.maxOf { (it - c).len() })
    }

    /** Fits if everyone is inside a tunnel of this diameter centred on the origin. */
    fun fitsTunnel(jump: Jump, point: Point, diameterFt: Double): Boolean {
        val r = diameterFt * FT / 2
        return point.poses.all { p -> Body.extent(p, jump.stanceOf(p.slotId)).all { it.len() <= r } }
    }
}

/** Re-slots people between points so everyone flies the shortest total distance. The pictures don't change. */
object Puzzler {
    private const val WRONG_STANCE = 1e9

    fun totalTravel(jump: Jump): Double = jump.points.zipWithNext().sumOf { (a, b) ->
        a.poses.sumOf { p -> b.pose(p.slotId)?.let { (Body.pos(it) - Body.pos(p)).len() } ?: 0.0 }
    }

    fun solve(jump: Jump): Jump {
        if (jump.points.size < 2) return jump
        val out = ArrayList<Point>()
        out += jump.points[0]
        for (i in 1 until jump.points.size) {
            val prev = out[i - 1].poses
            val next = jump.points[i].poses
            if (prev.size != next.size || prev.isEmpty()) { out += jump.points[i]; continue }
            val cost = Array(prev.size) { a ->
                DoubleArray(next.size) { b ->
                    val d = (Body.pos(prev[a]) - Body.pos(next[b])).len()
                    d * d + if (jump.stanceOf(prev[a].slotId) != jump.stanceOf(next[b].slotId)) WRONG_STANCE else 0.0
                }
            }
            val pick = assign(cost)
            val byId = prev.indices.associate { a -> prev[a].slotId to next[pick[a]].copy(slotId = prev[a].slotId) }
            out += jump.points[i].copy(poses = prev.map { byId.getValue(it.slotId) })
        }
        return jump.copy(points = out)
    }

    /** Hungarian algorithm: for each row, the column that gives the lowest total cost. */
    fun assign(cost: Array<DoubleArray>): IntArray {
        val n = cost.size
        val u = DoubleArray(n + 1); val v = DoubleArray(n + 1)
        val p = IntArray(n + 1); val way = IntArray(n + 1)
        for (i in 1..n) {
            p[0] = i
            var j0 = 0
            val minv = DoubleArray(n + 1) { Double.MAX_VALUE }
            val used = BooleanArray(n + 1)
            do {
                used[j0] = true
                val i0 = p[j0]
                var delta = Double.MAX_VALUE
                var j1 = 0
                for (j in 1..n) if (!used[j]) {
                    val cur = cost[i0 - 1][j - 1] - u[i0] - v[j]
                    if (cur < minv[j]) { minv[j] = cur; way[j] = j0 }
                    if (minv[j] < delta) { delta = minv[j]; j1 = j }
                }
                for (j in 0..n) if (used[j]) { u[p[j]] += delta; v[j] -= delta } else minv[j] -= delta
                j0 = j1
            } while (p[j0] != 0)
            do {
                val j1 = way[j0]
                p[j0] = p[j1]
                j0 = j1
            } while (j0 != 0)
        }
        val res = IntArray(n)
        for (j in 1..n) res[p[j] - 1] = j - 1
        return res
    }
}

/** People, slots and planes. */
object Manifest {
    /** Replaces the roster from one name per line. People already on it keep their slot. */
    fun setRoster(jump: Jump, text: String): Jump {
        val names = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        var next = (jump.roster.maxOfOrNull { it.id } ?: 0) + 1
        val roster = names.map { n -> jump.roster.firstOrNull { it.name == n } ?: Person(next++, n) }
        val keep = roster.map { it.id }.toSet()
        return jump.copy(
            roster = roster,
            slots = jump.slots.map { if (it.personId != null && it.personId !in keep) it.copy(personId = null) else it },
        )
    }

    fun countNames(text: String): Int = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().size

    /** Puts a person in a slot. They leave any slot they held, so nobody is ever in two places. */
    fun assignPerson(jump: Jump, slotId: Int, personId: Int?): Jump = jump.copy(
        slots = jump.slots.map {
            when {
                it.id == slotId -> it.copy(personId = personId)
                personId != null && it.personId == personId -> it.copy(personId = null)
                else -> it
            }
        }
    )

    /** Moves slots to a plane (or none). A jumper who changes plane gives up their seat. */
    fun assignAircraft(jump: Jump, slotIds: Set<Int>, aircraftId: Int?): Jump =
        Ops.editSlots(jump, slotIds) { if (it.aircraftId == aircraftId) it else it.copy(aircraftId = aircraftId, seat = null) }

    fun addAircraft(jump: Jump, type: PlaneType, name: String = type.name): Jump {
        val id = (jump.aircraft.maxOfOrNull { it.id } ?: 0) + 1
        return jump.copy(aircraft = jump.aircraft + type.toAircraft(id, name, lead = jump.aircraft.isEmpty()))
    }

    /** Replaces a plane's details. Seats that no longer exist are emptied. */
    fun updateAircraft(jump: Jump, a: Aircraft): Jump = jump.copy(
        aircraft = jump.aircraft.map { if (it.id == a.id) a else it },
        slots = jump.slots.map { if (it.aircraftId == a.id && (it.seat ?: 0) >= a.capacity) it.copy(seat = null) else it },
    )

    fun addAircraft(jump: Jump, name: String, capacity: Int): Jump {
        val id = (jump.aircraft.maxOfOrNull { it.id } ?: 0) + 1
        return jump.copy(aircraft = jump.aircraft + Aircraft(id, name, capacity, lead = jump.aircraft.isEmpty()))
    }

    fun removeAircraft(jump: Jump, id: Int): Jump = jump.copy(
        aircraft = jump.aircraft.filter { it.id != id },
        slots = jump.slots.map { if (it.aircraftId == id) it.copy(aircraftId = null, seat = null) else it },
    )

    fun setLead(jump: Jump, id: Int): Jump = jump.copy(aircraft = jump.aircraft.map { it.copy(lead = it.id == id) })

    fun issues(jump: Jump): List<String> {
        val out = ArrayList<String>()
        val unfilled = jump.slots.count { it.personId == null }
        if (jump.roster.isNotEmpty() && unfilled > 0) out += "$unfilled slot(s) have nobody assigned"
        val spare = jump.roster.count { p -> jump.slots.none { it.personId == p.id } }
        if (spare > 0) out += "$spare person(s) on the roster have no slot"
        for (a in jump.aircraft) {
            val n = jump.slots.count { it.aircraftId == a.id }
            if (n > a.capacity) out += "${a.name} has $n jumpers but holds ${a.capacity}"
        }
        if (jump.aircraft.isNotEmpty()) {
            val none = jump.slots.count { it.aircraftId == null }
            if (none > 0) out += "$none slot(s) are not on a plane"
        }
        return out
    }

    /**
     * People booked twice: anyone with a slot on this jump who also has a slot on another jump
     * marked with the same load. People are matched by name, ignoring case and spacing.
     */
    fun clashes(jump: Jump, others: List<Jump>): List<String> {
        fun key(s: String) = s.trim().lowercase()
        fun booked(j: Jump) = j.slots.mapNotNull { j.person(it.personId)?.name }.associateBy { key(it) }
        val load = key(jump.load)
        if (load.isEmpty()) return emptyList()
        val mine = booked(jump)
        return others.filter { key(it.load) == load }.flatMap { other ->
            booked(other).keys.filter { it in mine }.map { "${mine.getValue(it)} is also on \"${other.name}\" on the same load" }
        }
    }

    fun text(jump: Jump): String = buildString {
        appendLine(if (jump.load.isBlank()) jump.name else "${jump.name} (${jump.load.trim()})")
        val groups = jump.aircraft.map { a -> "${a.name}${if (a.lead) " (lead)" else ""}" to jump.slots.filter { it.aircraftId == a.id } } +
            listOf("No plane" to jump.slots.filter { it.aircraftId == null })
        for ((title, slots) in groups) {
            if (slots.isEmpty()) continue
            appendLine()
            appendLine("$title: ${slots.size}")
            for (s in slots.sortedBy { it.id }) appendLine("  ${s.id}. ${jump.person(s.personId)?.name ?: "(open)"}")
        }
    }
}

object JumpFile {
    const val EXTENSION = "fplan"
    const val MIME = "application/json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(jump: Jump): String = json.encodeToString(jump)

    fun decode(text: String): Jump {
        val j = json.decodeFromString<Jump>(text)
        require(j.points.isNotEmpty()) { "A jump needs at least one point" }
        return j
    }

    fun encodePool(pool: DivePool): String = json.encodeToString(pool)
    fun decodePool(text: String): DivePool = json.decodeFromString(text)
}
