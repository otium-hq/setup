package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle

/** Push: ntfy is the phone's only UnifiedPush distributor, pointed at the home's ntfy server. Device owner only. */
object Push {
    const val NTFY = "io.heckel.ntfy"

    /** ntfy's managed-config key (OTIUM's ntfy build, patch sent upstream). */
    private const val DEFAULT_BASE_URL = "default_base_url"

    /** The home's ntfy server, one per owner domain. */
    fun serverUrl(domain: String): String = "https://ntfy.$domain"

    /** Presets ntfy's default server through its managed configuration. */
    fun configure(context: Context, serverUrl: String) {
        val config = Bundle().apply { putString(DEFAULT_BASE_URL, serverUrl) }
        dpm(context).setApplicationRestrictions(admin(context), NTFY, config)
    }

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)
}
