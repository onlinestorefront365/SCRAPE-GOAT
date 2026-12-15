package com.joe.bbotgui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

// Native Android shell: full-screen WebView running the bundled BBOT GUI.
// On every launch it checks GitHub Releases for a newer build and offers
// to download + install it.
class MainActivity : Activity() {
    private lateinit var web: WebView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.cacheMode = WebSettings.LOAD_DEFAULT
        web.webViewClient = WebViewClient()
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
        checkForUpdate()
    }

    private fun checkForUpdate() {
        thread {
            try {
                val conn = URL("https://api.github.com/repos/onlinestorefront365/bbot-gui-android/releases/latest")
                    .openConnection()
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val json = JSONObject(conn.getInputStream().bufferedReader().readText())
                val tag = json.optString("tag_name")
                val info = packageManager.getPackageInfo(packageName, 0)
                // CI tags releases "build-N" and bakes N into versionCode.
                val remoteBuild = Regex("^build-(\\d+)$").find(tag)?.groupValues?.get(1)?.toLongOrNull()
                    ?: return@thread
                val currentBuild = info.longVersionCode
                if (remoteBuild <= currentBuild) return@thread
                val current = "build $currentBuild"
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
                        .setMessage("BBOT GUI $tag is available (you have $current). Download and install?")
                        .setPositiveButton("Update") { _, _ -> downloadAndInstall(apkUrl) }
                        .setNegativeButton("Later", null)
                        .show()
                }
            } catch (e: Exception) {
                // Offline or no release yet: stay quiet, app still works.
            }
        }
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val c = current.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }; val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun downloadAndInstall(url: String) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow installs from BBOT GUI, then tap Update again", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        Toast.makeText(this, "Downloading update...", Toast.LENGTH_LONG).show()
        thread {
            try {
                val dest = File(cacheDir, "bbot-update.apk")
                URL(url).openStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                val uri = Uri.parse("content://$packageName.fileprovider/bbot-update.apk")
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

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add("Terminal"); menu.add("Check for updates"); return true
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.title) {
            "Terminal" -> startActivity(Intent(this, TerminalActivity::class.java))
            "Check for updates" -> { Toast.makeText(this, "Checking GitHub...", Toast.LENGTH_SHORT).show(); checkForUpdate() }
        }
        return super.onOptionsItemSelected(item)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
