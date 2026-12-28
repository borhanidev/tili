package xyz.aevorin.faridtili

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SignedOut : Exception("Please sign in again")

// Small Supabase client. Row Level Security limits everything to the signed-in user.
class Api(context: Context) {
    val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    val signedIn get() = prefs.contains("refresh")

    private fun send(method: String, path: String, body: String?, token: String?): Pair<Int, String> {
        val c = URL(BuildConfig.SUPABASE_URL + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 15000
        c.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Prefer", "return=representation")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code < 400) c.inputStream else c.errorStream
        return code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
    }

    private fun save(text: String) {
        val o = JSONObject(text)
        prefs.edit().putString("access", o.getString("access_token"))
            .putString("refresh", o.getString("refresh_token")).apply()
    }

    fun signIn(email: String, password: String, captcha: String) {
        val body = JSONObject().put("email", email).put("password", password)
            .put("gotrue_meta_security", JSONObject().put("captcha_token", captcha))
        val (code, text) = send("POST", "/auth/v1/token?grant_type=password", body.toString(), null)
        if (code >= 400) throw Exception(JSONObject(text).optString("msg", "Sign in failed"))
        save(text)
    }

    @Synchronized
    private fun call(method: String, path: String, body: String? = null): JSONArray {
        var result = send(method, path, body, prefs.getString("access", null))
        if (result.first == 401) {
            val refresh = JSONObject().put("refresh_token", prefs.getString("refresh", ""))
            val (code, text) = send("POST", "/auth/v1/token?grant_type=refresh_token", refresh.toString(), null)
            if (code == 400 || code == 401) throw SignedOut()
            if (code >= 400) throw Exception("Server error $code")
            save(text)
            result = send(method, path, body, prefs.getString("access", null))
        }
        if (result.first == 409) throw Exception("The database refused this because of a conflict")
        if (result.first >= 400) throw Exception("Server error ${result.first}")
        return JSONArray(result.second)
    }

    fun years() = call("GET", "/rest/v1/checklists?select=id,agm_year,name,checklist_items(done)&order=agm_year.desc")

    fun items(id: String) = call("GET", "/rest/v1/checklist_items?checklist_id=eq.$id&order=item_number")

    // Only saves if the row still has the old value, so a newer change is never overwritten.
    fun setDone(id: String, done: Boolean, date: String?): Boolean {
        val body = JSONObject().put("done", done).put("completed_date", date ?: JSONObject.NULL)
        return call("PATCH", "/rest/v1/checklist_items?id=eq.$id&done=eq.${!done}", body.toString()).length() > 0
    }

    fun createChecklist(year: Int, name: String) =
        call("POST", "/rest/v1/checklists", JSONObject().put("agm_year", year).put("name", name).toString())

    fun addItem(item: JSONObject) = call("POST", "/rest/v1/checklist_items", item.toString())

    fun updateItem(id: String, change: JSONObject) =
        call("PATCH", "/rest/v1/checklist_items?id=eq.$id", change.toString())

    private fun list(ids: List<String>) = ids.joinToString(",", "in.(", ")")

    // Row Level Security can silently match nothing, so an empty reply is an error.
    private fun changed(rows: JSONArray) =
        if (rows.length() == 0) throw Exception("Nothing was changed. Reload and try again.") else rows

    fun updateItems(ids: List<String>, change: JSONObject) =
        call("PATCH", "/rest/v1/checklist_items?id=${list(ids)}", change.toString())

    fun deleteItems(ids: List<String>) = changed(call("DELETE", "/rest/v1/checklist_items?id=${list(ids)}"))

    fun updateChecklist(id: String, year: Int, name: String) = changed(call("PATCH",
        "/rest/v1/checklists?id=eq.$id", JSONObject().put("agm_year", year).put("name", name).toString()))

    fun deleteChecklist(id: String) = changed(call("DELETE", "/rest/v1/checklists?id=eq.$id"))

    fun signOut() = prefs.edit().clear().apply()
}
