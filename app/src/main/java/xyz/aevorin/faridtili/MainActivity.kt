package xyz.aevorin.faridtili

import android.app.Activity
import kotlin.math.roundToInt
import android.webkit.WebViewClient
import android.view.Gravity
import android.util.Base64
import android.text.style.StyleSpan
import android.text.TextUtils
import android.text.Spanned
import android.text.SpannableStringBuilder
import android.print.PrintManager
import android.print.PrintAttributes
import android.content.Context
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

private fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

class MainActivity : Activity() {
    private lateinit var api: Api
    private lateinit var updater: Updater
    private lateinit var ui: Ui
    private var screen = 0
    private var inDetail = false
    private var editMode = false
    private var reopen: () -> Unit = {}
    private var printView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = Api(this)
        updater = Updater(this).also { it.check() }
        if (api.signedIn) showYears() else showLogin()
    }

    private val bangla get() = api.prefs.getBoolean("bn", false)

    // Starts a new screen: a scrolling column in the current theme.
    @Suppress("DEPRECATION")
    private fun page(): LinearLayout {
        screen++
        inDetail = false
        ui = Ui(this, api.prefs.getBoolean("light", false), bangla)
        window.statusBarColor = ui.bg
        window.navigationBarColor = ui.bg
        window.decorView.systemUiVisibility = if (!ui.light) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        val content = ui.column().apply { setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(32)) }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(ui.bg)
            isFillViewport = true
            addView(content)
        })
        return content
    }

    // Runs network work off the main thread; results for a screen already left are ignored.
    private fun <T> io(work: () -> T, done: (T) -> Unit, failed: (String) -> Unit = ::toast) {
        val from = screen
        thread {
            val result = runCatching(work)
            runOnUiThread {
                if (from != screen || isDestroyed) return@runOnUiThread
                result.onSuccess(done).onFailure {
                    if (it is SignedOut) { api.signOut(); showLogin() }
                    else failed(it.message ?: "No connection")
                }
            }
        }
    }

    private fun toast(message: String) = Toast.makeText(this, if (message == "No connection") tr(bangla, message) else message, Toast.LENGTH_LONG).show()

    private fun t(text: String) = tr(bangla, text)

    private fun email(): String = runCatching {
        val payload = api.prefs.getString("access", "")!!.split(".")[1]
        JSONObject(String(Base64.decode(payload, Base64.URL_SAFE))).str("email")
    }.getOrDefault("")

    private fun menu(anchor: View) = ui.menu(anchor, listOf(
        Ui.MenuEntry(R.drawable.ic_pencil, t(if (editMode) "Disable Edit Mode" else "Enable Edit Mode")) {
            if (editMode) {
                editMode = false
                reopen()
            } else ui.dialog(t("Enable Edit Mode?"),
                t("Editing controls for checklists, phases, sections, and items will be shown."),
                badge = R.drawable.ic_pencil, confirm = t("Enable"), confirmIcon = R.drawable.ic_pencil) {
                editMode = true
                reopen()
                true
            }
        },
        Ui.MenuEntry(R.drawable.ic_language, t("Language"), if (bangla) "বাংলা" else "English") {
            AlertDialog.Builder(this, dialogTheme()).setTitle(t("Language"))
                .setSingleChoiceItems(arrayOf("English", "বাংলা"), if (bangla) 1 else 0) { d, which ->
                    api.prefs.edit().putBoolean("bn", which == 1).apply()
                    d.dismiss()
                    reopen()
                }.show()
        },
        Ui.MenuEntry(R.drawable.ic_sun, t(if (ui.light) "Switch to dark mode" else "Switch to light mode")) {
            api.prefs.edit().putBoolean("light", !ui.light).apply()
            reopen()
        },
        Ui.MenuEntry(R.drawable.ic_logout, t("Sign out"), danger = true) { api.signOut(); showLogin() }
    ))

    private fun dialogTheme() = if (ui.light) android.R.style.Theme_Material_Light_Dialog_Alert
        else android.R.style.Theme_Material_Dialog_Alert

    // A dialog with a column of fields; it stays open until save() returns true.
    private fun form(title: String, fields: List<View>, save: () -> Boolean) {
        val content = ui.column().apply {
            fields.forEach { with(ui) { addView(it.full().margin(top = 8)) } }
        }
        ui.dialog(t(title), body = content, confirm = t("Save"), onConfirm = save)
    }

    private fun confirmDelete(title: String, message: String, delete: () -> Unit) =
        ui.dialog(t(title), t(message), badge = R.drawable.ic_trash, confirm = t("Delete"),
            confirmIcon = R.drawable.ic_trash, danger = true) { delete(); true }

    private fun editChecklist(id: String, year: Int, name: String, done: (Int, String) -> Unit) {
        val yearBox = ui.input(tr(bangla, "AGM year"), year.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val nameBox = ui.input(tr(bangla, "Name"), name)
        form(tr(bangla, "Edit year"), listOf(yearBox, nameBox)) {
            val y = yearBox.text.toString().toIntOrNull()
            if (y == null || y !in 2000..2100) {
                toast(t("Enter a valid year"))
                false
            } else {
                val label = nameBox.text.toString().trim().ifEmpty { "AGM $y" }
                io({ api.updateChecklist(id, y, label) }, { done(y, label) })
                true
            }
        }
    }

    private fun deleteChecklist(id: String, title: String) =
        confirmDelete(t("Delete checklist?"), if (bangla) "$title এবং এর সব আইটেম স্থায়ীভাবে মুছে যাবে।" else "$title and all of its items will be permanently deleted.") {
            io({ api.deleteChecklist(id) }, {
                api.prefs.edit().remove("items_$id").remove("years").apply()
                showYears()
            })
        }

    private fun showLogin(typed: String = "") {
        editMode = false
        val root = page()
        fun t(en: String, bn: String) = if (bangla) bn else en
        val email = ui.input(t("you@example.com", "you@example.com"), typed).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val password = ui.input(t("Enter your password", "আপনার পাসওয়ার্ড লিখুন")).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = ui.font(false) // password input types reset the typeface
        }
        reopen = { showLogin(email.text.toString()) }
        root.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(32))

        // Turnstile only exists for the web, so this one box is a WebView.
        var captcha = ""
        var busy = false
        val box = WebView(this)
        lateinit var submit: LinearLayout
        lateinit var hint: TextView
        fun update() {
            submit.alpha = if (captcha.isEmpty() || busy) 0.6f else 1f
            hint.visibility = if (captcha.isEmpty()) View.VISIBLE else View.GONE
        }
        box.setBackgroundColor(ui.bg)
        box.settings.javaScriptEnabled = true
        box.settings.domStorageEnabled = true
        box.addJavascriptInterface(object {
            @JavascriptInterface fun token(value: String) {
                runOnUiThread { captcha = value; update() }
            }
        }, "App")
        // The card leaves the screen width minus 60dp; Turnstile's full-size box needs 300.
        val compact = resources.configuration.screenWidthDp - 60 < 300
        val theme = if (ui.light) "light" else "dark"
        val color = String.format("#%06x", ui.bg and 0xFFFFFF)
        val html = """<meta name="viewport" content="width=device-width"><body style="margin:0;background:$color;text-align:center">
<script src="https://challenges.cloudflare.com/turnstile/v0/api.js" async defer></script>
<div class="cf-turnstile" data-sitekey="${BuildConfig.TURNSTILE_SITE_KEY}" data-theme="$theme"
 data-size="${if (compact) "compact" else "flexible"}" data-callback="ok" data-expired-callback="gone"></div>
<script>function ok(t){App.token(t)}function gone(){App.token('')}</script>"""
        val load = { box.loadDataWithBaseURL("https://faridtili.aevorin.xyz/", html, "text/html", "utf-8", null) }
        load()

        submit = ui.button(t("Sign in", "সাইন ইন"), fill = ui.green, color = ui.onGreen) {
            if (busy) return@button
            if (captcha.isEmpty()) return@button toast(t("Complete the security check to sign in.",
                "সাইন ইন করতে নিরাপত্তা যাচাই সম্পন্ন করুন।"))
            busy = true
            update()
            io({ api.signIn(email.text.toString().trim(), password.text.toString(), captcha) },
                { box.destroy(); showYears() }, {
                    toast(it)
                    busy = false
                    captcha = ""
                    update()
                    load()
                })
        }
        submit.gravity = Gravity.CENTER
        submit.setPadding(ui.dp(12), ui.dp(11), ui.dp(12), ui.dp(11))

        with(ui) {
            val language = iconButton(R.drawable.ic_language, t("Language")) {
                api.prefs.edit().putBoolean("bn", !bangla).apply()
                reopen()
            }
            val mode = iconButton(R.drawable.ic_sun, t(if (light) "Switch to dark mode" else "Switch to light mode")) {
                api.prefs.edit().putBoolean("light", !light).apply()
                reopen()
            }
            root.addView(row(space(), language, mode).full())

            val card = column()
            card.background = box(bg, border, 16)
            card.setPadding(dp(14), dp(24), dp(14), dp(20))
            val logo = logo().apply { scaleX = 1.15f; scaleY = 1.15f }
            card.addView(logo, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            card.addView(text(t("AGM compliance checklists", "এজিএম কমপ্লায়েন্স চেকলিস্ট"), 21f, bold = true)
                .apply { gravity = Gravity.CENTER }.full().margin(top = 20))
            card.addView(text(t("Sign in to manage Trust Islami Life Insurance PLC AGM checklists.",
                "ট্রাস্ট ইসলামী লাইফ ইন্স্যুরেন্স পিএলসি-র এজিএম চেকলিস্ট পরিচালনা করতে সাইন ইন করুন।"), 14f, muted)
                .apply { gravity = Gravity.CENTER }.full().margin(top = 8))
            card.addView(label(t("Email", "ইমেইল")).margin(top = 22))
            card.addView(email.full().margin(top = 6))
            card.addView(label(t("Password", "পাসওয়ার্ড")).margin(top = 14))
            card.addView(password.full().margin(top = 6))
            card.addView(box, LinearLayout.LayoutParams(-1, dp(if (compact) 144 else 68)).apply { topMargin = dp(16) })
            hint = text(t("Complete the security check to sign in.", "সাইন ইন করতে নিরাপত্তা যাচাই সম্পন্ন করুন।"),
                12f, muted).apply { gravity = Gravity.CENTER }
            card.addView(hint.full().margin(top = 4))
            card.addView(submit.full().margin(top = 14))
            root.addView(card.full().margin(top = 8))
        }
        update()
    }

    private fun showYears() {
        val root = page()
        reopen = ::showYears
        val name = email().substringBefore("@").ifEmpty { "Account" }
        val count: TextView
        val list: LinearLayout
        with(ui) {
            root.addView(logo().margin(top = 12))
            val avatar = text(name.take(2).uppercase(), 11f, green, true).apply {
                gravity = Gravity.CENTER
                background = box(tint, radius = 14)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
            val chip = row(avatar, text(name, 14f, bold = true).margin(left = 8, right = 8),
                icon(R.drawable.ic_down, muted, 14))
            chip.background = box(bg, border)
            chip.setPadding(dp(8), dp(7), dp(10), dp(7))
            chip.setOnClickListener { menu(chip) }
            root.addView(row(space(), chip).full().margin(top = 16))
            root.addView(text(t("AGM compliance checklists"), 22f, bold = true).margin(top = 28))
            root.addView(text(t("Create a separate, empty checklist for each AGM year, then add and manage its items and sections."),
                14f, muted).margin(top = 10))
            count = text("", 13f, muted)
            root.addView(row(text(t("Your AGM years"), 18f, bold = true), count.margin(left = 6)).margin(top = 28))
            root.addView(button(t("Create blank checklist"), R.drawable.ic_plus, green, onGreen) { createChecklist() }
                .margin(top = 12))
            list = column()
            root.addView(list.full().margin(top = 6))
        }

        fun render(years: JSONArray) = with(ui) {
            list.removeAllViews()
            count.text = if (bangla) "(${years.length()}টি চেকলিস্ট)" else "(${years.length()} checklists)"
            if (years.length() == 0) list.addView(text(t("No checklists yet"), color = muted).margin(top = 12))
            years.objects().forEach { year ->
                val items = year.getJSONArray("checklist_items").objects()
                val done = items.count { it.optBoolean("done") }
                val percent = if (items.isEmpty()) 0 else (done * 100f / items.size).roundToInt()
                val title = "AGM ${year.getInt("agm_year")}"
                val card = column()
                card.background = box(bg, border, 12)
                card.setPadding(dp(14), dp(14), dp(14), dp(14))
                card.addView(row(text(title, 16f, bold = true), space(), icon(R.drawable.ic_arrow, green)).full())
                card.addView(text(year.str("name"), 14f, muted).margin(top = 2))
                card.addView(row(text(if (bangla) "$done / ${items.size} সম্পন্ন" else "$done / ${items.size} complete", 12f, muted), space(),
                    text("$percent%", 12f, green, true)).full().margin(top = 14))
                card.setOnClickListener { showItems(year.getString("id"), title, year.str("name")) }
                if (editMode) {
                    val id = year.getString("id")
                    card.addView(divider().apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12) })
                    card.addView(row(
                        link(t("Edit year"), R.drawable.ic_pencil) {
                            editChecklist(id, year.getInt("agm_year"), year.str("name")) { _, _ -> showYears() }
                        },
                        link(t("Delete checklist"), R.drawable.ic_trash, red) { deleteChecklist(id, title) }
                    ).full().margin(top = 4))
                }
                list.addView(card.full().margin(top = 10))
            }
        }
        api.prefs.getString("years", null)?.let { render(JSONArray(it)) } // cached copy first
        io({ api.years() }, {
            api.prefs.edit().putString("years", it.toString()).apply()
            render(it)
        })
    }

    private fun createChecklist() {
        val next = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val year = ui.input(tr(bangla, "AGM year"), next.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val name = ui.input(tr(bangla, "Name (optional)"))
        form(tr(bangla, "Create blank checklist"), listOf(year, name)) {
            val y = year.text.toString().toIntOrNull()
            if (y == null || y !in 2000..2100) {
                toast(t("Enter a valid year"))
                false
            } else {
                val label = name.text.toString().trim().ifEmpty { "AGM $y" }
                io({ api.createChecklist(y, label) }, { showYears() })
                true
            }
        }
    }

    private fun field(o: JSONObject, name: String) =
        o.str(name + if (bangla) "_bn" else "_en").ifEmpty { o.str(name) }

    private fun showItems(id: String, title: String, subtitle: String) {
        val root = page()
        inDetail = true
        reopen = { showItems(id, title, subtitle) }
        var all = listOf<JSONObject>()
        var filter = 0
        val closed = mutableSetOf<String>()
        val forms = mutableMapOf<String, View>() // open edit forms, kept so typing survives a redraw

        val summary: TextView
        val percent: TextView
        val search = ui.input(tr(bangla, "Search tasks, laws, responsible persons,")).apply { setSingleLine() }
        val chips: LinearLayout
        val count: TextView
        val status: TextView
        val list: LinearLayout
        lateinit var refresh: () -> Unit

        with(ui) {
            val logo = logo()
            logo.setOnClickListener { showYears() }
            root.addView(logo.margin(top = 12))
            val more = row(icon(R.drawable.ic_more, fg))
            more.setPadding(dp(8), dp(9), dp(8), dp(9))
            more.setOnClickListener { menu(more) }
            more.contentDescription = t("Menu")
            val actions = row(space())
            if (editMode) {
                actions.addView(iconButton(R.drawable.ic_sliders, t("Edit year")) {
                    editChecklist(id, title.filter { it.isDigit() }.toInt(), subtitle) { y, name ->
                        showItems(id, "AGM $y", name)
                    }
                })
                actions.addView(iconButton(R.drawable.ic_trash, t("Delete checklist"), red) { deleteChecklist(id, title) })
            }
            actions.addView(button(t("Print"), R.drawable.ic_print) { print(title, subtitle, all) })
            actions.addView(more.margin(left = 4))
            root.addView(actions.full().margin(top = 16))
            root.addView(text(t("Annual General Meeting (AGM) Compliance Checklist"), 22f, bold = true).margin(top = 24))
            root.addView(text("$title · $subtitle", 14f, muted).margin(top = 6))

            summary = text(t("Loading…"), 12f, muted)
            percent = text("", 18f, green, true)
            val labels = column().apply {
                addView(text(t("Overall progress"), 14f, bold = true))
                addView(summary)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val progress = row(labels, percent)
            progress.background = box(raised, radius = 14)
            progress.setPadding(dp(16), dp(14), dp(16), dp(14))
            root.addView(progress.full().margin(top = 18))

            search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
            search.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(muted)
            search.compoundDrawablePadding = dp(8)
            root.addView(search.full().margin(top = 22))
            chips = row()
            count = text("", 12f, muted)
            root.addView(chips.full().margin(top = 8))
            root.addView(row(space(), button(t("Add item"), null, tint, green) { addItem(id, all) { reopen() } }
                .apply { addView(icon(R.drawable.ic_plus, green, 16).margin(left = 8)) }).full().margin(top = 8))
            status = text("", 12f, muted)
            root.addView(status.margin(top = 14))
            list = column()
            root.addView(list.full())
        }

        fun cache() = api.prefs.edit().putString("items_$id", JSONArray(all).toString()).apply()

        fun toggle(item: JSONObject, done: Boolean) {
            val oldDate = item.str("completed_date")
            val date = if (done) java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date()) else null
            fun apply(value: Boolean, on: String) {
                item.put("done", value).put("completed_date", on)
                refresh()
            }
            status.text = t("Saving…")
            apply(done, date ?: "")
            io({ api.setDone(item.getString("id"), done, date) }, { saved ->
                if (!saved) { toast(t("Changed elsewhere. Reloading.")); reopen() }
                else { status.text = t("Saved"); cache() }
            }, {
                apply(!done, oldDate)
                status.text = t("Not saved")
                toast(if (bangla) "সংরক্ষণ হয়নি: $it" else "Not saved: $it")
            })
        }

        fun itemRow(item: JSONObject): View = with(ui) {
            val done = item.optBoolean("done")
            val check = checkMark(done)
            // A larger touch area around the small box.
            val touch = row(check).apply {
                setPadding(dp(12), dp(14), dp(10), dp(14))
                contentDescription = t(if (done) "Mark as not done" else "Mark as done")
                setOnClickListener { toggle(item, !done) }
            }
            val body = column().apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setPadding(0, dp(12), dp(12), dp(12))
            }
            val heading = SpannableStringBuilder(field(item, "title"))
            if (item.optBoolean("important")) heading.append("  ☆").setSpan(
                android.text.style.ForegroundColorSpan(orange), heading.length - 1, heading.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val titleView = text(heading, 15f, if (done) muted else fg, true)
            if (done) titleView.paintFlags = titleView.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            body.addView(titleView)
            fun meta(value: CharSequence) {
                if (value.isNotEmpty()) body.addView(text(value, 12f, muted).margin(top = 6))
            }
            fun labelled(label: String, value: String) {
                if (value.isEmpty()) return
                val s = SpannableStringBuilder("$label: $value")
                s.setSpan(StyleSpan(Typeface.BOLD), 0, label.length + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                s.setSpan(android.text.style.ForegroundColorSpan(fg), 0, label.length + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                meta(s)
            }
            meta(field(item, "law"))
            labelled("Deadline", field(item, "deadline_text"))
            labelled("Due", item.str("due_date"))
            labelled("Completed", item.str("completed_date"))
            labelled("Responsible", item.str("responsible_person"))
            labelled("Note", item.str("note"))
            if (editMode) {
                val key = item.getString("id")
                val open = key in forms
                val expand = row(text(t("Edit all item fields"), 13f, fg, true),
                    icon(if (open) R.drawable.ic_up else R.drawable.ic_down, fg, 14).margin(left = 6))
                expand.setPadding(dp(6), dp(8), dp(8), dp(8))
                expand.setOnClickListener {
                    if (forms.remove(key) == null) forms[key] = ItemForm(this@MainActivity, ui, item, bangla,
                        onDelete = {
                            confirmDelete(t("Delete item?"), if (bangla) "আইটেম ${item.optInt("item_number")} স্থায়ীভাবে মুছে যাবে।" else "Item ${item.optInt("item_number")} will be permanently deleted.") {
                                io({ api.deleteItems(listOf(key)) }, {
                                    all = all.filter { it.getString("id") != key }
                                    forms.remove(key)
                                    cache()
                                    refresh()
                                })
                            }
                        },
                        onSave = { change ->
                            io({ api.updateItem(key, change) }, { saved ->
                                val fresh = saved.optJSONObject(0) ?: return@io toast("Not saved")
                                fresh.keys().forEach { item.put(it, fresh.get(it)) }
                                all = all.sortedBy { it.optInt("item_number") }
                                forms.remove(key)
                                status.text = t("Saved")
                                cache()
                                refresh()
                            })
                        }).view
                    refresh()
                }
                body.addView(expand.margin(top = 6))
                forms[key]?.let { form ->
                    (form.parent as? ViewGroup)?.removeView(form)
                    body.addView(form.full().margin(top = 6))
                }
            }
            val number = text("${item.optInt("item_number")}.", 15f, muted).apply { setPadding(0, dp(12), dp(10), 0) }
            LinearLayout(this@MainActivity).apply {
                if (done) background = box(surface, radius = 6)
                addView(touch)
                addView(number)
                addView(body)
            }
        }

        refresh = {
            with(ui) {
                val q = search.text.toString().trim()
                val shown = all.filter {
                    val done = it.optBoolean("done")
                    (filter == 0 || (filter == 1 && !done) || (filter == 2 && done) ||
                        (filter == 3 && it.optBoolean("important"))) &&
                        listOf(field(it, "title"), field(it, "law"), it.str("responsible_person"))
                            .any { value -> value.contains(q, ignoreCase = true) }
                }
                val done = all.count { it.optBoolean("done") }
                summary.text = if (all.isEmpty()) t("No items yet") else if (bangla) "$done / ${all.size} সম্পন্ন" else "$done / ${all.size} completed"
                percent.text = "${if (all.isEmpty()) 0 else (done * 100f / all.size).roundToInt()}%"

                chips.removeAllViews()
                listOf("All", "Pending", "Done", "Important").forEachIndexed { i, label ->
                    val chip = text(t(label), 13f, if (i == filter) green else fg, true)
                    if (i == filter) chip.background = box(tint, radius = 8)
                    chip.setPadding(dp(8), dp(7), dp(8), dp(7))
                    chip.setOnClickListener { filter = i; refresh() }
                    chips.addView(chip)
                }
                chips.addView(space())
                count.text = if (bangla) "${shown.size} / ${all.size}টি আইটেম" else "${shown.size} / ${all.size} items"
                chips.addView(count)

                list.removeAllViews()
                var phase: String? = null
                shown.groupBy { field(it, "phase") to field(it, "section") }.forEach { (key, items) ->
                    if (key.first != phase) {
                        phase = key.first
                        list.addView(text(key.first, 16f, bold = true).margin(top = 14))
                        if (editMode) {
                            val members = all.filter { field(it, "phase") == key.first }
                            list.addView(groupActions("phase", key.first, members,
                                renamed = { forms.clear(); cache(); refresh() },
                                removed = { ids -> all = all.filter { it.getString("id") !in ids }; cache(); refresh() })
                                .margin(top = 4))
                        }
                    }
                    val name = key.first + "/" + key.second
                    val open = name !in closed
                    val whole = all.filter { field(it, "phase") == key.first && field(it, "section") == key.second }
                    val card = column()
                    card.background = box(bg, border, 12)
                    card.setPadding(dp(1), dp(1), dp(1), dp(1))
                    val labels = column().apply {
                        addView(text(key.second, 14f, bold = true))
                        addView(text(if (bangla) "${whole.count { it.optBoolean("done") }} / ${whole.size} সম্পন্ন" else "${whole.count { it.optBoolean("done") }} / ${whole.size} completed", 12f, muted)
                            .margin(top = 4))
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    }
                    val head = row(labels, icon(if (open) R.drawable.ic_up else R.drawable.ic_down, fg, 16))
                    head.setPadding(dp(14), dp(12), dp(14), dp(12))
                    head.setOnClickListener {
                        if (!closed.remove(name)) closed.add(name)
                        refresh()
                    }
                    card.addView(head.full())
                    if (open && editMode) card.addView(groupActions("section", key.second, whole,
                        renamed = { forms.clear(); cache(); refresh() },
                        removed = { ids -> all = all.filter { it.getString("id") !in ids }; cache(); refresh() })
                        .full().margin(left = 6, right = 6, bottom = 6))
                    if (open) items.forEach {
                        card.addView(View(this@MainActivity).apply { setBackgroundColor(border) }, -1, dp(1))
                        card.addView(itemRow(it).full().margin(left = 6, top = 4, right = 6, bottom = 4))
                    }
                    list.addView(card.full().margin(top = 10))
                }
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = refresh()
            override fun afterTextChanged(s: Editable?) {}
        })
        api.prefs.getString("items_$id", null)?.let { all = JSONArray(it).objects(); refresh() }
        io({ api.items(id) }, {
            api.prefs.edit().putString("items_$id", it.toString()).apply()
            all = it.objects()
            refresh()
        })
    }

    // Writes a text to the language column the app is showing, matching the row's existing columns.
    private fun put(target: JSONObject, sample: JSONObject?, name: String, value: String) {
        val own = name + if (bangla) "_bn" else "_en"
        if (sample == null) target.put(name + "_en", value).put(name + "_bn", value)
        else if (sample.has(own)) target.put(own, value)
        else target.put(name, value)
    }

    // "Edit phase / Delete phase" (or section): changes every item in the group.
    private fun groupActions(
        kind: String, name: String, members: List<JSONObject>,
        renamed: () -> Unit, removed: (Set<String>) -> Unit
    ): LinearLayout = with(ui) {
        val ids = members.map { it.getString("id") }
        row(
            link(t("Edit $kind"), R.drawable.ic_pencil) {
                val sample = members.first()
                val columns = ItemForm.columns(sample, kind)
                val boxes = columns.map { input(t(kind.replaceFirstChar(Char::uppercase)), sample.str(it)) }
                form(t("Edit $kind"), boxes) {
                    val change = JSONObject()
                    columns.zip(boxes).forEach { (column, box) ->
                        val value = box.text.toString().trim()
                        if (value != sample.str(column)) change.put(column, value)
                    }
                    if (change.length() > 0) io({ api.updateItems(ids, change) }, { saved ->
                        if (saved.length() == 0) return@io toast(t("Not saved"))
                        members.forEach { item -> change.keys().forEach { item.put(it, change.get(it)) } }
                        renamed()
                    })
                    true
                }
            },
            link(t("Delete $kind"), R.drawable.ic_trash, red) {
                confirmDelete(t("Delete $kind?"), if (bangla) "\"$name\" এবং এর ${ids.size}টি আইটেম স্থায়ীভাবে মুছে যাবে।" else "\"$name\" and its ${ids.size} items will be permanently deleted.") {
                    io({ api.deleteItems(ids) }, { removed(ids.toSet()) })
                }
            }
        )
    }

    private fun addItem(checklist: String, all: List<JSONObject>, done: () -> Unit) {
        val last = all.lastOrNull()
        val phase = ui.input(t("Phase"), last?.let { field(it, "phase") } ?: "")
        val section = ui.input(t("Section"), last?.let { field(it, "section") } ?: "")
        val title = ui.input(t("Task"))
        val law = ui.input(t("Law"))
        val deadline = ui.input(t("Deadline"))
        form(tr(bangla, "Add item"), listOf(phase, section, title, law, deadline)) {
            if (title.text.isBlank()) {
                toast(t("Enter the task"))
                false
            } else {
                // Reuse a matching section's row so both languages keep the same grouping.
                val match = all.lastOrNull {
                    field(it, "phase") == phase.text.toString().trim() &&
                        field(it, "section") == section.text.toString().trim()
                }
                val item = JSONObject().put("checklist_id", checklist)
                    .put("item_number", (all.maxOfOrNull { it.optInt("item_number") } ?: 0) + 1)
                listOf("phase" to phase, "section" to section).forEach { (name, box) ->
                    if (match == null) put(item, last, name, box.text.toString().trim())
                    else listOf(name, name + "_en", name + "_bn").filter { match.has(it) && !match.isNull(it) }
                        .forEach { item.put(it, match.get(it)) }
                }
                listOf("title" to title, "law" to law, "deadline_text" to deadline).forEach { (name, box) ->
                    put(item, last, name, box.text.toString().trim())
                }
                io({ api.addItem(item) }, { done() })
                true
            }
        }
    }

    private fun print(title: String, subtitle: String, items: List<JSONObject>) {
        if (items.isEmpty()) return toast(t("Nothing to print yet"))
        fun e(value: String) = TextUtils.htmlEncode(value)
        val rows = items.joinToString("") {
            "<tr><td>${it.optInt("item_number")}</td><td>${e(field(it, "title"))}</td><td>${e(field(it, "law"))}</td>" +
                "<td>${e(field(it, "deadline_text"))}</td><td>${if (it.optBoolean("done")) "✓" else ""}</td></tr>"
        }
        val html = "<meta charset=utf-8><style>${Fonts.CSS}body{font:12px Inter,'Noto Sans Bengali',sans-serif}table{border-collapse:collapse;width:100%}" +
            "td,th{border:1px solid #999;padding:5px;text-align:left;vertical-align:top}</style>" +
            "<h2>${e(t("Annual General Meeting (AGM) Compliance Checklist"))}</h2><p>${e(title)} · ${e(subtitle)}</p>" +
            if (bangla) "<table><tr><th>#</th><th>কাজ</th><th>আইন</th><th>সময়সীমা</th><th>সম্পন্ন</th></tr>$rows</table>"
            else "<table><tr><th>#</th><th>Task</th><th>Law</th><th>Deadline</th><th>Done</th></tr>$rows</table>"
        val view = WebView(this)
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String?) {
                (getSystemService(Context.PRINT_SERVICE) as PrintManager)
                    .print(title, v.createPrintDocumentAdapter(title), PrintAttributes.Builder().build())
            }
        }
        view.loadDataWithBaseURL("file:///android_asset/fonts/", html, "text/html", "utf-8", null)
        printView = view // kept alive while the system reads it
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (inDetail) showYears() else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        updater.onResume()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) updater.onStop()
    }
}
