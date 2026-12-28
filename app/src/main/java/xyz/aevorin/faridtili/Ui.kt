package xyz.aevorin.faridtili

import android.app.Activity
import android.app.Dialog
import android.view.Window
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*

// Colors and building blocks matching the web app.
class Ui(private val a: Activity, val light: Boolean, private val bangla: Boolean = false) {
    private fun c(dark: String, lightValue: String) = Color.parseColor(if (light) lightValue else dark)

    val bg = c("#18181B", "#FFFFFF")
    val surface = c("#1F1F22", "#F4F4F5")
    val raised = c("#27272A", "#F4F4F5")
    val border = c("#2C2C30", "#E4E4E7")
    val fg = c("#FAFAFA", "#18181B")
    val muted = c("#9F9FA9", "#71717B")
    val green = c("#00D492", "#009966")
    val tint = c("#162B27", "#D0FAE5")
    val onGreen = c("#06231A", "#FFFFFF")
    val red = c("#FF6467", "#E7000B")
    val orange = Color.parseColor("#FFB900")

    fun dp(n: Int) = (n * a.resources.displayMetrics.density).toInt()

    private val regular = Fonts.get(a, false)
    private val semibold = Fonts.get(a, true)
    fun font(bold: Boolean) = if (bold) semibold else regular

    fun box(fill: Int, stroke: Int? = null, radius: Int = 10) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun text(value: CharSequence, size: Float = 14f, color: Int = fg, bold: Boolean = false) = TextView(a).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = font(bold)
        setLineSpacing(0f, 1.15f)
    }

    fun icon(res: Int, color: Int, size: Int = 18) = ImageView(a).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    fun column() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }

    fun row(vararg views: View) = LinearLayout(a).apply {
        gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it) }
    }

    fun space() = View(a).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    fun <T : View> T.margin(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0): T {
        val p = (layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(-2, -2)
        p.setMargins(dp(left), dp(top), dp(right), dp(bottom))
        layoutParams = p
        return this
    }

    fun <T : View> T.full(): T {
        layoutParams = LinearLayout.LayoutParams(-1, -2)
        return this
    }

    // A compact button with an optional icon before or after the label.
    fun button(label: String, iconRes: Int? = null, fill: Int = raised, color: Int = fg, action: () -> Unit) =
        row().apply {
            background = box(fill, radius = 8)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            if (iconRes != null) addView(icon(iconRes, color, 16).margin(right = 8))
            addView(text(tr(bangla, label), 14f, color, true))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    fun input(label: String, value: String = "") = EditText(a).apply {
        hint = label
        setText(value)
        textSize = 15f
        typeface = font(false)
        setTextColor(fg)
        setHintTextColor(muted)
        background = box(Color.TRANSPARENT, border, 8)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    fun logo() = row(
        ImageView(a).apply {
            setImageResource(R.drawable.logo_mark)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        },
        text("TRUST", 25f, Color.parseColor("#006C78"), true).margin(left = 6),
        column().apply {
            val teal = Color.parseColor("#009CB0")
            addView(text("Islami Life", 13f, teal, true).apply { includeFontPadding = false })
            addView(text("Insurance PLC", 9f, teal).apply { includeFontPadding = false })
        }.margin(left = 6)
    )

    fun label(value: String) = text(value, 13f, fg, true)

    fun divider() = View(a).apply {
        setBackgroundColor(border)
        layoutParams = LinearLayout.LayoutParams(-1, dp(1))
    }

    // A borderless icon + text action, such as "Edit phase" or "Delete item".
    fun link(label: String, iconRes: Int, color: Int = fg, action: () -> Unit) =
        button(label, iconRes, Color.TRANSPARENT, color, action).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) }

    fun iconButton(iconRes: Int, label: String, color: Int = fg, action: () -> Unit) =
        row(icon(iconRes, color)).apply {
            setPadding(dp(9), dp(9), dp(9), dp(9))
            contentDescription = label
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    fun checkMark(on: Boolean) = row().apply {
        gravity = Gravity.CENTER
        background = if (on) box(green, radius = 4) else box(Color.TRANSPARENT, muted, 4)
        layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
        if (on) addView(icon(R.drawable.ic_check, onGreen, 12))
    }

    inner class Check(label: String, initial: Boolean) {
        var isChecked = initial
            private set
        private val mark = row()
        val view = row(mark, text(label, 14f).margin(left = 8))

        init {
            fun draw() {
                mark.removeAllViews()
                mark.addView(checkMark(isChecked))
                view.contentDescription = label + if (isChecked) ", checked" else ", not checked"
            }
            view.setPadding(0, dp(8), dp(8), dp(8))
            view.setOnClickListener { isChecked = !isChecked; draw() }
            draw()
        }
    }

    // The app's own modal card. It stays open until onConfirm returns true.
    fun dialog(
        title: String, message: String? = null, body: View? = null, badge: Int? = null,
        confirm: String, confirmIcon: Int? = null, danger: Boolean = false, onConfirm: () -> Boolean
    ) {
        val d = Dialog(a)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val heading = column().apply {
            addView(text(title, 17f, bold = true))
            if (message != null) addView(text(message, 14f, muted).margin(top = 4))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val top = row()
        top.gravity = Gravity.TOP
        if (badge != null) {
            val square = row(icon(badge, if (danger) red else green))
            square.gravity = Gravity.CENTER
            square.background = box(if (danger) raised else tint, radius = 10)
            square.layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            top.addView(square.apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(12) })
        }
        top.addView(heading)
        val ok = button(confirm, confirmIcon, if (danger) red else green, if (danger) Color.WHITE else onGreen) {
            if (onConfirm()) d.dismiss()
        }
        val cancel = button(tr(bangla, "Cancel"), null, Color.TRANSPARENT) { d.dismiss() }
        val content = column().apply {
            background = box(bg, border, 14)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(top.full())
            if (body != null) addView(ScrollView(a).apply { addView(body) },
                LinearLayout.LayoutParams(-1, -2, 1f).apply { topMargin = dp(12) })
            addView(row(space(), cancel, ok.margin(left = 8)).full().margin(top = 16))
        }
        d.setContentView(content)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.show()
        d.window?.setLayout(minOf(a.resources.displayMetrics.widthPixels - dp(32), dp(420)), -2)
    }

    class MenuEntry(val icon: Int, val label: String, val detail: String? = null,
                    val danger: Boolean = false, val action: () -> Unit)

    fun menu(anchor: View, entries: List<MenuEntry>) {
        val list = column().apply { background = box(bg, border) }
        val popup = PopupWindow(list, dp(200), -2, true)
        entries.forEachIndexed { i, e ->
            if (i > 0) list.addView(View(a).apply { setBackgroundColor(border) }, -1, dp(1))
            val color = if (e.danger) red else fg
            val labels = column().apply {
                addView(text(e.label, 14f, color, true))
                if (e.detail != null) addView(text(e.detail, 12f, muted))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val line = row(icon(e.icon, if (e.danger) red else muted, 16).margin(right = 10), labels)
            if (e.detail != null) line.addView(icon(R.drawable.ic_right, fg, 16))
            line.setPadding(dp(12), dp(11), dp(12), dp(11))
            line.setOnClickListener { popup.dismiss(); e.action() }
            list.addView(line, -1, -2)
        }
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.elevation = dp(8).toFloat()
        popup.showAsDropDown(anchor, 0, dp(4), Gravity.END)
    }
}
