package run.otium.setup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

private const val SETTLE_MS = 1_000L

/** Switches on an accessibility service. Needs WRITE_SECURE_SETTINGS, granted by `pm grant` at provisioning. */
object Accessibility {
    const val OPENCLAW_PACKAGE = "ai.openclaw.app"

    /** OpenClaw's UI-control service (thirdParty build): lets the owner's agent observe and act on apps. */
    const val OPENCLAW = "$OPENCLAW_PACKAGE/ai.openclaw.app.accessibility.OpenClawAccessibilityService"

    /** Lets OpenClaw control the screen, once it's installed: Android drops services that aren't. Returns what to tell the owner, a string resource. */
    fun enableOpenClaw(context: Context): Int = when {
        context.packageManager.getLaunchIntentForPackage(OPENCLAW_PACKAGE) == null -> R.string.openclaw_missing

        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED ->
            R.string.openclaw_no_permission

        else -> {
            enable(context, OPENCLAW)
            R.string.openclaw_ready
        }
    }

    /** OpenClaw pairs only from its own UI: puts the code on the clipboard and opens OpenClaw. False if it isn't installed. */
    fun handOffPairing(context: Context, setupCode: String): Boolean {
        val openClaw = context.packageManager.getLaunchIntentForPackage(OPENCLAW_PACKAGE) ?: return false
        SecretClipboard.copy(context, "OpenClaw setup code", setupCode)
        // Reason: after setup comes back from ntfy, or it would cover OpenClaw
        Handler(Looper.getMainLooper()).postDelayed({ context.startActivity(openClaw) }, NTFY_OPEN_MS)
        return true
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
