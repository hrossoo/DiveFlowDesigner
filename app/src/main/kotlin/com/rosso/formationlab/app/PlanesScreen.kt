package com.rosso.formationlab.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.Aircraft
import com.rosso.formationlab.engine.DoorSide
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.PlaneType
import com.rosso.formationlab.engine.Planes
import com.rosso.formationlab.engine.Seating

private val CELL = 52.dp
private val WALL = 30.dp
private val NOSE = 64.dp
private val TAIL = 30.dp

private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

/** Planes on the jump: pick a type, compare doors, and seat the jumpers in the cabin. */
@Composable
fun PlanesScreen(state: EditorState, onBack: () -> Unit) {
    val jump = state.jump
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }

    Page("Planes, doors and seating", onBack) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Box {
                    OutlinedButton(onClick = { adding = true }) { Text("Add a plane") }
                    DropdownMenu(adding, { adding = false }) {
                        DropdownMenuItem({ Text("Custom plane (enter your own figures)") }, {
                            adding = false
                            val next = Manifest.addAircraft(jump, PlaneType("Custom plane", 10, 1.2, 1.2, 2, DoorSide.LEFT, 1.0))
                            state.apply(next); editing = next.aircraft.last().id
                        })
                        Planes.TYPES.forEach { t ->
                            DropdownMenuItem({ Text("${t.name}: ${t.jumpers} jumpers") }, { adding = false; state.apply(Manifest.addAircraft(jump, t)) })
                        }
                    }
                }
                if (jump.aircraft.isEmpty()) Text("No planes on this jump yet.", Modifier.padding(top = 8.dp))
            }
            items(jump.aircraft, key = { it.id }) { a -> PlaneCard(state, a) { editing = a.id } }
            item {
                Text("Door sizes compared", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Every door is drawn to the same scale next to a 1.75 m person. Planes on this jump are filled in. " +
                        "Figures are typical for the type; individual aircraft and door conversions differ, so measure yours if it matters.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            // A plane on the jump keeps the "approximate" note while it still has the catalog's figures.
            val onJump = jump.aircraft.distinctBy { Triple(it.name, it.doorWidth, it.doorHeight) }.map { a ->
                val type = Planes.TYPES.firstOrNull { it.name == a.name && it.doorWidth == a.doorWidth && it.doorHeight == a.doorHeight }
                DoorRow(a.name, a.doorWidth, a.doorHeight, true, type?.approximate == true)
            }
            val catalog = Planes.TYPES.filter { t -> jump.aircraft.none { it.name == t.name } }
            val doors = (onJump +
                catalog.map { DoorRow(it.name, it.doorWidth, it.doorHeight, false, it.approximate) }).sortedByDescending { it.w * it.h }
            items(doors.size) { i -> DoorLine(doors[i]) }
            item { Box(Modifier.size(24.dp)) }
        }
    }

    jump.aircraft.firstOrNull { it.id == editing }?.let { a -> PlaneDialog(a, { editing = null }) { state.apply(Manifest.updateAircraft(jump, it)) } }
}

private class DoorRow(val name: String, val w: Double, val h: Double, val onJump: Boolean, val approximate: Boolean)

@Composable
private fun DoorLine(d: DoorRow) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(132.dp, 84.dp)) {
            val m = size.height / 2.1f // pixels per metre: 2.1 m of height fits
            val floor = size.height - 2f
            // Person for scale.
            val px = 0.3f * m
            drawCircle(ink.copy(alpha = 0.55f), 0.12f * m, Offset(px, floor - 1.63f * m))
            drawLine(ink.copy(alpha = 0.55f), Offset(px, floor - 1.48f * m), Offset(px, floor - 0.75f * m), 0.26f * m, StrokeCap.Round)
            drawLine(ink.copy(alpha = 0.55f), Offset(px - 0.07f * m, floor - 0.75f * m), Offset(px - 0.07f * m, floor - 0.06f * m), 0.12f * m, StrokeCap.Round)
            drawLine(ink.copy(alpha = 0.55f), Offset(px + 0.07f * m, floor - 0.75f * m), Offset(px + 0.07f * m, floor - 0.06f * m), 0.12f * m, StrokeCap.Round)
            val w = (d.w * m).toFloat(); val h = (d.h * m).toFloat()
            val at = Offset(0.7f * m, floor - h)
            if (d.onJump) drawRoundRect(ACCENT.copy(alpha = 0.35f), at, Size(w, h), CornerRadius(4f))
            drawRoundRect(if (d.onJump) ACCENT else ink.copy(alpha = 0.6f), at, Size(w, h), CornerRadius(4f), style = Stroke(if (d.onJump) 5f else 3f))
            drawLine(ink.copy(alpha = 0.4f), Offset(0f, floor), Offset(size.width, floor), 2f)
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(d.name + if (d.onJump) " (on this jump)" else "", style = MaterialTheme.typography.titleSmall)
            Text(Planes.describeDoor(d.w, d.h) + if (d.approximate) ", approximate" else "", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaneCard(state: EditorState, a: Aircraft, onEdit: () -> Unit) {
    val jump = state.jump
    var picked by remember { mutableStateOf<Int?>(null) }
    val aboard = jump.slots.count { it.aircraftId == a.id }
    val waiting = Seating.unseated(jump, a.id)
    val pickedSlot = jump.slot(picked ?: -1)?.takeIf { it.aircraftId == a.id }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$aboard of ${a.capacity} jumpers",
                        color = if (aboard > a.capacity) MaterialTheme.colorScheme.error else Color.Unspecified,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Door: ${Planes.describeDoor(a.doorWidth, a.doorHeight)}, ${a.doorSide.title.lowercase()}", style = MaterialTheme.typography.bodySmall)
                }
                FilterChip(a.lead, { state.apply(Manifest.setLead(jump, a.id)) }, { Text(if (a.lead) "Lead" else "Trail") })
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = { state.apply(Seating.autoSeat(jump, a.id)) }, enabled = waiting.isNotEmpty()) { Text("Seat everyone") }
                TextButton(onClick = { state.apply(Seating.clear(jump, a.id)); picked = null }) { Text("Clear seats") }
                TextButton(onClick = { state.apply(Manifest.removeAircraft(jump, a.id)) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
            Text(
                when {
                    pickedSlot != null -> "Tap a seat for ${jump.label(pickedSlot.id)} (slot ${pickedSlot.id})."
                    aboard == 0 -> "Nobody is on this plane yet. In the editor, select jumpers and tap Plane."
                    else -> "Tap a jumper, then tap a seat. Tapping a taken seat swaps the two."
                },
                style = MaterialTheme.typography.bodySmall,
                minLines = 2, // fixed height, so the cabin does not move under the finger
            )
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                Cabin(jump, a, picked) { seat ->
                    val there = Seating.occupants(jump, a.id)[seat]
                    val p = pickedSlot
                    when {
                        p != null -> { state.apply(Seating.seat(jump, p.id, seat)); picked = null }
                        there != null -> picked = there.id
                    }
                }
            }
            if (waiting.isNotEmpty()) {
                Text("Not seated yet", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    waiting.forEach { s -> FilterChip(picked == s.id, { picked = if (picked == s.id) null else s.id }, { Text("${s.id} ${jump.person(s.personId)?.name ?: ""}".trim()) }) }
                }
            }
            if (pickedSlot?.seat != null) TextButton(onClick = { state.apply(Seating.seat(jump, pickedSlot.id, null)); picked = null }) { Text("Take slot ${pickedSlot.id} out of the seat") }
            val order = Seating.exitOrder(jump, a.id)
            if (order.size > 1) Text(
                "Nearest the door first: " + order.joinToString(", ") { it.id.toString() },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Top-down cabin: nose at the top, the door marked in blue, one square per seat. */
@Composable
private fun Cabin(jump: Jump, a: Aircraft, picked: Int?, onSeat: (Int) -> Unit) {
    val rows = Seating.rows(a)
    val ink = MaterialTheme.colorScheme.onSurface
    val hull = MaterialTheme.colorScheme.surface
    val seats = Seating.occupants(jump, a.id)
    // The tap handler outlives recompositions, so it must always call the newest callback.
    val seatTapped by rememberUpdatedState(onSeat)
    Canvas(
        Modifier.size(CELL * a.abreast + WALL * 2, NOSE + CELL * rows + TAIL).pointerInput(a, jump) {
            detectTapGestures { o ->
                val col = ((o.x - WALL.toPx()) / CELL.toPx()).toInt()
                val row = ((o.y - NOSE.toPx()) / CELL.toPx()).toInt()
                val seat = row * a.abreast + col
                if (o.x >= WALL.toPx() && o.y >= NOSE.toPx() && col in 0 until a.abreast && seat in 0 until a.capacity) seatTapped(seat)
            }
        }
    ) {
        val cell = CELL.toPx(); val wall = WALL.toPx(); val nose = NOSE.toPx()
        val left = wall * 0.45f; val right = size.width - wall * 0.45f
        val round = CornerRadius((right - left) / 2, nose * 0.9f)
        drawRoundRect(hull, Offset(left, 4f), Size(right - left, size.height - 8f), round)
        drawRoundRect(ink.copy(alpha = 0.7f), Offset(left, 4f), Size(right - left, size.height - 8f), round, style = Stroke(4f))
        // Cockpit bulkhead.
        drawLine(ink.copy(alpha = 0.35f), Offset(left + 8f, nose - 6f), Offset(right - 8f, nose - 6f), 3f)
        drawIntoCanvas {
            textPaint.color = ink.copy(alpha = 0.6f).toArgb(); textPaint.textSize = cell * 0.24f; textPaint.clearShadowLayer()
            it.nativeCanvas.drawText("FRONT", size.width / 2, nose * 0.62f, textPaint)
        }
        // Door.
        val doorLen = (a.doorWidth / 0.75 * cell).toFloat().coerceIn(cell * 0.6f, cell * rows.toFloat())
        val (dr, _) = Seating.doorSeat(a)
        if (a.doorSide == DoorSide.TAIL) {
            val y = nose + rows * cell + TAIL.toPx() * 0.55f
            val half = minOf(doorLen, right - left - 24f) / 2
            drawLine(hull, Offset(size.width / 2 - half, size.height - 4f), Offset(size.width / 2 + half, size.height - 4f), 10f)
            drawLine(ACCENT, Offset(size.width / 2 - half, y), Offset(size.width / 2 + half, y), 10f, StrokeCap.Round)
        } else {
            val x = if (a.doorSide == DoorSide.LEFT) left else right
            val mid = (nose + (dr + 0.5f) * cell).coerceIn(nose + doorLen / 2, nose + rows * cell - doorLen / 2 + 1f)
            drawLine(hull, Offset(x, mid - doorLen / 2), Offset(x, mid + doorLen / 2), 10f)
            drawLine(ACCENT, Offset(x, mid - doorLen / 2), Offset(x, mid + doorLen / 2), 10f, StrokeCap.Round)
        }
        for (seat in 0 until a.capacity) {
            val c = Offset(wall + (Seating.col(a, seat) + 0.5f) * cell, nose + (Seating.row(a, seat) + 0.5f) * cell)
            drawRoundRect(ink.copy(alpha = 0.25f), Offset(c.x - cell * 0.44f, c.y - cell * 0.44f), Size(cell * 0.88f, cell * 0.88f), CornerRadius(cell * 0.18f), style = Stroke(2f))
            val s = seats[seat] ?: continue
            if (s.id == picked) drawCircle(ACCENT, cell * 0.44f, c, style = Stroke(6f))
            drawCircle(Color(s.color).copy(alpha = 1f), cell * 0.36f, c)
            drawCircle(ink.copy(alpha = 0.6f), cell * 0.36f, c, style = Stroke(2f))
            drawIntoCanvas {
                textPaint.color = android.graphics.Color.WHITE; textPaint.textSize = cell * 0.36f
                textPaint.setShadowLayer(cell * 0.06f, 0f, 0f, android.graphics.Color.BLACK)
                it.nativeCanvas.drawText(s.id.toString(), c.x, c.y + cell * 0.13f, textPaint)
            }
        }
    }
}

@Composable
private fun PlaneDialog(a: Aircraft, onClose: () -> Unit, onSave: (Aircraft) -> Unit) {
    var name by remember { mutableStateOf(a.name) }
    var seats by remember { mutableStateOf(a.capacity.toString()) }
    var w by remember { mutableStateOf("%.2f".format(a.doorWidth)) }
    var h by remember { mutableStateOf("%.2f".format(a.doorHeight)) }
    var abreast by remember { mutableStateOf(a.abreast) }
    var side by remember { mutableStateOf(a.doorSide) }
    var at by remember { mutableStateOf(a.doorAt.toFloat()) }
    fun num(s: String) = s.replace(',', '.').toDoubleOrNull()
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    FormDialog("Plane details", "Save", onClose, {
        onSave(
            a.copy(
                name = name.trim().ifBlank { a.name },
                capacity = (seats.toIntOrNull() ?: a.capacity).coerceIn(1, 200),
                doorWidth = (num(w) ?: a.doorWidth).coerceIn(0.3, 5.0),
                doorHeight = (num(h) ?: a.doorHeight).coerceIn(0.3, 5.0),
                abreast = abreast, doorSide = side, doorAt = at.toDouble(),
            )
        )
    }) {
        OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") })
        OutlinedTextField(seats, { seats = it.filter(Char::isDigit).take(3) }, singleLine = true, label = { Text("Jumpers it carries") }, keyboardOptions = number)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(w, { w = it }, Modifier.weight(1f), singleLine = true, label = { Text("Door width, m") }, keyboardOptions = number)
            OutlinedTextField(h, { h = it }, Modifier.weight(1f), singleLine = true, label = { Text("Door height, m") }, keyboardOptions = number)
        }
        Text("Jumpers side by side", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (1..4).forEach { n -> FilterChip(abreast == n, { abreast = n }, { Text("$n") }) } }
        Text("Door", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DoorSide.entries.forEach { s -> FilterChip(side == s, { side = s }, { Text(s.title) }) }
        }
        if (side != DoorSide.TAIL) {
            Text("Door position: ${if (at < 0.34f) "front" else if (at < 0.67f) "middle" else "rear"} of the cabin", style = MaterialTheme.typography.labelMedium)
            Slider(at, { at = it })
        }
    }
}
