package com.marcosbox.boxmisura.core

import org.json.JSONArray
import org.json.JSONObject

/** A quale quantità si applica il prezzo di una voce del computo. */
enum class Basis(private val it: String, private val en: String, val unit: String, private val of: (Totals) -> Double) {
    NET("Superficie netta", "Net area", "m²", { it.net }),
    NET_REVEALS("Netta + spallette", "Net + reveals", "m²", { it.net + it.reveals }),
    GROSS("Superficie lorda", "Gross area", "m²", { it.gross }),
    OPENINGS("Area delle aperture", "Area of openings", "m²", { it.openings }),
    REVEALS("Spallette", "Reveals", "m²", { it.reveals }),
    EDGES("Contorno delle aperture", "Outline of openings", "m", { it.edges }),
    COUNT("Numero di aperture", "Number of openings", "n.", { it.count.toDouble() });

    val label get() = tr(it, en)
    fun quantity(t: Totals) = of(t)
}

/** Voce del computo: il prezzo è quello scritto da chi usa l'app. */
data class Cost(val name: String, val basis: Basis, val price: Double)

/**
 * Il progetto: uno o più prospetti dello stesso edificio e i dati comuni. Nel JSON il primo prospetto resta
 * al livello principale, così un progetto con un solo prospetto si apre anche con le versioni precedenti.
 */
data class Building(
    val title: String,
    val sheets: List<Project>,
    val client: String = "",
    val address: String = "",
    val costs: List<Cost> = emptyList(),
) {
    /** I prospetti già misurati, con il loro piano. */
    fun measured(): List<Pair<Project, Plane>> = sheets.filter { it.items.isNotEmpty() }.mapNotNull { p -> p.solve()?.takeIf { it.scaled }?.let { p to it } }

    fun totals(): Totals = measured().fold(Totals.ZERO) { t, (p, pl) -> t + p.totals(pl) }

    /** Quantità e importo di ogni voce, al centesimo: la somma stampata deve tornare con le righe. */
    fun bill(t: Totals): List<Pair<Double, Double>> = costs.map { c -> cents(c.basis.quantity(t)).let { q -> q to cents(q * c.price) } }

    fun nextSheet(): String = generateSequence(sheets.size + 1) { it + 1 }.map { defaultSheet(it) }.first { n -> sheets.none { it.name == n } }

    fun toJson(): String = sheets[0].toJson().apply {
        put("format", if (sheets.size > 1) 2 else 1)
        put("name", title)
        put("sheet", sheets[0].name)
        put("client", client)
        put("address", address)
        put("costs", JSONArray().also { a -> costs.forEach { a.put(JSONObject().put("name", it.name).put("basis", it.basis.name.lowercase()).put("price", it.price)) } })
        put("more", JSONArray().also { a -> sheets.drop(1).forEach { a.put(it.toJson().put("format", 2)) } })
    }.toString(1)

    companion object {
        fun defaultSheet(n: Int) = "${tr("Prospetto", "Elevation")} $n"
        private fun cents(v: Double) = Math.round(v * 100) / 100.0

        /** Lancia un'eccezione se il testo non è un progetto valido. */
        fun fromJson(s: String): Building {
            val o = JSONObject(s)
            require(o.getInt("format") <= 2) { tr("Il progetto è stato creato con una versione più recente di BoxMisura.", "This project was created with a newer version of BoxMisura.") }
            fun <T> list(key: String, f: (JSONObject) -> T): List<T> = o.optJSONArray(key).let { a -> List(a?.length() ?: 0) { f(a!!.getJSONObject(it)) } }
            return Building(
                title = o.getString("name"),
                sheets = listOf(Project.fromJson(o).copy(name = o.optString("sheet").ifEmpty { defaultSheet(1) })) + list("more") { Project.fromJson(it) },
                client = o.optString("client"),
                address = o.optString("address"),
                costs = list("costs") { Cost(it.getString("name"), Basis.valueOf(it.getString("basis").uppercase()), it.getDouble("price")) },
            )
        }
    }
}
