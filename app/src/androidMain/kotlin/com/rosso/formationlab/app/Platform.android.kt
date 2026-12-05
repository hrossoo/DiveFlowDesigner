package com.rosso.formationlab.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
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
