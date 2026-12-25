package com.marcosbox.boxmisura.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.marcosbox.boxmisura.core.Export
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.Plane
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.Rectified
import com.marcosbox.boxmisura.core.Shape
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.tr
import java.io.OutputStream

/** PDF A4 con fotopiano, elementi disegnati sopra e tabella delle misure. */
object PdfSheet {
    private const val W = 595
    private const val H = 842
    private const val M = 40f

    fun write(p: Project, plane: Plane, r: Rectified, out: OutputStream) {
        val doc = PdfDocument()
        var n = 0
        lateinit var page: PdfDocument.Page
        lateinit var c: Canvas
        val t = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean = false, color: Int = 0xFF1A1A1A.toInt(), right: Boolean = false) {
            t.style = Paint.Style.FILL
            t.textSize = size
            t.color = color
            t.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            t.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            c.drawText(s, x, y, t)
        }
        fun close() {
            text(tr("Misure ricavate da una foto: verificare sul posto quando serve precisione. BoxMisura - marcosbox.com", "Measured from a photo: check on site when accuracy matters. BoxMisura - marcosbox.com"), M, H - 26f, 8f, color = Color.GRAY)
            text("$n", W - M, H - 26f, 8f, color = Color.GRAY, right = true)
            doc.finishPage(page)
        }
        fun open() {
            n++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create())
            c = page.canvas
        }
        val cols = floatArrayOf(M + 18, M + 150, M + 300, M + 355, M + 415, M + 465, W - M)
        fun head(y: Float) {
            val g = 0xFF666666.toInt()
            text("N.", M, y, 8.5f, true, g)
            text(tr("Nome", "Name"), cols[0], y, 8.5f, true, g)
            text(tr("Tipo", "Type"), cols[1], y, 8.5f, true, g)
            listOf(tr("Largh.", "Width"), tr("Altezza", "Height"), tr("Sup. m²", "Area m²"), "Perim.", tr("Sporg.", "Proj.")).forEachIndexed { i, s -> text(s, cols[i + 2], y, 8.5f, true, g, true) }
            t.color = 0xFFBFBFBF.toInt(); t.strokeWidth = 0.6f
            c.drawLine(M, y + 5, W - M, y + 5, t)
        }
        try {
            open()
            text(p.name, M, 52f, 18f, true)
            text(tr("Rilievo fotografico della facciata - misure in metri", "Photographic facade survey - measurements in metres"), M, 72f, 9.5f, color = 0xFF666666.toInt())
            val s = minOf((W - 2 * M) / r.width, 400f / r.height)
            val ix = (W - r.width * s) / 2
            val iy = 96f
            val bmp = Bitmap.createBitmap(r.pixels, r.width, r.height, Bitmap.Config.ARGB_8888)
            c.drawBitmap(bmp, null, RectF(ix, iy, ix + r.width * s, iy + r.height * s), Paint(Paint.FILTER_BITMAP_FLAG))
            val all = Export.measured(p, plane)
            val shapes = all.map { (it, _) ->
                it.pts.mapNotNull { q -> plane.toMetric(q) }.map { m -> floatArrayOf(ix + ((m.x - r.origin.x) / r.metresPerPixel).toFloat() * s, iy + ((m.y - r.origin.y) / r.metresPerPixel).toFloat() * s) }
            }
            all.forEachIndexed { i, (it, _) ->
                val path = Path()
                shapes[i].forEachIndexed { k, q -> if (k == 0) path.moveTo(q[0], q[1]) else path.lineTo(q[0], q[1]) }
                if (it.shape != Shape.LINE) path.close()
                t.style = Paint.Style.STROKE
                t.strokeWidth = if (it.kind == Kind.FACADE) 1.8f else 1.2f
                t.color = it.kind.color
                c.drawPath(path, t)
            }
            all.forEachIndexed { i, (it, _) ->
                val q = shapes[i]
                val facade = it.kind == Kind.FACADE && it.shape != Shape.LINE
                val x = if (facade) q[0][0] + 9 else q.map { v -> v[0] }.average().toFloat()
                val y = if (facade) q[0][1] + 8 else q.map { v -> v[1] }.average().toFloat()
                t.textSize = 8f
                t.typeface = Typeface.DEFAULT_BOLD
                val w = t.measureText("${i + 1}") + 6
                t.style = Paint.Style.FILL
                t.color = it.kind.color
                c.drawRect(x - w / 2, y - 5.5f, x + w / 2, y + 5.5f, t)
                text("${i + 1}", x - w / 2 + 3, y + 2.9f, 8f, true, 0xFF0D0D0D.toInt())
            }
            var y = iy + r.height * s + 26
            val net = tr("Superficie netta", "Net area")
            for ((k, v) in Export.summary(p, plane)) {
                text(k, M, y, 11f, k == net)
                text("${num(v)} m²", M + 260, y, 11f, k == net, right = true)
                y += 16
            }
            y += 10
            if (y > H - 90) { close(); open(); y = 52f }
            head(y)
            y += 19
            all.forEachIndexed { i, (it, m) ->
                if (y > H - 50) { close(); open(); y = 52f; head(y); y += 19 }
                val l = it.shape == Shape.LINE
                text("${i + 1}", M, y, 9.5f)
                text(if (it.name.length > 24) it.name.take(23) + "…" else it.name, cols[0], y, 9.5f)
                text(if (l) tr("Distanza", "Distance") else it.kind.label, cols[1], y, 9.5f)
                listOf(if (l) "" else num(m.width), if (l) "" else num(m.height), if (l) "" else num(m.area), num(m.length), if (it.depth == 0.0) "" else num(it.depth))
                    .forEachIndexed { k, s2 -> text(s2, cols[k + 2], y, 9.5f, right = true) }
                y += 15
            }
            close()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
