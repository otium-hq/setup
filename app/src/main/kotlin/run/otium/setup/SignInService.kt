package run.otium.setup

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

private const val TAG = "SignInService"
private const val POLL_MS = 300L
private const val STEP_TIMEOUT_MS = 30_000L
private const val SWITCH_MS = 1_000L
private const val TAP_AGAIN_MS = 5_000L

/** How long the cover stays off once something else came to the front, and how long the owner can be away before setup gives up. */
private const val LIFT_MS = 1_000L
private const val AWAY_MS = 60_000L

/** How long setup gets to come to the front. */
private const val BACK_MS = 5_000L

/** Android's own bars and panels: they show above the cover anyway. */
private const val SYSTEM_UI = "com.android.systemui"

/** Fills in apps' login screens. On only while [SignIn] runs; reads only the screen of the app being signed in. */
class SignInService : AccessibilityService() {
    override fun onServiceConnected() {
        // Reason: Android turns it back on if setup died halfway through signing in
        if (!SignIn.running) return disableSelf()
        if (Settings.canDrawOverlays(this)) cover = Cover(this, ::stop)
        connected = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = null
        cover?.remove()
        cover = null
        return super.onUnbind(intent)
    }

    /** Gets out of the way of anything that isn't an app being signed in: a call, an emergency screen, Android asking something. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val app = event.packageName?.toString() ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || app in opened || app == packageName || app == SYSTEM_UI) return
        cover?.lift()
        liftedAt = SystemClock.elapsedRealtime()
        // Reason: whatever came to the front may need the keyboard
        softKeyboardController.showMode = SHOW_MODE_AUTO
    }

    override fun onInterrupt() = Unit

    /** Null where setup may not draw over other apps. */
    var cover: Cover? = null
        private set

    private val opened = mutableSetOf<String>()

    /** When something else came to the front; null while the app being signed in is there. */
    @Volatile
    private var liftedAt: Long? = null

    /** Whether the owner pressed Stop, or went off to something else. No more apps get opened after that. */
    @Volatile
    var stopped = false
        private set

    @Volatile
    var left = false
        private set

    /** How many steps of the last script worked. */
    var stepsDone = 0
        private set

    fun stop() {
        stopped = true
        mainExecutor.execute { cover?.lift() }
    }

    /** Brings setup back to the front, under the cover: it goes only once it hides nothing else. Blocking. */
    fun comeBack() {
        startActivity(packageManager.getLaunchIntentForPackage(packageName))
        val deadline = SystemClock.elapsedRealtime() + BACK_MS
        while (rootInActiveWindow?.packageName != packageName && SystemClock.elapsedRealtime() < deadline) Thread.sleep(POLL_MS)
    }

    /** Runs `script`. Blocking. False if a step didn't work in time. */
    fun signIn(script: SignInScript, stepTimeoutMs: Long = STEP_TIMEOUT_MS): Boolean {
        if (stopped || left) return false
        mainExecutor.execute {
            opened += script.packageName
            coverUp()
        }
        startActivity(script.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val stuck = script.steps.withIndex().firstOrNull { (index, step) ->
            val again = script.steps.getOrNull(index - 1)?.takeIf { it is Step.Tap && it.again }
            !waitFor(script.packageName, step, stepTimeoutMs, again)
        }
        stepsDone = stuck?.index ?: script.steps.size
        if (stuck == null) return true
        // Reason: the step's number, not the step: it holds the password
        Log.w(TAG, "${script.packageName}: step ${stuck.index + 1} didn't work")
        return false
    }

    private fun waitFor(packageName: String, step: Step, timeoutMs: Long, again: Step?): Boolean {
        // Reason: the clock, not a number of tries: reading a frozen app's screen takes seconds
        var deadline = SystemClock.elapsedRealtime() + timeoutMs
        var tapAt = SystemClock.elapsedRealtime() + TAP_AGAIN_MS
        while (SystemClock.elapsedRealtime() < deadline && !stopped) {
            val screen = rootInActiveWindow?.takeIf { it.packageName == packageName }
            liftedAt?.let { since ->
                val away = SystemClock.elapsedRealtime() - since
                left = screen == null && away > AWAY_MS
                if (left) return false
                if (screen != null && away > LIFT_MS) mainExecutor.execute { coverUp() }
                // Reason: the app gets its full time again once the owner is back from a call
                deadline = SystemClock.elapsedRealtime() + timeoutMs
            }
            if (screen != null && perform(step, screen.all())) return true
            if (again != null && screen != null && SystemClock.elapsedRealtime() > tapAt) {
                perform(again, screen.all())
                tapAt = SystemClock.elapsedRealtime() + TAP_AGAIN_MS
            }
            Thread.sleep(POLL_MS)
        }
        return false
    }

    private fun coverUp() {
        if (stopped) return
        liftedAt = null
        val cover = cover ?: return
        cover.show()
        // Reason: the keyboard would show above the cover
        softKeyboardController.showMode = SHOW_MODE_HIDDEN
    }

    private fun perform(step: Step, nodes: List<AccessibilityNodeInfo>): Boolean {
        val fields = nodes.filter { it.isEditable }
        return when (step) {
            is Step.Type -> fields.size == step.of && fields[step.field].type(step.text)

            is Step.Tap -> nodes.labelled(step.label).around { it.isClickable && it.isEnabled }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

            is Step.TurnOn -> nodes.labelled(step.label).around { it.isCheckable }?.let { switch ->
                if (!switch.isChecked) {
                    switch.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    // Reason: a second click before the app shows the first would turn it off again
                    Thread.sleep(SWITCH_MS)
                }
                switch.refresh() && switch.isChecked
            } == true

            is Step.See -> nodes.labelled(step.label).isNotEmpty()
        }
    }

    private fun List<AccessibilityNodeInfo>.labelled(label: String) = filter { (it.text ?: it.contentDescription)?.startsWith(label) == true }

    /** The first button or switch one of these labels sits on: the label is often a part of its own inside it. */
    private fun List<AccessibilityNodeInfo>.around(fits: (AccessibilityNodeInfo) -> Boolean) = firstNotNullOfOrNull { label -> generateSequence(label) { it.parent }.firstOrNull(fits) }

    // Reason: Flutter apps drop text set on a field that isn't focused, so the first try only focuses it
    private fun AccessibilityNodeInfo.type(text: String): Boolean = if (isFocused) {
        performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )
    } else {
        performAction(AccessibilityNodeInfo.ACTION_CLICK)
        false
    }

    /** This node and everything below it, top to bottom. */
    private fun AccessibilityNodeInfo.all(): List<AccessibilityNodeInfo> = listOf(this) + (0 until childCount).mapNotNull { getChild(it) }.flatMap { it.all() }

    companion object {
        @Volatile
        var connected: SignInService? = null
            private set
    }
}
