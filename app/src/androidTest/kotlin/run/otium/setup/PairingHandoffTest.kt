package run.otium.setup

import android.content.ClipDescription
import android.content.ClipboardManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PairingHandoffTest {
    @Test
    fun setupCodeGoesOnTheClipboardMarkedSensitiveThenIsCleared() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                // Reason: Android 10+ lets only the focused app read the clipboard, so read it from the activity
                val clipboard = activity.getSystemService(ClipboardManager::class.java)
                // act
                PairingHandoff.copy(activity, "setup-code-123")
                // assert
                val clip = clipboard.primaryClip!!
                assertThat(clip.getItemAt(0).text.toString()).isEqualTo("setup-code-123")
                assertThat(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)).isTrue()
                // act
                PairingHandoff.clear(activity)
                // assert
                assertThat(clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()).isEmpty()
            }
        }
    }
}
