package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings

/** The home's vault of passwords, and Bitwarden, the app for it. */
object Vault {
    /** Bitwarden's managed-config key for its server. */
    private const val SERVER = "baseEnvironmentUrl"

    private val PACKAGE = LoginApp.BITWARDEN.packageName

    // Reason: hidden in the SDK. The first is for passwords in apps and websites, the others for passkeys, the primary being where new ones go
    private val SERVICES = mapOf(
        "autofill_service" to "$PACKAGE/$PACKAGE.Autofill.AutofillService",
        "credential_service" to "$PACKAGE/$PACKAGE.Autofill.CredentialProviderService",
        "credential_service_primary" to "$PACKAGE/$PACKAGE.Autofill.CredentialProviderService",
    )

    /** Points Bitwarden at the home's vault, if there is one: else it signs in at bitwarden.com. Device owner only. */
    fun preset(context: Context) {
        val login = Logins.load(context).firstOrNull { it.app == LoginApp.BITWARDEN } ?: return
        context.getSystemService(DevicePolicyManager::class.java)
            .setApplicationRestrictions(ComponentName(context, AdminReceiver::class.java), PACKAGE, Bundle().apply { putString(SERVER, login.url) })
    }

    /** Has Android fill in and save passwords and passkeys with Bitwarden. Only right after its sign-in, or it would overrule an owner who picked another app. Needs WRITE_SECURE_SETTINGS. */
    fun makeDefault(context: Context) = SERVICES.forEach { (setting, service) -> Settings.Secure.putString(context.contentResolver, setting, service) }
}
