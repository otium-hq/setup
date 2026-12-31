package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val HOME = "http://10.0.2.2:8018"
private const val API = "$HOME/_matrix/client/v3"

/** Setup hands Mercury's app the way into a real Matrix server. Needs setup as device owner, Mercury installed, and test-apps.sh running on the laptop. */
@RunWith(AndroidJUnit4::class)
class MercuryAppTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)

    private fun handedOver(key: String): String? = dpm.getApplicationRestrictions(admin, MercuryApp.PACKAGE).getString(key)

    /** Signs in the way Mercury's app does, up to its device's keys. */
    private fun appSignsIn() {
        val login = """{"type": "m.login.password", "identifier": {"type": "m.id.user", "user": "ada"}, "password": "${handedOver("matrix_password")}", "initial_device_display_name": "Mercury"}"""
        val made = JSONObject(Phone.ask("$API/login", login).body)
        val (user, device) = made.getString("user_id") to made.getString("device_id")
        val keys = """{"device_keys": {"user_id": "$user", "device_id": "$device", "algorithms": [], "keys": {"ed25519:$device": "k"}, "signatures": {"$user": {"ed25519:$device": "s"}}}}"""
        assertThat(Phone.ask("$API/keys/upload", keys, made.getString("access_token")).status).isEqualTo(200)
    }

    @Before
    fun aPhoneThatIsInElement() {
        dpm.setApplicationRestrictions(admin, MercuryApp.PACKAGE, null)
        context.getSharedPreferences("mercury", Context.MODE_PRIVATE).edit().clear().commit()
        Logins.save(context, "mercury-${System.nanoTime()}", listOf(Login(LoginApp.ELEMENT, HOME, "ada", "ada-pass")))
        assertThat(MercuryApp.signIn(context)).isNull()
        assertThat(handedOver("matrix_password")).isNull()
        Logins.addSignedIn(context, setOf(LoginApp.ELEMENT))
    }

    @Test
    fun mercuryGetsTheHomePasswordUntilItIsIn() {
        // arrange
        assertThat(MercuryApp.signIn(context)).isTrue()
        assertThat(handedOver("matrix_url")).isEqualTo(HOME)
        assertThat(handedOver("matrix_user")).startsWith("@ada:")
        assertThat(MercuryApp.takeBack(context)).isFalse()
        // act
        appSignsIn()
        // assert
        assertThat(MercuryApp.takeBack(context)).isTrue()
        assertThat(handedOver("matrix_password")).isNull()
        assertThat(handedOver("matrix_user")).startsWith("@ada:")
        assertThat(MercuryApp.signIn(context)).isTrue()
        assertThat(handedOver("matrix_password")).isNull()
    }

    /** A phone set up before Mercury signed in by himself, and only setup is updated so far. */
    @Test
    fun anOlderMercuryKeepsItsSignInAndANewerOneGetsThePassword() {
        // arrange
        MercuryApp.signIn(context)
        val token = handedOver("matrix_token")
        dpm.setApplicationRestrictions(admin, MercuryApp.PACKAGE, dpm.getApplicationRestrictions(admin, MercuryApp.PACKAGE).apply { remove("matrix_password") })
        context.getSharedPreferences("mercury", Context.MODE_PRIVATE).edit().remove("before").commit()
        // act
        assertThat(MercuryApp.signIn(context)).isTrue()
        // assert
        assertThat(handedOver("matrix_token")).isEqualTo(token)
        assertThat(Phone.ask("$API/account/whoami", token = token).status).isEqualTo(200)
        assertThat(handedOver("matrix_password")).isEqualTo("ada-pass")
    }

    /** A new code signs everything on this phone out, Mercury's app too. */
    @Test
    fun mercuryGetsThePasswordAgainOnceSetupWasSignedOut() {
        // arrange
        MercuryApp.signIn(context)
        appSignsIn()
        MercuryApp.takeBack(context)
        // act
        Phone.ask("$API/logout", "{}", handedOver("matrix_token"))
        assertThat(MercuryApp.signIn(context)).isTrue()
        // assert
        assertThat(handedOver("matrix_password")).isEqualTo("ada-pass")
        assertThat(MercuryApp.takeBack(context)).isFalse()
    }
}
