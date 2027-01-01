package com.marcosbox.boxmisura.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.marcosbox.boxmisura.core.Export
import com.marcosbox.boxmisura.core.Geom
import com.marcosbox.boxmisura.core.Item
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.Lens
import com.marcosbox.boxmisura.core.P
import com.marcosbox.boxmisura.core.Plane
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.Rectified
import com.marcosbox.boxmisura.core.Shape
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.tr
import kotlin.math.hypot

enum class Step { PLANE, SCALE, ITEMS, RESULTS }
enum class Tool { SELECT, REFERENCE, RECT, POLY, LINE }

/**
 * La foto (o il fotopiano) con gli elementi disegnati sopra.
 *
 * Un dito: mette o trascina un punto, con la lente che mostra cosa c'è sotto il dito, oppure
 * sposta la foto. Due dita: ingrandisce e sposta.
 */
@SuppressLint("ViewConstructor")
class CanvasView(private val e: EditorActivity) : View(e) {
    private sealed class Drag {
        object Pan : Drag()
        object Place : Drag()
        class Corner(val i: Int) : Drag()
        class RefEnd(val i: Int, val b: Boolean) : Drag()
        class Vertex(val i: Int, val k: Int) : Drag()
        class Move(val i: Int) : Drag()
    }

    private class View2 { var cx = 0.0; var cy = 0.0; var zoom = 1.0; var fit = true }

    private val d = resources.displayMetrics.density
    private val views = arrayOf(View2(), View2())
    private val v get() = views[if (flat != null) 1 else 0]
    private val flat: Rectified? get() = if (e.flatView) e.flat else null
    private val project: Project get() = e.project
    private val plane: Plane? get() = e.plane

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14f * resources.displayMetrics.scaledDensity; typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD) }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val matrix = Matrix()

    private var drag: Drag? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var grabX = 0f
    private var grabY = 0f
    private var moved = false
    private var span = 0f
    /** Punto mostrato nella lente, in coordinate dello schermo. */
    private var focus: Pair<Float, Float>? = null

    init {
        contentDescription = tr("Foto della facciata", "Facade photo")
        isFocusable = true
    }

    fun refit() { views[1].fit = true; invalidate() }
    /** Un altro prospetto: si riparte dalla foto intera. */
    fun reset() { views.forEach { it.fit = true }; focus = null; invalidate() }

    // Conversioni tra foto, piano e schermo.
    private fun sx(x: Double) = (width / 2 + (x - v.cx) * v.zoom).toFloat()
    private fun sy(y: Double) = (height / 2 + (y - v.cy) * v.zoom).toFloat()
    private fun content(x: Float, y: Float) = P(v.cx + (x - width / 2) / v.zoom, v.cy + (y - height / 2) / v.zoom)
    private fun photo(x: Float, y: Float): P? = content(x, y).let { if (flat != null) plane?.toPhoto(it) else it }
    private fun screen(p: P): Pair<Float, Float>? {
        val q = if (flat != null) plane?.toMetric(p) ?: return null else p
        return sx(q.x) to sy(q.y)
    }

    /** Area dell'immagine mostrata, nelle unità della vista: pixel della foto o metri. */
    private fun bounds(): RectD {
        val f = flat ?: return RectD(0.0, 0.0, project.width.toDouble(), project.height.toDouble())
        return RectD(f.origin.x, f.origin.y, f.width * f.metresPerPixel, f.height * f.metresPerPixel)
    }
    private class RectD(val x: Double, val y: Double, val w: Double, val h: Double)

    private fun fitZoom(b: RectD) = maxOf(minOf(width / b.w, height / b.h) * 0.96, 1e-6)

    /** Punti di una linea: con la distorsione corretta, sulla foto i lati sono leggermente curvi. */
    private fun points(pts: List<P>, close: Boolean): List<Pair<Float, Float>> {
        if (project.lens == 0.0 || flat != null) return pts.mapNotNull { screen(it) }
        val lens = Lens(project.width.toDouble(), project.height.toDouble(), project.lens)
        val out = ArrayList<Pair<Float, Float>>()
        val n = if (close) pts.size else pts.size - 1
        for (i in 0 until n) {
            val a = lens.undistort(pts[i])
            val b = lens.undistort(pts[(i + 1) % pts.size])
            for (k in 0 until 12) lens.distort(P(a.x + (b.x - a.x) * k / 12, a.y + (b.y - a.y) * k / 12))?.let { p -> screen(p)?.let { out += it } }
        }
        if (!close) screen(pts.last())?.let { out += it }
        return out
    }

    private fun drawPath(c: Canvas, pts: List<Pair<Float, Float>>, close: Boolean, color: Int, w: Float, inside: Int = 0) {
        if (pts.size < 2) return
        path.reset()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        if (close) path.close()
        if (inside != 0) { fill.color = inside; c.drawPath(path, fill) }
        line.color = 0x66000000; line.strokeWidth = (w + 2) * d; c.drawPath(path, line)
        line.color = color; line.strokeWidth = w * d; c.drawPath(path, line)
    }

    private fun handle(c: Canvas, p: Pair<Float, Float>, color: Int) {
        fill.color = 0x66000000; c.drawCircle(p.first, p.second, 10 * d, fill)
        line.color = 0x99000000.toInt(); line.strokeWidth = 4 * d; c.drawCircle(p.first, p.second, 10 * d, line)
        line.color = color; line.strokeWidth = 2.4f * d; c.drawCircle(p.first, p.second, 10 * d, line)
        fill.color = Color.WHITE; c.drawCircle(p.first, p.second, 1.8f * d, fill)
    }

    private fun tag(c: Canvas, x: Float, y: Float, s: String, color: Int) {
        val w = text.measureText(s) + 14 * d
        val h = 24 * d
        // Mai fuori dallo schermo, altrimenti le misure in alto non si leggono.
        val cx = if (w < width) x.coerceIn(w / 2 + 2 * d, width - w / 2 - 2 * d) else width / 2f
        val cy = y.coerceIn(h / 2 + 2 * d, maxOf(h / 2 + 2 * d, height - h / 2 - 2 * d))
        val r = RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        fill.color = 0xD0000000.toInt(); c.drawRoundRect(r, 6 * d, 6 * d, fill)
        line.color = color; line.strokeWidth = d; c.drawRoundRect(r, 6 * d, 6 * d, line)
        c.drawText(s, r.left + 7 * d, cy - (text.ascent() + text.descent()) / 2, text)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF0D0E11.toInt())
        val bmp: Bitmap = (if (flat != null) e.flatBitmap else e.bitmap) ?: return
        val b = bounds()
        val w = v
        if (w.fit) { w.cx = b.x + b.w / 2; w.cy = b.y + b.h / 2; w.zoom = fitZoom(b) }
        matrix.setScale((b.w * w.zoom / bmp.width).toFloat(), (b.h * w.zoom / bmp.height).toFloat())
        matrix.postTranslate(sx(b.x), sy(b.y))
        c.drawBitmap(bmp, matrix, image)
        when (e.step) {
            Step.PLANE -> drawPlane(c)
            Step.SCALE -> drawRefs(c)
            else -> drawItems(c)
        }
        e.proposals?.let { drawProposals(c, it) }
        drawDraft(c)
        focus?.let { loupe(c, bmp, b, it) }
    }

    private val dashes = android.graphics.DashPathEffect(floatArrayOf(7 * d, 4 * d), 0f)

    private fun drawPlane(c: Canvas) {
        val q = project.plane ?: return
        val pl = plane
        if (pl != null) {
            // Griglia: se segue le linee della facciata, il piano è giusto.
            val m = q.mapNotNull { pl.toMetric(it) }
            if (m.size == 4) for (i in 1..5) {
                val x = m[0].x + (m[1].x - m[0].x) * i / 6
                val y = m[0].y + (m[3].y - m[0].y) * i / 6
                for ((a, z) in listOf(P(x, m[0].y) to P(x, m[3].y), P(m[0].x, y) to P(m[1].x, y))) {
                    val s = points(listOf(pl.toPhoto(a) ?: continue, pl.toPhoto(z) ?: continue), false)
                    path.reset()
                    s.forEachIndexed { k, (px, py) -> if (k == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                    line.color = 0x99FF8A1F.toInt(); line.strokeWidth = d; c.drawPath(path, line)
                }
            }
        }
        drawPath(c, points(q, true), true, ORANGE, 2.2f)
        q.forEach { p -> screen(p)?.let { handle(c, it, ORANGE) } }
    }

    private fun drawRefs(c: Canvas) {
        project.plane?.let { q ->
            path.reset()
            points(q, true).forEachIndexed { k, (px, py) -> if (k == 0) path.moveTo(px, py) else path.lineTo(px, py) }
            path.close()
            line.color = 0x99FF8A1F.toInt(); line.strokeWidth = d; c.drawPath(path, line)
        }
        project.refs.forEachIndexed { i, r ->
            drawPath(c, points(listOf(r.a, r.b), false), false, PINK, 2.4f)
            val a = screen(r.a) ?: return@forEachIndexed
            val b = screen(r.b) ?: return@forEachIndexed
            handle(c, a, PINK)
            handle(c, b, PINK)
            // Le misure verticali hanno l'etichetta di lato, quelle orizzontali sotto: così non si coprono.
            val s = "M${i + 1}: ${num(r.len)} m"
            val upright = kotlin.math.abs(b.second - a.second) > kotlin.math.abs(b.first - a.first)
            if (upright) tag(c, (a.first + b.first) / 2 + text.measureText(s) / 2 + 22 * d, (a.second + b.second) / 2, s, PINK)
            else tag(c, (a.first + b.first) / 2, (a.second + b.second) / 2 + 30 * d, s, PINK)
        }
    }

    /** Proposte del riconoscimento: colorate quelle da aggiungere, solo un filo bianco per quelle tolte. */
    private fun drawProposals(c: Canvas, all: List<EditorActivity.Proposal>) {
        for (q in all.sortedBy { it.item.kind == Kind.BALCONY }) {
            if (!e.shown(q)) continue
            val s = points(q.item.pts, true)
            if (q.removed) { drawPath(c, s, true, 0x99FFFFFF.toInt(), 1f); continue }
            drawPath(c, s, true, q.item.kind.color, 2.2f, q.item.kind.rgb or 0x40000000)
        }
    }

    private fun proposalAt(x: Float, y: Float): EditorActivity.Proposal? {
        val t = P(x.toDouble(), y.toDouble())
        return e.proposals.orEmpty().filter { e.shown(it) }.mapNotNull { q ->
            val s = points(q.item.pts, true).map { (a, b) -> P(a.toDouble(), b.toDouble()) }
            if (s.size > 2 && (Geom.contains(s, t) || Geom.dist(Geom.centroid(s), t) < 16 * d)) q to Geom.area(s) else null
        }.minByOrNull { it.second }?.first
    }

    private fun drawItems(c: Canvas) {
        val order = project.items.indices.sortedWith(compareBy({ it == e.selected }, { project.items[it].kind != Kind.FACADE }))
        for (i in order) {
            val it = project.items[i]
            val sel = i == e.selected
            val inside = if (it.shape == Shape.LINE || it.kind == Kind.FACADE) 0 else it.kind.rgb or if (sel) 0x57000000 else 0x33000000
            drawPath(c, points(it.pts, it.shape != Shape.LINE), it.shape != Shape.LINE, it.kind.color, if (sel) 3f else 1.8f, inside)
        }
        // Anteprima delle copie in fila: contorno tratteggiato.
        line.pathEffect = dashes
        for (q in e.copies) drawPath(c, points(q.pts, q.shape != Shape.LINE), q.shape != Shape.LINE, q.kind.color, 2f, if (q.shape == Shape.LINE) 0 else q.kind.rgb or 0x26000000)
        line.pathEffect = null
        val pl = plane ?: return
        for (i in order) {
            val it = project.items[i]
            val s = it.pts.mapNotNull { p -> screen(p) }
            if (s.size < 2) continue
            val sel = i == e.selected
            if (sel && e.step == Step.ITEMS) s.forEach { p -> handle(c, p, it.kind.color) }
            val m = project.measure(pl, it) ?: continue
            val l = s.minOf { p -> p.first }; val r = s.maxOf { p -> p.first }; val t = s.minOf { p -> p.second }; val b = s.maxOf { p -> p.second }
            val label = Export.short(it, m)
            // Le etichette che non ci stanno compaiono toccando l'elemento o ingrandendo.
            when {
                sel -> tag(c, (l + r) / 2, t - 30 * d, "${it.name}  $label", it.kind.color)
                it.kind == Kind.FACADE && it.shape != Shape.LINE -> if (e.selected == null) tag(c, (l + r) / 2, t - 16 * d, "${it.name}  $label", it.kind.color)
                maxOf(r - l, b - t) > 100 * d -> tag(c, (l + r) / 2, (t + b) / 2, label, it.kind.color)
            }
        }
    }

    private fun drawDraft(c: Canvas) {
        val cur = focus?.takeIf { drag === Drag.Place }?.let { photo(it.first, it.second) }
        var pts = e.draft + listOfNotNull(cur)
        if (pts.isEmpty()) return
        val color = when { e.step == Step.PLANE -> ORANGE; e.tool == Tool.REFERENCE -> PINK; else -> e.kind.color }
        var close = false
        if (e.step == Step.PLANE && pts.size > 2) {
            val o = Geom.centroid(pts)
            pts = pts.sortedBy { kotlin.math.atan2(it.y - o.y, it.x - o.x) }
            close = true
        }
        val pl = plane
        if (e.tool == Tool.RECT && e.step == Step.ITEMS && pts.size == 2 && pl != null) {
            val a = pl.toMetric(pts[0]); val b = pl.toMetric(pts[1])
            val r = if (a != null && b != null) Geom.rect(pl, a, b) else null
            if (r != null) {
                pts = r
                close = true
                val it = Item(e.kind, "", Shape.RECT, r)
                val f = focus
                val m = project.measure(pl, it)
                if (m != null && f != null) tag(c, f.first, f.second + 60 * d, Export.short(it, m), color)
            }
        }
        if (pts.size > 1) drawPath(c, points(pts, close), close, color, 2f)
        e.draft.forEach { p -> screen(p)?.let { handle(c, it, color) } }
    }

    /** Lente: il dito copre il punto, quindi lo si vede ingrandito in alto. */
    private fun loupe(c: Canvas, bmp: Bitmap, b: RectD, f: Pair<Float, Float>) {
        val r = 62 * d
        val ox = if (f.first < width / 2) width - r - 12 * d else r + 12 * d
        val oy = r + 12 * d
        val k = 3.0
        val p = content(f.first, f.second)
        c.save()
        path.reset()
        path.addCircle(ox, oy, r, Path.Direction.CW)
        c.clipPath(path)
        c.drawColor(Color.BLACK)
        matrix.setScale((b.w * v.zoom * k / bmp.width).toFloat(), (b.h * v.zoom * k / bmp.height).toFloat())
        matrix.postTranslate((ox - (p.x - b.x) * v.zoom * k).toFloat(), (oy - (p.y - b.y) * v.zoom * k).toFloat())
        c.drawBitmap(bmp, matrix, image)
        for ((w, col) in listOf(3f to 0x88000000.toInt(), 1.2f to ORANGE)) {
            line.color = col; line.strokeWidth = w * d
            c.drawLine(ox - r, oy, ox - 5 * d, oy, line); c.drawLine(ox + 5 * d, oy, ox + r, oy, line)
            c.drawLine(ox, oy - r, ox, oy - 5 * d, line); c.drawLine(ox, oy + 5 * d, ox, oy + r, line)
        }
        c.restore()
        line.color = ORANGE; line.strokeWidth = 2.4f * d
        c.drawCircle(ox, oy, r, line)
    }

    private fun drawing() = if (e.proposals != null) false else when (e.step) {
        Step.PLANE -> project.plane == null
        Step.SCALE, Step.ITEMS -> e.tool != Tool.SELECT
        else -> false
    }

    private fun near(p: P, x: Float, y: Float): Float? = screen(p)?.let { hypot(it.first - x, it.second - y) }?.takeIf { it < 28 * d }

    /** Cosa c'è sotto il dito da poter trascinare. */
    private fun grab(x: Float, y: Float): Pair<Drag, P?> {
        if (e.proposals != null) return Drag.Pan to null
        val c = ArrayList<Triple<Drag, P, Float>>()
        fun add(g: Drag, p: P) { near(p, x, y)?.let { c += Triple(g, p, it) } }
        when (e.step) {
            Step.PLANE -> project.plane?.forEachIndexed { i, p -> add(Drag.Corner(i), p) }
            Step.SCALE -> project.refs.forEachIndexed { i, r -> add(Drag.RefEnd(i, false), r.a); add(Drag.RefEnd(i, true), r.b) }
            Step.ITEMS -> e.selected?.let { i ->
                project.items[i].pts.forEachIndexed { k, p -> add(Drag.Vertex(i, k), p) }
                if (c.isEmpty() && itemAt(x, y) == i) return Drag.Move(i) to null
            }
            else -> {}
        }
        return c.minByOrNull { it.third }?.let { it.first to it.second } ?: (Drag.Pan to null)
    }

    /** L'elemento più piccolo sotto il dito: così una finestra vince sulla facciata. */
    private fun itemAt(x: Float, y: Float): Int? {
        val t = P(x.toDouble(), y.toDouble())
        return project.items.indices.mapNotNull { i ->
            val it = project.items[i]
            val s = points(it.pts, it.shape != Shape.LINE).map { (a, b) -> P(a.toDouble(), b.toDouble()) }
            if (s.size < 2) return@mapNotNull null
            if (it.shape == Shape.LINE) {
                val a = s.first(); val b = s.last()
                val l = maxOf(1.0, (b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))
                val k = (((t.x - a.x) * (b.x - a.x) + (t.y - a.y) * (b.y - a.y)) / l).coerceIn(0.0, 1.0)
                if (Geom.dist(t, P(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k)) < 18 * d) i to 0.0 else null
            } else {
                // Un po' di margine per gli elementi piccoli sullo schermo.
                val o = Geom.centroid(s)
                if (Geom.contains(s, t) || Geom.dist(o, t) < 14 * d) i to Geom.area(s) else null
            }
        }.minByOrNull { it.second }?.first
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (e.bitmap == null) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                downX = ev.x; downY = ev.y; lastX = ev.x; lastY = ev.y; moved = false; grabX = 0f; grabY = 0f
                if (drawing()) {
                    drag = Drag.Place
                    focus = ev.x to ev.y
                } else {
                    val (g, p) = grab(ev.x, ev.y)
                    drag = g
                    if (p != null) screen(p)?.let { grabX = it.first - ev.x; grabY = it.second - ev.y; focus = it }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Con il secondo dito si passa a ingrandire: il punto in corso non viene messo.
                if (drag !is Drag.Pan && drag !== Drag.Place && moved) e.commit()
                drag = null
                focus = null
                moved = true
                pinchStart(ev, -1)
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) pinch(ev) else if (drag != null) {
                    if (!moved && hypot(ev.x - downX, ev.y - downY) > 6 * d) moved = true
                    if (moved || drag === Drag.Place) dragTo(ev.x, ev.y)
                    if (moved) { lastX = ev.x; lastY = ev.y }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> { pinchStart(ev, ev.actionIndex); drag = null }
            MotionEvent.ACTION_UP -> {
                val g = drag
                val f = focus
                drag = null
                focus = null
                if (g === Drag.Place && f != null) place(f.first, f.second)
                else if (g != null && !moved) {
                    performClick()
                    if (e.proposals != null) proposalAt(ev.x, ev.y)?.let { e.toggle(it) }
                    else if (e.step == Step.ITEMS) e.select(itemAt(ev.x, ev.y))
                } else if (g != null && g !is Drag.Pan) e.commit()
            }
            MotionEvent.ACTION_CANCEL -> { drag = null; focus = null; e.commit() }
        }
        invalidate()
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    /** Baricentro e apertura delle dita, ignorando quella che si sta alzando. */
    private fun pinchStart(ev: MotionEvent, skip: Int) {
        val i = (0 until ev.pointerCount).filter { it != skip }
        lastX = i.map { ev.getX(it) }.average().toFloat()
        lastY = i.map { ev.getY(it) }.average().toFloat()
        span = i.map { hypot(ev.getX(it) - lastX, ev.getY(it) - lastY) }.average().toFloat()
    }

    private fun pinch(ev: MotionEvent) {
        val ox = lastX; val oy = lastY; val os = span
        pinchStart(ev, -1)
        val w = v
        val fit = fitZoom(bounds())
        val at = content(ox, oy)
        w.fit = false
        if (os > 4 * d && span > 0) w.zoom = (w.zoom * span / os).coerceIn(fit * 0.5, fit * 60)
        // Il punto della foto sotto le dita resta sotto le dita.
        w.cx = at.x - (lastX - width / 2) / w.zoom
        w.cy = at.y - (lastY - height / 2) / w.zoom
    }

    private fun dragTo(x: Float, y: Float) {
        val g = drag ?: return
        if (g === Drag.Pan) {
            v.fit = false
            v.cx -= (x - lastX) / v.zoom
            v.cy -= (y - lastY) / v.zoom
            return
        }
        if (g !is Drag.Move) focus = (x + grabX) to (y + grabY)
        if (g === Drag.Place) return
        val p = project
        val pl = plane
        val q = photo(x + grabX, y + grabY) ?: return
        when (g) {
            is Drag.Corner -> {
                val n = p.plane?.mapIndexed { i, o -> if (i == g.i) q else o } ?: return
                if (Geom.isConvex(n)) e.live(p.copy(plane = n))
            }
            is Drag.RefEnd -> e.live(p.copy(refs = p.refs.mapIndexed { i, r -> if (i != g.i) r else if (g.b) r.copy(b = q) else r.copy(a = q) }))
            is Drag.Vertex -> {
                val it = p.items[g.i]
                if (it.shape == Shape.RECT) {
                    val o = pl?.toMetric(it.pts[(g.k + 2) % 4]) ?: return
                    val m = pl.toMetric(q) ?: return
                    if (kotlin.math.abs(o.x - m.x) < 0.01 || kotlin.math.abs(o.y - m.y) < 0.01) return
                    val r = Geom.rect(pl, o, m) ?: return
                    e.live(p.replace(g.i, it.copy(pts = r)))
                    // Se si supera il vertice opposto, si continua con quello giusto.
                    drag = Drag.Vertex(g.i, r.indices.minByOrNull { k -> Geom.dist(r[k], q) } ?: g.k)
                } else e.live(p.replace(g.i, it.copy(pts = it.pts.mapIndexed { k, o -> if (k == g.k) q else o })))
            }
            is Drag.Move -> {
                val a = photo(lastX, lastY)?.let { pl?.toMetric(it) } ?: return
                val b = photo(x, y)?.let { pl?.toMetric(it) } ?: return
                val it = p.items[g.i]
                e.live(p.replace(g.i, it.copy(pts = it.pts.map { o -> pl?.toMetric(o)?.let { m -> pl.toPhoto(P(m.x + b.x - a.x, m.y + b.y - a.y)) } ?: return })))
            }
            else -> {}
        }
    }

    private fun Project.replace(i: Int, it: Item) = copy(items = items.mapIndexed { k, o -> if (k == i) it else o })

    private fun place(x: Float, y: Float) {
        val q = photo(x, y)?.let { P(it.x.coerceIn(0.0, project.width.toDouble()), it.y.coerceIn(0.0, project.height.toDouble())) } ?: return
        val first = e.draft.firstOrNull()
        val close = first != null && (near(first, x, y) ?: Float.MAX_VALUE) < 22 * d
        // Due punti quasi uguali sono un doppio tocco involontario.
        if (first != null && close && e.tool != Tool.POLY && e.step != Step.PLANE) {
            if ((near(first, x, y) ?: 0f) < 6 * d) return
        }
        e.placed(q, close)
    }

    companion object {
        const val ORANGE = 0xFFFF8A1F.toInt()
        const val PINK = 0xFFFF5C8A.toInt()
    }
}
