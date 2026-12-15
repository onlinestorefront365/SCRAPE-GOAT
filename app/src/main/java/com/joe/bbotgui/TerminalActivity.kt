package com.joe.bbotgui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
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
    private var writer: OutputStreamWriter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val install = Button(this).apply { text = "Install environment" }
        val startServer = Button(this).apply { text = "Start BBOT server" }
        bar.addView(install); bar.addView(startServer)
        root.addView(bar)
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

    private fun startShell() {
        val home = filesDir
        // Extract bootstrap script + server files from assets on first launch.
        for (name in listOf("bootstrap.sh", "server.js", "index.html")) {
            val dest = File(home, name)
            if (!dest.exists()) assets.open(name).use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        }
        val pb = ProcessBuilder("/system/bin/sh")
            .directory(home).redirectErrorStream(true)
        pb.environment()["HOME"] = home.absolutePath
        pb.environment()["PATH"] = home.absolutePath + "/bin:/system/bin:/system/xbin"
        val proc = pb.start()
        writer = OutputStreamWriter(proc.outputStream)
        thread {
            BufferedReader(InputStreamReader(proc.inputStream)).forEachLine { line ->
                runOnUiThread { output.append(line + "\n") }
            }
        }
        send("echo BBOT terminal. Tap Install environment once, then Start BBOT server.")
    }

    private fun send(cmd: String) {
        output.append("\$ $cmd\n")
        writer?.apply { write(cmd + "\n"); flush() }
    }
}
