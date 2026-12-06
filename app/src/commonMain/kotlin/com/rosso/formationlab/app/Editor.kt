package com.rosso.formationlab.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.Block
import com.rosso.formationlab.engine.Body
import com.rosso.formationlab.engine.DesignerFile
import com.rosso.formationlab.engine.Flying
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.HandState
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.PALETTE
import com.rosso.formationlab.engine.Pose
import com.rosso.formationlab.engine.Pools
import com.rosso.formationlab.engine.Puzzler
import com.rosso.formationlab.engine.Space
import com.rosso.formationlab.engine.Stance
import com.rosso.formationlab.engine.Vec
import com.rosso.formationlab.engine.View
import com.rosso.formationlab.engine.fixed
import com.rosso.formationlab.engine.normDeg
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

private enum class Dlg { BLOCK, SYMMETRY, COLOR, STANCE, TUNNEL, RENAME, POINT_NAME, PLANE, VIEW, PUBLISH }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    state: EditorState, store: Store, online: Online, onSignIn: () -> Unit, backdrop: Boolean, onBackdrop: (Boolean) -> Unit,
    onBack: () -> Unit, onSlots: () -> Unit, onPlanes: () -> Unit, onPresent: () -> Unit,
) {
    val sharing = rememberSharing()
    val measurer = rememberTextMeasurer()
    val jump = state.jump
    var size by remember { mutableStateOf(IntSize.Zero) }
    var vp by remember { mutableStateOf<ViewPort?>(null) }
    var lasso by remember { mutableStateOf(false) }
    var lassoPath by remember { mutableStateOf(listOf<Offset>()) }
    var snap by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    var playing by remember { mutableStateOf(false) }
    var anim by remember { mutableStateOf<Float?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var publishPublic by remember { mutableStateOf(false) }

    fun fit() {
        if (size.width > 0) vp = fitView(jump, if (state.side) jump.points.map { Ops.sideView(jump, it) } else jump.points, size.width.toFloat(), size.height.toFloat())
    }
    LaunchedEffect(size) { if (vp == null) fit() }

    // Play the dive from the current point (or from the start if already at the end).
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val last = state.jump.points.size - 1
        val from = if (state.pointIndex >= last) 0 else state.pointIndex
        val ms = if (state.jump.slots.size > 20) 3000 else 1400
        for (i in from until last) {
            animate(0f, 1f, animationSpec = tween(ms, 350, LinearEasing)) { v, _ -> anim = i + v }
        }
        state.pointIndex = last
        anim = null
        playing = false
    }

    val shown = anim?.let { a ->
        val i = a.toInt().coerceIn(0, jump.points.size - 2)
        Ops.interpolate(jump.points[i], jump.points[i + 1], (a - i).toDouble()).let { if (state.side) Ops.sideView(jump, it) else it }
    } ?: state.shown()
    val settled = anim == null && state.dragDelta == Vec.ZERO
    val grips = remember(jump, state.pointIndex, settled, state.side) { if (settled && !state.side && !state.point.plane) Grips.report(jump, state.point) else emptyList() }
    val sel = state.selection

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(jump.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    TextButton(onClick = { state.undo() }, enabled = state.canUndo) { Text("Undo") }
                    TextButton(onClick = { state.redo() }, enabled = state.canRedo) { Text("Redo") }
                    TextButton(onClick = { menu = true }) { Text("Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        @Composable fun item(text: String, action: () -> Unit) =
                            DropdownMenuItem(text = { Text(text) }, onClick = { menu = false; action() })
                        item("Add jumper") {
                            val c = vp?.world(Offset(size.width / 2f, size.height / 2f)) ?: Vec.ZERO
                            val (j, ids) = Ops.addPoses(jump, listOf(Pose(0, c.x, c.y)), jump.flying.stance(jump.slots.size))
                            state.apply(j); state.selection = ids.toSet()
                        }
                        item("Add group...") { dialog = Dlg.BLOCK }
                        item("Select all") { state.selection = jump.slots.map { it.id }.toSet() }
                        item(if (lasso) "Stop drawing to select" else "Draw around to select") { lasso = !lasso }
                        item("Zoom to fit") { fit() }
                        item(if (backdrop) "Hide background" else "Show background") { onBackdrop(!backdrop) }
                        HorizontalDivider()
                        item("Shorten everyone's flying (puzzler)") {
                            val before = Puzzler.totalTravel(jump)
                            val solved = Puzzler.solve(jump)
                            state.apply(solved)
                            note = "Total flying between points: ${fixed(Puzzler.totalTravel(solved), 0)} m, was ${fixed(before, 0)} m"
                        }
                        item("Tunnel size...") { dialog = Dlg.TUNNEL }
                        item("People and slots") { onSlots() }
                        item("Planes, doors and seating") { onPlanes() }
                        if (sel.isNotEmpty()) item("Put the selected jumpers on a plane...") { dialog = Dlg.PLANE }
                        item("Present") { onPresent() }
                        HorizontalDivider()
                        item("Rename jump...") { dialog = Dlg.RENAME }
                        item("Name this point...") { dialog = Dlg.POINT_NAME }
                        item("This point is seen from...") { dialog = Dlg.VIEW }
                        item("Save as a dive pool") { store.savePool(Pools.fromJump(jump)); note = "Saved \"${jump.name}\" as a pool for the dive builder" }
                        HorizontalDivider()
                        item(if (online.onlineId(state.id) != null) "Update the online copy..." else "Save to my account...") { publishPublic = false; dialog = Dlg.PUBLISH }
                        item("Publish for everyone...") { publishPublic = true; dialog = Dlg.PUBLISH }
                        item("Share as a link") { Export.link(sharing, jump).let { if (it.isNotEmpty()) note = it } }
                        item("Share jump file") { Export.jumpFile(sharing, jump) }
                        item("Share dive as animated GIF") { Export.gif(sharing, jump, measurer) }
                        item("Share as Skydive Designer file (experimental)") {
                            Export.designerFile(sharing, jump)
                            val unsure = DesignerFile.unconfirmed(jump)
                            note = "Saved as a .jump file. This export has not been tested in Skydive Designer yet." +
                                (if (unsure.isEmpty()) "" else " The file names for these body positions are guesses: ${unsure.joinToString(", ") { it.title }}.") +
                                " Arm positions, seating and door sizes are not part of that format."
                        }
                        item("Share this point as image") { Export.png(sharing, jump, state.pointIndex, measurer) }
                        item("Share this point as PDF") { Export.pdf(sharing, jump, measurer, state.pointIndex) }
                        item("Share dive manual (PDF)") { Export.pdf(sharing, jump, measurer) }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth()) {
                    if (sel.isNotEmpty()) {
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.Center) {
                            val step = if (snap) 15.0 else 3.0
                            fun turn(deg: Double) {
                                var j = Ops.rotate(jump, state.pointIndex, sel, deg)
                                if (snap && sel.size == 1) j = Ops.snapHeadings(j, state.pointIndex, sel)
                                state.apply(j)
                            }
                            fun arms(l: Double, r: Double) {
                                val p = state.point.pose(sel.first()) ?: return
                                state.apply(Ops.setArms(jump, state.pointIndex, sel, p.leftArm + l, p.rightArm + r))
                            }
                            TextButton(onClick = { turn(-step) }) { Text("Turn left") }
                            TextButton(onClick = { turn(step) }) { Text("Turn right") }
                            FilterChip(selected = snap, onClick = { snap = !snap }, label = { Text("Snap 15°") })
                            TextButton(onClick = { state.apply(Ops.autoGrip(jump, state.pointIndex, sel)) }) { Text("Take grips") }
                            TextButton(onClick = { arms(-0.1, 0.0) }) { Text("L arm -") }
                            TextButton(onClick = { arms(0.1, 0.0) }) { Text("L arm +") }
                            TextButton(onClick = { arms(0.0, -0.1) }) { Text("R arm -") }
                            TextButton(onClick = { arms(0.0, 0.1) }) { Text("R arm +") }
                            // How the selection gets here from the point before: which way it turns, and whether it flies as one piece.
                            if (state.pointIndex > 0 && !state.point.plane) {
                                val turn = Ops.turnOf(state.point, sel)
                                TextButton(onClick = { state.apply(Ops.setTurn(jump, state.pointIndex, sel, when (turn) { 0 -> 1; 1 -> -1; else -> 0 })) }) {
                                    Text("Turns in: " + when (turn) { 0 -> "shorter way"; 1 -> "clockwise"; -1 -> "anticlockwise"; else -> "mixed" })
                                }
                                val piece = sel.firstNotNullOfOrNull { state.point.piece(it) }
                                when {
                                    piece != null && piece.ids.toSet() == sel || (piece != null && sel.size == 1) ->
                                        TextButton(onClick = { state.apply(Ops.splitPieces(jump, state.pointIndex, sel)) }) { Text("Split the piece") }
                                    sel.size >= 2 -> TextButton(onClick = { state.apply(Ops.makePiece(jump, state.pointIndex, sel)) }) { Text("Fly in as a piece") }
                                }
                            }
                            TextButton(onClick = { dialog = Dlg.COLOR }) { Text("Colour") }
                            TextButton(onClick = { dialog = Dlg.STANCE }) { Text("Position") }
                            TextButton(onClick = { dialog = Dlg.SYMMETRY }) { Text("Symmetry") }
                            TextButton(onClick = { state.apply(Ops.removeSlots(jump, sel)) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                        HorizontalDivider()
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { state.pointIndex-- }, enabled = state.pointIndex > 0 && !playing) { Text("Prev") }
                            Text("Point ${state.pointIndex + 1}/${jump.points.size}", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { state.pointIndex++ }, enabled = state.pointIndex < jump.points.size - 1 && !playing) { Text("Next") }
                        }
                        Row {
                            TextButton(onClick = { playing = !playing; if (!playing) anim = null }, enabled = jump.points.size > 1) { Text(if (playing) "Stop" else "Play") }
                            TextButton(onClick = { state.apply(Ops.addPoint(jump, state.pointIndex)); state.pointIndex++ }, enabled = !playing) { Text("Add point") }
                            TextButton(onClick = { state.apply(Ops.removePoint(jump, state.pointIndex)) }, enabled = jump.points.size > 1 && !playing) { Text("Delete") }
                        }
                    }
                }
            }
        },
    ) { pad ->
        val ink = MaterialTheme.colorScheme.onSurface
        val dark = isSystemInDarkTheme()
        Box(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Canvas(
                Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(Unit) {
                    // Mouse wheel or trackpad scroll zooms about the pointer (for desktop browsers).
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.type != PointerEventType.Scroll) continue
                            val ch = ev.changes.firstOrNull() ?: continue
                            val cur = vp ?: continue
                            val scale = (cur.scale * (if (ch.scrollDelta.y > 0) 0.9f else 1.1f)).coerceIn(4f, 600f)
                            val k = scale / cur.scale
                            vp = ViewPort(scale, ch.position.x + (cur.cx - ch.position.x) * k, ch.position.y + (cur.cy - ch.position.y) * k)
                            ch.consume()
                        }
                    }
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val view = vp ?: return@awaitEachGesture
                        val at = view.world(down.position)
                        val busy = lasso || playing
                        // A hand or the turn handle of the selection is picked up before the jumper underneath it.
                        val hand = if (busy) null else state.handHandles(state.point).firstOrNull { (it.second - at).len() <= max(0.2, 22.0 / view.scale) }?.first
                        val turning = if (busy || hand != null) null else state.rotateHandle(state.point)?.takeIf { (it - at).len() <= max(0.3, 26.0 / view.scale) }
                        val pivot = Ops.centroid(state.point, state.selection)
                        fun bearing(v: Vec) = atan2(v.x, -v.y) * 180 / PI
                        var twist = 0f
                        val hit = if (busy || hand != null || turning != null) null else Ops.hit(state.onScreen(), at)
                        var moved = false
                        var multi = false
                        val path = arrayListOf(down.position)
                        // Dragging a jumper that is not selected picks it up on its own.
                        if (hit != null && hit !in state.selection) state.selection = setOf(hit)
                        state.dragAnchor = hit
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val cur = vp ?: break
                            if (pressed.size >= 2) {
                                multi = true
                                state.dragDelta = Vec.ZERO
                                lassoPath = emptyList()
                                // Twisting two fingers turns the selection, once the twist is clearly meant.
                                twist += ev.calculateRotation()
                                if (state.selection.isNotEmpty() && !state.side && !busy && abs(twist) > 8f) state.rotDelta = (twist - 8f * sign(twist)).toDouble()
                                val zoom = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val c = ev.calculateCentroid()
                                val scale = (cur.scale * zoom).coerceIn(4f, 600f)
                                val k = scale / cur.scale
                                vp = ViewPort(scale, c.x + (cur.cx - c.x) * k + pan.x, c.y + (cur.cy - c.y) * k + pan.y)
                            } else if (!multi) {
                                val ch = pressed[0]
                                if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                if (moved) when {
                                    hand != null -> state.handDrag = Triple(state.selection.first(), hand, cur.world(ch.position))
                                    turning != null -> state.rotDelta = normDeg(bearing(cur.world(ch.position) - pivot) - bearing(turning - pivot) + 180) - 180
                                    lasso -> { path += ch.position; lassoPath = path.toList() }
                                    hit != null -> state.dragDelta = cur.world(ch.position) - cur.world(down.position)
                                    else -> { val d = ch.position - ch.previousPosition; vp = cur.copy(cx = cur.cx + d.x, cy = cur.cy + d.y) }
                                }
                            }
                            ev.changes.forEach { it.consume() }
                        }
                        val end = vp ?: view
                        when {
                            multi -> state.dropRotate(snap)
                            hand != null -> state.dropHand()
                            turning != null -> state.dropRotate(snap)
                            !moved && !lasso -> state.selection = when {
                                hit == null -> emptySet()
                                else -> setOf(hit)
                            }
                            lasso && moved -> state.selection = Ops.inside(state.onScreen(), path.map { end.world(it) })
                            hit != null && state.dragDelta != Vec.ZERO -> state.drop()
                        }
                        state.dragDelta = Vec.ZERO
                        state.rotDelta = 0.0
                        state.handDrag = null
                        lassoPath = emptyList()
                    }
                }
            ) {
                val view = vp ?: return@Canvas
                if (backdrop) drawBackdrop(view, dark)
                drawFormation(jump, shown, view, measurer, if (anim == null) sel else emptySet(), grips, ink)
                if (anim == null && !state.side) {
                    // Pieces flying into this point: a ring round each, with the way it turns.
                    for (piece in shown.pieces) {
                        val members = shown.poses.filter { it.slotId in piece.ids }
                        if (members.size < 2) continue
                        val c = Ops.centroid(shown, piece.ids.toSet())
                        val r = (members.maxOf { (Body.pos(it) - c).len() } + 1.25).toFloat() * view.scale
                        val o = view.screen(c)
                        drawCircle(ink.copy(alpha = 0.55f), r, o, style = Stroke(max(2f, view.scale * 0.03f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(view.scale * 0.35f, view.scale * 0.2f))))
                        label(measurer, "piece: " + when (piece.turn) { 1 -> "clockwise"; -1 -> "anticlockwise"; else -> "shorter way" }, Offset(o.x, o.y - r - view.scale * 0.28f), max(13f, view.scale * 0.26f), ink, edge = false)
                    }
                }
                if (anim == null) {
                    // Handles on the selection: one to turn it, and one on each hand of a single jumper.
                    state.handHandles(shown).forEach { (_, h) -> drawCircle(ACCENT, max(11f, view.scale * 0.13f), view.screen(h), style = Stroke(max(3f, view.scale * 0.035f))) }
                    state.rotateHandle(shown)?.let { h ->
                        val o = view.screen(h)
                        val r = max(13f, view.scale * 0.16f)
                        drawCircle(ACCENT, r, o)
                        drawArc(Color.White, -60f, 270f, false, Offset(o.x - r * 0.5f, o.y - r * 0.5f), androidx.compose.ui.geometry.Size(r, r), style = Stroke(r * 0.2f))
                    }
                }
                if (lassoPath.size > 1) {
                    val p = Path().apply { moveTo(lassoPath[0].x, lassoPath[0].y); lassoPath.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(p, ink, style = Stroke(3f))
                }
            }
            val open = grips.count { it.state == HandState.REACHABLE }
            val status = buildString {
                append("${jump.slots.size} jumpers")
                if (state.point.name.isNotBlank()) append(" · ${state.point.name}")
                if (state.pointIndex > 0 && sel.isNotEmpty() && !state.side) Ops.turnOf(state.point, sel)?.takeIf { it != 0 }?.let { append(if (it > 0) " · turns in clockwise" else " · turns in anticlockwise") }
                if (state.side) append(if (jump.flying.horizontal) " · from behind: drag up or down to set a flyer's level" else " · side view: drag up or down to set a jumper's level")
                else if (state.point.view != View.TOP) append(" · ${state.point.view.title.lowercase()}")
                if (open > 0) append(" · $open grip(s) can close")
                jump.tunnelFt?.let { append(if (Space.fitsTunnel(jump, state.point, it)) " · fits ${it.roundToInt()} ft tunnel" else " · too big for ${it.roundToInt()} ft tunnel") }
                if (lasso) append(" · draw around jumpers to select")
                if (sel.size > 1) append(" · ${sel.size} selected")
            }
            Column(Modifier.align(Alignment.TopStart).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(status, style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(state.snapGrid, { state.toggleSnapGrid() }, { Text("Snap to grid") })
                    FilterChip(state.snapGrip, { state.toggleSnapGrip() }, { Text("Snap to grips") })
                    FilterChip(state.autoGrip, { state.toggleAutoGrip() }, { Text("Auto grips") })
                    // Vertical dives can be stacked at different levels, which only shows from the side.
                    if (jump.flying.vertical || jump.flying.horizontal || state.side) {
                        FilterChip(state.side, { state.side = !state.side; state.selection = emptySet(); fit() }, { Text(if (jump.flying.horizontal) "From behind" else "Side view") })
                    }
                }
            }
            if (jump.slots.isEmpty()) Text(
                "Empty jump. Use the menu to add a jumper or a group.",
                Modifier.align(Alignment.Center).padding(24.dp), style = MaterialTheme.typography.bodyLarge,
            )
        }
    }

    note?.let { Notice(it) { note = null } }

    when (dialog) {
        Dlg.BLOCK -> {
            var block by remember { mutableStateOf(if (jump.flying.horizontal) Block.VEE else Block.STAR) }
            var n by remember { mutableStateOf(4f) }
            var flying by remember { mutableStateOf(jump.flying) }
            FormDialog("Add group", "Add", { dialog = null }, {
                val c = vp?.world(Offset(size.width / 2f, size.height / 2f)) ?: Vec.ZERO
                val (j, ids) = Ops.addBlock(jump, block, n.roundToInt(), c, flying)
                state.apply(j); state.selection = ids.toSet()
            }) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Block.entries.filter { it.horizontal == flying.horizontal }.forEach { b -> FilterChip(block == b, { block = b }, { Text(b.title) }, Modifier.padding(end = 6.dp)) }
                }
                if (block.fixedCount == null) {
                    Text("Jumpers: ${n.roundToInt()}")
                    Slider(n, { n = it }, valueRange = 2f..20f, steps = 17)
                } else Text("Jumpers: ${block.fixedCount}")
                Text("Body position", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Flying.entries.forEach { f ->
                        FilterChip(flying == f, {
                            flying = f
                            // Keep the chosen group valid for this kind of flying.
                            if (block.horizontal != f.horizontal) block = if (f.horizontal) Block.VEE else Block.STAR
                        }, { Text(f.title) }, Modifier.padding(end = 6.dp))
                    }
                }
            }
        }
        Dlg.SYMMETRY -> {
            var n by remember { mutableStateOf(4f) }
            var mirror by remember { mutableStateOf(false) }
            FormDialog("Symmetry", "Repeat", { dialog = null }, {
                val (j, ids) = Ops.symmetrize(jump, sel, n.roundToInt(), mirror)
                state.apply(j); state.selection = sel + ids
            }) {
                Text("Repeats the ${sel.size} selected jumper(s) around the centre cross, in every point.")
                Text("Sections: ${n.roundToInt()} (adds ${sel.size * (n.roundToInt() - 1)} jumpers)")
                Slider(n, { n = it }, valueRange = 2f..10f, steps = 7)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(mirror, { mirror = it }); Text("  Mirror every other section")
                }
            }
        }
        Dlg.COLOR -> PickDialog("Colour", { dialog = null }) { close ->
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                PALETTE.forEach { c ->
                    Box(Modifier.padding(4.dp).size(44.dp).clip(CircleShape).background(Color(c)).clickable {
                        state.apply(Ops.editSlots(jump, sel) { it.copy(color = c) }); close()
                    })
                }
            }
        }
        Dlg.STANCE -> PickDialog("Body position", { dialog = null }) { close ->
            var onlyHere by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(onlyHere, { onlyHere = it }); Text("  Only in this point")
            }
            Stance.entries.forEach { s ->
                TextButton(onClick = { state.apply(Ops.setStance(jump, if (onlyHere) state.pointIndex else null, sel, s)); close() }) { Text(s.title) }
            }
            Text("New jumpers on this jump are added as: ${jump.flying.title}", style = MaterialTheme.typography.bodySmall)
        }
        Dlg.TUNNEL -> PickDialog("Tunnel size", { dialog = null }) { close ->
            TextButton(onClick = { state.apply(jump.copy(tunnelFt = null)); close() }) { Text("No tunnel (open sky)") }
            Space.TUNNELS_FT.forEach { ft ->
                TextButton(onClick = { state.apply(jump.copy(tunnelFt = ft)); fit(); close() }) { Text("${ft.roundToInt()} ft") }
            }
        }
        Dlg.PLANE -> PickDialog("Plane for ${sel.size} jumper(s)", { dialog = null }) { close ->
            if (jump.aircraft.isEmpty()) Text("No planes yet. Add them under Planes, doors and seating in the menu.")
            jump.aircraft.forEach { a ->
                val n = jump.slots.count { it.aircraftId == a.id }
                TextButton(onClick = { state.apply(Manifest.assignAircraft(jump, sel, a.id)); close() }) {
                    Text("${a.name}${if (a.lead) " (lead)" else ""}: $n of ${a.capacity}")
                }
            }
            TextButton(onClick = { state.apply(Manifest.assignAircraft(jump, sel, null)); close() }) { Text("No plane") }
        }
        Dlg.VIEW -> PickDialog("Point ${state.pointIndex + 1} is seen", { dialog = null }) { close ->
            View.entries.forEach { v ->
                TextButton(onClick = { state.apply(Ops.setView(jump, state.pointIndex, v)); close() }) { Text(v.title + if (state.point.view == v) " (now)" else "") }
            }
            Text("From the side, set jumpers to \"Full length (side view)\" under Position: a heading of 0 is head up, 180 head down.", style = MaterialTheme.typography.bodySmall)
        }
        Dlg.RENAME -> TextDialog("Rename jump", jump.name, { dialog = null }) { state.apply(jump.copy(name = it.ifBlank { "Untitled" })) }
        Dlg.POINT_NAME -> TextDialog("Name of point ${state.pointIndex + 1}", state.point.name, { dialog = null }) {
            state.apply(Ops.renamePoint(jump, state.pointIndex, it))
        }
        Dlg.PUBLISH -> PublishDialog(online, state, publishPublic, onSignIn) { dialog = null }
        null -> Unit
    }
}

@Composable
fun Notice(text: String, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    text = { Text(text) },
)

@Composable
fun FormDialog(title: String, confirm: String, onClose: () -> Unit, onConfirm: () -> Unit, content: @Composable () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(title) },
    text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } },
    confirmButton = { TextButton(onClick = { onConfirm(); onClose() }) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
)

@Composable
fun PickDialog(title: String, onClose: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(title) },
    text = { Column { content(onClose) } },
    confirmButton = { TextButton(onClick = onClose) { Text("Cancel") } },
)

@Composable
fun TextDialog(title: String, initial: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    FormDialog(title, "Save", onClose, { onSave(text.trim()) }) {
        OutlinedTextField(text, { text = it }, singleLine = true)
    }
}
