package com.rosso.formationlab.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.DivePool
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.PoolItem
import com.rosso.formationlab.engine.Pools
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            actions = { actions() },
        )
    },
) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } }

/** Roster, who is in which slot, and which plane each slot rides. */
@Composable
fun SlotsScreen(state: EditorState, store: Store, onPlanes: () -> Unit, onBack: () -> Unit) {
    val sharing = rememberSharing()
    val measurer = rememberTextMeasurer()
    // Other saved jumps, to spot people booked twice on the same load.
    val others = remember { store.list().filter { it.id != state.id }.map { it.jump } }
    val jump = state.jump
    var names by remember { mutableStateOf(jump.roster.joinToString("\n") { it.name }) }

    Page("People and slots", onBack, actions = {
        TextButton(onClick = { sharing.text("${jump.name} manifest", Manifest.text(jump)) }) { Text("Share manifest") }
    }) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val issues = Manifest.issues(jump) + Manifest.clashes(jump, others)
            if (issues.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("To sort out", style = MaterialTheme.typography.titleSmall)
                        issues.forEach { Text("- $it") }
                    }
                }
            }
            item {
                OutlinedTextField(
                    jump.load, { state.apply(jump.copy(load = it.take(40))) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Load or time (jumps with the same load are checked for double bookings)") },
                )
                TextButton(onClick = { Export.receipt(sharing, jump, issues, measurer) }) { Text("Manifest picture for a receipt printer") }
            }
            item {
                Text("Roster", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    names, { names = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                    label = { Text("One name per line (${Manifest.countNames(names)} names, ${jump.slots.size} slots)") },
                )
                Row {
                    TextButton(onClick = { state.apply(Manifest.setRoster(jump, names)) }) { Text("Save roster") }
                    TextButton(onClick = {
                        var j = Manifest.setRoster(jump, names)
                        val free = j.roster.filter { p -> j.slots.none { it.personId == p.id } }.iterator()
                        for (s in j.slots) if (s.personId == null && free.hasNext()) j = Manifest.assignPerson(j, s.id, free.next().id)
                        state.apply(j)
                    }) { Text("Save and fill open slots in order") }
                }
            }
            item {
                Text("Planes", style = MaterialTheme.typography.titleMedium)
                jump.aircraft.forEach { a ->
                    val n = jump.slots.count { it.aircraftId == a.id }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${a.name}: $n of ${a.capacity}", Modifier.weight(1f), color = if (n > a.capacity) MaterialTheme.colorScheme.error else Color.Unspecified)
                        FilterChip(a.lead, { state.apply(Manifest.setLead(jump, a.id)) }, { Text(if (a.lead) "Lead" else "Trail") })
                        TextButton(onClick = { state.apply(Manifest.removeAircraft(jump, a.id)) }) { Text("Remove") }
                    }
                }
                TextButton(onClick = onPlanes) { Text(if (jump.aircraft.isEmpty()) "Add planes" else "Planes, doors and seating") }
                Text("Tip: in the editor, draw around a group and choose \"Put the selected jumpers on a plane\" in the menu to load them together.", style = MaterialTheme.typography.bodySmall)
            }
            item { Text("Slots", style = MaterialTheme.typography.titleMedium) }
            items(jump.slots, key = { it.id }) { slot ->
                var who by remember { mutableStateOf(false) }
                var plane by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Color(slot.color)))
                    Text("  ${slot.id}", Modifier.width(48.dp))
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick = { who = true }) { Text(jump.person(slot.personId)?.name ?: "(open)") }
                        DropdownMenu(who, { who = false }) {
                            DropdownMenuItem({ Text("(open)") }, { who = false; state.apply(Manifest.assignPerson(jump, slot.id, null)) })
                            jump.roster.forEach { p ->
                                val held = jump.slots.firstOrNull { it.personId == p.id && it.id != slot.id }
                                DropdownMenuItem(
                                    { Text(if (held != null) "${p.name} (moves from slot ${held.id})" else p.name) },
                                    { who = false; state.apply(Manifest.assignPerson(jump, slot.id, p.id)) },
                                )
                            }
                        }
                    }
                    Box {
                        TextButton(onClick = { plane = true }) { Text(jump.aircraft.firstOrNull { it.id == slot.aircraftId }?.name ?: "No plane") }
                        DropdownMenu(plane, { plane = false }) {
                            DropdownMenuItem({ Text("No plane") }, { plane = false; state.apply(Manifest.assignAircraft(jump, setOf(slot.id), null)) })
                            jump.aircraft.forEach { a ->
                                DropdownMenuItem({ Text(a.name) }, { plane = false; state.apply(Manifest.assignAircraft(jump, setOf(slot.id), a.id)) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MY_POOLS = "My pools"

/** Draws competition rounds by association, discipline and class, and turns each round into a jump. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuilderScreen(store: Store, onBack: () -> Unit, onDone: () -> Unit) {
    val custom = remember { store.pools() }
    var association by remember { mutableStateOf(Pools.USPA) }
    var discipline by remember { mutableStateOf("4-way FS") }
    var category by remember { mutableStateOf("Open") }
    var customName by remember { mutableStateOf(custom.firstOrNull()?.name) }
    var tieBreak by remember { mutableStateOf(true) }
    var draw by remember { mutableStateOf(listOf<List<PoolItem>>()) }
    var showPool by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()

    val associations = Pools.CLASSES.map { it.association }.distinct() + if (custom.isEmpty()) emptyList() else listOf(MY_POOLS)
    val disciplines = Pools.CLASSES.filter { it.association == association }.map { it.discipline }.distinct()
    val categories = Pools.CLASSES.filter { it.association == association && it.discipline == discipline }.map { it.category }
    val chosen = Pools.find(association, discipline, category)
    val pool: DivePool = if (association == MY_POOLS) custom.firstOrNull { it.name == customName } ?: custom.first() else chosen?.pool ?: Pools.CLASSES[0].pool
    var rounds by remember(pool.name) { mutableStateOf(pool.rounds.toFloat()) }

    // Picking a new association or discipline falls back to the first choice that exists under it.
    fun pick(a: String = association, d: String = discipline, c: String = category) {
        association = a
        val ds = Pools.CLASSES.filter { it.association == a }.map { it.discipline }.distinct()
        discipline = if (d in ds) d else ds.firstOrNull() ?: d
        val cs = Pools.CLASSES.filter { it.association == a && it.discipline == discipline }.map { it.category }
        category = if (c in cs) c else cs.firstOrNull() ?: c
        draw = emptyList()
    }

    Page("Dive builder", onBack) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Rules", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    associations.forEach { a -> FilterChip(association == a, { pick(a = a) }, { Text(a) }) }
                }
                if (association == MY_POOLS) {
                    Text("Pool", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        custom.forEach { p -> FilterChip(pool.name == p.name, { customName = p.name; draw = emptyList() }, { Text(p.name) }) }
                    }
                } else {
                    Text("Discipline", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        disciplines.forEach { d -> FilterChip(discipline == d, { pick(d = d) }, { Text(d) }) }
                    }
                    if (categories.any { it.isNotEmpty() }) {
                        Text("Class", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            categories.forEach { c -> FilterChip(category == c, { pick(c = c) }, { Text(c) }) }
                        }
                    }
                }
                val blocks = pool.items.count { it.isBlock }
                val randoms = pool.items.size - blocks
                Text(
                    buildString {
                        append(if (blocks > 0) "$blocks blocks and $randoms randoms" else "$randoms formations")
                        append(", ${pool.jumpers} jumpers. ")
                        append(if (pool.minPoints <= 1) "One formation a round. " else "Each round is drawn until it has ${pool.minPoints} or ${pool.minPoints + 1} points. ")
                        chosen?.takeIf { association != MY_POOLS }?.note?.takeIf { it.isNotEmpty() }?.let { append(it) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (association != MY_POOLS) Text(
                    "Names and class rules follow the USPA competition manual (November 2026). Formations that have no picture yet " +
                        "start as a round for you to arrange. Check the draw against your event's current rules.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Rounds: ${rounds.roundToInt()}")
                Slider(rounds, { rounds = it; draw = emptyList() }, valueRange = 1f..10f, steps = 8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(tieBreak, { tieBreak = it; draw = emptyList() }); Text("  Also draw a tie-breaker round")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { draw = Pools.draw(pool, rounds.roundToInt(), tieBreak = tieBreak) }) { Text(if (draw.isEmpty()) "Draw" else "Draw again") }
                    if (draw.isNotEmpty()) OutlinedButton(onClick = {
                        draw.forEachIndexed { i, r ->
                            val label = if (tieBreak && i == draw.size - 1) "Tie-breaker" else "Round ${i + 1}"
                            store.create(Pools.build(pool, r, "$label: ${Pools.describe(r)}"))
                        }
                        onDone()
                    }) { Text("Create ${draw.size} jump(s)") }
                }
            }
            item {
                val drawn = pool.items.count { it.pictures.isNotEmpty() }
                TextButton(onClick = { showPool = !showPool }) {
                    Text(if (showPool) "Hide the formations in this pool" else "Show the formations in this pool ($drawn of ${pool.items.size} have pictures)")
                }
                if (showPool) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Formations with pictures first, then the ones that only have a name so far.
                    pool.items.sortedBy { it.pictures.isEmpty() }.forEach { item ->
                        Card {
                            Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (item.pictures.isNotEmpty()) {
                                    val jump = remember(pool.name, item.code) { Pools.build(pool, listOf(item), item.name) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        jump.points.forEach { pt ->
                                            Canvas(Modifier.size(132.dp).background(Color.White)) {
                                                drawFormation(jump, pt, fitView(jump, listOf(pt), size.width, size.height), measurer)
                                            }
                                        }
                                    }
                                }
                                Text("${item.code}  ${item.name}" + if (item.isBlock && item.second != item.name) " / ${item.second}" else "", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            items(draw.size) { i ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        val label = if (tieBreak && i == draw.size - 1) "Tie-breaker" else "Round ${i + 1}"
                        Text("$label: ${Pools.describe(draw[i])}", style = MaterialTheme.typography.titleSmall)
                        Text(draw[i].joinToString(", ") { if (it.isBlock && it.second != it.name) "${it.name} to ${it.second}" else it.name }, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/**
 * Full-screen walkthrough for briefing. Tap the right or left half, or use a Bluetooth clicker,
 * keyboard arrows or the volume keys, to step through the points with the moves animated.
 */
@Composable
fun PresentScreen(state: EditorState, backdrop: Boolean, onBack: () -> Unit) {
    val jump = state.jump
    var target by remember { mutableIntStateOf(state.pointIndex) }
    val pos = remember { Animatable(state.pointIndex.toFloat()) }
    val focus = remember { FocusRequester() }
    val measurer = rememberTextMeasurer()
    val last = jump.points.size - 1
    fun step(d: Int) { target = (target + d).coerceIn(0, last) }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(target) {
        pos.animateTo(target.toFloat(), tween(if (jump.slots.size > 20) 3000 else 1400))
        state.pointIndex = target
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                val next = setOf(Key.DirectionRight, Key.DirectionDown, Key.PageDown, Key.VolumeDown, Key.Spacebar, Key.Enter, Key.MediaNext)
                val prev = setOf(Key.DirectionLeft, Key.DirectionUp, Key.PageUp, Key.VolumeUp, Key.MediaPrevious)
                when {
                    e.key !in next && e.key !in prev -> false
                    e.type != KeyEventType.KeyDown -> true
                    else -> { step(if (e.key in next) 1 else -1); true }
                }
            }
            .pointerInput(Unit) { detectTapGestures { o -> step(if (o.x > size.width / 2) 1 else -1) } }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val i = pos.value.toInt().coerceIn(0, maxOf(0, last - 1))
            val pt = if (last == 0) jump.points[0] else Ops.interpolate(jump.points[i], jump.points[i + 1], (pos.value - i).toDouble())
            val view = fitView(jump, jump.points, size.width, size.height)
            if (backdrop) drawBackdrop(view, dark = true)
            drawFormation(jump, pt, view, measurer, ink = Color.White, names = true)
        }
        Text(
            "${target + 1}/${jump.points.size}  ${jump.points[target].name}",
            Modifier.align(Alignment.TopCenter).padding(12.dp), color = Color.White, style = MaterialTheme.typography.headlineSmall,
        )
        Text("Close", Modifier.align(Alignment.TopEnd).clickable(onClick = onBack).padding(16.dp), color = Color.White)
    }
}
