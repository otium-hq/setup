package run.otium.setup

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import java.io.File

/** Freezes for good the first time it's opened, and works in a new process, like Element X after its sign-in. */
class FreezingActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val frozenOnce = File(filesDir, "frozen")
        val first = frozenOnce.createNewFile()
        setContentView(TextView(this).apply { text = if (first) "Loading" else "Chats" })
        if (first) window.decorView.post { Thread.sleep(Long.MAX_VALUE) }
    }
}
