package com.rosso.formationlab.engine

import kotlinx.serialization.Serializable

// What the app and the online service say to each other. Kept here so both sides agree.

/** The Google client id the website and the Android app sign in with. It identifies the app; it is not a secret. */
const val GOOGLE_CLIENT_ID = "103471848954-8c4sfa4iomm9pb0fr9ej0kmbv6bv2bjh.apps.googleusercontent.com"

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

@Serializable data class PublicConfig(val googleClientId: String?)
@Serializable data class Ok(val ok: Boolean = true)
