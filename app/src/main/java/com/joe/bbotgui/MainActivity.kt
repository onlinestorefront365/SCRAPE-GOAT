package com.joe.bbotgui

import android.app.Activity
import android.os.Bundle
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.view.Menu
import android.view.MenuItem

// Native Android shell: full-screen WebView running the bundled BBOT GUI.
// Scans execute on the Node/BBOT server (Termux on this phone, or a computer);
// set the server address in the page if it is not 127.0.0.1:8787.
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
    }
    override fun onCreateOptionsMenu(menu: Menu): Boolean { menu.add("Terminal"); return true }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.title == "Terminal") startActivity(Intent(this, TerminalActivity::class.java))
        return super.onOptionsItemSelected(item)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
