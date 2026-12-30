package run.otium.setup

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

private const val DAVX5 = "at.bitfire.davdroid"
private const val COPY = "/data/local/tmp/davx5-test.apk"

/** Needs setup as device owner, DAVx5 installed and `./test-apps.sh` on the laptop (see readme). */
@RunWith(AndroidJUnit4::class)
class DavTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // Reason: a test's UiAutomation switches every accessibility service off unless it asks not to
    private val automation = InstrumentationRegistry.getInstrumentation().getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    // Reason: emptying DAVx5 keeps its account; only removing the app takes it off the phone
    @Before
    fun withoutAnAccount() {
        // Reason: setup comes to the front at the end, and would go on with a sign-up an earlier test left unfinished
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        shell("cp ${shell("pm path $DAVX5").trim().removePrefix("package:")} $COPY")
        shell("pm uninstall $DAVX5")
        shell("pm install -t $COPY")
        Grants.grant(context, listOf(DAVX5))
    }

    /** Signed in means the home's calendar and contacts really are on the phone. */
    @Test
    fun theCalendarAndTheContactsArrive() {
        // act
        val signedIn = SignIn.run(context, listOf(script()))
        // assert
        assertThat(signedIn).containsExactly(DAVX5)
        assertArrived()
    }

    /** Cut off right after DAVx5 made its account, by a call or a restart: the next try goes on from there. */
    @Test
    fun aSignInCutOffHalfwayIsFinishedNextTime() {
        // arrange
        Logins.save(context, "dav-${System.nanoTime()}", listOf(LOGIN))
        val scripts = mapOf(LoginApp.DAVX5 to script())
        val first = thread { SignIn.run(context, scripts) }
        val deadline = System.currentTimeMillis() + 90_000
        while (!hasDavAccount(context) && System.currentTimeMillis() < deadline) Thread.sleep(50)
        SignInService.connected?.stop()
        first.join()
        assertThat(hasDavAccount(context)).isTrue()
        assertThat(Logins.signedIn(context)).isEmpty()
        // act
        SignIn.run(context, scripts)
        // assert
        assertThat(Logins.signedIn(context)).containsExactly(LoginApp.DAVX5)
        assertArrived()
    }

    private fun script() = requireNotNull(signInScript(context, LOGIN))

    private fun assertArrived() {
        assertThat(arrives("content://com.android.calendar/events --projection title", "Dentist")).isTrue()
        assertThat(arrives("content://com.android.contacts/contacts --projection display_name", "Bob Baker")).isTrue()
    }

    private fun arrives(query: String, text: String): Boolean = (1..30).any {
        shell("content query --uri $query").contains(text).also { there -> if (!there) Thread.sleep(1_000) }
    }

    private companion object {
        val LOGIN = Login(LoginApp.DAVX5, "http://10.0.2.2:8032", "ada", "dav-pass")
    }
}
