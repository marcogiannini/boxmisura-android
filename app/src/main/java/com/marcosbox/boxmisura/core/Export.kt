package com.marcosbox.boxmisura.core

import java.text.Normalizer
import java.util.Locale

/** Esportazione in DXF (metri) e CSV, uguale alla versione per computer. */
object Export {
    private val LAYERS = listOf("FACCIATA" to 30, "FINESTRE" to 5, "PORTE" to 3, "APERTURE" to 4, "BALCONI" to 6, "ALTRO" to 2, "DISTANZE" to 1, "TESTI" to 7)

    /** Solo ASCII: il DXF R12 non ha una codifica certa per gli accenti. */
    private fun ascii(s: String) = Normalizer.normalize(s.replace('²', '2'), Normalizer.Form.NFD).filter { it.category.code != "Mn" }.map { if (it in ' '..'~') it else '_' }.joinToString("")

    private fun f(v: Double) = String.format(Locale.ROOT, "%.4f", if (kotlin.math.abs(v) < 5e-5) 0.0 else v)

    fun measured(p: Project, plane: Plane): List<Pair<Item, Measure>> = p.items.mapNotNull { i -> p.measure(plane, i)?.let { i to it } }

    /** Misure in breve: «1,20 x 1,50 m» o «3,45 m». */
    fun short(it: Item, m: Measure) = when (it.shape) {
        Shape.RECT -> "${num(m.width)} x ${num(m.height)} m"
        Shape.POLY -> "${num(m.area)} m²"
        Shape.LINE -> "${num(m.length)} m"
    }

    /** I prospetti stanno uno accanto all'altro, a 2 metri di distanza. */
    fun dxf(w: Building): String {
        val s = StringBuilder("0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1009\n0\nENDSEC\n0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLTYPE\n70\n1\n0\nLTYPE\n2\nCONTINUOUS\n70\n0\n3\nSolid line\n72\n65\n73\n0\n40\n0.0\n0\nENDTAB\n")
        s.append("0\nTABLE\n2\nLAYER\n70\n${LAYERS.size}\n")
        LAYERS.forEach { (n, c) -> s.append("0\nLAYER\n2\n$n\n70\n0\n62\n$c\n6\nCONTINUOUS\n") }
        s.append("0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
        var left = 0.0
        val parts = w.measured()
        for ((p, plane) in parts) {
            val all = measured(p, plane)
            val pts = all.flatMap { it.second.pts }
            if (pts.isEmpty()) continue
            val x0 = pts.minOf { it.x }
            val y0 = pts.maxOf { it.y }
            val shift = left
            fun t(q: P) = P(shift + q.x - x0, y0 - q.y)
            if (parts.size > 1) s.append("0\nTEXT\n8\nTESTI\n10\n${f(left)}\n20\n-0.8000\n30\n0.0\n40\n0.350\n1\n${ascii(p.name)}\n")
            for ((it, m) in all) {
                val line = it.shape == Shape.LINE
                val l = if (line) "DISTANZE" else it.kind.layer
                if (line) {
                    val a = t(m.pts[0]); val b = t(m.pts[1])
                    s.append("0\nLINE\n8\n$l\n10\n${f(a.x)}\n20\n${f(a.y)}\n30\n0.0\n11\n${f(b.x)}\n21\n${f(b.y)}\n31\n0.0\n")
                } else {
                    s.append("0\nPOLYLINE\n8\n$l\n66\n1\n10\n0.0\n20\n0.0\n30\n0.0\n70\n1\n")
                    m.pts.map { q -> t(q) }.forEach { q -> s.append("0\nVERTEX\n8\n$l\n10\n${f(q.x)}\n20\n${f(q.y)}\n30\n0.0\n") }
                    s.append("0\nSEQEND\n8\n$l\n")
                }
                // La scritta di una facciata va in alto a sinistra, per non finire sulle finestre.
                val at = if (it.kind == Kind.FACADE && !line) t(m.pts[0]).let { q -> P(q.x + 0.1, q.y + 0.1) } else t(Geom.centroid(m.pts))
                val h = (maxOf(m.width, m.length * 0.2) * 0.08).coerceIn(0.08, 0.25)
                s.append("0\nTEXT\n8\nTESTI\n10\n${f(at.x)}\n20\n${f(at.y)}\n30\n0.0\n40\n${f(h)}\n1\n${ascii("${it.name} ${short(it, m)}")}\n")
            }
            left += pts.maxOf { it.x } - x0 + 2
        }
        return s.append("0\nENDSEC\n0\nEOF\n").toString()
    }

    /** Righe del riepilogo delle superfici. */
    fun summary(p: Project, plane: Plane): List<Pair<String, Double>> {
        val t = p.totals(plane)
        return buildList {
            add(tr("Superficie lorda", "Gross area") to t.gross)
            add(tr("Aperture", "Openings") to t.openings)
            if (p.minOpening > 0) add("${tr("Aperture detratte, da", "Openings deducted, from")} ${num(p.minOpening)} m²" to t.deducted)
            add(tr("Superficie netta", "Net area") to t.net)
            if (t.reveals > 0) add("${tr("Spallette, profondità", "Reveals, depth")} ${num(p.reveal)} m" to t.reveals)
        }
    }

    private fun totalRows(t: Totals) = buildList {
        add(tr("Superficie lorda", "Gross area") to t.gross)
        add(tr("Aperture detratte", "Openings deducted") to t.deducted)
        add(tr("Superficie netta", "Net area") to t.net)
        if (t.reveals > 0) add(tr("Spallette", "Reveals") to t.reveals)
    }

    /** Importo con il separatore delle migliaia. */
    fun money(v: Double): String = num(v).let { s ->
        val int = s.dropLast(3).removePrefix("-")
        (if (v < 0) "-" else "") + int.reversed().chunked(3).joinToString(if (english) "," else ".").reversed() + s.takeLast(3)
    }

    fun csv(w: Building): String {
        val sep = if (english) "," else ";"
        fun q(v: String): String {
            if (parseNum(v) != null) return v
            // Un nome che inizia con = + - @ verrebbe eseguito come formula.
            val s = if (v.isNotEmpty() && v[0] in "=+-@") "'$v" else v
            return if (s.any { it in ",;\"\n" }) "\"${s.replace("\"", "\"\"")}\"" else s
        }
        val out = StringBuilder("\uFEFF")
        fun line(vararg c: String) { out.append(c.joinToString(sep) { q(it) }).append("\r\n") }
        val parts = w.measured()
        val many = parts.size > 1
        parts.forEachIndexed { n, (p, plane) ->
            if (n > 0) line()
            if (many) line(p.name)
            line(tr("Nome", "Name"), tr("Tipo", "Type"), tr("Larghezza (m)", "Width (m)"), tr("Altezza (m)", "Height (m)"), tr("Superficie (m²)", "Area (m²)"), tr("Perimetro (m)", "Perimeter (m)"), tr("Sporgenza (m)", "Projection (m)"), tr("Note", "Notes"))
            for ((it, m) in measured(p, plane)) {
                val l = it.shape == Shape.LINE
                line(
                    it.name, if (l) tr("Distanza", "Distance") else it.kind.label, if (l) "" else num(m.width), if (l) "" else num(m.height), if (l) "" else num(m.area),
                    num(m.length), if (it.depth == 0.0) "" else num(it.depth), if (m.crossed) tr("i lati si incrociano", "the sides cross") else "",
                )
            }
            line()
            summary(p, plane).forEach { (k, v) -> line(k, "", "", "", num(v)) }
        }
        val t = w.totals()
        if (many) {
            line()
            line(tr("Totale edificio", "Whole building"))
            totalRows(t).forEach { (k, v) -> line(k, "", "", "", num(v)) }
        }
        if (w.costs.isNotEmpty()) {
            val rows = w.bill(t)
            line()
            line(tr("Voce", "Item"), tr("Calcolata su", "Based on"), tr("Quantità", "Quantity"), tr("Unità", "Unit"), tr("Prezzo (€)", "Price (€)"), tr("Importo (€)", "Amount (€)"))
            w.costs.zip(rows).forEach { (c, r) -> line(c.name, c.basis.label, num(r.first), c.basis.unit, num(c.price), num(r.second)) }
            line(tr("Totale", "Total"), "", "", "", "", num(rows.sumOf { it.second }))
        }
        return out.toString()
    }
}
