package run.otium.setup

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith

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
}
