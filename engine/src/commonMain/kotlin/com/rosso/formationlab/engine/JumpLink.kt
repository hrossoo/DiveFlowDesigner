package com.rosso.formationlab.engine

import kotlin.math.roundToInt

/**
 * Packs a whole jump into a short piece of text that fits in a web link, and back. Positions are
 * kept to the centimetre and angles to a tenth of a degree, which is far finer than anyone flies.
 */
object JumpLink {
    private const val VERSION = 1
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private class Writer {
        val bytes = ArrayList<Byte>()
        fun uint(v: Int) { var x = v; while (x and 0x7F.inv() != 0) { bytes += ((x and 0x7F) or 0x80).toByte(); x = x ushr 7 }; bytes += x.toByte() }
        fun int(v: Int) = uint((v shl 1) xor (v shr 31))
        fun text(s: String) { val b = s.encodeToByteArray(); uint(b.size); bytes.addAll(b.toList()) }
        fun flag(b: Boolean) = uint(if (b) 1 else 0)
        fun optional(v: Int?) = uint(if (v == null) 0 else v + 1)
    }

    private class Reader(val data: ByteArray) {
        var at = 0
        fun uint(): Int { var x = 0; var shift = 0; while (true) { val b = data[at++].toInt(); x = x or ((b and 0x7F) shl shift); if (b and 0x80 == 0) return x; shift += 7 } }
        fun int(): Int { val v = uint(); return (v ushr 1) xor -(v and 1) }
        fun text(): String { val n = uint(); return data.copyOfRange(at, at + n).decodeToString().also { at += n } }
        fun flag() = uint() == 1
        fun optional(): Int? = uint().let { if (it == 0) null else it - 1 }
    }

    private fun scaled(v: Double, k: Int) = (v * k).roundToInt()

    fun encode(jump: Jump): String {
        val w = Writer()
        w.uint(VERSION)
        w.text(jump.name); w.text(jump.load)
        w.uint(jump.tunnelFt?.let { scaled(it, 10) } ?: 0)
        w.uint(jump.roster.size); jump.roster.forEach { w.uint(it.id); w.text(it.name) }
        w.uint(jump.aircraft.size)
        jump.aircraft.forEach { a ->
            w.uint(a.id); w.text(a.name); w.uint(a.capacity); w.flag(a.lead)
            w.uint(scaled(a.doorWidth, 100)); w.uint(scaled(a.doorHeight, 100)); w.uint(a.abreast); w.uint(a.doorSide.ordinal); w.uint(scaled(a.doorAt, 100))
        }
        w.uint(jump.slots.size)
        jump.slots.forEach { s -> w.uint(s.id); w.int(s.color); w.uint(s.stance.ordinal); w.optional(s.personId); w.optional(s.aircraftId); w.optional(s.seat) }
        w.uint(jump.points.size)
        jump.points.forEach { pt ->
            w.text(pt.name); w.uint(pt.poses.size)
            pt.poses.forEach { p ->
                w.uint(p.slotId); w.int(scaled(p.x, 100)); w.int(scaled(p.y, 100)); w.int(scaled(p.heading, 10))
                w.uint(scaled(p.leftArm, 100)); w.uint(scaled(p.rightArm, 100)); w.int(scaled(p.leftAngle, 1)); w.int(scaled(p.rightAngle, 1))
            }
        }
        w.uint(jump.flying.ordinal)
        jump.aircraft.forEach { w.uint(it.floaters) }
        jump.points.forEach { pt -> pt.poses.forEach { w.optional(it.stance?.ordinal) } }
        jump.points.forEach { w.uint(it.view.ordinal) }
        jump.points.forEach { pt -> pt.poses.forEach { w.int(scaled(it.z, 100)) } }
        jump.points.forEach { w.flag(it.plane) }
        jump.points.forEach { pt -> pt.poses.forEach { w.int(it.turn) } }
        jump.points.forEach { pt -> w.uint(pt.pieces.size); pt.pieces.forEach { pc -> w.int(pc.turn); w.uint(pc.ids.size); pc.ids.forEach { w.uint(it) } } }
        return base64(w.bytes.toByteArray())
    }

    /** Throws if the text is not a link made by [encode]. */
    fun decode(text: String): Jump {
        val r = Reader(unbase64(text.trim()))
        require(r.uint() == VERSION) { "This link was made by a newer version" }
        val name = r.text(); val load = r.text()
        val tunnel = r.uint().let { if (it == 0) null else it / 10.0 }
        val roster = List(r.uint()) { Person(r.uint(), r.text()) }
        val aircraft = List(r.uint()) {
            Aircraft(r.uint(), r.text(), r.uint(), r.flag(), r.uint() / 100.0, r.uint() / 100.0, r.uint(), DoorSide.entries[r.uint()], r.uint() / 100.0)
        }
        val slots = List(r.uint()) { Slot(r.uint(), r.int(), Stance.entries[r.uint()], r.optional(), r.optional(), r.optional()) }
        val points = List(r.uint()) {
            Point(r.text(), List(r.uint()) {
                Pose(r.uint(), r.int() / 100.0, r.int() / 100.0, r.int() / 10.0, r.uint() / 100.0, r.uint() / 100.0, r.int().toDouble(), r.int().toDouble())
            })
        }
        require(points.isNotEmpty()) { "A jump needs at least one point" }
        // Added later; links made before it existed simply end here.
        val flying = if (r.at < r.data.size) Flying.entries[r.uint()] else Flying.BELLY
        // Also added later: floaters per plane.
        val planes = aircraft.map { a -> if (r.at < r.data.size) a.copy(floaters = r.uint()) else a }
        // Also added later: body positions that apply to one point only.
        val posed = points.map { pt -> pt.copy(poses = pt.poses.map { p -> if (r.at < r.data.size) p.copy(stance = r.optional()?.let { Stance.entries[it] }) else p }) }
        // Also added later: where each point is seen from.
        val viewed = posed.map { pt -> if (r.at < r.data.size) pt.copy(view = View.entries[r.uint()]) else pt }
        // Also added later: each jumper's height, for the side view.
        val raised = viewed.map { pt -> pt.copy(poses = pt.poses.map { p -> if (r.at < r.data.size) p.copy(z = r.int() / 100.0) else p }) }
        // Also added later: the frame in the plane before exit.
        val boarded = raised.map { pt -> if (r.at < r.data.size) pt.copy(plane = r.flag()) else pt }
        // Also added later: which way each jumper turns into a point, and who flies as one piece.
        val turning = boarded.map { pt -> pt.copy(poses = pt.poses.map { p -> if (r.at < r.data.size) p.copy(turn = r.int()) else p }) }
        val pieced = turning.map { pt -> if (r.at < r.data.size) pt.copy(pieces = List(r.uint()) { val turn = r.int(); Piece(List(r.uint()) { r.uint() }, turn) }) else pt }
        return Jump(name = name, slots = slots, points = pieced, roster = roster, aircraft = planes, tunnelFt = tunnel, load = load, flying = flying)
    }

    private fun base64(data: ByteArray): String = buildString {
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            append(ALPHABET[b0 shr 2]); append(ALPHABET[((b0 and 3) shl 4) or (b1 shr 4)])
            if (i + 1 < data.size) append(ALPHABET[((b1 and 15) shl 2) or (b2 shr 6)])
            if (i + 2 < data.size) append(ALPHABET[b2 and 63])
            i += 3
        }
    }

    private fun unbase64(text: String): ByteArray {
        val out = ArrayList<Byte>()
        var bits = 0
        var count = 0
        for (ch in text) {
            val v = ALPHABET.indexOf(ch)
            require(v >= 0) { "Not a jump link" }
            bits = (bits shl 6) or v
            count += 6
            if (count >= 8) { count -= 8; out += ((bits shr count) and 0xFF).toByte() }
        }
        return out.toByteArray()
    }
}
