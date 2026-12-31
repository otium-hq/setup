package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Here Android never starts setup's helper, as on a phone where it won't come up. */
@RunWith(RobolectricTestRunner::class)
class PushWithoutHelperTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** Until it's opened once, ntfy doesn't listen, and no app on the phone gets a notification. */
    @Test
    fun `ntfy is opened even if setup's helper doesn't start`() {
        // arrange
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        val ntfy = ComponentName(Push.NTFY, "${Push.NTFY}.MainActivity")
        shadowOf(context.packageManager).addActivityIfNotPresent(ntfy)
        shadowOf(context.packageManager).addIntentFilterForActivity(ntfy, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        // act
        val push = thread { Push.setUp(context, NtfySignIn("https://ntfy.example.org", "phone", "password"), guided = true) }
        // Reason: setup waits for the helper by the clock, and only this moves it
        while (push.isAlive) {
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        // assert
        assertThat(shadowOf(context).nextStartedActivity?.component).isEqualTo(ntfy)
    }
}
