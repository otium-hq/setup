package run.otium.setup

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SignInStepsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** Element's pages after its login form. The recovery page takes the home password once: another try or "Can't confirm?" is only for the owner. */
    private val chats = listOf("Not now", "Chats")
    private val keys = listOf("Use recovery key", "the field", "Continue", "Device verified", "Continue") + chats

    @Test
    fun `Element gets the home password again if it asks for the chat keys`() {
        assertThat(walk(keys)).isEqualTo(listOf("Sign in to", "user", "password", "Continue") + keys to null)
    }

    /** A home that has no keys yet, or a phone Element knows already. */
    @Test
    fun `Element goes on as before if it doesn't ask`() {
        assertThat(walk(chats)).isEqualTo(listOf("Sign in to", "user", "password", "Continue") + chats to null)
    }

    /** The owner made a key of their own. */
    @Test
    fun `a home password that doesn't open the keys is typed once and nothing else is pressed`() {
        // act
        val (done, stuck) = walk(listOf("Use recovery key", "the field", "Continue"))
        // assert
        assertThat(done).endsWith("Use recovery key", "the field", "Continue")
        assertThat(stuck).isEqualTo(7)
    }

    /** Runs Element's script on an app that shows its login form and then `pages`. What it did, and the step it got stuck at. */
    private fun walk(pages: List<String>): Pair<List<String>, Int?> {
        val screen = ComponentName(LoginApp.ELEMENT.packageName, "Main")
        shadowOf(context.packageManager).addActivityIfNotPresent(screen)
        shadowOf(context.packageManager).addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val script = checkNotNull(signInScript(context, Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "secret")))
        val left = (listOf("Sign in to", "user", "password", "Continue") + pages).toMutableList()
        val done = mutableListOf<String>()
        val stuck = script.steps.follow { options ->
            options.firstOrNull { it.fits(left.firstOrNull()) }?.also { done += left.removeAt(0) }
        }
        return done to stuck
    }

    private fun Step.fits(shown: String?): Boolean = when (this) {
        is Step.Type -> shown == mapOf("ada" to "user", "secret" to if (of == 1) "the field" else "password")[text]
        is Step.Tap -> shown == label
        is Step.See -> shown == label
        is Step.TurnOn, is Step.IfAsked -> false
    }
}
