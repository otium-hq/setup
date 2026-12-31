package run.otium.setup

import android.view.accessibility.AccessibilityNodeInfo
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val LOOK_AGAIN_MS = 300L

/** Android's question is gone a moment before the app takes its switch back, and longer before a slow one turns it on. */
private const val SETTLE_MS = 1_000L
private val ANSWERED = 5.seconds

/**
 * Waits for the owner's answer to what Android asks them after a tap on a switch. Blocking.
 *
 * @param app where the switch is, called `label`
 * @param front what's on the screen now
 * @param close closes Android's question, for when nobody answers in `wait`
 * @return whether the switch is on after the answer
 */
fun answered(app: String, label: String, front: () -> AccessibilityNodeInfo?, close: () -> Unit, wait: Duration = 1.minutes): Boolean {
    var deadline = TimeSource.Monotonic.markNow() + wait
    var asked = false
    var screen = front()
    while (deadline.hasNotPassedNow()) {
        if (asked && screen?.packageName == app) {
            Thread.sleep(SETTLE_MS)
            if (front()?.all().orEmpty().isOn(label)) return true
            // Reason: they said no
            deadline = minOf(deadline, TimeSource.Monotonic.markNow() + ANSWERED)
        }
        asked = asked || screen?.packageName == SYSTEM_UI
        Thread.sleep(LOOK_AGAIN_MS)
        screen = front()
    }
    if (screen?.packageName == SYSTEM_UI) close()
    return false
}
