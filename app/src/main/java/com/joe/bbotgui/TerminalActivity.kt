package com.joe.bbotgui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

// Built-in terminal: a real shell session inside the app, no Termux needed.
// First run: "Install environment" downloads proot + a Debian rootfs into
// app storage and installs Python, Node and BBOT inside it. After that,
// "bbot" and "node server.js" run from this terminal / the GUI server field.
class TerminalActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var writer: OutputStreamWriter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val install = Button(this).apply { text = "Install environment" }
        val startServer = Button(this).apply { text = "Start BBOT server" }
        bar.addView(install); bar.addView(startServer)
        root.addView(bar)
        status = TextView(this).apply { text = "Status: ready"; setTextColor(Color.WHITE); setPadding(16,8,16,8) }
        root.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        root.addView(progress)
        val scroll = ScrollView(this)
        output = TextView(this).apply { setTextColor(Color.GREEN); textSize = 13f; setPadding(16,16,16,16) }
        scroll.addView(output)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = EditText(this).apply { hint = "command"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        val run = Button(this).apply { text = "Run" }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(run)
        root.addView(row)
        setContentView(root)

        startShell()
        run.setOnClickListener { send(input.text.toString()); input.text.clear() }
        install.setOnClickListener { send("sh \$HOME/bootstrap.sh") }
        startServer.setOnClickListener { send("bbot-server") }
    }

    private var rootfsError: String? = null

    private fun startShell() {
        val home = filesDir
        // Extract bootstrap script + server files from assets on first launch.
        for (name in listOf("bootstrap.sh", "server.js", "index.html")) {
            val dest = File(home, name)
            assets.open(name).use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        }
        // Bundled Debian rootfs: extract once, only until it is unpacked.
        val rootfsTar = File(home, "rootfs.tar.gz")
        if (!File(home, "rootfs/bin/bash").exists() && !rootfsTar.exists()) {
            try {
                assets.open("rootfs.tar.gz").use { i -> rootfsTar.outputStream().use { o -> i.copyTo(o) } }
            } catch (e: Exception) {
                rootfsTar.delete()
                rootfsError = "Could not unpack bundled Debian from the APK: ${e.javaClass.simpleName}: ${e.message}"
            }
        }
        val pb = ProcessBuilder("/system/bin/sh")
            .directory(home).redirectErrorStream(true)
        pb.environment()["HOME"] = home.absolutePath
        pb.environment()["PROOT"] = applicationInfo.nativeLibraryDir + "/libproot.so"
        pb.environment()["PATH"] = home.absolutePath + "/bin:/system/bin:/system/xbin"
        val proc = pb.start()
        writer = OutputStreamWriter(proc.outputStream)
        thread {
            BufferedReader(InputStreamReader(proc.inputStream)).forEachLine { line ->
                runOnUiThread {
                    output.append(line + "\n")
                    if (line.startsWith("STATUS:")) {
                        val parts = line.removePrefix("STATUS:").trim().split(" ", limit = 2)
                        parts[0].toIntOrNull()?.let { progress.progress = it }
                        if (parts.size > 1) { status.text = "Status: " + parts[1]; notifyStatus(parts[1]) }
                    }
                }
            }
        }
        rootfsError?.let { output.append("ERROR: $it\n") }
        send("echo BBOT terminal. Tap Install environment once, then Start BBOT server.")
    }

    private fun notifyStatus(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("bbot", "BBOT", NotificationManager.IMPORTANCE_LOW))
        val n = android.app.Notification.Builder(this, "bbot")
            .setContentTitle("BBOT GUI").setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download).build()
        nm.notify(1, n)
    }

    private fun send(cmd: String) {
        output.append("\$ $cmd\n")
        writer?.apply { write(cmd + "\n"); flush() }
    }
}
