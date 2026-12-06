package com.rosso.formationlab.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.rosso.formationlab.engine.DesignerFile
import com.rosso.formationlab.engine.Gif
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.JumpLink
import com.rosso.formationlab.engine.Manifest
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.Point

object Export {
    /** One point drawn on white, zoomed to fit. */
    fun image(jump: Jump, point: Point, measurer: TextMeasurer, px: Int = 1400, fit: List<Point> = listOf(point), grips: Boolean = true): ImageBitmap {
        val img = ImageBitmap(px, px)
        val size = Size(px.toFloat(), px.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), size) {
            drawRect(Color.White)
            drawFormation(jump, point, fitView(jump, fit, size.width, size.height), measurer, grips = if (grips) Grips.report(jump, point) else emptyList())
        }
        return img
    }

    const val SITE = "https://skydive.rosso.ws/"

    /** A link that carries the whole jump; opening it on the website adds a copy there. */
    fun link(sharing: Sharing, jump: Jump): String = sharing.link(SITE + "#j=" + JumpLink.encode(jump))

    /** The dive as a looping animation: each point is held, then everyone flies to the next. */
    fun gif(sharing: Sharing, jump: Jump, measurer: TextMeasurer, px: Int = 480, steps: Int = 10) {
        fun pixels(point: Point, grips: Boolean) = IntArray(px * px).also { image(jump, point, measurer, px, jump.points, grips).readPixels(it) }
        val frames = ArrayList<Gif.Frame>()
        jump.points.forEachIndexed { i, pt ->
            frames += Gif.Frame(pixels(pt, true), 120)
            jump.points.getOrNull(i + 1)?.let { next ->
                for (k in 1..steps) {
                    val t = k / (steps + 1.0)
                    frames += Gif.Frame(pixels(Ops.interpolate(pt, next, t * t * (3 - 2 * t)), false), 6)
                }
            }
        }
        sharing.file("${safeName(jump)}.gif", "image/gif", Gif.encode(px, px, frames))
    }

    /**
     * The manifest as a tall, narrow black-and-white picture, 384 dots wide: the width of 58 mm
     * receipt and label printers. Print it from the printer's own app.
     */
    fun receipt(sharing: Sharing, jump: Jump, notes: List<String>, measurer: TextMeasurer) {
        val width = 384
        val pad = 12
        val lines = Manifest.text(jump).trimEnd().lines() + (if (notes.isEmpty()) emptyList() else listOf("") + notes.map { "! $it" })
        val density = Density(1f)
        val layouts = lines.mapIndexed { i, line ->
            val style = TextStyle(color = Color.Black, fontSize = (if (i == 0) 30 else 24).sp, fontWeight = if (i == 0 || line.endsWith(":") || !line.startsWith(" ")) FontWeight.Bold else FontWeight.Medium)
            measurer.measure(line.ifEmpty { " " }, style, constraints = Constraints(maxWidth = width - 2 * pad), density = density)
        }
        val height = layouts.sumOf { it.size.height } + 2 * pad + 48
        val img = ImageBitmap(width, height)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(img), Size(width.toFloat(), height.toFloat())) {
            drawRect(Color.White)
            var y = pad.toFloat()
            for (l in layouts) { drawText(l, topLeft = Offset(pad.toFloat(), y)); y += l.size.height }
        }
        sharing.file("${safeName(jump)}-manifest-58mm.png", "image/png", encodePng(img))
    }

    private fun safeName(jump: Jump) = jump.name.replace(Regex("[^A-Za-z0-9 _-]"), "_").ifBlank { "jump" }

    fun jumpFile(sharing: Sharing, jump: Jump) =
        sharing.file("${safeName(jump)}.${JumpFile.EXTENSION}", JumpFile.MIME, JumpFile.encode(jump).encodeToByteArray())

    /** The jump as a Skydive Designer ".jump" file. */
    fun designerFile(sharing: Sharing, jump: Jump) =
        sharing.file("${safeName(jump)}.${DesignerFile.EXTENSION}", JumpFile.MIME, DesignerFile.encode(jump).encodeToByteArray())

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
