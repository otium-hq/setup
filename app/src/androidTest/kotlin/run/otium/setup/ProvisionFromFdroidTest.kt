package run.otium.setup

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Integration (network): f-droid.org's real signed index, streamed on the phone, then a silent install. */
@RunWith(AndroidJUnit4::class)
class ProvisionFromFdroidTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String) {
        // Reason: the command runs asynchronously; reading its output to the end waits for it
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    @Before
    fun deviceOwnerWithoutCatima() {
        shell("dpm set-device-owner run.otium.setup/.AdminReceiver")
        shell("pm uninstall me.hackerchick.catima")
    }

    @After
    fun cleanUp() {
        shell("pm uninstall me.hackerchick.catima")
    }

    @Test
    fun installsCatimaFromFdroidOrg() {
        // arrange
        val source = Phone.source(context, "fdroid", BuildConfig.FDROID_ORG_URL, BuildConfig.FDROID_ORG_FINGERPRINT, listOf("me.hackerchick.catima"))
        // act
        val outcomes = Phone.provisioner(context, listOf(source)).run()
        // assert
        assertThat(outcomes.map { it.packageName to it.state }).containsExactly("me.hackerchick.catima" to Outcome.State.INSTALLED)
    }
}
