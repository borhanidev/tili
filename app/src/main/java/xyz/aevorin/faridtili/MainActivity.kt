package xyz.aevorin.faridtili

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.*
import android.widget.Toast

private const val HOME = "https://faridtili.aevorin.xyz/"
private const val HOST = "faridtili.aevorin.xyz"
private const val FILE_REQUEST = 1

// Reads the page background as "r,g,b" (the canvas converts any CSS colour format).
private const val COLOR_JS = """(function(){
var c=document.createElement('canvas');c.width=c.height=1;var x=c.getContext('2d');
var els=[document.body,document.documentElement];
for(var i=0;i<els.length;i++){if(!els[i])continue;
x.clearRect(0,0,1,1);x.fillStyle='rgba(0,0,0,0)';x.fillStyle=getComputedStyle(els[i]).backgroundColor;
x.fillRect(0,0,1,1);var d=x.getImageData(0,0,1,1).data;
if(d[3]>0)return d[0]+','+d[1]+','+d[2];}
return '';})()"""

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var updater: Updater
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        updater = Updater(this).also { it.check() }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "https" && url.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                } catch (e: ActivityNotFoundException) {
                    toast("No app can open this link")
                }
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                val failed = request.url.toString()
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("Can't load the page. Check your internet connection.")
                    .setPositiveButton("Retry") { _, _ -> view.loadUrl(failed) }
                    .setNegativeButton("Close") { _, _ -> finish() }
                    .show()
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = params.createIntent()
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                return try {
                    startActivityForResult(intent, FILE_REQUEST)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }

        web.setDownloadListener { url, userAgent, disposition, mime, _ ->
            if (!url.startsWith("http")) {
                toast("This download type isn't supported yet")
                return@setDownloadListener
            }
            val name = URLUtil.guessFileName(url, disposition, mime)
            val request = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .addRequestHeader("User-Agent", userAgent)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
            if (Build.VERSION.SDK_INT >= 29) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            } else {
                request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name)
            }
            getSystemService(DownloadManager::class.java).enqueue(request)
            toast("Downloading $name")
        }

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) web.loadUrl(HOME)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != FILE_REQUEST) return
        val clip = data?.clipData
        val result = if (resultCode == RESULT_OK && clip != null) {
            Array(clip.itemCount) { clip.getItemAt(it).uri }
        } else {
            WebChromeClient.FileChooserParams.parseResult(resultCode, data)
        }
        fileCallback?.onReceiveValue(result)
        fileCallback = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Skip login entries; on the login page itself, back leaves the app.
        val history = web.copyBackForwardList()
        if (!isLogin(web.url)) {
            for (i in history.currentIndex - 1 downTo 0) {
                if (!isLogin(history.getItemAtIndex(i).url)) {
                    web.goBackOrForward(i - history.currentIndex)
                    return
                }
            }
        }
        super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    private fun isLogin(url: String?) =
        url != null && Uri.parse(url).path?.trimEnd('/') == "/login"

    // Keeps the system bars the same colour as the page, including theme changes.
    private val matchBars = object : Runnable {
        override fun run() {
            web.evaluateJavascript(COLOR_JS) { value ->
                val rgb = value.trim('"').split(",").mapNotNull { it.toIntOrNull() }
                if (rgb.size == 3) setBarColor(Color.rgb(rgb[0], rgb[1], rgb[2]))
            }
            web.postDelayed(this, 700)
        }
    }

    @Suppress("DEPRECATION")
    private fun setBarColor(color: Int) {
        window.statusBarColor = color
        val light = Color.luminance(color) > 0.5f
        var flags = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
        if (Build.VERSION.SDK_INT >= 26) {
            window.navigationBarColor = color
            if (light) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.systemUiVisibility = flags
    }

    override fun onResume() {
        super.onResume()
        web.post(matchBars)
        updater.onResume()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) updater.onStop()
    }

    override fun onPause() {
        web.removeCallbacks(matchBars)
        CookieManager.getInstance().flush()
        super.onPause()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
