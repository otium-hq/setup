package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminReceiverTest {
    @Test
    fun `the lock screen says whose phone it is`() {
        // arrange
        val context: Context = RuntimeEnvironment.getApplication()
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, AdminReceiver::class.java)
        shadowOf(dpm).setDeviceOwner(admin)
        // act
        nameOwner(context, listOf(Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t"), Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "p")))
        // assert
        assertThat(dpm.getOrganizationName(admin)).isEqualTo("Ada")
    }
}
