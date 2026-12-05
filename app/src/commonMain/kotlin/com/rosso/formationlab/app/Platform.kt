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
