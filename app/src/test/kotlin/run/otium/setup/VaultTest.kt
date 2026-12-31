package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.provider.Settings
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val VAULT = "https://vault.example.org"

@RunWith(RobolectricTestRunner::class)
class VaultTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** Its login page would send the password to bitwarden.com. */
    @Test
    fun `Bitwarden signs in at the home's vault`() {
        // arrange
        val admin = ComponentName(context, AdminReceiver::class.java)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        shadowOf(dpm).setDeviceOwner(admin)
        Logins.save(context, "code", listOf(Login(LoginApp.BITWARDEN, VAULT, "ada@example.org", "p")))
        // act
        Vault.preset(context)
        // assert
        assertThat(dpm.getApplicationRestrictions(admin, LoginApp.BITWARDEN.packageName).getString("baseEnvironmentUrl")).isEqualTo(VAULT)
    }

    @Test
    fun `Bitwarden fills in passwords and passkeys`() {
        // act
        Vault.makeDefault(context)
        // assert
        val set = listOf("autofill_service", "credential_service", "credential_service_primary").map { Settings.Secure.getString(context.contentResolver, it) }
        assertThat(set).allMatch { it.startsWith("com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.") }
    }
}
