package run.otium.setup

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import android.widget.TextView

private const val EMERGENCY_DIALER = "com.android.phone.EmergencyDialer.DIAL"

/**
 * Hides an app while setup signs it in, with a way out: Stop, and Android's emergency dialer. Needs the owner's or the ROM's leave to draw over
 * other apps. Create it, and call `show`, `lift` and `remove`, on the main thread.
 */
class Cover(private val context: Context, stop: () -> Unit) {
    // Reason: an app's window, not an accessibility one: that kind would also hide Android's own emergency screens
    private val windows = context.applicationContext.getSystemService(WindowManager::class.java)

    val view: View = LayoutInflater.from(ContextThemeWrapper(context.applicationContext, android.R.style.Theme_Material_Light_NoActionBar)).inflate(R.layout.cover, null)

    init {
        view.visibility = View.GONE
        view.findViewById<Button>(R.id.cover_stop).setOnClickListener { stop() }
        view.findViewById<Button>(R.id.cover_emergency).setOnClickListener {
            lift()
            context.startActivity(Intent(EMERGENCY_DIALER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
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

    fun show(app: String) {
        view.findViewById<TextView>(R.id.cover_title).text = context.getString(R.string.cover_title, app)
        view.visibility = View.VISIBLE
    }

    fun lift() {
        view.visibility = View.GONE
    }

    fun remove() = windows.removeView(view)
}
