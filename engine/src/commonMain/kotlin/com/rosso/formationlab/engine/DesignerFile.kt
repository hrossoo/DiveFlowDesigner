package com.rosso.formationlab.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Reads and writes the ".jump" files of the Skydive Designer app, so people can move their own
 * jumps between the two programs. The layout was worked out from the structure of a saved file
 * (it is plain JSON); nothing here comes from that app's code.
 *
 * Known for certain from samples: positions, angles (0 = up, clockwise, same as ours), colours,
 * people, planes, the tunnel size, the jump title, point names, and the "headDown" and "sit" body
 * positions. Not yet confirmed, because no sample has shown them: the names of the other body
 * positions, and the exact size of the length unit.
 */
object DesignerFile {
    const val EXTENSION = "jump"

    /** Length units per metre. An estimate from one sample; a belly sample would pin it down. */
    const val UNITS_PER_METRE = 82.0

    class Imported(val jump: Jump, val notes: List<String>)

    private val json = Json { prettyPrint = true }

    // Body position names. "headDown" and "sit" have been seen in real files; the rest are best guesses.
    private val stanceNames = listOf(
        Stance.HEAD_DOWN to "headDown", Stance.BELLY to "belly", Stance.SIT to "sit", Stance.STAND to "stand",
        Stance.WINGSUIT to "wingsuit", Stance.CRW to "crw", Stance.CANOPY_TOP to "crw", Stance.BACK to "back", Stance.FULL to "stand",
    )
    val CONFIRMED_STANCES = setOf(Stance.HEAD_DOWN, Stance.SIT)

    private fun stanceOf(name: String): Stance? {
        val n = name.lowercase()
        return when {
            "down" in n -> Stance.HEAD_DOWN
            "back" in n -> Stance.BACK
            "belly" in n || "flat" in n -> Stance.BELLY
            "stand" in n -> Stance.STAND
            "sit" in n || "up" in n -> Stance.SIT
            "wing" in n -> Stance.WINGSUIT
            "crw" in n || "canopy" in n || n == "cf" -> Stance.CRW
            else -> null
        }
    }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray = (this as? JsonArray) ?: JsonArray(emptyList())
    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.doubleOrNull

    /** True if the text has the shape of a Skydive Designer jump file. */
    fun looksLike(text: String): Boolean = runCatching {
        val o = Json.parseToJsonElement(text).jsonObject
        "docVersion" in o && "jumpers" in o && "points" in o
    }.getOrDefault(false)

    private fun colour(hex: String?, fallback: Int): Int {
        val h = hex?.removePrefix("#") ?: return fallback
        return if (h.length == 6) h.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() } ?: fallback else fallback
    }

    private fun hex(color: Int) = "#" + (color and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

    /** Throws if the text is not a Skydive Designer jump file. [notes] lists anything that could not be carried over. */
    fun decode(text: String, name: String = "Imported jump"): Imported {
        val root = Json.parseToJsonElement(text).jsonObject
        val notes = ArrayList<String>()
        val jumpers = root["jumpers"].arr()
        val points = root["points"].arr()
        require(points.isNotEmpty()) { "The file has no points" }

        // People: everyone on the roster, plus anyone attached to a jumper who is missing from it.
        val names = LinkedHashSet<String>()
        root["people"].arr().forEach { p -> p.obj()?.get("name").text()?.takeIf { it.isNotBlank() }?.let { names += it } }
        jumpers.forEach { j -> j.obj()?.get("person").obj()?.get("name").text()?.takeIf { it.isNotBlank() }?.let { names += it } }
        val roster = names.mapIndexed { i, n -> Person(i + 1, n) }

        val planeIds = HashMap<String, Int>()
        val aircraft = root["planes"].arr().mapIndexedNotNull { i, p ->
            val o = p.obj() ?: return@mapIndexedNotNull null
            o["id"].text()?.let { planeIds[it] = i + 1 }
            Aircraft(
                i + 1, o["name"].text()?.ifBlank { null } ?: "Plane ${i + 1}", (o["slotCount"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(1) ?: 20, lead = i == 0,
                floaters = (o["floaters"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0,
            )
        }

        val firstSlots = points[0].obj()?.get("slots").arr()
        val unknown = LinkedHashSet<String>()
        val slots = jumpers.mapIndexed { i, j ->
            val o = j.obj() ?: JsonObject(emptyMap())
            val person = o["person"].obj()?.get("name").text()?.let { n -> roster.firstOrNull { it.name == n }?.id }
            val seat = o["planeSlot"].obj()
            val plane = seat?.get("planeId").text()?.let { planeIds[it] }
            val seatIndex = (seat?.get("index") as? JsonPrimitive)?.intOrNull?.takeIf { plane != null && it >= 0 && it < aircraft.first { a -> a.id == plane }.capacity }
            val stanceName = firstSlots.getOrNull(i).obj()?.get("stance").text() ?: ""
            val stance = stanceOf(stanceName) ?: Stance.BELLY.also { if (stanceName.isNotEmpty()) unknown += stanceName }
            Slot(i + 1, colour(o["color"].text(), PALETTE[i % PALETTE.size]), stance, person, plane, seatIndex)
        }
        if (unknown.isNotEmpty()) notes += "Body positions not recognised and shown as belly: ${unknown.joinToString(", ")}"

        var slotNotes = false
        val ourPoints = points.map { p ->
            val o = p.obj() ?: JsonObject(emptyMap())
            val ps = o["slots"].arr()
            if (ps.any { it.obj()?.get("info").text()?.isNotBlank() == true }) slotNotes = true
            Point(
                o["name"].text()?.takeIf { it.isNotBlank() } ?: if ((o["inter"] as? JsonPrimitive)?.booleanOrNull == true) "Inter" else "",
                slots.mapIndexed { i, s ->
                    val so = ps.getOrNull(i).obj()
                    val origin = so?.get("origin").arr()
                    // A jumper whose body position differs in this point keeps that difference.
                    val here = so?.get("stance").text()?.let { n -> stanceOf(n) }?.takeIf { it != s.stance }
                    Pose(
                        s.id, (origin.getOrNull(0).number() ?: 0.0) / UNITS_PER_METRE, (origin.getOrNull(1).number() ?: 0.0) / UNITS_PER_METRE,
                        normDeg(so?.get("angleDeg").number() ?: 0.0), stance = here,
                    )
                },
            )
        }
        if (slotNotes) notes += "Notes written on individual slots are not shown"

        // Seats: keep each plane's seat numbers unique.
        val seen = HashSet<Pair<Int, Int>>()
        val seated = slots.map { s -> if (s.aircraftId != null && s.seat != null && !seen.add(s.aircraftId to s.seat)) s.copy(seat = null) else s }

        val tunnel = root["tunnelFt"].number()?.takeIf { it > 0 }
        val flying = when {
            seated.isEmpty() || seated.all { it.stance == Stance.BELLY } -> Flying.BELLY
            seated.all { it.stance == Stance.HEAD_DOWN } -> Flying.HEAD_DOWN
            seated.all { it.stance == Stance.SIT || it.stance == Stance.STAND } -> Flying.HEAD_UP
            seated.all { it.stance.vertical } -> Flying.MIXED
            else -> Flying.BELLY
        }
        val title = root["title"].text()?.takeIf { it.isNotBlank() } ?: name
        val jump = Jump(name = title, slots = seated, points = ourPoints, roster = roster, aircraft = aircraft, tunnelFt = tunnel, flying = flying)
        // The format has no arm positions, so reach for whatever grips are close.
        return Imported(jump.copy(points = jump.points.map { Grips.autoGrip(jump, it) }), notes)
    }

    private fun uuid(rng: Random): String {
        fun part(n: Int) = (1..n).map { "0123456789ABCDEF"[rng.nextInt(16)] }.joinToString("")
        return "${part(8)}-${part(4)}-${part(4)}-${part(4)}-${part(12)}"
    }

    /** Writes the jump in Skydive Designer's layout. Arm positions, seating layout and door sizes have no place in that format and are left out. */
    fun encode(jump: Jump, rng: Random = Random.Default): String {
        val planeIds = jump.aircraft.associate { it.id to uuid(rng) }
        val root = buildJsonObject {
            put("docVersion", 2)
            put("title", jump.name)
            put("tunnelFt", jump.tunnelFt?.roundToInt() ?: 0)
            put("whiteBackpacks", false)
            put("people", buildJsonArray { jump.roster.forEach { p -> add(buildJsonObject { put("name", p.name) }) } })
            put("planes", buildJsonArray {
                jump.aircraft.forEach { a ->
                    add(buildJsonObject {
                        put("id", planeIds.getValue(a.id)); put("name", a.name); put("slotCount", a.capacity); put("floaters", a.floaters)
                        put("cameras", JsonArray(emptyList())); put("autoColour", "#E6194B"); put("manualColour", JsonNull)
                    })
                }
            })
            put("jumpers", buildJsonArray {
                jump.slots.forEach { s ->
                    add(buildJsonObject {
                        put("color", hex(s.color)); put("selected", false)
                        jump.person(s.personId)?.let { p -> put("person", buildJsonObject { put("name", p.name) }) }
                        if (s.aircraftId != null) put("planeSlot", buildJsonObject {
                            put("planeId", planeIds.getValue(s.aircraftId))
                            put("index", s.seat ?: jump.slots.filter { it.aircraftId == s.aircraftId }.indexOf(s))
                        })
                    })
                }
            })
            put("points", buildJsonArray {
                jump.points.forEach { pt ->
                    add(buildJsonObject {
                        put("inter", false)
                        if (pt.name.isNotBlank()) put("name", pt.name)
                        put("slots", buildJsonArray {
                            jump.slots.forEach { s ->
                                val p = pt.pose(s.id) ?: Pose(s.id, 0.0, 0.0)
                                add(buildJsonObject {
                                    put("angleDeg", ((p.heading % 360) + 360) % 360)
                                    put("origin", buildJsonArray { add(JsonPrimitive(p.x * UNITS_PER_METRE)); add(JsonPrimitive(p.y * UNITS_PER_METRE)) })
                                    put("stance", stanceNames.first { it.first == jump.stanceOf(p) }.second)
                                    put("info", JsonNull)
                                })
                            }
                        })
                    })
                }
            })
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** Body positions in the jump whose file names are guesses, so the other app may not accept them. */
    fun unconfirmed(jump: Jump): Set<Stance> = (jump.slots.map { it.stance } + jump.points.flatMap { pt -> pt.poses.mapNotNull { it.stance } }).toSet() - CONFIRMED_STANCES
}
