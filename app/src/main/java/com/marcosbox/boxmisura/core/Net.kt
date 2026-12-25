package com.marcosbox.boxmisura.core

import java.io.DataInputStream
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Immagine a più canali: un piano di [h] x [w] numeri per canale, uno di seguito all'altro. */
class Maps(val c: Int, val h: Int, val w: Int, val v: FloatArray = FloatArray(c * h * w))

/**
 * La rete che riconosce gli elementi: MobileNetV2 con una piramide leggera, eseguita sul telefono senza librerie.
 * I pesi sono in `assets/riconoscimento.bin`, creato da `tools/riconoscimento/esporta.py`.
 */
class Net(input: InputStream) {
    /** Convoluzione con la normalizzazione già incorporata; [act] applica il taglio tra 0 e 6. */
    private class Conv(val i: Int, val o: Int, val k: Int, val stride: Int, val depthwise: Boolean, val act: Boolean, val w: FloatArray, val b: FloatArray)

    private val layers: List<Conv>

    init {
        val d = DataInputStream(input.buffered(1 shl 16))
        require(d.readInt() == MAGIC) { "modello" }
        layers = List(d.readInt()) {
            val i = d.readInt(); val o = d.readInt(); val k = d.readByte().toInt(); val s = d.readByte().toInt()
            val dw = d.readBoolean(); val act = d.readBoolean()
            val scale = FloatArray(o) { d.readFloat() }
            val bias = FloatArray(o) { d.readFloat() }
            val per = (if (dw) 1 else i) * k * k
            val raw = ByteArray(o * per).also { d.readFully(it) }
            Conv(i, o, k, s, dw, act, FloatArray(raw.size) { raw[it] * scale[it / per] }, bias)
        }
    }

    /** Restituisce la mappa delle classi e quella delle distanze dai lati, a un quarto della dimensione di [x]. */
    fun run(x: Maps): Pair<Maps, Maps> {
        require(x.w % 32 == 0 && x.h % 32 == 0)
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            var n = 0
            fun next() = layers[n++]
            fun conv(a: Maps) = conv(pool, threads, a, next())
            fun separable(a: Maps) = conv(conv(a))
            var t = conv(conv(conv(x)))
            val taps = ArrayList<Maps>()
            for (block in 2..17) {
                val expand = next(); val depth = next(); val project = next()
                val r = conv(pool, threads, inverted(pool, threads, t, expand, depth), project)
                if (depth.stride == 1 && r.c == t.c) add(r, t)
                t = r
                if (block == 3 || block == 6 || block == 13) taps += t
            }
            // Nel file seguono le riduzioni di 1/32, 1/16, 1/8 e 1/4.
            val side = List(4) { i -> conv(if (i == 0) t else taps[3 - i]) }
            var p = separable(side[0])
            for (i in 1..3) p = separable(up(p).also { add(it, side[i]) })
            val classes = conv(separable(p))
            return classes to conv(separable(separable(p)))
        } finally {
            pool.shutdownNow()
        }
    }

    private fun parallel(pool: ExecutorService, threads: Int, n: Int, f: (Int, Int) -> Unit) {
        val parts = minOf(threads * 2, n)
        pool.invokeAll(List(parts) { t -> Callable { f(n * t / parts, n * (t + 1) / parts) } }).forEach { it.get() }
    }

    private fun add(a: Maps, b: Maps) { val x = a.v; val y = b.v; for (i in x.indices) x[i] += y[i] }

    private fun up(a: Maps): Maps {
        val r = Maps(a.c, a.h * 2, a.w * 2)
        for (c in 0 until a.c) for (y in 0 until r.h) {
            val s = (c * a.h + y / 2) * a.w
            val d = (c * r.h + y) * r.w
            for (x in 0 until a.w) { val q = a.v[s + x]; r.v[d + 2 * x] = q; r.v[d + 2 * x + 1] = q }
        }
        return r
    }

    private fun conv(pool: ExecutorService, threads: Int, a: Maps, l: Conv): Maps {
        val h = (a.h + l.stride - 1) / l.stride
        val w = (a.w + l.stride - 1) / l.stride
        val r = Maps(l.o, h, w)
        parallel(pool, threads, l.o) { from, to ->
            for (o in from until to) {
                val at = o * h * w
                when {
                    l.depthwise -> depthwise(a.v, o * a.h * a.w, a.h, a.w, l, o, r.v, at)
                    l.k == 1 -> pointwise(a, l, o, r.v, at)
                    else -> for (i in 0 until l.i) window(a.v, i * a.h * a.w, a.h, a.w, l.w, (o * l.i + i) * 9, l.stride, r.v, at)
                }
                finish(r.v, at, h * w, l.b[o], l.act)
            }
        }
        return r
    }

    /** Espansione e convoluzione per canale insieme: così il piano espanso, molto grande, non va tenuto in memoria. */
    private fun inverted(pool: ExecutorService, threads: Int, a: Maps, e: Conv, l: Conv): Maps {
        val h = (a.h + l.stride - 1) / l.stride
        val w = (a.w + l.stride - 1) / l.stride
        val r = Maps(l.o, h, w)
        parallel(pool, threads, l.o) { from, to ->
            val tmp = FloatArray(a.h * a.w)
            for (o in from until to) {
                tmp.fill(0f)
                pointwise(a, e, o, tmp, 0)
                finish(tmp, 0, tmp.size, e.b[o], true)
                depthwise(tmp, 0, a.h, a.w, l, o, r.v, o * h * w)
                finish(r.v, o * h * w, h * w, l.b[o], l.act)
            }
        }
        return r
    }

    private fun finish(v: FloatArray, at: Int, n: Int, bias: Float, act: Boolean) {
        if (act) for (i in at until at + n) { val x = v[i] + bias; v[i] = if (x < 0f) 0f else if (x > 6f) 6f else x }
        else for (i in at until at + n) v[i] += bias
    }

    private fun pointwise(a: Maps, l: Conv, o: Int, out: FloatArray, at: Int) {
        val n = a.h * a.w
        val x = a.v
        var start = 0
        // A tratti brevi, che restano nella memoria veloce del processore.
        while (start < n) {
            val len = minOf(2048, n - start)
            var i = 0
            while (i + 4 <= l.i) {
                val q = o * l.i + i
                val w0 = l.w[q]; val w1 = l.w[q + 1]; val w2 = l.w[q + 2]; val w3 = l.w[q + 3]
                val p0 = i * n + start; val p1 = p0 + n; val p2 = p1 + n; val p3 = p2 + n
                val d = at + start
                for (k in 0 until len) out[d + k] += w0 * x[p0 + k] + w1 * x[p1 + k] + w2 * x[p2 + k] + w3 * x[p3 + k]
                i += 4
            }
            while (i < l.i) {
                val w0 = l.w[o * l.i + i]; val p0 = i * n + start; val d = at + start
                for (k in 0 until len) out[d + k] += w0 * x[p0 + k]
                i++
            }
            start += len
        }
    }

    private fun depthwise(x: FloatArray, from: Int, h: Int, w: Int, l: Conv, o: Int, out: FloatArray, at: Int) = window(x, from, h, w, l.w, o * 9, l.stride, out, at)

    /** Somma in [out] la convoluzione 3x3 di un piano, con un bordo di zeri. */
    private fun window(x: FloatArray, from: Int, h: Int, w: Int, k: FloatArray, kq: Int, stride: Int, out: FloatArray, at: Int) {
        val oh = (h + stride - 1) / stride
        val ow = (w + stride - 1) / stride
        for (dy in 0..2) {
            val a = k[kq + dy * 3]; val b = k[kq + dy * 3 + 1]; val c = k[kq + dy * 3 + 2]
            for (y in 0 until oh) {
                val sy = y * stride + dy - 1
                if (sy < 0 || sy >= h) continue
                val s = from + sy * w
                val d = at + y * ow
                out[d] += b * x[s] + if (w > 1) c * x[s + 1] else 0f
                val last = if ((ow - 1) * stride + 1 >= w) ow - 1 else ow
                if (stride == 1) for (i in 1 until last) out[d + i] += a * x[s + i - 1] + b * x[s + i] + c * x[s + i + 1]
                else for (i in 1 until last) { val p = s + i * 2; out[d + i] += a * x[p - 1] + b * x[p] + c * x[p + 1] }
                if (last < ow && last > 0) { val p = s + last * stride; out[d + last] += a * x[p - 1] + b * x[p] }
            }
        }
    }

    private companion object { const val MAGIC = 0x424F584D }
}
