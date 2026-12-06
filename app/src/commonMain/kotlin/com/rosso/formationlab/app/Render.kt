package com.rosso.formationlab.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import com.rosso.formationlab.engine.Boarding
import com.rosso.formationlab.engine.Body
import com.rosso.formationlab.engine.DoorSide
import com.rosso.formationlab.engine.Seating
import com.rosso.formationlab.engine.HandReport
import com.rosso.formationlab.engine.HandState
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.Point
import com.rosso.formationlab.engine.Pose
import com.rosso.formationlab.engine.Space
import com.rosso.formationlab.engine.Stance
import com.rosso.formationlab.engine.Vec
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Maps metres to pixels: [scale] pixels per metre, with the world origin at ([cx], [cy]). */
data class ViewPort(val scale: Float, val cx: Float, val cy: Float) {
    fun screen(v: Vec) = Offset(cx + (v.x * scale).toFloat(), cy + (v.y * scale).toFloat())
    fun world(o: Offset) = Vec(((o.x - cx) / scale).toDouble(), ((o.y - cy) / scale).toDouble())
}

/** A view that shows every jumper in every given point (and the tunnel, if one is set). */
fun fitView(jump: Jump, points: List<Point>, w: Float, h: Float): ViewPort {
    var minX = -1.5; var maxX = 1.5; var minY = -1.5; var maxY = 1.5
    for (pt in points) for (p in pt.poses) for (v in Body.extent(p, jump.stanceOf(p))) {
        minX = min(minX, v.x); maxX = max(maxX, v.x); minY = min(minY, v.y); maxY = max(maxY, v.y)
    }
    if (points.any { it.plane }) for (cabin in Boarding.cabins(jump)) {
        minX = min(minX, cabin.corner.x); maxX = max(maxX, cabin.corner.x + cabin.width)
        minY = min(minY, cabin.corner.y - 0.8); maxY = max(maxY, cabin.corner.y + cabin.length)
    }
    jump.tunnelFt?.let { val r = it * Space.FT / 2; minX = min(minX, -r); maxX = max(maxX, r); minY = min(minY, -r); maxY = max(maxY, r) }
    val pad = 0.5
    val scale = min(w / (maxX - minX + 2 * pad), h / (maxY - minY + 2 * pad)).toFloat()
    return ViewPort(scale, w / 2 - ((minX + maxX) / 2 * scale).toFloat(), h / 2 - ((minY + maxY) / 2 * scale).toFloat())
}

/** Bold text centred on [at], [px] pixels tall, with a soft dark edge so it reads on any colour. */
fun DrawScope.label(measurer: TextMeasurer, text: String, at: Offset, px: Float, color: Color = Color.White, edge: Boolean = true) {
    val style = TextStyle(
        color = color, fontSize = px.toSp(), fontWeight = FontWeight.Bold,
        shadow = if (edge) Shadow(Color.Black, blurRadius = px * 0.18f) else null,
    )
    val layout = measurer.measure(text, style, maxLines = 1, softWrap = false, density = this)
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}

private fun shade(c: Color, k: Float) = Color(c.red * k, c.green * k, c.blue * k, c.alpha)
private fun tint(c: Color, k: Float) = Color(c.red + (1 - c.red) * k, c.green + (1 - c.green) * k, c.blue + (1 - c.blue) * k, c.alpha)

private val HELMET = Color(0xFF263238)
private val GLOVE = Color(0xFFECEFF1)
private val BOOT = Color(0xFF37474F)
val ACCENT = Color(0xFF1976D2)

/** A piece of a jumper figure: a rounded bar from [a] to [b] ([w] metres wide), or a disc when a == b. */
private class Part(val a: Vec, val b: Vec, val w: Double, val color: Color)

private fun disc(c: Vec, r: Double, color: Color) = Part(c, c, 2 * r, color)

/** Sky backdrop with a one-metre grid and a mark at the centre of the formation space. */
/** Set to false the first time the browser's graphics layer refuses to make a gradient. */
private var gradientsWork = true

/**
 * Draws with a gradient from [a] to [b], or with one flat colour halfway between when a gradient is
 * not possible. Two cases need the flat colour: the two points are the same place (something drawn
 * before it has a size), and Safari on iOS, where the graphics layer refuses to make gradients at
 * all and would otherwise stop the whole app with a blank page.
 */
private inline fun shaded(colors: List<Color>, a: Offset, b: Offset, draw: (Brush) -> Unit) {
    val length = (b - a).getDistance()
    if (gradientsWork && length.isFinite() && length > 0.5f) {
        try {
            draw(Brush.linearGradient(colors, a, b))
            return
        } catch (e: Throwable) {
            gradientsWork = false
        }
    }
    draw(androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.lerp(colors.first(), colors.last(), 0.5f)))
}

fun DrawScope.drawBackdrop(vp: ViewPort, dark: Boolean) {
    shaded(if (dark) listOf(Color(0xFF0A1420), Color(0xFF172A40)) else listOf(Color(0xFFD6E8FA), Color(0xFFF8FBFF)), Offset.Zero, Offset(0f, size.height)) { drawRect(it) }
    val line = if (dark) Color.White.copy(alpha = 0.06f) else Color(0xFF1565C0).copy(alpha = 0.07f)
    if (vp.scale >= 14f) {
        val tl = vp.world(Offset.Zero)
        val br = vp.world(Offset(size.width, size.height))
        for (x in ceil(tl.x).toInt()..floor(br.x).toInt()) drawLine(line, vp.screen(Vec(x.toDouble(), tl.y)), vp.screen(Vec(x.toDouble(), br.y)), 1f)
        for (y in ceil(tl.y).toInt()..floor(br.y).toInt()) drawLine(line, vp.screen(Vec(tl.x, y.toDouble())), vp.screen(Vec(br.x, y.toDouble())), 1f)
    }
}

private fun figure(p: Pose, st: Stance, suit: Color): List<Part> {
    val limb = shade(suit, 0.86f)
    val parts = ArrayList<Part>()
    fun bar(a: Vec, b: Vec, w: Double, c: Color) { parts += Part(a, b, w, c) }
    fun arms() {
        for (left in listOf(true, false)) {
            val sh = Body.shoulder(p, st, left)
            val hand = Body.hand(p, st, left)
            val v = hand - sh
            val d = v.len()
            // Bend the elbow back a little; less when the arm is at full stretch.
            var perp = if (d > 1e-6) Vec(-v.y, v.x) * (1 / d) else Vec.ZERO
            if (perp.dot(Body.fwd(p)) > 0) perp *= -1.0
            val elbow = (sh + hand) * 0.5 + perp * (0.16 * (1 - d / (Body.ARM * Body.MAX_ARM)).coerceIn(0.0, 1.0))
            bar(sh, elbow, 0.15, limb); bar(elbow, hand, 0.13, limb)
            // Belly suits have grippers on the upper arm: where a teammate takes an arm grip.
            if (st == Stance.BELLY) bar(sh + (elbow - sh) * 0.35, sh + (elbow - sh) * 0.85, 0.105, tint(suit, 0.72f))
            parts += disc(hand, 0.075, GLOVE)
        }
    }
    when (st) {
        Stance.BELLY, Stance.BACK, Stance.FULL -> {
            val legs = Body.legs(p, st)
            for (k in 0..1) {
                val knee = legs[2 * k]; val ankle = legs[2 * k + 1]
                val shin = ankle - knee
                bar(Body.at(p, -0.28, if (k == 0) -0.13 else 0.13), knee, 0.18, limb)
                bar(knee, ankle, 0.16, limb)
                // ... and on the lower leg, between knee and ankle: the leg grip.
                if (st == Stance.BELLY) bar(knee + shin * 0.22, knee + shin * 0.72, 0.11, tint(suit, 0.72f))
                bar(ankle, ankle + shin * (0.13 / shin.len()), 0.14, BOOT)
            }
            arms()
            bar(Body.at(p, 0.4, -0.17), Body.at(p, 0.4, 0.17), 0.2, suit)
            bar(Body.at(p, 0.36, 0.0), Body.at(p, -0.3, 0.0), 0.44, suit)
            parts += disc(Body.at(p, 0.68, 0.0), 0.15, HELMET)
        }
        Stance.SIT -> {
            for (r in listOf(-1.0, 1.0)) {
                bar(Body.at(p, 0.05, 0.13 * r), Body.at(p, 0.4, 0.18 * r), 0.18, limb)
                parts += disc(Body.at(p, 0.43, 0.18 * r), 0.085, BOOT)
            }
            arms()
            bar(Body.at(p, 0.0, -0.2), Body.at(p, 0.0, 0.2), 0.3, suit)
            parts += disc(Body.pos(p), 0.25, suit)
        }
        Stance.STAND -> {
            for (r in listOf(-1.0, 1.0)) parts += disc(Body.at(p, 0.22, 0.1 * r), 0.075, BOOT)
            arms()
            bar(Body.at(p, 0.0, -0.2), Body.at(p, 0.0, 0.2), 0.3, suit)
            parts += disc(Body.pos(p), 0.25, suit)
        }
        Stance.HEAD_DOWN -> {
            // Legs in a stag (daffy), seen from above: one forward, one back.
            for (r in listOf(-1.0, 1.0)) {
                val foot = Body.at(p, 0.5 * -r, 0.12 * r)
                bar(Body.at(p, 0.08 * -r, 0.1 * r), foot, 0.16, limb)
                parts += disc(foot, 0.085, BOOT)
            }
            arms()
            bar(Body.at(p, 0.0, -0.2), Body.at(p, 0.0, 0.2), 0.3, limb)
            parts += disc(Body.pos(p), 0.25, suit)
        }
        else -> Unit
    }
    return parts
}

/** The cabins of the jump's planes, for the frame before exit: hull, door and name, nose at the top. */
fun DrawScope.drawCabins(jump: Jump, vp: ViewPort, measurer: TextMeasurer, ink: Color) {
    for (cabin in Boarding.cabins(jump)) {
        val a = vp.screen(cabin.corner)
        val b = vp.screen(cabin.corner + Vec(cabin.width, cabin.length))
        val size = androidx.compose.ui.geometry.Size(b.x - a.x, b.y - a.y)
        val round = androidx.compose.ui.geometry.CornerRadius(size.width * 0.3f)
        drawRoundRect(ink.copy(alpha = 0.08f), a, size, round)
        drawRoundRect(ink.copy(alpha = 0.7f), a, size, round, style = androidx.compose.ui.graphics.drawscope.Stroke(vp.scale * 0.06f))
        // The door, as a bright bar on the side (or the tail) it is on.
        val (row, _) = Seating.doorSeat(cabin.aircraft)
        val mid = vp.screen(cabin.seat(row * cabin.aircraft.abreast)).y
        val half = vp.scale * (cabin.aircraft.doorWidth / 2).toFloat()
        val door = Color(0xFFFF9800)
        val wide = vp.scale * 0.14f
        when (cabin.aircraft.doorSide) {
            DoorSide.LEFT -> drawLine(door, Offset(a.x, mid - half), Offset(a.x, mid + half), wide, androidx.compose.ui.graphics.StrokeCap.Round)
            DoorSide.RIGHT -> drawLine(door, Offset(b.x, mid - half), Offset(b.x, mid + half), wide, androidx.compose.ui.graphics.StrokeCap.Round)
            DoorSide.TAIL -> drawLine(door, Offset((a.x + b.x) / 2 - half, b.y), Offset((a.x + b.x) / 2 + half, b.y), wide, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        label(measurer, cabin.aircraft.name, Offset((a.x + b.x) / 2, a.y - vp.scale * 0.45f), vp.scale * 0.4f, ink, edge = false)
    }
}

fun DrawScope.drawFormation(
    jump: Jump,
    point: Point,
    vp: ViewPort,
    measurer: TextMeasurer,
    selection: Set<Int> = emptySet(),
    grips: List<HandReport> = emptyList(),
    ink: Color = Color.Black,
    names: Boolean = false,
) {
    val s = vp.scale
    val origin = vp.screen(Vec.ZERO)
    if (point.plane) drawCabins(jump, vp, measurer, ink)
    jump.tunnelFt?.let { ft ->
        val fits = Space.fitsTunnel(jump, point, ft)
        val c = if (fits) ACCENT else Color(0xFFE53935)
        val r = (ft * Space.FT / 2 * s).toFloat()
        drawCircle(c.copy(alpha = 0.07f), r, origin)
        drawCircle(c.copy(alpha = 0.8f), r, origin, style = Stroke(max(3f, s * 0.06f)))
    }
    drawCircle(ink.copy(alpha = 0.25f), 0.12f * s, origin, style = Stroke(1.5f))
    drawLine(ink.copy(alpha = 0.25f), vp.screen(Vec(-0.25, 0.0)), vp.screen(Vec(0.25, 0.0)), 1.5f)
    drawLine(ink.copy(alpha = 0.25f), vp.screen(Vec(0.0, -0.25)), vp.screen(Vec(0.0, 0.25)), 1.5f)

    val edge = max(2f, 0.045f * s)
    val drop = Offset(0.05f * s, 0.08f * s)

    for (p in point.poses) {
        val slot = jump.slot(p.slotId) ?: continue
        val st = p.stance ?: slot.stance // a point can override how this jumper flies
        val suit = Color(slot.color)
        val dark = shade(suit, 0.45f)
        val centre = vp.screen(Body.pos(p))
        var labelAt = centre
        var labelSize = 0.3f

        if (p.slotId in selection) {
            val r = (if (st.vertical) 0.75f else 1.08f) * s
            drawCircle(ACCENT.copy(alpha = 0.12f), r, centre)
            drawCircle(ACCENT, r, centre, style = Stroke(max(2.5f, s * 0.045f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.16f * s, 0.11f * s))))
        }

        if (!Body.hasArms(st)) {
            // Wingsuits and canopies are drawn as a wing shape.
            val pts = Body.outline(p, st).map { vp.screen(it) }
            fun at(fw: Double, r: Double) = vp.screen(Body.at(p, fw, r))
            // A canopy is an arch: its two long edges bow away from the pilot, a little more in the
            // middle than at the tips. [bow] is how far, in metres.
            val bow = if (st == Stance.CRW) 0.32 else 0.14
            fun edge(a: Offset, b: Offset, forward: Double): Offset {
                // Control point for a curve from a to b that bulges [forward] metres toward the canopy's front.
                val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                val push = vp.screen(Body.at(p, 2 * forward, 0.0)) - vp.screen(Body.at(p, 0.0, 0.0))
                return mid + push
            }
            fun shape(o: Offset) = Path().apply {
                moveTo(pts[0].x + o.x, pts[0].y + o.y)
                if (st != Stance.WINGSUIT) {
                    val top = edge(pts[0], pts[1], bow); val bottom = edge(pts[2], pts[3], bow)
                    quadraticBezierTo(top.x + o.x, top.y + o.y, pts[1].x + o.x, pts[1].y + o.y)
                    lineTo(pts[2].x + o.x, pts[2].y + o.y)
                    quadraticBezierTo(bottom.x + o.x, bottom.y + o.y, pts[3].x + o.x, pts[3].y + o.y)
                } else {
                    // Wingsuit: swept arm wings, and a leg wing with a shallow notch between the feet.
                    fun curve(f: Double, r: Double, to: Offset) { val c = vp.screen(Body.at(p, f, r)); quadraticBezierTo(c.x + o.x, c.y + o.y, to.x + o.x, to.y + o.y) }
                    curve(0.7, 0.45, pts[1]); curve(-0.25, 0.5, pts[2]); curve(-0.6, 0.0, pts[3]); curve(-0.25, -0.5, pts[4]); curve(0.7, -0.45, pts[0])
                }
                close()
            }
            val thin = max(1f, s * 0.02f)
            /** A point a fraction [t] of the way along a curved edge from a to b. */
            fun along(a: Offset, b: Offset, t: Float): Offset {
                val c = edge(a, b, bow)
                val u = 1 - t
                return Offset(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
            }
            /** The same fraction along the front edge and the back edge, for drawing the cell seams. */
            fun seam(t: Float) = along(pts[0], pts[1], t) to along(pts[3], pts[2], t)
            drawPath(shape(drop), Color.Black.copy(alpha = 0.16f))
            when (st) {
                Stance.CRW -> {
                    // Front view: lines run from the pilot's risers up to the canopy.
                    for (t in listOf(0.03f, 0.28f, 0.72f, 0.97f)) drawLine(dark.copy(alpha = 0.7f), at(0.75, if (t < 0.5f) -0.3 else 0.3), seam(t).second, thin)
                    shaded(listOf(tint(suit, 0.25f), shade(suit, 0.8f)), pts[0], pts[2]) { drawPath(shape(Offset.Zero), it) }
                    drawPath(shape(Offset.Zero), dark, style = Stroke(edge))
                    for (k in 1..6) seam(k / 7f).let { (a, b) -> drawLine(dark.copy(alpha = 0.55f), a, b, thin) }
                    // The pilot: arms up on the risers, body, legs.
                    for (r in listOf(-1.0, 1.0)) {
                        drawLine(dark, at(0.25, 0.16 * r), at(0.75, 0.3 * r), 0.13f * s + edge, StrokeCap.Round)
                        drawLine(shade(suit, 0.86f), at(0.25, 0.16 * r), at(0.75, 0.3 * r), 0.13f * s, StrokeCap.Round)
                        drawLine(dark, at(-0.3, 0.12 * r), at(-0.85, 0.2 * r), 0.16f * s + edge, StrokeCap.Round)
                        drawLine(shade(suit, 0.86f), at(-0.3, 0.12 * r), at(-0.85, 0.2 * r), 0.16f * s, StrokeCap.Round)
                        drawLine(BOOT, at(-0.85, 0.2 * r), at(-0.97, 0.22 * r), 0.14f * s, StrokeCap.Round)
                    }
                    drawLine(dark, at(0.3, 0.0), at(-0.28, 0.0), 0.4f * s + 2 * edge, StrokeCap.Round)
                    drawLine(suit, at(0.3, 0.0), at(-0.28, 0.0), 0.4f * s, StrokeCap.Round)
                    drawCircle(shade(HELMET, 0.5f), 0.15f * s + edge / 2, at(0.6, 0.0))
                    drawCircle(HELMET, 0.15f * s, at(0.6, 0.0))
                    labelAt = at(0.02, 0.0)
                    labelSize = 0.24f
                }
                Stance.CANOPY_TOP -> {
                    shaded(listOf(tint(suit, 0.25f), shade(suit, 0.8f)), pts[0], pts[2]) { drawPath(shape(Offset.Zero), it) }
                    drawPath(shape(Offset.Zero), dark, style = Stroke(edge))
                    for (k in 1..6) seam(k / 7f).let { (a, b) -> drawLine(dark.copy(alpha = 0.55f), a, b, thin) }
                    drawLine(dark, along(pts[0], pts[1], 0.2f), at(1.0, 0.0), thin)
                    drawLine(dark, along(pts[0], pts[1], 0.8f), at(1.0, 0.0), thin)
                    drawCircle(dark, 0.13f * s + edge, at(1.0, 0.0))
                    drawCircle(HELMET, 0.13f * s, at(1.0, 0.0))
                }
                else -> {
                    shaded(listOf(tint(suit, 0.25f), shade(suit, 0.8f)), pts[0], pts[2]) { drawPath(shape(Offset.Zero), it) }
                    drawPath(shape(Offset.Zero), dark, style = Stroke(edge))
                    drawLine(shade(suit, 0.7f), at(0.5, 0.0), at(-0.55, 0.0), 0.3f * s, StrokeCap.Round)
                    drawCircle(dark, 0.14f * s + edge / 2, at(0.62, 0.0))
                    drawCircle(HELMET, 0.14f * s, at(0.62, 0.0))
                }
            }
        } else {
            val parts = figure(p, st, suit)
            fun pass(o: Offset, grow: Float, color: (Color) -> Color) {
                for (q in parts) {
                    val a = vp.screen(q.a) + o
                    val w = (q.w * s).toFloat() + grow
                    if (q.a == q.b) drawCircle(color(q.color), w / 2, a) else drawLine(color(q.color), a, vp.screen(q.b) + o, w, StrokeCap.Round)
                }
            }
            pass(drop, edge, { Color.Black.copy(alpha = 0.14f) })
            pass(Offset.Zero, 2 * edge, { if (it == suit || it == shade(suit, 0.86f)) dark else shade(it, 0.5f) })
            pass(Offset.Zero, 0f, { it })

            // Rig on the back, helmet shine, and what tells head-up from head-down.
            when (st) {
                Stance.BELLY -> {
                    drawLine(tint(suit, 0.22f), vp.screen(Body.at(p, 0.34, -0.1)), vp.screen(Body.at(p, -0.24, -0.1)), 0.1f * s, StrokeCap.Round)
                    drawLine(shade(suit, 0.5f), vp.screen(Body.at(p, 0.3, 0.0)), vp.screen(Body.at(p, -0.14, 0.0)), 0.28f * s, StrokeCap.Round)
                    drawCircle(Color.White.copy(alpha = 0.3f), 0.05f * s, vp.screen(Body.at(p, 0.72, -0.05)))
                    labelAt = vp.screen(Body.at(p, 0.08, 0.0))
                    labelSize = 0.26f
                }
                Stance.FULL -> {
                    // Side view: a plain full-length figure with the number on the chest.
                    labelAt = vp.screen(Body.at(p, 0.08, 0.0))
                    labelSize = 0.26f
                }
                Stance.BACK -> {
                    // Back-flying: no rig in view; chest straps cross the torso and the visor faces up.
                    val strap = shade(suit, 0.5f)
                    drawLine(strap, vp.screen(Body.at(p, 0.34, -0.16)), vp.screen(Body.at(p, -0.2, 0.16)), 0.06f * s, StrokeCap.Round)
                    drawLine(strap, vp.screen(Body.at(p, 0.34, 0.16)), vp.screen(Body.at(p, -0.2, -0.16)), 0.06f * s, StrokeCap.Round)
                    drawCircle(Color(0xFF90A4AE), 0.09f * s, vp.screen(Body.at(p, 0.7, 0.0)))
                    labelAt = vp.screen(Body.at(p, 0.08, 0.0))
                    labelSize = 0.26f
                }
                Stance.HEAD_DOWN -> {
                    for (r in listOf(-1.0, 1.0)) {
                        val a = vp.screen(Body.at(p, -0.04, 0.2 * r)); val b = vp.screen(Body.at(p, 0.16, 0.2 * r))
                        drawLine(shade(BOOT, 0.5f), a, b, 0.11f * s + edge, StrokeCap.Round)
                        drawLine(BOOT, a, b, 0.11f * s, StrokeCap.Round)
                    }
                    drawCircle(ink.copy(alpha = 0.7f), 0.42f * s, centre, style = Stroke(max(1.5f, s * 0.03f)))
                    labelSize = 0.22f
                }
                else -> {
                    drawLine(shade(suit, 0.5f), vp.screen(Body.at(p, -0.17, -0.1)), vp.screen(Body.at(p, -0.17, 0.1)), 0.14f * s, StrokeCap.Round)
                    drawCircle(shade(HELMET, 0.5f), 0.17f * s + edge / 2, centre)
                    drawCircle(HELMET, 0.17f * s, centre)
                    drawCircle(Color.White.copy(alpha = 0.3f), 0.05f * s, vp.screen(Body.at(p, 0.06, -0.06)))
                    labelSize = 0.22f
                }
            }
        }

        val label = if (names) jump.person(slot.personId)?.name?.take(10) ?: jump.number(p.slotId) else jump.number(p.slotId)
        val size = (if (label.length > 3) labelSize * 0.7f else labelSize) * s
        if (size >= 7f) label(measurer, label, labelAt, size)
    }

    for (g in grips) {
        val c = when (g.state) {
            HandState.GRIPPED -> Color(0xFF2E9E4F)
            HandState.REACHABLE -> Color(0xFFFFA000)
            HandState.FREE -> continue
        }
        val at = vp.screen(g.hand)
        val r = max(4f, 0.085f * s)
        drawCircle(Color.White, r, at)
        drawCircle(c, r * 0.68f, at)
    }
}
