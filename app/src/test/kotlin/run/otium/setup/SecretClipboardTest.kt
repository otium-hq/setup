package run.otium.setup

import android.app.AlarmManager
import android.content.ClipboardManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SecretClipboardTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `one alarm clears the last copy, even with setup frozen`() {
        // arrange
        SecretClipboard.copy(context, "server", "https://matrix.example.org")
        SecretClipboard.copy(context, "password", "s3cret")
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
        val sent = shadowOf(checkNotNull(alarm.operation)).savedIntent
        // act
        ClipboardClearer().onReceive(context, sent)
        // assert
        assertThat(sent.component?.className).isEqualTo(ClipboardClearer::class.java.name)
        assertThat(context.getSystemService(ClipboardManager::class.java).hasPrimaryClip()).isFalse()
    }
}
