package run.otium.setup

import android.app.UiAutomation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** From test-apps.sh. */
const val PAPERLESS_TOKEN = "0123456789abcdef0123456789abcdef01234567"

/** Needs setup as device owner and `./test-apps.sh` on the laptop (see readme). */
@RunWith(AndroidJUnit4::class)
class PaperlessTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun signedOut() {
        // Reason: setup comes to the front at the end, and would go on with a sign-up an earlier test left unfinished
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        val app = LoginApp.PAPERLESS.packageName
        // Reason: without the flag, Android switches setup's sign-in service off
        InstrumentationRegistry.getInstrumentation().getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand("pm clear $app").close()
        Thread.sleep(2_000)
        Grants.grant(context, listOf(app))
    }

    /** Paperless asks the server only once whether it's there, then waits for another tap. */
    @Test
    fun aServerThatMissesTheFirstCallIsAskedAgain() {
        // arrange
        val door = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread { letInAllButTheFirst(door) }
        val login = Login(LoginApp.PAPERLESS, "http://127.0.0.1:${door.localPort}", null, PAPERLESS_TOKEN)
        // act
        val signedIn = SignIn.run(context, listOfNotNull(signInScript(context, login)))
        door.close()
        // assert
        assertThat(signedIn).containsExactly(LoginApp.PAPERLESS.packageName)
    }

    /** Setup died before it saw the sign-in go through, or a new code made the old one useless: Paperless shows no form then. */
    @Test
    fun aPaperlessThatIsSignedInAlreadySignsInAgain() {
        // arrange
        val login = Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, PAPERLESS_TOKEN)
        val scripts = mapOf(LoginApp.PAPERLESS to requireNotNull(signInScript(context, login)))
        Logins.save(context, "paper-${System.nanoTime()}", listOf(login))
        SignIn.run(context, scripts)
        assertThat(Logins.signedIn(context)).containsExactly(LoginApp.PAPERLESS)
        Logins.save(context, "paper-${System.nanoTime()}", listOf(login))
        // act
        SignIn.run(context, scripts)
        // assert
        assertThat(Logins.signedIn(context)).containsExactly(LoginApp.PAPERLESS)
    }

    private fun letInAllButTheFirst(door: ServerSocket) = try {
        door.accept().close()
        while (true) {
            val phone = door.accept()
            val home = Socket("10.0.2.2", 8010)
            pipe(phone, home)
            pipe(home, phone)
        }
    } catch (_: IOException) {
        // the test is over
    }

    private fun pipe(from: Socket, to: Socket) = thread {
        try {
            from.getInputStream().copyTo(to.getOutputStream())
        } catch (_: IOException) {
            // hung up
        }
        to.close()
    }
}
