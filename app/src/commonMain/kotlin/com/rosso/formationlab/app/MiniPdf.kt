package com.rosso.formationlab.app

import com.rosso.formationlab.engine.fixed

/** Text on a PDF page. [x] and [top] are points from the top-left corner. */
class PdfText(val x: Float, val top: Float, val size: Float, val bold: Boolean, val text: String)

/** A JPEG picture placed on a PDF page, positioned from the top-left corner. */
class PdfImage(val jpeg: ByteArray, val pixelWidth: Int, val pixelHeight: Int, val x: Float, val top: Float, val width: Float, val height: Float)

class PdfPage(val texts: List<PdfText>, val image: PdfImage? = null)

/**
 * Writes a plain A4 PDF: Helvetica text and at most one JPEG per page. Just enough for the dive
 * manual, and the same on Android and in the browser. Characters outside Latin-1 print as "?".
 */
object MiniPdf {
    const val WIDTH = 595f
    const val HEIGHT = 842f

    /** PDF syntax bytes: line breaks pass through, anything else outside Latin-1 becomes "?". */
    private fun latin1(s: String) = ByteArray(s.length) { i -> (if (s[i] == '\n' || s[i].code in 32..255) s[i].code else '?'.code).toByte() }
    private fun n(v: Float) = fixed(v.toDouble(), 2)
    private fun escape(s: String) = s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    fun write(pages: List<PdfPage>): ByteArray {
        val chunks = ArrayList<ByteArray>()
        var length = 0
        val offsets = ArrayList<Int>() // offsets[i] is where object i + 1 starts
        fun put(bytes: ByteArray) { chunks += bytes; length += bytes.size }
        fun put(s: String) = put(latin1(s))
        fun obj(number: Int, body: () -> Unit) {
            check(number == offsets.size + 1) { "PDF objects must be written in order" }
            offsets += length
            put("$number 0 obj\n"); body(); put("\nendobj\n")
        }
        fun stream(dict: String, data: ByteArray) {
            put("<< $dict /Length ${data.size} >>\nstream\n"); put(data); put("\nendstream")
        }

        // Objects 1-4 are fixed; each page then takes three: the page, its content, its image.
        fun pageObj(i: Int) = 5 + i * 3
        put("%PDF-1.4\n")
        obj(1) { put("<< /Type /Catalog /Pages 2 0 R >>") }
        obj(2) { put("<< /Type /Pages /Count ${pages.size} /Kids [${pages.indices.joinToString(" ") { "${pageObj(it)} 0 R" }}] >>") }
        obj(3) { put("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>") }
        obj(4) { put("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>") }
        pages.forEachIndexed { i, page ->
            val p = pageObj(i)
            val img = page.image
            obj(p) {
                put("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(WIDTH)} ${n(HEIGHT)}] /Contents ${p + 1} 0 R ")
                put("/Resources << /Font << /F1 3 0 R /F2 4 0 R >> /XObject << /Im1 ${p + 2} 0 R >> >> >>")
            }
            obj(p + 1) {
                val content = StringBuilder()
                if (img != null) content.append("q ${n(img.width)} 0 0 ${n(img.height)} ${n(img.x)} ${n(HEIGHT - img.top - img.height)} cm /Im1 Do Q\n")
                for (t in page.texts) {
                    content.append("BT /${if (t.bold) "F2" else "F1"} ${n(t.size)} Tf ${n(t.x)} ${n(HEIGHT - t.top)} Td (${escape(t.text.replace('\n', ' '))}) Tj ET\n")
                }
                stream("", latin1(content.toString()))
            }
            obj(p + 2) {
                if (img != null) stream(
                    "/Type /XObject /Subtype /Image /Width ${img.pixelWidth} /Height ${img.pixelHeight} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode",
                    img.jpeg,
                ) else stream("/Type /XObject /Subtype /Form /BBox [0 0 1 1]", ByteArray(0))
            }
        }
        val xref = length
        put("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (o in offsets) put(o.toString().padStart(10, '0') + " 00000 n \n")
        put("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")

        val out = ByteArray(length)
        var at = 0
        for (c in chunks) { c.copyInto(out, at); at += c.size }
        return out
    }
}
