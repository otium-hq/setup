package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class UnfinishedNotificationTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    @Config(qualifiers = "es")
    fun `leaving an unfinished phone shows the way back`() {
        // arrange
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        OwnerConfig.clear(context)
        // act
        Unfinished.show(context)
        // assert
        assertThat(shadowOf(context).nextStartedService?.component?.className).isEqualTo(Unfinished::class.java.name)
        // act
        val service = Robolectric.buildService(Unfinished::class.java).create().startCommand(0, 1).get()
        // assert
        val shown = shadowOf(service).lastForegroundNotification
        assertThat(shown.extras.getCharSequence(Notification.EXTRA_TITLE)).hasToString("Tu teléfono aún no está listo")
        // act
        shown.contentIntent.send()
        // assert
        assertThat(shadowOf(context).nextStartedActivity?.component?.className).isEqualTo(MainActivity::class.java.name)
    }
}
