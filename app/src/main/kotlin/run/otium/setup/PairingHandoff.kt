package run.otium.setup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

// Reason: ClipDescription.EXTRA_IS_SENSITIVE is API 33; the key is the same string, and older versions ignore it
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

/**
 * Hands OpenClaw's setup code to the owner: OpenClaw has no pairing intent, so the code goes on the clipboard
 * (marked sensitive, so previews hide it) for "Enter setup code", and is cleared afterwards.
 */
object PairingHandoff {
    fun copy(context: Context, setupCode: String) {
        val clip = ClipData.newPlainText("OpenClaw setup code", setupCode)
        clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    fun clear(context: Context) {
        context.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
    }
}
