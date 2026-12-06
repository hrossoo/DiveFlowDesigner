package com.rosso.formationlab.server

import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.contentLength
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import com.rosso.formationlab.engine.*
import io.ktor.server.http.content.staticFiles
import java.io.File
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

/**
 * Settings for the service. [googleClientIds] are the OAuth client ids whose sign-in tokens are
 * accepted (the first one is handed to the website for its sign-in button). [secureCookies] must
 * stay on in production; it is only switched off for local testing over plain http. [staticDir],
 * also for local testing only, serves the built website from the same address as the API.
 */
class Config(val googleClientIds: List<String>, val secureCookies: Boolean = true, val behindProxy: Boolean = true, val staticDir: String? = null)

private const val COOKIE = "dfd_session"
private const val MAX_BODY = 600_000L

/** Reads a JSON body, refusing anything without a length or over the size limit. */
private suspend inline fun <reified T : Any> body(call: ApplicationCall): T {
    val length = call.request.contentLength() ?: throw ApiError(HttpStatusCode.LengthRequired, "The request has no length")
    if (length > MAX_BODY) throw ApiError(HttpStatusCode.PayloadTooLarge, "That is too large")
    return call.receive<T>()
}

fun Application.api(db: Db, verifier: TokenVerifier, config: Config) {
    val service = Service(db)

    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
    if (config.behindProxy) install(XForwardedHeaders)
    install(StatusPages) {
        exception<ApiError> { call, e -> call.respond(e.status, ErrorBody(e.message)) }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorBody("That request could not be read")) }
        exception<Throwable> { call, e ->
            call.application.environment.log.error("Unhandled error", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorBody("Something went wrong on our side"))
        }
    }
    install(RateLimit) {
        global {
            rateLimiter(limit = 300, refillPeriod = 60.seconds)
            requestKey { it.request.origin.remoteHost }
        }
        register(RateLimitName("signin")) {
            rateLimiter(limit = 20, refillPeriod = 60.seconds)
            requestKey { it.request.origin.remoteHost }
        }
    }

    /** The session token: a bearer header (the Android app) or the cookie (the website). */
    fun token(call: ApplicationCall): Pair<String, Boolean>? {
        call.request.header(HttpHeaders.Authorization)?.removePrefix("Bearer ")?.takeIf { it.isNotBlank() }?.let { return it to false }
        return call.request.cookies[COOKIE]?.let { it to true }
    }

    fun viewer(call: ApplicationCall): User? = token(call)?.let { service.userFor(it.first) }

    /**
     * The signed-in person, or a 401. A request that changes something and is signed in by cookie
     * must also carry the X-DFD header, which another website cannot add: that stops a hostile page
     * from acting as you.
     */
    fun user(call: ApplicationCall): User {
        val (tok, viaCookie) = token(call) ?: throw ApiError(HttpStatusCode.Unauthorized, "Sign in first")
        val user = service.userFor(tok) ?: throw ApiError(HttpStatusCode.Unauthorized, "Sign in again")
        if (viaCookie && call.request.httpMethod != HttpMethod.Get && call.request.header("X-DFD") == null) {
            throw ApiError(HttpStatusCode.Forbidden, "That request was not sent by the app")
        }
        return user
    }

    fun me(u: User) = Me(u.id, u.name, u.email)
    fun id(call: ApplicationCall) = call.parameters["id"]?.takeIf { it.length in 1..32 } ?: notFound()

    routing {
        config.staticDir?.let { staticFiles("/", File(it)) }
        route("/api") {
            get("/health") { call.respond(Ok()) }
            get("/config") { call.respond(PublicConfig(config.googleClientIds.firstOrNull())) }

            rateLimit(RateLimitName("signin")) {
                post("/session") {
                    val req = body<SessionRequest>(call)
                    val google = verifier.verify(req.credential) ?: throw ApiError(HttpStatusCode.Unauthorized, "Google sign-in could not be confirmed")
                    val (user, tok) = service.signIn(google)
                    if (req.bearer) call.respond(SessionReply(me(user), tok)) else {
                        call.response.cookies.append(
                            Cookie(COOKIE, tok, maxAge = (Service.SESSION_MS / 1000).toInt(), path = "/api", secure = config.secureCookies, httpOnly = true, extensions = mapOf("SameSite" to "Lax"))
                        )
                        call.respond(SessionReply(me(user)))
                    }
                }
            }
            delete("/session") {
                token(call)?.let { service.signOut(it.first) }
                call.response.cookies.append(Cookie(COOKIE, "", maxAge = 0, path = "/api", secure = config.secureCookies, httpOnly = true))
                call.respond(Ok())
            }

            get("/me") { call.respond(me(user(call))) }
            put("/me") { call.respond(me(service.rename(user(call), body<NameChange>(call).name))) }
            delete("/me") { service.deleteAccount(user(call)); call.respond(Ok()) }

            get("/jumps") { call.respond(service.myJumps(user(call))) }
            post("/jumps") { call.respond(HttpStatusCode.Created, service.createJump(user(call), body(call))) }
            get("/jumps/{id}") { call.respond(service.getJump(viewer(call), id(call))) }
            put("/jumps/{id}") { call.respond(service.updateJump(user(call), id(call), body(call))) }
            delete("/jumps/{id}") { service.deleteJump(user(call), id(call)); call.respond(Ok()) }

            get("/collections") { call.respond(service.myCollections(user(call))) }
            post("/collections") { call.respond(HttpStatusCode.Created, service.createCollection(user(call), body(call))) }
            get("/collections/{id}") { call.respond(service.getCollection(viewer(call), id(call))) }
            put("/collections/{id}") { call.respond(service.updateCollection(user(call), id(call), body(call))) }
            delete("/collections/{id}") { service.deleteCollection(user(call), id(call)); call.respond(Ok()) }

            get("/public/jumps") {
                val before = call.request.queryParameters["before"]?.toLongOrNull()
                val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 24
                call.respond(service.publicJumps(viewer(call), before, limit))
            }
            get("/public/collections") { call.respond(service.publicCollections(viewer(call))) }
        }
    }
}
