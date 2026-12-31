package run.otium.setup

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioManager
import android.os.PowerManager

/** Whether the phone is asleep, locked or in a call: no app can be signed in then. */
fun Context.elsewhere() = !getSystemService(PowerManager::class.java).isInteractive ||
    getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
    getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
