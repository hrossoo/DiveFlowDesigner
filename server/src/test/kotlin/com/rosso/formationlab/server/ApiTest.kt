package com.rosso.formationlab.server

import com.rosso.formationlab.engine.Block
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Ops
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** Test stand-in for Google: a credential "google:<sub>:<email>:<name>" is accepted, anything else refused. */
    private val fakeGoogle = TokenVerifier { cred ->
        cred.split(':').takeIf { it.size == 4 && it[0] == "google" }?.let { GoogleUser(it[1], it[2], it[3]) }
    }

    private fun run(test: suspend Ctx.() -> Unit) = testApplication {
        val db = Db(":memory:")
        application { api(db, fakeGoogle, Config(listOf("client-id.example"), secureCookies = true, behindProxy = false)) }
        Ctx(client).test()
        db.close()
    }

    private inner class Ctx(val http: HttpClient) {
        suspend fun signIn(sub: String, email: String, name: String): String {
            val r = http.post("/api/session") { contentType(ContentType.Application.Json); setBody(json.encodeToString(SessionRequest("google:$sub:$email:$name", bearer = true))) }
            assertEquals(HttpStatusCode.OK, r.status)
            return json.decodeFromString<SessionReply>(r.bodyAsText()).token!!
        }
        suspend fun get(path: String, token: String? = null) = http.get(path) { token?.let { header(HttpHeaders.Authorization, "Bearer $it") } }
        suspend fun delete(path: String, token: String) = http.delete(path) { header(HttpHeaders.Authorization, "Bearer $token") }
        suspend inline fun <reified T> send(put: Boolean, path: String, token: String?, body: T): HttpResponse {
            val build: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {
                token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                contentType(ContentType.Application.Json); setBody(json.encodeToString(body))
            }
            return if (put) http.put(path, build) else http.post(path, build)
        }
        suspend fun create(token: String, save: SaveJump): JumpDetail =
            send(false, "/api/jumps", token, save).also { assertEquals(HttpStatusCode.Created, it.status) }.let { json.decodeFromString(it.bodyAsText()) }
    }

    private fun jumpText(name: String = "Sunset 4-way", vararg people: String): String {
        var j = Ops.addBlock(Jump(name = name), Block.STAR, 4).first
        if (people.isNotEmpty()) {
            j = Manifest.setRoster(j, people.joinToString("\n"))
            j.roster.forEachIndexed { i, p -> j = Manifest.assignPerson(j, i + 1, p.id) }
        }
        return JumpFile.encode(j)
    }

    @Test
    fun signingInCreatesOneAccountPerGoogleUser() = run {
        assertEquals(HttpStatusCode.Unauthorized, get("/api/me").status)
        assertEquals(HttpStatusCode.Unauthorized, http.post("/api/session") { contentType(ContentType.Application.Json); setBody("""{"credential":"forged"}""") }.status)
        val a1 = signIn("sub-a", "Ana@Example.com", "Ana")
        val a2 = signIn("sub-a", "ana@example.com", "Ana B")
        val me1 = json.decodeFromString<Me>(get("/api/me", a1).bodyAsText())
        val me2 = json.decodeFromString<Me>(get("/api/me", a2).bodyAsText())
        assertEquals(me1.id, me2.id); assertEquals("ana@example.com", me1.email); assertEquals("Ana", me2.name) // first name sticks
        assertEquals("Ana the Great", json.decodeFromString<Me>(send(true, "/api/me", a1, NameChange(" Ana the Great ")).bodyAsText()).name)
        assertEquals(HttpStatusCode.OK, delete("/api/session", a1).status)
        assertEquals(HttpStatusCode.Unauthorized, get("/api/me", a1).status)
        assertEquals(HttpStatusCode.OK, get("/api/me", a2).status) // other sessions are untouched
        assertEquals("client-id.example", json.decodeFromString<PublicConfig>(get("/api/config").bodyAsText()).googleClientId)
    }

    @Test
    fun privateJumpsAreOnlyForTheOwnerAndPeopleTheyAreSharedWith() = run {
        val ana = signIn("a", "ana@example.com", "Ana"); val bo = signIn("b", "bo@example.com", "Bo"); val cy = signIn("c", "cy@example.com", "Cy")
        val jump = create(ana, SaveJump(jumpText(), sharedWith = listOf(" Bo@Example.com ")))
        val path = "/api/jumps/${jump.summary.id}"
        assertEquals("private", jump.summary.visibility); assertTrue(jump.summary.mine); assertEquals(listOf("bo@example.com"), jump.sharedWith)
        assertEquals(HttpStatusCode.OK, get(path, ana).status)
        val seenByBo = json.decodeFromString<JumpDetail>(get(path, bo).also { assertEquals(HttpStatusCode.OK, it.status) }.bodyAsText())
        assertFalse(seenByBo.summary.mine); assertTrue(seenByBo.sharedWith.isEmpty()) // Bo does not see who else it is shared with
        assertEquals(HttpStatusCode.NotFound, get(path, cy).status)
        assertEquals(HttpStatusCode.NotFound, get(path).status)
        // It shows up in Bo's list, not Cy's, and never in the public list.
        assertEquals(1, json.decodeFromString<List<JumpSummary>>(get("/api/jumps", bo).bodyAsText()).size)
        assertTrue(json.decodeFromString<List<JumpSummary>>(get("/api/jumps", cy).bodyAsText()).isEmpty())
        assertTrue(json.decodeFromString<List<JumpSummary>>(get("/api/public/jumps").bodyAsText()).isEmpty())
        // Only the owner can change or delete it; others are told it does not exist.
        assertEquals(HttpStatusCode.NotFound, send(true, path, bo, SaveJump(jumpText("Hijacked"))).status)
        assertEquals(HttpStatusCode.NotFound, delete(path, bo).status)
        assertEquals("Sunset 4-way", json.decodeFromString<JumpDetail>(get(path, ana).bodyAsText()).summary.title)
        assertEquals(HttpStatusCode.OK, delete(path, ana).status)
        assertEquals(HttpStatusCode.NotFound, get(path, ana).status)
    }

    @Test
    fun unlistedJumpsOpenByLinkAndPublicJumpsAreListed() = run {
        val ana = signIn("a", "ana@example.com", "Ana")
        val unlisted = create(ana, SaveJump(jumpText("Unlisted"), "unlisted"))
        val public = create(ana, SaveJump(jumpText("Public one"), "public"))
        assertEquals(HttpStatusCode.OK, get("/api/jumps/${unlisted.summary.id}").status) // no sign-in needed
        val listed = json.decodeFromString<List<JumpSummary>>(get("/api/public/jumps").bodyAsText())
        assertEquals(listOf("Public one"), listed.map { it.title }); assertEquals("Ana", listed[0].owner); assertEquals(4, listed[0].jumpers)
        // Making it private again takes it off the list.
        send(true, "/api/jumps/${public.summary.id}", ana, SaveJump(jumpText("Public one"), "private"))
        assertTrue(json.decodeFromString<List<JumpSummary>>(get("/api/public/jumps").bodyAsText()).isEmpty())
    }

    @Test
    fun namesOfPeopleAreRemovedUnlessTheOwnerAsksToKeepThem() = run {
        val ana = signIn("a", "ana@example.com", "Ana")
        val stripped = JumpFile.decode(create(ana, SaveJump(jumpText("Names", "Dana", "Eli"), "public")).data)
        assertTrue(stripped.roster.isEmpty()); assertTrue(stripped.slots.all { it.personId == null })
        val kept = JumpFile.decode(create(ana, SaveJump(jumpText("Names", "Dana", "Eli"), "private", includeNames = true)).data)
        assertEquals(listOf("Dana", "Eli"), kept.roster.map { it.name }); assertNotNull(kept.slots[0].personId)
    }

    @Test
    fun badUploadsAreRefused() = run {
        val ana = signIn("a", "ana@example.com", "Ana")
        suspend fun status(save: SaveJump) = send(false, "/api/jumps", ana, save).status
        assertEquals(HttpStatusCode.BadRequest, status(SaveJump("not a jump")))
        assertEquals(HttpStatusCode.BadRequest, status(SaveJump(jumpText(), "everyone")))
        assertEquals(HttpStatusCode.BadRequest, status(SaveJump(jumpText(), sharedWith = listOf("not-an-email"))))
        assertEquals(HttpStatusCode.PayloadTooLarge, status(SaveJump("x".repeat(700_000))))
        assertEquals(HttpStatusCode.Unauthorized, send(false, "/api/jumps", null, SaveJump(jumpText())).status)
        val huge = JumpFile.encode(Ops.addBlock(Ops.addBlock(Jump(), Block.STAR, 20).first.let { j -> (1..20).fold(j) { acc, _ -> Ops.addBlock(acc, Block.STAR, 20).first } }, Block.STAR, 20).first)
        assertEquals(HttpStatusCode.BadRequest, status(SaveJump(huge))) // 440 jumpers is over the limit
        assertTrue(json.decodeFromString<List<JumpSummary>>(get("/api/jumps", ana).bodyAsText()).isEmpty())
    }

    @Test
    fun collectionsHoldYourOwnJumpsAndShowOnlyWhatTheViewerMaySee() = run {
        val ana = signIn("a", "ana@example.com", "Ana"); val bo = signIn("b", "bo@example.com", "Bo")
        val open = create(ana, SaveJump(jumpText("Open"), "public")).summary.id
        val secret = create(ana, SaveJump(jumpText("Secret"), "private")).summary.id
        val bos = create(bo, SaveJump(jumpText("Bo's"), "public")).summary.id
        assertEquals(HttpStatusCode.BadRequest, send(false, "/api/collections", ana, SaveCollection("Mine", "public", listOf(open, bos))).status)
        val c = json.decodeFromString<CollectionDetail>(send(false, "/api/collections", ana, SaveCollection("Camp dives", "public", listOf(secret, open))).bodyAsText())
        assertEquals(listOf("Secret", "Open"), c.jumps.map { it.title }) // the owner sees both, in order
        val asBo = json.decodeFromString<CollectionDetail>(get("/api/collections/${c.summary.id}", bo).bodyAsText())
        assertEquals(listOf("Open"), asBo.jumps.map { it.title })
        assertEquals(listOf("Camp dives"), json.decodeFromString<List<CollectionSummary>>(get("/api/public/collections").bodyAsText()).map { it.title })
        assertEquals(HttpStatusCode.NotFound, send(true, "/api/collections/${c.summary.id}", bo, SaveCollection("Stolen")).status)
        // A private collection is hidden from everyone else.
        send(true, "/api/collections/${c.summary.id}", ana, SaveCollection("Camp dives", "private", listOf(open)))
        assertEquals(HttpStatusCode.NotFound, get("/api/collections/${c.summary.id}", bo).status)
        assertEquals(1, json.decodeFromString<List<CollectionSummary>>(get("/api/collections", ana).bodyAsText()).single().jumps)
    }

    @Test
    fun deletingAnAccountRemovesEverythingItOwned() = run {
        val ana = signIn("a", "ana@example.com", "Ana")
        val id = create(ana, SaveJump(jumpText("Gone soon"), "public")).summary.id
        send(false, "/api/collections", ana, SaveCollection("Gone too", "public", listOf(id)))
        assertEquals(HttpStatusCode.OK, delete("/api/me", ana).status)
        assertEquals(HttpStatusCode.Unauthorized, get("/api/me", ana).status)
        assertEquals(HttpStatusCode.NotFound, get("/api/jumps/$id").status)
        assertTrue(json.decodeFromString<List<JumpSummary>>(get("/api/public/jumps").bodyAsText()).isEmpty())
        assertTrue(json.decodeFromString<List<CollectionSummary>>(get("/api/public/collections").bodyAsText()).isEmpty())
    }

    @Test
    fun theWebsiteCookieIsLockedDownAndCannotBeUsedByAnotherSite() = run {
        val r = http.post("/api/session") { contentType(ContentType.Application.Json); setBody("""{"credential":"google:a:ana@example.com:Ana"}""") }
        assertNull(json.decodeFromString<SessionReply>(r.bodyAsText()).token) // the website never sees the token itself
        val setCookie = r.headers[HttpHeaders.SetCookie]!!
        assertTrue("HttpOnly" in setCookie && "Secure" in setCookie && "SameSite=Lax" in setCookie && "Path=/api" in setCookie, setCookie)
        val cookie = setCookie.substringBefore(';')
        assertEquals(HttpStatusCode.OK, http.get("/api/me") { header(HttpHeaders.Cookie, cookie) }.status)
        suspend fun save(extra: io.ktor.client.request.HttpRequestBuilder.() -> Unit) = http.post("/api/jumps") {
            header(HttpHeaders.Cookie, cookie); contentType(ContentType.Application.Json); setBody(json.encodeToString(SaveJump(jumpText()))); extra()
        }.status
        assertEquals(HttpStatusCode.Forbidden, save {})                       // a form posted from another site
        assertEquals(HttpStatusCode.Created, save { header("X-DFD", "1") })   // the app itself
    }
}
