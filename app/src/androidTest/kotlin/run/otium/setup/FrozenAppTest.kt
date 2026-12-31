package run.otium.setup

import android.app.UiAutomation
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.UserManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** An app that freezes while it's being signed in must not leave the owner with Android's "isn't responding". */
@RunWith(AndroidJUnit4::class)
class FrozenAppTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val open = Intent().setClassName(APP, "run.otium.setup.FreezingActivity").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun errorWindowsHidden() = context.getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)

    @Before
    fun aPhoneThatShowsErrorWindows() {
        // Reason: the emulator hides them, a real phone doesn't
        shell("settings put global hide_error_dialogs 0")
        shell("run-as $APP rm -f files/frozen")
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        openSetup(::shell)
    }

    @After
    fun over() {
        shell("settings put global hide_error_dialogs 1")
    }

    /** Once it froze, only a new process goes on, and Android ends the old one only if no window asks the owner first. */
    @Test
    fun anAppThatFrozeSignsInOnceAndroidHasEndedIt() {
        // arrange
        val script = SignInScript(APP, open, listOf(Step.See("Chats")))
        // act
        // Reason: three tries, as a real sign-in ends the app itself before its second one and this waits for Android, which may only notice in the second and takes 20 seconds
        val signedIn = SignIn.run(context, listOf(script, script, script))
        // assert
        assertThat(signedIn).contains(APP)
    }

    /** Afterwards the owner decides again what to do with an app that hangs. */
    @Test
    fun errorWindowsAreBackAfterASignInThatFailed() {
        // act
        val signedIn = SignIn.run(context, listOf(SignInScript(APP, open, listOf(Step.See("not there")))))
        // assert
        assertThat(signedIn).isEmpty()
        assertThat(errorWindowsHidden()).isFalse()
    }

    private companion object {
        const val APP = "run.otium.setup.test"
    }
}
