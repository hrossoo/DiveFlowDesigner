package com.rosso.formationlab.engine

import java.io.File

/**
 * A small command-line check for formation descriptions, used while writing pool pictures.
 *
 *   SpecCheck <file> [svg-folder]
 *
 * Each line of the file is "CODE | units per metre | rough | grips" (see [Shapes]); blank lines
 * and lines starting with # are skipped. Prints what the solver could not do, flags jumpers that
 * end up on top of each other, and can write a simple picture of each result for looking at.
 */
fun main(args: Array<String>) {
    val file = File(args.firstOrNull() ?: error("usage: SpecCheck <file> [svg-folder]"))
    val out = args.getOrNull(1)?.let { File(it).apply { mkdirs() } }
    var bad = 0
    for (line in file.readLines()) {
        if (line.isBlank() || line.trimStart().startsWith("#")) continue
        val parts = line.split('|').map { it.trim() }
        if (parts.size !in 4..5) { println("?? cannot read line: $line"); bad++; continue }
        val (code, units, rough, grips) = parts
        val r = runCatching { Shapes.solve(rough, grips, units.toDouble()) }.getOrElse { println("$code FAILED: ${it.message}"); bad++; continue }
        val problems = r.problems.toMutableList()
        for (a in r.poses) for (b in r.poses) if (a.slotId < b.slotId && (Body.pos(a) - Body.pos(b)).len() <= 0.5) problems += "jumpers ${a.slotId} and ${b.slotId} overlap"
        // How far each jumper ended up from where the description put them.
        val start = rough.trim().split(Regex("\\s+")).map { t -> t.split(',').let { Vec(it[0].toDouble() / units.toDouble(), it[1].toDouble() / units.toDouble()) } }
        val sx = start.sumOf { it.x } / start.size; val sy = start.sumOf { it.y } / start.size
        val moved = r.poses.mapIndexed { i, p -> (Body.pos(p) - (start[i] - Vec(sx, sy))).len() }
        val far = moved.withIndex().filter { it.value > 0.6 }.map { "jumper ${it.index + 1} moved %.1f m".format(it.value) }
        println(if (problems.isEmpty()) "$code ok" + (if (far.isEmpty()) "" else "  (note: ${far.joinToString(", ")})") else "$code PROBLEMS: ${problems.joinToString("; ")}")
        if (problems.isNotEmpty()) bad++
        out?.resolve("$code.svg")?.writeText(svg(r.poses))
    }
    println(if (bad == 0) "all descriptions solved" else "$bad description(s) need attention")
}

private val colours = listOf("#E53935", "#1E88E5", "#43A047", "#FDD835", "#8E24AA", "#FB8C00", "#00ACC1", "#D81B60", "#6D4C41", "#546E7A")

/** A plain top-down drawing: enough to compare a result with a reference diagram by eye. */
private fun svg(poses: List<Pose>): String {
    val k = 70.0
    val all = poses.flatMap { p -> Body.extent(p, p.stance ?: Stance.BELLY) }
    val minX = all.minOf { it.x } - 0.4; val minY = all.minOf { it.y } - 0.4
    val w = (all.maxOf { it.x } + 0.4 - minX) * k; val h = (all.maxOf { it.y } + 0.4 - minY) * k
    fun x(v: Vec) = "%.1f".format((v.x - minX) * k)
    fun y(v: Vec) = "%.1f".format((v.y - minY) * k)
    fun line(a: Vec, b: Vec, width: Double, c: String) = """<line x1="${x(a)}" y1="${y(a)}" x2="${x(b)}" y2="${y(b)}" stroke="$c" stroke-width="${"%.1f".format(width * k)}" stroke-linecap="round"/>"""
    fun dot(c: Vec, r: Double, fill: String, stroke: String = "none") = """<circle cx="${x(c)}" cy="${y(c)}" r="${"%.1f".format(r * k)}" fill="$fill" stroke="$stroke" stroke-width="2"/>"""
    val sb = StringBuilder("""<svg xmlns="http://www.w3.org/2000/svg" width="${w.toInt()}" height="${h.toInt()}"><rect width="100%" height="100%" fill="white"/>""")
    for (p in poses) {
        val st = p.stance ?: Stance.BELLY
        val c = colours[(p.slotId - 1) % colours.size]
        for (left in listOf(true, false)) sb.append(line(Body.shoulder(p, st, left), Body.hand(p, st, left), 0.1, c)).append(dot(Body.hand(p, st, left), 0.06, "white", "#333"))
        if (Body.flat(st)) {
            val legs = Body.legs(p, st)
            sb.append(line(Body.at(p, -0.3, -0.13), legs[0], 0.14, c)).append(line(legs[0], legs[1], 0.12, c))
            sb.append(line(Body.at(p, -0.3, 0.13), legs[2], 0.14, c)).append(line(legs[2], legs[3], 0.12, c))
            sb.append(line(Body.at(p, 0.38, 0.0), Body.at(p, -0.32, 0.0), 0.42, c))
            sb.append(dot(Body.head(p, st), 0.14, if (st == Stance.BACK) "#B0BEC5" else "#263238"))
        } else {
            Body.legs(p, st).forEach { sb.append(line(Body.pos(p), it, 0.14, c)) }
            sb.append(dot(Body.pos(p), 0.27, c, "#333"))
            // Head-up shows the helmet; head-down shows a ring and the two feet.
            if (st == Stance.HEAD_DOWN) { sb.append(dot(Body.pos(p), 0.4, "none", "#333")); Body.feetUp(p).forEach { sb.append(dot(it, 0.07, "#37474F")) } }
            else sb.append(dot(Body.pos(p), 0.15, "#263238"))
            sb.append(line(Body.at(p, 0.27, 0.0), Body.at(p, 0.42, 0.0), 0.08, "#333"))
        }
        val at = if (Body.flat(st)) Body.at(p, 0.05, 0.0) else Body.at(p, -0.02, 0.0)
        sb.append("""<text x="${x(at)}" y="${"%.1f".format((at.y - minY) * k + 5)}" font-family="Helvetica" font-size="15" font-weight="bold" fill="white" stroke="black" stroke-width="0.6" text-anchor="middle">${p.slotId}</text>""")
    }
    return sb.append("</svg>").toString()
}
