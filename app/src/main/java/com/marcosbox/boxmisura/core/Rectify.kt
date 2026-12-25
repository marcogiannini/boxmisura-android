package com.marcosbox.boxmisura.core

import kotlin.concurrent.thread
import kotlin.math.ceil

/** Fotopiano: la foto raddrizzata, in cui ogni pixel copre la stessa misura reale. */
class Rectified(val pixels: IntArray, val width: Int, val height: Int, val origin: P, val metresPerPixel: Double)

object Rectify {
    class Box(val lo: P, val hi: P)

    private fun box(m: List<P>, g: Double = 0.0) = Box(P(m.minOf { it.x } - g, m.minOf { it.y } - g), P(m.maxOf { it.x } + g, m.maxOf { it.y } + g))

    /** Zona intorno al rettangolo di riferimento e a tutti gli elementi, in metri. */
    fun extent(p: Project, plane: Plane): Box? {
        val quad = p.plane?.mapNotNull { plane.toMetric(it) }?.takeIf { it.isNotEmpty() } ?: return null
        val q = box(quad)
        // Fuori dal rettangolo si allarga al massimo del 40%: verso l'orizzonte la foto non serve più.
        val gx = (q.hi.x - q.lo.x) * 0.4
        val gy = (q.hi.y - q.lo.y) * 0.4
        val pts = ArrayList(quad)
        for (i in 0..40) for (j in 0..40) plane.toMetric(P(p.width * i / 40.0, p.height * j / 40.0))?.let {
            pts += P(it.x.coerceIn(q.lo.x - gx, q.hi.x + gx), it.y.coerceIn(q.lo.y - gy, q.hi.y + gy))
        }
        p.items.forEach { i -> i.pts.forEach { v -> plane.toMetric(v)?.let { pts += it } } }
        return box(pts).takeIf { it.lo.x < it.hi.x && it.lo.y < it.hi.y }
    }

    /** Solo gli elementi disegnati, con un margine: serve per l'esportazione. */
    fun itemsExtent(p: Project, plane: Plane): Box? {
        val m = p.items.flatMap { it.pts }.mapNotNull { plane.toMetric(it) }
        if (m.isEmpty()) return extent(p, plane)
        val b = box(m)
        return box(m, maxOf(b.hi.x - b.lo.x, b.hi.y - b.lo.y, 1e-6) * 0.05)
    }

    /** [src] è la foto in ARGB, eventualmente ridotta rispetto all'originale. */
    fun render(src: IntArray, sw: Int, sh: Int, p: Project, plane: Plane, b: Box, maxSide: Int): Rectified {
        val w = b.hi.x - b.lo.x
        val h = b.hi.y - b.lo.y
        val fx = sw.toDouble() / p.width
        val fy = sh.toDouble() / p.height
        // Mai più fitto della foto: non aggiungerebbe dettaglio.
        val native = p.plane.orEmpty().mapNotNull { plane.resolution(it) }.minOrNull()?.let { it * 0.7 / fx } ?: 0.0
        val mpp = maxOf(maxOf(w, h) / maxSide, minOf(native, maxOf(w, h) / 64))
        val iw = ceil(w / mpp).toInt().coerceIn(1, maxSide)
        val ih = ceil(h / mpp).toInt().coerceIn(1, maxSide)
        val out = IntArray(iw * ih)
        val n = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        List(n) { t ->
            thread {
                for (y in ih * t / n until ih * (t + 1) / n) for (x in 0 until iw) {
                    val q = plane.toPhoto(P(b.lo.x + (x + 0.5) * mpp, b.lo.y + (y + 0.5) * mpp)) ?: continue
                    out[y * iw + x] = sample(src, sw, sh, q.x * fx, q.y * fy)
                }
            }
        }.forEach { it.join() }
        return Rectified(out, iw, ih, b.lo, mpp)
    }

    /** Colore interpolato tra i quattro pixel vicini; trasparente fuori dalla foto. */
    private fun sample(s: IntArray, w: Int, h: Int, px: Double, py: Double): Int {
        if (px < 0 || py < 0 || px > w || py > h) return 0
        val x = (px - 0.5).coerceIn(0.0, w - 1.0)
        val y = (py - 0.5).coerceIn(0.0, h - 1.0)
        val x0 = x.toInt(); val y0 = y.toInt()
        val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
        val fx = ((x - x0) * 256).toInt(); val fy = ((y - y0) * 256).toInt()
        val a = s[y0 * w + x0]; val b = s[y0 * w + x1]; val c = s[y1 * w + x0]; val d = s[y1 * w + x1]
        var o = 0xFF
        for (k in intArrayOf(16, 8, 0)) {
            val t = (a shr k and 255) * (256 - fx) + (b shr k and 255) * fx
            val u = (c shr k and 255) * (256 - fx) + (d shr k and 255) * fx
            o = (o shl 8) or ((t * (256 - fy) + u * fy + 32768) shr 16)
        }
        return o
    }
}
