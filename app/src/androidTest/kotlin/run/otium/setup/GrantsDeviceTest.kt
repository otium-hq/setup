package run.otium.setup

import android.Manifest
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Needs setup as device owner (see readme). */
@RunWith(AndroidJUnit4::class)
class GrantsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun notificationsAreGrantedWithoutAsking() {
        // arrange
        val testPackage = instrumentation.context.packageName
        // act
        Grants.grant(context, listOf(testPackage, "run.otium.not.installed"))
        // assert
        val granted = context.packageManager.checkPermission(Manifest.permission.POST_NOTIFICATIONS, testPackage)
        assertThat(granted).isEqualTo(PackageManager.PERMISSION_GRANTED)
    }

    @Test
    fun aReinstalledAppGetsItsGrantsBack() {
        // arrange
        reinstallFixture()
        Grants.grant(context, listOf(FIXTURE))
        reinstallFixture()
        // act
        Grants.grant(context, listOf(FIXTURE))
        // assert
        val granted = context.packageManager.checkPermission(Manifest.permission.POST_NOTIFICATIONS, FIXTURE)
        shell("pm uninstall $FIXTURE")
        assertThat(granted).isEqualTo(PackageManager.PERMISSION_GRANTED)
    }

    /** It's the owner's phone: what they turn off in Android's settings stays off. */
    @Test
    fun theOwnerCanTakeAGrantBack() {
        // arrange
        reinstallFixture()
        Grants.grant(context, listOf(FIXTURE))
        // act
        shell("pm revoke $FIXTURE ${Manifest.permission.POST_NOTIFICATIONS}")
        Grants.repair(context, listOf(FIXTURE))
        // assert
        val granted = context.packageManager.checkPermission(Manifest.permission.POST_NOTIFICATIONS, FIXTURE)
        shell("pm uninstall $FIXTURE")
        assertThat(granted).isEqualTo(PackageManager.PERMISSION_DENIED)
    }

    private fun reinstallFixture() {
        shell("pm uninstall $FIXTURE")
        val apk = File(context.cacheDir, "fixture.apk").apply { writeBytes(instrumentation.context.assets.open("fixture.apk").readBytes()) }
        assertThat(Installer(context).install(FIXTURE, apk)).isEqualTo(PackageInstaller.STATUS_SUCCESS)
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    private companion object {
        const val FIXTURE = "run.otium.setup.fixture"
    }
}
