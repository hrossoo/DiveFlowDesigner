package com.rosso.formationlab.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.rosso.formationlab.engine.GOOGLE_CLIENT_ID
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

/** Each key is a file under the app's private "store" folder. */
private class FileStorage(private val root: File) : Storage {
    override fun keys(prefix: String): List<String> = File(root, prefix).list().orEmpty().map { prefix + it }
    override fun read(key: String): String? = File(root, key).takeIf { it.isFile }?.readText()
    override fun write(key: String, text: String) { File(root, key).apply { parentFile?.mkdirs() }.writeText(text) }
    override fun delete(key: String) { File(root, key).delete() }
}

private class ShareSheet(private val ctx: Context) : Sharing {
    override fun file(name: String, mime: String, bytes: ByteArray) {
        val f = File(ctx.cacheDir, "shared").apply { mkdirs() }.resolve(name)
        f.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Share $name"))
    }

    override fun text(name: String, text: String) {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share $name"))
    }

    override fun link(url: String): String { text("link", url); return "" }
}

@Composable
actual fun rememberStorage(): Storage {
    val ctx = LocalContext.current.applicationContext
    return remember { FileStorage(File(ctx.filesDir, "store")) }
}

@Composable
actual fun rememberSharing(): Sharing {
    val ctx = LocalContext.current
    return remember(ctx) { ShareSheet(ctx) }
}

@Composable
actual fun rememberFilePicker(onText: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onText(runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull() ?: "")
    }
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

private fun encode(image: ImageBitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray =
    ByteArrayOutputStream().also { image.asAndroidBitmap().compress(format, quality, it) }.toByteArray()

actual fun encodePng(image: ImageBitmap): ByteArray = encode(image, Bitmap.CompressFormat.PNG, 100)
actual fun encodeJpeg(image: ImageBitmap): ByteArray = encode(image, Bitmap.CompressFormat.JPEG, 88)

/** The Android app talks to the public service and keeps its own sign-in token. */
private object AppNet : Net {
    private const val BASE = "https://skydive.rosso.ws/api"
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    override val bearer = true

    override fun call(method: String, path: String, body: String?, token: String?, done: (Int, String) -> Unit) {
        kotlin.concurrent.thread {
            val (status, text) = runCatching {
                val c = java.net.URL(BASE + path).openConnection() as java.net.HttpURLConnection
                try {
                    c.requestMethod = method
                    c.connectTimeout = 15_000
                    c.readTimeout = 20_000
                    token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                    if (body != null) {
                        c.doOutput = true
                        c.setRequestProperty("Content-Type", "application/json")
                        val bytes = body.encodeToByteArray()
                        c.setFixedLengthStreamingMode(bytes.size)
                        c.outputStream.use { it.write(bytes) }
                    }
                    val code = c.responseCode
                    code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: "")
                } finally { c.disconnect() }
            }.getOrDefault(0 to "")
            main.post { done(status, text) }
        }
    }
}

@Composable
actual fun rememberNet(): Net = AppNet

@Composable
actual fun rememberGoogleSignIn(onResult: (credential: String?, problem: String?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val result by androidx.compose.runtime.rememberUpdatedState(onResult)
    return {
        scope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(GOOGLE_CLIENT_ID).build()
                val reply = CredentialManager.create(ctx).getCredential(ctx, GetCredentialRequest.Builder().addCredentialOption(option).build())
                val c = reply.credential
                if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    result(GoogleIdTokenCredential.createFrom(c.data).idToken, null)
                } else result(null, "Google did not return a sign-in.")
            } catch (e: GetCredentialCancellationException) {
                result(null, null)
            } catch (e: Exception) {
                result(null, "Google sign-in did not work on this device. It needs Google Play services and a Google account on the phone.")
            }
        }
    }
}
