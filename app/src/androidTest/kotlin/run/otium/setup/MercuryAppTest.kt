package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

private const val HOME = "http://10.0.2.2:8018"
private const val API = "$HOME/_matrix/client/v3"

/** Setup signs Mercury in to a real Matrix server. Needs setup as device owner, Mercury installed, and test-apps.sh running on the laptop. */
@RunWith(AndroidJUnit4::class)
class MercuryAppTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)

    private fun handedOver(key: String): String? = dpm.getApplicationRestrictions(admin, MercuryApp.PACKAGE).getString(key)

    private fun deviceOf(token: String?): String = JSONObject(Phone.ask("$API/account/whoami", token = token).body).getString("device_id")

    @Test
    fun mercurySignsInAfterElementAndAgainOnceSignedOut() {
        // arrange
        dpm.setApplicationRestrictions(admin, MercuryApp.PACKAGE, null)
        Logins.save(context, "mercury-${System.nanoTime()}", listOf(Login(LoginApp.ELEMENT, HOME, "ada", "ada-pass")))
        assertThat(MercuryApp.signIn(context)).isNull()
        assertThat(handedOver("matrix_token")).isNull()
        Logins.addSignedIn(context, setOf(LoginApp.ELEMENT))
        // act
        assertThat(MercuryApp.signIn(context)).isTrue()
        val first = handedOver("matrix_token")
        val device = deviceOf(first)
        assertThat(MercuryApp.signIn(context)).isTrue()
        val kept = handedOver("matrix_token")
        Phone.ask("$API/logout", "{}", first)
        assertThat(MercuryApp.signIn(context)).isTrue()
        val renewed = handedOver("matrix_token")
        // assert
        assertThat(kept).isEqualTo(first)
        assertThat(renewed).isNotEqualTo(first)
        assertThat(deviceOf(renewed)).isEqualTo(device)
        assertThat(handedOver("matrix_url")).isEqualTo(HOME)
        assertThat(handedOver("matrix_user")).startsWith("@ada:")
    }
}
