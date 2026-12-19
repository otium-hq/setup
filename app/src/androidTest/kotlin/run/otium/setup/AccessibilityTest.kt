package run.otium.setup

import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val service = "run.otium.setup.test/run.otium.setup.TestAccessibilityService"
    private var before: String? = null

    private fun shell(command: String) {
        // Reason: the command runs asynchronously; reading its output to the end waits for it
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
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

    @Test
    fun enablesTheAgentsServiceAlongsideOthers() {
        // act
        Accessibility.enable(context, service)
        // assert
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).split(':')
        assertThat(enabled).contains(service)
        assertThat(Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED)).isEqualTo(1)
    }
}
