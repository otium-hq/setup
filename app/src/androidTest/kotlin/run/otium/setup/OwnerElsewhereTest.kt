package run.otium.setup

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.os.UserManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** The sign-ins start by themselves, maybe while the owner is somewhere else. They must wait until setup is in front again. */
@RunWith(AndroidJUnit4::class)
class OwnerElsewhereTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private var signedIn: List<String>? = null
    private var signIn: Thread? = null

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun front() = shell("dumpsys activity activities").lines().first { "topResumedActivity" in it }

    @Before
    fun setupInFront() {
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        shell("pm grant $CONTACTS android.permission.POST_NOTIFICATIONS")
        openSetup(::shell)
    }

    @After
    fun over() {
        SignInService.connected?.stop()
        signIn?.join(10_000)
        shell("input keyevent KEYCODE_HOME")
    }

    @Test
    fun anOwnerWhoIsDialingAnEmergencyNumberIsLeftAlone() = waitsWhile("EmergencyDialer") { shell("am start -W -a com.android.phone.EmergencyDialer.DIAL") }

    @Test
    fun anOwnerOnTheHomeScreenIsLeftAlone() = waitsWhile("launcher") { shell("input keyevent KEYCODE_HOME") }

    private fun waitsWhile(there: String, go: () -> Unit) {
        // arrange
        go()
        Thread.sleep(2_000)
        assertThat(front()).containsIgnoringCase(there)
        val contacts = SignInScript(CONTACTS, checkNotNull(context.packageManager.getLaunchIntentForPackage(CONTACTS)), emptyList())
        // act
        signIn = thread { signedIn = SignIn.run(context, listOf(contacts)) }
        Thread.sleep(6_000)
        // assert
        assertThat(front()).containsIgnoringCase(there)
        assertThat(SignInService.connected?.cover?.view?.isShown).isNotEqualTo(true)
        // Reason: an app that hangs now is the owner's own, and Android asks them what to do with it
        assertThat(context.getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)).isFalse()
        // act: the owner is done there
        shell("am start -W -n run.otium.setup/.MainActivity")
        signIn?.join(15_000)
        // assert
        assertThat(signedIn).containsExactly(CONTACTS)
    }

    private companion object {
        const val CONTACTS = "com.android.contacts"
    }
}
