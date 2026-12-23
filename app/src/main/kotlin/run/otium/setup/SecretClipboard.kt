package run.otium.setup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.os.SystemClock

// Reason: ClipDescription.EXTRA_IS_SENSITIVE is API 33; the key is the same string, and older versions ignore it
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
private const val CLEAR_MS = 2 * 60 * 1000L

/** Puts something on the clipboard for the owner to paste, hidden in previews, and clears it a few minutes after the last copy. */
object SecretClipboard {
    fun copy(context: Context, label: String, text: String) {
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        val clear = PendingIntent.getBroadcast(context, 0, Intent(context, ClipboardClearer::class.java), PendingIntent.FLAG_IMMUTABLE)
        // Reason: an alarm, not a Handler: Android freezes setup soon after the owner switches to the app they paste into.
        // The next copy replaces it, so it never wipes a newer one early
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + CLEAR_MS, clear)
    }
}

/** Clears the clipboard when the alarm from the last copy goes off. */
class ClipboardClearer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
    }
}
