package run.otium.setup

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Android's emergency dialer, which also opens over the lock screen. */
fun emergencyCall(): Intent = Intent("com.android.phone.EmergencyDialer.DIAL").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** What Compose needs from a screen, for a window that has none. */
private class Alive : SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }
}

/**
 * Hides an app while setup signs it in, behind the [ProgressPage] the owner is looking at anyway, with a way out: Stop, and Android's emergency dialer.
 * Needs the owner's or the ROM's leave to draw over other apps. Create it, and call `show`, `lift` and `remove`, on the main thread.
 */
class Cover(private val context: Context, stop: () -> Unit) {
    // Reason: an app's window, not an accessibility one: that kind would also hide Android's own emergency screens
    private val windows = context.applicationContext.getSystemService(WindowManager::class.java)
    private val alive = Alive()

    val view: View = ComposeView(context.applicationContext).apply {
        setViewTreeLifecycleOwner(alive)
        setViewTreeSavedStateRegistryOwner(alive)
        keepScreenOn = true
        setContent {
            OtiumTheme {
                Surface(Modifier.fillMaxSize()) {
                    ProgressPage(stop) {
                        lift()
                        context.startActivity(emergencyCall())
                    }
                }
            }
        }
    }

    init {
        view.visibility = View.GONE
        // Reason: not focusable, or Android would take the cover for the front window and setup couldn't read the app
        val params = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )
        params.fitInsetsTypes = 0
        params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        windows.addView(view, params)
    }

    fun show() {
        view.visibility = View.VISIBLE
    }

    fun lift() {
        view.visibility = View.GONE
    }

    fun remove() {
        windows.removeView(view)
        alive.lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}
