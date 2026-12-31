package run.otium.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch

/** The PIN a run waits for before it installs anything. The home already lets the phone in meanwhile. */
object OwnersLock {
    /** Whether the owner still has to pick one. */
    var due by mutableStateOf(false)
        private set
    private var settled = CountDownLatch(0)

    /** A run starts. */
    fun ask(due: Boolean) {
        this.due = due
        settled = CountDownLatch(if (due) 1 else 0)
    }

    /** The owner has a PIN now. */
    fun settle() {
        due = false
        settled.countDown()
    }

    /** Blocking. */
    fun await() = settled.await()

    /** The run is over, with a PIN or without. */
    fun over() {
        due = false
    }
}
