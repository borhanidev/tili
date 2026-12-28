package xyz.aevorin.faridtili

import android.app.Activity
import android.app.DatePickerDialog
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// The inline "Edit all item fields" form. Only fields the user changed are sent.
class ItemForm(
    private val activity: Activity,
    private val ui: Ui,
    private val item: JSONObject,
    private val bangla: Boolean,
    onDelete: () -> Unit,
    onSave: (JSONObject) -> Unit
) {
    companion object {
        // English and Bangla columns that this row actually has, for example title_en and title_bn.
        fun columns(row: JSONObject, name: String): List<String> {
            val english = if (row.has("${name}_en")) "${name}_en" else name
            return if (row.has("${name}_bn")) listOf(english, "${name}_bn") else listOf(english)
        }
    }

    // Each field reports (label, column, old value, new value).
    private val fields = mutableListOf<() -> List<Change>>()
    private class Change(val label: String, val column: String, val old: String, val new: String)

    private fun value(column: String) = if (item.isNull(column)) "" else item.optString(column)

    val view: LinearLayout = with(ui) {
        val form = column()
        form.background = box(surface, border, 10)
        form.setPadding(dp(10), dp(4), dp(10), dp(10))

        fun heading(title: String) = form.addView(label(tr(bangla, title)).margin(top = 12, bottom = 2))

        fun inputs(title: String, columns: List<String>, type: Int? = null, lines: Int = 1) {
            heading(title)
            columns.forEach { column ->
                val old = value(column)
                val box = input("", old).apply {
                    textSize = 14f
                    contentDescription = tr(bangla, title) + if (column.endsWith("_bn")) tr(bangla, " in Bangla") else ""
                    inputType = type ?: (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE)
                    typeface = font(false)
                    if (type == null) {
                        setHorizontallyScrolling(false)
                        minLines = lines
                        maxLines = 5
                        gravity = Gravity.TOP
                    }
                }
                form.addView(box.full().margin(top = 4))
                fields.add { listOf(Change(title, column, old, box.text.toString().trim())) }
            }
        }

        inputs("Item number", listOf("item_number"), InputType.TYPE_CLASS_NUMBER)
        inputs("Phase", columns(item, "phase"))
        inputs("Section", columns(item, "section"))
        inputs("Title", columns(item, "title"))
        inputs("Law / regulation", columns(item, "law"))
        inputs("Deadline text (informational only)", columns(item, "deadline_text"))

        fun date(title: String, column: String): () -> String {
            heading(title)
            val old = value(column).take(10)
            var current = old
            val shown = text("", 14f)
            fun draw() {
                val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(current) }.getOrNull()
                shown.text = if (parsed == null) tr(bangla, "Select date") else SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)
                shown.setTextColor(if (parsed == null) muted else fg)
            }
            shown.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            val box = row(shown, icon(R.drawable.ic_calendar, fg, 16))
            box.background = box(bg, border, 8)
            box.setPadding(dp(12), dp(11), dp(12), dp(11))
            box.setOnClickListener {
                val day = Calendar.getInstance()
                runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(current) }.getOrNull()?.let { day.time = it }
                val theme = if (light) android.R.style.Theme_Material_Light_Dialog_Alert
                    else android.R.style.Theme_Material_Dialog_Alert
                val picker = DatePickerDialog(activity, theme, { _, y, m, d ->
                    current = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                    draw()
                }, day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH))
                picker.setButton(DatePickerDialog.BUTTON_NEUTRAL, tr(bangla, "Clear")) { _, _ -> current = ""; draw() }
                picker.show()
            }
            draw()
            form.addView(box.full().margin(top = 4))
            fields.add { listOf(Change(title, column, old, current)) }
            return { current }
        }

        date("Due date (set manually)", "due_date")
        date("Completed date", "completed_date")
        inputs("Responsible person", listOf("responsible_person"))

        heading("Status")
        val important = Check(tr(bangla, "Important"), item.optBoolean("important"))
        val done = Check(tr(bangla, "Done"), item.optBoolean("done"))
        form.addView(row(important.view, done.view.margin(left = 12)))
        val wasImportant = item.optBoolean("important")
        val wasDone = item.optBoolean("done")
        fields.add {
            listOf(
                Change("Important", "important", wasImportant.toString(), important.isChecked.toString()),
                Change("Done", "done", wasDone.toString(), done.isChecked.toString())
            )
        }

        inputs("Note", listOf("note"), lines = 3)

        form.addView(link(tr(bangla, "Delete item"), R.drawable.ic_trash, red, onDelete).margin(top = 10))
        form.addView(button(tr(bangla, "Review changes"), R.drawable.ic_save, green, onGreen) { review(onSave) }.margin(top = 4))
        form
    }

    private fun review(onSave: (JSONObject) -> Unit) {
        val changes = fields.flatMap { it() }.filter { it.old != it.new }
        fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
        if (changes.isEmpty()) return toast(tr(bangla, "No changes to save"))
        if (changes.any { it.column == "item_number" && (it.new.toIntOrNull() ?: 0) < 1 })
            return toast(tr(bangla, "Enter a valid item number"))
        if (changes.any { it.column.startsWith("title") && it.new.isEmpty() }) return toast(tr(bangla, "The title cannot be empty"))

        val change = JSONObject()
        changes.forEach {
            change.put(it.column, when {
                it.column == "item_number" -> it.new.toInt()
                it.column == "important" || it.column == "done" -> it.new.toBoolean()
                it.column.endsWith("_date") && it.new.isEmpty() -> JSONObject.NULL
                else -> it.new
            })
        }
        // Ticking Done without choosing a date records today, like the checkbox in the list.
        if (change.has("done") && !change.has("completed_date")) {
            if (!change.getBoolean("done")) change.put("completed_date", JSONObject.NULL)
            else if (value("completed_date").isEmpty())
                change.put("completed_date", SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()))
        }

        val body = with(ui) {
            column().apply {
                changes.forEach {
                    val suffix = if (it.column.endsWith("_bn")) tr(bangla, " (Bangla)") else ""
                    fun show(v: String) = when (v) { "" -> tr(bangla, "Empty"); "true" -> tr(bangla, "Yes"); "false" -> tr(bangla, "No"); else -> v }
                    addView(label(tr(bangla, it.label) + suffix).margin(top = 10))
                    val before: TextView = text(show(it.old), 13f, muted)
                    before.paintFlags = before.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                    addView(before)
                    addView(text(show(it.new), 14f))
                }
            }
        }
        ui.dialog(tr(bangla, "Review changes"), body = body, confirm = tr(bangla, "Save changes"), confirmIcon = R.drawable.ic_save) {
            onSave(change)
            true
        }
    }
}
