package com.rosso.formationlab.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Point

object Export {
    /** One point drawn on white, zoomed to fit. */
    fun image(jump: Jump, point: Point, measurer: TextMeasurer, px: Int = 1400): ImageBitmap {
        val img = ImageBitmap(px, px)
        val size = Size(px.toFloat(), px.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), size) {
            drawRect(Color.White)
            drawFormation(jump, point, fitView(jump, listOf(point), size.width, size.height), measurer, grips = Grips.report(jump, point))
        }
        return img
    }

    private fun safeName(jump: Jump) = jump.name.replace(Regex("[^A-Za-z0-9 _-]"), "_").ifBlank { "jump" }

    fun jumpFile(sharing: Sharing, jump: Jump) =
        sharing.file("${safeName(jump)}.${JumpFile.EXTENSION}", JumpFile.MIME, JumpFile.encode(jump).encodeToByteArray())

    fun png(sharing: Sharing, jump: Jump, index: Int, measurer: TextMeasurer) =
        sharing.file("${safeName(jump)}-point${index + 1}.png", "image/png", encodePng(image(jump, jump.points[index], measurer)))

    /** A4 dive manual: the manifest first, then one page per point. With [only], just that point. */
    fun pdf(sharing: Sharing, jump: Jump, measurer: TextMeasurer, only: Int? = null) {
        val m = 40f
        val pages = ArrayList<PdfPage>()
        if (only == null) {
            val lines = (Manifest.text(jump).lines() + Manifest.issues(jump).map { "Note: $it" }).drop(1)
            lines.chunked(60).ifEmpty { listOf(emptyList()) }.forEach { chunk ->
                pages += PdfPage(
                    listOf(PdfText(m, 60f, 20f, true, jump.name), PdfText(m, 80f, 11f, false, "${jump.slots.size} jumpers, ${jump.points.size} points")) +
                        chunk.mapIndexed { i, line -> PdfText(m, 105f + i * 12f, 11f, false, line) }
                )
            }
        }
        for (i in if (only != null) listOf(only) else jump.points.indices.toList()) {
            val pt = jump.points[i]
            val px = 1200
            val texts = arrayListOf(PdfText(m, 60f, 20f, true, "${jump.name}: point ${i + 1} of ${jump.points.size}"))
            if (pt.name.isNotBlank()) texts += PdfText(m, 80f, 11f, false, pt.name)
            jump.slots.filter { it.personId != null }.map { "${it.id} ${jump.label(it.id)}" }.chunked(4).take(14).forEachIndexed { r, row ->
                row.forEachIndexed { k, t -> texts += PdfText(m + k * 130f, 640f + r * 13f, 11f, false, t.take(24)) }
            }
            val side = MiniPdf.WIDTH - 2 * m
            pages += PdfPage(texts, PdfImage(encodeJpeg(image(jump, pt, measurer, px)), px, px, m, 95f, side, side))
        }
        sharing.file("${safeName(jump)}${if (only != null) "-point${only + 1}" else ""}.pdf", "application/pdf", MiniPdf.write(pages))
    }
}
