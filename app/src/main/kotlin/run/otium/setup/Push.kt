package run.otium.setup

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/** How long ntfy stays on screen before setup comes back. */
const val NTFY_OPEN_MS = 3_000L

/** Push: ntfy is the phone's only UnifiedPush distributor, pointed at the home's ntfy server. Device owner only. */
object Push {
    const val NTFY = "run.otium.ntfy"

    // ntfy's managed-config keys, added by the patches in OTIUM's ntfy build
    private const val DEFAULT_BASE_URL = "default_base_url"
    private const val DEFAULT_USERNAME = "default_username"
    private const val DEFAULT_PASSWORD = "default_password"

    /** Whether ntfy is installed but not exempt from battery saving: Android then won't let it start listening. OTIUM's ROM exempts it. */
    fun atRisk(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(NTFY) != null &&
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(NTFY)

    /** Android's own question whether ntfy may always run. Only the owner can say yes. */
    // Reason: lint warns for the Play Store, and setup isn't on it
    @SuppressLint("BatteryLife")
    fun askToRun() = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$NTFY"))

    /** Opens ntfy for a moment, then setup again: ntfy starts listening, and only a launched app gets UnifiedPush registrations. */
    fun wake(context: Context) {
        val ntfy = context.packageManager.getLaunchIntentForPackage(NTFY) ?: return
        val main = Handler(Looper.getMainLooper())
        main.post { context.startActivity(ntfy) }
        main.postDelayed({ context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)) }, NTFY_OPEN_MS)
    }

    /** Signs ntfy in, then opens it for a moment, behind the cover if setup is `guided`. False if ntfy isn't installed. */
    fun setUp(context: Context, signIn: NtfySignIn, guided: Boolean): Boolean {
        context.packageManager.getLaunchIntentForPackage(NTFY) ?: return false
        configure(context, signIn)
        if (guided) {
            // Reason: ntfy opened in plain sight beats a phone without notifications
            if (!SignIn.open(context, NTFY, NTFY_OPEN_MS)) wake(context)
        } else {
            wake(context)
            Joining.outcomes += Note(R.string.push_uses, signIn.url)
        }
        return true
    }

    /** Presets ntfy's default server, and the login it uses there, through its managed configuration. */
    fun configure(context: Context, signIn: NtfySignIn) {
        val config = Bundle().apply {
            putString(DEFAULT_BASE_URL, signIn.url)
            putString(DEFAULT_USERNAME, signIn.user)
            putString(DEFAULT_PASSWORD, signIn.password)
        }
        dpm(context).setApplicationRestrictions(admin(context), NTFY, config)
    }

    /** Whether the home gave this phone a login for notifications. */
    fun configured(context: Context): Boolean = dpm(context).getApplicationRestrictions(admin(context), NTFY).containsKey(DEFAULT_BASE_URL)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)
}
