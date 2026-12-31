package run.otium.setup

import android.app.UiAutomation
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A first boot whose sign-in failed, and the owner taps the button. Needs test-apps.sh running on the laptop. */
@RunWith(AndroidJUnit4::class)
class SecondTryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val paperless = Login(LoginApp.PAPERLESS, "http://10.0.2.2:8010", null, "wrong")

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    @Before
    fun aFirstRunThatIsOver() {
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        shell("pm clear ${LoginApp.PAPERLESS.packageName}")
        Grants.grant(context, listOf(LoginApp.PAPERLESS.packageName))
        // Reason: no home here for Mercury to say hello from
        hideMercury(true)
        firstRunOver(true)
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true, guided = true))
    }

    @After
    fun over() {
        firstRunOver(false)
        hideMercury(false)
        SignIn.back()
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
    }

    /** The button has to end a first boot like the first run does, or "Your phone isn't finished yet" never goes away. */
    @Test
    fun theButtonFinishesThePhone() {
        // arrange
        val code = "second-${System.nanoTime()}"
        Logins.save(context, code, listOf(paperless))
        tap("Sign me in", signsIn = false)
        Logins.save(context, code, listOf(paperless.copy(secret = PAPERLESS_TOKEN)))
        // act
        tap("Empty it and try again", signsIn = true)
        shell("input keyevent KEYCODE_HOME")
        // Reason: it looks for the browser first, and the store has none for the emulator's processor
        val deadline = System.currentTimeMillis() + 60_000
        while (Joining.going && System.currentTimeMillis() < deadline) Thread.sleep(200)
        Thread.sleep(2_000)
        // assert
        assertThat(OwnerConfig.load(context)?.finished).isTrue()
        assertThat(shell("dumpsys activity services run.otium.setup")).doesNotContain("run.otium.setup/.Unfinished")
    }

    private fun tap(button: String, signsIn: Boolean) = ActivityScenario.launch(MainActivity::class.java).use {
        compose.onNodeWithText(button).performScrollTo().performClick()
        compose.waitUntil(150_000) { !SignIn.running && !Joining.running && SignIn.results[LoginApp.PAPERLESS] == signsIn }
    }

    private fun hideMercury(hidden: Boolean) {
        context.getSystemService(DevicePolicyManager::class.java).setApplicationHidden(ComponentName(context, AdminReceiver::class.java), MercuryApp.PACKAGE, hidden)
    }

    private fun firstRunOver(over: Boolean) = Joining::class.java.getDeclaredField("ran").apply { isAccessible = true }.setBoolean(null, over)
}
