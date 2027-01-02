package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.hardware.biometrics.BiometricManager
import android.provider.Settings
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager

private const val VAULT = "https://vault.example.org"

@RunWith(RobolectricTestRunner::class)
class VaultTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val login = Login(LoginApp.BITWARDEN, VAULT, "ada@example.org", "p")

    /** Its login page would send the password to bitwarden.com. */
    @Test
    fun `Bitwarden signs in at the home's vault`() {
        // arrange
        val admin = ComponentName(context, AdminReceiver::class.java)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        shadowOf(dpm).setDeviceOwner(admin)
        Logins.save(context, "code", listOf(login))
        // act
        Vault.preset(context)
        // assert
        assertThat(dpm.getApplicationRestrictions(admin, LoginApp.BITWARDEN.packageName).getString("baseEnvironmentUrl")).isEqualTo(VAULT)
    }

    /** Bitwarden would ask in front of Immich or DAVx5 whether to save its password, and setup would wait for the owner to answer, until it gives up. */
    @Test
    fun `nobody offers to save the passwords setup types, also if setup dies before it's done`() {
        // arrange
        val asking = listOf("autofill_service", "credential_service", "credential_service_primary")
        asking.forEach { Settings.Secure.putString(context.contentResolver, it, "theirs/.$it") }
        // act
        Grants.hideQuestions(context, true)
        val meanwhile = asking.map { Settings.Secure.getString(context.contentResolver, it) }
        Grants.tidyUp(context)
        // assert
        assertThat(meanwhile).containsOnly("")
        assertThat(asking.map { Settings.Secure.getString(context.contentResolver, it) }).isEqualTo(asking.map { "theirs/.$it" })
    }

    @Test
    fun `Bitwarden keeps the job it gets while setup signs in to the other apps`() {
        // arrange
        Settings.Secure.putString(context.contentResolver, "autofill_service", "theirs/.Autofill")
        Grants.hideQuestions(context, true)
        // act
        Vault.finish(context) { _, _ -> false }
        Grants.hideQuestions(context, false)
        // assert
        assertThat(Settings.Secure.getString(context.contentResolver, "autofill_service")).startsWith(LoginApp.BITWARDEN.packageName)
    }

    /** It goes by the phone's language, even while setup has it in English. */
    @Test
    @Config(qualifiers = "es")
    fun `Bitwarden is signed in with its words in the owner's language`() {
        // arrange
        install()
        // act
        val script = signInScript(context, login)
        // assert
        assertThat(script?.steps).contains(Step.Tap("Iniciar sesión"), Step.See("Mi caja fuerte"))
    }

    /** An update may stop taking the address from setup. Its password page would then belong to bitwarden.com. */
    @Test
    fun `the password is typed only once Bitwarden names the home's vault`() {
        // arrange
        install()
        // act
        val steps = checkNotNull(signInScript(context, login)).steps
        // assert
        assertThat(steps[steps.indexOf(Step.Type(0, 1, login.secret)) - 1]).isEqualTo(Step.See("Logging in as ada@example.org on vault.example.org"))
    }

    /** Its first page names bitwarden.com otherwise, and would ask it about the owner's email address. */
    @Test
    @Config(qualifiers = "es")
    fun `the email address leaves the first page only for a server of one's own`() {
        // arrange
        install()
        // act
        val steps = checkNotNull(signInScript(context, login)).steps
        // assert
        assertThat(steps[steps.indexOf(Step.Tap("Continuar")) - 1]).isEqualTo(Step.See("Autoalojado"))
    }

    @Test
    fun `Bitwarden fills in passwords and passkeys`() {
        // act
        finish(touched = false)
        // assert
        val set = listOf("autofill_service", "credential_service", "credential_service_primary").map { Settings.Secure.getString(context.contentResolver, it) }
        assertThat(set).allMatch { it.startsWith("com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.") }
    }

    @Test
    fun `without a finger nobody is asked for a touch`() {
        // arrange
        finger(enrolled = false)
        // act
        val asked = finish(touched = true)
        // assert
        assertThat(asked).isEmpty()
        assertThat(Vault.touchDue(context)).isFalse()
    }

    /** Android's prompt shows Bitwarden's own words, and setup finds its switch by them. */
    @Test
    @Config(qualifiers = "es")
    fun `the touch is asked for in the owner's language`() {
        // arrange
        finger(enrolled = true)
        // act
        val asked = finish(touched = true)
        // assert
        assertThat(asked.single().steps.last()).isEqualTo(Step.Tap("Desbloquear con Biometría"))
        assertThat(Vault.touchDue(context)).isFalse()
    }

    /** Also for a finger the owner adds later: until then the vault opens only with the long password. */
    @Test
    fun `a missed touch leaves Bitwarden signed in, and the Ready page says how to turn it on`() {
        // arrange
        finger(enrolled = true)
        // act
        finish(touched = false)
        // assert
        assertThat(Logins.signedIn(context)).contains(LoginApp.BITWARDEN)
        assertThat(Vault.touchDue(context)).isTrue()
    }

    private fun finger(enrolled: Boolean) = Shadow.extract<ShadowBiometricManager>(context.getSystemService(BiometricManager::class.java)).setCanAuthenticate(enrolled)

    private fun install() {
        val bitwarden = ComponentName(LoginApp.BITWARDEN.packageName, "Main")
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(bitwarden)
            addIntentFilterForActivity(bitwarden, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
    }

    /** What setup does once Bitwarden is signed in. Returns what it had the owner touch for. */
    private fun finish(touched: Boolean): List<SignInScript> {
        install()
        Logins.save(context, "code", listOf(login))
        Logins.addSignedIn(context, setOf(LoginApp.BITWARDEN))
        val asked = mutableListOf<SignInScript>()
        Vault.finish(context) { script, _ ->
            asked += script
            touched
        }
        return asked
    }
}
