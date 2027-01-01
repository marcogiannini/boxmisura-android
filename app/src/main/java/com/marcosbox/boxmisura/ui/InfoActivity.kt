package com.marcosbox.boxmisura.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.marcosbox.boxmisura.BuildConfig
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.core.tr

/** Pagine di testo: la guida, e l'autore con i contatti. */
class InfoActivity : BaseActivity() {
    private lateinit var ui: Ui
    private lateinit var body: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = Ui(this)
        val guide = intent.getStringExtra("page") == GUIDE
        body = ui.column().apply { setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(32)) }
        val title = ui.text(if (guide) tr("Come funziona", "How it works") else tr("Autore e informazioni", "Author and information"), 20f, bold = true).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4) }
        val header = ui.row(ui.icon(R.drawable.ic_back, tr("Indietro", "Back")) { finish() }, title).apply { setPadding(ui.dp(4), ui.dp(8), ui.dp(12), ui.dp(4)) }
        if (guide) guide() else about()
        ui.setContent(ui.column(header, ScrollView(this).apply { addView(body); layoutParams = ui.lp(h = 0, weight = 1f) }), ui.bg)
    }

    private fun head(s: String) = body.addView(ui.text(s, 18f, bold = true).apply { layoutParams = ui.lp(t = 28, b = 6) })
    private fun para(s: String) = body.addView(ui.text(s, 16f, ui.muted).apply { setLineSpacing(0f, 1.15f); layoutParams = ui.lp(b = 6) })

    private fun link(icon: Int, label: String, value: String, onClick: () -> Unit): View = ui.row(
        ui.image(icon, ui.accent),
        ui.column(ui.text(label, 14f, ui.muted), ui.text(value, 16.5f)).apply { layoutParams = ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 18) },
    ).apply {
        minimumHeight = ui.dp(60)
        setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
        background = ui.ripple(null, 14)
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun about() {
        body.addView(ui.row(
            ImageView(this).apply { setImageResource(R.drawable.ic_mark); layoutParams = ui.lp(ui.dp(84), ui.dp(84), r = 16) },
            ui.column(ui.text("BoxMisura", 26f, bold = true), ui.text("${tr("Versione", "Version")} ${BuildConfig.VERSION_NAME}", 15f, ui.muted)),
        ).apply { layoutParams = ui.lp(t = 8, b = 20) })

        body.addView(ui.text(tr("Creata da Marco Giannini", "Created by Marco Giannini"), 18f, bold = true))
        para(tr("BoxMisura è un progetto di Marco's Box, il blog su Linux, open source, sicurezza e privacy. Per domande, segnalazioni o suggerimenti scrivimi pure.", "BoxMisura is a project by Marco's Box, the blog about Linux, open source, security and privacy. For questions, bug reports or suggestions, feel free to write to me."))
        body.addView(ui.column(
            link(R.drawable.ic_mail, "Email", MAIL) { mail() },
            link(R.drawable.ic_globe, tr("Sito", "Website"), "www.marcosbox.com") { web(SITE) },
            link(R.drawable.ic_code, tr("Codice sorgente", "Source code"), "github.com/marcogiannini/boxmisura-android") { web(REPO) },
        ).apply { background = ui.shape(ui.surface, 18); clipToOutline = true; setPadding(0, ui.dp(6), 0, ui.dp(6)); layoutParams = ui.lp(t = 10) })
        if (BuildConfig.DONATE) {
            head(tr("Sostieni il progetto", "Support the project"))
            para(tr("BoxMisura è gratuita e senza pubblicità. Se ti è utile, puoi offrirmi un caffè.", "BoxMisura is free and has no ads. If you find it useful, you can buy me a coffee."))
            body.addView(ui.iconButton(R.drawable.ic_heart, tr("Offrimi un caffè su Ko-fi", "Buy me a coffee on Ko-fi")) { web("https://ko-fi.com/marcosbox") }.apply { layoutParams = ui.lp(t = 6) })
        }
        head("Privacy")
        para(tr("L'app non chiede permessi e non usa internet. Foto, misure e riconoscimento degli elementi restano sul telefono.", "The app asks for no permissions and does not use the internet. Photos, measurements and element recognition stay on the phone."))
        body.addView(ui.iconButton(R.drawable.ic_shield, tr("Leggi l'informativa", "Read the privacy policy")) { web("$REPO/blob/main/PRIVACY.md") }.apply { layoutParams = ui.lp(t = 6) })
        head(tr("Precisione delle misure", "Measurement accuracy"))
        para(tr("Le misure ricavate da una foto sono indicative e dipendono dallo scatto e dalle lunghezze note. Per computi definitivi e pratiche, verificale sul posto.", "Measurements taken from a photo are approximate and depend on the shot and on the known lengths. For final quantities and official documents, check them on site."))
        head(tr("Riconoscimento degli elementi", "Element recognition"))
        para(tr("Il modello è stato addestrato con CMP Facade Database (R. Tyleček e R. Šára, licenza CC BY-SA) e con le facciate di San Pietroburgo di Urban Research Lab (CC0), partendo da MobileNetV2 di timm (Apache 2.0).", "The model was trained on the CMP Facade Database (R. Tyleček and R. Šára, CC BY-SA licence) and on the Saint Petersburg facades by Urban Research Lab (CC0), starting from timm's MobileNetV2 (Apache 2.0)."))
        head(tr("Licenza", "Licence"))
        para(tr("Il codice è libero, con licenza MIT. © 2026 Marco Giannini. Il modello di riconoscimento ha licenza CC BY-SA.", "The code is free software under the MIT licence. © 2026 Marco Giannini. The recognition model is licensed under CC BY-SA."))
    }

    private fun guide() {
        body.addView(ElevationView(ui).apply { layoutParams = ui.lp(h = ui.dp(210), b = 4) })
        listOf(
            tr("Fotografa", "Photograph") to tr("Mettiti il più possibile di fronte, con l'obiettivo normale e non il grandangolo. Tieni nella foto tutti gli angoli della facciata.", "Stand as square-on as you can and use the normal lens, not the wide-angle one. Keep all the corners of the facade in the photo."),
            tr("Piano", "Plane") to tr("Tocca i 4 angoli di qualcosa che nella realtà è un rettangolo: meglio l'intera facciata. L'app raddrizza la prospettiva.", "Tap the 4 corners of something that is a rectangle in reality: ideally the whole facade. The app straightens the perspective."),
            tr("Misure", "Lengths") to tr("Scrivi due lunghezze prese sul posto, una orizzontale e una verticale. Più sono lunghe, più il risultato è preciso.", "Type two lengths taken on site, one horizontal and one vertical. The longer they are, the more accurate the result."),
            tr("Elementi", "Elements") to tr("Tocca «Trova gli elementi»: l'app propone finestre, porte e balconi. Togli quelli sbagliati con un tocco, poi aggiungi a mano quello che manca.", "Tap “Find elements”: the app proposes windows, doors and balconies. Remove wrong ones with a tap, then add by hand what is missing."),
            tr("Risultati", "Results") to tr("Superficie lorda, aperture e superficie netta. Puoi non detrarre le aperture piccole (vuoto per pieno) ed esportare in PDF, DXF, CSV e PNG.", "Gross area, openings and net area. You can leave small openings in the count, and export to PDF, DXF, CSV and PNG."),
            tr("Più prospetti", "More elevations") to tr("Un edificio ha più lati: aggiungi una foto per ciascuno. Tocca il nome in alto per sceglierli, rinominarli o aggiungerne altri. I totali si sommano.", "A building has several sides: add a photo for each one. Tap the name at the top to choose, rename or add them. The totals are summed."),
            tr("Finestre tutte uguali", "Identical windows") to tr("Disegnane una, tocca «In fila» e scegli quante copie vuoi di fianco e sopra o sotto, con il passo in metri.", "Draw one, tap “In rows” and choose how many copies you want alongside, above or below, with the spacing in metres."),
            tr("Computo e PDF", "Costs and PDF") to tr("Nei risultati aggiungi le lavorazioni con i tuoi prezzi: le quantità arrivano dalle misure, spallette comprese. Il PDF contiene foto, disegno quotato in scala, tabelle e computo, con il nome e il logo del tuo studio.", "In the results, add the jobs with your own prices: the quantities come from the measurements, reveals included. The PDF has the photo, a dimensioned scale drawing, tables and costs, with your practice name and logo."),
        ).forEach { (t, s) -> head(t); para(s) }
        head(tr("Balconi e parti sporgenti", "Balconies and projecting parts"))
        para(tr("Ciò che sporge appare più grande del vero. Tocca l'elemento, scegli «Sporgenza» e indica anche la distanza da cui hai scattato: l'app corregge la misura.", "Anything that stands out looks larger than it is. Tap the element, choose “Projection” and also enter the distance you shot from: the app corrects the size."))
    }

    private fun open(i: Intent): Boolean = try { startActivity(i); true } catch (e: ActivityNotFoundException) { false }

    private fun web(url: String) { if (!open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) ui.toast(url) }

    private fun mail() {
        if (open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$MAIL?subject=" + Uri.encode("BoxMisura ${BuildConfig.VERSION_NAME}"))))) return
        // Senza un'app di posta l'indirizzo si copia, così non va ribattuto.
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("email", MAIL))
        ui.toast(tr("Indirizzo copiato: $MAIL", "Address copied: $MAIL"))
    }

    companion object {
        const val GUIDE = "guide"
        const val ABOUT = "about"
        const val MAIL = "info@marcosbox.com"
        const val SITE = "https://www.marcosbox.com"
        const val REPO = "https://github.com/marcogiannini/boxmisura-android"
    }
}
