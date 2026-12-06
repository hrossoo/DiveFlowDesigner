package com.rosso.formationlab.server

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

/**
 * Settings come from the environment:
 *   DFD_GOOGLE_CLIENT_IDS  comma-separated Google OAuth client ids (required; web client first)
 *   DFD_DB                 path of the SQLite file (default ./diveflow.db)
 *   DFD_PORT, DFD_BIND     where to listen (default 127.0.0.1:8790; put a reverse proxy in front)
 *   DFD_INSECURE_COOKIES   set to 1 only for local testing over plain http
 *   DFD_STATIC_DIR         local testing only: also serve the built website from this folder
 */
fun main() {
    fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }
    val clientIds = env("DFD_GOOGLE_CLIENT_IDS")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    require(clientIds.isNotEmpty()) { "Set DFD_GOOGLE_CLIENT_IDS to the Google OAuth client id(s) for sign-in" }
    val db = Db(env("DFD_DB") ?: "diveflow.db")
    val config = Config(clientIds, secureCookies = env("DFD_INSECURE_COOKIES") != "1", staticDir = env("DFD_STATIC_DIR"))
    embeddedServer(Netty, port = env("DFD_PORT")?.toInt() ?: 8790, host = env("DFD_BIND") ?: "127.0.0.1") {
        api(db, GoogleTokenVerifier(clientIds.toSet()), config)
    }.start(wait = true)
}
