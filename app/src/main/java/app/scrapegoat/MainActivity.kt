package app.scrapegoat

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

// Scrape-Goat for Android. The crawler and search run on the phone itself;
// the UI is public/index.html in a full-screen WebView. For your own sites
// and files only — see DISCLAIMER.md.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var engine: Engine

    // Only the bundled page can call this: no remote content is ever loaded into the WebView.
    private inner class Bridge {
        @JavascriptInterface fun request(method: String, url: String, body: String): String = engine.request(method, url, body)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = Engine(File(filesDir, "crawl.json"))
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.scheme == "http" || u.scheme == "https") { // result links open in the browser, never in this WebView
                    startActivity(Intent(Intent.ACTION_VIEW, u)); return true
                }
                return false
            }
        }
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
        checkForUpdate(silent = true)
    }

    override fun onDestroy() { if (isFinishing) engine.stop(); super.onDestroy() }

    private fun checkForUpdate(silent: Boolean) {
        thread {
            try {
                val conn = URL("https://api.github.com/repos/onlinestorefront365/SCRAPE-GOAT/releases/latest").openConnection()
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val json = JSONObject(conn.getInputStream().bufferedReader().readText())
                val tag = json.optString("tag_name")
                val remoteBuild = Regex("^build-(\\d+)$").find(tag)?.groupValues?.get(1)?.toLongOrNull() ?: return@thread
                val currentBuild = packageManager.getPackageInfo(packageName, 0).longVersionCode
                if (remoteBuild <= currentBuild) {
                    if (!silent) runOnUiThread { Toast.makeText(this, "You're up to date", Toast.LENGTH_SHORT).show() }
                    return@thread
                }
                val assets = json.optJSONArray("assets") ?: return@thread
                var apkUrl = ""
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) apkUrl = a.optString("browser_download_url")
                }
                if (apkUrl.isEmpty()) return@thread
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage("Scrape-Goat $tag is available (you have build $currentBuild). Download and install?")
                        .setPositiveButton("Update") { _, _ -> downloadAndInstall(apkUrl) }
                        .setNegativeButton("Later", null)
                        .show()
                }
            } catch (e: Exception) {
                if (!silent) runOnUiThread { Toast.makeText(this, "Couldn't check for updates", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun downloadAndInstall(url: String) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow installs from Scrape-Goat, then tap Update again", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        Toast.makeText(this, "Downloading update...", Toast.LENGTH_LONG).show()
        thread {
            try {
                val dest = File(cacheDir, UpdateProvider.FILE)
                URL(url).openStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                val uri = Uri.parse("content://$packageName.fileprovider/${UpdateProvider.FILE}")
                runOnUiThread {
                    startActivity(Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Update download failed", Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { menu.add("Check for updates"); return true }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.title == "Check for updates") { Toast.makeText(this, "Checking GitHub...", Toast.LENGTH_SHORT).show(); checkForUpdate(silent = false) }
        return super.onOptionsItemSelected(item)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
