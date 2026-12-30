package run.otium.setup

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.concurrent.thread

private const val TAG = "OneRun"

/** Setup's work in the background, one run at a time. Call from the main thread. */
class OneRun {
    private val main = Handler(Looper.getMainLooper())
    private var run: Thread? = null
    private var code: String? = null

    /** What to start once the run of an older code has ended. */
    private var next: (() -> Unit)? = null

    /**
     * Whether a run for `code` can start now. Not beside one that's going: a run outlives the screen, and reopening setup must not start a second.
     * Only a new code ends that one, as its home, or an app it can't download, may never come. Then `later` is called.
     */
    fun free(code: String?, later: () -> Unit): Boolean {
        if (run == null) return true
        if (code != null && code != this.code) {
            next = later
            run?.interrupt()
        }
        return false
    }

    /** Runs `work`; InterruptedException out of it means a new code came. */
    fun start(code: String?, work: () -> Unit) {
        this.code = code
        run = thread(name = "provision") {
            try {
                work()
            } catch (_: InterruptedException) {
                Log.i(TAG, "a new code ended this run")
            } finally {
                main.post {
                    run = null
                    next?.also { next = null }?.invoke()
                }
            }
        }
    }
}
