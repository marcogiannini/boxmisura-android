package com.marcosbox.boxmisura.ui

import android.app.AlertDialog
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
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.marcosbox.boxmisura.BuildConfig
import com.marcosbox.boxmisura.FilesProvider
import com.marcosbox.boxmisura.Images
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.Store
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
            ImageView(this).apply { setImageResource(R.mipmap.ic_launcher); layoutParams = ui.lp(ui.dp(40), ui.dp(40), l = 12) },
            ui.column(ui.text("BoxMisura", 20f, bold = true), ui.text(tr("Misura facciate da una foto", "Measure facades from a photo"), 13f, ui.muted))
                .apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 12) },
            ui.icon(R.drawable.ic_more, "Menu") { menu() },
        ).apply { setPadding(0, ui.dp(8), ui.dp(4), ui.dp(8)) }
        val body = ui.column().apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(24)) }
        val half = { v: View, r: Int -> v.apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = r) } }
        body.addView(ui.row(
            half(ui.button(tr("Scatta una foto", "Take a photo"), primary = true) { camera() }, 8),
            half(ui.button(tr("Dalla galleria", "From gallery")) { pick("image/*", PHOTO) }, 0),
        ))
        busy = ui.note(tr("Preparo la foto…", "Preparing the photo…"), ui.accent).apply { visibility = View.GONE }
        body.addView(busy)
        list = ui.column()
        body.addView(list)
        val scroll = ScrollView(this).apply { addView(body); layoutParams = ui.lp(h = 0, weight = 1f) }
        ui.setContent(ui.column(header, scroll), ui.bg)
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
            list.addView(ui.section(tr("Come funziona", "How it works")))
            listOf(
                tr("Fotografa la facciata il più possibile di fronte, con l'obiettivo normale e senza tagliare gli angoli.", "Photograph the facade as square-on as you can, with the normal lens and without cropping its corners."),
                tr("Tocca i 4 angoli di un rettangolo sulla facciata.", "Tap the 4 corners of a rectangle on the facade."),
                tr("Scrivi due misure prese sul posto, una orizzontale e una verticale.", "Type two lengths taken on site, one horizontal and one vertical."),
                tr("Disegna facciata, finestre, porte e balconi: dimensioni e superfici escono da sole.", "Draw the facade, windows, doors and balconies: sizes and areas come out by themselves."),
            ).forEachIndexed { i, s ->
                list.addView(ui.row(ui.text("${i + 1}", 18f, ui.accent, bold = true).apply { layoutParams = ui.lp(ui.dp(28)) },
                    ui.text(s, 15f).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }).apply { layoutParams = ui.lp(l = 4, b = 12) })
            }
            list.addView(ui.button(tr("Prova con un esempio", "Try an example")) { example() })
            return
        }
        list.addView(ui.section(tr("I tuoi progetti", "Your projects")))
        for (e in all) {
            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                BitmapFactory.decodeFile(Store.thumb(e.id).path)?.let { setImageBitmap(it) }
                background = ui.shape(ui.line, 8)
                clipToOutline = true
                layoutParams = ui.lp(ui.dp(84), ui.dp(64), r = 12)
            }
            val n = e.project.items.size
            val info = "$n ${if (n == 1) tr("elemento", "element") else tr("elementi", "elements")}, ${DateUtils.getRelativeTimeSpanString(e.modified, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}"
            val texts = ui.column(ui.oneLine(ui.text(e.project.name, 16f, bold = true)), ui.oneLine(ui.text(info, 14f, ui.muted)))
                .apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            list.addView(ui.row(img, texts, ui.icon(R.drawable.ic_more, "${tr("Azioni per", "Actions for")} ${e.project.name}") { actions(e) }).apply {
                background = ui.ripple(ui.shape(ui.surface, 12, ui.line))
                setPadding(ui.dp(10), ui.dp(10), ui.dp(2), ui.dp(10))
                layoutParams = ui.lp(b = 8)
                setOnClickListener { edit(e.id) }
            })
        }
    }

    private fun actions(e: Store.Entry) {
        val items = arrayOf(tr("Rinomina", "Rename"), tr("Elimina", "Delete"))
        AlertDialog.Builder(this).setTitle(e.project.name).setItems(items) { _, i ->
            if (i == 0) ui.askText(tr("Nome del progetto", "Project name"), e.project.name) { Store.save(e.id, e.project.copy(name = it)); refresh() }
            else ui.confirm(tr("Eliminare il progetto?", "Delete the project?"), "${e.project.name}: ${tr("la foto e le misure non si potranno recuperare.", "the photo and the measurements cannot be recovered.")}", tr("Elimina", "Delete")) { Store.delete(e.id); refresh() }
        }.show()
    }

    private fun menu() {
        val items = arrayListOf<Pair<String, () -> Unit>>(
            tr("Apri un progetto (.boxmisura)", "Open a project (.boxmisura)") to { pick("*/*", PROJECT) },
            tr("Apri l'esempio", "Open the example") to { example() },
            tr("Tema", "Theme") to { theme() },
            tr("Informativa sulla privacy", "Privacy policy") to { web("https://github.com/marcogiannini/boxmisura-android/blob/main/PRIVACY.md") },
            tr("Sito di Marco's Box", "Marco's Box website") to { web("https://www.marcosbox.com") },
        )
        if (BuildConfig.DONATE) items += tr("Sostieni BoxMisura", "Support BoxMisura") to { web("https://ko-fi.com/marcosbox") }
        AlertDialog.Builder(this).setTitle("BoxMisura ${BuildConfig.VERSION_NAME}").setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()
    }

    private fun theme() {
        val v = listOf("dark" to tr("Scuro", "Dark"), "light" to tr("Chiaro", "Light"), "system" to tr("Come il telefono", "Same as phone"))
        AlertDialog.Builder(this).setTitle(tr("Tema", "Theme")).setSingleChoiceItems(v.map { it.second }.toTypedArray(), v.indexOfFirst { it.first == Store.theme }) { d, i ->
            d.dismiss()
            Store.theme = v[i].first
            recreate()
        }.show()
    }

    private fun web(url: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)), 0)

    private fun start(i: Intent, code: Int) {
        try {
            if (code == 0) startActivity(i) else startActivityForResult(i, code)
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
