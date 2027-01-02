package com.marcosbox.boxmisura.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.marcosbox.boxmisura.FilesProvider
import com.marcosbox.boxmisura.Images
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.Store
import com.marcosbox.boxmisura.core.Basis
import com.marcosbox.boxmisura.core.Building
import com.marcosbox.boxmisura.core.Cost
import com.marcosbox.boxmisura.core.Detect
import com.marcosbox.boxmisura.core.Export
import com.marcosbox.boxmisura.core.FocalSource
import com.marcosbox.boxmisura.core.Geom
import com.marcosbox.boxmisura.core.Item
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.Net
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
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.math.abs

/** La foto con i quattro passi: piano, misure note, elementi, risultati. */
class EditorActivity : BaseActivity() {
    private lateinit var ui: Ui
    private lateinit var id: String
    private lateinit var canvas: CanvasView
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var tabs: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var footer: LinearLayout
    private lateinit var stage: FrameLayout
    private lateinit var viewSwitch: LinearLayout
    private lateinit var undoButton: ImageButton
    private lateinit var redoButton: ImageButton
    private val io = Executors.newSingleThreadExecutor()

    /** Tutto il progetto; [project] è il prospetto che si sta guardando. */
    private lateinit var building: Building
    private var index = 0
    lateinit var project: Project; private set
    var plane: Plane? = null; private set
    /** Ultima versione conclusa, quella salvata: serve per «Annulla». */
    private lateinit var last: Project
    /** Ogni prospetto ha la sua storia, riconosciuta dal nome della foto. */
    private val history = HashMap<String, Pair<ArrayList<Project>, ArrayList<Project>>>()
    private val undo get() = history.getOrPut(project.photo) { ArrayList<Project>() to ArrayList() }.first
    private val redo get() = history.getOrPut(project.photo) { ArrayList<Project>() to ArrayList() }.second

    var step = Step.PLANE; private set
    var tool = Tool.SELECT; private set
    var kind = Kind.FACADE; private set
    val draft = ArrayList<P>()
    var selected: Int? = null; private set

    /** Elemento proposto dal riconoscimento: si aggiunge al progetto solo dopo la conferma. */
    class Proposal(val item: Item, val score: Double, var removed: Boolean = false)
    var proposals: List<Proposal>? = null; private set
    private var threshold = Detect.DEFAULT_SCORE
    private var searching = false

    /** Copie in fila di un elemento, mostrate in anteprima sulla foto. */
    private data class Repeat(val index: Int, val nx: Int, val dx: Double, val left: Boolean, val ny: Int, val dy: Double, val up: Boolean)
    private var repeat: Repeat? = null
    var copies: List<Item> = emptyList(); private set
    /** Nome del file in cui la fotocamera scrive: sopravvive se il sistema chiude l'app nel frattempo. */
    private var shot: String? = null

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
            building = Store.load(id)
        } catch (e: Exception) {
            ui.toast(tr("Il progetto non si apre.", "The project cannot be opened."))
            return finish()
        }
        shot = state?.getString("shot")
        index = (state?.getInt("sheet") ?: 0).coerceIn(building.sheets.indices)
        project = building.sheets[index]
        last = project
        plane = project.solve()
        canvas = CanvasView(this)
        panel = ui.column()
        footer = ui.row()
        build()
        val saved = state?.getInt("step", -1) ?: -1
        go(if (saved in Step.values().indices && enabled(Step.values()[saved])) Step.values()[saved] else firstStep())
        loadPhoto()
    }

    private fun loadPhoto() {
        val p = project
        io.execute {
            val r = runCatching { Images.load(Store.photo(id, p), Images.DISPLAY) }
            runOnUiThread {
                // Nel frattempo si può essere passati a un altro prospetto.
                if (isDestroyed || project.photo != p.photo) return@runOnUiThread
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
        out.putInt("sheet", index)
        out.putString("shot", shot)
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
        for (v in listOf(canvas, panel, footer)) (v.parent as? ViewGroup)?.removeView(v)
        title = ui.oneLine(ui.text("", 17f, bold = true))
        subtitle = ui.oneLine(ui.text("", 13.5f, ui.accent))
        val names = ui.column(title, subtitle).apply {
            layoutParams = ui.lp(0, ui.dp(50), 1f, l = 4)
            gravity = Gravity.CENTER_VERTICAL
            background = ui.ripple(null, 10)
            isFocusable = true
            setOnClickListener { sheets() }
        }
        names()
        undoButton = ui.icon(R.drawable.ic_undo, tr("Annulla", "Undo")) { step(undo, redo) }
        redoButton = ui.icon(R.drawable.ic_redo, tr("Ripeti", "Redo")) { step(redo, undo) }
        val header = ui.row(ui.icon(R.drawable.ic_back, tr("Indietro", "Back")) { onBackPressed() }, names, undoButton, redoButton, ui.icon(R.drawable.ic_more, "Menu") { menu() })
        tabs = FrameLayout(this)
        // Foto originale o raddrizzata: l'interruttore sta sulla foto, perché cambia quello che si vede lì.
        viewSwitch = ui.row().apply { background = ui.shape(0xE61C1F25.toInt(), 22); setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) }
        stage = FrameLayout(this).apply {
            addView(canvas, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(viewSwitch, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(12) })
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        panel.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(10))
        footer.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(12))
        val controls = ui.column(scroll.apply { layoutParams = ui.lp(h = 0, weight = 1f) }, footer).apply { setBackgroundColor(ui.surface) }
        val wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = if (wide) {
            val side = ui.column(header, tabs, controls.apply { layoutParams = ui.lp(h = 0, weight = 1f) }).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.44f) }
            LinearLayout(this).apply { addView(stage, ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.56f)); addView(side) }
        } else {
            ui.column(header, tabs).apply {
                addView(stage, ui.lp(h = 0, weight = 0.56f))
                addView(controls, ui.lp(h = 0, weight = 0.44f))
            }
        }
        ui.setContent(root, ui.bg)
    }

    /** Nome del progetto e, sotto, il prospetto che si sta guardando. */
    private fun names() {
        title.text = building.title
        subtitle.text = "${project.name}${if (building.sheets.size > 1) " (${index + 1}/${building.sheets.size})" else ""}  ▾"
        subtitle.contentDescription = "${project.name}, ${tr("scegli o aggiungi un prospetto", "choose or add an elevation")}"
    }

    private fun rename() = ui.askText(tr("Nome del progetto", "Project name"), building.title) { edit(building.copy(title = it)) }

    // Prospetti.

    private fun sheets() {
        val rows = building.sheets.mapIndexed { i, p ->
            val net = p.solve()?.takeIf { it.scaled }?.let { p.totals(it).net }?.takeIf { it > 0 }
            Row(R.drawable.ic_k_facade, p.name, net?.let { "${num(it)} m²" } ?: tr("Da misurare", "To be measured"), on = i == index) { if (i != index) show(i) }
        } + listOf(
            Row(R.drawable.ic_plus, tr("Aggiungi un prospetto", "Add an elevation"), tr("La foto di un altro lato dell'edificio", "The photo of another side of the building")) { addSheet() },
            Row(R.drawable.ic_edit, tr("Rinomina questo prospetto", "Rename this elevation")) { ui.askText(tr("Nome del prospetto", "Elevation name"), project.name) { change(project.copy(name = it)); names() } },
        ) + if (building.sheets.size > 1) listOf(Row(R.drawable.ic_delete, tr("Elimina questo prospetto", "Delete this elevation"), danger = true) { removeSheet() }) else emptyList()
        ui.sheet(tr("Prospetti dell'edificio", "Elevations of the building"), rows)
    }

    private fun show(i: Int) {
        index = i
        project = building.sheets[i]
        last = project
        plane = project.solve()
        bitmap = null
        flat = null
        flatBitmap = null
        flatKey = null
        flatView = false
        selected = null
        kind = Kind.FACADE
        names()
        canvas.reset()
        go(if (enabled(step)) step else firstStep())
        loadPhoto()
    }

    private fun addSheet() = ui.sheet(tr("Aggiungi un prospetto", "Add an elevation"), listOf(
        Row(R.drawable.ic_camera, tr("Scatta una foto", "Take a photo")) {
            val f = File(FilesProvider.dir(this), "scatto-${System.currentTimeMillis()}.jpg")
            f.createNewFile()
            shot = f.name
            val uri = FilesProvider.uri(this, f)
            start(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", uri) }, CAMERA)
        },
        Row(R.drawable.ic_gallery, tr("Scegli dalla galleria", "Choose from the gallery")) { pick(PHOTO) },
    ))

    private fun pick(code: Int) = start(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), code)

    private fun start(i: Intent, code: Int) {
        try {
            startActivityForResult(i, code)
        } catch (e: ActivityNotFoundException) {
            ui.toast(tr("Nessuna app disponibile per questa azione.", "No app can do this."))
        }
    }

    private fun newSheet(after: () -> Unit = {}, input: () -> InputStream) {
        ui.toast(tr("Preparo la foto…", "Preparing the photo…"))
        val name = building.nextSheet()
        io.execute {
            val r = runCatching { Images.addSheet(id, input(), name) }
            after()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                r.onSuccess { p ->
                    building = building.copy(sheets = building.sheets + p.copy(minOpening = project.minOpening, reveal = project.reveal))
                    save()
                    show(building.sheets.size - 1)
                }.onFailure { ui.toast(it.message ?: tr("Non riesco ad aprire il file.", "The file cannot be opened.")) }
            }
        }
    }

    private fun removeSheet() = ui.confirm(tr("Eliminare il prospetto?", "Delete the elevation?"), "${project.name}: ${tr("la foto e le misure non si potranno recuperare.", "its photo and measurements cannot be recovered.")}", tr("Elimina", "Delete")) {
        val gone = Store.photo(id, project)
        history.remove(project.photo)
        building = building.copy(sheets = building.sheets.filterIndexed { i, _ -> i != index })
        show(index.coerceAtMost(building.sheets.size - 1))
        save()
        val first = building.sheets[0]
        io.execute { runCatching { gone.delete(); Images.thumbnail(Store.photo(id, first), Store.thumb(id)) } }
    }

    /** Cambia i dati comuni: nome, committente, computo. */
    private fun edit(b: Building) { building = b; save(); names(); refresh() }

    private fun menu() {
        val rows = arrayListOf(Row(R.drawable.ic_edit, tr("Rinomina il progetto", "Rename the project")) { rename() }, Row(R.drawable.ic_k_facade, tr("Prospetti dell'edificio", "Elevations of the building"), tr("Aggiungi, scegli, rinomina", "Add, choose, rename")) { sheets() })
        if (enabled(Step.RESULTS)) rows += Row(R.drawable.ic_share, tr("Condividi o salva", "Share or save"), "PDF, DXF, CSV, PNG") { export() }
        rows += Row(R.drawable.ic_distance, tr("Distanza di scatto", "Shooting distance"), if (project.distance > 0) "${num(project.distance)} m" else tr("Serve solo per le parti sporgenti", "Only needed for projecting parts")) { askDistance() }
        rows += Row(R.drawable.ic_help, tr("Come funziona", "How it works")) { startActivity(Intent(this, InfoActivity::class.java).putExtra("page", InfoActivity.GUIDE)) }
        rows += Row(R.drawable.ic_info, tr("Autore e informazioni", "Author and information")) { startActivity(Intent(this, InfoActivity::class.java).putExtra("page", InfoActivity.ABOUT)) }
        ui.sheet(building.title, rows)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (repeat != null) { repeat = null; refresh() } else if (proposals != null) { proposals = null; refresh() } else finish()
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
        names()
        selected = null
        draft.clear()
        proposals = null
        repeat = null
        save()
        if (enabled(step)) refresh() else go(firstStep())
    }

    /** `removeLast` di Kotlin 2.1 con compileSdk 35+ non esiste sui telefoni più vecchi. */
    private fun <T> ArrayList<T>.removeLastOrNull2(): T? = if (isEmpty()) null else removeAt(size - 1)

    private fun save() {
        building = building.copy(sheets = building.sheets.mapIndexed { i, s -> if (i == index) project else s })
        val b = building
        io.execute { runCatching { Store.save(id, b) }.onFailure { runOnUiThread { ui.toast(tr("Non riesco a salvare: controlla lo spazio libero.", "Cannot save: check the free space.")) } } }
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
        proposals = null
        repeat = null
        tool = Tool.SELECT
        if (s < Step.ITEMS) selected = null
        if (s <= Step.SCALE) flatView = false
        if (s == Step.SCALE && project.refs.isEmpty()) tool = Tool.REFERENCE
        if (s == Step.ITEMS && project.items.isEmpty()) { kind = Kind.FACADE; tool = Tool.RECT }
        refresh()
        (panel.parent as? ScrollView)?.scrollTo(0, 0)
    }

    fun select(i: Int?) { if (repeat == null) { selected = i; refresh() } }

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

    /** Prepara le copie in fila, con il passo degli elementi uguali già disegnati. */
    private fun startRepeat(i: Int) {
        val pl = plane ?: return
        val (dx, dy) = project.pitch(pl, i) ?: return
        val r = Repeat(i, 3, dx, false, 0, dy, false)
        // Se a destra non c'è posto si parte verso sinistra.
        repeat = if (copiesOf(r).isEmpty()) r.copy(left = true) else r
        tool = Tool.SELECT
        refresh()
    }

    private fun copiesOf(r: Repeat) = plane?.let { project.repeat(it, r.index, r.nx, if (r.left) -r.dx else r.dx, r.ny, if (r.up) -r.dy else r.dy) }.orEmpty()

    private fun applyRepeat() {
        var p = project
        for (q in copies) p = p.copy(items = p.items + q.copy(name = p.nextName(q.kind, q.shape)))
        repeat = null
        selected = null
        change(p)
    }

    private fun repeatPanel(r: Repeat) {
        lead(tr("Ripeti in fila", "Repeat in rows"))
        panel.addView(ui.note(tr("Copie uguali e allineate: il tratteggio mostra dove finiscono.", "Identical, aligned copies: the dashed outlines show where they go.")))
        fun block(label: String, n: Int, step: Double, back: Boolean, dirs: Pair<String, String>, set: (Int, Double, Boolean) -> Unit) {
            fun put(a: Int = n, b: Double = step, c: Boolean = back) { set(a, b, c); refresh() }
            panel.addView(ui.row(ui.text(label, 16f, bold = true).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4) },
                ui.icon(R.drawable.ic_minus, "$label: ${tr("una in meno", "one less")}", if (n > 0) ui.accent else ui.line) { if (n > 0) put(a = n - 1) },
                ui.figure("$n", 24f).apply { gravity = Gravity.CENTER; layoutParams = ui.lp(ui.dp(44)) },
                ui.icon(R.drawable.ic_plus, "$label: ${tr("una in più", "one more")}", ui.accent) { if (n < 60) put(a = n + 1) }))
            if (n > 0) panel.addView(pair(
                ui.button(if (back) dirs.second else dirs.first) { put(c = !back) },
                ui.button("${tr("Passo", "Spacing")} ${num(step)} m") { ui.askNumber(tr("Passo (m)", "Spacing (m)"), tr("Distanza tra lo stesso spigolo di due elementi vicini, non lo spazio vuoto in mezzo.", "Distance between the same edge of two neighbouring elements, not the gap between them."), step, 0.01, 100.0) { put(b = it) } },
            ).apply { layoutParams = ui.lp(t = 2, b = 8) })
        }
        block(tr("Copie di fianco", "Copies alongside"), r.nx, r.dx, r.left, tr("A destra", "To the right") to tr("A sinistra", "To the left")) { a, b, c -> repeat = r.copy(nx = a, dx = b, left = c) }
        block(tr("File sopra o sotto", "Rows above or below"), r.ny, r.dy, r.up, tr("In basso", "Below") to tr("In alto", "Above")) { a, b, c -> repeat = r.copy(ny = a, dy = b, up = c) }
        val n = copies.size
        foot(secondary(tr("Annulla", "Cancel")) { repeat = null; refresh() }, primary(if (n == 1) tr("Aggiungi 1 copia", "Add 1 copy") else "${tr("Aggiungi", "Add")} $n ${tr("copie", "copies")}", n > 0) { applyRepeat() })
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

    // Riconoscimento automatico.

    private fun recognise() {
        val b = bitmap ?: return
        val pl = plane ?: return
        val p = project
        searching = true
        selected = null
        draft.clear()
        tool = Tool.SELECT
        refresh()
        io.execute {
            val r = runCatching {
                val box = requireNotNull(Detect.area(p, pl))
                val side = Detect.side(box.hi.x - box.lo.x, box.hi.y - box.lo.y)
                val flat = Rectify.render(pixels(b), b.width, b.height, p, pl, box, side * 3)
                Detect.find(assets.open("riconoscimento.bin").use { Net(it) }, flat, p, pl).mapNotNull { f ->
                    Geom.rect(pl, f.lo, f.hi)?.let { Proposal(Item(f.kind, f.kind.label, Shape.RECT, it), f.score) }
                }
            }
            runOnUiThread {
                searching = false
                if (isDestroyed) return@runOnUiThread
                val found = r.getOrNull()
                when {
                    found == null -> ui.toast(tr("Il riconoscimento non è riuscito. Puoi disegnare gli elementi a mano.", "Recognition failed. You can draw the elements by hand."))
                    step != Step.ITEMS || project != p -> {}
                    found.isEmpty() -> ui.toast(tr("Nessun nuovo elemento trovato. Puoi disegnarli a mano.", "No new elements found. You can draw them by hand."))
                    else -> {
                        threshold = Detect.DEFAULT_SCORE
                        if (found.none { it.score >= threshold }) threshold = Detect.MIN_SCORE
                        proposals = found
                        flatView = true
                    }
                }
                refresh()
            }
        }
    }

    fun shown(p: Proposal) = p.score >= threshold

    fun toggle(p: Proposal) { p.removed = !p.removed; refresh() }

    private fun accept() {
        val l = proposals?.filter { shown(it) && !it.removed } ?: return
        proposals = null
        var p = project
        // Dall'alto a sinistra: così la numerazione segue i piani.
        val pl = plane ?: return
        fun pos(i: Item) = pl.toMetric(i.pts[0]) ?: P(0.0, 0.0)
        val rows = l.sortedBy { pos(it.item).y }
        val height = rows.map { q -> pos(q.item).let { a -> (pl.toMetric(q.item.pts[3])?.y ?: a.y) - a.y } }.sorted().let { h -> h.getOrElse(h.size / 2) { 1.0 } }
        val order = ArrayList<Proposal>()
        var row = ArrayList<Proposal>()
        for (q in rows) {
            if (row.isNotEmpty() && pos(q.item).y - pos(row[0].item).y > height * 0.6) { order += row.sortedBy { pos(it.item).x }; row = ArrayList() }
            row.add(q)
        }
        order += row.sortedBy { pos(it.item).x }
        for (q in order) p = p.copy(items = p.items + q.item.copy(name = p.nextName(q.item.kind, q.item.shape)))
        change(p)
    }

    // Comandi sotto la foto.

    private fun refresh() {
        if (flatView) updateFlat()
        if (selected?.let { it >= project.items.size } == true) selected = null
        copies = repeat?.let { copiesOf(it) }.orEmpty()
        canvas.invalidate()
        fun state(b: ImageButton, on: Boolean) { b.isEnabled = on; b.alpha = if (on) 1f else 0.35f }
        state(undoButton, undo.isNotEmpty())
        state(redoButton, redo.isNotEmpty())
        viewSwitch.visibility = if (step > Step.SCALE && plane != null) View.VISIBLE else View.GONE
        viewSwitch.removeAllViews()
        for ((on, l) in listOf(false to tr("Foto", "Photo"), true to tr("Raddrizzata", "Straightened"))) viewSwitch.addView(
            ui.text(l, 14f, if (on == flatView) ui.onAccent else 0xFFE8EAED.toInt(), bold = true).apply {
                gravity = Gravity.CENTER
                minHeight = ui.dp(38)
                setPadding(ui.dp(16), 0, ui.dp(16), 0)
                background = if (on == flatView) ui.shape(ui.accent, 19) else null
                contentDescription = if (on) tr("Foto raddrizzata", "Straightened photo") else tr("Foto originale", "Original photo")
                isSelected = on == flatView
                setOnClickListener { if (flatView != on) { flatView = on; refresh() } }
            })
        tabs.removeAllViews()
        tabs.addView(ui.rail(listOf(tr("Piano", "Plane"), tr("Misure", "Lengths"), tr("Elementi", "Elements"), tr("Risultati", "Results")), step.ordinal, { enabled(Step.values()[it]) }) { go(Step.values()[it]) })
        panel.removeAllViews()
        footer.removeAllViews()
        when {
            searching -> searchPanel()
            repeat != null -> repeatPanel(repeat!!)
            proposals != null -> proposalPanel(proposals.orEmpty())
            step == Step.PLANE -> planePanel()
            step == Step.SCALE -> scalePanel()
            step == Step.ITEMS -> itemsPanel()
            else -> resultsPanel()
        }
        footer.visibility = if (footer.childCount == 0) View.GONE else View.VISIBLE
    }

    private fun wide(v: View, t: Int = 8) = v.apply { layoutParams = ui.lp(t = t) }
    private fun warn(s: String) = panel.addView(ui.note(s, ui.warn))
    private fun lead(s: String) = panel.addView(ui.text(s, 18f, bold = true).apply { layoutParams = ui.lp(l = 4, r = 4) })
    /** Azioni fisse in fondo: la principale è sempre a destra. */
    private fun foot(vararg v: View) = v.forEachIndexed { i, b -> footer.addView(b.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (i == v.size - 1) 1.3f else 1f, l = if (i == 0) 0 else 8) }) }
    private fun secondary(l: String, enabled: Boolean = true, f: () -> Unit) = ui.button(l, enabled = enabled, onClick = f)
    private fun primary(l: String, enabled: Boolean = true, f: () -> Unit) = ui.button(l, primary = true, enabled = enabled, onClick = f)
    private fun pair(a: View, b: View) = ui.row(
        a.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8) },
        b.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) },
    ).apply { layoutParams = ui.lp(t = 8) }

    private fun planePanel() {
        if (project.plane == null) {
            val left = 4 - draft.size
            lead(if (left == 1) tr("Manca 1 angolo", "1 corner to go") else "${tr("Tocca", "Tap")} $left ${tr("angoli", "corners")}")
            panel.addView(ui.note(tr("Scegli qualcosa che nella realtà è un rettangolo: meglio l'intera facciata. Tieni premuto e muovi il dito per mirare con la lente, solleva per confermare. Con due dita ingrandisci.", "Pick something that is a rectangle in reality: ideally the whole facade. Hold and move your finger to aim with the magnifier, lift to confirm. Pinch to zoom.")))
            if (draft.isNotEmpty()) foot(secondary(tr("Togli l'ultimo punto", "Remove the last point")) { draft.removeAt(draft.size - 1); refresh() })
            return
        }
        lead(tr("Controlla la griglia", "Check the grid"))
        panel.addView(ui.note(tr("Deve seguire davanzali e spigoli. Trascina gli angoli per rifinire.", "It must follow sills and edges. Drag the corners to refine.")))
        foot(secondary(tr("Ricomincia", "Start over")) { change(project.copy(plane = null)) }, primary(tr("Continua", "Continue"), plane != null) { go(Step.SCALE) })
        val value = ui.figure(num(project.lens), 16f, ui.muted).apply { gravity = Gravity.END; layoutParams = ui.lp(ui.dp(52)) }
        val bar = SeekBar(this).apply {
            max = 60
            progress = Math.round(project.lens * 100).toInt() + 30
            contentDescription = tr("Distorsione dell'obiettivo", "Lens distortion")
            layoutParams = ui.lp(0, ui.dp(44), 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                    if (user) { live(project.copy(lens = (v - 30) / 100.0)); value.text = num(project.lens) }
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) = commit()
            })
        }
        panel.addView(ui.text(tr("Distorsione dell'obiettivo", "Lens distortion"), 15f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 10) })
        panel.addView(ui.row(bar, value))
        panel.addView(ui.note(tr("Cambiala solo se le linee dritte dell'edificio appaiono curve.", "Change it only if the building's straight lines look bent.")))
    }

    private fun scalePanel() {
        if (tool == Tool.REFERENCE) {
            lead(if (draft.isEmpty()) tr("Tocca il primo estremo", "Tap the first end") else tr("Tocca il secondo estremo", "Tap the second end"))
            panel.addView(ui.note(tr("Indica dove hai misurato, poi scrivi la lunghezza. Servono due misure, una orizzontale e una verticale: più sono lunghe, meglio è.", "Mark where you measured, then type the length. You need two, one horizontal and one vertical: the longer, the better.")))
            if (project.refs.isNotEmpty() || draft.isNotEmpty()) foot(secondary(tr("Annulla la misura", "Cancel this length")) { draft.clear(); tool = if (project.refs.isEmpty()) Tool.REFERENCE else Tool.SELECT; refresh() })
        }
        val pl = plane
        val n = project.refs.size
        project.refs.forEachIndexed { i, r ->
            // Con un errore di 2 pixel nel puntare gli estremi.
            val px = 200 / maxOf(1.0, Geom.dist(r.a, r.b))
            var info = "${tr("2 px di errore =", "2 px off =")} ±${num(px, 1)} %"
            var color = if (px < 1) ui.muted else ui.warn
            if (n > 2 && pl != null) {
                val a = pl.toMetric(r.a); val b = pl.toMetric(r.b)
                if (a != null && b != null) {
                    val e = (Geom.dist(a, b) / r.len - 1) * 100
                    info = "${tr("Risulta", "Comes out as")} ${num(Geom.dist(a, b))} m (${if (e > 0) "+" else ""}${num(e, 1)} %)"
                    color = if (abs(e) < 1) ui.ok else if (abs(e) < 3) ui.warn else ui.danger
                }
            }
            val name = ui.text("M${i + 1}", 15f, CanvasView.PINK, bold = true).apply { layoutParams = ui.lp(ui.dp(38)) }
            val texts = ui.column(ui.figure("${num(r.len)} m", 20f), ui.text(info, 13.5f, color)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            panel.addView(ui.row(name, texts, ui.icon(R.drawable.ic_edit, "${tr("Modifica", "Edit")} M${i + 1}", ui.muted) { askLength(r.a, r.b, i) },
                ui.icon(R.drawable.ic_delete, "${tr("Elimina", "Delete")} M${i + 1}", ui.muted) { change(project.copy(refs = project.refs.filterIndexed { k, _ -> k != i })) }).apply {
                background = ui.ripple(ui.shape(ui.raised, 14), 14)
                setPadding(ui.dp(14), ui.dp(6), ui.dp(2), ui.dp(6))
                layoutParams = ui.lp(b = 8)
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
        project.plane?.let { q ->
            fun free(a: P, b: P) = project.refs.none { it.a == a && it.b == b }
            fun side(a: P, b: P, l: String) = ui.button(l, enabled = free(a, b)) { draft.clear(); tool = Tool.SELECT; askLength(a, b) }
            if (free(q[3], q[2]) || free(q[0], q[3])) {
                panel.addView(ui.text(tr("Oppure scrivi le misure del rettangolo", "Or type the size of the rectangle"), 15f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 6) })
                panel.addView(pair(side(q[3], q[2], tr("Base", "Width")), side(q[0], q[3], tr("Altezza", "Height"))))
            }
        }
        if (tool != Tool.REFERENCE) foot(
            secondary(tr("Aggiungi misura", "Add a length")) { tool = Tool.REFERENCE; draft.clear(); refresh() },
            primary(tr("Continua", "Continue"), enabled(Step.ITEMS)) { go(Step.ITEMS) },
        )
    }

    private fun searchPanel() {
        panel.addView(ui.row(ProgressBar(this).apply { layoutParams = ui.lp(ui.dp(32), ui.dp(32), r = 14) }, ui.text(tr("Cerco finestre, porte e balconi…", "Looking for windows, doors and balconies…"), 17f, bold = true).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }).apply { layoutParams = ui.lp(l = 4, t = 8) })
        panel.addView(ui.note(tr("Tutto avviene sul telefono: la foto non viene inviata a nessuno.", "It all happens on the phone: the photo is not sent to anyone.")).apply { layoutParams = ui.lp(l = 4, t = 12) })
    }

    private fun proposalPanel(all: List<Proposal>) {
        fun counts(): String {
            val on = all.filter { shown(it) && !it.removed }
            return Kind.values().mapNotNull { k -> on.count { it.item.kind == k }.takeIf { it > 0 }?.let { "$it ${(if (it == 1) k.label else k.plural).lowercase()}" } }.joinToString(", ").ifEmpty { tr("Nessun elemento", "No elements") }
        }
        fun label() = all.count { shown(it) && !it.removed }.let { if (it == 1) tr("Aggiungi 1 elemento", "Add 1 element") else "${tr("Aggiungi", "Add")} $it ${tr("elementi", "elements")}" }
        val title = ui.text(counts(), 18f, bold = true).apply { layoutParams = ui.lp(l = 4, r = 4) }
        panel.addView(title)
        panel.addView(ui.note(tr("Controlla sulla foto: tocca un elemento per toglierlo o rimetterlo. I bordi si correggono dopo averli aggiunti.", "Check on the photo: tap an element to remove it or put it back. You can adjust the edges after adding them.")))
        val add = primary(label(), all.any { shown(it) && !it.removed }) { accept() }
        val bar = SeekBar(this).apply {
            val steps = 100
            max = steps
            progress = ((MAX_THRESHOLD - threshold) / (MAX_THRESHOLD - Detect.MIN_SCORE) * steps).toInt()
            contentDescription = tr("Quanti elementi proporre", "How many elements to propose")
            layoutParams = ui.lp(h = ui.dp(44))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                    if (!user) return
                    threshold = MAX_THRESHOLD - (MAX_THRESHOLD - Detect.MIN_SCORE) * v / steps
                    title.text = counts()
                    add.text = label()
                    canvas.invalidate()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) = refresh()
            })
        }
        panel.addView(bar)
        panel.addView(ui.row(ui.text(tr("Solo i più sicuri", "Only the surest"), 13.5f, ui.muted).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4) }, ui.text(tr("Anche i dubbi", "Doubtful ones too"), 13.5f, ui.muted).apply { layoutParams = ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, r = 4) }))
        foot(secondary(tr("Scarta", "Discard")) { proposals = null; refresh() }, add)
    }

    private fun itemsPanel() {
        val i = selected
        if (i != null) {
            itemCard(i)
            foot(secondary(tr("Fatto", "Done")) { select(null) }, primary(tr("Vedi i risultati", "See the results")) { go(Step.RESULTS) })
            return
        }
        if (draft.isEmpty()) {
            if (project.items.none { it.kind == Kind.FACADE && it.shape != Shape.LINE }) project.plane?.let { q ->
                panel.addView(ui.iconButton(R.drawable.ic_k_facade, tr("Il rettangolo è tutta la facciata", "The rectangle is the whole facade")) {
                    change(project.copy(items = project.items + Item(Kind.FACADE, project.nextName(Kind.FACADE, Shape.RECT), Shape.RECT, q)))
                    kind = Kind.WINDOW
                    tool = Tool.SELECT
                    refresh()
                }.apply { layoutParams = ui.lp(b = 8) })
            }
        }
        // In evidenza finché non c'è nulla, poi sotto gli strumenti per correggere.
        val first = project.items.none { it.kind != Kind.FACADE }
        val find = ui.iconButton(R.drawable.ic_wand, if (first) tr("Trova gli elementi", "Find elements") else tr("Trova altri elementi", "Find more elements"), primary = first) { recognise() }
        if (first && draft.isEmpty()) panel.addView(find.apply { layoutParams = ui.lp(b = 10) })
        val shapes = tool == Tool.RECT || tool == Tool.POLY
        panel.addView(ui.row(*Kind.values().map { k ->
            ui.tile(k.icon, k.short, k.color, shapes && kind == k) { kind = k; if (!shapes) tool = Tool.RECT; draft.clear(); refresh() }
        }.toTypedArray()))
        panel.addView(ui.row(*listOf(Triple(Tool.SELECT, R.drawable.ic_move, tr("Sposta", "Move")), Triple(Tool.RECT, R.drawable.ic_rect, tr("Rettangolo", "Rectangle")), Triple(Tool.POLY, R.drawable.ic_poly, tr("Poligono", "Polygon")), Triple(Tool.LINE, R.drawable.ic_line, tr("Distanza", "Distance"))).map { (t, icon, l) ->
            ui.tile(icon, l, ui.ink, tool == t) { tool = t; draft.clear(); refresh() }
        }.toTypedArray()).apply { background = ui.shape(ui.raised, 16); setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3)); layoutParams = ui.lp(t = 8, b = 6) })
        panel.addView(ui.note(when (tool) {
            Tool.RECT -> "${kind.label}: ${if (draft.isEmpty()) tr("tocca un angolo, poi quello opposto.", "tap a corner, then the opposite one.") else tr("ora l'angolo opposto.", "now the opposite corner.")}"
            Tool.POLY -> "${kind.label}: ${tr("tocca ogni vertice, poi chiudi.", "tap each vertex, then close.")}"
            Tool.LINE -> tr("Tocca i due estremi.", "Tap the two ends.")
            else -> tr("Tocca un elemento per modificarlo.", "Tap an element to edit it.")
        }))
        if (draft.isNotEmpty()) {
            val back = secondary(tr("Togli il punto", "Remove the point")) { draft.removeAt(draft.size - 1); refresh() }
            if (tool == Tool.POLY) foot(back, primary(tr("Chiudi il poligono", "Close the polygon"), draft.size >= 3) { closePoly() }) else foot(back)
        } else if (project.items.isNotEmpty()) {
            if (!first) panel.addView(find.apply { layoutParams = ui.lp(t = 4) })
            itemList()
            foot(primary(tr("Vedi i risultati", "See the results")) { go(Step.RESULTS) })
        }
    }

    private fun line(k: String, v: String, sp: Float = 15f, color: Int = ui.ink) = ui.row(
        ui.text(k, sp, ui.muted).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }, ui.figure(v, sp + 2, color),
    ).apply { setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) }

    private fun itemCard(i: Int) {
        val it = project.items[i]
        val pl = plane ?: return
        panel.addView(ui.row(ui.image(it.kind.icon, it.kind.color), ui.oneLine(ui.text(it.name, 18f, bold = true)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10) },
            ui.icon(R.drawable.ic_close, tr("Chiudi", "Close"), ui.muted) { select(null) }).apply { setPadding(ui.dp(4), 0, 0, 0) })
        project.measure(pl, it)?.let { m ->
            if (it.shape == Shape.LINE) panel.addView(ui.figure("${num(m.length)} m", 28f).apply { layoutParams = ui.lp(l = 4) })
            else {
                panel.addView(ui.row(ui.figure("${num(m.width)} × ${num(m.height)} m", 26f).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4) }, ui.figure("${num(m.area)} m²", 26f, ui.accent)))
                panel.addView(line(tr("Perimetro", "Perimeter"), "${num(m.length)} m"))
            }
            if (m.crossed) panel.addView(ui.note(tr("I lati si incrociano: la superficie non è valida.", "The sides cross: the area is not valid."), ui.danger))
        }
        if (it.depth != 0.0) {
            panel.addView(line(tr("Sporge di", "Projects by"), "${num(it.depth)} m"))
            if (project.distance <= 0) panel.addView(ui.note(tr("Per correggere la sporgenza serve la distanza di scatto.", "The shooting distance is needed to correct the projection."), ui.warn))
        }
        val acts = arrayListOf<View>(
            ui.tile(R.drawable.ic_edit, tr("Nome", "Name"), ui.ink) { ui.askText(tr("Nome", "Name"), it.name) { n -> updateItem(i) { o -> o.copy(name = n) } } },
            ui.tile(R.drawable.ic_copy, tr("Duplica", "Duplicate"), ui.ink) { duplicate(i) },
            ui.tile(R.drawable.ic_repeat, tr("In fila", "In rows"), ui.ink) { startRepeat(i) },
        )
        if (it.shape != Shape.LINE) acts += ui.tile(R.drawable.ic_tag, tr("Tipo", "Type"), ui.ink) {
            ui.sheet(tr("Tipo di elemento", "Element type"), Kind.values().map { k -> Row(k.icon, k.label, on = k == it.kind) { updateItem(i) { o -> o.copy(kind = k) } } })
        }
        acts += ui.tile(R.drawable.ic_depth, tr("Sporgenza", "Projection"), ui.ink) {
            ui.askNumber(tr("Sporgenza (m)", "Projection (m)"), tr("Quanto esce dal piano della facciata. Negativo se rientra.", "How far it stands out from the facade plane. Negative if recessed."), it.depth, -20.0, 20.0) { v ->
                updateItem(i) { o -> o.copy(depth = v) }
                if (v != 0.0 && project.distance <= 0) askDistance()
            }
        }
        acts += ui.tile(R.drawable.ic_delete, tr("Elimina", "Delete"), ui.danger) { selected = null; change(project.copy(items = project.items.filterIndexed { k, _ -> k != i })) }
        panel.addView(ui.row(*acts.toTypedArray()).apply { background = ui.shape(ui.raised, 16); setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3)); layoutParams = ui.lp(t = 10) })
        panel.addView(ui.note(tr("Trascina i vertici per correggere, l'interno per spostare.", "Drag the vertices to correct, the inside to move.")).apply { layoutParams = ui.lp(l = 4, t = 10) })
    }

    private fun askDistance() = ui.askNumber(tr("Distanza di scatto (m)", "Shooting distance (m)"), tr("Distanza tra la fotocamera e la facciata, uguale per tutti gli elementi.", "Distance between the camera and the facade, the same for all elements."), project.distance, 0.0, 1000.0) { change(project.copy(distance = it)) }

    private fun itemList() {
        val pl = plane ?: return
        panel.addView(ui.text(tr("Elementi disegnati", "Drawn elements"), 15f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 12, b = 4) })
        project.items.forEachIndexed { i, it ->
            val name = ui.oneLine(ui.text(it.name, 15.5f)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 12, r = 8) }
            panel.addView(ui.row(ui.image(it.kind.icon, it.kind.color, 20), name, ui.figure(project.measure(pl, it)?.let { m -> Export.short(it, m) } ?: "–", 16f, ui.muted)).apply {
                minimumHeight = ui.dp(48)
                setPadding(ui.dp(4), 0, ui.dp(4), 0)
                background = ui.ripple(null, 10)
                setOnClickListener { _ -> if (step != Step.ITEMS) go(Step.ITEMS); tool = Tool.SELECT; draft.clear(); select(i); (panel.parent as? ScrollView)?.smoothScrollTo(0, 0) }
            })
        }
    }

    private fun resultsPanel() {
        val pl = plane ?: return
        val t = project.totals(pl)
        panel.addView(ui.text(tr("Superficie netta", "Net area"), 15f, ui.muted).apply { layoutParams = ui.lp(l = 4) })
        panel.addView(FrameLayout(this).apply {
            addView(View(this@EditorActivity).apply { background = Quota(resources.displayMetrics.density, ui.accent) })
            addView(ui.figure("${num(t.net)} m²", 42f).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, ui.dp(14)) })
            layoutParams = ui.lp(h = ui.dp(74), b = 6)
        })
        panel.addView(line(tr("Superficie lorda", "Gross area"), "${num(t.gross)} m²"))
        panel.addView(line(tr("Aperture detratte", "Openings deducted"), "${num(t.deducted)} m²"))
        if (t.deducted != t.openings) panel.addView(line(tr("Aperture totali", "All openings"), "${num(t.openings)} m²"))
        if (t.reveals > 0) panel.addView(line(tr("Spallette", "Reveals"), "${num(t.reveals)} m²"))
        if (t.gross == 0.0) warn(tr("Manca la facciata: disegnala per avere la superficie netta.", "There is no facade yet: draw it to get the net area."))
        if (t.outside > 0 && t.gross > 0) warn(if (t.outside == 1) tr("Un'apertura è fuori dalla facciata, ma viene detratta lo stesso.", "One opening is outside the facade but is still deducted.") else "${t.outside} ${tr("aperture sono fuori dalla facciata, ma vengono detratte lo stesso.", "openings are outside the facade but are still deducted.")}")
        if (!pl.twoDirections) warn(tr("Le misure note sono in una sola direzione: altezze o larghezze sono stimate.", "The known lengths are in one direction only: heights or widths are estimated."))
        val min = if (project.minOpening > 0) "${tr("Detrai aperture da", "Deduct openings from")} ${num(project.minOpening)} m²" else tr("Detrai tutte le aperture (cambia)", "Deduct all openings (change)")
        panel.addView(wide(ui.button(min) {
            ui.askNumber(tr("Detrai solo le aperture da (m²)", "Only deduct openings from (m²)"), tr("Vuoto per pieno: le aperture più piccole restano nel computo. Con 0 si detraggono tutte.", "Smaller openings stay in the count. With 0 all of them are deducted."), project.minOpening, 0.0, 100.0) { change(project.copy(minOpening = it)) }
        }))
        panel.addView(wide(ui.button(if (project.reveal > 0) "${tr("Spallette profonde", "Reveals deep")} ${num(project.reveal)} m" else tr("Conta anche le spallette", "Count the reveals too")) {
            ui.askNumber(tr("Profondità delle spallette (m)", "Depth of the reveals (m)"), tr("Lati e architrave delle aperture detratte. Con 0 non si contano.", "Sides and lintel of the deducted openings. With 0 they are not counted."), project.reveal, 0.0, 3.0) { change(project.copy(reveal = it)) }
        }))
        buildingPanel()
        panel.addView(ui.text(tr("Per tipo", "By type"), 15f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 14, b = 4) })
        t.byKind.forEach { (k, n, a) -> panel.addView(ui.row(ui.image(k.icon, k.color, 20), line("${k.plural} ($n)", "${num(a)} m²").apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 8) }).apply { setPadding(ui.dp(4), 0, 0, 0) }) }
        itemList()
        foot(ui.iconButton(R.drawable.ic_share, tr("Condividi o salva", "Share or save"), primary = true) { export() })
    }

    /** Totali di tutti i prospetti, computo e dati per il PDF. */
    private fun buildingPanel() {
        fun head(s: String) = panel.addView(ui.text(s, 15f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 18, b = 4) })
        val total = building.totals()
        if (building.sheets.size > 1) {
            head(tr("Tutto l'edificio", "Whole building"))
            val done = building.measured()
            done.forEach { (p, pl) -> panel.addView(line(p.name, "${num(p.totals(pl).net)} m²")) }
            panel.addView(line(tr("Superficie netta totale", "Total net area"), "${num(total.net)} m²", 16f, ui.accent))
            val missing = building.sheets.size - done.size
            if (missing > 0) warn(if (missing == 1) tr("Un prospetto è ancora da misurare e non è nei totali.", "One elevation is still to be measured and is not in the totals.") else "$missing ${tr("prospetti sono ancora da misurare e non sono nei totali.", "elevations are still to be measured and are not in the totals.")}")
        }
        panel.addView(ui.iconButton(R.drawable.ic_plus, tr("Aggiungi un altro prospetto", "Add another elevation")) { addSheet() }.apply { layoutParams = ui.lp(t = 12) })
        head(tr("Computo", "Cost estimate"))
        if (building.costs.isEmpty()) panel.addView(ui.note(tr("Aggiungi una lavorazione e scrivi il tuo prezzo: le quantità arrivano dalle misure.", "Add a job and type your own price: the quantities come from the measurements.")))
        val rows = building.bill(total)
        building.costs.forEachIndexed { i, c ->
            val (q, a) = rows[i]
            val texts = ui.column(ui.oneLine(ui.text(c.name, 16f, bold = true)), ui.oneLine(ui.text("${num(q)} ${c.basis.unit} × € ${Export.money(c.price)}", 13.5f, ui.muted))).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8) }
            panel.addView(ui.row(texts, ui.figure("€ ${Export.money(a)}", 19f)).apply {
                background = ui.ripple(ui.shape(ui.raised, 14), 14)
                setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
                layoutParams = ui.lp(b = 8)
                isFocusable = true
                setOnClickListener { costMenu(i) }
            })
        }
        if (rows.isNotEmpty()) panel.addView(line(tr("Totale", "Total"), "€ ${Export.money(rows.sumOf { it.second })}", 18f, ui.accent))
        panel.addView(ui.iconButton(R.drawable.ic_costs, tr("Aggiungi una voce", "Add an item")) {
            val jobs = listOf(
                tr("Ponteggio", "Scaffolding") to Basis.GROSS, tr("Intonaco", "Render") to Basis.NET_REVEALS, tr("Pittura", "Paint") to Basis.NET_REVEALS,
                tr("Cappotto", "Insulation") to Basis.NET, tr("Infissi", "Window frames") to Basis.OPENINGS, tr("Altra voce", "Other item") to Basis.NET,
            )
            ui.sheet(tr("Aggiungi una voce", "Add an item"), jobs.map { (n, b) -> Row(R.drawable.ic_costs, n, b.label) { askPrice(Cost(n, b, 0.0)) { edit(building.copy(costs = building.costs + it)) } } })
        })
        head(tr("Intestazione del PDF", "PDF heading"))
        fun field(icon: Int, l: String, v: String, f: () -> Unit) = panel.addView(ui.row(ui.image(icon, ui.accent, 22), ui.column(ui.text(l, 13.5f, ui.muted), ui.oneLine(ui.text(v.lines().filter { it.isNotBlank() }.joinToString(", ").ifEmpty { "–" }, 15.5f))).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 14) }).apply {
            minimumHeight = ui.dp(54)
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
            background = ui.ripple(null, 10)
            isFocusable = true
            setOnClickListener { f() }
        })
        val client = tr("Committente", "Client"); val address = tr("Indirizzo dell'edificio", "Building address")
        field(R.drawable.ic_person, client, building.client) { ui.askText(client, building.client, empty = true) { edit(building.copy(client = it)) } }
        field(R.drawable.ic_building, address, building.address) { ui.askText(address, building.address, empty = true) { edit(building.copy(address = it)) } }
        val same = tr("Resta uguale in tutti i progetti.", "It stays the same in every project.")
        val studio = tr("Il tuo studio o la tua impresa", "Your practice or company"); val contacts = tr("Indirizzo e recapiti dello studio", "Practice address and contacts")
        field(R.drawable.ic_tag, studio, Store.studioName) { ui.askText(studio, Store.studioName, empty = true, message = same) { Store.studioName = it; refresh() } }
        field(R.drawable.ic_mail, contacts, Store.studioLines) { ui.askText(contacts, Store.studioLines, empty = true, lines = 4, message = same) { Store.studioLines = it; refresh() } }
        field(R.drawable.ic_gallery, "Logo", if (Store.logo.exists()) tr("Scelto", "Chosen") else "") {
            if (!Store.logo.exists()) pick(LOGO)
            else ui.sheet("Logo", listOf(Row(R.drawable.ic_gallery, tr("Cambia logo", "Change logo")) { pick(LOGO) }, Row(R.drawable.ic_delete, tr("Togli il logo", "Remove the logo"), danger = true) { Store.logo.delete(); refresh() }))
        }
    }

    private fun askPrice(c: Cost, done: (Cost) -> Unit) = ui.askNumber("${c.name} (€${if (c.basis == Basis.COUNT) "" else "/${c.basis.unit}"})", "${tr("Il tuo prezzo unitario, calcolato su:", "Your unit price, based on:")} ${c.basis.label.lowercase()}", c.price, 0.0, 1_000_000.0) { done(c.copy(price = it)) }

    private fun costMenu(i: Int) {
        val c = building.costs[i]
        fun put(n: Cost) = edit(building.copy(costs = building.costs.mapIndexed { k, o -> if (k == i) n else o }))
        ui.sheet(c.name, listOf(
            Row(R.drawable.ic_costs, tr("Prezzo", "Price"), "€ ${Export.money(c.price)}") { askPrice(c) { put(it) } },
            Row(R.drawable.ic_table, tr("Calcolata su", "Based on"), c.basis.label) { ui.sheet(tr("Calcolata su", "Based on"), Basis.values().map { b -> Row(R.drawable.ic_table, b.label, b.unit, on = b == c.basis) { put(c.copy(basis = b)) } }) },
            Row(R.drawable.ic_edit, tr("Rinomina", "Rename")) { ui.askText(tr("Nome", "Name"), c.name) { put(c.copy(name = it)) } },
            Row(R.drawable.ic_delete, tr("Togli la voce", "Remove the item"), danger = true) { edit(building.copy(costs = building.costs.filterIndexed { k, _ -> k != i })) },
        ))
    }

    // Esportazione.

    private class Format(val icon: Int, val label: String, val note: String, val ext: String, val mime: String, val write: (OutputStream) -> Unit)

    private var pending: File? = null

    private fun export() {
        val pl = plane ?: return
        val p = project
        val w = building
        val shown = bitmap
        fun flat(q: Project, plane: Plane, side: Int): Rectified {
            val b = if (q.photo == p.photo && shown != null) shown else Images.load(Store.photo(id, q), Images.DISPLAY)
            return Rectify.render(pixels(b), b.width, b.height, q, plane, requireNotNull(Rectify.itemsExtent(q, plane)), side)
        }
        val studio = Store.studioName.trim()
        val lines = Store.studioLines.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        val all = listOf(
            Format(R.drawable.ic_sheet, "PDF", tr("Foto, disegno in scala, tabelle e computo", "Photo, scale drawing, tables and costs"), "pdf", "application/pdf") { PdfSheet.write(w, studio, lines, if (Store.logo.exists()) BitmapFactory.decodeFile(Store.logo.path) else null, { q, k -> flat(q, k, 1500) }, it) },
            Format(R.drawable.ic_drawing, "DXF", tr("Disegno per AutoCAD, in metri", "Drawing for AutoCAD, in metres"), "dxf", "application/dxf") { it.write(Export.dxf(w).toByteArray()) },
            Format(R.drawable.ic_table, "CSV", tr("Tabella per Excel", "Table for Excel"), "csv", "text/csv") { it.write(Export.csv(w).toByteArray()) },
            Format(R.drawable.ic_gallery, "PNG", tr("Foto raddrizzata", "Straightened photo"), "png", "image/png") { o -> flat(p, pl, 2600).let { r -> Bitmap.createBitmap(r.pixels, r.width, r.height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o) } },
            Format(R.drawable.ic_computer, tr("Progetto BoxMisura", "BoxMisura project"), tr("Da riaprire sul computer o su un altro telefono", "To reopen on a computer or another phone"), "boxmisura", "application/octet-stream") { Store.export(id, w, it) },
        )
        ui.sheet(tr("Condividi o salva", "Share or save"), all.map { f ->
            Row(f.icon, f.label, f.note) {
                ui.sheet(f.label, listOf(
                    Row(R.drawable.ic_share, tr("Condividi", "Share"), tr("Email, WhatsApp, Drive…", "Email, WhatsApp, Drive…")) { make(f, share = true) },
                    Row(R.drawable.ic_save, tr("Salva sul telefono", "Save to phone")) { make(f, share = false) },
                ))
            }
        })
    }

    private fun make(f: Format, share: Boolean) {
        val name = building.title.map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }.joinToString("").trim().trimStart('.').ifEmpty { "facciata" }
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
        if (!::building.isInitialized) return
        if (code == CAMERA) {
            val f = File(FilesProvider.dir(this), shot ?: return)
            shot = null
            if (result == RESULT_OK && f.length() > 0) newSheet({ f.delete() }) { f.inputStream() } else f.delete()
            return
        }
        if (code == PHOTO || code == LOGO) {
            val from = data?.data?.takeIf { result == RESULT_OK } ?: return
            val input = { contentResolver.openInputStream(from) ?: throw java.io.IOException(from.toString()) }
            if (code == PHOTO) return newSheet(input = input)
            io.execute {
                val ok = runCatching { Images.saveLogo(input(), Store.logo) }.isSuccess
                runOnUiThread { if (!isDestroyed) { if (!ok) ui.toast(tr("Non riesco a leggere questa immagine.", "This image cannot be read.")); refresh() } }
            }
            return
        }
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
        const val CAMERA = 2
        const val PHOTO = 3
        const val LOGO = 4
        const val MAX_THRESHOLD = 0.75
    }
}
