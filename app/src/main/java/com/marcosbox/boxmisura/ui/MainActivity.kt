package com.marcosbox.boxmisura.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import com.marcosbox.boxmisura.FilesProvider
import com.marcosbox.boxmisura.Images
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.Store
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.tr
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import kotlin.concurrent.thread

/** Elenco dei progetti e scelta della foto. */
class MainActivity : BaseActivity() {
    private lateinit var ui: Ui
    private lateinit var list: LinearLayout
    private lateinit var busy: View
    /** Nome del file in cui la fotocamera scrive: sopravvive se il sistema chiude l'app nel frattempo. */
    private var shot: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        shot = state?.getString("shot")
        ui = Ui(this)
        val header = ui.row(
            ImageView(this).apply { setImageResource(R.drawable.ic_mark); layoutParams = ui.lp(ui.dp(44), ui.dp(44), l = 14) },
            ui.text("BoxMisura", 22f, bold = true).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10) },
            ui.icon(R.drawable.ic_more, "Menu") { menu() },
        ).apply { setPadding(0, ui.dp(8), ui.dp(6), ui.dp(8)) }
        busy = ui.row(ProgressBar(this).apply { layoutParams = ui.lp(ui.dp(24), ui.dp(24), r = 12) }, ui.text(tr("Preparo la foto…", "Preparing the photo…"), 15f)).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(10), 0, 0)
            visibility = View.GONE
        }
        list = ui.column().apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(24)) }
        val scroll = ScrollView(this).apply { addView(list); layoutParams = ui.lp(h = 0, weight = 1f) }
        // Le due azioni principali restano in basso, dove arriva il pollice.
        val bar = ui.row(
            ui.iconButton(R.drawable.ic_camera, tr("Scatta una foto", "Take a photo"), primary = true) { camera() }.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f, r = 8) },
            ui.iconButton(R.drawable.ic_gallery, tr("Galleria", "Gallery")) { pick("image/*", PHOTO) }.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) },
        ).apply { setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(12)) }
        ui.setContent(ui.column(header, scroll, busy, bar), ui.bg)
        if (state == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("shot", shot)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        val all = Store.list()
        if (all.isEmpty()) {
            list.addView(ElevationView(ui).apply { layoutParams = ui.lp(h = ui.dp(250), t = 8) })
            list.addView(ui.text(tr("Fotografa una facciata, scrivi due misure e ottieni tutte le altre", "Photograph a facade, type two lengths and get all the others"), 22f, bold = true).apply { layoutParams = ui.lp(l = 4, t = 18, r = 4) })
            list.addView(ui.text(tr("Finestre, porte e balconi li cerca l'app. Superfici e dimensioni si esportano in PDF, DXF e CSV.", "The app looks for windows, doors and balconies. Areas and sizes export to PDF, DXF and CSV."), 16f, ui.muted).apply { layoutParams = ui.lp(l = 4, t = 8, r = 4, b = 16) })
            list.addView(ui.iconButton(R.drawable.ic_building, tr("Prova con un esempio", "Try an example")) { example() })
            list.addView(ui.iconButton(R.drawable.ic_help, tr("Come funziona", "How it works")) { info(InfoActivity.GUIDE) }.apply { layoutParams = ui.lp(t = 8) })
            return
        }
        all.forEach { list.addView(card(it)) }
    }

    /** Scheda di un progetto: la foto, e sotto il nome e la superficie netta. */
    private fun card(e: Store.Entry): View {
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            BitmapFactory.decodeFile(Store.thumb(e.id).path)?.let { setImageBitmap(it) }
            setBackgroundColor(ui.line)
            layoutParams = ui.lp(h = ui.dp(150))
        }
        val n = e.building.sheets.sumOf { it.items.size }
        val sheets = e.building.sheets.size
        val age = System.currentTimeMillis() - e.modified
        val whenText = if (age < DateUtils.MINUTE_IN_MILLIS) tr("adesso", "just now") else DateUtils.getRelativeTimeSpanString(e.modified, e.modified + age, DateUtils.MINUTE_IN_MILLIS)
        val count = if (n == 0) tr("Da misurare", "To be measured") else if (sheets > 1) "$sheets ${tr("prospetti", "elevations")}" else "$n ${if (n == 1) tr("elemento", "element") else tr("elementi", "elements")}"
        val texts = ui.column(ui.oneLine(ui.text(e.building.title, 17f, bold = true)), ui.oneLine(ui.text("$count, $whenText", 14f, ui.muted)))
            .apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8) }
        val net = e.building.totals().net.takeIf { it > 0 }
        val row = ui.row(texts)
        if (net != null) row.addView(ui.figure("${num(net)} m²", 21f, ui.accent))
        row.addView(ui.icon(R.drawable.ic_more, "${tr("Azioni per", "Actions for")} ${e.building.title}", ui.muted) { actions(e) })
        row.setPadding(ui.dp(14), ui.dp(8), ui.dp(2), ui.dp(8))
        return ui.column(img, row).apply {
            background = ui.shape(ui.surface, 18)
            foreground = ui.ripple(null, 18)
            clipToOutline = true
            isFocusable = true
            contentDescription = e.building.title
            layoutParams = ui.lp(b = 14)
            setOnClickListener { edit(e.id) }
        }
    }

    private fun actions(e: Store.Entry) = ui.sheet(e.building.title, listOf(
        Row(R.drawable.ic_edit, tr("Rinomina", "Rename")) { ui.askText(tr("Nome del progetto", "Project name"), e.building.title) { Store.save(e.id, e.building.copy(title = it)); refresh() } },
        Row(R.drawable.ic_delete, tr("Elimina", "Delete"), danger = true) {
            ui.confirm(tr("Eliminare il progetto?", "Delete the project?"), "${e.building.title}: ${tr("foto e misure non si potranno recuperare.", "photos and measurements cannot be recovered.")}", tr("Elimina", "Delete")) { Store.delete(e.id); refresh() }
        },
    ))

    private fun menu() = ui.sheet("BoxMisura", listOf(
        Row(R.drawable.ic_folder, tr("Apri un progetto", "Open a project"), tr("File .boxmisura, anche dal computer", ".boxmisura file, also from a computer")) { pick("*/*", PROJECT) },
        Row(R.drawable.ic_building, tr("Apri l'esempio", "Open the example")) { example() },
        Row(R.drawable.ic_help, tr("Come funziona", "How it works")) { info(InfoActivity.GUIDE) },
        Row(R.drawable.ic_theme, tr("Tema", "Theme"), themes.first { it.first == Store.theme }.second) { theme() },
        Row(R.drawable.ic_info, tr("Autore e informazioni", "Author and information")) { info(InfoActivity.ABOUT) },
    ))

    private val themes get() = listOf("dark" to tr("Scuro", "Dark"), "light" to tr("Chiaro", "Light"), "system" to tr("Come il telefono", "Same as phone"))

    private fun theme() = ui.sheet(tr("Tema", "Theme"), themes.map { (k, l) -> Row(R.drawable.ic_theme, l, on = k == Store.theme) { if (Store.theme != k) { Store.theme = k; recreate() } } })

    private fun info(page: String) = startActivity(Intent(this, InfoActivity::class.java).putExtra("page", page))

    private fun start(i: Intent, code: Int) {
        try {
            startActivityForResult(i, code)
        } catch (e: ActivityNotFoundException) {
            ui.toast(tr("Nessuna app disponibile per questa azione.", "No app can do this."))
        }
    }

    private fun pick(type: String, code: Int) = start(Intent(Intent.ACTION_GET_CONTENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE), code)

    private fun camera() {
        val f = File(FilesProvider.dir(this), "scatto-${System.currentTimeMillis()}.jpg")
        f.createNewFile()
        shot = f.name
        val uri = FilesProvider.uri(this, f)
        start(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", uri) }, CAMERA)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code == CAMERA) {
            val f = File(FilesProvider.dir(this), shot ?: return)
            shot = null
            if (result == RESULT_OK && f.length() > 0) work({ f.delete() }) { Images.newProject(f.inputStream(), defaultName()) } else f.delete()
        } else if (result == RESULT_OK) data?.data?.let { open(it) }
    }

    private fun defaultName() = "${tr("Facciata", "Facade")} ${DateUtils.formatDateTime(this, System.currentTimeMillis(), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)}"

    private fun receive(i: Intent?) {
        val uri = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        // Solo contenuti di altre app: un indirizzo «file» potrebbe puntare ai dati interni di BoxMisura.
        if (uri.scheme == "content" && uri.authority != "$packageName.files") open(uri)
    }

    /** Foto o progetto: lo si capisce dal contenuto, perché il tipo dichiarato non è affidabile. */
    private fun open(uri: Uri) = work {
        val input = BufferedInputStream(contentResolver.openInputStream(uri) ?: throw java.io.IOException(uri.toString()))
        input.mark(4)
        val zip = input.read() == 'P'.code && input.read() == 'K'.code
        input.reset()
        if (zip) input.use { Store.import(it) } else Images.newProject(input as InputStream, title(uri))
    }

    private fun title(uri: Uri): String {
        val n = runCatching { contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        // I nomi numerici della galleria non dicono nulla: meglio la data.
        return n?.substringBeforeLast('.')?.takeIf { s -> s.count { it.isLetter() } > 3 && !s.startsWith("IMG") && !s.startsWith("PXL") } ?: defaultName()
    }

    private fun example() = work { assets.open("esempio.boxmisura").use { Store.import(it) } }

    private fun work(after: () -> Unit = {}, make: () -> String) {
        busy.visibility = View.VISIBLE
        thread {
            val r = runCatching(make)
            after()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy.visibility = View.GONE
                r.onSuccess { edit(it) }.onFailure { ui.toast(it.message ?: tr("Non riesco ad aprire il file.", "The file cannot be opened.")) }
            }
        }
    }

    private fun edit(id: String) = startActivity(Intent(this, EditorActivity::class.java).putExtra("id", id))

    private companion object {
        const val CAMERA = 1
        const val PHOTO = 2
        const val PROJECT = 3
    }
}
