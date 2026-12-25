package com.marcosbox.boxmisura.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sqrt

// Geometria del fotoraddrizzamento: la stessa matematica è in `geom.rs` nella versione per computer.
// Se si cambia qui, va cambiata lì.

data class P(val x: Double, val y: Double)

/** Distorsione radiale dell'obiettivo (modello a divisione, un solo coefficiente). */
class Lens(w: Double, h: Double, private val k: Double) {
    private val cx = w / 2
    private val cy = h / 2
    private val r = hypot(w, h) / 2

    fun undistort(p: P): P {
        val x = (p.x - cx) / r
        val y = (p.y - cy) / r
        val d = 1 + k * (x * x + y * y)
        return P(cx + x / d * r, cy + y / d * r)
    }

    fun distort(p: P): P? {
        val x = (p.x - cx) / r
        val y = (p.y - cy) / r
        val disc = 1 - 4 * k * (x * x + y * y)
        if (disc < 0) return null
        val s = 2 / (1 + sqrt(disc))
        return P(cx + x * s * r, cy + y * s * r)
    }
}

/** Da dove viene la focale usata per stimare il rapporto tra i lati. */
enum class FocalSource { EXIF, PERSPECTIVE, ASSUMED }

/** Il piano della facciata, con la trasformazione tra foto e metri. */
class Plane private constructor(
    private val lens: Lens,
    private val fwd: DoubleArray,
    private val inv: DoubleArray,
    val focal: FocalSource,
) {
    var sx = 1.0; private set
    var sy = 1.0; private set
    /** C'è almeno una misura nota. */
    var scaled = false; private set
    /** Le misure coprono due direzioni: il rapporto larghezza/altezza è misurato, non stimato. */
    var twoDirections = false; private set
    private val side: Double

    init {
        val c = Geom.mul(fwd, 0.5, 0.5)
        side = sign(Geom.mul(inv, c[0] / c[2], c[1] / c[2])[2])
    }

    private fun toUnit(p: P): P? {
        val u = lens.undistort(p)
        val r = Geom.mul(inv, u.x, u.y)
        // Segno di w: positivo dalla parte della facciata, negativo oltre l'orizzonte.
        return if (r[2] * side > 1e-9) P(r[0] / r[2], r[1] / r[2]) else null
    }

    /** Dalla foto (pixel) al piano della facciata (metri, y verso il basso). */
    fun toMetric(p: P): P? = toUnit(p)?.let { P(it.x * sx, it.y * sy) }

    fun toPhoto(m: P): P? {
        val r = Geom.mul(fwd, m.x / sx, m.y / sy)
        return if (r[2] <= 1e-9) null else lens.distort(P(r[0] / r[2], r[1] / r[2]))
    }

    /** Quanti metri copre un pixel della foto intorno al punto (il lato peggiore). */
    fun resolution(p: P): Double? {
        val c = toMetric(p) ?: return null
        val a = toMetric(P(p.x + 1, p.y)) ?: return null
        val b = toMetric(P(p.x, p.y + 1)) ?: return null
        return maxOf(Geom.dist(c, a), Geom.dist(c, b))
    }

    private fun scale(aspect: Double, refs: List<Ref>) {
        sx = aspect
        sy = 1.0
        class Row(val u: Double, val v: Double, val l: Double)
        val rows = refs.filter { it.len > 0 }.mapNotNull { r ->
            val a = toUnit(r.a) ?: return@mapNotNull null
            val b = toUnit(r.b) ?: return@mapNotNull null
            if (hypot(b.x - a.x, b.y - a.y) > 1e-9) Row(b.x - a.x, b.y - a.y, r.len) else null
        }
        if (rows.isEmpty()) return
        scaled = true
        // Con misure in direzioni diverse si ricavano le due scale: L² = sx²·du² + sy²·dv².
        val dirs = rows.map { val x = aspect * it.u; val n = x * x + it.v * it.v; P(x * x / n, it.v * it.v / n) }
        val independent = dirs.indices.any { i -> (i + 1 until dirs.size).any { j -> abs(dirs[i].x * dirs[j].y - dirs[i].y * dirs[j].x) > 0.25 } }
        if (independent) {
            var aa = 0.0; var ab = 0.0; var bb = 0.0; var ra = 0.0; var rb = 0.0
            for (r in rows) {
                val x = r.u * r.u / (r.l * r.l)
                val y = r.v * r.v / (r.l * r.l)
                aa += x * x; ab += x * y; bb += y * y; ra += x; rb += y
            }
            val det = aa * bb - ab * ab
            val x2 = (ra * bb - rb * ab) / det
            val y2 = (rb * aa - ra * ab) / det
            if (x2 > 0 && y2 > 0 && x2.isFinite() && y2.isFinite()) {
                sx = sqrt(x2)
                sy = sqrt(y2)
                twoDirections = true
                return
            }
        }
        // Una sola direzione: il rapporto tra i lati resta quello stimato dalla prospettiva.
        val s = rows.sumOf { it.l / hypot(aspect * it.u, it.v) } / rows.size
        sx = aspect * s
        sy = s
    }

    companion object {
        fun of(w: Double, h: Double, k: Double, focal35: Double?, quad: List<P>, refs: List<Ref>): Plane? {
            if (!Geom.isConvex(quad)) return null
            val lens = Lens(w, h, k)
            val fwd = Geom.squareToQuad(quad.map { lens.undistort(it) }) ?: return null
            val inv = Geom.inverse(fwd) ?: return null
            val (aspect, src) = aspect(fwd, w, h, focal35)
            return Plane(lens, fwd, inv, src).apply { scale(aspect, refs) }
        }

        /** Rapporto larghezza/altezza reale del rettangolo, ricavato dalla prospettiva e dalla focale. */
        private fun aspect(h: DoubleArray, w: Double, hh: Double, focal35: Double?): Pair<Double, FocalSource> {
            val cx = w / 2
            val cy = hh / 2
            val diag = hypot(w, hh)
            val a = doubleArrayOf(h[0] - cx * h[6], h[3] - cy * h[6], h[6])
            val b = doubleArrayOf(h[1] - cx * h[7], h[4] - cy * h[7], h[7])
            fun norm(v: DoubleArray, f: Double) = sqrt((v[0] * v[0] + v[1] * v[1]) / (f * f) + v[2] * v[2])
            fun ratio(f: Double) = norm(a, f) / norm(b, f)
            if (focal35 != null && focal35 in 8.0..600.0) return ratio(focal35 / 43.2666 * diag) to FocalSource.EXIF
            // Se la prospettiva è marcata in entrambe le direzioni, la focale si ricava dalla foto.
            if (abs(a[2]) > 0.08 && abs(b[2]) > 0.08) {
                val f = sqrt(-(a[0] * b[0] + a[1] * b[1]) / (a[2] * b[2]))
                if (f.isFinite() && f >= 0.4 * diag && f < 4.0 * diag) return ratio(f) to FocalSource.PERSPECTIVE
            }
            return ratio(0.6 * diag) to FocalSource.ASSUMED
        }
    }
}

object Geom {
    fun mul(m: DoubleArray, x: Double, y: Double) =
        doubleArrayOf(m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5], m[6] * x + m[7] * y + m[8])

    fun inverse(m: DoubleArray): DoubleArray? {
        val a = m[0]; val b = m[1]; val c = m[2]; val d = m[3]; val e = m[4]; val f = m[5]; val g = m[6]; val h = m[7]; val i = m[8]
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        if (abs(det) < 1e-9 || !det.isFinite()) return null
        return doubleArrayOf(e * i - f * h, c * h - b * i, b * f - c * e, f * g - d * i, a * i - c * g, c * d - a * f, d * h - e * g, b * g - a * h, a * e - b * d)
            .also { r -> for (n in r.indices) r[n] /= det }
    }

    /** Omografia che porta il quadrato unitario sui quattro punti. */
    fun squareToQuad(q: List<P>): DoubleArray? {
        val (p0, p1, p2, p3) = q
        val dx1 = p1.x - p2.x; val dy1 = p1.y - p2.y
        val dx2 = p3.x - p2.x; val dy2 = p3.y - p2.y
        val sx = p0.x - p1.x + p2.x - p3.x
        val sy = p0.y - p1.y + p2.y - p3.y
        val den = dx1 * dy2 - dx2 * dy1
        if (abs(den) < 1e-9) return null
        val g = (sx * dy2 - dx2 * sy) / den
        val h = (dx1 * sy - sx * dy1) / den
        return doubleArrayOf(p1.x - p0.x + g * p1.x, p3.x - p0.x + h * p3.x, p0.x, p1.y - p0.y + g * p1.y, p3.y - p0.y + h * p3.y, p0.y, g, h, 1.0)
    }

    /** Alto-sinistra, alto-destra, basso-destra, basso-sinistra. */
    fun orderQuad(q: List<P>): List<P> {
        val c = centroid(q)
        val v = q.sortedBy { atan2(it.y - c.y, it.x - c.x) }
        val start = v.indices.minByOrNull { v[it].x + v[it].y } ?: 0
        return List(4) { v[(start + it) % 4] }
    }

    fun isConvex(q: List<P>): Boolean {
        if (q.size != 4) return false
        var s = 0.0
        for (i in 0..3) {
            val a = q[i]; val b = q[(i + 1) % 4]; val c = q[(i + 2) % 4]
            val ux = b.x - a.x; val uy = b.y - a.y; val vx = c.x - b.x; val vy = c.y - b.y
            val cr = ux * vy - uy * vx
            if (abs(cr) < 1e-3 * hypot(ux, uy) * hypot(vx, vy) + 1e-9 || cr * s < 0) return false
            s = cr
        }
        return true
    }

    fun dist(a: P, b: P) = hypot(a.x - b.x, a.y - b.y)
    fun area(p: List<P>) = abs(p.indices.sumOf { val a = p[it]; val b = p[(it + 1) % p.size]; a.x * b.y - b.x * a.y }) / 2
    fun perimeter(p: List<P>) = p.indices.sumOf { dist(p[it], p[(it + 1) % p.size]) }
    fun centroid(p: List<P>) = P(p.sumOf { it.x } / p.size, p.sumOf { it.y } / p.size)

    fun contains(poly: List<P>, p: P): Boolean {
        var inside = false
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        }
        return inside
    }

    /** Due lati del poligono si incrociano: la superficie calcolata non avrebbe senso. */
    fun selfIntersects(p: List<P>): Boolean {
        val n = p.size
        fun side(a: P, b: P, c: P) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        for (i in 0 until n) for (j in i + 2 until n) {
            if (i == 0 && j == n - 1) continue
            val a = p[i]; val b = p[(i + 1) % n]; val c = p[j]; val d = p[(j + 1) % n]
            if (side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0) return true
        }
        return false
    }

    /** Rettangolo parallelo agli assi della facciata, dati due vertici opposti in metri. */
    fun rect(pl: Plane, a: P, b: P): List<P>? {
        val x0 = minOf(a.x, b.x); val x1 = maxOf(a.x, b.x); val y0 = minOf(a.y, b.y); val y1 = maxOf(a.y, b.y)
        return listOf(P(x0, y0), P(x1, y0), P(x1, y1), P(x0, y1)).map { pl.toPhoto(it) ?: return null }
    }
}
