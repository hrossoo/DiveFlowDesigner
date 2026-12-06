package com.rosso.formationlab.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

private const val PREFIX = "formationlab/"

private fun lsHas(k: String): Boolean = js("window.localStorage.getItem(k) !== null")
private fun lsGet(k: String): String = js("(window.localStorage.getItem(k) || '')")
private fun lsSet(k: String, v: String) { js("window.localStorage.setItem(k, v)") }
private fun lsRemove(k: String) { js("window.localStorage.removeItem(k)") }
private fun lsKeys(): String = js("Object.keys(window.localStorage).join('\\n')")

private fun download(name: String, mime: String, base64: String) {
    js("{ const a = document.createElement('a'); a.href = 'data:' + mime + ';base64,' + base64; a.download = name; document.body.appendChild(a); a.click(); a.remove(); }")
}

private fun copyText(text: String) {
    js("{ if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).catch(() => window.prompt('Copy this link', text)); else window.prompt('Copy this link', text); }")
}

private fun pickFile(onText: (String) -> Unit) {
    js("{ const i = document.createElement('input'); i.type = 'file'; i.accept = '.fplan,.jump,.json,application/json'; i.onchange = () => { const f = i.files[0]; if (f) f.text().then(t => onText(t)); }; i.click(); }")
}

/** Everything is kept in this browser's local storage, under one prefix. */
private object BrowserStorage : Storage {
    override fun keys(prefix: String): List<String> =
        lsKeys().split('\n').filter { it.startsWith(PREFIX + prefix) }.map { it.removePrefix(PREFIX) }
    override fun read(key: String): String? = if (lsHas(PREFIX + key)) lsGet(PREFIX + key) else null
    override fun write(key: String, text: String) = lsSet(PREFIX + key, text)
    override fun delete(key: String) = lsRemove(PREFIX + key)
}

@OptIn(ExperimentalEncodingApi::class)
private object BrowserDownload : Sharing {
    override fun file(name: String, mime: String, bytes: ByteArray) = download(name, mime, Base64.encode(bytes))
    override fun text(name: String, text: String) = file("$name.txt", "text/plain", text.encodeToByteArray())
    override fun link(url: String): String { copyText(url); return "Link copied. Anyone who opens it gets their own copy of this jump." }
}

@Composable
actual fun rememberStorage(): Storage = BrowserStorage

@Composable
actual fun rememberSharing(): Sharing = BrowserDownload

@Composable
actual fun rememberFilePicker(onText: (String) -> Unit): () -> Unit = remember(onText) { { pickFile(onText) } }

/** The browser's own back button is not wired up; every screen has a Back button. */
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

private fun encode(image: ImageBitmap, format: EncodedImageFormat, quality: Int): ByteArray =
    Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(format, quality)?.bytes ?: error("This browser could not encode the picture")

actual fun encodePng(image: ImageBitmap): ByteArray = encode(image, EncodedImageFormat.PNG, 100)
actual fun encodeJpeg(image: ImageBitmap): ByteArray = encode(image, EncodedImageFormat.JPEG, 88)
