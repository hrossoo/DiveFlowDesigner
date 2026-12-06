package com.rosso.formationlab.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.BigWay
import com.rosso.formationlab.engine.Block
import com.rosso.formationlab.engine.Boarding
import com.rosso.formationlab.engine.Stance
import com.rosso.formationlab.engine.Flying
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.Point
import com.rosso.formationlab.engine.Pose
import com.rosso.formationlab.engine.Puzzler
import com.rosso.formationlab.engine.Vec

private enum class Screen { HOME, EDITOR, SLOTS, PLANES, PRESENT, BUILDER, ONLINE }

/**
 * The whole app, shared by Android and the website. [incoming] is the text of a jump file the
 * person opened from outside the app, if any. [link] is an online jump ("o=id") or collection
 * ("c=id") named in the page address.
 */
@Composable
fun App(incoming: String? = null, link: String? = null, onIncomingHandled: () -> Unit = {}) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF90CAF9), secondary = Color(0xFF80DEEA), tertiary = Color(0xFFFFCC80),
            background = Color(0xFF0E1620), surface = Color(0xFF0E1620),
            secondaryContainer = Color(0xFF1E3A5F), onSecondaryContainer = Color(0xFFD3E4FD),
            surfaceVariant = Color(0xFF1F2A38), surfaceContainer = Color(0xFF151E2A),
            surfaceContainerHigh = Color(0xFF18222F), surfaceContainerHighest = Color(0xFF1C2735),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF1565C0), secondary = Color(0xFF00838F), tertiary = Color(0xFFEF6C00),
            background = Color(0xFFF8FBFF), surface = Color(0xFFF8FBFF),
            secondaryContainer = Color(0xFFD3E4FD), onSecondaryContainer = Color(0xFF0B2A4A),
            surfaceVariant = Color(0xFFE3ECF7), surfaceContainer = Color(0xFFEEF3FA),
            surfaceContainerHigh = Color(0xFFE9F0F9), surfaceContainerHighest = Color(0xFFE6EEF8),
        )
    }
    MaterialTheme(colorScheme = scheme) { Root(incoming, link, onIncomingHandled) }
}

@Composable
private fun Root(incoming: String?, link: String?, onIncomingHandled: () -> Unit) {
    val storage = rememberStorage()
    val store = remember { Store(storage) }
    val net = rememberNet()
    val online = remember { Online(net, storage) }
    var collectionLink by remember { mutableStateOf<String?>(null) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    var editor by remember { mutableStateOf<EditorState?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var backdrop by remember { mutableStateOf(store.backdrop) }

    fun open(id: String) { editor = EditorState(store, id, store.load(id)); screen = Screen.EDITOR }
    fun import(text: String) {
        runCatching {
            val (id, notes) = store.import(text)
            open(id)
            if (notes.isNotEmpty()) note = "Opened, with these differences:\n" + notes.joinToString("\n") { "- $it" }
        }.onFailure { note = "That file is not a DiveFlowDesigner or Skydive Designer jump." }
    }

    val signIn = rememberGoogleSignIn { credential, problem ->
        credential?.let { online.signIn(it) }
        problem?.let { note = it }
    }
    LaunchedEffect(Unit) { online.start() }
    LaunchedEffect(incoming) { incoming?.let { import(it); onIncomingHandled() } }
    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        val id = l.drop(2)
        if (l.startsWith("o=")) online.jump(id) { d -> runCatching { open(online.keep(store, d)) }.onFailure { note = "That jump could not be opened." } }
        if (l.startsWith("c=")) { collectionLink = id; screen = Screen.ONLINE }
        onIncomingHandled()
    }
    note?.let { Notice(it) { note = null } }
    online.problem?.let { Notice(it) { online.problem = null } }

    val ed = editor
    BackHandler(screen != Screen.HOME) {
        screen = if (screen == Screen.SLOTS || screen == Screen.PRESENT || screen == Screen.PLANES) Screen.EDITOR else Screen.HOME
    }
    when {
        screen == Screen.EDITOR && ed != null -> EditorScreen(
            ed, store, online, signIn, backdrop, { backdrop = it; store.backdrop = it },
            { screen = Screen.HOME }, { screen = Screen.SLOTS }, { screen = Screen.PLANES }, { screen = Screen.PRESENT },
        )
        screen == Screen.SLOTS && ed != null -> SlotsScreen(ed, store, { screen = Screen.PLANES }) { screen = Screen.EDITOR }
        screen == Screen.PLANES && ed != null -> PlanesScreen(ed) {
            // With a plane on the jump, the dive starts in it: everyone seated, as the first frame.
            val boarded = Boarding.apply(ed.jump)
            if (boarded != ed.jump) { ed.apply(boarded); if (boarded.points[0].plane) ed.pointIndex = 0 }
            screen = Screen.EDITOR
        }
        screen == Screen.PRESENT && ed != null -> PresentScreen(ed, backdrop) { screen = Screen.EDITOR }
        screen == Screen.BUILDER -> BuilderScreen(store, { screen = Screen.HOME }, { screen = Screen.HOME })
        screen == Screen.ONLINE -> OnlineScreen(online, store, collectionLink, signIn, ::open) { collectionLink = null; screen = Screen.HOME }
        else -> HomeScreen(store, online, signIn, { screen = Screen.ONLINE }, ::open, ::import) { screen = Screen.BUILDER }
    }
}

private const val SOURCE_URL = "https://github.com/hrossoo/DiveFlowDesigner"
private const val SUPPORT_URL = "https://github.com/sponsors/hrossoo"

/** Ways to chip in, shown at the top of the front page. The same links are in .github/FUNDING.yml. */
private val DONATE = listOf(
    "Venmo" to "https://venmo.com/u/H-Rosso",
    "Ko-fi" to "https://ko-fi.com/hrosso",
    "GitHub Sponsors" to SUPPORT_URL,
)

private const val MAX_START = 120

/** The kinds of jump offered on the front page. [label] is used in the new jump's name. */
private enum class Start(val title: String, val flying: Flying, val bigWay: Boolean = false, val label: String = title.lowercase()) {
    FS("FS sequentials (belly)", Flying.BELLY, label = "FS sequentials"),
    HEAD_UP("Head-up sequentials", Flying.HEAD_UP),
    HEAD_DOWN("Head-down sequentials", Flying.HEAD_DOWN),
    MIXED("Mixed sequentials", Flying.MIXED),
    BIG_UP("Big-way head-up", Flying.HEAD_UP, bigWay = true),
    BIG_DOWN("Big-way head-down", Flying.HEAD_DOWN, bigWay = true),
    WINGSUIT(Flying.WINGSUIT.title, Flying.WINGSUIT),
    WINGSUIT_STACK("Wingsuit stack (vertical)", Flying.WINGSUIT),
    CANOPY(Flying.CANOPY.title, Flying.CANOPY),
    XRW(Flying.XRW.title, Flying.XRW),
}

/** A number with minus and plus buttons. */
@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { onChange(value - 1) }, enabled = value > range.first) { Text("-", style = MaterialTheme.typography.titleLarge) }
    Text("$value", Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    TextButton(onClick = { onChange(value + 1) }, enabled = value < range.last) { Text("+", style = MaterialTheme.typography.titleLarge) }
}

/** A short three-point dive used for the moving preview on the front page. */
private fun demoJump(): Jump {
    val (base, ids) = Ops.addBlock(Jump(name = "Preview"), Block.STAR, 8)
    fun point(layout: List<Pose>) = Grips.autoGrip(base, Point(poses = layout.mapIndexed { k, p -> p.copy(slotId = ids[k]) }))
    val twoStars = point(Ops.blockPoses(Block.STAR, 4, Vec(-1.9, 0.0)) + Ops.blockPoses(Block.STAR, 4, Vec(1.9, 0.0)))
    val donut = point(Ops.blockPoses(Block.DONUT, 8))
    return Puzzler.solve(base.copy(points = listOf(base.points[0], twoStars, donut)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeScreen(store: Store, online: Online, onSignIn: () -> Unit, onOnline: () -> Unit, onOpen: (String) -> Unit, onImport: (String) -> Unit, onBuilder: () -> Unit) {
    var entries by remember { mutableStateOf(store.list()) }
    var deleting by remember { mutableStateOf<Store.Entry?>(null) }
    var countText by remember { mutableStateOf("4") }
    val baseSize = (countText.toIntOrNull() ?: 4).coerceIn(1, MAX_START)
    var kind by remember { mutableStateOf(Start.FS) }
    var bigBase by remember { mutableStateOf(8) }
    var spines by remember { mutableStateOf(2) }
    var pods by remember { mutableStateOf(true) }
    var ribs by remember { mutableStateOf(4) }
    var ribLength by remember { mutableStateOf(4) }
    val pickFile = rememberFilePicker(onImport)
    val measurer = rememberTextMeasurer()
    val links = LocalUriHandler.current
    val dark = isSystemInDarkTheme()

    Scaffold { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Column(Modifier.padding(top = 16.dp)) {
                        Text("DiveFlowDesigner", style = MaterialTheme.typography.headlineLarge)
                        Text(
                            "Plan your next skydive: build the formation, sequence the points, load the plane and brief the team.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        // Free to use; these keep it going.
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            Text("Free and open source. Support it:", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium)
                            DONATE.forEach { (name, url) -> OutlinedButton(onClick = { links.openUri(url) }) { Text(name) } }
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        val demo = remember { demoJump() }
                        // Loops through the demo dive: hold each point, then fly to the next.
                        val beat by rememberInfiniteTransition().animateFloat(
                            0f, demo.points.size.toFloat(), infiniteRepeatable(tween(demo.points.size * 3200, easing = LinearEasing)),
                        )
                        Canvas(Modifier.fillMaxWidth().height(230.dp).clip(MaterialTheme.shapes.medium)) {
                            val view = fitView(demo, demo.points, size.width, size.height)
                            val i = beat.toInt().coerceIn(0, demo.points.size - 1)
                            val move = ((beat - i - 0.4f) / 0.6f).coerceIn(0f, 1f)
                            val eased = move * move * (3 - 2 * move)
                            drawBackdrop(view, dark)
                            drawFormation(
                                demo, Ops.interpolate(demo.points[i], demo.points[(i + 1) % demo.points.size], eased.toDouble()), view, measurer,
                                ink = if (dark) Color.White else Color.Black,
                            )
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Start a jump", style = MaterialTheme.typography.titleLarge)
                            Text("Sequentials: a dive with several points. Jumpers you add later fly the same way.", style = MaterialTheme.typography.bodyMedium)
                            @Composable fun kinds(list: List<Start>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.title) }) }
                            }
                            kinds(Start.entries.filter { !it.bigWay && !it.flying.horizontal })
                            Text("Big-ways: a round base with pods, spines running out from it, and ribs docked on the spines.", style = MaterialTheme.typography.bodyMedium)
                            kinds(Start.entries.filter { it.bigWay })
                            Text("Or fly it horizontally:", style = MaterialTheme.typography.bodyMedium)
                            kinds(Start.entries.filter { it.flying.horizontal })
                            HorizontalDivider()
                            if (kind.bigWay) {
                                Text("People in the base", style = MaterialTheme.typography.bodyMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(4, 6, 8, 10, 12).forEach { n -> FilterChip(bigBase == n, { bigBase = n }, { Text("$n") }) }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(pods, { pods = it })
                                    Text("Pods around the base: a first stinger between each two base flyers, then a second, a third and a pod closer", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                                Stepper("Spines (built in opposite pairs)", spines, 0..BigWay.MAX_SPINES) { spines = it }
                                Stepper("Ribs on each spine", ribs, 1..BigWay.MAX_RIBS) { ribs = it }
                                Stepper("Flyers on each rib", ribLength, 1..BigWay.MAX_RIB_LENGTH) { ribLength = it }
                                val inner = BigWay.count(bigBase, pods, 0, ribs, ribLength)
                                val total = BigWay.count(bigBase, pods, spines, ribs, ribLength)
                                Text(
                                    "$total flyers: an inner $inner" + (if (spines > 0) ", and $spines spine(s) of ${(total - inner) / spines} with ribs of ${BigWay.ribSizes(ribs, ribLength).joinToString(", ")}." else ".") +
                                        " A spine docks on the inner formation and runs straight out; its ribs all curve off to the same side.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (BigWay.plan(bigBase, pods, spines, ribs, ribLength, kind.flying.stance(0)).crowded) Text(
                                    "These ribs are too long to fit before the next spine. Use shorter ribs or fewer spines.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        countText, { t -> countText = t.filter { it.isDigit() }.take(3) }, Modifier.widthIn(max = 150.dp),
                                        label = { Text("Jumpers") }, singleLine = true, isError = countText.toIntOrNull() !in 1..MAX_START,
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(4, 6, 8, 10).forEach { n -> FilterChip(baseSize == n, { countText = "$n" }, { Text("$n-way") }) }
                                    }
                                }
                                Text(
                                    if (countText.toIntOrNull() in 1..MAX_START) "Type any number from 1 to $MAX_START. You can still add or remove jumpers later."
                                    else "Type how many jumpers are on the dive, from 1 to $MAX_START.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (kind == Start.WINGSUIT_STACK) Text(
                                    "A wall of rows one above the other. It opens seen from behind, where you drag flyers up, down and sideways; switch \"From behind\" off to see it from above.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (kind.flying.vertical) Text(
                                    "In the editor, \"Side view\" shows the dive from the side, where you can drag jumpers up or down to stack a formation at different levels.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                                Button(onClick = {
                                    val baseFlying = kind.flying
                                    if (kind.bigWay) {
                                        val n = BigWay.count(bigBase, pods, spines, ribs, ribLength)
                                        onOpen(store.create(BigWay.jump("$n-way ${kind.title.lowercase()}", baseFlying, bigBase, pods, spines, ribs, ribLength)))
                                        return@Button
                                    }
                                    val name = "$baseSize-way ${kind.label}"
                                    if (kind == Start.WINGSUIT_STACK) {
                                        onOpen(store.create(Ops.addPoses(Jump(name = name, flying = baseFlying), Ops.stackPoses(baseSize), Stance.WINGSUIT).first))
                                        return@Button
                                    }
                                    // A round for grip flying; a vee for a flock; a diamond or wedge for canopies; side by side for XRW.
                                    val opening = when (baseFlying) {
                                        Flying.WINGSUIT -> Block.VEE
                                        Flying.CANOPY -> if (baseSize == 4) Block.FLOCK_DIAMOND else Block.WEDGE
                                        Flying.XRW -> Block.ABREAST
                                        else -> Block.STAR
                                    }
                                    onOpen(store.create(Ops.addBlock(Jump(name = name, flying = baseFlying), opening, baseSize, Vec.ZERO, baseFlying).first))
                                }) { Text("Create jump") }
                                TextButton(onClick = onBuilder) { Text("Draw a dive from a pool") }
                                TextButton(onClick = pickFile) { Text("Open a jump file (.fplan or .jump)") }
                            }
                        }
                    }
                }
                item { AccountCard(online, onSignIn, onOnline) }
                item { PublishedCard(online, { s -> online.jump(s.id) { d -> runCatching { onOpen(online.keep(store, d)) } } }, onOnline) }
                if (entries.isNotEmpty()) item { Text("Your jumps on this device", style = MaterialTheme.typography.titleLarge) }
                items(entries, key = { it.id }) { e ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(e.id) }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Canvas(Modifier.size(64.dp).clip(MaterialTheme.shapes.small)) {
                                drawRect(Color.White)
                                drawFormation(e.jump, e.jump.points[0], fitView(e.jump, listOf(e.jump.points[0]), size.width, size.height), measurer)
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(e.jump.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${e.jump.slots.size} jumpers, ${e.jump.points.size} point(s)" + if (e.jump.load.isBlank()) "" else ", ${e.jump.load.trim()}", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { deleting = e }) { Text("Delete") }
                        }
                    }
                }
                item { Text("What you can do", style = MaterialTheme.typography.titleLarge) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "Build formations" to "Drag jumpers into place or drop in a ready-made star, donut, diamond, zipper or line. Hands turn green when a grip closes. Fly it belly, head-up, head-down or mixed, and draw vertical dives from the side too.",
                            "Build a big-way" to "Start from a round base with pods, and as many spines and ribs as you ask for, head-up or head-down: an 8-way base with pods and 8 spines of 4 ribs is a 200-way. Then adjust it by hand.",
                            "Fly it horizontally" to "Plan wingsuit flocks, canopy formations (CRW) and XRW with slot formations: vee, echelon, line abreast, stack, wedge and diamond.",
                            "Sequence the dive" to "Add points, play the moves between them, and let the puzzler re-slot people so everyone flies the shortest way. Say which way each jumper turns, and fly groups as one piece for block moves.",
                            "Load the plane" to "Pick the aircraft, compare door sizes side by side, and seat the load so the right people are by the door.",
                            "Brief and share" to "Present full screen with a clicker, export pictures and a PDF dive manual, and send the jump file to your team.",
                        ).forEach { (title, text) ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium)
                                    Text(text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.padding(bottom = 24.dp)) {
                        Text(
                            "A planning aid only: skydiving is dangerous, and this does not replace training, a briefing or your own judgement.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Free and open source (GPL-3.0). No ads. Your jumps stay on this device unless you sign in and choose to save one online.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { links.openUri(SOURCE_URL) }) { Text("Source code") }
                            TextButton(onClick = { links.openUri(SUPPORT_URL) }) { Text("Support the project") }
                            TextButton(onClick = { links.openUri(Export.SITE + "privacy.html") }) { Text("Privacy") }
                            TextButton(onClick = { links.openUri(Export.SITE + "terms.html") }) { Text("Terms of use") }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { e ->
        FormDialog("Delete \"${e.jump.name}\"?", "Delete", { deleting = null }, { store.delete(e.id); entries = store.list() }) {
            Text("This removes the jump from this device.")
        }
    }
}
