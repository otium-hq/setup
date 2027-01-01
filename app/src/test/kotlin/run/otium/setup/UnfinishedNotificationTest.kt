package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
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
import org.robolectric.util.ReflectionHelpers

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

    /** With the chat there, nothing is left for the owner to do. The notice was up before, so its words have to change. */
    @Test
    @Config(qualifiers = "es")
    fun `once Mercury said hello, the notice only speaks of the last apps`() {
        // arrange
        OwnerConfig.clear(context)
        Robolectric.buildService(Unfinished::class.java).create().startCommand(0, 1)
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true, guided = true, greeted = true))
        // act
        Unfinished.refresh(context)
        // assert
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertThat(shown.extras.getCharSequence(Notification.EXTRA_TITLE)).hasToString("Tus últimas apps aún se están instalando")
    }

    /** Else Android holds it back for 10 seconds, and new words for it get lost meanwhile. */
    @Test
    fun `the notice shows at once`() {
        // act
        val service = Robolectric.buildService(Unfinished::class.java).create().startCommand(0, 1).get()
        // assert
        val behavior = ReflectionHelpers.getField<Int>(shadowOf(service).lastForegroundNotification, "mFgsDeferBehavior")
        assertThat(behavior).isEqualTo(Notification.FOREGROUND_SERVICE_IMMEDIATE)
    }

    @Test
    fun `no notice appears for an owner who is in setup`() {
        // act
        Unfinished.refresh(context)
        // assert
        assertThat(shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications).isEmpty()
    }
}
