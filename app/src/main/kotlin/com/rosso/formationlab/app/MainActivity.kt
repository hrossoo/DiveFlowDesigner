package com.rosso.formationlab.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.Block
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.Ops

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) incoming = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        setContent {
            val scheme = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFF90CAF9), secondary = Color(0xFF80DEEA), tertiary = Color(0xFFFFCC80), background = Color(0xFF0E1620), surface = Color(0xFF0E1620))
            } else {
                lightColorScheme(primary = Color(0xFF1565C0), secondary = Color(0xFF00838F), tertiary = Color(0xFFEF6C00), background = Color(0xFFF8FBFF), surface = Color(0xFFF8FBFF))
            }
            MaterialTheme(colorScheme = scheme) {
                App(incoming) { incoming = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) incoming = intent.data
    }
}

private enum class Screen { HOME, EDITOR, SLOTS, PLANES, PRESENT, BUILDER }

@Composable
private fun App(incoming: Uri?, onIncomingHandled: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx.applicationContext) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    var editor by remember { mutableStateOf<EditorState?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val prefs = remember { ctx.getSharedPreferences("view", android.content.Context.MODE_PRIVATE) }
    var backdrop by remember { mutableStateOf(prefs.getBoolean("backdrop", true)) }
    fun setBackdrop(on: Boolean) { backdrop = on; prefs.edit().putBoolean("backdrop", on).apply() }

    fun open(id: String) { editor = EditorState(store, id, store.load(id)); screen = Screen.EDITOR }
    fun import(uri: Uri) = runCatching { open(store.import(uri)) }.onFailure { note = "That file is not a Formation Lab jump." }

    LaunchedEffect(incoming) { incoming?.let { import(it); onIncomingHandled() } }
    note?.let { Notice(it) { note = null } }

    val ed = editor
    BackHandler(screen != Screen.HOME) {
        screen = if (screen == Screen.SLOTS || screen == Screen.PRESENT || screen == Screen.PLANES) Screen.EDITOR else Screen.HOME
    }
    when {
        screen == Screen.EDITOR && ed != null -> EditorScreen(ed, store, backdrop, ::setBackdrop, { screen = Screen.HOME }, { screen = Screen.SLOTS }, { screen = Screen.PLANES }, { screen = Screen.PRESENT })
        screen == Screen.SLOTS && ed != null -> SlotsScreen(ed, { screen = Screen.PLANES }) { screen = Screen.EDITOR }
        screen == Screen.PLANES && ed != null -> PlanesScreen(ed) { screen = Screen.EDITOR }
        screen == Screen.PRESENT && ed != null -> PresentScreen(ed, backdrop) { screen = Screen.EDITOR }
        screen == Screen.BUILDER -> BuilderScreen(store, { screen = Screen.HOME }, { screen = Screen.HOME })
        else -> HomeScreen(store, ::open, { import(it) }, { screen = Screen.BUILDER })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(store: Store, onOpen: (String) -> Unit, onImport: (Uri) -> Unit, onBuilder: () -> Unit) {
    var entries by remember { mutableStateOf(store.list()) }
    var deleting by remember { mutableStateOf<Store.Entry?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImport(uri) }

    Scaffold(topBar = { TopAppBar(title = { Text("Formation Lab") }) }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onOpen(store.create(Ops.addBlock(Jump(name = "New jump"), Block.STAR, 4).first)) }) { Text("New jump") }
                    TextButton(onClick = onBuilder) { Text("Dive builder") }
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Open file") }
                }
            }
            if (entries.isEmpty()) item { Text("No jumps yet. Start a new jump, or draw one from a dive pool.", Modifier.padding(12.dp)) }
            items(entries, key = { it.id }) { e ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(e.id) }) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val thumb = remember(e.id, e.modified) { Export.bitmap(e.jump, e.jump.points[0], 160).asImageBitmap() }
                        Image(thumb, null, Modifier.size(64.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(e.jump.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${e.jump.slots.size} jumpers, ${e.jump.points.size} point(s)", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { deleting = e }) { Text("Delete") }
                    }
                }
            }
            item { Box(Modifier.size(24.dp)) }
        }
    }
    deleting?.let { e ->
        FormDialog("Delete \"${e.jump.name}\"?", "Delete", { deleting = null }, { store.delete(e.id); entries = store.list() }) {
            Text("This removes the jump from this device.")
        }
    }
}
