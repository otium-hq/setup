package run.otium.setup

import android.content.Context
import android.provider.Settings

/** Switches on an accessibility service. Needs WRITE_SECURE_SETTINGS, granted by `pm grant` at provisioning. */
object Accessibility {
    /** OpenClaw's UI-control service (thirdParty build): lets the owner's agent observe and act on apps. */
    const val OPENCLAW = "ai.openclaw.app/ai.openclaw.app.accessibility.OpenClawAccessibilityService"

    fun enable(context: Context, service: String) {
        val resolver = context.contentResolver
        val enabled = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.filter { it.isNotEmpty() }.orEmpty()
        // Reason: the setting is one ':'-joined list for all services; replacing it would switch the others off
        if (service !in enabled) Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (enabled + service).joinToString(":"))
        Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }
}
