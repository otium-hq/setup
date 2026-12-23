package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.PowerManager

/** Push: ntfy is the phone's only UnifiedPush distributor, pointed at the home's ntfy server. Device owner only. */
object Push {
    const val NTFY = "io.heckel.ntfy"

    // ntfy's managed-config keys, added by the patches in OTIUM's ntfy build
    private const val DEFAULT_BASE_URL = "default_base_url"
    private const val DEFAULT_USERNAME = "default_username"
    private const val DEFAULT_PASSWORD = "default_password"

    /** Whether ntfy is installed but not exempt from battery saving, which can stop pushes. OTIUM's ROM exempts it. */
    fun atRisk(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(NTFY) != null &&
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(NTFY)

    /** Presets ntfy's default server, and the login it uses there, through its managed configuration. */
    fun configure(context: Context, signIn: NtfySignIn) {
        val config = Bundle().apply {
            putString(DEFAULT_BASE_URL, signIn.url)
            putString(DEFAULT_USERNAME, signIn.user)
            putString(DEFAULT_PASSWORD, signIn.password)
        }
        dpm(context).setApplicationRestrictions(admin(context), NTFY, config)
    }

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)
}
