package com.rosso.formationlab.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Point
import java.io.File

object Export {
    /** One point drawn on white, zoomed to fit. */
    fun bitmap(jump: Jump, point: Point, px: Int = 1400): Bitmap {
        val img = ImageBitmap(px, px)
        val size = Size(px.toFloat(), px.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), size) {
            drawRect(Color.White)
            drawFormation(jump, point, fitView(jump, listOf(point), size.width, size.height), grips = Grips.report(jump, point))
        }
        return img.asAndroidBitmap()
    }

    private fun safeName(jump: Jump) = jump.name.replace(Regex("[^A-Za-z0-9 _-]"), "_").ifBlank { "jump" }

    private fun shared(ctx: Context, name: String): File = File(ctx.cacheDir, "shared").apply { mkdirs() }.resolve(name)

    private fun send(ctx: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }

    fun shareJumpFile(ctx: Context, jump: Jump) {
        val f = shared(ctx, "${safeName(jump)}.${JumpFile.EXTENSION}")
        f.writeText(JumpFile.encode(jump))
        send(ctx, f, JumpFile.MIME)
    }

    fun sharePng(ctx: Context, jump: Jump, index: Int) {
        val f = shared(ctx, "${safeName(jump)}-point${index + 1}.png")
        f.outputStream().use { bitmap(jump, jump.points[index]).compress(Bitmap.CompressFormat.PNG, 100, it) }
        send(ctx, f, "image/png")
    }

    fun shareText(ctx: Context, text: String) {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share manifest"))
    }

    /** A4 dive manual: the manifest first, then one page per point. With [only], just that point. */
    fun sharePdf(ctx: Context, jump: Jump, only: Int? = null) {
        val doc = PdfDocument()
        val w = 595; val h = 842; val m = 40
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f }
        var pageNo = 1
        fun page(draw: (android.graphics.Canvas) -> Unit) {
            val p = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo++).create())
            draw(p.canvas)
            doc.finishPage(p)
        }
        if (only == null) {
            val lines = (Manifest.text(jump).lines() + Manifest.issues(jump).map { "Note: $it" }).drop(1)
            lines.chunked(60).ifEmpty { listOf(emptyList()) }.forEach { chunk ->
                page { c ->
                    c.drawText(jump.name, m.toFloat(), 60f, title)
                    c.drawText("${jump.slots.size} jumpers, ${jump.points.size} points", m.toFloat(), 80f, body)
                    chunk.forEachIndexed { i, line -> c.drawText(line, m.toFloat(), 105f + i * 12f, body) }
                }
            }
        }
        val indices = if (only != null) listOf(only) else jump.points.indices.toList()
        for (i in indices) {
            val pt = jump.points[i]
            val bmp = bitmap(jump, pt)
            page { c ->
                c.drawText("${jump.name}: point ${i + 1} of ${jump.points.size}", m.toFloat(), 60f, title)
                if (pt.name.isNotBlank()) c.drawText(pt.name, m.toFloat(), 80f, body)
                c.drawBitmap(bmp, null, Rect(m, 95, w - m, 95 + w - 2 * m), null)
                val names = jump.slots.filter { it.personId != null }.map { "${it.id} ${jump.label(it.id)}" }
                names.chunked(4).take(14).forEachIndexed { r, row ->
                    row.forEachIndexed { k, t -> c.drawText(t.take(24), m + k * 130f, 640f + r * 13f, body) }
                }
            }
        }
        val f = shared(ctx, "${safeName(jump)}${if (only != null) "-point${only + 1}" else ""}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        send(ctx, f, "application/pdf")
    }
}
