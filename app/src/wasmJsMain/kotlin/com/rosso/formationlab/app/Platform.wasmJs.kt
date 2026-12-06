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

private fun fetchApi(method: String, url: String, body: String?, done: (Int, String) -> Unit) {
    js("{ const o = { method: method, credentials: 'same-origin', headers: { 'X-DFD': '1' } }; if (body !== null) { o.body = body; o.headers['Content-Type'] = 'application/json'; } fetch(url, o).then(r => r.text().then(t => done(r.status, t))).catch(() => done(0, '')); }")
}

/** The website talks to the service at its own address; the browser holds the sign-in cookie. */
private object BrowserNet : Net {
    override val bearer = false
    override fun call(method: String, path: String, body: String?, token: String?, done: (Int, String) -> Unit) = fetchApi(method, "/api$path", body, done)
}

@Composable
actual fun rememberNet(): Net = BrowserNet

/**
 * Loads Google's sign-in script the first time it is needed (nothing is fetched from Google before
 * that) and shows Google's own button in a small box over the app.
 */
private fun googleButton(clientId: String, onCredential: (String) -> Unit, onFail: () -> Unit) {
    js("""{
        const show = () => {
            const back = document.createElement('div');
            back.style.cssText = 'position:fixed;inset:0;background:rgba(0,0,0,.55);display:flex;align-items:center;justify-content:center;z-index:1000';
            const box = document.createElement('div');
            box.style.cssText = 'background:#fff;color:#111;border-radius:12px;padding:24px;font:16px system-ui,sans-serif;text-align:center;max-width:320px';
            const title = document.createElement('p'); title.textContent = 'Sign in to DiveFlowDesigner'; title.style.margin = '0 0 16px';
            const holder = document.createElement('div'); holder.style.cssText = 'display:flex;justify-content:center;min-height:44px';
            const cancel = document.createElement('button'); cancel.textContent = 'Cancel';
            cancel.style.cssText = 'margin-top:16px;min-height:44px;padding:0 20px;font:inherit;background:none;border:1px solid #888;border-radius:8px;cursor:pointer';
            box.append(title, holder, cancel); back.appendChild(box); document.documentElement.appendChild(back); // not body: the app draws in a shadow root there, which hides ordinary children
            const close = () => back.remove();
            cancel.onclick = close;
            back.onclick = e => { if (e.target === back) close(); };
            google.accounts.id.initialize({ client_id: clientId, callback: r => { close(); onCredential(r.credential); } });
            google.accounts.id.renderButton(holder, { theme: 'outline', size: 'large', text: 'signin_with' });
        };
        if (window.google && google.accounts && google.accounts.id) show();
        else { const s = document.createElement('script'); s.src = 'https://accounts.google.com/gsi/client'; s.onload = show; s.onerror = () => onFail(); document.head.appendChild(s); }
    }""")
}

@Composable
actual fun rememberGoogleSignIn(onResult: (credential: String?, problem: String?) -> Unit): () -> Unit = remember(onResult) {
    { googleButton(com.rosso.formationlab.engine.GOOGLE_CLIENT_ID, { onResult(it, null) }, { onResult(null, "Google sign-in could not be loaded. Check your connection, or whether something is blocking accounts.google.com.") }) }
}
