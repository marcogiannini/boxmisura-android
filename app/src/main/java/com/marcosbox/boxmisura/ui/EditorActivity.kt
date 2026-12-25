package com.marcosbox.boxmisura.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.marcosbox.boxmisura.FilesProvider
import com.marcosbox.boxmisura.Images
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.Store
import com.marcosbox.boxmisura.core.Export
import com.marcosbox.boxmisura.core.FocalSource
import com.marcosbox.boxmisura.core.Geom
import com.marcosbox.boxmisura.core.Item
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.P
import com.marcosbox.boxmisura.core.Plane
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.Rectified
import com.marcosbox.boxmisura.core.Rectify
import com.marcosbox.boxmisura.core.Ref
import com.marcosbox.boxmisura.core.Shape
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.tr
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.math.abs

/** La foto con i quattro passi: piano, misure note, elementi, risultati. */
class EditorActivity : BaseActivity() {
    private lateinit var ui: Ui
    private lateinit var id: String
    private lateinit var canvas: CanvasView
    private lateinit var title: TextView
    private lateinit var tabs: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var undoButton: ImageButton
    private lateinit var redoButton: ImageButton
    private lateinit var flatButton: ImageButton
    private val io = Executors.newSingleThreadExecutor()

    lateinit var project: Project; private set
    var plane: Plane? = null; private set
    /** Ultima versione conclusa, quella salvata: serve per «Annulla». */
    private lateinit var last: Project
    private val undo = ArrayList<Project>()
    private val redo = ArrayList<Project>()

    var step = Step.PLANE; private set
    var tool = Tool.SELECT; private set
    var kind = Kind.FACADE; private set
    val draft = ArrayList<P>()
    var selected: Int? = null; private set

    @Volatile var bitmap: Bitmap? = null; private set
    var flatView = false; private set
    var flat: Rectified? = null; private set
    var flatBitmap: Bitmap? = null; private set
    private var flatKey: List<Any?>? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = Ui(this)
        id = intent.getStringExtra("id") ?: return finish()
        try {
            project = Store.load(id)
        } catch (e: Exception) {
            ui.toast(tr("Il progetto non si apre.", "The project cannot be opened."))
            return finish()
        }
        last = project
        plane = project.solve()
        canvas = CanvasView(this)
        panel = ui.column()
        build()
        val saved = state?.getInt("step", -1) ?: -1
        go(if (saved in Step.values().indices && enabled(Step.values()[saved])) Step.values()[saved] else firstStep())
        io.execute {
            val r = runCatching { Images.load(Store.photo(id, project), Images.DISPLAY) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                bitmap = r.getOrNull()
                if (bitmap == null) {
                    ui.toast(if (r.exceptionOrNull() is OutOfMemoryError) tr("La foto è troppo grande per la memoria del telefono.", "The photo is too large for this phone's memory.") else tr("La foto del progetto non si apre.", "The project's photo cannot be opened."))
                    finish()
                } else canvas.invalidate()
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", step.ordinal)
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        build()
        refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    /** In verticale i comandi stanno sotto la foto, in orizzontale di fianco. */
    private fun build() {
        (canvas.parent as? ViewGroup)?.removeView(canvas)
        (panel.parent as? ViewGroup)?.removeView(panel)
        title = ui.oneLine(ui.text(project.name, 18f, bold = true)).apply {
            layoutParams = ui.lp(0, ui.dp(48), 1f, l = 4)
            gravity = android.view.Gravity.CENTER_VERTICAL
            contentDescription = "${project.name}, ${tr("rinomina", "rename")}"
            setOnClickListener { ui.askText(tr("Nome del progetto", "Project name"), project.name) { change(project.copy(name = it)); title.text = it } }
        }
        flatButton = ui.icon(R.drawable.ic_flat, tr("Foto raddrizzata", "Straightened photo")) { flatView = !flatView; refresh() }
        undoButton = ui.icon(R.drawable.ic_undo, tr("Annulla", "Undo")) { step(undo, redo) }
        redoButton = ui.icon(R.drawable.ic_redo, tr("Ripeti", "Redo")) { step(redo, undo) }
        val header = ui.row(ui.icon(R.drawable.ic_back, tr("Indietro", "Back")) { finish() }, title, flatButton, undoButton, redoButton)
        tabs = ui.row().apply { setPadding(ui.dp(10), 0, ui.dp(4), ui.dp(6)) }
        val scroll = ScrollView(this).apply { addView(panel) }
        panel.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(14))
        val wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = if (wide) {
            val side = ui.column(header, tabs, scroll.apply { layoutParams = ui.lp(h = 0, weight = 1f) }).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f) }
            LinearLayout(this).apply { addView(canvas, ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f)); addView(side) }
        } else {
            ui.column(header, tabs).apply {
                addView(canvas, ui.lp(h = 0, weight = 0.6f))
                addView(scroll, ui.lp(h = 0, weight = 0.4f))
            }
        }
        ui.setContent(root, ui.bg)
    }

    // Modifiche, annulla e salvataggio.

    /** Aggiorna senza registrare: usato mentre il dito trascina. */
    fun live(p: Project) {
        project = p
        plane = p.solve()
        canvas.invalidate()
    }

    /** Conclude un trascinamento: registra per «Annulla» e salva. */
    fun commit() {
        if (project != last) {
            undo += last
            if (undo.size > 100) undo.removeAt(0)
            redo.clear()
            last = project
            save()
        }
        refresh()
    }

    private fun change(p: Project) { live(p); commit() }

    private fun step(from: ArrayList<Project>, to: ArrayList<Project>) {
        val p = from.removeLastOrNull2() ?: return
        to += project
        last = p
        live(p)
        title.text = p.name
        selected = null
        draft.clear()
        save()
        if (enabled(step)) refresh() else go(firstStep())
    }

    /** `removeLast` di Kotlin 2.1 con compileSdk 35+ non esiste sui telefoni più vecchi. */
    private fun <T> ArrayList<T>.removeLastOrNull2(): T? = if (isEmpty()) null else removeAt(size - 1)

    private fun save() {
        val p = project
        io.execute { runCatching { Store.save(id, p) }.onFailure { runOnUiThread { ui.toast(tr("Non riesco a salvare: controlla lo spazio libero.", "Cannot save: check the free space.")) } } }
    }

    // Passi.

    private fun enabled(s: Step) = when (s) {
        Step.PLANE -> true
        Step.SCALE -> plane != null
        Step.ITEMS -> plane?.scaled == true
        Step.RESULTS -> plane?.scaled == true && project.items.isNotEmpty()
    }

    private fun firstStep() = listOf(Step.ITEMS, Step.SCALE).firstOrNull { enabled(it) } ?: Step.PLANE

    private fun go(s: Step) {
        step = s
        draft.clear()
        tool = Tool.SELECT
        if (s < Step.ITEMS) selected = null
        if (s <= Step.SCALE) flatView = false
        if (s == Step.SCALE && project.refs.isEmpty()) tool = Tool.REFERENCE
        if (s == Step.ITEMS && project.items.isEmpty()) { kind = Kind.FACADE; tool = Tool.RECT }
        refresh()
        (panel.parent as? ScrollView)?.scrollTo(0, 0)
    }

    fun select(i: Int?) { selected = i; refresh() }

    /** La vista ha messo un punto; [closes] indica che è tornato sul primo. */
    fun placed(q: P, closes: Boolean) {
        when {
            step == Step.PLANE -> {
                draft += q
                if (draft.size == 4) {
                    val quad = Geom.orderQuad(draft)
                    draft.clear()
                    if (Geom.isConvex(quad)) return change(project.copy(plane = quad))
                    ui.toast(tr("I quattro punti non formano un rettangolo in prospettiva: riprova.", "The four points don't form a rectangle in perspective: try again."))
                }
            }
            tool == Tool.REFERENCE -> {
                draft += q
                if (draft.size == 2) { val a = draft[0]; val b = draft[1]; draft.clear(); tool = Tool.SELECT; askLength(a, b) }
            }
            tool == Tool.POLY -> if (closes && draft.size >= 3) return closePoly() else draft += q
            tool == Tool.RECT || tool == Tool.LINE -> {
                draft += q
                if (draft.size == 2) {
                    val (a, b) = draft
                    draft.clear()
                    if (tool == Tool.LINE) return add(Shape.LINE, listOf(a, b))
                    val pl = plane ?: return
                    val r = Geom.rect(pl, pl.toMetric(a) ?: return, pl.toMetric(b) ?: return)
                    if (r != null) return add(Shape.RECT, r)
                }
            }
        }
        refresh()
    }

    private fun closePoly() { val p = draft.toList(); draft.clear(); add(Shape.POLY, p) }

    private fun add(shape: Shape, pts: List<P>) {
        val it = Item(kind, project.nextName(kind, shape), shape, pts)
        selected = project.items.size
        // Dopo la facciata di solito si passa alle finestre.
        if (kind == Kind.FACADE && shape != Shape.LINE) { kind = Kind.WINDOW; tool = Tool.RECT }
        change(project.copy(items = project.items + it))
    }

    private fun askLength(a: P, b: P, index: Int? = null) {
        val old = index?.let { project.refs[it].len } ?: 0.0
        ui.askNumber(tr("Lunghezza reale", "Real length"), tr("Quanto misura in metri? Per esempio 1,20", "How long is it in metres? For example 1.20"), old, 0.01, 1000.0, { refresh() }) { v ->
            val r = Ref(a, b, v)
            change(project.copy(refs = if (index == null) project.refs + r else project.refs.mapIndexed { i, o -> if (i == index) r else o }))
        }
    }

    private fun updateItem(i: Int, f: (Item) -> Item) = change(project.copy(items = project.items.mapIndexed { k, o -> if (k == i) f(o) else o }))

    /** Copia un po' più a destra: utile per le finestre uguali. */
    private fun duplicate(i: Int) {
        val pl = plane ?: return
        val it = project.items[i]
        val m = it.pts.map { p -> pl.toMetric(p) ?: return }
        val dx = maxOf(0.2, (m.maxOf { p -> p.x } - m.minOf { p -> p.x }) * 1.3)
        fun moved(d: Double) = m.map { p -> pl.toPhoto(P(p.x + d, p.y)) }.takeIf { l -> l.all { p -> p != null } }?.filterNotNull()
        val pts = moved(dx)?.takeIf { l -> l.all { p -> p.x in 0.0..project.width.toDouble() } } ?: moved(-dx) ?: return
        tool = Tool.SELECT
        selected = project.items.size
        change(project.copy(items = project.items + it.copy(name = project.nextName(it.kind, it.shape), pts = pts)))
    }

    // Fotopiano.

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun updateFlat() {
        val b = bitmap ?: return
        val pl = plane ?: return
        val p = project
        val key = listOf(p.plane, p.lens, p.refs)
        if (key == flatKey) return
        flatKey = key
        flat = null // finché non è pronta si vede la foto
        io.execute {
            val r = runCatching {
                val box = Rectify.extent(p, pl) ?: return@runCatching null
                val r = Rectify.render(pixels(b), b.width, b.height, p, pl, box, 1800)
                r to Bitmap.createBitmap(r.pixels, r.width, r.height, Bitmap.Config.ARGB_8888)
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed || flatKey != key) return@runOnUiThread
                if (r == null) { flatView = false; flatKey = null; ui.toast(tr("Non riesco a raddrizzare la foto.", "The photo cannot be straightened.")); refresh(); return@runOnUiThread }
                flat = r.first
                flatBitmap = r.second
                canvas.refit()
            }
        }
    }

    // Comandi sotto la foto.

    private fun refresh() {
        if (flatView) updateFlat()
        if (selected?.let { it >= project.items.size } == true) selected = null
        canvas.invalidate()
        fun state(b: ImageButton, on: Boolean) { b.isEnabled = on; b.alpha = if (on) 1f else 0.35f }
        state(undoButton, undo.isNotEmpty())
        state(redoButton, redo.isNotEmpty())
        state(flatButton, step > Step.SCALE && plane != null)
        flatButton.imageTintList = android.content.res.ColorStateList.valueOf(if (flatView) ui.accent else ui.ink)
        tabs.removeAllViews()
        listOf(Step.PLANE to tr("1 Piano", "1 Plane"), Step.SCALE to tr("2 Misure", "2 Lengths"), Step.ITEMS to tr("3 Elementi", "3 Elements"), Step.RESULTS to tr("4 Risultati", "4 Results"))
            .forEach { (s, l) ->
                // Tutti e quattro i passi sempre visibili, anche sui telefoni stretti.
                tabs.addView(ui.oneLine(ui.chip(l, s == step, ui.accent, enabled(s)) { go(s) }).apply {
                    // L'altezza è fissa perché la riga singola la ridurrebbe; il testo si adatta alla larghezza.
                    ellipsize = null
                    setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    minWidth = 0
                    setPadding(ui.dp(4), 0, ui.dp(4), 0)
                    layoutParams = ui.lp(0, ui.dp(44), 1f, r = 6)
                })
            }
        panel.removeAllViews()
        when (step) {
            Step.PLANE -> planePanel()
            Step.SCALE -> scalePanel()
            Step.ITEMS -> itemsPanel()
            Step.RESULTS -> resultsPanel()
        }
    }

    private fun wide(v: View, t: Int = 8) = v.apply { layoutParams = ui.lp(t = t) }
    private fun warn(s: String) = panel.addView(ui.note(s, WARN))
    private fun pair(a: View, b: View) = ui.row(
        a.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8) },
        b.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) },
    ).apply { layoutParams = ui.lp(t = 8) }
    private fun chips(vararg v: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(ui.row(*v))
        layoutParams = ui.lp(b = 8)
    }

    private fun planePanel() {
        if (project.plane == null) {
            val left = 4 - draft.size
            panel.addView(ui.text(if (left == 1) tr("Manca 1 angolo", "1 corner to go") else "${tr("Tocca", "Tap")} $left ${tr("angoli", "corners")}", 17f, bold = true))
            panel.addView(ui.note(tr("Tocca i 4 angoli di qualcosa che nella realtà è un rettangolo: meglio l'intera facciata. Tieni premuto e muovi il dito per mirare con la lente, solleva per confermare. Con due dita ingrandisci.", "Tap the 4 corners of something that is a rectangle in reality: ideally the whole facade. Hold and move your finger to aim with the magnifier, lift to confirm. Pinch to zoom.")))
            if (draft.isNotEmpty()) panel.addView(ui.button(tr("Togli l'ultimo punto", "Remove the last point")) { draft.removeAt(draft.size - 1); refresh() })
            return
        }
        panel.addView(ui.note(tr("Trascina gli angoli per rifinire: la griglia deve seguire davanzali e spigoli.", "Drag the corners to refine: the grid must follow sills and edges.")))
        panel.addView(pair(ui.button(tr("Ricomincia", "Start over")) { change(project.copy(plane = null)) }, ui.button(tr("Continua", "Continue"), primary = true, enabled = plane != null) { go(Step.SCALE) }))
        panel.addView(ui.section(tr("Distorsione dell'obiettivo", "Lens distortion")))
        panel.addView(ui.note(tr("Solo se le linee dritte dell'edificio appaiono curve.", "Only if the building's straight lines look bent.")))
        val value = ui.text(num(project.lens), 15f, ui.muted).apply { layoutParams = ui.lp(ui.dp(56)) }
        val bar = SeekBar(this).apply {
            max = 60
            progress = Math.round(project.lens * 100).toInt() + 30
            contentDescription = tr("Distorsione dell'obiettivo", "Lens distortion")
            minimumHeight = ui.dp(48)
            layoutParams = ui.lp(0, ui.dp(48), 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                    if (user) { live(project.copy(lens = (v - 30) / 100.0)); value.text = num(project.lens) }
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) = commit()
            })
        }
        panel.addView(ui.row(bar, value))
    }

    private fun scalePanel() {
        if (tool == Tool.REFERENCE) {
            panel.addView(ui.text(if (draft.isEmpty()) tr("Tocca il primo estremo", "Tap the first end") else tr("Tocca il secondo estremo", "Tap the second end"), 17f, bold = true))
            panel.addView(ui.note(tr("Indica dove hai misurato, poi scrivi la lunghezza. Servono due misure, una orizzontale e una verticale: più sono lunghe, meglio è.", "Mark where you measured, then type the length. You need two, one horizontal and one vertical: the longer, the better.")))
            if (project.refs.isNotEmpty() || draft.isNotEmpty()) panel.addView(ui.button(tr("Annulla", "Cancel")) { draft.clear(); tool = if (project.refs.isEmpty()) Tool.REFERENCE else Tool.SELECT; refresh() })
        }
        project.plane?.let { q ->
            fun side(a: P, b: P, l: String) = ui.button(l, enabled = project.refs.none { it.a == a && it.b == b }) { draft.clear(); tool = Tool.SELECT; askLength(a, b) }
            panel.addView(pair(side(q[3], q[2], tr("Base del rettangolo", "Rectangle bottom")), side(q[0], q[3], tr("Altezza", "Height"))))
        }
        val pl = plane
        val n = project.refs.size
        project.refs.forEachIndexed { i, r ->
            // Con un errore di 2 pixel nel puntare gli estremi.
            val px = 200 / maxOf(1.0, Geom.dist(r.a, r.b))
            var info = "${tr("2 px di errore =", "2 px off =")} ±${num(px, 1)} %"
            var color = if (px < 1) ui.muted else WARN
            if (n > 2 && pl != null) {
                val a = pl.toMetric(r.a); val b = pl.toMetric(r.b)
                if (a != null && b != null) {
                    val e = (Geom.dist(a, b) / r.len - 1) * 100
                    info = "${tr("Risulta", "Comes out as")} ${num(Geom.dist(a, b))} m (${if (e > 0) "+" else ""}${num(e, 1)} %)"
                    color = if (abs(e) < 1) ui.ok else if (abs(e) < 3) WARN else ui.danger
                }
            }
            val texts = ui.column(ui.text("M${i + 1}: ${num(r.len)} m", 16f, bold = true), ui.text(info, 14f, color)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            panel.addView(ui.row(texts, ui.icon(R.drawable.ic_delete, "${tr("Elimina", "Delete")} M${i + 1}", ui.danger) { change(project.copy(refs = project.refs.filterIndexed { k, _ -> k != i })) }).apply {
                background = ui.ripple(ui.shape(ui.surface, 12, ui.line))
                setPadding(ui.dp(14), ui.dp(6), ui.dp(4), ui.dp(6))
                layoutParams = ui.lp(t = 8)
                setOnClickListener { askLength(r.a, r.b, i) }
            })
        }
        if (pl?.scaled == true) {
            if (pl.twoDirections) panel.addView(ui.note(tr("Larghezze e altezze sono entrambe misurate.", "Widths and heights are both measured."), ui.ok))
            else warn(when (pl.focal) {
                FocalSource.EXIF -> tr("Manca una misura nell'altra direzione: il rapporto tra altezze e larghezze è stimato con la focale scritta nella foto.", "No length in the other direction: the height/width ratio is estimated from the focal length stored in the photo.")
                FocalSource.PERSPECTIVE -> tr("Manca una misura nell'altra direzione: il rapporto tra altezze e larghezze è stimato dalla prospettiva.", "No length in the other direction: the height/width ratio is estimated from the perspective.")
                FocalSource.ASSUMED -> tr("Manca una misura nell'altra direzione e la foto non indica la focale: il rapporto tra altezze e larghezze può essere sbagliato. Aggiungi una seconda misura.", "No length in the other direction and the photo has no focal length: the height/width ratio may be wrong. Add a second length.")
            })
        }
        if (tool != Tool.REFERENCE) panel.addView(pair(
            ui.button(tr("Aggiungi misura", "Add a length")) { tool = Tool.REFERENCE; draft.clear(); refresh() },
            ui.button(tr("Continua", "Continue"), primary = true, enabled = enabled(Step.ITEMS)) { go(Step.ITEMS) },
        ))
    }

    private fun itemsPanel() {
        val shapes = tool == Tool.RECT || tool == Tool.POLY
        panel.addView(chips(*Kind.values().map { k ->
            ui.chip(k.label, shapes && kind == k, k.color) { kind = k; if (!shapes) tool = Tool.RECT; draft.clear(); selected = null; refresh() }
        }.toTypedArray()))
        panel.addView(chips(*listOf(Tool.SELECT to tr("Scegli e sposta", "Select and move"), Tool.RECT to tr("Rettangolo", "Rectangle"), Tool.POLY to tr("Poligono", "Polygon"), Tool.LINE to tr("Distanza", "Distance")).map { (t, l) ->
            ui.chip(l, tool == t, ui.accent) { tool = t; draft.clear(); refresh() }
        }.toTypedArray()))
        panel.addView(ui.note(when (tool) {
            Tool.RECT -> if (draft.isEmpty()) tr("Tocca un angolo, poi quello opposto.", "Tap a corner, then the opposite one.") else tr("Ora l'angolo opposto.", "Now the opposite corner.")
            Tool.POLY -> tr("Tocca ogni vertice, poi chiudi.", "Tap each vertex, then close.")
            Tool.LINE -> tr("Tocca i due estremi.", "Tap the two ends.")
            else -> tr("Tocca un elemento per modificarlo, trascinalo per spostarlo.", "Tap an element to edit it, drag it to move it.")
        }))
        if (draft.isNotEmpty()) {
            val back = ui.button(tr("Togli l'ultimo punto", "Remove the last point")) { draft.removeAt(draft.size - 1); refresh() }
            panel.addView(if (tool == Tool.POLY) pair(back, ui.button(tr("Chiudi", "Close shape"), primary = true, enabled = draft.size >= 3) { closePoly() }) else back)
        }
        selected?.let { itemCard(it) }
        if (project.items.isNotEmpty()) {
            panel.addView(wide(ui.button(tr("Vedi i risultati", "See the results"), primary = true) { go(Step.RESULTS) }))
            itemList()
        }
    }

    private fun line(k: String, v: String, sp: Float = 15f, color: Int = ui.ink) = ui.row(
        ui.text(k, sp, ui.muted).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }, ui.text(v, sp, color, bold = true),
    ).apply { setPadding(0, ui.dp(3), 0, ui.dp(3)) }

    private fun itemCard(i: Int) {
        val it = project.items[i]
        val pl = plane ?: return
        val card = ui.card()
        card.addView(ui.text(it.name, 17f, it.kind.color, bold = true).apply {
            minHeight = ui.dp(40)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setOnClickListener { _ -> ui.askText(tr("Nome", "Name"), it.name) { n -> updateItem(i) { o -> o.copy(name = n) } } }
        })
        project.measure(pl, it)?.let { m ->
            if (it.shape == Shape.LINE) card.addView(line(tr("Lunghezza", "Length"), "${num(m.length)} m"))
            else {
                card.addView(line(tr("Larghezza x altezza", "Width x height"), "${num(m.width)} x ${num(m.height)} m"))
                card.addView(line(tr("Superficie", "Area"), "${num(m.area)} m²"))
                card.addView(line(tr("Perimetro", "Perimeter"), "${num(m.length)} m"))
            }
            if (m.crossed) card.addView(ui.note(tr("I lati si incrociano: la superficie non è valida.", "The sides cross: the area is not valid."), ui.danger))
        }
        if (it.depth != 0.0) {
            card.addView(line(tr("Sporge di", "Projects by"), "${num(it.depth)} m"))
            if (project.distance <= 0) card.addView(ui.note(tr("Per correggere la sporgenza serve la distanza di scatto.", "The shooting distance is needed to correct the projection."), WARN))
        }
        card.addView(pair(ui.button(tr("Duplica", "Duplicate")) { duplicate(i) }, ui.button(tr("Altro…", "More…")) { itemMenu(i) }))
        panel.addView(card)
    }

    private fun itemMenu(i: Int) {
        val it = project.items[i]
        val acts = arrayListOf<Pair<String, () -> Unit>>(tr("Rinomina", "Rename") to { ui.askText(tr("Nome", "Name"), it.name) { n -> updateItem(i) { o -> o.copy(name = n) } } })
        if (it.shape != Shape.LINE) acts += tr("Cambia tipo", "Change type") to {
            AlertDialog.Builder(this).setTitle(it.name).setSingleChoiceItems(Kind.values().map { k -> k.label }.toTypedArray(), it.kind.ordinal) { d, k -> d.dismiss(); updateItem(i) { o -> o.copy(kind = Kind.values()[k]) } }.show()
        }
        acts += tr("Sporgenza o rientranza", "Projection or recess") to {
            ui.askNumber(tr("Sporgenza (m)", "Projection (m)"), tr("Quanto esce dal piano della facciata. Negativo se rientra.", "How far it stands out from the facade plane. Negative if recessed."), it.depth, -20.0, 20.0) { v ->
                updateItem(i) { o -> o.copy(depth = v) }
                if (v != 0.0 && project.distance <= 0) askDistance()
            }
        }
        acts += tr("Distanza di scatto", "Shooting distance") to { askDistance() }
        acts += tr("Elimina", "Delete") to { selected = null; change(project.copy(items = project.items.filterIndexed { k, _ -> k != i })) }
        AlertDialog.Builder(this).setTitle(it.name).setItems(acts.map { a -> a.first }.toTypedArray()) { _, k -> acts[k].second() }.show()
    }

    private fun askDistance() = ui.askNumber(tr("Distanza di scatto (m)", "Shooting distance (m)"), tr("Distanza tra la fotocamera e la facciata, uguale per tutti gli elementi.", "Distance between the camera and the facade, the same for all elements."), project.distance, 0.0, 1000.0) { change(project.copy(distance = it)) }

    private fun itemList() {
        val pl = plane ?: return
        panel.addView(ui.section(tr("Elementi", "Elements")))
        project.items.forEachIndexed { i, it ->
            val dot = View(this).apply { background = ui.shape(it.kind.color, 6); layoutParams = ui.lp(ui.dp(12), ui.dp(12), r = 10) }
            val name = ui.oneLine(ui.text(it.name, 15f)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8) }
            panel.addView(ui.row(dot, name, ui.text(project.measure(pl, it)?.let { m -> Export.short(it, m) } ?: "–", 14f, ui.muted)).apply {
                minimumHeight = ui.dp(44)
                setPadding(ui.dp(8), 0, ui.dp(8), 0)
                background = ui.ripple(if (i == selected) ui.shape((ui.accent and 0xFFFFFF) or 0x33000000, 8) else null, 8)
                setOnClickListener { _ -> tool = Tool.SELECT; draft.clear(); select(i); (panel.parent as? ScrollView)?.smoothScrollTo(0, 0) }
            })
        }
    }

    private fun resultsPanel() {
        val pl = plane ?: return
        val t = project.totals(pl)
        panel.addView(ui.card(
            ui.text(tr("Superficie netta", "Net area"), 14f, ui.muted),
            ui.text("${num(t.net)} m²", 30f, ui.accent, bold = true),
            line(tr("Superficie lorda", "Gross area"), "${num(t.gross)} m²"),
            line(tr("Aperture detratte", "Openings deducted"), "${num(t.deducted)} m²"),
        ).apply { if (t.deducted != t.openings) addView(line(tr("Aperture totali", "All openings"), "${num(t.openings)} m²")) })
        if (t.gross == 0.0) warn(tr("Manca la facciata: disegnala per avere la superficie netta.", "There is no facade yet: draw it to get the net area."))
        if (t.outside > 0 && t.gross > 0) warn(if (t.outside == 1) tr("Un'apertura è fuori dalla facciata, ma viene detratta lo stesso.", "One opening is outside the facade but is still deducted.") else "${t.outside} ${tr("aperture sono fuori dalla facciata, ma vengono detratte lo stesso.", "openings are outside the facade but are still deducted.")}")
        if (!pl.twoDirections) warn(tr("Le misure note sono in una sola direzione: altezze o larghezze sono stimate.", "The known lengths are in one direction only: heights or widths are estimated."))
        val min = if (project.minOpening > 0) "${tr("Detrai aperture da", "Deduct openings from")} ${num(project.minOpening)} m²" else tr("Detrai tutte le aperture (cambia)", "Deduct all openings (change)")
        panel.addView(wide(ui.button(min) {
            ui.askNumber(tr("Detrai solo le aperture da (m²)", "Only deduct openings from (m²)"), tr("Vuoto per pieno: le aperture più piccole restano nel computo. Con 0 si detraggono tutte.", "Smaller openings stay in the count. With 0 all of them are deducted."), project.minOpening, 0.0, 100.0) { change(project.copy(minOpening = it)) }
        }, 0))
        panel.addView(wide(ui.button(tr("Condividi o salva", "Share or save"), primary = true) { export() }))
        panel.addView(ui.section(tr("Riepilogo", "Summary")))
        t.byKind.forEach { (k, n, a) -> panel.addView(line("${k.plural} ($n)", "${num(a)} m²", color = k.color)) }
        itemList()
    }

    // Esportazione.

    private class Format(val label: String, val ext: String, val mime: String, val write: (OutputStream) -> Unit)

    private var pending: File? = null

    private fun export() {
        val pl = plane ?: return
        val p = project
        fun flat(side: Int): Rectified {
            val b = requireNotNull(bitmap)
            return Rectify.render(pixels(b), b.width, b.height, p, pl, requireNotNull(Rectify.itemsExtent(p, pl)), side)
        }
        val all = listOf(
            Format(tr("PDF: scheda con foto e tabella", "PDF: sheet with photo and table"), "pdf", "application/pdf") { PdfSheet.write(p, pl, flat(1800), it) },
            Format(tr("DXF: disegno per AutoCAD, in metri", "DXF: drawing for AutoCAD, in metres"), "dxf", "application/dxf") { it.write(Export.dxf(p, pl).toByteArray()) },
            Format(tr("CSV: tabella per Excel", "CSV: table for Excel"), "csv", "text/csv") { it.write(Export.csv(p, pl).toByteArray()) },
            Format(tr("PNG: foto raddrizzata", "PNG: straightened photo"), "png", "image/png") { o -> flat(2600).let { r -> Bitmap.createBitmap(r.pixels, r.width, r.height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o) } },
            Format(tr("Progetto per BoxMisura su computer", "Project for BoxMisura on a computer"), "boxmisura", "application/octet-stream") { Store.export(id, p, it) },
        )
        AlertDialog.Builder(this).setTitle(tr("Condividi o salva", "Share or save")).setItems(all.map { it.label }.toTypedArray()) { _, i ->
            val f = all[i]
            AlertDialog.Builder(this).setTitle(f.label.substringBefore(':')).setItems(arrayOf(tr("Condividi", "Share"), tr("Salva sul telefono", "Save to phone"))) { _, k -> make(f, share = k == 0) }.show()
        }.show()
    }

    private fun make(f: Format, share: Boolean) {
        val name = project.name.map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }.joinToString("").trim().trimStart('.').ifEmpty { "facciata" }
        val dir = FilesProvider.dir(this)
        io.execute {
            val r = runCatching {
                // Restano solo i file dell'ultima ora: quelli vecchi sono già stati ricevuti.
                dir.listFiles().orEmpty().filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }.forEach { it.delete() }
                File(dir, "$name.${f.ext}").also { file -> file.outputStream().use { f.write(it) } }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val file = r.getOrNull() ?: return@runOnUiThread ui.toast(tr("Non riesco a creare il file.", "The file cannot be created."))
                try {
                    if (share) {
                        val uri = FilesProvider.uri(this, file)
                        val i = Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", uri) }
                        startActivity(Intent.createChooser(i, file.name))
                    } else {
                        pending = file
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(f.mime).putExtra(Intent.EXTRA_TITLE, file.name), SAVE)
                    }
                } catch (e: ActivityNotFoundException) {
                    ui.toast(tr("Nessuna app disponibile per questa azione.", "No app can do this."))
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        val f = pending ?: return
        val uri: Uri = data?.data ?: return
        if (code != SAVE || result != RESULT_OK) return
        pending = null
        io.execute {
            val ok = runCatching { requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { o -> f.inputStream().use { it.copyTo(o) } } }.isSuccess
            runOnUiThread { ui.toast(if (ok) tr("Salvato", "Saved") else tr("Non riesco a salvare il file.", "The file cannot be saved.")) }
        }
    }

    private companion object {
        const val SAVE = 1
        const val WARN = 0xFFF5A524.toInt()
    }
}
