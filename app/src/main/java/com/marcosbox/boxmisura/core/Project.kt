package com.marcosbox.boxmisura.core

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class Kind(private val it: String, private val en: String, private val its: String, private val ens: String, val rgb: Int, val layer: String) {
    FACADE("Facciata", "Facade", "Facciate", "Facades", 0xFF8A1F, "FACCIATA"),
    WINDOW("Finestra", "Window", "Finestre", "Windows", 0x5A9CFF, "FINESTRE"),
    DOOR("Porta", "Door", "Porte", "Doors", 0x3FC15E, "PORTE"),
    OPENING("Altra apertura", "Other opening", "Altre aperture", "Other openings", 0x2FC4C4, "APERTURE"),
    BALCONY("Balcone", "Balcony", "Balconi", "Balconies", 0xC97BFF, "BALCONI"),
    DETAIL("Altro elemento", "Other element", "Altri elementi", "Other elements", 0xF5D04A, "ALTRO");

    val label get() = tr(it, en)
    val plural get() = tr(its, ens)
    val color get() = 0xFF000000.toInt() or rgb
    /** Si toglie dalla superficie della facciata. */
    val isOpening get() = this == WINDOW || this == DOOR || this == OPENING
}

enum class Shape { RECT, POLY, LINE }

/** Misura presa sul posto: due punti della foto e la distanza reale in metri. */
data class Ref(val a: P, val b: P, val len: Double)

/** Elemento disegnato: i vertici sono in pixel della foto originale, la sporgenza in metri. */
data class Item(val kind: Kind, val name: String, val shape: Shape, val pts: List<P>, val depth: Double = 0.0)

/** Misure di un elemento, in metri. [length] è il perimetro, o la lunghezza per le distanze. */
class Measure(val width: Double, val height: Double, val area: Double, val length: Double, val pts: List<P>, val crossed: Boolean)

/** [reveals]: spallette e architravi delle aperture detratte. [edges]: contorno di tutte le aperture, in metri. */
class Totals(
    val gross: Double, val openings: Double, val deducted: Double, val outside: Int, val byKind: List<Triple<Kind, Int, Double>>,
    val reveals: Double, val edges: Double, val count: Int, val net: Double = maxOf(0.0, gross - deducted),
) {
    operator fun plus(o: Totals) = Totals(gross + o.gross, openings + o.openings, deducted + o.deducted, outside + o.outside, emptyList(), reveals + o.reveals, edges + o.edges, count + o.count, net + o.net)

    companion object { val ZERO = Totals(0.0, 0.0, 0.0, 0, emptyList(), 0.0, 0.0, 0) }
}

/** Un prospetto: una foto con piano, misure ed elementi. Il JSON è lo stesso di `project.rs` nella versione per computer. */
data class Project(
    val name: String,
    val photo: String,
    val width: Int,
    val height: Int,
    val focal35: Double? = null,
    val lens: Double = 0.0,
    /** Distanza di scatto in metri: serve per correggere sporgenze e rientranze. */
    val distance: Double = 0.0,
    /** Le aperture più piccole di questa superficie non si detraggono (vuoto per pieno). */
    val minOpening: Double = 0.0,
    /** Profondità delle spallette in metri: 0 = non si contano. */
    val reveal: Double = 0.0,
    val plane: List<P>? = null,
    val refs: List<Ref> = emptyList(),
    val items: List<Item> = emptyList(),
) {
    fun solve(): Plane? = plane?.let { Plane.of(width.toDouble(), height.toDouble(), lens, focal35, it, refs) }

    private fun depthFactor(depth: Double) = if (distance > 0 && depth < distance) (distance - depth) / distance else 1.0

    fun measure(plane: Plane, it: Item): Measure? {
        if (!plane.scaled) return null
        val raw = it.pts.map { p -> plane.toMetric(p) ?: return null }
        val c = Geom.centroid(raw)
        val f = depthFactor(it.depth)
        val m = raw.map { p -> P(c.x + (p.x - c.x) * f, c.y + (p.y - c.y) * f) }
        val rect = it.shape == Shape.RECT && m.size == 4
        val line = it.shape == Shape.LINE
        return Measure(
            width = if (rect) (Geom.dist(m[0], m[1]) + Geom.dist(m[3], m[2])) / 2 else m.maxOf { p -> p.x } - m.minOf { p -> p.x },
            height = if (rect) (Geom.dist(m[0], m[3]) + Geom.dist(m[1], m[2])) / 2 else m.maxOf { p -> p.y } - m.minOf { p -> p.y },
            area = if (line) 0.0 else Geom.area(m),
            length = if (line) Geom.dist(m[0], m[1]) else Geom.perimeter(m),
            pts = m,
            crossed = !line && Geom.selfIntersects(m),
        )
    }

    fun totals(plane: Plane): Totals {
        val all = items.filter { it.shape != Shape.LINE }.mapNotNull { i -> measure(plane, i)?.let { i to it } }
        val facades = all.filter { it.first.kind == Kind.FACADE }
        val openings = all.filter { it.first.kind.isOpening }.map { it.second }
        val deducted = openings.filter { it.area >= minOpening }
        return Totals(
            gross = facades.sumOf { it.second.area },
            openings = openings.sumOf { it.area },
            deducted = deducted.sumOf { it.area },
            outside = openings.count { o -> val c = Geom.centroid(o.pts); facades.none { Geom.contains(it.second.pts, c) } },
            byKind = Kind.values().mapNotNull { k -> all.filter { it.first.kind == k }.takeIf { it.isNotEmpty() }?.let { l -> Triple(k, l.size, l.sumOf { it.second.area }) } },
            // Due spallette e l'architrave. Con il vuoto per pieno le aperture non detratte le compensano già.
            reveals = deducted.sumOf { maxOf(0.0, it.length - it.width) } * reveal,
            edges = openings.sumOf { it.length },
            count = openings.size,
        )
    }

    /** Nome automatico: «Finestra 3». */
    fun nextName(kind: Kind, shape: Shape): String {
        val base = if (shape == Shape.LINE) tr("Distanza", "Distance") else kind.label
        return generateSequence(1) { it + 1 }.map { "$base $it" }.first { n -> items.none { it.name == n } }
    }

    private fun bounds(m: List<P>) = Rectify.Box(P(m.minOf { it.x }, m.minOf { it.y }), P(m.maxOf { it.x }, m.maxOf { it.y }))
    private fun metric(plane: Plane, i: Item): List<P>? = i.pts.map { plane.toMetric(it) ?: return null }

    /**
     * Copie dell'elemento su righe e colonne: il segno del passo (metri) indica la direzione.
     * Salta quelle che uscirebbero dalla foto o coprirebbero un elemento dello stesso tipo già presente.
     */
    fun repeat(plane: Plane, index: Int, nx: Int, dx: Double, ny: Int, dy: Double): List<Item> {
        val it = items.getOrNull(index) ?: return emptyList()
        val m = metric(plane, it) ?: return emptyList()
        val taken = items.filter { o -> o.kind == it.kind && o.shape == it.shape }.mapNotNull { o -> metric(plane, o) }.map { o -> bounds(o) }.toMutableList()
        fun covers(a: Rectify.Box, b: Rectify.Box): Boolean {
            val i = maxOf(0.0, minOf(a.hi.x, b.hi.x) - maxOf(a.lo.x, b.lo.x)) * maxOf(0.0, minOf(a.hi.y, b.hi.y) - maxOf(a.lo.y, b.lo.y))
            fun area(q: Rectify.Box) = (q.hi.x - q.lo.x) * (q.hi.y - q.lo.y)
            return i > 0.3 * minOf(area(a), area(b))
        }
        val out = ArrayList<Item>()
        for (r in 0..ny) for (c in 0..nx) {
            if ((r == 0 && c == 0) || (c > 0 && dx == 0.0) || (r > 0 && dy == 0.0)) continue
            val moved = m.map { p -> P(p.x + dx * c, p.y + dy * r) }
            val b = bounds(moved)
            if (it.shape != Shape.LINE && taken.any { t -> covers(t, b) }) continue
            val pts = moved.mapNotNull { p -> plane.toPhoto(p) }
            if (pts.size != m.size || pts.any { p -> p.x < 0 || p.y < 0 || p.x > width || p.y > height }) continue
            taken += b
            out += it.copy(pts = pts)
        }
        return out
    }

    /** Passo consigliato per le copie: la distanza dall'elemento uguale più vicino, in riga e in colonna. */
    fun pitch(plane: Plane, index: Int): Pair<Double, Double>? {
        val it = items.getOrNull(index) ?: return null
        val m = measure(plane, it) ?: return null
        val c = Geom.centroid(metric(plane, it) ?: return null)
        val near = items.filterIndexed { i, o -> i != index && o.kind == it.kind && o.shape == it.shape }.mapNotNull { o -> metric(plane, o) }
            .map { o -> Geom.centroid(o).let { q -> P(abs(q.x - c.x), abs(q.y - c.y)) } }
        val dx = near.filter { q -> q.y < m.height * 0.5 && q.x > m.width * 0.8 }.minOfOrNull { q -> q.x } ?: maxOf(0.2, m.width * 2)
        val dy = near.filter { q -> q.x < m.width * 0.5 && q.y > m.height * 0.8 }.minOfOrNull { q -> q.y } ?: maxOf(0.2, m.height * 2)
        return Math.round(dx * 100) / 100.0 to Math.round(dy * 100) / 100.0
    }

    fun toJson(): JSONObject {
        fun p(v: P) = JSONArray().put(v.x).put(v.y)
        fun list(v: List<P>) = JSONArray().also { a -> v.forEach { a.put(p(it)) } }
        return JSONObject().apply {
            put("format", 1)
            put("name", name)
            put("photo", photo)
            put("width", width)
            put("height", height)
            put("focal35", focal35 ?: JSONObject.NULL)
            put("lens", lens)
            put("distance", distance)
            put("min_opening", minOpening)
            put("reveal", reveal)
            put("plane", plane?.let { list(it) } ?: JSONObject.NULL)
            put("refs", JSONArray().also { a -> refs.forEach { a.put(JSONObject().put("a", p(it.a)).put("b", p(it.b)).put("len", it.len)) } })
            put("items", JSONArray().also { a ->
                items.forEach { a.put(JSONObject().put("kind", it.kind.name.lowercase()).put("name", it.name).put("shape", it.shape.name.lowercase()).put("pts", list(it.pts)).put("depth", it.depth)) }
            })
        }
    }

    companion object {
        /** Lancia un'eccezione se non è un prospetto valido. */
        fun fromJson(o: JSONObject): Project {
            fun p(a: JSONArray) = P(a.getDouble(0), a.getDouble(1)).also { require(it.x.isFinite() && it.y.isFinite()) }
            fun list(a: JSONArray) = List(a.length()) { p(a.getJSONArray(it)) }
            fun <T> JSONArray?.objects(f: (JSONObject) -> T) = List(this?.length() ?: 0) { f(this!!.getJSONObject(it)) }
            return Project(
                name = o.getString("name"),
                photo = o.getString("photo"),
                width = o.getInt("width").also { require(it > 0) },
                height = o.getInt("height").also { require(it > 0) },
                focal35 = if (o.isNull("focal35")) null else o.getDouble("focal35"),
                lens = o.optDouble("lens", 0.0),
                distance = o.optDouble("distance", 0.0),
                minOpening = o.optDouble("min_opening", 0.0),
                reveal = o.optDouble("reveal", 0.0),
                plane = if (o.isNull("plane")) null else list(o.getJSONArray("plane")).also { require(it.size == 4) },
                refs = o.optJSONArray("refs").objects { Ref(p(it.getJSONArray("a")), p(it.getJSONArray("b")), it.getDouble("len")) },
                items = o.optJSONArray("items").objects {
                    Item(Kind.valueOf(it.getString("kind").uppercase()), it.getString("name"), Shape.valueOf(it.getString("shape").uppercase()), list(it.getJSONArray("pts")), it.optDouble("depth", 0.0))
                }.filter { when (it.shape) { Shape.RECT -> it.pts.size == 4; Shape.POLY -> it.pts.size >= 3; Shape.LINE -> it.pts.size == 2 } },
            )
        }
    }
}
