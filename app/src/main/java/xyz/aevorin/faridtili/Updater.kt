package xyz.aevorin.faridtili

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class Updater(private val activity: Activity) {
    private var apk: File? = null
    private var asked = false
    private var waitingForPermission = false
    private var installing = false
    private val bangla get() = activity.getSharedPreferences("app", Context.MODE_PRIVATE).getBoolean("bn", false)

    fun check() {
        if (BuildConfig.REPO.isEmpty()) return // only GitHub builds update
        thread {
            try {
                val api = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest")
                val release = JSONObject(api.openStream().bufferedReader().use { it.readText() })
                val version = release.getString("tag_name").removePrefix("v").toInt()
                if (version <= BuildConfig.VERSION_CODE) return@thread
                val assets = release.getJSONArray("assets")
                val url = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .first { it.getString("name").endsWith(".apk") }
                    .getString("browser_download_url")
                val part = File(activity.cacheDir, "update.part")
                URL(url).openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                val file = File(activity.cacheDir, "update.apk")
                check(part.renameTo(file))
                activity.runOnUiThread {
                    apk = file
                    if (!canBeSilent()) ask()
                }
            } catch (e: Exception) {
                // Offline or bad release: try again on the next launch.
            }
        }
    }

    // Android 12+ can skip the prompt once the app has updated itself.
    private fun canBeSilent(): Boolean =
        Build.VERSION.SDK_INT >= 31 && activity.packageManager
            .getInstallSourceInfo(activity.packageName).installingPackageName == activity.packageName

    private fun ask() {
        if (asked || activity.isFinishing || activity.isDestroyed) return
        asked = true
        AlertDialog.Builder(activity)
            .setMessage(tr(bangla, "A new version is ready. Install it now?"))
            .setPositiveButton(tr(bangla, "Update")) { _, _ ->
                if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                    waitingForPermission = true
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")))
                } else install()
            }
            .setNegativeButton(tr(bangla, "Later"), null)
            .show()
    }

    fun onResume() {
        InstallReceiver.confirm?.let {
            InstallReceiver.confirm = null
            activity.startActivity(it)
        }
        if (waitingForPermission) {
            waitingForPermission = false
            if (Build.VERSION.SDK_INT >= 26 && activity.packageManager.canRequestPackageInstalls()) install()
        }
    }

    // Silent updates are applied when the user leaves, so the app never closes mid-use.
    fun onStop() {
        if (canBeSilent()) install()
    }

    private fun install() {
        val file = apk ?: return
        if (installing) return
        installing = true
        val app = activity.applicationContext
        thread {
            try {
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= 31) {
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("update", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val result = PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java), flags)
                    session.commit(result.intentSender)
                }
            } catch (e: Exception) {
                installing = false
            }
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    companion object {
        var confirm: Intent? = null
    }

    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        val prompt = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
        prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // If the app is in the background Android may block this, so keep it for the next resume.
        val state = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(state)
        if (state.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
            context.startActivity(prompt)
        } else confirm = prompt
    }
}
