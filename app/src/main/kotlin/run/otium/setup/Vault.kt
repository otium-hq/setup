package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.edit

private const val AUTOFILL = "autofill_service"

/** The home's vault of passwords, and Bitwarden, the app for it. */
object Vault {
    /** Bitwarden's managed-config key for its server. */
    private const val SERVER = "baseEnvironmentUrl"

    private val PACKAGE = LoginApp.BITWARDEN.packageName

    // Reason: hidden in the SDK. The first is for passwords in apps and websites, the others for passkeys and what apps like DAVx5 ask to have saved, the primary being where new ones go
    private val SERVICES = mapOf(
        AUTOFILL to "$PACKAGE/$PACKAGE.Autofill.AutofillService",
        "credential_service" to "$PACKAGE/$PACKAGE.Autofill.CredentialProviderService",
        "credential_service_primary" to "$PACKAGE/$PACKAGE.Autofill.CredentialProviderService",
    )

    /** Points Bitwarden at the home's vault, if there is one: else it signs in at bitwarden.com. Device owner only. */
    fun preset(context: Context) {
        val login = Logins.load(context).firstOrNull { it.app == LoginApp.BITWARDEN } ?: return
        context.getSystemService(DevicePolicyManager::class.java)
            .setApplicationRestrictions(ComponentName(context, AdminReceiver::class.java), PACKAGE, Bundle().apply { putString(SERVER, login.url) })
    }

    /**
     * Right after setup tried to sign in to Bitwarden: has Android fill in and save passwords and passkeys with it, also if the owner still has to sign in there themself.
     * If they're signed in, they touch the sensor once, and their finger opens it from then on.
     * Not at another time, or it would overrule an owner who picked another app. Needs WRITE_SECURE_SETTINGS.
     * `ask` runs a script, whose last tap has Android ask the owner, and says whether the switch of that name is on after their answer.
     */
    fun finish(context: Context, ask: (SignInScript, String) -> Boolean) {
        SERVICES.forEach { (setting, service) -> Settings.Secure.putString(context.contentResolver, setting, service) }
        if (!touchDue(context)) return
        val open = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return
        val (settings, security, touch) = touchWords(context)
        // Reason: Tap, not TurnOn, which would ask an owner who said no again. The switch is off in every new sign-in
        if (ask(SignInScript(PACKAGE, open, listOf(Step.Tap(settings), Step.Tap(security), Step.Tap(touch))), touch)) Logins.setTouch(context)
    }

    /**
     * Has no app fill in or save passwords while setup signs in, then gives the owner's ones their jobs back. Needs WRITE_SECURE_SETTINGS.
     * Their windows come to the front to suggest or save what setup types, and setup would take them for the owner being busy.
     */
    fun rest(context: Context, rest: Boolean) = SERVICES.keys.forEach { setting ->
        val resolver = context.contentResolver
        val prefs = context.getSharedPreferences(AUTOFILL, Context.MODE_PRIVATE)
        val service = Settings.Secure.getString(resolver, setting)
        if (rest) {
            if (service.isNullOrEmpty()) return@forEach
            // Reason: kept first, as setup may die any time
            prefs.edit(commit = true) { putString(setting, service) }
            Settings.Secure.putString(resolver, setting, "")
        } else {
            val resting = prefs.getString(setting, null) ?: return@forEach
            // Reason: [finish] may have given Bitwarden the job in between
            if (service.isNullOrEmpty()) Settings.Secure.putString(resolver, setting, resting)
            prefs.edit(commit = true) { remove(setting) }
        }
    }

    /** Where Bitwarden has its switch for the fingerprint, in its own words: two pages, then the switch. */
    fun touchWords(context: Context): List<String> = listOf(R.string.bitwarden_settings, R.string.bitwarden_security, R.string.bitwarden_touch).map(context::getString)

    /** Whether the owner's finger could open Bitwarden and doesn't yet, as far as setup knows. */
    fun touchDue(context: Context): Boolean = LoginApp.BITWARDEN in Logins.signedIn(context) &&
        !Logins.touch(context) &&
        context.getSystemService(BiometricManager::class.java)?.canAuthenticate(Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
}
