package com.marcosbox.boxmisura.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.text.method.DigitsKeyListener
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.marcosbox.boxmisura.R
import com.marcosbox.boxmisura.core.num
import com.marcosbox.boxmisura.core.parseNum
import com.marcosbox.boxmisura.core.tr

/** Mattoni dell'interfaccia: viste native, con lo stile delle altre app di Marco's Box. */
class Ui(val a: Activity) {
    val bg = a.getColor(R.color.bg)
    val surface = a.getColor(R.color.surface)
    val ink = a.getColor(R.color.ink)
    val muted = a.getColor(R.color.muted)
    val accent = a.getColor(R.color.accent)
    val onAccent = a.getColor(R.color.on_accent)
    val line = a.getColor(R.color.line)
    val danger = a.getColor(R.color.danger)
    val ok = a.getColor(R.color.live)

    fun dp(v: Int): Int = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    fun column(vararg v: View): LinearLayout = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; v.forEach { addView(it) } }
    fun row(vararg v: View): LinearLayout = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; v.forEach { addView(it) } }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f,
           l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dp(l), dp(t), dp(r), dp(b)) }

    fun text(s: CharSequence, sp: Float = 16f, color: Int = ink, bold: Boolean = false): TextView = TextView(a).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
    }

    fun oneLine(t: TextView): TextView = t.apply { setSingleLine(true); ellipsize = TextUtils.TruncateAt.END }
    fun section(s: String): TextView = text(s, 14f, accent, bold = true).apply { layoutParams = lp(l = 4, t = 24, b = 8) }
    fun note(s: CharSequence, color: Int = muted): TextView = text(s, 14f, color).apply { layoutParams = lp(l = 4, t = 4, r = 4, b = 8) }

    fun shape(color: Int, radius: Int = 12, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(maxOf(1, dp(1)), stroke)
    }

    fun ripple(content: GradientDrawable?, radius: Int = 12): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf((ink and 0xFFFFFF) or 0x22000000), content, shape(-1, radius))

    fun card(vararg v: View): LinearLayout = column(*v).apply {
        background = shape(surface, 12, line)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = lp(b = 8)
    }

    fun button(label: CharSequence, primary: Boolean = false, color: Int = accent, enabled: Boolean = true, onClick: () -> Unit): TextView =
        text(label, 15f, if (primary) onAccent else color, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = ripple(if (primary) shape(color, 10) else shape(0, 10, line), 10)
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /** Pulsante a pillola: acceso quando è la scelta corrente. */
    fun chip(label: String, on: Boolean, color: Int, enabled: Boolean = true, onClick: () -> Unit): TextView =
        text(label, 14f, ink, bold = on).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            minWidth = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            val c = color and 0xFFFFFF
            background = ripple(shape(if (on) c or 0x4D000000 else 0, 22, if (on) color else c or 0x80000000.toInt()), 22)
            isEnabled = enabled
            isSelected = on
            alpha = if (enabled) 1f else 0.4f
            layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, r = 8)
            setOnClickListener { onClick() }
        }

    fun icon(res: Int, description: String, tint: Int = ink, onClick: () -> Unit): ImageButton = ImageButton(a).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        background = ripple(null, 24)
        contentDescription = description
        layoutParams = lp(dp(48), dp(48))
        setOnClickListener { onClick() }
    }

    /** Disegna da bordo a bordo su tutte le versioni di Android, tenendo conto di barre e notch. */
    @Suppress("DEPRECATION")
    fun setContent(root: View, background: Int) {
        val w = a.window
        w.statusBarColor = 0
        w.navigationBarColor = 0
        root.setBackgroundColor(background)
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (isLight(background)) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        w.decorView.systemUiVisibility = flags
        root.setOnApplyWindowInsetsListener { v, i ->
            var l = i.systemWindowInsetLeft; var t = i.systemWindowInsetTop; var r = i.systemWindowInsetRight; var b = i.systemWindowInsetBottom
            if (Build.VERSION.SDK_INT >= 28) i.displayCutout?.let {
                l = maxOf(l, it.safeInsetLeft); t = maxOf(t, it.safeInsetTop); r = maxOf(r, it.safeInsetRight); b = maxOf(b, it.safeInsetBottom)
            }
            v.setPadding(l, t, r, b)
            i.consumeSystemWindowInsets()
        }
        a.setContentView(root)
        root.requestApplyInsets()
    }

    private fun isLight(c: Int): Boolean = (c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114 > 140_000

    fun toast(s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()

    fun confirm(title: String, message: String, action: String, onOk: () -> Unit) {
        AlertDialog.Builder(a).setTitle(title).setMessage(message)
            .setPositiveButton(action) { _, _ -> onOk() }.setNegativeButton(tr("Annulla", "Cancel"), null).show()
    }

    private fun edit(value: String): EditText = EditText(a).apply {
        setText(value)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(ink)
        setHintTextColor(muted)
        background = shape(bg, 10, line)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        minHeight = dp(48)
        setSingleLine(true)
        layoutParams = lp(t = 8)
    }

    private fun dialog(title: String, message: String, e: EditText, onCancel: () -> Unit, onOk: (String) -> Boolean) {
        val box = column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        if (message.isNotEmpty()) box.addView(text(message, 15f, muted))
        box.addView(e)
        val d = AlertDialog.Builder(a).setTitle(title).setView(box)
            .setPositiveButton(tr("OK", "OK"), null)
            .setNegativeButton(tr("Annulla", "Cancel")) { _, _ -> onCancel() }
            .setOnCancelListener { onCancel() }.create()
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        // Il pulsante non chiude la finestra se il valore non è valido.
        d.setOnShowListener { d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (onOk(e.text.toString())) d.dismiss() } }
        e.setOnEditorActionListener { _, _, _ -> if (onOk(e.text.toString())) d.dismiss(); true }
        d.show()
        e.requestFocus()
        e.selectAll()
    }

    fun askText(title: String, value: String, onOk: (String) -> Unit) {
        val e = edit(value).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        dialog(title, "", e, {}) { s -> if (s.isBlank()) { e.error = tr("Scrivi un nome", "Type a name"); false } else { onOk(s.trim()); true } }
    }

    /** Chiede un numero: accetta sia la virgola sia il punto. */
    fun askNumber(title: String, message: String, value: Double, min: Double, max: Double, onCancel: () -> Unit = {}, onOk: (Double) -> Unit) {
        val e = edit(if (value == 0.0) "" else num(value, 3).trimEnd('0').trimEnd(',', '.'))
        e.setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or if (min < 0) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
        e.keyListener = object : DigitsKeyListener() {
            override fun getInputType() = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or if (min < 0) InputType.TYPE_NUMBER_FLAG_SIGNED else 0
            override fun getAcceptedChars() = "0123456789.,-".toCharArray()
            override fun filter(s: CharSequence, st: Int, en: Int, d: android.text.Spanned, ds: Int, de: Int): CharSequence? =
                if ((st until en).all { s[it] in "0123456789.,-" }) null else s.subSequence(st, en).filter { it in "0123456789.,-" }
        }
        e.hint = num(0.0)
        dialog(title, message, e, onCancel) { s ->
            val v = if (s.isBlank() && min <= 0) 0.0 else parseNum(s)
            if (v == null || v < min || v > max) {
                e.error = "${tr("Scrivi un numero tra", "Type a number from")} ${num(min)} ${tr("e", "to")} ${num(max)}"
                false
            } else { onOk(v); true }
        }
    }
}
