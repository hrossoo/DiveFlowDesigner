package com.rosso.formationlab.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** Small store of named texts: private files on Android, browser storage on the web. */
interface Storage {
    fun keys(prefix: String): List<String>
    fun read(key: String): String?
    fun write(key: String, text: String)
    fun delete(key: String)
}

/** Hands a finished file to the person: the share sheet on Android, a download in the browser. */
interface Sharing {
    fun file(name: String, mime: String, bytes: ByteArray)
    fun text(name: String, text: String)

    /** Shares a web link. Returns a short message to show the person, or "" if none is needed. */
    fun link(url: String): String
}

@Composable
expect fun rememberStorage(): Storage

@Composable
expect fun rememberSharing(): Sharing

/** Returns a function that asks the person for a file and passes its text to [onText]. */
@Composable
expect fun rememberFilePicker(onText: (String) -> Unit): () -> Unit

@Composable
expect fun BackHandler(enabled: Boolean, onBack: () -> Unit)

expect fun encodePng(image: ImageBitmap): ByteArray
expect fun encodeJpeg(image: ImageBitmap): ByteArray

/** Sends requests to the online service: the same address as the website, or skydive.rosso.ws from the Android app. */
interface Net {
    /** True where the app keeps its own sign-in token (Android); false where the browser keeps a cookie. */
    val bearer: Boolean

    /** [path] starts after "/api". [done] gets the HTTP status (0 if the service could not be reached) and the reply text. */
    fun call(method: String, path: String, body: String?, token: String?, done: (Int, String) -> Unit)
}

@Composable
expect fun rememberNet(): Net

/**
 * Returns a function that starts Google sign-in. [onResult] gets Google's signed proof of who the
 * person is, or null with a message to show (null and null if they simply cancelled).
 */
@Composable
expect fun rememberGoogleSignIn(onResult: (credential: String?, problem: String?) -> Unit): () -> Unit
