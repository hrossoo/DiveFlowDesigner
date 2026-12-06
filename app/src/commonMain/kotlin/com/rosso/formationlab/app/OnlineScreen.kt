package com.rosso.formationlab.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosso.formationlab.engine.CollectionDetail
import com.rosso.formationlab.engine.CollectionSummary
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.JumpSummary
import com.rosso.formationlab.engine.SaveCollection
import com.rosso.formationlab.engine.SaveJump

private enum class Tab(val title: String) { MINE("Yours"), PUBLIC("Published dive flows"), COLLECTIONS("Collections") }

/** The front-page card about the optional account. */
@Composable
fun AccountCard(online: Online, onSignIn: () -> Unit, onBrowse: () -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val me = online.me
        Text("Online", style = MaterialTheme.typography.titleLarge)
        Text(
            if (me == null) "Optional: sign in with Google to keep jumps in your account, publish them for everyone, or share them with your team. Without it, everything stays on this device."
            else "Signed in as ${me.name}.",
            style = MaterialTheme.typography.bodyMedium,
        )
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (me == null) Button(onClick = onSignIn) { Text("Sign in with Google") }
            TextButton(onClick = onBrowse) { Text(if (me == null) "Browse published dive flows" else "Your online jumps and published dive flows") }
        }
    }
}

/** The front-page list of the newest dive flows people have published. Says nothing if the service is out of reach. */
@Composable
fun PublishedCard(online: Online, onOpen: (JumpSummary) -> Unit, onBrowse: () -> Unit) {
    var list by remember { mutableStateOf<List<JumpSummary>>(emptyList()) }
    LaunchedEffect(Unit) { online.publicJumps(quiet = true) { list = it } }
    if (list.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Published dive flows", style = MaterialTheme.typography.titleLarge)
            Text("Dive flows other people have published for everyone. Opening one gives you your own copy to change.", style = MaterialTheme.typography.bodyMedium)
            list.take(5).forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${s.jumpers} jumpers, ${s.points} point(s), " + if (s.mine) "yours" else "by ${s.owner}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onOpen(s) }) { Text(if (s.mine) "Open" else "Open a copy") }
                }
            }
            TextButton(onClick = onBrowse) { Text(if (list.size > 5) "See all ${list.size} published dive flows" else "Browse published dive flows") }
        }
    }
}

@Composable
private fun VisibilityChips(value: String, onChange: (String) -> Unit) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Online.VISIBILITIES.forEach { v -> FilterChip(value == v, { onChange(v) }, { Text(Online.visibilityTitle(v)) }) }
    }
}

/**
 * Your online jumps, the published ones, and collections. [startCollection] opens straight into one
 * collection (from a link).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineScreen(online: Online, store: Store, startCollection: String?, onSignIn: () -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val sharing = rememberSharing()
    val me = online.me
    var tab by remember { mutableStateOf(if (startCollection != null) Tab.COLLECTIONS else if (me != null) Tab.MINE else Tab.PUBLIC) }
    var mine by remember { mutableStateOf<List<JumpSummary>?>(null) }
    var published by remember { mutableStateOf<List<JumpSummary>?>(null) }
    var myCollections by remember { mutableStateOf<List<CollectionSummary>>(emptyList()) }
    var publicCollections by remember { mutableStateOf<List<CollectionSummary>?>(null) }
    var collection by remember { mutableStateOf<CollectionDetail?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<JumpSummary?>(null) }
    var adding by remember { mutableStateOf<JumpSummary?>(null) }
    var newCollection by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var closingAccount by remember { mutableStateOf(false) }
    var deletingCollection by remember { mutableStateOf(false) }

    fun reload() {
        if (online.me != null) { online.myJumps { mine = it }; online.myCollections { myCollections = it } } else { mine = null; myCollections = emptyList() }
        online.publicJumps(done = { published = it })
        online.publicCollections { publicCollections = it }
    }
    LaunchedEffect(me?.id) { reload(); if (me == null && tab == Tab.MINE) tab = Tab.PUBLIC }
    LaunchedEffect(startCollection) { startCollection?.let { id -> online.collection(id) { collection = it } } }

    fun open(s: JumpSummary) = online.jump(s.id) { d ->
        runCatching { onOpen(online.keep(store, d)) }.onFailure { note = "That jump could not be opened." }
    }
    fun share(url: String) { sharing.link(url).let { if (it.isNotEmpty()) note = "Link copied." } }
    fun saveCollection(c: CollectionDetail, jumpIds: List<String>) =
        online.saveCollection(c.summary.id, SaveCollection(c.summary.title, c.summary.visibility, jumpIds)) { collection = it; reload() }

    @Composable
    fun JumpRow(s: JumpSummary, inCollection: CollectionDetail? = null) = Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${s.jumpers} jumpers, ${s.points} point(s), " + (if (s.mine) "yours" else "by ${s.owner}") + ", " + Online.visibilityTitle(s.visibility).lowercase() +
                    if (!s.mine && s.visibility == "private") " (shared with you)" else "",
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { open(s) }) { Text(if (s.mine) "Open" else "Open a copy") }
                TextButton(onClick = { share(Online.jumpLink(s.id)) }) { Text("Share link") }
                if (s.mine && inCollection == null && myCollections.isNotEmpty()) TextButton(onClick = { adding = s }) { Text("Add to collection") }
                if (s.mine && inCollection == null) TextButton(onClick = { deleting = s }) { Text("Delete") }
                if (inCollection != null && inCollection.summary.mine) {
                    TextButton(onClick = { saveCollection(inCollection, inCollection.jumps.map { it.id } - s.id) }) { Text("Remove from collection") }
                }
            }
        }
    }

    val shownCollection = collection
    Page(shownCollection?.summary?.title ?: "Online", { if (shownCollection != null) collection = null else onBack() }) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (shownCollection != null) {
                item {
                    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                        val c = shownCollection.summary
                        Text((if (c.mine) "Your collection" else "Collection by ${c.owner}") + ", " + Online.visibilityTitle(c.visibility).lowercase(), style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (c.visibility != "private") TextButton(onClick = { share(Online.collectionLink(c.id)) }) { Text("Share link") }
                            if (c.mine) TextButton(onClick = { deletingCollection = true }) { Text("Delete collection") }
                        }
                        if (shownCollection.jumps.isEmpty()) {
                            Text(if (c.mine) "Nothing in it yet. Add jumps from the \"Yours\" list." else "Nothing in it that you can see.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(shownCollection.jumps, key = { it.id }) { s -> Column(Modifier.widthIn(max = 760.dp)) { JumpRow(s, shownCollection) } }
                return@LazyColumn
            }
            item {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (me == null) {
                        Text("Sign in to keep your own jumps online. Published jumps can be browsed without an account.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = onSignIn) { Text("Sign in with Google") }
                    } else {
                        Text("Signed in as ${me.name} (${me.email}). Other people see the name, never the email address.", style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { renaming = true }) { Text("Change name") }
                            TextButton(onClick = { online.signOut() }) { Text("Sign out") }
                            TextButton(onClick = { closingAccount = true }) { Text("Delete account") }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tab.entries.filter { it != Tab.MINE || me != null }.forEach { t -> FilterChip(tab == t, { tab = t }, { Text(t.title) }) }
                    }
                    if (online.busy) Text("Loading from the online service...", style = MaterialTheme.typography.bodySmall)
                }
            }
            when (tab) {
                Tab.MINE -> {
                    val list = mine.orEmpty()
                    if (mine != null && list.isEmpty()) item { Text("No online jumps yet. Open a jump and choose \"Save online or publish\" in its menu.") }
                    items(list, key = { it.id }) { s -> Column(Modifier.widthIn(max = 760.dp)) { JumpRow(s) } }
                }
                Tab.PUBLIC -> {
                    val list = published.orEmpty()
                    if (published != null && list.isEmpty()) item { Text("Nobody has published a dive flow yet. Open one of your jumps and choose \"Publish for everyone\" in its menu.") }
                    items(list, key = { it.id }) { s -> Column(Modifier.widthIn(max = 760.dp)) { JumpRow(s) } }
                }
                Tab.COLLECTIONS -> {
                    val list = (myCollections + publicCollections.orEmpty()).distinctBy { it.id }
                    if (me != null) item { Button(onClick = { newCollection = true }) { Text("New collection") } }
                    if (publicCollections != null && list.isEmpty()) item { Text("No collections yet. A collection is a named set of jumps, such as a camp's dive plan.") }
                    items(list, key = { it.id }) { c ->
                        Card(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${c.jumps} jump(s), " + (if (c.mine) "yours" else "by ${c.owner}") + ", " + Online.visibilityTitle(c.visibility).lowercase(), style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { online.collection(c.id) { collection = it } }) { Text("Open") }
                            }
                        }
                    }
                }
            }
        }
    }

    note?.let { Notice(it) { note = null } }
    deleting?.let { s ->
        FormDialog("Delete \"${s.title}\" online?", "Delete", { deleting = null }, { online.deleteJump(s.id) { online.unlink(s.id); reload() } }) {
            Text("This removes the online copy for everyone it was shared with. A copy on this device stays.")
        }
    }
    adding?.let { s ->
        PickDialog("Add \"${s.title}\" to", { adding = null }) { close ->
            myCollections.forEach { c ->
                TextButton(onClick = {
                    close()
                    online.collection(c.id) { d -> online.saveCollection(c.id, SaveCollection(c.title, c.visibility, (d.jumps.map { it.id } + s.id).distinct())) { reload(); note = "Added to \"${c.title}\"." } }
                }) { Text(c.title) }
            }
        }
    }
    if (newCollection) {
        var title by remember { mutableStateOf("") }
        var visibility by remember { mutableStateOf("private") }
        FormDialog("New collection", "Create", { newCollection = false }, { online.saveCollection(null, SaveCollection(title.trim(), visibility)) { reload() } }) {
            OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Name") })
            VisibilityChips(visibility) { visibility = it }
            Text("People only see the jumps in a collection that they are allowed to see anyway.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (renaming && me != null) TextDialog("Name shown to others", me.name, { renaming = false }) { online.rename(it) }
    if (closingAccount) {
        FormDialog("Delete your account?", "Delete everything", { closingAccount = false }, { online.deleteAccount { note = "Your account and everything in it was deleted." } }) {
            Text("This deletes your account and every jump and collection you saved online, for good. Jumps on this device stay.")
        }
    }
    if (deletingCollection && shownCollection != null) {
        FormDialog("Delete \"${shownCollection.summary.title}\"?", "Delete", { deletingCollection = false }, { online.deleteCollection(shownCollection.summary.id) { collection = null; reload() } }) {
            Text("The jumps in it are not deleted.")
        }
    }
}

/** Saves the jump being edited to the person's account and sets who can see it. */
@Composable
fun PublishDialog(online: Online, state: EditorState, startPublic: Boolean, onSignIn: () -> Unit, onClose: () -> Unit) {
    val sharing = rememberSharing()
    val me = online.me
    var onlineId by remember { mutableStateOf(online.onlineId(state.id)) }
    var visibility by remember { mutableStateOf(if (startPublic) "public" else "private") }
    var emails by remember { mutableStateOf("") }
    var names by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }

    // An online copy already exists: start from its settings. If it was deleted, start over.
    LaunchedEffect(me?.id) {
        val id = onlineId ?: return@LaunchedEffect
        if (me == null) return@LaunchedEffect
        online.jump(id) { d -> if (d.summary.mine) { if (!startPublic) visibility = d.summary.visibility; emails = d.sharedWith.joinToString(", ") } }
    }

    fun save(asNew: Boolean) {
        val list = if (visibility == "private") emails.split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
        online.saveJump(if (asNew) null else onlineId, SaveJump(JumpFile.encode(state.jump), visibility, names, list)) {
            online.link(state.id, it.summary.id); onlineId = it.summary.id; saved = it.summary.id; copied = false
        }
    }

    val done = saved
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (done != null) (if (visibility == "public") "Published" else "Saved online") else if (visibility == "public") "Publish for everyone" else if (onlineId != null) "Update the online copy" else "Save to my account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    me == null -> Text("Saving online needs an account. Sign in with Google; the service stores your name and email address and the jumps you save. Nothing is saved online until you say so.")
                    done != null -> {
                        Text(when (visibility) {
                            "public" -> "Published. It is listed for everyone, and anyone can open it with this link:"
                            "unlisted" -> "Saved. Anyone who has this link can open it:"
                            else -> "Saved to your account. Only you and the people you shared it with can open this link, after signing in:"
                        })
                        Text(Online.jumpLink(done), style = MaterialTheme.typography.bodySmall)
                        if (copied) Text("Link copied.", style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        Text("Who can see it", style = MaterialTheme.typography.titleSmall)
                        VisibilityChips(visibility) { visibility = it }
                        if (visibility == "private") {
                            OutlinedTextField(emails, { emails = it }, label = { Text("Share with (email addresses)") }, modifier = Modifier.fillMaxWidth())
                            Text("Separate addresses with commas. Each person sees it under \"Yours\" after signing in with that Google address. Leave empty to keep it to yourself.", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(names, { names = it })
                            Text("Keep the jumpers' names in the online copy", Modifier.padding(start = 8.dp))
                        }
                        Text(
                            if (names) "Make sure the people named are happy to be listed" + (if (visibility == "private") "." else ", especially as this copy is not private.")
                            else "Names are left out: the online copy shows slots and colours only.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (visibility == "public") Text(
                            "Public means anyone can find it under \"Published dive flows\", open it and keep their own copy, with your display name shown. It stays on the server until you delete it.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (online.busy) Text("Saving your jump online...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            when {
                me == null -> TextButton(onClick = onSignIn) { Text("Sign in with Google") }
                done != null -> TextButton(onClick = { copied = sharing.link(Online.jumpLink(done)).isNotEmpty() }) { Text("Share link") }
                else -> Row {
                    if (onlineId != null) TextButton(onClick = { save(asNew = true) }, enabled = !online.busy) { Text("Save as new") }
                    TextButton(onClick = { save(asNew = false) }, enabled = !online.busy) { Text(if (visibility == "public") "Publish" else if (onlineId != null) "Update" else "Save online") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(if (done != null) "Done" else "Cancel") } },
    )
}
