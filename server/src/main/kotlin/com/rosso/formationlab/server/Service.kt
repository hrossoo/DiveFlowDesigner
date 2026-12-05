package com.rosso.formationlab.server

import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable

/** A problem to report to the person, with the HTTP status that goes with it. */
class ApiError(val status: HttpStatusCode, override val message: String) : RuntimeException(message)

fun notFound(what: String = "That"): Nothing = throw ApiError(HttpStatusCode.NotFound, "$what was not found")
fun badRequest(message: String): Nothing = throw ApiError(HttpStatusCode.BadRequest, message)

data class User(val id: String, val email: String, val name: String)

@Serializable data class Me(val id: String, val name: String, val email: String)
@Serializable data class SessionRequest(val credential: String, val bearer: Boolean = false)
@Serializable data class SessionReply(val me: Me, val token: String? = null)
@Serializable data class NameChange(val name: String)
@Serializable data class ErrorBody(val message: String)

/**
 * Saving a jump. [visibility] is "private" (you and the people in [sharedWith]), "unlisted"
 * (anyone with the link) or "public" (also listed for everyone). Names of the people on the jump
 * are removed unless [includeNames] is set.
 */
@Serializable
data class SaveJump(val data: String, val visibility: String = "private", val includeNames: Boolean = false, val sharedWith: List<String> = emptyList())

@Serializable
data class JumpSummary(val id: String, val title: String, val owner: String, val jumpers: Int, val points: Int, val visibility: String, val updated: Long, val mine: Boolean)

@Serializable
data class JumpDetail(val summary: JumpSummary, val data: String, val sharedWith: List<String> = emptyList())

@Serializable data class SaveCollection(val title: String, val visibility: String = "private", val jumpIds: List<String> = emptyList())
@Serializable data class CollectionSummary(val id: String, val title: String, val owner: String, val visibility: String, val jumps: Int, val updated: Long, val mine: Boolean)
@Serializable data class CollectionDetail(val summary: CollectionSummary, val jumps: List<JumpSummary>)

class Service(private val db: Db, private val now: () -> Long = { System.currentTimeMillis() }) {
    companion object {
        const val SESSION_MS = 30L * 24 * 3600 * 1000
        const val MAX_JUMP_BYTES = 400_000
        const val MAX_JUMPS_PER_USER = 500
        const val MAX_COLLECTIONS_PER_USER = 100
        const val MAX_SLOTS = 400
        const val MAX_POINTS = 80
        const val MAX_SHARES = 50
        val VISIBILITIES = setOf("private", "unlisted", "public")
    }

    // ---- accounts and sessions

    /** Finds or creates the account for a Google user and starts a session. Returns the session token. */
    fun signIn(g: GoogleUser): Pair<User, String> = db.transaction {
        val email = g.email.trim().lowercase()
        val existing = db.query("SELECT id, name FROM users WHERE google_sub = ?", g.sub) { it.getString(1) to it.getString(2) }.firstOrNull()
        val user = if (existing != null) {
            db.update("UPDATE users SET email = ? WHERE id = ?", email, existing.first)
            User(existing.first, email, existing.second)
        } else {
            val name = g.name.trim().take(60).ifBlank { "Skydiver" }
            User(Secrets.random(12), email, name).also { db.update("INSERT INTO users VALUES (?, ?, ?, ?, ?)", it.id, g.sub, email, name, now()) }
        }
        db.update("DELETE FROM sessions WHERE expires < ?", now())
        val token = Secrets.random(48)
        db.update("INSERT INTO sessions VALUES (?, ?, ?)", Secrets.hash(token), user.id, now() + SESSION_MS)
        user to token
    }

    fun userFor(token: String): User? = db.query(
        "SELECT u.id, u.email, u.name FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token_hash = ? AND s.expires > ?",
        Secrets.hash(token), now(),
    ) { User(it.getString(1), it.getString(2), it.getString(3)) }.firstOrNull()

    fun signOut(token: String) { db.update("DELETE FROM sessions WHERE token_hash = ?", Secrets.hash(token)) }

    fun rename(user: User, name: String): User {
        val clean = name.trim().take(60)
        if (clean.isBlank()) badRequest("A name cannot be empty")
        db.update("UPDATE users SET name = ? WHERE id = ?", clean, user.id)
        return user.copy(name = clean)
    }

    /** Removes the account and everything it owns (the database cascades to jumps, collections and sessions). */
    fun deleteAccount(user: User) { db.update("DELETE FROM users WHERE id = ?", user.id) }

    // ---- jumps

    private class Row(val id: String, val ownerId: String, val ownerName: String, val title: String, val data: String, val jumpers: Int, val points: Int, val visibility: String, val updated: Long)

    private val select = "SELECT j.id, j.owner_id, u.name, j.title, j.data, j.jumpers, j.points, j.visibility, j.updated FROM jumps j JOIN users u ON u.id = j.owner_id"
    private fun row(rs: java.sql.ResultSet) = Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getInt(7), rs.getString(8), rs.getLong(9))
    private fun Row.summary(viewer: User?) = JumpSummary(id, title, ownerName, jumpers, points, visibility, updated, viewer?.id == ownerId)

    private fun shares(jumpId: String): List<String> = db.query("SELECT email FROM jump_shares WHERE jump_id = ? ORDER BY email", jumpId) { it.getString(1) }

    private fun canRead(viewer: User?, r: Row): Boolean =
        r.visibility != "private" || viewer?.id == r.ownerId || (viewer != null && viewer.email in shares(r.id))

    /** Checks an uploaded jump and returns the clean copy that gets stored. */
    private fun clean(s: SaveJump): Pair<Jump, String> {
        if (s.visibility !in VISIBILITIES) badRequest("Visibility must be private, unlisted or public")
        if (s.data.length > MAX_JUMP_BYTES) throw ApiError(HttpStatusCode.PayloadTooLarge, "That jump is too large to store online")
        var jump = runCatching { JumpFile.decode(s.data) }.getOrElse { badRequest("That is not a DiveFlowDesigner jump") }
        if (jump.slots.size > MAX_SLOTS || jump.points.size > MAX_POINTS) badRequest("Online jumps are limited to $MAX_SLOTS jumpers and $MAX_POINTS points")
        if (!s.includeNames) jump = jump.copy(roster = emptyList(), slots = jump.slots.map { it.copy(personId = null) })
        jump = jump.copy(name = jump.name.trim().take(120).ifBlank { "Untitled" })
        return jump to JumpFile.encode(jump)
    }

    private fun cleanEmails(list: List<String>): List<String> {
        val emails = list.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        if (emails.size > MAX_SHARES) badRequest("A jump can be shared with at most $MAX_SHARES people")
        emails.firstOrNull { !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(it) || it.length > 254 }?.let { badRequest("\"$it\" is not an email address") }
        return emails
    }

    private fun setShares(jumpId: String, emails: List<String>) {
        db.update("DELETE FROM jump_shares WHERE jump_id = ?", jumpId)
        emails.forEach { db.update("INSERT INTO jump_shares VALUES (?, ?)", jumpId, it) }
    }

    fun createJump(user: User, s: SaveJump): JumpDetail = db.transaction {
        val count = db.query("SELECT COUNT(*) FROM jumps WHERE owner_id = ?", user.id) { it.getInt(1) }.first()
        if (count >= MAX_JUMPS_PER_USER) badRequest("You have reached the limit of $MAX_JUMPS_PER_USER online jumps")
        val (jump, data) = clean(s)
        val emails = cleanEmails(s.sharedWith)
        val id = Secrets.random(10)
        db.update("INSERT INTO jumps VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", id, user.id, jump.name, data, jump.slots.size, jump.points.size, s.visibility, now(), now())
        setShares(id, emails)
        getJump(user, id)
    }

    fun updateJump(user: User, id: String, s: SaveJump): JumpDetail = db.transaction {
        val r = db.query("$select WHERE j.id = ?", id, row = ::row).firstOrNull() ?: notFound("That jump")
        if (r.ownerId != user.id) notFound("That jump") // do not reveal that it exists
        val (jump, data) = clean(s)
        val emails = cleanEmails(s.sharedWith)
        db.update("UPDATE jumps SET title = ?, data = ?, jumpers = ?, points = ?, visibility = ?, updated = ? WHERE id = ?", jump.name, data, jump.slots.size, jump.points.size, s.visibility, now(), id)
        setShares(id, emails)
        getJump(user, id)
    }

    fun getJump(viewer: User?, id: String): JumpDetail {
        val r = db.query("$select WHERE j.id = ?", id, row = ::row).firstOrNull() ?: notFound("That jump")
        if (!canRead(viewer, r)) notFound("That jump")
        return JumpDetail(r.summary(viewer), r.data, if (viewer?.id == r.ownerId) shares(id) else emptyList())
    }

    fun deleteJump(user: User, id: String) {
        if (db.update("DELETE FROM jumps WHERE id = ? AND owner_id = ?", id, user.id) == 0) notFound("That jump")
    }

    /** Your own jumps and the ones shared with you by email, newest first. */
    fun myJumps(user: User): List<JumpSummary> = db.query(
        "$select WHERE j.owner_id = ? OR j.id IN (SELECT jump_id FROM jump_shares WHERE email = ?) ORDER BY j.updated DESC",
        user.id, user.email, row = ::row,
    ).map { it.summary(user) }

    /** Jumps listed for everyone, newest first. [before] pages back through older ones. */
    fun publicJumps(viewer: User?, before: Long?, limit: Int): List<JumpSummary> = db.query(
        "$select WHERE j.visibility = 'public' AND j.updated < ? ORDER BY j.updated DESC LIMIT ?",
        before ?: Long.MAX_VALUE, limit.coerceIn(1, 50), row = ::row,
    ).map { it.summary(viewer) }

    // ---- collections

    private fun collectionSummary(viewer: User?, id: String): Pair<CollectionSummary, String>? = db.query(
        "SELECT c.id, c.title, u.name, c.visibility, c.updated, c.owner_id, (SELECT COUNT(*) FROM collection_jumps WHERE collection_id = c.id) FROM collections c JOIN users u ON u.id = c.owner_id WHERE c.id = ?", id,
    ) { CollectionSummary(it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getInt(7), it.getLong(5), viewer?.id == it.getString(6)) to it.getString(6) }.firstOrNull()

    private fun cleanCollection(user: User, s: SaveCollection): Pair<String, List<String>> {
        if (s.visibility !in VISIBILITIES) badRequest("Visibility must be private, unlisted or public")
        val title = s.title.trim().take(120)
        if (title.isBlank()) badRequest("A collection needs a title")
        val ids = s.jumpIds.distinct()
        if (ids.size > MAX_JUMPS_PER_USER) badRequest("Too many jumps for one collection")
        // You can only collect your own jumps.
        ids.forEach { id -> if (db.query("SELECT 1 FROM jumps WHERE id = ? AND owner_id = ?", id, user.id) { 1 }.isEmpty()) badRequest("A collection can only hold your own jumps") }
        return title to ids
    }

    private fun setCollectionJumps(id: String, jumpIds: List<String>) {
        db.update("DELETE FROM collection_jumps WHERE collection_id = ?", id)
        jumpIds.forEachIndexed { i, j -> db.update("INSERT INTO collection_jumps VALUES (?, ?, ?)", id, j, i) }
    }

    fun createCollection(user: User, s: SaveCollection): CollectionDetail = db.transaction {
        val count = db.query("SELECT COUNT(*) FROM collections WHERE owner_id = ?", user.id) { it.getInt(1) }.first()
        if (count >= MAX_COLLECTIONS_PER_USER) badRequest("You have reached the limit of $MAX_COLLECTIONS_PER_USER collections")
        val (title, ids) = cleanCollection(user, s)
        val id = Secrets.random(10)
        db.update("INSERT INTO collections VALUES (?, ?, ?, ?, ?, ?)", id, user.id, title, s.visibility, now(), now())
        setCollectionJumps(id, ids)
        getCollection(user, id)
    }

    fun updateCollection(user: User, id: String, s: SaveCollection): CollectionDetail = db.transaction {
        val (_, owner) = collectionSummary(user, id) ?: notFound("That collection")
        if (owner != user.id) notFound("That collection")
        val (title, ids) = cleanCollection(user, s)
        db.update("UPDATE collections SET title = ?, visibility = ?, updated = ? WHERE id = ?", title, s.visibility, now(), id)
        setCollectionJumps(id, ids)
        getCollection(user, id)
    }

    /** A collection shows only the jumps the viewer is allowed to see. */
    fun getCollection(viewer: User?, id: String): CollectionDetail {
        val (summary, owner) = collectionSummary(viewer, id) ?: notFound("That collection")
        if (summary.visibility == "private" && viewer?.id != owner) notFound("That collection")
        val jumps = db.query("$select JOIN collection_jumps cj ON cj.jump_id = j.id WHERE cj.collection_id = ? ORDER BY cj.position", id, row = ::row)
            .filter { canRead(viewer, it) }.map { it.summary(viewer) }
        return CollectionDetail(summary, jumps)
    }

    fun deleteCollection(user: User, id: String) {
        if (db.update("DELETE FROM collections WHERE id = ? AND owner_id = ?", id, user.id) == 0) notFound("That collection")
    }

    private fun collectionIds(sql: String, vararg args: Any?) = db.query(sql, *args) { it.getString(1) }

    fun myCollections(user: User): List<CollectionSummary> =
        collectionIds("SELECT id FROM collections WHERE owner_id = ? ORDER BY updated DESC", user.id).mapNotNull { collectionSummary(user, it)?.first }

    fun publicCollections(viewer: User?): List<CollectionSummary> =
        collectionIds("SELECT id FROM collections WHERE visibility = 'public' ORDER BY updated DESC LIMIT 50").mapNotNull { collectionSummary(viewer, it)?.first }
}
