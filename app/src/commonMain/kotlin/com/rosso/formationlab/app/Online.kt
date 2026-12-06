package com.rosso.formationlab.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosso.formationlab.engine.CollectionDetail
import com.rosso.formationlab.engine.CollectionSummary
import com.rosso.formationlab.engine.ErrorBody
import com.rosso.formationlab.engine.JumpDetail
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.JumpSummary
import com.rosso.formationlab.engine.Me
import com.rosso.formationlab.engine.NameChange
import com.rosso.formationlab.engine.Ok
import com.rosso.formationlab.engine.SaveCollection
import com.rosso.formationlab.engine.SaveJump
import com.rosso.formationlab.engine.SessionReply
import com.rosso.formationlab.engine.SessionRequest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The optional online account: who is signed in, and the calls to the online service. Nothing here
 * runs unless the person signs in or browses published jumps, apart from one check at start-up for
 * a sign-in they already have.
 */
class Online(private val net: Net, private val storage: Storage) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var token: String? = if (net.bearer) storage.read(TOKEN) else null
    private var waiting by mutableIntStateOf(0)

    var me by mutableStateOf<Me?>(null); private set
    /** A message for the person about something that did not work; the screen shows it and clears it. */
    var problem by mutableStateOf<String?>(null)
    val busy: Boolean get() = waiting > 0

    private fun forget() {
        me = null
        token = null
        if (net.bearer) storage.delete(TOKEN)
    }

    private fun <T> send(method: String, path: String, body: String?, reply: KSerializer<T>, quiet: Boolean = false, done: (T) -> Unit) {
        waiting++
        net.call(method, path, body, token) { status, text ->
            waiting--
            val value = if (status in 200..299) runCatching { json.decodeFromString(reply, text) }.getOrNull() else null
            if (status == 401) forget()
            when {
                value != null -> done(value)
                quiet -> Unit
                status == 0 -> problem = "The online service could not be reached. Check your connection and try again."
                else -> problem = runCatching { json.decodeFromString(ErrorBody.serializer(), text).message }.getOrNull()
                    ?: "The online service answered with an error ($status)."
            }
        }
    }

    private fun <T> body(serializer: KSerializer<T>, value: T) = json.encodeToString(serializer, value)

    /** Picks up a sign-in from an earlier visit, quietly. */
    fun start() {
        if (!net.bearer || token != null) send("GET", "/me", null, Me.serializer(), quiet = true) { me = it }
    }

    fun signIn(credential: String) =
        send("POST", "/session", body(SessionRequest.serializer(), SessionRequest(credential, net.bearer)), SessionReply.serializer()) {
            if (net.bearer) { token = it.token; it.token?.let { t -> storage.write(TOKEN, t) } }
            me = it.me
        }

    fun signOut() = send("DELETE", "/session", null, Ok.serializer(), quiet = true) {}.also { forget() }
    fun rename(name: String) = send("PUT", "/me", body(NameChange.serializer(), NameChange(name)), Me.serializer()) { me = it }
    fun deleteAccount(done: () -> Unit) = send("DELETE", "/me", null, Ok.serializer()) { forget(); done() }

    private val jumps = ListSerializer(JumpSummary.serializer())
    private val collections = ListSerializer(CollectionSummary.serializer())

    /** Your own jumps and the ones shared with you. */
    fun myJumps(done: (List<JumpSummary>) -> Unit) = send("GET", "/jumps", null, jumps, done = done)
    /** Dive flows published for everyone, newest first. [quiet] says nothing if the service cannot be reached. */
    fun publicJumps(quiet: Boolean = false, done: (List<JumpSummary>) -> Unit) = send("GET", "/public/jumps?limit=50", null, jumps, quiet, done)
    fun jump(id: String, done: (JumpDetail) -> Unit) = send("GET", "/jumps/$id", null, JumpDetail.serializer(), done = done)
    fun deleteJump(id: String, done: () -> Unit) = send("DELETE", "/jumps/$id", null, Ok.serializer()) { done() }

    /** Saves a new online jump, or replaces the one with [id]. */
    fun saveJump(id: String?, save: SaveJump, done: (JumpDetail) -> Unit) =
        send(if (id == null) "POST" else "PUT", if (id == null) "/jumps" else "/jumps/$id", body(SaveJump.serializer(), save), JumpDetail.serializer(), done = done)

    fun myCollections(done: (List<CollectionSummary>) -> Unit) = send("GET", "/collections", null, collections, done = done)
    fun publicCollections(done: (List<CollectionSummary>) -> Unit) = send("GET", "/public/collections", null, collections, done = done)
    fun collection(id: String, done: (CollectionDetail) -> Unit) = send("GET", "/collections/$id", null, CollectionDetail.serializer(), done = done)
    fun deleteCollection(id: String, done: () -> Unit) = send("DELETE", "/collections/$id", null, Ok.serializer()) { done() }
    fun saveCollection(id: String?, save: SaveCollection, done: (CollectionDetail) -> Unit) =
        send(if (id == null) "POST" else "PUT", if (id == null) "/collections" else "/collections/$id", body(SaveCollection.serializer(), save), CollectionDetail.serializer(), done = done)

    // Which jump on this device is the working copy of which online jump of yours.

    fun onlineId(localId: String): String? = storage.read("online/$localId")
    fun link(localId: String, onlineId: String) = storage.write("online/$localId", onlineId)
    fun unlink(onlineId: String) = storage.keys("online/").filter { storage.read(it) == onlineId }.forEach { storage.delete(it) }

    /**
     * Puts an online jump on this device and returns its id here. One of your own jumps reuses the
     * copy already on the device, so opening it twice does not make two.
     */
    fun keep(store: Store, detail: JumpDetail): String {
        val known = store.list().map { it.id }.toSet()
        if (detail.summary.mine) {
            storage.keys("online/").firstOrNull { storage.read(it) == detail.summary.id && it.removePrefix("online/") in known }
                ?.let { return it.removePrefix("online/") }
        }
        val id = store.create(JumpFile.decode(detail.data))
        if (detail.summary.mine) link(id, detail.summary.id)
        return id
    }

    companion object {
        private const val TOKEN = "account/token"
        fun jumpLink(id: String) = Export.SITE + "#o=" + id
        fun collectionLink(id: String) = Export.SITE + "#c=" + id
        fun visibilityTitle(v: String) = when (v) { "public" -> "Public"; "unlisted" -> "Anyone with the link"; else -> "Private" }
        val VISIBILITIES = listOf("private", "unlisted", "public")
    }
}
