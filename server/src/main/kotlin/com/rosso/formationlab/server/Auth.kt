package com.rosso.formationlab.server

import com.auth0.jwk.JwkProviderBuilder
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit

/** Who Google says is signing in. */
data class GoogleUser(val sub: String, val email: String, val name: String)

/** Checks a Google sign-in token. Returns null for anything that is not a valid token for this app. */
fun interface TokenVerifier {
    fun verify(idToken: String): GoogleUser?
}

/**
 * Verifies Google ID tokens locally: signature against Google's published keys (cached), issuer,
 * expiry, that the token was issued for one of our client ids, and that the email is verified.
 */
class GoogleTokenVerifier(private val clientIds: Set<String>) : TokenVerifier {
    private val keys = JwkProviderBuilder(URI("https://www.googleapis.com/oauth2/v3/certs").toURL())
        .cached(10, 6, TimeUnit.HOURS).rateLimited(10, 1, TimeUnit.MINUTES).build()

    override fun verify(idToken: String): GoogleUser? = runCatching {
        val unverified = JWT.decode(idToken)
        val key = keys.get(unverified.keyId).publicKey as RSAPublicKey
        val jwt = JWT.require(Algorithm.RSA256(key, null)).acceptLeeway(30).build().verify(idToken)
        require(jwt.issuer == "https://accounts.google.com" || jwt.issuer == "accounts.google.com")
        require(jwt.audience.any { it in clientIds })
        require(jwt.getClaim("email_verified").asBoolean() == true)
        val email = jwt.getClaim("email").asString()
        GoogleUser(jwt.subject, email, jwt.getClaim("name").asString() ?: email.substringBefore('@'))
    }.getOrNull()
}

object Secrets {
    private val random = SecureRandom()
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    /** A random id or token of [length] letters and digits. */
    fun random(length: Int): String = buildString { repeat(length) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** Session tokens are stored only as this hash, so a copy of the database cannot be used to sign in. */
    fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
}
