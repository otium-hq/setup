package run.otium.setup

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.toOffset
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** The cover over an app being signed in must never keep the owner from an emergency call. */
@RunWith(AndroidJUnit4::class)
class CoverTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private var signedIn: List<String>? = null
    private lateinit var signIn: Thread

    /** A sign-in that never gets anywhere: Android's Contacts, waiting for a label it doesn't have. Not Settings, which hides every cover. */
    @Before
    fun coveredSignIn() {
        // Reason: setup comes to the front at the end, and would go on with a sign-up an earlier test left unfinished
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        shell("cmd appops set run.otium.setup SYSTEM_ALERT_WINDOW allow")
        // Reason: setup does this for its own apps too, or Android's question comes first
        shell("pm grant $CONTACTS android.permission.POST_NOTIFICATIONS")
        val open = checkNotNull(context.packageManager.getLaunchIntentForPackage(CONTACTS))
        val contacts = SignInScript(CONTACTS, open, listOf(Step.See("not there")))
        signIn = thread { signedIn = SignIn.run(context, listOf(contacts)) }
        assertThat(within(10_000) { covered() && front().contains(CONTACTS) }).isTrue()
    }

    @After
    fun over() {
        SignInService.connected?.stop()
        signIn.join(10_000)
        shell("input keyevent KEYCODE_HOME")
    }

    @Test
    fun anEmergencyScreenIsNeverCovered() {
        // act
        shell("am start -a com.android.phone.EmergencyDialer.DIAL")
        // assert
        assertThat(within(LIFT_MS) { lifted() }).isTrue()
        // act: the owner is done there
        // Reason: Back pressed while the dialer still opens gets lost
        within(LIFT_MS) { front().contains("EmergencyDialer") }
        shell("input keyevent KEYCODE_BACK")
        // assert
        assertThat(within(5_000) { covered() }).isTrue()
    }

    @Test
    fun aCallIsNeverCovered() {
        // act
        shell("am start -n com.android.server.telecom/.components.UserCallActivity -a android.intent.action.CALL -d tel:5551234")
        // assert
        val lifted = within(LIFT_MS) { lifted() }
        hangUp()
        assertThat(lifted).isTrue()
    }

    /** Longer than any step gets: a phone that went to sleep must not end up with "couldn't sign in". */
    @Test
    fun aLockedPhoneKeepsTheSignInWaiting() {
        // act
        shell("input keyevent KEYCODE_SLEEP")
        Thread.sleep(LOCKED_MS)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        // assert
        assertThat(within(5_000) { covered() && front().contains(CONTACTS) }).isTrue()
        assertThat(signIn.isAlive).isTrue()
    }

    @Test
    fun stopEndsTheSignIn() {
        // act
        tap(R.string.stop)
        signIn.join(3_000)
        // assert
        assertThat(signedIn).isEmpty()
        assertThat(within(LIFT_MS) { !covered() }).isTrue()
    }

    /** Home, then setup's notification: the sign-in must go on, not sit there until it gives up. */
    @Test
    fun anOwnerWhoComesBackToSetupFindsTheSignInGoingOn() {
        // arrange
        shell("input keyevent KEYCODE_HOME")
        assertThat(within(LIFT_MS) { lifted() }).isTrue()
        // act
        shell("am start -n run.otium.setup/.MainActivity")
        // assert
        assertThat(within(10_000) { covered() && front().contains(CONTACTS) }).isTrue()
    }

    /** With setup underneath, an app that crashes looks like an owner who came back. */
    @Test
    fun anAppThatKeepsClosingIsGivenUp() {
        // arrange
        Thread.sleep(1_000)
        shell("am start -n run.otium.setup/.MainActivity")
        // act
        val ended = within(60_000) {
            if (front().contains(CONTACTS)) {
                // Reason: the sign-in has to see it before it closes
                Thread.sleep(1_500)
                shell("am force-stop $CONTACTS")
            }
            !signIn.isAlive
        }
        // assert
        assertThat(ended).isTrue()
        assertThat(signedIn).isEmpty()
    }

    /** A new code interrupts the old run wherever it is, also while it types into an app. */
    @Test
    fun aSignInThatANewCodeCutsShortLeavesNothingBehind() {
        // arrange
        signIn.setUncaughtExceptionHandler { _, _ -> }
        // act: again and again, like OneRun
        within(5_000) {
            signIn.interrupt()
            signIn.join(1_000)
            !signIn.isAlive
        }
        // assert
        assertThat(within(LIFT_MS) { !covered() }).isTrue()
        assertThat(within(LIFT_MS) { "SignInService" !in shell("settings get secure enabled_accessibility_services") }).isTrue()
        assertThat(SignIn.running).isFalse()
    }

    @Test
    fun emergencyOpensAndroidsEmergencyDialer() {
        // act
        tap(R.string.emergency_call)
        // assert
        assertThat(within(LIFT_MS) { lifted() && front().contains("EmergencyDialer") }).isTrue()
    }

    /** Reason: a call still going comes to the front in the next test; and with none, the key switches the screen off. */
    private fun hangUp() {
        within(5_000) { calling() }
        within(20_000) {
            if (calling()) shell("input keyevent KEYCODE_ENDCALL")
            // Reason: a busy phone's list can come back empty while the call goes on
            !calling() && !Thread.sleep(1_000).let { calling() }
        }
    }

    private fun calling(): Boolean = "[Call id=" in shell("dumpsys telecom")

    // Reason: Android's word, not setup's: Android can hide a cover that setup thinks is showing
    private fun covered(): Boolean = shell("dumpsys window windows").split("  Window #").any { "ty=APPLICATION_OVERLAY" in it && "package=run.otium.setup " in it && "isOnScreen=true" in it }

    private fun lifted(): Boolean = SignInService.connected?.cover?.view?.isShown == false

    private fun front(): String = shell("dumpsys window displays").lines().firstOrNull { "mCurrentFocus" in it }.orEmpty()

    /** A real touch, so a cover that lets touches through or swallows them fails. */
    private fun tap(button: Int) {
        // Reason: Android sends touches to a new window only some 100 ms after it shows
        Thread.sleep(1_000)
        // Reason: a late word from the last test's screen can lift it for a second
        check(within(5_000) { covered() }) { "the cover is gone" }
        val at = compose.onNodeWithText(context.getString(button)).fetchSemanticsNode().let { it.positionOnScreen + it.size.center.toOffset() }
        shell("input tap ${at.x.toInt()} ${at.y.toInt()}")
    }

    private fun within(ms: Long, met: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < deadline) if (met()) return true else Thread.sleep(50)
        return false
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private companion object {
        const val LOCKED_MS = 35_000L
        const val CONTACTS = "com.android.contacts"

        /** Generous for a slow emulator: opening the other screen counts too. */
        const val LIFT_MS = 4_000L
    }
}
