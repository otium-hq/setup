package run.otium.setup

import android.content.pm.PackageInstaller
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstallerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String = instrumentation.uiAutomation.executeShellCommand(command).let { fd ->
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().decodeToString() }
    }

    @Before
    fun becomeDeviceOwner() {
        shell("dpm set-device-owner run.otium.setup/.AdminReceiver")
    }

    @After
    fun cleanUp() {
        shell("pm uninstall run.otium.setup.fixture")
    }

    @Test
    fun deviceOwnerInstallsWithoutPrompt() {
        // arrange
        val apk = java.io.File(context.cacheDir, "fixture.apk").apply { writeBytes(instrumentation.context.assets.open("fixture.apk").readBytes()) }
        // act
        val status = Installer(context).install("run.otium.setup.fixture", apk)
        // assert
        assertThat(status).isEqualTo(PackageInstaller.STATUS_SUCCESS)
        assertThat(context.packageManager.getPackageInfo("run.otium.setup.fixture", 0).versionName).isEqualTo("1")
    }
}
