package com.marcosbox.boxmisura.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.marcosbox.boxmisura.core.Kind
import com.marcosbox.boxmisura.core.num

/** Il prospetto quotato della schermata iniziale: mostra che cosa si ottiene dalla foto. */
@SuppressLint("ViewConstructor")
class ElevationView(private val ui: Ui) : View(ui.a) {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textSize = 15 * resources.displayMetrics.scaledDensity }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val h = height - 62 * d
        val k = minOf((width - 80 * d) / 12f, h / 8.4f)
        val x0 = (width - 12 * k) / 2 + 14 * d
        val y0 = 10 * d
        fun box(x: Double, y: Double, w: Double, hh: Double, kind: Kind, solid: Int = 0x33000000) {
            val r = RectF(x0 + (x * k).toFloat(), y0 + (y * k).toFloat(), x0 + ((x + w) * k).toFloat(), y0 + ((y + hh) * k).toFloat())
            fill.color = kind.rgb or solid; c.drawRect(r, fill)
            line.color = kind.color; c.drawRect(r, line)
        }
        box(0.0, 0.0, 12.0, 8.4, Kind.FACADE, 0x1A000000)
        for (x in listOf(1.2, 3.8, 7.0, 9.6)) box(x, 1.0, 1.2, 1.5, Kind.WINDOW)
        for (x in listOf(1.2, 9.6)) box(x, 3.7, 1.2, 1.5, Kind.WINDOW)
        for (x in listOf(3.8, 7.0)) box(x, 3.4, 1.2, 2.1, Kind.WINDOW)
        box(3.0, 4.6, 6.0, 0.95, Kind.BALCONY)
        box(5.1, 6.1, 1.8, 2.3, Kind.DOOR)
        for (x in listOf(1.2, 9.6)) box(x, 6.3, 1.2, 1.2, Kind.WINDOW)
        line.color = ui.accent
        fun tick(x: Float, y: Float) = c.drawLine(x - 5 * d, y + 5 * d, x + 5 * d, y - 5 * d, line)
        text.color = ui.ink
        val b = y0 + 8.4f * k + 20 * d
        val r = x0 + 12 * k
        c.drawLine(x0, b, r, b, line); tick(x0, b); tick(r, b)
        c.drawText(num(12.0), (x0 + r) / 2, b + 20 * d, text)
        val l = x0 - 18 * d
        c.drawLine(l, y0, l, y0 + 8.4f * k, line); tick(l, y0); tick(l, y0 + 8.4f * k)
        c.save(); c.rotate(-90f, l, y0 + 4.2f * k); c.drawText(num(8.4), l, y0 + 4.2f * k - 7 * d, text); c.restore()
    }
}
