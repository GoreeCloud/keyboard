package com.goreecloud.keyboard.qa

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView

/** Test-only stand-in for a browser. It has no INTERNET permission, records the
 * hand-off it receives in memory and never opens the address. */
class QaReferenceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "QA reference received" })
        synchronized(received) { received.add(Intent(intent)) }
    }

    companion object {
        private val received = mutableListOf<Intent>()
        fun snapshot(): List<Intent> = synchronized(received) { received.toList() }
        fun reset() = synchronized(received) { received.clear() }
    }
}
