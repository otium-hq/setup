package run.otium.setup

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Setup signs the real apps in to real servers. Needs both apps installed, and test-apps.sh running on the laptop. */
@RunWith(AndroidJUnit4::class)
class SignInTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    // Reason: a test's UiAutomation switches every accessibility service off unless it asks not to
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    @Before
    fun signedOut() {
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        LoginApp.entries.forEach { shell("pm clear ${it.packageName}") }
        Grants.grant(context, LoginApp.entries.map { it.packageName })
    }

    @Test
    fun elementXSignsIn() = assertSignsIn(Login(LoginApp.ELEMENT, "http://10.0.2.2:8018", "ada", "ada-pass"))

    @Test
    fun paperlessSignsIn() = assertSignsIn(Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, PAPERLESS_TOKEN))

    @Test
    fun aRefusedPasswordIsNotASignIn() {
        // act
        val signedIn = SignIn.run(context, listOfNotNull(signInScript(context, Login(LoginApp.ELEMENT, "http://10.0.2.2:8018", "ada", "wrong"))))
        // assert
        assertThat(signedIn).isEmpty()
    }

    /** A login inside a WebView: platform's test plug-in, ../platform/e2e/plugin. */
    @Test
    fun aWebPageSignsIn() {
        shell("pm clear $PLUGIN")
        val open = requireNotNull(context.packageManager.getLaunchIntentForPackage(PLUGIN))
        assertSignsIn(SignInScript(PLUGIN, open, listOf(Step.Type(0, 2, "ada"), Step.Type(1, 2, "web-pass"), Step.Tap("Sign in"), Step.See("Welcome"))))
    }

    @Test
    fun theButtonSignsInAndComesBack() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "button-${System.nanoTime()}", listOf(Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, PAPERLESS_TOKEN)))
        ActivityScenario.launch(MainActivity::class.java).use {
            // act
            compose.onNodeWithText("Sign me in").performScrollTo().performClick()
            // assert
            compose.waitUntil(60_000) { SignIn.results.isNotEmpty() && !SignIn.running }
            compose.onNodeWithText("Paperless: signed in").performScrollTo().assertIsDisplayed()
        }
    }

    private fun assertSignsIn(login: Login) = assertSignsIn(requireNotNull(signInScript(context, login)))

    private fun assertSignsIn(script: SignInScript) {
        // act
        val signedIn = SignIn.run(context, listOf(script))
        // assert
        assertThat(signedIn).containsExactly(script.packageName)
        assertThat(shell("settings get secure enabled_accessibility_services")).doesNotContain("SignInService")
    }

    private companion object {
        const val PAPERLESS_TOKEN = "0123456789abcdef0123456789abcdef01234567"
        const val PLUGIN = "run.otium.e2e.plugin"
    }
}
