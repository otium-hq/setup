package run.otium.setup

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent

private const val TAG = "SignInService"
private const val POLL_MS = 300L
private const val STEP_TIMEOUT_MS = 30_000L
private const val TAP_AGAIN_MS = 5_000L

/** How long the cover stays off once something else came to the front, and how long the owner can be away before setup gives up. */
private const val LIFT_MS = 1_000L
private const val AWAY_MS = 60_000L

/** How often an app is opened again because the owner came back to setup. One that crashes looks the same, and must not open forever. */
private const val RETURNS = 3

/** How long setup gets to come to the front. */
private const val BACK_MS = 5_000L

/** Android's own bars, panels and questions: they show above the cover anyway. */
const val SYSTEM_UI = "com.android.systemui"

/** Fills in apps' login screens. On only while [SignIn] runs; reads only the screen of the app being signed in. */
class SignInService : AccessibilityService() {
    override fun onServiceConnected() {
        // Reason: Android turns it back on if setup died halfway through signing in
        if (!SignIn.running) return disableSelf()
        if (Settings.canDrawOverlays(this)) cover = Cover(this, ::stop)
        connected = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (connected === this) connected = null
        cover?.remove()
        cover = null
        return super.onUnbind(intent)
    }

    /** Switches itself off. Android takes a moment for that, and the next run must not get this one again. */
    fun finish() {
        connected = null
        disableSelf()
    }

    /** Gets out of the way of anything that isn't an app being signed in: a call, an emergency screen, Android asking something. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && ownersOwn(event.packageName)) lift()
    }

    /** Whether `app` in front means the owner is busy with something else. */
    private fun ownersOwn(app: CharSequence?) = app != null && app.toString() !in opened + packageName + SYSTEM_UI

    private fun lift() {
        cover?.lift()
        Grants.hideErrorWindows(this, false)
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

    /** Whether the owner went off and is now back in setup, not in the app being signed in. */
    private var returned = false

    /** Whether the app being signed in has been in front yet. */
    private var seen = false

    fun stop() {
        stopped = true
        mainExecutor.execute { cover?.lift() }
    }

    /** Brings setup back to the front, under the cover: it goes only once it hides nothing else. Blocking. */
    fun comeBack() {
        waitForOwner()
        startActivity(packageManager.getLaunchIntentForPackage(packageName))
        val deadline = SystemClock.elapsedRealtime() + BACK_MS
        while (rootInActiveWindow?.packageName != packageName && SystemClock.elapsedRealtime() < deadline) Thread.sleep(POLL_MS)
    }

    /** Runs `script`. Blocking. False if a step didn't work in time. */
    fun signIn(script: SignInScript, stepTimeoutMs: Long = STEP_TIMEOUT_MS, returns: Int = RETURNS): Boolean {
        if (stopped || left) return false
        seen = false
        // Reason: they may be dialing an emergency number, and the app would open over it
        while (!stopped && (elsewhere() || ownersOwn(rootInActiveWindow?.packageName))) Thread.sleep(POLL_MS)
        mainExecutor.execute {
            opened += script.packageName
            coverUp()
        }
        startActivity(script.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val stuck = script.steps.withIndex().firstOrNull { (index, step) ->
            val again = script.steps.getOrNull(index - 1)?.takeIf { it is Step.Tap && it.again }
            !waitFor(script.packageName, step, stepTimeoutMs, again)
        }
        if (stuck == null) return true
        if (returned && returns > 0) {
            // Reason: opened again, the apps show their login page from the start
            returned = false
            liftedAt = null
            return signIn(script, stepTimeoutMs, returns - 1)
        }
        // Reason: the step's number, not the step: it holds the password
        Log.w(TAG, "${script.packageName}: step ${stuck.index + 1} didn't work")
        return false
    }

    private fun waitFor(packageName: String, step: Step, timeoutMs: Long, again: Step?): Boolean {
        // Reason: the clock, not a number of tries: reading a frozen app's screen takes seconds
        var deadline = SystemClock.elapsedRealtime() + timeoutMs
        var tapAt = SystemClock.elapsedRealtime() + TAP_AGAIN_MS
        while (SystemClock.elapsedRealtime() < deadline && !stopped) {
            if (elsewhere()) {
                waitForOwner()
                val back = SystemClock.elapsedRealtime()
                deadline = back + timeoutMs
                liftedAt = liftedAt?.let { back }
            }
            val front = rootInActiveWindow
            seen = seen || front?.packageName == packageName
            // Reason: a slow phone still names the app after the owner left it, which puts the cover back and forgets they're away
            if (seen && liftedAt == null && front != null && front.packageName != packageName && front.packageName != SYSTEM_UI) {
                liftedAt = SystemClock.elapsedRealtime()
                mainExecutor.execute(::lift)
            }
            returned = liftedAt != null && front?.packageName == this.packageName
            if (returned) return false
            val screen = front?.takeIf { it.packageName == packageName }
            liftedAt?.let { since ->
                val away = SystemClock.elapsedRealtime() - since
                left = screen == null && away > AWAY_MS
                if (left) return false
                if (screen != null && away > LIFT_MS) mainExecutor.execute { coverUp() }
                // Reason: the app gets its full time again once the owner is back from a call
                deadline = SystemClock.elapsedRealtime() + timeoutMs
            }
            if (screen != null && screen.all().perform(step)) return true
            if (again != null && screen != null && SystemClock.elapsedRealtime() > tapAt) {
                screen.all().perform(again)
                tapAt = SystemClock.elapsedRealtime() + TAP_AGAIN_MS
            }
            Thread.sleep(POLL_MS)
        }
        return false
    }

    /** Whether the phone is asleep, locked or in a call: no app can be signed in then. */
    private fun elsewhere() = !getSystemService(PowerManager::class.java).isInteractive ||
        getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
        getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL

    private fun waitForOwner() {
        while (elsewhere() && !stopped) Thread.sleep(POLL_MS)
    }

    private fun coverUp() {
        if (stopped) return
        liftedAt = null
        // Reason: only from here on, or it would also close the owner's own apps while setup waits for them
        Grants.hideErrorWindows(this, true)
        val cover = cover ?: return
        cover.show()
        // Reason: the keyboard would show above the cover
        softKeyboardController.showMode = SHOW_MODE_HIDDEN
    }

    companion object {
        @Volatile
        var connected: SignInService? = null
            private set
    }
}
