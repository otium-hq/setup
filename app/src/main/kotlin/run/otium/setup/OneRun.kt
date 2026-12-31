package run.otium.setup

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

private const val TAG = "OneRun"
private const val AGAIN_MS = 1_000L

/** Setup's work in the background, one run at a time. Call from the main thread. */
class OneRun {
    private val main = Handler(Looper.getMainLooper())
    private var run by mutableStateOf<Thread?>(null)
    private var code: String? = null

    val going get() = run != null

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
            end()
        }
        return false
    }

    /** Ends the run that's going, if any. */
    fun stop() {
        if (run == null) return
        next = next ?: {}
        end()
    }

    /** Interrupts the run until it's over: Android swallows an interrupt that comes while setup reads another app's screen. */
    private fun end() {
        // Reason: once the new run has started, there's nothing left to end
        if (next == null) return
        run?.interrupt()
        main.postDelayed(::end, AGAIN_MS)
    }

    /** Runs `work`; InterruptedException out of it means a new code came, or its job is over. */
    fun start(code: String?, work: () -> Unit) {
        this.code = code
        run = thread(name = "provision") {
            try {
                work()
            } catch (_: InterruptedException) {
                Log.i(TAG, "this run was ended")
            } finally {
                main.post {
                    run = null
                    next?.also { next = null }?.invoke()
                }
            }
        }
    }
}
