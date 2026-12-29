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
import org.json.JSONObject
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
    fun elementXSignsIn() = tapSignMeIn(ELEMENT, "Element X: signed in")

    @Test
    fun paperlessSignsIn() = assertSignsIn(Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, PAPERLESS_TOKEN))

    /** Signed in means the home's calendar and contacts really are on the phone. */
    @Test
    fun davx5BringsTheCalendarAndTheContacts() {
        // act
        assertSignsIn(Login(LoginApp.DAVX5, "http://10.0.2.2:8032", "ada", "dav-pass"))
        // assert
        assertThat(arrives("content://com.android.calendar/events --projection title", "Dentist")).isTrue()
        assertThat(arrives("content://com.android.contacts/contacts --projection display_name", "Bob Baker")).isTrue()
    }

    private fun arrives(query: String, text: String): Boolean = (1..30).any {
        shell("content query --uri $query").contains(text).also { there -> if (!there) Thread.sleep(1_000) }
    }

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
    fun theButtonSignsInAndComesBack() = tapSignMeIn(Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, PAPERLESS_TOKEN), "Paperless: signed in")

    @Test
    fun elementXThatIsSignedInIsLeftAlone() {
        // arrange
        tapSignMeIn(ELEMENT, "Element X: signed in")
        val mark = markElement()
        // act
        // Reason: signed in or not, depending on push: without it Element X covers its chats with an error
        tapSignMeIn(ELEMENT, "Element X: ")
        // assert
        assertThat(shell("ls $mark")).contains(mark)
    }

    /** Element X's login form sometimes hangs once the home has let it in. The rest of the steps are then still to do. */
    @Test
    fun elementXThatGotStuckHalfwayIsFinished() {
        // arrange
        val whole = requireNotNull(signInScript(context, ELEMENT))
        SignIn.run(context, listOf(whole.copy(steps = whole.steps.takeWhile { it != Step.Tap("Not now") } + Step.See("Not now"))))
        val mark = markElement()
        // act
        tapSignMeIn(ELEMENT, "Element X: signed in")
        // assert
        assertThat(shell("ls $mark")).contains(mark)
    }

    @Test
    fun elementXThatANewCodeSignedOutSignsInAgain() {
        // arrange
        tapSignMeIn(ELEMENT, "Element X: signed in")
        val mark = markElement()
        signOutEverywhere()
        // act
        tapSignMeIn(ELEMENT, "Element X: signed in")
        // assert
        assertThat(shell("ls $mark")).doesNotContain(mark)
    }

    @Test
    fun elementXIsNotEmptiedWhileTheHomeIsAway() {
        // arrange
        tapSignMeIn(ELEMENT, "Element X: signed in")
        val mark = markElement()
        signOutEverywhere()
        // act
        tapSignMeIn(ELEMENT.copy(url = "http://10.0.2.2:1"), "Your home doesn't answer")
        // assert
        assertThat(shell("ls $mark")).contains(mark)
    }

    /** Like a long call: setup must not push itself in front of it. */
    @Test
    fun anOwnerWhoLeftIsLeftAloneAndTheSignInStartsAgainWithSetup() {
        // arrange
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("cmd appops set run.otium.setup SYSTEM_ALERT_WINDOW allow")
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "left-${System.nanoTime()}", listOf(Login(LoginApp.PAPERLESS, "http://10.0.2.2:1", null, "t")))
        instrumentation.runOnMainSync { SignIn.start(context, SignIn.possible(context, Logins.load(context))) }
        waitUntil(20_000) { SignInService.connected?.cover?.view?.isShown == true }
        // act
        shell("input keyevent KEYCODE_HOME")
        waitUntil(100_000) { !SignIn.running }
        Thread.sleep(2_000)
        // assert
        assertThat(shell("dumpsys activity activities").lines().first { "topResumedActivity" in it }).doesNotContain("run.otium.setup")
        assertThat(SignIn.results).doesNotContainKey(LoginApp.PAPERLESS)
        // act
        shell("am start -n run.otium.setup/.MainActivity")
        // assert
        waitUntil(20_000) { SignInService.connected != null }
        SignInService.connected?.stop()
        waitUntil(20_000) { !SignIn.running }
    }

    private fun waitUntil(ms: Long, met: () -> Boolean) {
        val deadline = System.currentTimeMillis() + ms
        while (!met()) {
            check(System.currentTimeMillis() < deadline) { "didn't happen in $ms ms" }
            Thread.sleep(200)
        }
    }

    /** What a new code does to the owner's devices. */
    private fun signOutEverywhere() {
        val login = """{"type": "m.login.password", "identifier": {"type": "m.id.user", "user": "ada"}, "password": "ada-pass"}"""
        val token = JSONObject(Phone.ask("${ELEMENT.url}/_matrix/client/v3/login", login).body).getString("access_token")
        assertThat(Phone.ask("${ELEMENT.url}/_matrix/client/v3/logout/all", "{}", token).status).isEqualTo(200)
    }

    /** Leaves a file in Element X's data, which is gone once the app is emptied. */
    private fun markElement(): String {
        val dir = "/sdcard/Android/data/${LoginApp.ELEMENT.packageName}/files"
        shell("mkdir -p $dir")
        shell("touch $dir/mark")
        return "$dir/mark"
    }

    /** Taps "Sign me in" and waits until setup is back and says `outcome`. */
    private fun tapSignMeIn(login: Login, outcome: String) {
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "tap-${System.nanoTime()}", listOf(login))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Sign me in").performScrollTo().performClick()
            compose.waitUntil(150_000) { !SignIn.running && login.app in SignIn.results }
            compose.onNodeWithText(outcome, substring = true).performScrollTo().assertIsDisplayed()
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
        val ELEMENT = Login(LoginApp.ELEMENT, "http://10.0.2.2:8018", "ada", "ada-pass")
        const val PAPERLESS_TOKEN = "0123456789abcdef0123456789abcdef01234567"
        const val PLUGIN = "run.otium.e2e.plugin"
    }
}
