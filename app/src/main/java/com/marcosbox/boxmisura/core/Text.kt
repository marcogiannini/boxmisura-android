package com.marcosbox.boxmisura.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/** Testi: italiano, oppure inglese per tutte le altre lingue. */
val english: Boolean get() = Locale.getDefault().language != "it"
fun tr(it: String, en: String) = if (english) en else it

/** Numero con la virgola in italiano e il punto in inglese. */
fun num(v: Double, dec: Int = 2): String {
    val s = String.format(Locale.ROOT, "%.${dec}f", if (abs(v) < 0.5 * 10.0.pow(-dec)) 0.0 else v)
    return if (english) s else s.replace('.', ',')
}

fun parseNum(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
