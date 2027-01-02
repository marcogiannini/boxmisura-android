package com.marcosbox.boxmisura.core

/** Calcoli del disegno quotato, uguali a `export.rs` nella versione per computer. */
object Drawing {
    private val SCALES = listOf(10, 20, 25, 50, 100, 200, 250, 500, 1000)

    /** Punti in un metro: 72 punti per pollice. */
    const val PT = 72 / 0.0254
    /** A4 in punti. */
    const val W = 595
    const val H = 842
    const val MARGIN = 40

    /** Scala e orientamento (`true` = orizzontale) con cui [w] × [h] metri stanno su un foglio A4, con margini e quote. */
    fun fit(w: Double, h: Double): Pair<Int, Boolean>? {
        fun ok(s: Int, land: Boolean) = w * PT / s <= (if (land) H else W) - 2 * MARGIN - 62 && h * PT / s <= (if (land) W else H) - 190
        for (s in SCALES) for (land in listOf(false, true)) if (ok(s, land)) return s to land
        return null
    }

    /** Posizioni da quotare: quelle a meno di 8 cm sono la stessa. */
    fun marks(v: List<Double>): List<Double> {
        val out = ArrayList<Double>()
        var group = ArrayList<Double>()
        for (x in v.sorted()) {
            if (group.isNotEmpty() && x - group[0] > 0.08) { out += group.average(); group = ArrayList() }
            group.add(x)
        }
        if (group.isNotEmpty()) out += group.average()
        return out
    }
}
