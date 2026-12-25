package com.marcosbox.boxmisura.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Elemento proposto dal riconoscimento automatico, in metri sul piano della facciata. */
class Found(val kind: Kind, val score: Double, val lo: P, val hi: P)

/** Riconoscimento di finestre, porte e balconi sulla foto raddrizzata. */
object Detect {
    /** Sotto questo punteggio le proposte sono quasi sempre sbagliate. */
    const val MIN_SCORE = 0.15
    /** Soglia iniziale: il miglior compromesso sulle facciate di prova. */
    const val DEFAULT_SCORE = 0.42
    private const val AREA = 768.0 * 640.0
    private const val MAX_SIDE = 1280
    /** Lato dell'immagine su cui si rifiniscono i bordi. */
    private const val FINE = 1024
    /** Altezza minima di una porta e distanza massima dalla base della facciata, in metri. */
    private const val DOOR_HEIGHT = 1.8
    private const val GROUND = 0.35
    private val KINDS = arrayOf(Kind.WINDOW, Kind.DOOR, Kind.BALCONY)

    /** Zona da esaminare: la facciata disegnata oppure il rettangolo di riferimento, con un margine. */
    fun area(p: Project, plane: Plane): Rectify.Box? {
        val facades = p.items.filter { it.kind == Kind.FACADE && it.shape != Shape.LINE }
        val m = (if (facades.isEmpty()) p.plane.orEmpty() else facades.flatMap { it.pts }).mapNotNull { plane.toMetric(it) }
        if (m.size < 3) return null
        val x0 = m.minOf { it.x }; val x1 = m.maxOf { it.x }; val y0 = m.minOf { it.y }; val y1 = m.maxOf { it.y }
        val g = max(x1 - x0, y1 - y0) * 0.06
        return Rectify.Box(P(x0 - g, y0 - g), P(x1 + g, y1 + g))
    }

    fun side(w: Double, h: Double): Int = min(MAX_SIDE.toDouble(), sqrt(AREA * max(w, h) / min(w, h))).roundToInt()

    /** Riduce la foto raddrizzata facendo la media dei pixel, come nelle immagini usate per l'addestramento. */
    fun input(r: Rectified, side: Int): Triple<Maps, Double, IntArray> {
        val k = min(1.0, side.toDouble() / max(r.width, r.height))
        val w = max(32, (r.width * k).roundToInt())
        val h = max(32, (r.height * k).roundToInt())
        val m = Maps(3, (h + 31) / 32 * 32, (w + 31) / 32 * 32)
        val fx = r.width.toDouble() / w
        val fy = r.height.toDouble() / h
        val n = m.h * m.w
        for (c in 0..2) for (i in 0 until n) m.v[c * n + i] = -MEAN[c] / STD[c]
        for (y in 0 until h) {
            val y0 = y * fy; val y1 = min(r.height.toDouble(), (y + 1) * fy)
            for (x in 0 until w) {
                val x0 = x * fx; val x1 = min(r.width.toDouble(), (x + 1) * fx)
                var a = 0.0; var b = 0.0; var c = 0.0; var t = 0.0
                var j = y0.toInt()
                while (j < y1 && j < r.height) {
                    val wy = min(y1, j + 1.0) - max(y0, j.toDouble())
                    var i = x0.toInt()
                    while (i < x1 && i < r.width) {
                        val q = wy * (min(x1, i + 1.0) - max(x0, i.toDouble()))
                        val v = r.pixels[j * r.width + i]
                        a += q * (v shr 16 and 255); b += q * (v shr 8 and 255); c += q * (v and 255); t += q
                        i++
                    }
                    j++
                }
                val o = y * m.w + x
                if (t > 0) {
                    m.v[o] = ((a / t / 255 - MEAN[0]) / STD[0]).toFloat()
                    m.v[n + o] = ((b / t / 255 - MEAN[1]) / STD[1]).toFloat()
                    m.v[2 * n + o] = ((c / t / 255 - MEAN[2]) / STD[2]).toFloat()
                }
            }
        }
        return Triple(m, k, intArrayOf(w, h))
    }

    class Hit(val c: Int, val s: Double, val x0: Double, val y0: Double, val x1: Double, val y1: Double)

    private fun iou(a: Hit, b: Hit): Double {
        val i = max(0.0, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0.0, min(a.y1, b.y1) - max(a.y0, b.y0))
        return i / ((a.x1 - a.x0) * (a.y1 - a.y0) + (b.x1 - b.x0) * (b.y1 - b.y0) - i + 1e-9)
    }

    /** Dai massimi della mappa ai rettangoli, in pixel dell'immagine data alla rete. */
    fun decode(classes: Maps, sides: Maps, min: Double = MIN_SCORE): List<Hit> {
        val h = classes.h; val w = classes.w; val n = h * w
        val hits = ArrayList<Hit>()
        val logit = kotlin.math.ln(min / (1 - min)).toFloat()
        for (c in 0 until classes.c) for (y in 0 until h) for (x in 0 until w) {
            val v = classes.v[c * n + y * w + x]
            if (v <= logit) continue
            var peak = true
            for (dy in -1..1) for (dx in -1..1) {
                val yy = y + dy; val xx = x + dx
                if (yy in 0 until h && xx in 0 until w && classes.v[c * n + yy * w + xx] > v) peak = false
            }
            if (!peak) continue
            val g = if (KINDS[c] == Kind.BALCONY) 4 else 0
            fun d(i: Int) = exp(sides.v[(g + i) * n + y * w + x].coerceIn(-4f, 6f).toDouble())
            hits += Hit(c, 1 / (1 + exp(-v.toDouble())), (x + 0.5 - d(0)) * 4, (y + 0.5 - d(1)) * 4, (x + 0.5 + d(2)) * 4, (y + 0.5 + d(3)) * 4)
        }
        // Finestre e porte si escludono a vicenda, mentre un balcone può stare davanti a una finestra.
        val keep = ArrayList<Hit>()
        for (a in hits.sortedByDescending { it.s }) if (keep.none { (it.c == 2) == (a.c == 2) && iou(it, a) > 0.45 }) keep += a
        return keep
    }

    /**
     * Porta ogni lato sullo spigolo più netto lì vicino: la rete da sola è meno precisa sui bordi.
     * [m] è l'immagine più dettagliata (solo la parte [size] è foto), [b] è nelle sue coordinate.
     */
    private fun snap(m: Maps, size: IntArray, b: DoubleArray) {
        val n = m.h * m.w
        val wh = doubleArrayOf(b[2] - b[0], b[3] - b[1])
        val old = b.copyOf()
        for (s in 0..3) {
            // Lungo «ax» si sposta il lato, lungo «al» si fa la media.
            val ax = s % 2; val al = 1 - ax
            val len = wh[ax]; val c = old[s]
            val r = max(2.0, 0.09 * len)
            val lo = max(1.0, floor(c - r)).toInt()
            val hi = min(size[ax] - 1.0, ceil(c + r)).toInt()
            val a = max(0.0, old[al] + 0.12 * wh[al]).toInt()
            val z = min(max(0.0, old[al + 2] - 0.12 * wh[al]).toInt() + 1, size[al])
            if (hi < lo + 3 || z < a + 4) continue
            // Colore medio di ogni riga di pixel parallela al lato.
            val raw = Array(hi - lo + 6) { q ->
                val i = (lo - 3 + q).coerceIn(0, size[ax] - 1)
                DoubleArray(3) { ch ->
                    var t = 0.0
                    for (j in a until z) t += m.v[ch * n + if (ax == 0) j * m.w + i else i * m.w + j]
                    t / (z - a) * STD[ch] * 255
                }
            }
            fun smooth(i: Int, ch: Int): Double { var t = 0.0; for (k in 0..4) t += BLUR[k] * raw[i + k - 2][ch]; return t }
            val step = DoubleArray(hi - lo + 1) { i -> (0..2).sumOf { ch -> abs(smooth(i + 3, ch) - smooth(i + 2, ch)) } }
            val score = DoubleArray(step.size) { i -> val d = lo + i - c; step[i] * exp(-d * d / (2 * (0.045 * len) * (0.045 * len) + 0.5)) }
            val j = score.indices.maxByOrNull { score[it] } ?: continue
            if (step[j] < 8) continue
            var o = 0.0
            if (j > 0 && j + 1 < score.size) {
                val q = score[j - 1] - 2 * score[j] + score[j + 1]
                if (q < 0) o = (0.5 * (score[j - 1] - score[j + 1]) / q).coerceIn(-0.5, 0.5)
            }
            b[s] = lo + j + o
        }
    }

    /** [r] è la foto raddrizzata della zona [area]. */
    fun find(net: Net, r: Rectified, p: Project, plane: Plane): List<Found> {
        val (m, k) = input(r, side(r.width.toDouble(), r.height.toDouble()))
        val (classes, sides) = net.run(m)
        // I bordi si rifiniscono su un'immagine più dettagliata.
        val (fine, kf, size) = input(r, FINE)
        val s = r.metresPerPixel / kf
        val facades = p.items.filter { it.kind == Kind.FACADE && it.shape != Shape.LINE }.map { i -> i.pts.mapNotNull { plane.toMetric(it) } }
        val old = p.items.filter { it.kind != Kind.FACADE && it.shape != Shape.LINE }.mapNotNull { i ->
            i.pts.mapNotNull { plane.toMetric(it) }.takeIf { it.isNotEmpty() }?.let { q -> Hit(if (i.kind == Kind.BALCONY) 2 else 0, 1.0, q.minOf { it.x }, q.minOf { it.y }, q.maxOf { it.x }, q.maxOf { it.y }) }
        }
        return decode(classes, sides).map {
            val q = doubleArrayOf(it.x0, it.y0, it.x1, it.y1).also { v -> for (i in 0..3) v[i] *= kf / k }
            if (it.c != 2) snap(fine, size, q)
            Hit(it.c, it.s, r.origin.x + q[0] * s, r.origin.y + q[1] * s, r.origin.x + q[2] * s, r.origin.y + q[3] * s)
        }.filter { a ->
            val c = P((a.x0 + a.x1) / 2, (a.y0 + a.y1) / 2)
            // Solo sulla facciata, se è disegnata, e mai sopra un elemento già presente.
            (facades.isEmpty() || facades.any { Geom.contains(it, c) }) && old.none { (it.c == 2) == (a.c == 2) && iou(it, a) > 0.3 }
        }.map {
            val c = P((it.x0 + it.x1) / 2, (it.y0 + it.y1) / 2)
            // Un'apertura alta come una porta che arriva a terra è una porta, anche se assomiglia a una finestra.
            val ground = facades.any { f -> Geom.contains(f, c) && abs(f.maxOf { p -> p.y } - it.y1) < GROUND }
            Found(if (it.c == 0 && ground && it.y1 - it.y0 > DOOR_HEIGHT) Kind.DOOR else KINDS[it.c], it.s, P(it.x0, it.y0), P(it.x1, it.y1))
        }
    }

    private val BLUR = doubleArrayOf(0.022, 0.2285, 0.499, 0.2285, 0.022)
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)
}
