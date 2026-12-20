package com.local.lightbs

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private var lastMsg = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(pad, pad * 2, pad, pad)

        status = TextView(this)
        status.textSize = 16f

        val on = Button(this)
        on.text = "Allow light theme in Battery Saver"
        on.setOnClickListener { doSet(true) }

        val off = Button(this)
        off.text = "Back to default"
        off.setOnClickListener { doSet(false) }

        root.addView(status)
        root.addView(on)
        root.addView(off)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    private fun doSet(allow: Boolean) {
        status.text = "Working..."
        Thread {
            val msg = Core.set(this, allow)
            runOnUiThread {
                lastMsg = msg
                show()
            }
        }.start()
    }

    private fun show() {
        status.text = "Light theme allowed: " + (if (Core.isActive(this)) "YES" else "NO") +
            "\nSaved value: " + Core.current(this).ifEmpty { "(empty)" } +
            "\nPermission: " + (if (Core.hasPermission(this)) "granted" else "not yet") +
            "\n\n" + lastMsg
    }
}
