package run.otium.setup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

private const val SETTLE_MS = 1_000L

/** Switches on an accessibility service. Needs WRITE_SECURE_SETTINGS, granted by `pm grant` at provisioning. */
object Accessibility {
    const val OPENCLAW_PACKAGE = "ai.openclaw.app"

    /** OpenClaw's UI-control service (thirdParty build): lets the owner's agent observe and act on apps. */
    const val OPENCLAW = "$OPENCLAW_PACKAGE/ai.openclaw.app.accessibility.OpenClawAccessibilityService"

    /** Lets OpenClaw control the screen, once it's installed: Android drops services that aren't. Returns what to tell the owner. */
    fun enableOpenClaw(context: Context): String = when {
        context.packageManager.getLaunchIntentForPackage(OPENCLAW_PACKAGE) == null -> "OpenClaw can't control the screen: it isn't installed."

        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED ->
            "OpenClaw can't control the screen: setup needs the WRITE_SECURE_SETTINGS permission, granted from a computer."

        else -> {
            enable(context, OPENCLAW)
            "OpenClaw can control the screen."
        }
    }

    fun enable(context: Context, service: String) {
        val enabled = enabled(context)
        // Reason: the setting is one ':'-joined list for all services; replacing it would switch the others off
        if (service !in enabled) save(context, enabled + service)
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }

    /** Switches `service` on, even if Android gave up on it because its app died. Blocking. */
    fun restart(context: Context, service: String) {
        val enabled = enabled(context)
        if (service in enabled) {
            // Reason: Android never restarts a service whose app died, until it has seen the service leave the list
            save(context, enabled - service)
            Thread.sleep(SETTLE_MS)
        }
        enable(context, service)
    }

    private fun enabled(context: Context): List<String> = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.filter { it.isNotEmpty() }.orEmpty()

    private fun save(context: Context, services: List<String>) {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services.joinToString(":"))
    }
}
