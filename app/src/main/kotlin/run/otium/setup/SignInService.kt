package run.otium.setup

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

private const val TAG = "SignInService"
private const val POLL_MS = 300L
private const val STEP_TIMEOUT_MS = 30_000L

/** Fills in apps' login screens. On only while [SignIn] runs; reads only the screen of the app being signed in. */
class SignInService : AccessibilityService() {
    override fun onServiceConnected() {
        // Reason: Android turns it back on if setup died halfway through signing in
        if (SignIn.running) connected = this else disableSelf()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /** Runs `script`. Blocking. False if a step didn't work in time. */
    fun signIn(script: SignInScript, stepTimeoutMs: Long = STEP_TIMEOUT_MS): Boolean {
        startActivity(script.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val stuck = script.steps.withIndex().firstOrNull { (_, step) -> !waitFor(script.packageName, step, stepTimeoutMs) } ?: return true
        // Reason: the step's number, not the step: it holds the password
        Log.w(TAG, "${script.packageName}: step ${stuck.index + 1} didn't work")
        return false
    }

    private fun waitFor(packageName: String, step: Step, timeoutMs: Long): Boolean {
        // Reason: the clock, not a number of tries: reading a frozen app's screen takes seconds
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val screen = rootInActiveWindow?.takeIf { it.packageName == packageName }
            if (screen != null && perform(step, screen.all())) return true
            Thread.sleep(POLL_MS)
        }
        return false
    }

    private fun perform(step: Step, nodes: List<AccessibilityNodeInfo>): Boolean {
        val fields = nodes.filter { it.isEditable }
        return when (step) {
            is Step.Type -> fields.size == step.of && fields[step.field].type(step.text)

            is Step.Tap -> nodes.labelled(step.label)
                .firstNotNullOfOrNull { label -> generateSequence(label) { it.parent }.firstOrNull { it.isClickable && it.isEnabled } }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

            is Step.See -> nodes.labelled(step.label).isNotEmpty()
        }
    }

    private fun List<AccessibilityNodeInfo>.labelled(label: String) = filter { (it.text ?: it.contentDescription)?.startsWith(label) == true }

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
