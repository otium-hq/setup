package run.otium.setup

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val service = "run.otium.setup.test/run.otium.setup.TestAccessibilityService"
    private var before: String? = null

    // Reason: a test's UiAutomation switches every accessibility service off unless it asks not to
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    // Reason: the command runs asynchronously; reading its output to the end waits for it
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun list() = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()

    private fun running() = context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { it.id.startsWith("run.otium.setup.test/") }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "never happened: $what" }
            Thread.sleep(100)
        }
    }

    @Before
    fun grant() {
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        before = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }

    @After
    fun restore() {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, before)
    }

    /** Android may write back an older list right then. Without a second try no app gets signed in. */
    @Test
    fun signsInThoughTheHelpersEntryGotWiped() {
        // arrange
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        val contacts = "com.android.contacts"
        val open = checkNotNull(context.packageManager.getLaunchIntentForPackage(contacts))
        val wipe = thread {
            // Reason: without a pause, or the helper runs before its entry is gone
            while ("SignInService" !in list()) Thread.onSpinWait()
            Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        }
        // act
        val signedIn = SignIn.run(context, listOf(SignInScript(contacts, open, emptyList())))
        // assert
        wipe.join()
        assertThat(signedIn).containsExactly(contacts)
    }

    @Test
    fun enablesAServiceAlongsideOthers() {
        // act
        Accessibility.enable(context, service)
        // assert
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).split(':')
        assertThat(enabled).contains(service)
        assertThat(Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED)).isEqualTo(1)
    }

    @Test
    fun aServiceThatDiedStartsAgain() {
        // arrange
        Accessibility.enable(context, service)
        waitUntil("the service runs") { running() }
        shell("run-as run.otium.setup.test kill -9 ${shell("pidof run.otium.setup.test:accessibility").trim()}")
        waitUntil("Android gives up on it") { "Crashed services:{{" in shell("dumpsys accessibility") }
        // act
        Accessibility.restart(context, service)
        // assert
        waitUntil("the service runs again") { running() }
    }
}
