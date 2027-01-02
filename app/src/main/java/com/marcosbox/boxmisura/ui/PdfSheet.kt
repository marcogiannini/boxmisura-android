package com.marcosbox.boxmisura.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.marcosbox.boxmisura.core.Building
import com.marcosbox.boxmisura.core.Drawing
import com.marcosbox.boxmisura.core.Drawing.PT
import com.marcosbox.boxmisura.core.Export
import com.marcosbox.boxmisura.core.Geom
import com.marcosbox.boxmisura.core.Item
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.Measure
import com.marcosbox.boxmisura.core.P
import com.marcosbox.boxmisura.core.Plane
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.Rectified
import com.marcosbox.boxmisura.core.Shape
import com.marcosbox.boxmisura.core.Totals
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.tr
import java.io.OutputStream

/** PDF A4: per ogni prospetto la foto raddrizzata con la tabella e il disegno quotato in scala; in fondo il computo. */
class PdfSheet private constructor(private val b: Building) {
    private val doc = PdfDocument()
    private val t = Paint(Paint.ANTI_ALIAS_FLAG)
    private var page: PdfDocument.Page? = null
    private lateinit var c: Canvas
    private var n = 0
    private var w = W
    private var h = H

    private fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean = false, color: Int = INK, align: Paint.Align = Paint.Align.LEFT, room: Float = 0f) {
        t.style = Paint.Style.FILL
        t.textSize = size
        t.color = color
        t.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        t.textAlign = align
        var v = s
        if (room > 0 && t.measureText(v) > room) { while (v.isNotEmpty() && t.measureText("$v…") > room) v = v.dropLast(1); v += "…" }
        c.drawText(v, x, y, t)
    }
    private fun right(s: String, x: Float, y: Float, size: Float, bold: Boolean = false, color: Int = INK) = text(s, x, y, size, bold, color, Paint.Align.RIGHT)
    private fun center(s: String, x: Float, y: Float, size: Float, bold: Boolean = false, color: Int = INK) = text(s, x, y, size, bold, color, Paint.Align.CENTER)
    private fun rotated(s: String, x: Float, y: Float, size: Float) { c.save(); c.rotate(-90f, x, y); text(s, x, y, size); c.restore() }
    private fun width(s: String, size: Float, bold: Boolean = false): Float {
        t.textSize = size
        t.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        return t.measureText(s)
    }
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int = RULE, width: Float = 0.6f) {
        t.style = Paint.Style.STROKE
        t.color = color
        t.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, t)
    }
    private fun path(pts: List<FloatArray>, close: Boolean, color: Int, width: Float) {
        val p = Path()
        pts.forEachIndexed { k, q -> if (k == 0) p.moveTo(q[0], q[1]) else p.lineTo(q[0], q[1]) }
        if (close) p.close()
        t.style = Paint.Style.STROKE
        t.strokeWidth = width
        t.color = color
        c.drawPath(p, t)
    }

    private fun close() {
        val p = page ?: return
        text(tr("Misure ricavate da una foto: verificare sul posto quando serve precisione. BoxMisura - marcosbox.com", "Measured from a photo: check on site when accuracy matters. BoxMisura - marcosbox.com"), M, h - 26f, 8f, color = Color.GRAY)
        right("$n", w - M, h - 26f, 8f, color = Color.GRAY)
        doc.finishPage(p)
        page = null
    }

    /** Chiude la pagina in corso e ne apre un'altra; restituisce l'altezza della prima riga. */
    private fun open(land: Boolean = false): Float {
        close()
        n++
        w = if (land) H else W
        h = if (land) W else H
        page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()).also { c = it.canvas }
        return 52f
    }

    private fun build(studio: String, lines: List<String>, logo: Bitmap?, flat: (Project, Plane) -> Rectified) {
        var y = open()
        if (logo != null) {
            val s = minOf(130f / logo.width, 46f / logo.height)
            c.drawBitmap(logo, null, RectF(W - M - logo.width * s, y - 14, W - M, y - 14 + logo.height * s), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        if (studio.isNotBlank() || lines.isNotEmpty() || logo != null) {
            val top = y
            text(studio, M, y, 12f, true, room = 360f)
            for (l in lines) { y += 12; text(l, M, y, 9f, color = GREY, room = 360f) }
            if (logo != null) y = maxOf(y, top + 32)
            y += 12
            line(M, y, W - M, y, width = 0.8f)
            y += 26
        }
        text(b.title, M, y, 18f, true, room = W - 2 * M)
        y += 18
        text(tr("Rilievo fotografico della facciata - misure in metri", "Photographic facade survey - measurements in metres"), M, y, 9.5f, color = GREY)
        y += 4
        for ((k, v) in listOf(tr("Committente", "Client") to b.client, tr("Indirizzo", "Address") to b.address)) if (v.isNotBlank()) {
            y += 13
            text(k, M, y, 9.5f, true, GREY)
            text(v, M + 70, y, 9.5f, room = W - 2 * M - 70)
        }
        val parts = b.measured()
        val many = parts.size > 1
        y += if (many) 32 else 20
        parts.forEachIndexed { i, (p, pl) ->
            if (i > 0) y = open()
            if (many) { text(p.name, M, y, 14f, true, room = W - 2 * M); y += 14 }
            photo(p, pl, flat(p, pl), y)
            elevation(p, pl)
        }
        if (many || b.costs.isNotEmpty()) bill(parts)
        close()
    }

    /** Foto raddrizzata con gli elementi, riepilogo e tabella delle misure. */
    private fun photo(p: Project, plane: Plane, r: Rectified, top: Float) {
        val s = minOf((W - 2 * M) / r.width, (H - top - 360).coerceIn(240f, 400f) / r.height)
        val ix = (W - r.width * s) / 2
        val bmp = Bitmap.createBitmap(r.pixels, r.width, r.height, Bitmap.Config.ARGB_8888)
        c.drawBitmap(bmp, null, RectF(ix, top, ix + r.width * s, top + r.height * s), Paint(Paint.FILTER_BITMAP_FLAG))
        val all = Export.measured(p, plane)
        val shapes = all.map { (it, _) ->
            it.pts.mapNotNull { q -> plane.toMetric(q) }.map { m -> floatArrayOf(ix + ((m.x - r.origin.x) / r.metresPerPixel).toFloat() * s, top + ((m.y - r.origin.y) / r.metresPerPixel).toFloat() * s) }
        }
        all.forEachIndexed { i, (it, _) -> path(shapes[i], it.shape != Shape.LINE, it.kind.color, if (it.kind == Kind.FACADE) 1.8f else 1.2f) }
        // Le etichette per ultime, così nessuna linea le copre.
        all.forEachIndexed { i, (it, _) ->
            val q = shapes[i]
            val facade = it.kind == Kind.FACADE && it.shape != Shape.LINE
            val x = if (facade) q[0][0] + 9 else q.map { v -> v[0] }.average().toFloat()
            val y = if (facade) q[0][1] + 8 else q.map { v -> v[1] }.average().toFloat()
            val tw = width("${i + 1}", 8f, true) + 6
            t.style = Paint.Style.FILL
            t.color = it.kind.color
            c.drawRect(x - tw / 2, y - 5.5f, x + tw / 2, y + 5.5f, t)
            center("${i + 1}", x, y + 2.9f, 8f, true, 0xFF0D0D0D.toInt())
        }
        var y = top + r.height * s + 26
        val net = tr("Superficie netta", "Net area")
        for ((k, v) in Export.summary(p, plane)) {
            text(k, M, y, 11f, k == net)
            right("${num(v)} m²", M + 260, y, 11f, k == net)
            y += 16
        }
        y += 10
        val cols = floatArrayOf(M + 18, M + 150, M + 300, M + 355, M + 415, M + 465, W - M)
        fun head(y: Float) {
            text("N.", M, y, 8.5f, true, GREY)
            text(tr("Nome", "Name"), cols[0], y, 8.5f, true, GREY)
            text(tr("Tipo", "Type"), cols[1], y, 8.5f, true, GREY)
            listOf(tr("Largh.", "Width"), tr("Altezza", "Height"), tr("Sup. m²", "Area m²"), "Perim.", tr("Sporg.", "Proj.")).forEachIndexed { i, s -> right(s, cols[i + 2], y, 8.5f, true, GREY) }
            line(M, y + 5, W - M, y + 5)
        }
        if (y > H - 90) y = open()
        head(y)
        y += 19
        all.forEachIndexed { i, (it, m) ->
            if (y > H - 50) { y = open(); head(y); y += 19 }
            val l = it.shape == Shape.LINE
            text("${i + 1}", M, y, 9.5f)
            text(it.name, cols[0], y, 9.5f, room = 126f)
            text(if (l) tr("Distanza", "Distance") else it.kind.label, cols[1], y, 9.5f)
            listOf(if (l) "" else num(m.width), if (l) "" else num(m.height), if (l) "" else num(m.area), num(m.length), if (it.depth == 0.0) "" else num(it.depth))
                .forEachIndexed { k, s2 -> right(s2, cols[k + 2], y, 9.5f) }
            y += 15
        }
    }

    private class Entry(val n: String, val item: Item, val m: Measure) {
        val line get() = item.shape == Shape.LINE
        val facade get() = item.kind == Kind.FACADE && !line
        fun lo(x: Boolean) = m.pts.minOf { if (x) it.x else it.y }
        fun hi(x: Boolean) = m.pts.maxOf { if (x) it.x else it.y }
    }

    /** Disegno quotato in scala, senza la foto. */
    private fun elevation(p: Project, plane: Plane) {
        val all = Export.measured(p, plane).mapIndexed { i, (it, m) -> Entry("${i + 1}", it, m) }
        if (all.isEmpty()) return
        val x0 = all.minOf { it.lo(true) }; val x1 = all.maxOf { it.hi(true) }
        val y0 = all.minOf { it.lo(false) }; val y1 = all.maxOf { it.hi(false) }
        val (scale, land) = Drawing.fit(x1 - x0, y1 - y0) ?: return
        val top = open(land)
        text("${p.name} - ${tr("disegno quotato", "dimensioned drawing")}", M, top, 14f, true, room = w - 2 * M)
        text("${tr("Scala", "Scale")} 1:$scale (${tr("stampa al 100%, senza adattare alla pagina", "print at 100%, without fitting to page")}), ${tr("misure in metri", "measurements in metres")}", M, top + 15, 9.5f, color = GREY)
        val k = PT / scale
        val dw = (x1 - x0) * k
        val ox = M + 52 + (w - 2 * M - 62 - dw) / 2
        val oy = top + 40.0
        fun px(x: Double) = (ox + (x - x0) * k).toFloat()
        fun py(y: Double) = (oy + (y - y0) * k).toFloat()
        for (facade in listOf(true, false)) for (e in all.filter { it.facade == facade })
            path(e.m.pts.map { floatArrayOf(px(it.x), py(it.y)) }, !e.line, if (facade) INK else dark(e.item.kind.rgb), if (facade) 1.2f else 0.8f)
        for (e in all.filter { !it.facade }) {
            val c0 = Geom.centroid(e.m.pts)
            val x = px(c0.x)
            var y = py(c0.y)
            if (e.line) { center(num(e.m.length), x, y - 2.5f, 6.5f); continue }
            val bw = (e.m.width * k).toFloat()
            var bh = (e.m.height * k).toFloat()
            if (e.item.kind.isOpening) {
                // Un balcone davanti: la scritta va nella parte che resta visibile sopra il parapetto.
                val a = e.lo(false); val z = e.hi(false)
                val cut = all.filter { it.item.kind == Kind.BALCONY && !it.line && it.lo(true) < c0.x && c0.x < it.hi(true) }.map { it.lo(false) }.filter { it > a + 0.3 * (z - a) && it < z }.minOrNull()
                if (cut != null) { bh = ((cut - a) * k).toFloat(); y = py((a + cut) / 2) }
            }
            val l = num(e.m.width); val a = num(e.m.height)
            if (width("$l x $a", 6f) < bw - 3 && bh > 17) {
                center(e.n, x, y - 1.5f, 7f, true)
                center("$l x $a", x, y + 6, 6f, color = GREY)
            } else if (width(l, 6f) < bw - 2 && bh > 24) {
                center(e.n, x, y - 5, 7f, true)
                center(l, x, y + 2.5f, 6f, color = GREY)
                center(a, x, y + 9.5f, 6f, color = GREY)
            } else if (width(e.n, 7f, true) < bw - 1 && bh > 7) center(e.n, x, y + 2.5f, 7f, true)
        }
        // Catene di quote: aperture e facciata, poi la misura totale.
        val by = py(y1) + 16
        val lx = px(x0) - 16
        fun chain(v: List<Double>, off: Float, vertical: Boolean) = v.zipWithNext { a, z ->
            val ax = if (vertical) lx - off else px(a); val ay = if (vertical) py(a) else by + off
            val zx = if (vertical) lx - off else px(z); val zy = if (vertical) py(z) else by + off
            line(ax, ay, zx, zy, GREY, 0.5f)
            for ((qx, qy) in listOf(ax to ay, zx to zy)) line(qx - 2.2f, qy + 2.2f, qx + 2.2f, qy - 2.2f, INK, 0.9f)
            val s = num(z - a); val len = ((z - a) * k).toFloat(); val room = width(s, 6.5f)
            val mx = (ax + zx) / 2; val my = (ay + zy) / 2
            if (vertical) { if (room < len - 2) rotated(s, mx - 3, my + room / 2, 6.5f) else if (len > 7) right(s, mx - 3, my + 2.2f, 6.5f) }
            else if (room < len - 2) center(s, mx, my - 3, 6.5f)
            else if (len > 7) rotated(s, mx + 2.2f, my + room + 3.5f, 6.5f)
        }
        for (vertical in listOf(false, true)) {
            val v = Drawing.marks(all.filter { it.item.kind != Kind.DETAIL && it.item.kind != Kind.BALCONY && !it.line }.flatMap { listOf(it.lo(!vertical), it.hi(!vertical)) })
            if (v.size > 2) chain(v, 0f, vertical)
            chain(if (v.size > 1) listOf(v.first(), v.last()) else if (vertical) listOf(y0, y1) else listOf(x0, x1), if (v.size > 2) 24f else 0f, vertical)
        }
        // Scala grafica: resta giusta anche se la stampa viene ridotta.
        val unit = listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { it * k > 45 } ?: 50.0
        val sy = h - 44f
        line(M, sy, (M + 2 * unit * k).toFloat(), sy, INK, 1f)
        for (i in 0..2) {
            val x = (M + i * unit * k).toFloat()
            line(x, sy - 2.5f, x, sy + 2.5f, INK, 1f)
            center(num(i * unit, if (unit < 1) 1 else 0) + if (i == 2) " m" else "", x, sy - 5, 7f)
        }
    }

    /** Totali dell'edificio e computo. */
    private fun bill(parts: List<Pair<Project, Plane>>) {
        val total = b.totals()
        var y = open()
        val end = W - M
        if (parts.size > 1) {
            text(tr("Tutto l'edificio", "Whole building"), M, y, 14f, true)
            y += 24
            val cols = listOf(M + 275, M + 350, M + 430, end)
            text(tr("Prospetto", "Elevation"), M, y, 8.5f, true, GREY)
            cols.zip(listOf(tr("Lorda m²", "Gross m²"), tr("Detratte m²", "Deducted m²"), tr("Spallette m²", "Reveals m²"), tr("Netta m²", "Net m²"))).forEach { (x, s) -> right(s, x, y, 8.5f, true, GREY) }
            line(M, y + 5, end, y + 5)
            fun row(name: String, t: Totals, bold: Boolean) {
                y += if (bold) 20 else 17
                if (y > H - 60) y = open()
                if (bold) line(M, y - 13, end, y - 13)
                text(name, M, y, 10f, bold, room = 200f)
                cols.zip(listOf(t.gross, t.deducted, t.reveals, t.net)).forEach { (x, v) -> right(num(v), x, y, 10f, bold) }
            }
            parts.forEach { (p, pl) -> row(p.name, p.totals(pl), false) }
            row(tr("Totale", "Total"), total, true)
            y += 44
        }
        if (b.costs.isEmpty()) return
        if (y > H - 200) y = open()
        text(tr("Computo", "Cost estimate"), M, y, 14f, true)
        y += 24
        text(tr("Voce", "Item"), M, y, 8.5f, true, GREY)
        text(tr("Calcolata su", "Based on"), M + 185, y, 8.5f, true, GREY)
        right(tr("Quantità", "Quantity"), M + 365, y, 8.5f, true, GREY)
        right(tr("Prezzo €", "Price €"), M + 445, y, 8.5f, true, GREY)
        right(tr("Importo €", "Amount €"), end, y, 8.5f, true, GREY)
        line(M, y + 5, end, y + 5)
        val rows = b.bill(total)
        b.costs.zip(rows).forEach { (v, r) ->
            y += 18
            if (y > H - 70) y = open()
            text(v.name, M, y, 10f, room = 178f)
            text(v.basis.label, M + 185, y, 10f)
            right(num(r.first), M + 365, y, 10f)
            text(v.basis.unit, M + 369, y, 10f, color = GREY)
            right(Export.money(v.price), M + 445, y, 10f)
            right(Export.money(r.second), end, y, 10f)
        }
        y += 12
        line(M, y, end, y)
        text(tr("Totale", "Total"), M, y + 17, 12f, true)
        right("€ ${Export.money(rows.sumOf { it.second })}", end, y + 17, 12f, true)
    }

    private fun dark(c: Int) = Color.rgb((c shr 16 and 255) * 6 / 10, (c shr 8 and 255) * 6 / 10, (c and 255) * 6 / 10)

    companion object {
        private const val W = Drawing.W
        private const val H = Drawing.H
        private const val M = Drawing.MARGIN.toFloat()
        private const val INK = 0xFF1A1A1A.toInt()
        private const val GREY = 0xFF666666.toInt()
        private const val RULE = 0xFFBFBFBF.toInt()

        /** [flat] prepara la foto raddrizzata di un prospetto: una alla volta, per non riempire la memoria. */
        fun write(b: Building, studio: String, lines: List<String>, logo: Bitmap?, flat: (Project, Plane) -> Rectified, out: OutputStream) {
            val s = PdfSheet(b)
            try {
                s.build(studio, lines, logo, flat)
                s.doc.writeTo(out)
            } finally {
                s.page?.let { s.doc.finishPage(it) }
                s.doc.close()
            }
        }
    }
}
