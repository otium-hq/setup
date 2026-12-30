package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.UserManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TidyUpTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val users = context.getSystemService(UserManager::class.java)

    /** Else Android would close the owner's own apps for good when they hang, without asking. */
    @Test
    fun `a setup that died while it signed in shows error windows again at its next start`() {
        // arrange
        shadowOf(dpm).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        Grants.hideErrorWindows(context, true)
        assertThat(users.hasUserRestriction(UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)).isTrue()
        // act
        Grants.tidyUp(context)
        // assert
        assertThat(users.hasUserRestriction(UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)).isFalse()
    }
}
